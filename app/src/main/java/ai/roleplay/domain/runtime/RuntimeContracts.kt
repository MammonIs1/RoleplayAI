package ai.roleplay.domain.runtime

import ai.roleplay.domain.provider.Usage

// ================= A-1：W1 Runtime Contracts（纯数据契约，零 Android 依赖） =================
// 来源：MASTER_TASKS §D-A-1 台账要点重建（原 agent-platform 报告未落盘，见 PROJECT_STATE 缺口登记）。
// 设计原则：契约先于实现——W2 Agent 循环/UI 直接消费这些类型；
// ModelEvent 对齐 LangGraph stream chunks / MCP 原语的可移植结论（A2 报告）。

/** 统一模型事件流——provider 无关；W2 Agent 循环与 UI 消费同一事件流。 */
sealed class ModelEvent {
    /** 增量 delta：content/reasoning 任一可为空（对齐 Provider.stream 回调语义）。 */
    data class Delta(val content: String, val reasoning: String = "") : ModelEvent()

    /** 模型请求工具调用（W2 工具循环；A-2 解析 tool_calls 后发出）。 */
    data class ToolCallRequested(val request: ToolCallRequest) : ModelEvent()

    /** 用量统计（null 字段=provider 未上报，UI 标注估算）。 */
    data class UsageEvent(val usage: Usage) : ModelEvent()

    /** 正常结束。 */
    data class Done(val finishReason: String? = null) : ModelEvent()

    /** 失败结束（error 已文本化；cause 保留供分类/重试判定）。 */
    data class Failed(val error: String, val cause: Throwable? = null) : ModelEvent()
}

/** 工具定义（面向模型的声明；parametersJson = JSON Schema）。 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val parametersJson: String = "{}",
)

/** 工具调用请求（模型发出，运行时执行）。 */
data class ToolCallRequest(
    val id: String,
    val name: String,
    val argumentsJson: String = "{}",
    /** W2：关联 agent run/step（编排器写入，工具台账/tool_runs 关联用）。 */
    val runId: String? = null,
    val stepId: String? = null,
)

/** 工具执行结果（回填模型）。 */
data class ToolResult(
    val callId: String,
    val content: String,
    val isError: Boolean = false,
    /**
     * N-3b-1：结构化资源载荷（JSON 数组 [{kind?,name,uri?,mimeType?,...meta}]）——
     * 工具结果含可登记资源时由工具方填充（如 web_search 结果集）；编排器登记钩子消费
     * （citations+bindings，specs/04）。null=无资源（既有工具零行为变化）。
     */
    val resourcesJson: String? = null,
)

/** 解析后的模型配置——provider 路由结果（modelConfigId → 实际端点/模型/参数）。 */
data class ResolvedModelConfig(
    val modelConfigId: String,
    /** openai_compat|gemini|anthropic|codex */
    val providerKind: String,
    val baseUrl: String,
    val model: String,
    val params: Map<String, Any?> = emptyMap(),
)

/** Run 状态机——与 tool_runs 生命周期（W0-10）及 W2 AgentRun 对齐。 */
enum class RunStatus { PENDING, RUNNING, SUCCESS, FAILED, CANCELLED, TIMEOUT }

/** Agent 运行（W2 执行主体：一次任务=一个 run=多个 step）。 */
data class AgentRun(
    val id: String,
    val conversationId: String?,
    val agentId: String?,
    val status: RunStatus = RunStatus.PENDING,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val finishedAt: Long? = null,
    val error: String? = null,
)

/** 运行步骤（单次模型调用/工具执行——审计与断点恢复的粒度）。 */
data class RunStep(
    val id: String,
    val runId: String,
    /** model_call|tool_call|approval|custom */
    val kind: String,
    val status: RunStatus = RunStatus.PENDING,
    val inputJson: String = "{}",
    val outputJson: String? = null,
    val createdAt: Long = 0,
    val finishedAt: Long? = null,
)

/** 审批请求（human-in-the-loop；W2 敏感操作闸门）。 */
data class ApprovalRequest(
    val id: String,
    val runId: String,
    val action: String,
    val detailJson: String = "{}",
    val decided: Boolean = false,
    val approved: Boolean? = null,
)

/** 产物引用（run 输出资产指针；W2+）。 */
data class ArtifactRef(
    val id: String,
    val runId: String,
    /** message|file|canvas|image */
    val kind: String,
    val refJson: String = "{}",
)