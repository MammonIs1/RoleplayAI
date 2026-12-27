package ai.roleplay.domain.runtime

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.provider.Usage

/**
 * A-1：假事件 Provider——按脚本回放事件（W2 Agent 循环/UI 事件流测试的标准替身；零网络）。
 * - stream：Delta 累积全文并按回调契约转发；UsageEvent 记入结果；其余事件不回放（事件模式经 Adapter）。
 * - failWith 非空：stream/generate 抛该异常（测 Adapter Failed 路径）。
 */
class FakeEventProvider(
    private val script: List<ModelEvent> = emptyList(),
    private val failWith: Exception? = null,
    private val toolCalls: List<ToolCall> = emptyList(), // A-2：stream 返回的工具调用
    override val providerId: String = "fake-event",
) : ModelProvider {

    var cancelCalled = false
        private set

    val requests = mutableListOf<ChatRequest>()

    override fun generate(request: ChatRequest): String {
        requests += request
        failWith?.let { throw it }
        return script.filterIsInstance<ModelEvent.Delta>().joinToString("") { it.content }
    }

    override fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult {
        requests += request
        failWith?.let { throw it }
        var content = ""
        var reasoning = ""
        var usage: Usage? = null
        for (e in script) {
            when (e) {
                is ModelEvent.Delta -> {
                    content += e.content
                    reasoning += e.reasoning
                    onChunk(e.content, e.reasoning)
                }
                is ModelEvent.UsageEvent -> usage = e.usage
                else -> {} // ToolCallRequested/Failed/Done：回调模式不回放（事件模式经 Adapter 消费脚本）
            }
        }
        return StreamResult(content, reasoning, usage, toolCalls)
    }

    override fun cancel() {
        cancelCalled = true
    }
}