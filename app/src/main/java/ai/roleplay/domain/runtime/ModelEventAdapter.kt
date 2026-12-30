package ai.roleplay.domain.runtime

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamControl
import ai.roleplay.domain.provider.StreamResult

/**
 * A-1：Provider 事件流适配器——把现有回调式 stream 包装成 ModelEvent 序列。
 * W2 Agent 循环消费事件而非裸回调；UI 亦可接同一事件流。
 *
 * 失败语义：异常 → 先发 [ModelEvent.Failed] 再原样重抛（调用方决定重试/回退链）。
 */
object ModelEventAdapter {

    /** 流式：逐 Delta 事件 → UsageEvent → Done；返回原始 StreamResult（用量/全文不丢）。 */
    fun streamAsEvents(
        provider: ModelProvider,
        request: ChatRequest,
        control: StreamControl = StreamControl(),
        onEvent: (ModelEvent) -> Unit,
    ): StreamResult {
        val result: StreamResult
        try {
            control.ensureRunning()
            result = provider.streamWithControl(request, control) { c, r ->
                if (c.isNotEmpty() || r.isNotEmpty()) onEvent(ModelEvent.Delta(c, r))
            }
        } catch (e: Exception) {
            onEvent(ModelEvent.Failed(e.message ?: e.javaClass.simpleName, e))
            throw e
        }
        // A-2：Provider 解析出的工具调用 → ToolCallRequested 事件（W2 工具循环消费）
        result.toolCalls.forEach { tc ->
            control.toolStarted()
            onEvent(ModelEvent.ToolCallRequested(ToolCallRequest(id = tc.id, name = tc.name, argumentsJson = tc.arguments)))
        }
        result.usage?.let { onEvent(ModelEvent.UsageEvent(it)) }
        onEvent(ModelEvent.Done())
        return result
    }

    /** 同步生成事件流（generate 无中间事件：单 Delta + Done）。 */
    fun generateAsEvents(
        provider: ModelProvider,
        request: ChatRequest,
        onEvent: (ModelEvent) -> Unit,
    ): String {
        val text = provider.generate(request)
        if (text.isNotEmpty()) onEvent(ModelEvent.Delta(text))
        onEvent(ModelEvent.Done())
        return text
    }
}
