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
 * Google Gemini 协议适配器（generateContent / streamGenerateContent?alt=sse）。
 * 请求体构造为纯函数（buildRequestBody / parseResponse / parseSseData），便于单测。
 */
class GeminiProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = OpenAiCompatProvider.defaultClient(),
    private val maxRetries: Int = 0,
) : ModelProvider {

    internal val activeCall = AtomicReference<okhttp3.Call?>() // W0-12：internal 供取消语义单测注入 fake Call

    override val providerId: String = "gemini"

    override fun cancel() { activeCall.getAndSet(null)?.cancel() }

    internal fun endpoint(model: String, stream: Boolean): String {
        val base = baseUrl.trimEnd('/')
        val versioned = if (base.endsWith("/v1beta") || base.endsWith("/v1")) base else "$base/v1beta"
        val action = if (stream) "streamGenerateContent?alt=sse" else "generateContent"
        val sep = if (action.contains("?")) "&" else "?"
        return "$versioned/models/$model:$action${sep}key=$apiKey"
    }

    internal fun buildRequestBody(request: ChatRequest): JSONObject {
        val systemParts = mutableListOf<String>()
        val contents = JSONArray()
        request.messages.forEach { m ->
            if (m.role == "system") {
                if (m.content.isNotBlank()) systemParts += m.content
            } else {
                val parts = JSONArray()
                if (m.content.isNotBlank()) parts.put(JSONObject().put("text", m.content))
                m.images.forEach { img ->
                    val b64 = ImageSupport.toBase64(img)
                    if (b64 != null) {
                        parts.put(
                            JSONObject().put("inline_data", JSONObject().put("mime_type", b64.first).put("data", b64.second)),
                        )
                    } else if (img.startsWith("http")) {
                        parts.put(
                            JSONObject().put("file_data", JSONObject().put("file_uri", img).put("mime_type", "image/jpeg")),
                        )
                    }
                }
                contents.put(
                    JSONObject()
                        .put("role", if (m.role == "assistant") "model" else "user")
                        .put("parts", parts),
                )
            }
        }
        val params = request.params
        val gen = JSONObject()
        (params["temperature"] as? Number)?.let { gen.put("temperature", it) }
        (params["top_p"] as? Number)?.let { gen.put("topP", it) }
        (params["max_tokens"] as? Number)?.let { gen.put("maxOutputTokens", it) }
        (params["top_k"] as? Number)?.let { gen.put("topK", it) }
        (params["stop"] as? String)?.let { gen.put("stopSequences", JSONArray().put(it)) }
        val extra = params["extra"] as? JSONObject
        extra?.keys()?.asSequence()?.forEach { k -> if (!gen.has(k)) gen.put(k, extra.get(k)) }

        return JSONObject().apply {
            if (systemParts.isNotEmpty()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemParts.joinToString("\n\n")))),
                )
            }
            put("contents", contents)
            if (gen.length() > 0) put("generationConfig", gen)
        }
    }

    /** 纯函数：解析一次性响应。 */
    internal fun parseResponse(body: String): Pair<String, String> {
        val obj = JSONObject(body)
        val parts = obj.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return "" to ""
        val content = StringBuilder()
        val reasoning = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            val text = p.optString("text", "")
            if (p.optBoolean("thought", false)) reasoning.append(text) else content.append(text)
        }
        return content.toString() to reasoning.toString()
    }

    internal fun parseUsage(obj: JSONObject?): Usage? {
        obj ?: return null
        return Usage(
            promptTokens = obj.optInt("promptTokenCount", -1).takeIf { it >= 0 },
            completionTokens = obj.optInt("candidatesTokenCount", -1).takeIf { it >= 0 },
            reasoningTokens = obj.optInt("thoughtsTokenCount", -1).takeIf { it >= 0 },
            totalTokens = obj.optInt("totalTokenCount", -1).takeIf { it >= 0 },
        )
    }

    internal fun parseSseData(line: String): Triple<String, String, Usage?>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching {
            val obj = JSONObject(payload)
            val (c, r) = parseResponse(obj.toString())
            Triple(c, r, parseUsage(obj.optJSONObject("usageMetadata")))
        }.getOrNull()
    }

    override fun generate(request: ChatRequest): String {
        val body = buildRequestBody(request).toString()
        return withRetry {
            val req = Request.Builder()
                .url(endpoint(request.modelConfigId ?: "", stream = false))
                .addHeader("Content-Type", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val call = client.newCall(req); activeCall.set(call)
            call.execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                parseResponse(resp.body?.string() ?: "").first
            }
        }
    }

    override fun stream(request: ChatRequest, onChunk: (content: String, reasoning: String) -> Unit): StreamResult {
        val body = buildRequestBody(request).toString()
        val req = Request.Builder()
            .url(endpoint(request.modelConfigId ?: "", stream = true))
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        var attempt = 0
        while (true) {
            val content = StringBuilder(); val reasoning = StringBuilder(); var usage: Usage? = null
            try {
                val call = client.newCall(req); activeCall.set(call)
                call.execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            parseSseData(line)?.let { (c, r, u) ->
                                if (c.isNotEmpty() || r.isNotEmpty()) {
                                    content.append(c); reasoning.append(r); onChunk(c, r)
                                }
                                u?.let { usage = it }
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
