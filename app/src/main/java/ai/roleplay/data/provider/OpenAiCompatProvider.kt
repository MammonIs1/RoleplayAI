package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamControl
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.GenerateResult
import ai.roleplay.domain.provider.ToolCall
import ai.roleplay.domain.provider.Usage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * OpenAI 兼容供应商适配器（docs/providers.md §1）。
 * 覆盖 OpenAI/DeepSeek/Moonshot/智谱/通义/NIM/NVIDIA/OpenRouter 等 /v1/chat/completions 协议。
 * 支持：多模态图片（content 数组）、供应商自定义 Header、供应商额外请求参数、最大重试次数。
 */
class OpenAiCompatProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = defaultClient(),
    private val headers: Map<String, String> = emptyMap(),
    private val extraParams: Map<String, Any?> = emptyMap(),
    private val maxRetries: Int = 0,
) : ModelProvider {

    /** 进行中的请求，供「停止生成」取消。 */
    internal val activeCall = AtomicReference<okhttp3.Call?>() // W0-12：internal 供取消语义单测注入 fake Call

    override val supportsTools: Boolean = true // W2：OpenAI 系工具协议已实现（tools/tool_calls/tool_call_id）

    override fun cancel() {
        activeCall.getAndSet(null)?.cancel()
    }

    override val providerId: String = "openai_compat"

    override fun generate(request: ChatRequest): String {
        val body = buildRequestBody(request, stream = false).toString()
        return withRetry {
            val call = client.newCall(client.buildRequest(body))
            activeCall.set(call)
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                parseNonStream(resp.body?.string() ?: "")
            }
        }
    }

    override fun generateWithUsage(request: ChatRequest): GenerateResult {
        // A-2：与 generate 同路径，额外解析 usage（群聊统计修复的数据源）
        val body = buildRequestBody(request, stream = false).toString()
        return withRetry {
            val call = client.newCall(client.buildRequest(body))
            activeCall.set(call)
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                parseNonStreamFull(resp.body?.string() ?: "")
            }
        }
    }

    override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) =
        streamWithControl(request, StreamControl(), onChunk)

    override fun streamWithControl(request: ChatRequest, control: StreamControl, onChunk: (String, String) -> Unit): StreamResult {
        val body = buildRequestBody(request, stream = true).toString()
        var attempt = 0
        while (true) {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            var usage: Usage? = null
            val toolFragments = ArrayList<ToolCallDelta>() // A-2：tool_calls 片段收集
            try {
                client.newSseRequest(body, control).forEach { delta ->
                    if (delta.toolCalls.isNotEmpty()) control.toolStarted()
                    if (delta.content.isNotEmpty() || delta.reasoning.isNotEmpty()) {
                        content.append(delta.content)
                        reasoning.append(delta.reasoning)
                        onChunk(delta.content, delta.reasoning)
                    }
                    delta.usage?.let { usage = it }
                    if (delta.toolCalls.isNotEmpty()) toolFragments += delta.toolCalls // A-2
                }
                return StreamResult(content.toString(), reasoning.toString(), usage, accumulateToolCalls(toolFragments))
            } catch (e: Exception) {
                control.ensureRunning()
                val started = control.sawTool || content.isNotEmpty() || reasoning.isNotEmpty() || usage != null
                if (started || attempt >= maxRetries || !isRetryable(e)) throw e
                attempt++
                Thread.sleep(backoffMs(attempt))
            }
        }
    }

    private fun isRetryable(e: Exception): Boolean {
        val msg = e.message ?: ""
        if (msg.contains("Canceled") || e.javaClass.simpleName.contains("Canceled")) return false
        val http = Regex("HTTP (\\d{3})").find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (http != null) return http == 429 || http >= 500
        return true
    }

    private fun backoffMs(attempt: Int): Long = (300L * attempt).coerceAtMost(1500L)

    private fun <T> withRetry(block: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: Exception) {
                if (attempt >= maxRetries || !isRetryable(e)) throw e
                attempt++
                Thread.sleep(backoffMs(attempt))
            }
        }
    }

    /**
     * 模型列表候选端点（方案对齐 DSH listing.ts modelListingURL）：
     * ① origin + /models（DeepSeek 等，列表不在 /v1 路径下）；
     * ② baseURL + /models（OpenAI 等，列表在版本路径下）。
     */
    internal fun listingUrls(): List<String> {
        val base = baseUrl.trimEnd('/')
        val origin = runCatching {
            val uri = java.net.URI(base)
            "${uri.scheme}://${uri.host}" + (if (uri.port > 0) ":${uri.port}" else "")
        }.getOrDefault(base)
        return listOf("$origin/models", "$base/models").distinct()
    }

    /** 拉取供应商可用模型列表：origin 优先、失败逐个回退；短超时（5s）。 */
    fun listModels(): List<String> {
        var lastError: String? = null
        for (url in listingUrls()) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Accept", "application/json")
                    .apply { headers.forEach { (k, v) -> header(k, v) } }
                    .get()
                    .build()
                val listingClient = client.newBuilder()
                    .callTimeout(5, TimeUnit.SECONDS)
                    .build()
                listingClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return parseModelsBody(resp.body?.string().orEmpty())
                    }
                    lastError = "HTTP ${resp.code} @ $url"
                }
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} @ $url"
            }
        }
        error(lastError ?: "无法获取模型列表")
    }

    /** 纯函数：解析 /models 响应体（{"data":[{id}]}、{"models":[…]} 或裸数组），垃圾输入返回空表。 */
    internal fun parseModelsBody(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        val arr: JSONArray = runCatching {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("data") ?: obj.optJSONArray("models") ?: JSONArray()
                }
            }
        }.getOrDefault(JSONArray())
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.opt(i)
            val id = when (v) {
                is JSONObject -> v.optString("id")
                is String -> v
                else -> null
            } ?: continue
            if (id.isNotBlank()) out.add(id)
        }
        return out.distinct().sorted()
    }

    /** 纯函数：请求体构造（单测覆盖）。 */
    internal fun buildRequestBody(request: ChatRequest, stream: Boolean): JSONObject {
        val messages = JSONArray().apply {
            request.messages.forEach { m ->
                put(
                    JSONObject().apply {
                        put("role", m.role)
                        // W2 工具协议：tool 结果关联 + assistant tool_calls（协议直通）
                        m.toolCallId?.let { put("tool_call_id", it) }
                        m.toolCallsJson?.let { put("tool_calls", JSONArray(it)) }
                        if (m.images.isEmpty()) {
                            put("content", m.content)
                        } else {
                            put("content", JSONArray().apply {
                                if (m.content.isNotBlank()) {
                                    put(JSONObject().put("type", "text").put("text", m.content))
                                }
                                m.images.forEach { img ->
                                    put(
                                        JSONObject().put("type", "image_url")
                                            .put("image_url", JSONObject().put("url", ImageSupport.toOpenAiImageUrl(img))),
                                    )
                                }
                            })
                        }
                    },
                )
            }
        }
        val params = request.params
        return JSONObject().apply {
            put("model", request.modelConfigId ?: "")
            put("messages", messages)
            // W2 工具接入：tools 声明（空=省略键，纯对话行为不变）
            if (request.tools.isNotEmpty()) {
                put("tools", JSONArray().apply {
                    request.tools.forEach { td ->
                        put(
                            JSONObject().put("type", "function").put(
                                "function", JSONObject()
                                    .put("name", td.name)
                                    .put("description", td.description)
                                    .put("parameters", runCatching { JSONObject(td.parametersJson) }.getOrDefault(JSONObject())),
                            ),
                        )
                    }
                })
            }
            if (stream) {
                put("stream", true)
                put("stream_options", JSONObject().put("include_usage", true))
            }
            (params["temperature"] as? Number)?.let { put("temperature", it) }
            (params["top_p"] as? Number)?.let { put("top_p", it) }
            (params["max_tokens"] as? Number)?.let { put("max_tokens", it) }
            (params["stop"] as? String)?.let { put("stop", it) }
            (params["presence_penalty"] as? Number)?.let { put("presence_penalty", it) }
            (params["frequency_penalty"] as? Number)?.let { put("frequency_penalty", it) }
            (params["seed"] as? Number)?.let { put("seed", it) }
            // 供应商级额外参数（不覆盖标准项）
            extraParams.forEach { (k, v) -> if (!has(k)) runCatching { put(k, JSONObject.wrap(v)) } }
            // 自定义扩展参数（模型编辑页 extra JSON）：不覆盖上面的标准项，逐键合并
            (params["extra"] as? JSONObject)?.let { extra ->
                extra.keys().asSequence().forEach { k -> if (!has(k)) put(k, extra.get(k)) }
            }
            // ---- 思考参数（docs/providers.md §7）----
            val rParam = params["reasoning_param"] as? String
            val rLevel = params["reasoning_level"] as? String
            if (rParam != null && rLevel != null) {
                when (rParam) {
                    "reasoning_effort" -> if (rLevel != "off") put("reasoning_effort", rLevel)
                    "enable_thinking" -> put("enable_thinking", rLevel != "off")
                    "thinking" -> put(
                        "thinking",
                        JSONObject().put("type", if (rLevel == "off") "disabled" else "enabled"),
                    )
                    "reasoning" -> if (rLevel != "off") {
                        put("reasoning", JSONObject().put("effort", rLevel))
                    }
                }
            }
        }
    }

    /** SSE 单行解析结果。 */
    internal data class SseDelta(
        val content: String,
        val reasoning: String,
        val usage: Usage?,
        /** A-2：本行 tool_calls 片段（index 定位；arguments 跨行分片，需 accumulateToolCalls 聚合）。 */
        val toolCalls: List<ToolCallDelta> = emptyList(),
    )

    /** A-2：tool_calls 单行片段（OpenAI 流式协议 delta.tool_calls[].{index,id,function.{name,arguments}}）。 */
    internal data class ToolCallDelta(
        val index: Int,
        val id: String?,
        val name: String?,
        val arguments: String,
    )

    /** 纯函数：SSE 行解析（data: {...} / [DONE]），提取 content + reasoning_content|reasoning + usage。 */
    internal fun parseSseLine(line: String): SseDelta? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload == "[DONE]") return null
        return runCatching {
            val obj = JSONObject(payload)
            val choice = obj.optJSONArray("choices")?.optJSONObject(0)
            val delta = choice?.optJSONObject("delta")
            val message = choice?.optJSONObject("message")
            val content = str(delta, "content") ?: str(message, "content") ?: ""
            val reasoning = str(delta, "reasoning_content")
                ?: str(delta, "reasoning")
                ?: str(message, "reasoning_content")
                ?: ""
            // A-2：delta.tool_calls 片段提取（无 tool_calls 的行 → 空列表，行为不变）
            val toolCalls = delta?.optJSONArray("tool_calls")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val tc = arr.optJSONObject(i) ?: return@mapNotNull null
                    val fn = tc.optJSONObject("function")
                    ToolCallDelta(
                        index = tc.optInt("index", i),
                        id = str(tc, "id"),
                        name = str(fn, "name"),
                        arguments = str(fn, "arguments") ?: "",
                    )
                }
            } ?: emptyList()
            SseDelta(content, reasoning, parseUsage(obj.optJSONObject("usage")), toolCalls)
        }.getOrNull()
    }

    /** A-2：纯函数——按 index 聚合 tool_calls 片段（id/name 取首个非空；arguments 依到达顺序拼接；缺 id/name 的残缺调用丢弃）。 */
    internal fun accumulateToolCalls(fragments: List<ToolCallDelta>): List<ToolCall> {
        if (fragments.isEmpty()) return emptyList()
        val order = ArrayList<Int>()
        val idMap = HashMap<Int, String>()
        val nameMap = HashMap<Int, String>()
        val argMap = HashMap<Int, StringBuilder>()
        for (f in fragments) {
            if (!argMap.containsKey(f.index)) { order += f.index; argMap[f.index] = StringBuilder() }
            if (!f.id.isNullOrEmpty()) idMap.putIfAbsent(f.index, f.id)
            if (!f.name.isNullOrEmpty()) nameMap.putIfAbsent(f.index, f.name)
            argMap[f.index]!!.append(f.arguments)
        }
        return order.mapNotNull { idx ->
            val id = idMap[idx] ?: return@mapNotNull null
            val name = nameMap[idx] ?: return@mapNotNull null
            ToolCall(id = id, name = name, arguments = argMap[idx].toString())
        }
    }

    /** 纯函数：usage 解析（含 reasoning_tokens 明细）。 */
    internal fun parseUsage(obj: JSONObject?): Usage? {
        obj ?: return null
        return Usage(
            promptTokens = obj.optInt("prompt_tokens", -1).takeIf { it >= 0 },
            completionTokens = obj.optInt("completion_tokens", -1).takeIf { it >= 0 },
            reasoningTokens = obj.optJSONObject("completion_tokens_details")
                ?.optInt("reasoning_tokens", -1)?.takeIf { it >= 0 },
            totalTokens = obj.optInt("total_tokens", -1).takeIf { it >= 0 },
        )
    }

    internal fun parseNonStream(body: String): String {
        val obj = JSONObject(body)
        return obj.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content", "") ?: ""
    }

    /** A-2：纯函数——非流式响应全量解析（content + usage）；严格语义与 parseNonStream 一致（坏 JSON 抛）。 */
    internal fun parseNonStreamFull(body: String): GenerateResult {
        val obj = JSONObject(body)
        val content = obj.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content", "") ?: ""
        return GenerateResult(content, parseUsage(obj.optJSONObject("usage")))
    }

    private fun str(o: JSONObject?, key: String): String? {
        o ?: return null
        if (o.isNull(key)) return null
        return o.optString(key, "")
    }

    // ---- 网络执行 ----
    private fun OkHttpClient.newSseRequest(body: String, control: StreamControl): Sequence<SseDelta> =
        newCall(buildRequest(body)).also { activeCall.set(it) }.let { call ->
            sequence {
                control.ensureRunning()
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                    }
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            parseSseLine(line)?.let { yield(it) }
                        }
                    }
                }
            }
        }

    private fun OkHttpClient.buildRequest(body: String): Request =
        Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

    companion object {
        // 批次1：共享 base client——各消息的派生 client 复用同一连接池/Dispatcher，
        // keep-alive 生效，省去每轮 TCP+TLS 握手（降 TTFT）。超时按供应商 newBuilder 派生。
        private val baseClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        fun defaultClient(timeoutMs: Long = 120_000L): OkHttpClient = baseClient.newBuilder()
            .readTimeout(timeoutMs.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
            .build()
    }
}
