package ai.roleplay.domain.provider

import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

/** 模型侧统一消息（role: user/system/assistant）。 */
data class ChatMessage(
    val role: String,
    val content: String,
    val speakerId: String? = null,
    /** 多模态图片：http(s)/data:image URL 或本地文件路径（由适配器转换为协议要求的格式）。 */
    val images: List<String> = emptyList(),
    /** T-LOCK：锁定关键剧情——上下文预算裁剪时最高保留优先级（不发送给模型）。 */
    val pinned: Boolean = false,
    /** W2：工具调用关联——role="tool" 结果消息携带 toolCallId。 */
    val toolCallId: String? = null,
    val toolName: String? = null,
    /** W2：assistant tool_calls 协议序列化（[{id,type,function.{name,arguments}}] 数组 JSON；置于 tool 结果消息之前）。 */
    val toolCallsJson: String? = null,
    /** 仅本地定位，经过 PromptEngine 裁剪/预设改写仍能确认是本次提交的版本；不序列化到协议。 */
    val sourceVersionId: String? = null,
    /** 仅限当前模型轮的临时资料，不进入诊断正文预览或回合后自动提取。 */
    val requestOnly: Boolean = false,
)

/** 统一请求。modelConfigId 决定实际路由（见 docs/providers.md 路由规则）。 */
data class ChatRequest(
    val messages: List<ChatMessage>,
    val modelConfigId: String? = null,
    val params: Map<String, Any?> = emptyMap(),
    /** W2 工具接入：可用工具定义（→ 协议 tools 参数；空=纯对话，行为不变）。 */
    val tools: List<ai.roleplay.domain.runtime.ToolDefinition> = emptyList(),
)

/** Token 用量（usage 缺失时各字段可空，UI 标注估算）。 */
data class Usage(
    val promptTokens: Int?,
    val completionTokens: Int?,
    val reasoningTokens: Int?,
    val totalTokens: Int?,
)

/** 工具调用（聚合形态：id/name/完整 arguments——模型流式请求工具调用时发出；W1-A-2）。 */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

/** 流式结果：回答全文 + 推理全文 + 用量 + 工具调用（A-2：默认空列表，旧构造点向后兼容）。 */
data class StreamResult(
    val content: String,
    val reasoning: String,
    val usage: Usage?,
    val toolCalls: List<ToolCall> = emptyList(),
)

/** 同步生成结果（含 usage——A-2 群聊统计修复）。 */
data class GenerateResult(
    val content: String,
    val usage: Usage?,
)

/** 每次模型调用独享；不放进请求或诊断。工具片段一出现就关闭本步的取消正文候选，
 * 不等整个 stream 正常结束后才从聚合结果判断。停止也不能触发下一次网络重试。 */
class StreamControl(private val job: Job? = null) {
    var sawTool: Boolean = false
        private set

    fun toolStarted() { sawTool = true }
    fun ensureRunning() { job?.ensureActive() }
}

/**
 * 模型供应商统一接口。协议差异封装在实现内（OpenAiCompat/Gemini/Anthropic/Custom）。
 * domain 层只依赖本接口，便于 FakeProvider 单测。
 */
interface ModelProvider {
    val providerId: String

    /**
     * W2：工具协议能力——true=支持 tool_calls 序列化/解析（工具循环可启用）。
     * 默认 false（诚实降级：VM 回退纯生成并经状态行提示，杜绝静默降级）；
     * OpenAiCompat 系=true（Codex Responses/Gemini/Anthropic 的工具协议待接入轮实现后置 true）。
     */
    val supportsTools: Boolean get() = false

    /** 同步完整响应（裁判/记忆提取等内部调用）。 */
    fun generate(request: ChatRequest): String

    /** 同步生成（含 usage；W1-A-2）。默认回退 generate（usage=null）——能取到 usage 的 Provider 覆写。 */
    fun generateWithUsage(request: ChatRequest): GenerateResult = GenerateResult(generate(request), null)

    /**
     * 流式响应：逐 chunk 回调 (回答增量, 推理增量)，任一可为空串；
     * 返回全文与用量。推理内容由模型实际返回决定——即使请求未开启思考，
     * 返回了推理也照样回调（任务书要求：按实际返回渲染）。
     */
    fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult

    /** 同步流式契约不变。解析工具片段的提供方须在读到片段时通知 control。 */
    fun streamWithControl(
        request: ChatRequest, control: StreamControl, onChunk: (String, String) -> Unit,
    ): StreamResult = stream(request, onChunk)

    /** 取消进行中的请求（默认空实现）。 */
    fun cancel() {}
}

/**
 * 测试替身：记录调用次数与全部请求，响应可注入。
 * 用于验证「编辑不触发模型」「重新生成上下文正确」等不变量。
 */
class FakeProvider(
    private val responder: (ChatRequest) -> String = { "fake response" },
) : ModelProvider {
    override val providerId: String = "fake"

    var callCount: Int = 0
        private set

    val requests: MutableList<ChatRequest> = mutableListOf()

    override fun generate(request: ChatRequest): String {
        callCount++
        requests += request
        return responder(request)
    }

    override fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult {
        val full = generate(request)
        onChunk(full, "")
        return StreamResult(full, "", null)
    }
}
