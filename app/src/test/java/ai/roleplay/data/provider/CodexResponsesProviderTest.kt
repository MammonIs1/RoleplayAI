package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Codex Responses API 适配器纯函数测试（docs/providers-codex.md）。
 * 网络层不在此测（需 mock server，归真机联调）；此处覆盖请求体、input、SSE 解析、
 * 事件分发、usage、工具调用、端点与请求头等协议逻辑。
 */
class CodexResponsesProviderTest {

    private val provider = CodexResponsesProvider(
        baseUrl = "https://api.example.com/v1",
        apiKey = "sk-test",
        identity = CodexIdentity(sessionId = "s1", threadId = "t1", installationId = "i1"),
    )

    // ---- 端点 ----
    @Test
    fun endpointAppendsResponses() {
        assertEquals("https://api.example.com/v1/responses", provider.endpointUrl())
    }

    @Test
    fun endpointHandlesTrailingSlashAndExplicitResponses() {
        assertEquals(
            "https://api.example.com/v1/responses",
            CodexResponsesProvider("https://api.example.com/v1/", "k").endpointUrl(),
        )
        assertEquals(
            "https://api.example.com/v1/responses",
            CodexResponsesProvider("https://api.example.com/v1/responses", "k").endpointUrl(),
        )
    }

    // ---- 请求体构造 ----
    @Test
    fun requestBodyUsesInputNotMessages() {
        val req = ChatRequest(
            messages = listOf(ChatMessage("system", "你是助手"), ChatMessage("user", "你好")),
            modelConfigId = "gpt-codex",
        )
        val body = provider.buildRequestBody(req, stream = true)
        assertEquals("gpt-codex", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        // Responses API 用 input，不用 messages
        assertTrue(!body.has("messages"))
        val input = body.getJSONArray("input")
        assertEquals(2, input.length())
        assertEquals("message", input.getJSONObject(0).getString("type"))
        assertEquals("system", input.getJSONObject(0).getString("role"))
    }

    @Test
    fun nonStreamOmitsStreamFlag() {
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m"),
            stream = false,
        )
        assertTrue(!body.has("stream"))
    }

    @Test
    fun storeDefaultsToFalse() {
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m"),
            stream = true,
        )
        assertEquals(false, body.getBoolean("store"))
    }

    @Test
    fun storeCanBeOverriddenByExtra() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "m",
                params = mapOf("extra" to JSONObject().put("store", true)),
            ),
            stream = false,
        )
        assertEquals(true, body.getBoolean("store"))
    }

    @Test
    fun maxTokensMapsToMaxOutputTokens() {
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m", params = mapOf("max_tokens" to 256)),
            stream = false,
        )
        assertEquals(256, body.getInt("max_output_tokens"))
        assertTrue(!body.has("max_tokens"))
    }

    @Test
    fun temperatureAndTopPPassThrough() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "m",
                params = mapOf("temperature" to 0.7, "top_p" to 0.9),
            ),
            stream = false,
        )
        assertEquals(0.7, body.getDouble("temperature"), 1e-9)
        assertEquals(0.9, body.getDouble("top_p"), 1e-9)
    }

    @Test
    fun reasoningEffortMapsToReasoningObject() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "m",
                params = mapOf("reasoning_param" to "reasoning_effort", "reasoning_level" to "high"),
            ),
            stream = false,
        )
        assertEquals("high", body.getJSONObject("reasoning").getString("effort"))
    }

    @Test
    fun reasoningOffOmitsReasoning() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "m",
                params = mapOf("reasoning_param" to "reasoning_effort", "reasoning_level" to "off"),
            ),
            stream = false,
        )
        assertTrue(!body.has("reasoning"))
    }

    @Test
    fun toolsPassThrough() {
        val tools = JSONArray().put(
            JSONObject().put("type", "function").put("name", "get_weather")
                .put("description", "查天气").put("parameters", JSONObject()),
        )
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m", params = mapOf("tools" to tools)),
            stream = false,
        )
        assertEquals(1, body.getJSONArray("tools").length())
        assertEquals("get_weather", body.getJSONArray("tools").getJSONObject(0).getString("name"))
    }

    @Test
    fun extraJsonDoesNotOverrideStandardParams() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "m",
                params = mapOf("temperature" to 0.5, "extra" to JSONObject().put("temperature", 99).put("custom", "x")),
            ),
            stream = false,
        )
        assertEquals(0.5, body.getDouble("temperature"), 1e-9) // 标准项优先
        assertEquals("x", body.getString("custom")) // 新键仍并入
    }

    @Test
    fun providerExtraParamsMergeWithoutOverriding() {
        val p = CodexResponsesProvider(
            baseUrl = "https://api.example.com/v1", apiKey = "k",
            extraParams = mapOf("store" to false, "temperature" to 0.99),
        )
        val body = p.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m", params = mapOf("temperature" to 0.5)),
            stream = false,
        )
        assertEquals(0.5, body.getDouble("temperature"), 1e-9) // 标准项优先
        assertEquals(false, body.getBoolean("store")) // 新键并入
    }

    // ---- input 构造 ----
    @Test
    fun inputTextPartTypeByRole() {
        val req = ChatRequest(
            messages = listOf(
                ChatMessage("system", "s"),
                ChatMessage("user", "u"),
                ChatMessage("assistant", "a"),
            ),
            modelConfigId = "m",
        )
        val input = provider.buildInput(req)
        assertEquals("input_text", input.getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("type"))
        assertEquals("input_text", input.getJSONObject(1).getJSONArray("content").getJSONObject(0).getString("type"))
        assertEquals("output_text", input.getJSONObject(2).getJSONArray("content").getJSONObject(0).getString("type"))
    }

    @Test
    fun inputImagePart() {
        val req = ChatRequest(
            messages = listOf(ChatMessage("user", "看图", images = listOf("https://x/y.png"))),
            modelConfigId = "m",
        )
        val content = provider.buildInput(req).getJSONObject(0).getJSONArray("content")
        assertEquals(2, content.length())
        assertEquals("input_image", content.getJSONObject(1).getString("type"))
        assertEquals("https://x/y.png", content.getJSONObject(1).getString("image_url"))
    }

    @Test
    fun emptyMessageSkipped() {
        val req = ChatRequest(
            messages = listOf(ChatMessage("user", "  "), ChatMessage("user", "real")),
            modelConfigId = "m",
        )
        val input = provider.buildInput(req)
        assertEquals(1, input.length())
    }

    @Test
    fun inputItemsPassthroughForToolResults() {
        val items = JSONArray().put(
            JSONObject().put("type", "function_call_output").put("call_id", "c1").put("output", "结果"),
        )
        val req = ChatRequest(
            messages = listOf(ChatMessage("user", "hi")),
            modelConfigId = "m",
            params = mapOf("input_items" to items),
        )
        val input = provider.buildInput(req)
        assertEquals(1, input.length())
        assertEquals("function_call_output", input.getJSONObject(0).getString("type"))
    }

    @Test
    fun multiTurnOrderPreserved() {
        val req = ChatRequest(
            messages = listOf(
                ChatMessage("user", "q1"), ChatMessage("assistant", "a1"), ChatMessage("user", "q2"),
            ),
            modelConfigId = "m",
        )
        val input = provider.buildInput(req)
        assertEquals(3, input.length())
        assertEquals("q1", input.getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
        assertEquals("q2", input.getJSONObject(2).getJSONArray("content").getJSONObject(0).getString("text"))
    }

    // ---- SSE 解析 ----
    @Test
    fun sseParsesOutputTextDelta() {
        val e = provider.parseSseLine(
            """data: {"type":"response.output_text.delta","item_id":"m1","delta":"你好"}""",
        )
        assertEquals("response.output_text.delta", e!!.type)
        val effect = provider.effectOf(e)
        assertTrue(effect is CodexResponsesProvider.Effect.ContentDelta)
        assertEquals("你好", (effect as CodexResponsesProvider.Effect.ContentDelta).text)
    }

    @Test
    fun sseParsesReasoningSummaryDelta() {
        val e = provider.parseSseLine(
            """data: {"type":"response.reasoning_summary_text.delta","delta":"让我想想"}""",
        )
        val effect = provider.effectOf(e!!)
        assertTrue(effect is CodexResponsesProvider.Effect.ReasoningDelta)
        assertEquals("让我想想", (effect as CodexResponsesProvider.Effect.ReasoningDelta).text)
    }

    @Test
    fun sseParsesCompletedWithUsage() {
        val e = provider.parseSseLine(
            """data: {"type":"response.completed","response":{"usage":{"input_tokens":10,"output_tokens":20,"total_tokens":30,"output_tokens_details":{"reasoning_tokens":8}}}}""",
        )
        val effect = provider.effectOf(e!!)
        assertTrue(effect is CodexResponsesProvider.Effect.Completed)
        val usage = (effect as CodexResponsesProvider.Effect.Completed).usage
        assertEquals(10, usage!!.promptTokens)
        assertEquals(20, usage.completionTokens)
        assertEquals(30, usage.totalTokens)
        assertEquals(8, usage.reasoningTokens)
    }

    @Test
    fun sseParsesFailedWithError() {
        val e = provider.parseSseLine(
            """data: {"type":"response.failed","response":{"error":{"code":"server_error","message":"boom"}}}""",
        )
        val effect = provider.effectOf(e!!)
        assertTrue(effect is CodexResponsesProvider.Effect.Failed)
        assertEquals("boom", (effect as CodexResponsesProvider.Effect.Failed).message)
    }

    @Test
    fun sseIgnoresNonDataAndDoneAndKeepAlive() {
        assertNull(provider.parseSseLine("data: [DONE]"))
        assertNull(provider.parseSseLine(": keep-alive"))
        assertNull(provider.parseSseLine("event: response.created"))
        assertNull(provider.parseSseLine("data: {broken"))
        // 无 type 字段的 data 行被忽略
        assertNull(provider.parseSseLine("""data: {"foo":1}"""))
    }

    @Test
    fun effectIgnoresUnknownEvents() {
        val e = provider.parseSseLine("""data: {"type":"response.created","response":{}}""")
        assertTrue(provider.effectOf(e!!) is CodexResponsesProvider.Effect.Ignored)
    }

    @Test
    fun effectIgnoresEmptyDelta() {
        val e = provider.parseSseLine("""data: {"type":"response.output_text.delta","delta":""}""")
        assertTrue(provider.effectOf(e!!) is CodexResponsesProvider.Effect.Ignored)
    }

    // ---- 非流式响应 ----
    @Test
    fun nonStreamExtractsMessageText() {
        val body = """{"output":[{"type":"reasoning","summary":[]},{"type":"message","role":"assistant","content":[{"type":"output_text","text":"你好！"}]}]}"""
        assertEquals("你好！", provider.parseNonStream(body))
    }

    @Test
    fun nonStreamConcatenatesMultipleTextParts() {
        val body = """{"output":[{"type":"message","content":[{"type":"output_text","text":"A"},{"type":"output_text","text":"B"}]}]}"""
        assertEquals("AB", provider.parseNonStream(body))
    }

    @Test(expected = IllegalStateException::class)
    fun nonStreamThrowsOnError() {
        provider.parseNonStream("""{"error":{"message":"invalid_key"}}""")
    }

    // ---- 工具调用解析 ----
    @Test
    fun parseFunctionCallsFromOutput() {
        val body = """{"output":[{"type":"function_call","call_id":"c1","name":"get_weather","arguments":"{\"city\":\"北京\"}"}]}"""
        val calls = provider.parseFunctionCalls(body)
        assertEquals(1, calls.size)
        assertEquals("c1", calls[0].callId)
        assertEquals("get_weather", calls[0].name)
        assertEquals("""{"city":"北京"}""", calls[0].arguments)
    }

    // ---- usage 解析 ----
    @Test
    fun parseUsageHandlesMissingDetails() {
        val usage = provider.parseUsage(JSONObject().put("input_tokens", 5).put("output_tokens", 6).put("total_tokens", 11))
        assertEquals(5, usage!!.promptTokens)
        assertEquals(6, usage.completionTokens)
        assertEquals(11, usage.totalTokens)
        assertNull(usage.reasoningTokens)
    }

    @Test
    fun parseUsageNullWhenNoObject() {
        assertNull(provider.parseUsage(null))
    }

    // ---- 请求头 ----
    @Test
    fun requestHeadersContainAuthAndIdentity() {
        val h = provider.requestHeaders(stream = true)
        assertEquals("Bearer sk-test", h["Authorization"])
        assertEquals("application/json", h["Content-Type"])
        assertEquals("text/event-stream", h["Accept"])
        assertEquals("codex_cli_rs", h["originator"])
        assertEquals("s1", h["session-id"])
        assertEquals("t1", h["thread-id"])
        assertEquals("i1", h["x-codex-installation-id"])
        assertTrue(h["User-Agent"]!!.startsWith("codex_cli_rs/"))
    }

    @Test
    fun requestHeadersNonStreamAcceptJson() {
        assertEquals("application/json", provider.requestHeaders(stream = false)["Accept"])
    }

    @Test
    fun requestHeadersNoTurnStateInitially() {
        // 未收到响应前不应有 x-codex-turn-state
        assertTrue(!provider.requestHeaders(stream = true).containsKey("x-codex-turn-state"))
    }

    @Test
    fun extraHeadersOverrideAuthAndIdentity() {
        val p = CodexResponsesProvider(
            baseUrl = "https://api.example.com/v1",
            apiKey = "sk-test",
            identity = CodexIdentity(extraHeaders = mapOf("originator" to "mine", "Authorization" to "Custom auth")),
        )
        val h = p.requestHeaders(stream = true)
        assertEquals("mine", h["originator"])
        assertEquals("Custom auth", h["Authorization"])
    }
}