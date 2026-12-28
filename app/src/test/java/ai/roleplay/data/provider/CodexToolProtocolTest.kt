package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.runtime.ToolDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：Codex Responses API 工具接线——tools 序列化 / function_call(_output) 项映射 / completed 事件工具调用提取。 */
class CodexToolProtocolTest {

    private val provider = CodexResponsesProvider("https://x.test", "k")

    private val webSearchDef = ToolDefinition(
        "web_search", "联网搜索",
        """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""",
    )

    @Test
    fun buildRequestBodySerializesRequestTools() {
        val req = ChatRequest(listOf(ChatMessage("user", "hi")), tools = listOf(webSearchDef))
        val body = provider.buildRequestBody(req, stream = false)
        val td = body.getJSONArray("tools").getJSONObject(0)
        assertEquals("function", td.getString("type")) // Responses API 扁平形态
        assertEquals("web_search", td.getString("name"))
        assertTrue(td.getJSONObject("parameters").has("properties"))
    }

    @Test
    fun buildRequestBodyPassthroughToolsTakePrecedence() {
        val custom = org.json.JSONArray().put(org.json.JSONObject().put("type", "custom"))
        val req = ChatRequest(
            listOf(ChatMessage("user", "hi")),
            tools = listOf(webSearchDef),
            params = mapOf("tools" to custom),
        )
        val body = provider.buildRequestBody(req, stream = false)
        assertEquals("custom", body.getJSONArray("tools").getJSONObject(0).getString("type")) // 透传优先
    }

    @Test
    fun buildRequestBodyNoToolsKeyWhenEmpty() {
        val body = provider.buildRequestBody(ChatRequest(listOf(ChatMessage("user", "hi"))), stream = false)
        assertTrue(!body.has("tools") || body.getJSONArray("tools").length() == 0)
    }

    @Test
    fun buildInputToolRoleAsFunctionCallOutput() {
        val m = ChatMessage("tool", "搜索结果", toolCallId = "call_1", toolName = "web_search")
        val input = provider.buildInput(ChatRequest(listOf(m)))
        val item = input.getJSONObject(0)
        assertEquals("function_call_output", item.getString("type"))
        assertEquals("call_1", item.getString("call_id"))
        assertEquals("搜索结果", item.getString("output"))
    }

    @Test
    fun buildInputAssistantToolCallsAsFunctionCallItems() {
        val m = ChatMessage(
            "assistant", "",
            toolCallsJson = """[{"id":"call_1","type":"function","function":{"name":"web_search","arguments":"{\"q\":\"x\"}"}}]""",
        )
        val input = provider.buildInput(ChatRequest(listOf(m)))
        val item = input.getJSONObject(0)
        assertEquals("function_call", item.getString("type"))
        assertEquals("call_1", item.getString("call_id"))
        assertEquals("web_search", item.getString("name"))
        assertTrue(item.getString("arguments").contains("q"))
    }

    @Test
    fun effectOfCompletedCarriesFunctionCalls() {
        val ev = CodexResponsesProvider.SseEvent(
            "response.completed",
            org.json.JSONObject(
                """{"response":{"usage":{"input_tokens":5,"output_tokens":9},"output":[{"type":"function_call","call_id":"call_1","name":"web_search","arguments":"{\"q\":\"x\"}"}]}}"""
            ),
        )
        val eff = provider.effectOf(ev) as CodexResponsesProvider.Effect.Completed
        assertEquals(5, eff.usage?.promptTokens) // usage 提取不回归
        assertEquals(1, eff.functionCalls.size)
        assertEquals("call_1", eff.functionCalls[0].callId)
        assertEquals("web_search", eff.functionCalls[0].name)
        assertTrue(eff.functionCalls[0].arguments.contains("q"))
    }

    @Test
    fun effectOfCompletedWithoutCallsEmpty() {
        val ev = CodexResponsesProvider.SseEvent(
            "response.completed",
            org.json.JSONObject("""{"response":{"usage":{"output_tokens":3},"output":[{"type":"message"}]}}"""),
        )
        val eff = provider.effectOf(ev) as CodexResponsesProvider.Effect.Completed
        assertTrue(eff.functionCalls.isEmpty())
    }
}