package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OpenAI 兼容适配器纯函数测试（docs/providers.md）。
 * 网络层不在此测（需 mock server，归 P0 真机联调）。
 */
class OpenAiCompatProviderTest {

    private val provider = OpenAiCompatProvider(
        baseUrl = "https://api.example.com/v1",
        apiKey = "sk-test",
    )

    // ---- 请求体构造 ----
    @Test
    fun requestBodyMapsMessagesAndParams() {
        val req = ChatRequest(
            messages = listOf(
                ChatMessage("system", "你是助手"),
                ChatMessage("user", "你好"),
            ),
            modelConfigId = "gpt-demo",
            params = mapOf("temperature" to 0.7, "max_tokens" to 512, "stop" to "END"),
        )
        val body = provider.buildRequestBody(req, stream = true)
        assertEquals("gpt-demo", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals(0.7, body.getDouble("temperature"), 1e-9)
        assertEquals(512, body.getInt("max_tokens"))
        assertEquals("END", body.getString("stop"))
        assertEquals("system", body.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertEquals("你好", body.getJSONArray("messages").getJSONObject(1).getString("content"))
    }

    @Test
    fun nonStreamRequestOmitsStreamFlag() {
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m"),
            stream = false,
        )
        assertTrue(!body.has("stream"))
    }

    // ---- SSE 解析 ----
    @Test
    fun sseParsesDeltaContent() {
        val d = provider.parseSseLine("""data: {"choices":[{"delta":{"content":"北京"}}]}""")
        assertEquals("北京", d!!.content)
        assertEquals("", d.reasoning)
        assertNull(d.usage)
    }

    @Test
    fun sseParsesReasoningContentChannel() {
        val d = provider.parseSseLine(
            """data: {"choices":[{"delta":{"content":"","reasoning_content":"让我想想"}}]}""",
        )
        assertEquals("", d!!.content)
        assertEquals("让我想想", d.reasoning)
    }

    @Test
    fun sseParsesReasoningAltField() {
        val d = provider.parseSseLine("""data: {"choices":[{"delta":{"reasoning":"思考中"}}]}""")
        assertEquals("思考中", d!!.reasoning)
    }

    @Test
    fun sseParsesUsageFromFinalChunk() {
        val d = provider.parseSseLine(
            """data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30,"completion_tokens_details":{"reasoning_tokens":8}}}""",
        )
        assertEquals(10, d!!.usage!!.promptTokens)
        assertEquals(20, d.usage!!.completionTokens)
        assertEquals(30, d.usage!!.totalTokens)
        assertEquals(8, d.usage!!.reasoningTokens)
    }

    @Test
    fun sseIgnoresDoneAndNonDataLines() {
        assertNull(provider.parseSseLine("data: [DONE]"))
        assertNull(provider.parseSseLine(": keep-alive"))
        assertNull(provider.parseSseLine("event: ping"))
    }

    @Test
    fun sseParsesNonStreamShapedChunkAsFallback() {
        val d = provider.parseSseLine("""data: {"choices":[{"message":{"content":"ok"}}]}""")
        assertEquals("ok", d!!.content)
    }

    @Test
    fun sseMalformedJsonYieldsNullNotCrash() {
        assertNull(provider.parseSseLine("data: {broken"))
    }

    @Test
    fun nonStreamParsesMessageContent() {
        assertEquals(
            "你好！",
            provider.parseNonStream("""{"choices":[{"message":{"content":"你好！"}}]}"""),
        )
    }

    // ---- 思考参数（docs/providers.md §7） ----
    @Test
    fun requestBodyMapsReasoningEffort() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "o4-mini",
                params = mapOf("reasoning_param" to "reasoning_effort", "reasoning_level" to "high"),
            ),
            stream = false,
        )
        assertEquals("high", body.getString("reasoning_effort"))
    }

    @Test
    fun reasoningEffortOffOmitsParam() {
        val body = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "o4-mini",
                params = mapOf("reasoning_param" to "reasoning_effort", "reasoning_level" to "off"),
            ),
            stream = false,
        )
        assertTrue(!body.has("reasoning_effort"))
    }

    @Test
    fun requestBodyMapsThinkingToggle() {
        val on = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "glm-4.6",
                params = mapOf("reasoning_param" to "thinking", "reasoning_level" to "on"),
            ),
            stream = false,
        )
        assertEquals("enabled", on.getJSONObject("thinking").getString("type"))
        val off = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "glm-4.6",
                params = mapOf("reasoning_param" to "thinking", "reasoning_level" to "off"),
            ),
            stream = false,
        )
        assertEquals("disabled", off.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun requestBodyMapsEnableThinking() {
        val off = provider.buildRequestBody(
            ChatRequest(
                listOf(ChatMessage("user", "hi")), modelConfigId = "qwen3-32b",
                params = mapOf("reasoning_param" to "enable_thinking", "reasoning_level" to "off"),
            ),
            stream = false,
        )
        assertEquals(false, off.getBoolean("enable_thinking"))
    }

    @Test
    fun streamRequestIncludesUsageOption() {
        val body = provider.buildRequestBody(
            ChatRequest(listOf(ChatMessage("user", "hi")), modelConfigId = "m"),
            stream = true,
        )
        assertEquals(true, body.getJSONObject("stream_options").getBoolean("include_usage"))
    }

    // ---- 思考能力检测 ----
    @Test
    fun detectKnownFamilies() {
        assertEquals("toggle", ai.roleplay.data.provider.ReasoningSpecs.detect("glm-4.6").mode)
        assertEquals("thinking", ai.roleplay.data.provider.ReasoningSpecs.detect("glm-4.6").param)
        assertEquals("toggle", ai.roleplay.data.provider.ReasoningSpecs.detect("qwen3-32b").mode)
        assertEquals("enable_thinking", ai.roleplay.data.provider.ReasoningSpecs.detect("qwen3-32b").param)
        assertEquals("effort", ai.roleplay.data.provider.ReasoningSpecs.detect("o4-mini").mode)
        assertEquals("reasoning_effort", ai.roleplay.data.provider.ReasoningSpecs.detect("o4-mini").param)
        assertEquals("effort", ai.roleplay.data.provider.ReasoningSpecs.detect("openai/gpt-5").mode)
        assertEquals("always", ai.roleplay.data.provider.ReasoningSpecs.detect("deepseek-reasoner").mode)
        assertEquals("always", ai.roleplay.data.provider.ReasoningSpecs.detect("kimi-k2-thinking").mode)
        assertEquals("none", ai.roleplay.data.provider.ReasoningSpecs.detect("deepseek-chat").mode)
    }

    @Test
    fun capabilitiesOverrideWins() {
        val spec = ai.roleplay.data.provider.ReasoningSpecs.fromCapabilities(
            """{"reasoning_mode":"effort","reasoning_param":"reasoning_effort","reasoning_levels":["low","high"]}""",
            "whatever-model",
        )
        assertEquals("effort", spec.mode)
        assertEquals(listOf("low", "high"), spec.levels)
        // 自动检测兜底
        assertEquals("toggle", ai.roleplay.data.provider.ReasoningSpecs.fromCapabilities("{}", "glm-4.6").mode)
    }

    // ---- 模型列表端点（对齐 DSH listing.ts：origin 优先，路径兜底） ----
    @Test
    fun listingUrlsPutOriginFirstThenBasePath() {
        assertEquals(
            listOf("https://api.deepseek.com/models", "https://api.deepseek.com/v1/models"),
            OpenAiCompatProvider("https://api.deepseek.com/v1", "k").listingUrls(),
        )
        assertEquals(
            listOf("https://api.openai.com/models", "https://api.openai.com/v1/models"),
            OpenAiCompatProvider("https://api.openai.com/v1/", "k").listingUrls(),
        )
        assertEquals(
            listOf("https://gw.example.internal:8443/models"),
            OpenAiCompatProvider("https://gw.example.internal:8443", "k").listingUrls(),
        )
    }

    @Test
    fun modelsBodyParsesDataArray() {
        assertEquals(
            listOf("deepseek-chat", "deepseek-reasoner"),
            provider.parseModelsBody("""{"object":"list","data":[{"id":"deepseek-chat"},{"id":"deepseek-reasoner"}]}"""),
        )
    }

    @Test
    fun modelsBodyParsesBareArrayAndStrings() {
        assertEquals(listOf("m1", "m2"), provider.parseModelsBody("""["m2","m1","m1"]"""))
        assertEquals(listOf("a", "b"), provider.parseModelsBody("""{"data":["a","b"]}"""))
    }

    @Test
    fun modelsBodyEmptyOrGarbageYieldsEmpty() {
        assertTrue(provider.parseModelsBody("").isEmpty())
        assertTrue(provider.parseModelsBody("not json").isEmpty())
        assertTrue(provider.parseModelsBody("""{"foo":1}""").isEmpty())
    }
}