package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.runtime.FakeEventProvider
import ai.roleplay.domain.runtime.ModelEvent
import ai.roleplay.domain.runtime.ModelEventAdapter
import ai.roleplay.domain.runtime.ToolCallRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A-2：OpenAiCompat tool_calls 解析/聚合 + 非流式 usage + generateWithUsage 回退 + Adapter 工具事件。 */
class OpenAiCompatToolCallsTest {

    private val provider = OpenAiCompatProvider("https://x.test", "k")

    @Test
    fun parseSseLineExtractsToolCallFragment() {
        val line = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"web_search","arguments":"{\"q\":"}}]}}]}"""
        val d = provider.parseSseLine(line)!!
        assertEquals(1, d.toolCalls.size)
        assertEquals(0, d.toolCalls[0].index)
        assertEquals("call_1", d.toolCalls[0].id)
        assertEquals("web_search", d.toolCalls[0].name)
        assertEquals("""{"q":""", d.toolCalls[0].arguments)
    }

    @Test
    fun parseSseLineArgumentsContinuation() {
        val line = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"1}"}}]}}]}"""
        val d = provider.parseSseLine(line)!!
        assertEquals("1}", d.toolCalls[0].arguments)
        assertNull(d.toolCalls[0].id)
        assertNull(d.toolCalls[0].name)
    }

    @Test
    fun parseSseLinePlainContentHasNoToolCalls() {
        val d = provider.parseSseLine("""data: {"choices":[{"delta":{"content":"hi"}}]}""")!!
        assertTrue(d.toolCalls.isEmpty())
        assertEquals("hi", d.content)
    }

    @Test
    fun accumulateToolCallsMergesByIndex() {
        val acc = provider.accumulateToolCalls(listOf(
            OpenAiCompatProvider.ToolCallDelta(0, "call_1", "web_search", """{"q":"""),
            OpenAiCompatProvider.ToolCallDelta(0, null, null, "1}"),
            OpenAiCompatProvider.ToolCallDelta(1, "call_2", "other", "{}"),
        ))
        assertEquals(2, acc.size)
        assertEquals(ToolCall("call_1", "web_search", """{"q":1}"""), acc[0])
        assertEquals(ToolCall("call_2", "other", "{}"), acc[1])
    }

    @Test
    fun accumulateEmptyAndIncompleteDropped() {
        assertTrue(provider.accumulateToolCalls(emptyList()).isEmpty())
        // 缺 id/name 的残缺调用丢弃（防御）
        assertTrue(provider.accumulateToolCalls(
            listOf(OpenAiCompatProvider.ToolCallDelta(0, null, "n", "{}"))
        ).isEmpty())
    }

    @Test
    fun parseNonStreamFullContentAndUsage() {
        val r = provider.parseNonStreamFull(
            """{"choices":[{"message":{"content":"hi"}}],"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12}}"""
        )
        assertEquals("hi", r.content)
        assertEquals(5, r.usage?.promptTokens)
        assertEquals(7, r.usage?.completionTokens)
        assertEquals(12, r.usage?.totalTokens)
    }

    @Test
    fun generateWithUsageDefaultFallsBackToGenerate() {
        val p = object : ModelProvider {
            override val providerId = "t"
            override fun generate(request: ChatRequest) = "plain"
            override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) =
                ai.roleplay.domain.provider.StreamResult("plain", "", null)
        }
        val r = p.generateWithUsage(ChatRequest(emptyList()))
        assertEquals("plain", r.content)
        assertNull("默认回退 usage=null", r.usage)
    }

    @Test
    fun adapterEmitsToolCallRequestedEvents() {
        val p = FakeEventProvider(
            script = listOf(ModelEvent.Delta("x", "")),
            toolCalls = listOf(ToolCall("c1", "web_search", """{"q":"hi"}""")),
        )
        val events = mutableListOf<ModelEvent>()
        ModelEventAdapter.streamAsEvents(p, ChatRequest(emptyList())) { events += it }
        val toolEvent = events.filterIsInstance<ModelEvent.ToolCallRequested>().single()
        assertEquals(ToolCallRequest("c1", "web_search", """{"q":"hi"}"""), toolEvent.request)
        // 顺序：Delta → ToolCallRequested → Done（无 usage 场景）
        assertEquals(ModelEvent.Delta("x", ""), events[0])
        assertEquals(ModelEvent.Done(), events.last())
    }
}