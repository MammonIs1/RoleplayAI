package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.Usage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference

/**
 * Anthropic Messages API 适配器（POST /v1/messages，stream=true SSE）。
 * 请求体构造 / 响应解析为纯函数，便于单测。
 */
class AnthropicProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = OpenAiCompatProvider.defaultClient(),
    private val maxRetries: Int = 0,
    private val apiVersion: String = "2023-06-01",
) : ModelProvider {

    internal val activeCall = AtomicReference<okhttp3.Call?>() // W0-12：internal 供取消语义单测注入 fake Call

    override val providerId: String = "anthropic"

    override fun cancel() { activeCall.getAndSet(null)?.cancel() }

    internal fun endpoint(): String {
        val base = baseUrl.trimEnd('/')
        return when {
            base.endsWith("/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }
    }

    internal fun buildRequestBody(request: ChatRequest, stream: Boolean): JSONObject {
        val systemParts = mutableListOf<String>()
        val messages = JSONArray()
        request.messages.forEach { m ->
            if (m.role == "system") {
                if (m.content.isNotBlank()) systemParts += m.content
            } else {
                val contentArr = JSONArray()
                if (m.content.isNotBlank()) {
                    contentArr.put(JSONObject().put("type", "text").put("text", m.content))
                }
                m.images.forEach { img ->
                    val b64 = ImageSupport.toBase64(img)
                    if (b64 != null) {
                        contentArr.put(
                            JSONObject().put("type", "image").put(
                                "source",
                                JSONObject().put("type", "base64").put("media_type", b64.first).put("data", b64.second),
                            ),
                        )
                    } else if (img.startsWith("http")) {
                        contentArr.put(
                            JSONObject().put("type", "image").put(
                                "source", JSONObject().put("type", "url").put("url", img),
                            ),
                        )
                    }
                }
                messages.put(
                    JSONObject().put("role", if (m.role == "assistant") "assistant" else "user")
                        .put("content", contentArr),
                )
            }
        }
        val params = request.params
        return JSONObject().apply {
            put("model", request.modelConfigId ?: "")
            put("max_tokens", (params["max_tokens"] as? Number)?.toInt() ?: 1024)
            if (systemParts.isNotEmpty()) put("system", systemParts.joinToString("\n\n"))
            put("messages", messages)
            if (stream) put("stream", true)
            (params["temperature"] as? Number)?.let { put("temperature", it) }
            (params["top_p"] as? Number)?.let { put("top_p", it) }
            (params["top_k"] as? Number)?.let { put("top_k", it) }
            (params["stop"] as? String)?.let { put("stop_sequences", JSONArray().put(it)) }
            (params["extra"] as? JSONObject)?.let { extra ->
                extra.keys().asSequence().forEach { k -> if (!has(k)) put(k, extra.get(k)) }
            }
        }
    }

    /** 纯函数：解析一次性响应 → (content, reasoning, usage)。 */
    internal fun parseResponse(body: String): Triple<String, String, Usage?> {
        val obj = JSONObject(body)
        val blocks = obj.optJSONArray("content") ?: JSONArray()
        val content = StringBuilder()
        val reasoning = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            when (b.optString("type")) {
                "text" -> content.append(b.optString("text", ""))
                "thinking" -> reasoning.append(b.optString("thinking", ""))
            }
        }
        val usage = Usage(
            promptTokens = obj.optJSONObject("usage")?.optInt("input_tokens", -1)?.takeIf { it >= 0 },
            completionTokens = obj.optJSONObject("usage")?.optInt("output_tokens", -1)?.takeIf { it >= 0 },
            reasoningTokens = null,
            totalTokens = null,
        ).takeIf {
            it.promptTokens != null || it.completionTokens != null
        }
        return Triple(content.toString(), reasoning.toString(), usage)
    }

    /** 解析 SSE data 行：返回 (contentDelta, reasoningDelta, usage 可选)。 */
    internal fun parseSseData(line: String): Triple<String, String, Usage?>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        return runCatching {
            val obj = JSONObject(payload)
            when (obj.optString("type")) {
                "content_block_delta" -> {
                    val delta = obj.optJSONObject("delta")
                    when (delta?.optString("type")) {
                        "text_delta" -> Triple(delta.optString("text", ""), "", null)
                        "thinking_delta" -> Triple("", delta.optString("thinking", ""), null)
                        else -> Triple("", "", null)
                    }
                }
                "message_start" -> {
                    val u = obj.optJSONObject("message")?.optJSONObject("usage")
                    Triple("", "", Usage(u?.optInt("input_tokens", -1)?.takeIf { it >= 0 }, null, null, null))
                }
                "message_delta" -> {
                    val u = obj.optJSONObject("usage")
                    Triple("", "", if (u != null) Usage(null, u.optInt("output_tokens", -1).takeIf { it >= 0 }, null, null) else null)
                }
                else -> Triple("", "", null)
            }
        }.getOrNull()
    }

    private fun requestBuilder(body: String): Request =
        Request.Builder()
            .url(endpoint())
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", apiVersion)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

    override fun generate(request: ChatRequest): String {
        val body = buildRequestBody(request, stream = false).toString()
        return withRetry {
            val call = client.newCall(requestBuilder(body)); activeCall.set(call)
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                parseResponse(resp.body?.string() ?: "").first
            }
        }
    }

    override fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult {
        val body = buildRequestBody(request, stream = true).toString()
        var attempt = 0
        while (true) {
            val content = StringBuilder(); val reasoning = StringBuilder()
            var usage: Usage? = null
            try {
                val call = client.newCall(requestBuilder(body)); activeCall.set(call)
                call.execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            parseSseData(line)?.let { (c, r, u) ->
                                if (c.isNotEmpty() || r.isNotEmpty()) {
                                    content.append(c); reasoning.append(r); onChunk(c, r)
                                }
                                if (u != null) {
                                    val old = usage
                                    usage = Usage(
                                        promptTokens = u.promptTokens ?: old?.promptTokens,
                                        completionTokens = u.completionTokens ?: old?.completionTokens,
                                        reasoningTokens = old?.reasoningTokens,
                                        totalTokens = old?.totalTokens,
                                    )
                                }
                            }
                        }
                    }
                }
                return StreamResult(content.toString(), reasoning.toString(), usage)
            } catch (e: Exception) {
                val started = content.isNotEmpty() || reasoning.isNotEmpty()
                if (started || attempt >= maxRetries) throw e
                attempt++
                Thread.sleep(300L * attempt)
            }
        }
    }

    private fun <T> withRetry(block: () -> T): T {
        var attempt = 0
        while (true) {
            try { return block() } catch (e: Exception) {
                if (attempt >= maxRetries) throw e
                attempt++
                Thread.sleep(300L * attempt)
            }
        }
    }
}
