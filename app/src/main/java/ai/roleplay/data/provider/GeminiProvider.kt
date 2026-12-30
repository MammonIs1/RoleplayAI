package ai.roleplay.data.provider

import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.StreamControl
import ai.roleplay.domain.provider.StreamResult
import ai.roleplay.domain.provider.ToolCall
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

    override val supportsTools: Boolean = true // W2：Gemini 工具协议已接（functionDeclarations/functionCall/functionResponse；thoughtSignature 往返见硬化池登记）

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
            } else if (m.role == "tool" && m.toolName != null) {
                // W2：role=tool → functionResponse part（Gemini 基本形态按 name 匹配结果，无 id）
                contents.put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts", JSONArray().put(
                                JSONObject().put(
                                    "functionResponse", JSONObject()
                                        .put("name", m.toolName)
                                        .put("response", JSONObject().put("content", m.content)),
                                ),
                            ),
                        ),
                )
            } else {
                val parts = JSONArray()
                // W2：assistant tool_calls → functionCall parts（args 对象化；模型请求工具后回传）
                m.toolCallsJson?.let { tj ->
                    runCatching { JSONArray(tj) }.getOrNull()?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val fn = arr.optJSONObject(i)?.optJSONObject("function") ?: continue
                            val name = fn.optString("name", "")
                            if (name.isEmpty()) continue
                            val argsObj = runCatching { JSONObject(fn.optString("arguments", "{}")) }
                                .getOrDefault(JSONObject())
                            parts.put(JSONObject().put("functionCall", JSONObject().put("name", name).put("args", argsObj)))
                        }
                    }
                }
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
            // W2：tools 声明（functionDeclarations；空=省略键，纯对话行为不变）
            if (request.tools.isNotEmpty()) {
                put(
                    "tools", JSONArray().put(
                        JSONObject().put(
                            "functionDeclarations", JSONArray().apply {
                                request.tools.forEach { td ->
                                    put(
                                        JSONObject()
                                            .put("name", td.name)
                                            .put("description", td.description)
                                            .put("parameters", runCatching { JSONObject(td.parametersJson) }.getOrDefault(JSONObject())),
                                    )
                                }
                            },
                        ),
                    ),
                )
            }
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

    /** W2：SSE 事件（内容/推理/用量/工具调用片段 (name, argsJson)）。 */
    internal data class SseEvent(
        val content: String,
        val reasoning: String,
        val usage: Usage?,
        val functionCalls: List<Pair<String, String>> = emptyList(),
    )

    internal fun parseSseData(line: String): SseEvent? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching {
            val obj = JSONObject(payload)
            val (c, r) = parseResponse(obj.toString())
            SseEvent(c, r, parseUsage(obj.optJSONObject("usageMetadata")), parseFunctionCalls(obj))
        }.getOrNull()
    }

    /** W2：candidates[].content.parts[] 提取 functionCall（Gemini 基本形态无 call id——收集点合成 gc-N；结果按 name 匹配）。 */
    internal fun parseFunctionCalls(obj: JSONObject): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        runCatching {
            obj.optJSONArray("candidates")?.let { cands ->
                for (ci in 0 until cands.length()) {
                    cands.optJSONObject(ci)?.optJSONObject("content")?.optJSONArray("parts")?.let { parts ->
                        for (pi in 0 until parts.length()) {
                            val fc = parts.optJSONObject(pi)?.optJSONObject("functionCall") ?: continue
                            val name = fc.optString("name", "")
                            if (name.isEmpty()) continue
                            out += name to (fc.optJSONObject("args")?.toString() ?: "{}")
                        }
                    }
                }
            }
        }
        return out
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

    override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) =
        streamWithControl(request, StreamControl(), onChunk)

    override fun streamWithControl(request: ChatRequest, control: StreamControl, onChunk: (String, String) -> Unit): StreamResult {
        val body = buildRequestBody(request).toString()
        val req = Request.Builder()
            .url(endpoint(request.modelConfigId ?: "", stream = true))
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        var attempt = 0
        while (true) {
            val content = StringBuilder(); val reasoning = StringBuilder(); var usage: Usage? = null
            val funcalls = mutableListOf<Pair<String, String>>() // W2：functionCall 收集
            try {
                val call = client.newCall(req); activeCall.set(call)
                control.ensureRunning()
                call.execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            parseSseData(line)?.let { ev ->
                                if (ev.functionCalls.isNotEmpty()) control.toolStarted()
                                if (ev.content.isNotEmpty() || ev.reasoning.isNotEmpty()) {
                                    content.append(ev.content); reasoning.append(ev.reasoning); onChunk(ev.content, ev.reasoning)
                                }
                                ev.usage?.let { usage = it }
                                if (ev.functionCalls.isNotEmpty()) funcalls += ev.functionCalls // W2
                            }
                        }
                    }
                }
                // W2：functionCall → ToolCall（合成 id gc-N——Gemini 基本形态无 call id，结果按 name 匹配）
                return StreamResult(
                    content.toString(), reasoning.toString(), usage,
                    funcalls.mapIndexed { i, (name, args) -> ToolCall("gc-$i", name, args) },
                )
            } catch (e: Exception) {
                control.ensureRunning()
                val started = control.sawTool || content.isNotEmpty() || reasoning.isNotEmpty()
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
