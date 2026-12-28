package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.runtime.ToolDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W2：Gemini 工具协议——functionDeclarations 请求序列化 / functionResponse·functionCall 消息形态 / SSE functionCall 提取。 */
class GeminiToolProtocolTest {

    private val provider = GeminiProvider("https://x.test", "k")

    private val webSearchDef = ToolDefinition(
        "web_search", "联网搜索",
        """{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""",
    )

    @Test
    fun buildRequestBodyFunctionDeclarations() {
        val req = ChatRequest(listOf(ChatMessage("user", "hi")), tools = listOf(webSearchDef))
        val body = provider.buildRequestBody(req)
        val decl = body.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0)
        assertEquals("web_search", decl.getString("name"))
        assertEquals("联网搜索", decl.getString("description"))
        assertTrue(decl.getJSONObject("parameters").has("properties"))
    }

    @Test
    fun buildRequestBodyOmitsToolsWhenEmpty() {
        val body = provider.buildRequestBody(ChatRequest(listOf(ChatMessage("user", "hi"))))
        assertFalse("纯对话：tools 键省略", body.has("tools"))
    }

    @Test
    fun buildRequestBodyToolRoleAsFunctionResponse() {
        val m = ChatMessage("tool", "结果文本", toolCallId = "gc-0", toolName = "web_search")
        val body = provider.buildRequestBody(ChatRequest(listOf(m)))
        val content = body.getJSONArray("contents").getJSONObject(0)
        assertEquals("user", content.getString("role"))
        val fr = content.getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
        assertEquals("web_search", fr.getString("name"))
        assertEquals("结果文本", fr.getJSONObject("response").getString("content"))
    }

    @Test
    fun buildRequestBodyAssistantToolCallsAsFunctionCallParts() {
        val m = ChatMessage(
            "assistant", "",
            toolCallsJson = """[{"id":"gc-0","type":"function","function":{"name":"web_search","arguments":"{\"q\":\"x\"}"}}]""",
        )
        val body = provider.buildRequestBody(ChatRequest(listOf(m)))
        val content = body.getJSONArray("contents").getJSONObject(0)
        assertEquals("model", content.getString("role"))
        val fc = content.getJSONArray("parts").getJSONObject(0).getJSONObject("functionCall")
        assertEquals("web_search", fc.getString("name"))
        assertEquals("x", fc.getJSONObject("args").getString("q")) // args 对象化
    }

    @Test
    fun parseFunctionCallsFromSyntheticChunk() {
        val chunk = """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"web_search","args":{"q":"x"}}},{"text":"混排文本"}]}}]}"""
        val calls = provider.parseFunctionCalls(org.json.JSONObject(chunk))
        assertEquals(1, calls.size)
        assertEquals("web_search", calls[0].first)
        assertTrue(calls[0].second.contains("\"q\":\"x\""))
    }

    @Test
    fun parseSseDataCarriesFunctionCalls() {
        val line = """data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"search_fn","args":{}}}]}}]}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        assertEquals(1, ev!!.functionCalls.size)
        assertEquals("search_fn", ev.functionCalls[0].first)
    }

    @Test
    fun parseSseDataPlainTextUnchanged() {
        val line = """data: {"candidates":[{"content":{"parts":[{"text":"hello"}]}}]}"""
        val ev = provider.parseSseData(line)
        assertNotNull(ev)
        assertEquals("hello", ev!!.content)
        assertTrue(ev.functionCalls.isEmpty())
    }

    @Test
    fun parseFunctionCallsMalformedSafe() {
        assertTrue(provider.parseFunctionCalls(org.json.JSONObject("{\"candidates\":[{\"content\":{\"parts\":[{\"functionCall\":{}}]}}]}")).isEmpty())
        assertTrue(provider.parseFunctionCalls(org.json.JSONObject("{}")).isEmpty())
    }
}