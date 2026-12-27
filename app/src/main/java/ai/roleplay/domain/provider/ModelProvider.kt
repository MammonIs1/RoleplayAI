package ai.roleplay.domain.provider

/** 模型侧统一消息（role: user/system/assistant）。 */
data class ChatMessage(
    val role: String,
    val content: String,
    val speakerId: String? = null,
    /** 多模态图片：http(s)/data:image URL 或本地文件路径（由适配器转换为协议要求的格式）。 */
    val images: List<String> = emptyList(),
    /** T-LOCK：锁定关键剧情——上下文预算裁剪时最高保留优先级（不发送给模型）。 */
    val pinned: Boolean = false,
)

/** 统一请求。modelConfigId 决定实际路由（见 docs/providers.md 路由规则）。 */
data class ChatRequest(
    val messages: List<ChatMessage>,
    val modelConfigId: String? = null,
    val params: Map<String, Any?> = emptyMap(),
)

/** Token 用量（usage 缺失时各字段可空，UI 标注估算）。 */
data class Usage(
    val promptTokens: Int?,
    val completionTokens: Int?,
    val reasoningTokens: Int?,
    val totalTokens: Int?,
)

/** 流式结果：回答全文 + 推理全文 + 用量。 */
data class StreamResult(
    val content: String,
    val reasoning: String,
    val usage: Usage?,
)

/**
 * 模型供应商统一接口。协议差异封装在实现内（OpenAiCompat/Gemini/Anthropic/Custom）。
 * domain 层只依赖本接口，便于 FakeProvider 单测。
 */
interface ModelProvider {
    val providerId: String

    /** 同步完整响应（裁判/记忆提取等内部调用）。 */
    fun generate(request: ChatRequest): String

    /**
     * 流式响应：逐 chunk 回调 (回答增量, 推理增量)，任一可为空串；
     * 返回全文与用量。推理内容由模型实际返回决定——即使请求未开启思考，
     * 返回了推理也照样回调（任务书要求：按实际返回渲染）。
     */
    fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult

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