package ai.roleplay.domain.runtime

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.generation.StreamSupervisor
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.Usage
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A-1：Runtime Contracts——适配器事件语义/假 Provider 行为/RunStatus 对齐/W2 轮次骨架烟测。 */
class RuntimeContractsTest {

    private val req = ChatRequest(listOf(ChatMessage("user", "你好")))

    @Test
    fun adapterEmitsDeltasUsageDoneInOrder() {
        val provider = FakeEventProvider(listOf(
            ModelEvent.Delta("你", "思"),
            ModelEvent.Delta("好", ""),
            ModelEvent.UsageEvent(Usage(1, 2, 3, 4)),
        ))
        val events = mutableListOf<ModelEvent>()
        val result = ModelEventAdapter.streamAsEvents(provider, req) { events += it }
        assertEquals(4, events.size)
        assertEquals(ModelEvent.Delta("你", "思"), events[0])
        assertEquals(ModelEvent.Delta("好", ""), events[1])
        assertTrue(events[2] is ModelEvent.UsageEvent)
        assertEquals(ModelEvent.Done(), events[3])
        assertEquals("你好", result.content)
        assertEquals("思", result.reasoning)
        assertEquals(4, result.usage?.totalTokens)
    }

    @Test
    fun adapterSkipsEmptyDeltas() {
        val provider = FakeEventProvider(listOf(
            ModelEvent.Delta("", ""),
            ModelEvent.Delta("x", ""),
        ))
        val events = mutableListOf<ModelEvent>()
        ModelEventAdapter.streamAsEvents(provider, req) { events += it }
        assertEquals(listOf<ModelEvent>(ModelEvent.Delta("x", ""), ModelEvent.Done()), events)
    }

    @Test
    fun adapterFailedEmitsThenRethrows() {
        val provider = FakeEventProvider(failWith = IllegalStateException("boom"))
        val events = mutableListOf<ModelEvent>()
        var caught: Throwable? = null
        try {
            ModelEventAdapter.streamAsEvents(provider, req) { events += it }
            fail("应重抛")
        } catch (e: IllegalStateException) {
            caught = e
        }
        assertEquals(1, events.size)
        val failed = events[0] as ModelEvent.Failed
        assertEquals("boom", failed.error)
        assertEquals("boom", caught?.message)
    }

    @Test
    fun generateAsEventsSingleDelta() {
        val provider = FakeEventProvider(listOf(ModelEvent.Delta("全"), ModelEvent.Delta("文")))
        val events = mutableListOf<ModelEvent>()
        val text = ModelEventAdapter.generateAsEvents(provider, req) { events += it }
        assertEquals("全文", text)
        assertEquals(listOf<ModelEvent>(ModelEvent.Delta("全文"), ModelEvent.Done()), events)
    }

    @Test
    fun fakeProviderRecordsRequestsAndCancel() {
        val provider = FakeEventProvider(listOf(ModelEvent.Delta("a", "")))
        provider.stream(req) { _, _ -> }
        provider.generate(req)
        assertEquals(2, provider.requests.size)
        provider.cancel()
        assertTrue(provider.cancelCalled)
    }

    @Test
    fun runStatusAlignsWithToolRunsLifecycle() {
        // W0-10 tool_runs 状态字符串（pending/running/success/failed/cancelled/timeout）全对齐
        assertEquals(
            setOf("pending", "running", "success", "failed", "cancelled", "timeout"),
            RunStatus.values().map { it.name.lowercase() }.toSet(),
        )
    }

    @Test
    fun w2TurnSkeletonSmoke() {
        // W2 Agent 轮次骨架：GenerationContext 快照 + ModelEventAdapter 事件 + StreamSupervisor 累积——三件套类型级协同
        val store = InMemoryMessageStore()
        store.createConversation(ConversationRow("conv1", "会话", ConversationMode.CHAT, "brA"))
        store.createBranch(BranchRow("brA", "conv1", "主线", null, null, true))
        val ctx = GenerationContext.capture(store, "conv1")!!
        assertEquals("brA", ctx.branchId)

        var flushedContent = ""
        var flushedReasoning = ""
        val sup = StreamSupervisor(onFlush = { c, r -> flushedContent = c; flushedReasoning = r }, clock = { 5_000L }) // 确定性时钟
        val provider = FakeEventProvider(listOf(
            ModelEvent.Delta("你好", "思考中"),
            ModelEvent.Delta("世界", ""),
        ))
        val result = ModelEventAdapter.streamAsEvents(provider, req) { e ->
            if (e is ModelEvent.Delta) sup.accept(e.content, e.reasoning)
        }
        val (c, r) = sup.drain()
        assertEquals("你好世界", c)
        assertEquals("思考中", r)
        assertEquals(result.content, c) // 事件流累积 == Provider 原始结果（无丢失）
        assertEquals(0L, sup.reasoningDurationMs) // 固定时钟：推理起点=正文定格=5000 → 耗时 0（正文到达即定格语义）
    }
}