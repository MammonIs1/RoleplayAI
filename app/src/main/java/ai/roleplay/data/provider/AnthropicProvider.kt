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

    override val supportsTools: Boolean = true // W2：Anthropic 工具协议已接（tools/tool_use/tool_result；真实 id 无合成）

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
            } else if (m.role == "tool" && m.toolName != null) {
                // W2：role=tool → tool_result block（tool_use_id 关联——Anthropic 提供真实 id）
                messages.put(
                    JSONObject().put("role", "user").put(
                        "content", JSONArray().put(
                            JSONObject()
                                .put("type", "tool_result")
                                .put("tool_use_id", m.toolCallId ?: "")
                                .put("content", m.content),
                        ),
                    ),
                )
            } else {
                val contentArr = JSONArray()
                // W2：assistant tool_calls → tool_use blocks（input=arguments 对象化）
                m.toolCallsJson?.let { tj ->
                    runCatching { JSONArray(tj) }.getOrNull()?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val tc = arr.optJSONObject(i) ?: continue
                            val fn = tc.optJSONObject("function") ?: continue
                            val name = fn.optString("name", "")
                            if (name.isEmpty()) continue
                            val inputObj = runCatching { JSONObject(fn.optString("arguments", "{}")) }.getOrDefault(JSONObject())
                            contentArr.put(
                                JSONObject()
                                    .put("type", "tool_use")
                                    .put("id", tc.optString("id", ""))
                                    .put("name", name)
                                    .put("input", inputObj),
                            )
                        }
                    }
                }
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
            // W2：tools 声明（input_schema；空=省略键，纯对话行为不变）
            if (request.tools.isNotEmpty()) {
                put("tools", JSONArray().apply {
                    request.tools.forEach { td ->
                        put(
                            JSONObject()
                                .put("name", td.name)
                                .put("description", td.description)
                                .put("input_schema", runCatching { JSONObject(td.parametersJson) }.getOrDefault(JSONObject())),
                        )
                    }
                })
            }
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
    /** W2：SSE 事件（文本/推理/用量/tool_use 片段）。 */
    internal data class SseEvent(
        val content: String,
        val reasoning: String,
        val usage: Usage?,
        val toolEvents: List<ToolUseEvent> = emptyList(),
    )

    /** W2：tool_use 片段事件（Start=新调用注册 id/name；ArgsDelta=arguments JSON 片段按 index 定位；累积在 stream 层完成）。 */
    internal sealed class ToolUseEvent {
        data class Start(val index: Int, val id: String, val name: String) : ToolUseEvent()
        data class ArgsDelta(val index: Int, val partialJson: String) : ToolUseEvent()
    }

    internal fun parseSseData(line: String): SseEvent? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        return runCatching {
            val obj = JSONObject(payload)
            when (obj.optString("type")) {
                "content_block_start" -> {
                    val cb = obj.optJSONObject("content_block")
                    if (cb?.optString("type") == "tool_use") {
                        SseEvent("", "", null, listOf(ToolUseEvent.Start(obj.optInt("index", 0), cb.optString("id", ""), cb.optString("name", ""))))
                    } else {
                        SseEvent("", "", null)
                    }
                }
                "content_block_delta" -> {
                    val delta = obj.optJSONObject("delta")
                    when (delta?.optString("type")) {
                        "text_delta" -> SseEvent(delta.optString("text", ""), "", null)
                        "thinking_delta" -> SseEvent("", delta.optString("thinking", ""), null)
                        "input_json_delta" -> SseEvent("", "", null, listOf(ToolUseEvent.ArgsDelta(obj.optInt("index", 0), delta.optString("partial_json", ""))))
                        else -> SseEvent("", "", null)
                    }
                }
                "message_start" -> {
                    val u = obj.optJSONObject("message")?.optJSONObject("usage")
                    SseEvent("", "", Usage(u?.optInt("input_tokens", -1)?.takeIf { it >= 0 }, null, null, null))
                }
                "message_delta" -> {
                    val u = obj.optJSONObject("usage")
                    SseEvent("", "", if (u != null) Usage(null, u.optInt("output_tokens", -1)?.takeIf { it >= 0 }, null, null) else null)
                }
                else -> SseEvent("", "", null)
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

    override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit) =
        streamWithControl(request, StreamControl(), onChunk)

    override fun streamWithControl(request: ChatRequest, control: StreamControl, onChunk: (String, String) -> Unit): StreamResult {
        val body = buildRequestBody(request, stream = true).toString()
        var attempt = 0
        while (true) {
            val content = StringBuilder(); val reasoning = StringBuilder()
            var usage: Usage? = null
            // W2：tool_use 累积（index 寻址：Start 注册 id/name；ArgsDelta 拼接 arguments 片段）
            val toolOrder = ArrayList<Int>()
            val toolIds = HashMap<Int, String>()
            val toolNames = HashMap<Int, String>()
            val toolArgs = HashMap<Int, StringBuilder>()
            try {
                val call = client.newCall(requestBuilder(body)); activeCall.set(call)
                control.ensureRunning()
                call.execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            parseSseData(line)?.let { ev ->
                                if (ev.toolEvents.isNotEmpty()) control.toolStarted()
                                if (ev.content.isNotEmpty() || ev.reasoning.isNotEmpty()) {
                                    content.append(ev.content); reasoning.append(ev.reasoning); onChunk(ev.content, ev.reasoning)
                                }
                                if (ev.usage != null) {
                                    val old = usage
                                    usage = Usage(
                                        promptTokens = ev.usage.promptTokens ?: old?.promptTokens,
                                        completionTokens = ev.usage.completionTokens ?: old?.completionTokens,
                                        reasoningTokens = old?.reasoningTokens,
                                        totalTokens = old?.totalTokens,
                                    )
                                }
                                for (te in ev.toolEvents) {
                                    when (te) {
                                        is ToolUseEvent.Start -> {
                                            if (te.index !in toolArgs) toolOrder += te.index
                                            toolIds[te.index] = te.id
                                            toolNames[te.index] = te.name
                                            toolArgs.getOrPut(te.index) { StringBuilder() }
                                        }
                                        is ToolUseEvent.ArgsDelta -> {
                                            if (te.index !in toolArgs) { toolOrder += te.index; toolArgs[te.index] = StringBuilder() }
                                            toolArgs[te.index]!!.append(te.partialJson)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // W2：tool_use → ToolCall（Anthropic 提供真实 id，无需合成）
                return StreamResult(
                    content.toString(), reasoning.toString(), usage,
                    toolOrder.mapNotNull { i ->
                        val id = toolIds[i] ?: return@mapNotNull null
                        val args = toolArgs[i]?.toString().orEmpty()
                        ToolCall(id, toolNames[i] ?: "", if (args.isEmpty()) "{}" else args)
                    },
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
