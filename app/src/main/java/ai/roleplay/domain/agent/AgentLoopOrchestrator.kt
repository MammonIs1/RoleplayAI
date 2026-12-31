package ai.roleplay.domain.agent

import ai.roleplay.domain.generation.StreamSupervisor
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamControl
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.runtime.ModelEvent
import ai.roleplay.domain.runtime.ModelEventAdapter
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.runtime.ToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 工具执行器——W2 工具循环消费端接口（真实注册表/搜索/MCP 接入随后续轮；测试用 fake）。 */
fun interface ToolExecutor {
    fun execute(request: ToolCallRequest): ToolResult
}

/** 循环结果（UI/调用方消费）。 */
data class LoopResult(
    val runId: String,
    val status: RunStatus,
    val finalContent: String,
    val finalReasoning: String,
    /** 工具轮次数（模型调用 = 工具轮次 + 1 次收尾）。 */
    val loops: Int,
    val toolCallCount: Int,
    val error: String? = null,
    /** W2 硬化：多次模型调用 usage 累计（全 null=provider 未上报，调用方回退估算）。 */
    val usage: ai.roleplay.domain.provider.Usage? = null,
    /** 仅完整成功的答复携带已登记绑定，不随超时或停止草稿流出。 */
    val bindingSteps: List<BindingStep> = emptyList(),
)

/**
 * W2 编排循环：四件套组合成 Agent 闭环——
 * GenerationContext 语义（会话/agent 绑定入 run 快照）+ ModelEventAdapter（事件流）
 * + StreamSupervisor（流式累积/onDelta 桥）+ AgentRunUseCase（状态机/步骤/循环上限）。
 *
 * 轮次流程：startRun(PENDING)→RUNNING→[model_call step → 无 tool_calls？SUCCESS 收尾
 * ：工具轮次 incrementLoop→canLoop 闸门（超限=TIMEOUT）→逐 tool_call step→执行→role=tool 结果回填→下轮]*。
 *
 * 边界（诚实登记）：
 * - 工具结果消息 role="tool"+toolCallId（ChatMessage W2 扩展字段）；**provider 端工具协议序列化
 *   （assistant.tool_calls/tools 参数/tool 角色）随工具接入轮实施**——本轮闭环以 fake 工具全路径验证。
 * - 中断恢复续跑（resumePoint）由 UI 层在启动扫描后决策调用（原语已就位，编排在 W2 UI 轮）。
 */
class AgentLoopOrchestrator(
    private val runUseCase: AgentRunUseCase,
    private val toolExecutor: ToolExecutor,
    /** W2 工具接入：非 null → 请求声明 tools 定义并优先执行（null=纯对话/旧执行器路径，行为不变）。 */
    private val toolRegistry: ToolRegistry? = null,
    /** N-3b-1：引用/绑定登记钩子（null=不登记，行为不变；登记失败 runCatching 不影响主流程）。 */
    private val citationRegistry: CitationRegistry? = null,
    /** AR-5 修复：输入快照减敏（默认 true——对齐 W0-05b prompt_builds 减敏政策：system 角色卡/记忆/知识
     * 全文默认不落 run/step 快照；false=take(2000) 预览原样（诊断开关 diagKeepFullPrompts 承接））。 */
    private val redactSnapshots: Boolean = true,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** onDelta 节流间隔（ms）——与 VM 100ms flush 节奏同语义；同步循环内按时间驱动 tick。 */
    private val throttleMs: Long = 100,
) {
    suspend fun runTurn(
        conversationId: String?,
        agentId: String?,
        request: ChatRequest,
        provider: ModelProvider,
        maxLoops: Int = 8,
        onDelta: (content: String, reasoning: String) -> Unit = { _, _ -> },
        onInterrupted: (LoopResult) -> Unit = {},
        onToolEvent: (String?) -> Unit = { _ -> }, // W2 ④：工具轮状态回调（null=结束清理）
    ): LoopResult {
        val run = runUseCase.startRun(
            conversationId = conversationId, agentId = agentId,
            inputJson = snapshotJson(request.messages), maxLoops = maxLoops,
        )
        runUseCase.transition(run.id, RunStatus.RUNNING)
        val messages = request.messages.toMutableList()
        var loops = 0
        var toolCallCount = 0
        val bindingSteps = mutableListOf<BindingStep>()
        var finalContent = ""
        var finalReasoning = ""
        // 仅当前尚未成为工具轮的模型输出可作中断草稿。不能取节流过的 UI 快照。
        var draft: (() -> String)? = null
        var currentStepId: String? = null // Provider 失败时在途步骤定格 failed（审计一致）
        // W2 硬化：usage 跨模型调用累计（null 安全）
        var sumPrompt: Int? = null
        var sumCompletion: Int? = null
        var sumReasoning: Int? = null
        var sumTotal: Int? = null
        fun accumulateUsage(u: ai.roleplay.domain.provider.Usage) {
            u.promptTokens?.let { sumPrompt = (sumPrompt ?: 0) + it }
            u.completionTokens?.let { sumCompletion = (sumCompletion ?: 0) + it }
            u.reasoningTokens?.let { sumReasoning = (sumReasoning ?: 0) + it }
            u.totalTokens?.let { sumTotal = (sumTotal ?: 0) + it }
        }
        fun builtUsage(): ai.roleplay.domain.provider.Usage? =
            if (sumPrompt == null && sumCompletion == null && sumReasoning == null && sumTotal == null) null
            else ai.roleplay.domain.provider.Usage(sumPrompt, sumCompletion, sumReasoning, sumTotal)
        try {
            while (true) {
                currentCoroutineContext().ensureActive() // W2 ③：取消桥——用户停止/VM 清除 → CANCELLED 定格
                // ---- 模型调用步骤 ----
                val step = runUseCase.beginStep(run.id, "model_call", snapshotJson(messages))
                currentStepId = step.id
                val control = StreamControl(currentCoroutineContext().job)
                val toolCalls = mutableListOf<ToolCallRequest>()
                val sup = StreamSupervisor(onFlush = onDelta)
                draft = { if (control.sawTool) "" else sup.snapshot().first }
                var lastTick = 0L
                val result: StreamResult = ModelEventAdapter.streamAsEvents(
                    provider, request.copy(messages = messages.toList(), tools = toolRegistry?.definitions() ?: request.tools),
                    control,
                ) { e ->
                    when (e) {
                        is ModelEvent.Delta -> {
                            sup.accept(e.content, e.reasoning)
                            // 时间驱动节流 tick（同步循环无协程 flush job——按 clock 间隔驱动，UI 增量不风暴）
                            val now = clock()
                            if (now - lastTick >= throttleMs) { lastTick = now; sup.tick() }
                        }
                        is ModelEvent.ToolCallRequested -> toolCalls += e.request
                        is ModelEvent.UsageEvent -> accumulateUsage(e.usage) // W2 硬化：每次模型调用 usage 累计
                        else -> {}
                    }
                }
                val (drainedC, drainedR) = sup.drain()
                // result 权威（Provider 全文），supervisor 增量兜底（流中断场景）
                val content = result.content.ifEmpty { drainedC }
                val reasoning = result.reasoning.ifEmpty { drainedR }
                draft = if (control.sawTool) null else ({ content })
                currentCoroutineContext().ensureActive()
                check(!control.sawTool || toolCalls.isNotEmpty()) { "工具调用未完整返回" }
                finalContent = content
                finalReasoning = reasoning
                runUseCase.finishStep(step.id, RunStatus.SUCCESS, outputJson = JSONObject().put("chars", content.length).toString())
                currentStepId = null

                currentCoroutineContext().ensureActive()
                if (toolCalls.isEmpty()) {
                    runUseCase.transition(run.id, RunStatus.SUCCESS)
                    return LoopResult(run.id, RunStatus.SUCCESS, content, reasoning, loops, toolCallCount,
                        usage = builtUsage(), bindingSteps = bindingSteps.toList())
                }

                // ---- 循环上限闸门（先查后增：maxLoops=工具轮次上限）----
                val current = runUseCase.getRun(run.id)!!
                if (!runUseCase.canLoop(current)) {
                    runUseCase.transition(run.id, RunStatus.TIMEOUT, error = "循环上限（$maxLoops 轮）仍有未决工具调用")
                    return LoopResult(run.id, RunStatus.TIMEOUT, content, reasoning, loops, toolCallCount, "循环上限", usage = builtUsage())
                }
                runUseCase.incrementLoop(run.id)
                loops++

                // 协议完备性：assistant(tool_calls) 必须先于 tool 结果（tool_call_id 引用它）
                messages += ChatMessage(role = "assistant", content = "", toolCallsJson = toolCallsProtocolJson(toolCalls))
                onToolEvent("工具调用 ×${toolCalls.size}：${toolCalls.joinToString("、") { it.name }}") // W2 ④

                // ---- 工具执行步骤 ×N ----
                for (tc in toolCalls) {
                    currentCoroutineContext().ensureActive() // W2 ③：工具间取消桥
                    toolCallCount++
                    val tStep = runUseCase.beginStep(run.id, "tool_call", tc.argumentsJson)
                    currentStepId = tStep.id
                    val execReq = tc.copy(runId = run.id, stepId = tStep.id)
                    // registry 优先（真实 IO 工具，suspend）；legacy executor 兜底（简单同步工具）
                    // W2 健壮性：CE 透传（取消经外层 catch 定格 CANCELLED；不得当作工具失败续跑）
                    val outcome = try {
                        Result.success(toolRegistry?.execute(execReq) ?: toolExecutor.execute(execReq))
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                    currentCoroutineContext().ensureActive()
                    val tr = outcome.getOrNull()
                    if (tr != null) {
                        if (tr.isError) runUseCase.finishStep(tStep.id, RunStatus.FAILED, error = tr.content.take(200))
                        else {
                            runUseCase.finishStep(tStep.id, RunStatus.SUCCESS, outputJson = tr.content)
                            // N-3b-1：资源型工具结果 → citations+bindings 登记（specs/04 §3.1；
                            // runCatching 逐项容错——登记失败绝不影响工具结果回填主流程）
                            val reg = citationRegistry // 局部 val 获智能转换（类属性不可）
                            if (reg != null && !tr.resourcesJson.isNullOrBlank()) {
                                val receipt = runCatching {
                                    reg.register(
                                        conversationId = conversationId,
                                        runId = run.id,
                                        stepId = tStep.id,
                                        toolName = tc.name,
                                        round = toolCallCount,
                                        resourcesJson = tr.resourcesJson,
                                    ).receipt
                                }.getOrNull()
                                // 多存一项作越界标志，不能将截断的清单当成完整收据。
                                if (receipt != null && bindingSteps.size <= BindingReceipt.MAX_STEPS) bindingSteps += receipt
                            }
                        }
                        messages += ChatMessage(role = "tool", content = tr.content, toolCallId = tc.id, toolName = tc.name)
                    } else {
                        val err = (outcome.exceptionOrNull()?.message ?: "工具执行失败").take(200)
                        runUseCase.finishStep(tStep.id, RunStatus.FAILED, error = err)
                        messages += ChatMessage(role = "tool", content = "[工具执行失败] $err", toolCallId = tc.id, toolName = tc.name)
                    }
                    currentStepId = null
                }
                onToolEvent(null) // W2 ④：工具轮完成清理
            }
        } catch (e: Exception) {
            // OkHttp 取消也可能表现为 IOException，以协程状态为准。
            val cancelled = e is CancellationException || !currentCoroutineContext().isActive
            val status = if (cancelled) RunStatus.CANCELLED else RunStatus.FAILED
            val err = (e.message ?: e.javaClass.simpleName).take(200)
            runCatching { currentStepId?.let { runUseCase.finishStep(it, status, error = err) } }
            runCatching { runUseCase.transition(run.id, status, error = err) }
            onToolEvent(null)
            if (cancelled) {
                onInterrupted(LoopResult(run.id, status, draft?.invoke().orEmpty(), "", loops, toolCallCount, usage = builtUsage()))
            }
            if (e is CancellationException) throw e
            currentCoroutineContext().ensureActive()
            return LoopResult(run.id, status, finalContent, finalReasoning, loops, toolCallCount, e.message, usage = builtUsage())
        }
    }

    /** assistant tool_calls 协议序列化（OpenAI 形态）。 */
    private fun toolCallsProtocolJson(calls: List<ToolCallRequest>): String {
        val arr = JSONArray()
        calls.forEach { tc ->
            arr.put(
                JSONObject()
                    .put("id", tc.id)
                    .put("type", "function")
                    .put("function", JSONObject().put("name", tc.name).put("arguments", tc.argumentsJson)),
            )
        }
        return arr.toString()
    }

    /** 输入快照（审计素材）：role+content 预览。
     * Astra 交叉审计裁决：本快照原为截断预览且缺 tool_calls 等字段——**并非完整可恢复 checkpoint**
     * （亦无生产消费者反序列化重跑）；AR-5 减敏不改变该边界，只关闭全文落库的隐私旁路。
     * redactSnapshots 默认 true=内容位存减敏标记（对齐 W0-05b prompt_builds 减敏政策——
     * system 角色卡/记忆/知识全文不得旁路进入 run/step 快照）；false=take(2000) 预览（诊断选项承接）。 */
    private fun snapshotJson(messages: List<ChatMessage>): String {
        val arr = JSONArray()
        messages.forEach { m ->
            // 即使用户打开完整诊断，一次性资料也不写入 run 或后续 model_call 的输入预览。
            val content = if (redactSnapshots || m.requestOnly) "[redacted:${m.content.length}]" else m.content.take(2000)
            arr.put(JSONObject().put("role", m.role).put("content", content))
        }
        return arr.toString()
    }
}
