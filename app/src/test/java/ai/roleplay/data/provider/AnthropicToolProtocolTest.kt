package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.runtime.ToolDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：Anthropic 工具协议——tools/tool_use/tool_result 请求形态 + SSE tool_use 片段解析。 */
class AnthropicToolProtocolTest {

    private val provider = AnthropicProvider("https://x.test", "k")

    private val webSearchDef = ToolDefinition(
        "web_search", "联网搜索",
        """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""",
    )

    @Test
    fun buildRequestBodyToolsInputSchema() {
        val req = ChatRequest(listOf(ChatMessage("user", "hi")), tools = listOf(webSearchDef))
        val body = provider.buildRequestBody(req, stream = false)
        val td = body.getJSONArray("tools").getJSONObject(0)
        assertEquals("web_search", td.getString("name"))
        assertTrue(td.getJSONObject("input_schema").has("properties"))
    }

    @Test
    fun buildRequestBodyOmitsToolsWhenEmpty() {
        val body = provider.buildRequestBody(ChatRequest(listOf(ChatMessage("user", "hi"))), stream = false)
        assertFalse("纯对话：tools 键省略", body.has("tools"))
    }

    @Test
    fun buildRequestBodyToolRoleAsToolResultBlock() {
        val m = ChatMessage("tool", "结果文本", toolCallId = "toolu_1", toolName = "web_search")
        val body = provider.buildRequestBody(ChatRequest(listOf(m)), stream = false)
        val msg = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", msg.getString("role"))
        val block = msg.getJSONArray("content").getJSONObject(0)
        assertEquals("tool_result", block.getString("type"))
        assertEquals("toolu_1", block.getString("tool_use_id")) // 真实 id 关联
        assertEquals("结果文本", block.getString("content"))
    }

    @Test
    fun buildRequestBodyAssistantToolUseBlock() {
        val m = ChatMessage(
            "assistant", "",
            toolCallsJson = """[{"id":"toolu_1","type":"function","function":{"name":"web_search","arguments":"{\"q\":\"x\"}"}}]""",
        )
        val body = provider.buildRequestBody(ChatRequest(listOf(m)), stream = false)
        val msg = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("assistant", msg.getString("role"))
        val block = msg.getJSONArray("content").getJSONObject(0)
        assertEquals("tool_use", block.getString("type"))
        assertEquals("toolu_1", block.getString("id"))
        assertEquals("web_search", block.getString("name"))
        assertEquals("x", block.getJSONObject("input").getString("q")) // input 对象化
    }

    @Test
    fun parseSseDataContentBlockStartToolUse() {
        val line = """data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"web_search","input":{}}}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        val start = ev!!.toolEvents.single() as AnthropicProvider.ToolUseEvent.Start
        assertEquals(0, start.index)
        assertEquals("toolu_1", start.id)
        assertEquals("web_search", start.name)
    }

    @Test
    fun parseSseDataInputJsonDelta() {
        val line = """data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"q\":\"x\"}"}}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        val delta = ev!!.toolEvents.single() as AnthropicProvider.ToolUseEvent.ArgsDelta
        assertEquals(0, delta.index)
        assertTrue(delta.partialJson.contains("q"))
    }

    @Test
    fun parseSseTextDeltaUnchanged() {
        val line = """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"你好"}}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        assertEquals("你好", ev!!.content)
        assertTrue(ev.toolEvents.isEmpty())
    }

    @Test
    fun parseSseMessageDeltaUsagePreserved() {
        val line = """data: {"type":"message_delta","usage":{"output_tokens":42}}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        assertEquals(42, ev!!.usage?.completionTokens)
    }

    @Test
    fun parseSseThinkingDeltaPreserved() {
        val line = """data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"分析中"}}"""
        val ev = provider.parseSseData(line)
        assertEquals("分析中", ev!!.reasoning)
    }
}