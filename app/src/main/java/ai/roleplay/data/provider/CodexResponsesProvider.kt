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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Codex 交互式协议（OpenAI Responses API）供应商适配器（docs/providers-codex.md）。
 *
 * 与 [OpenAiCompatProvider]（/chat/completions）并列的独立协议实现，互不影响：
 * - 端点：`{baseUrl}/responses`（服务方开放 `/v1/responses`，baseUrl 通常填到 `/v1`）。
 * - 请求体：Responses API 格式（`input` 数组而非 `messages`；`max_output_tokens` 等）。
 * - 流式：解析 Responses SSE 事件（`response.output_text.delta` 等），而非 chat 的 `choices[].delta`。
 * - 身份头：由 [CodexIdentity] 提供（originator / User-Agent / session / installation 等）。
 * - 动态头：`x-codex-turn-state` 从响应头捕获并在后续请求回放（粘性路由，源自官方 client.rs）。
 *
 * 工具调用：协议层支持——请求可带 `tools`、输入可含 `function_call_output`（经
 * `params["input_items"]` 透传），响应可解析 `function_call`。完整的工具编排属领域层，
 * 当前聊天流程未启用，本适配器只做协议兼容，不改动 Agent 执行逻辑。
 */
class CodexResponsesProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = defaultClient(),
    private val identity: CodexIdentity = CodexIdentity(),
    private val extraParams: Map<String, Any?> = emptyMap(),
    private val maxRetries: Int = 0,
) : ModelProvider {

    override val providerId: String = "codex"

    /** 进行中的请求，供「停止生成」取消。 */
    internal val activeCall = AtomicReference<okhttp3.Call?>() // W0-12：internal 供取消语义单测注入 fake Call

    override val supportsTools: Boolean = true // W2：Responses API 工具接线完成（tools/function_call/function_call_output；真实 call_id）

    /** `x-codex-turn-state` 粘性路由令牌：从响应头捕获，后续请求回放（官方 client.rs 行为）。 */
    private val turnState = AtomicReference<String?>(null)

    override fun cancel() {
        activeCall.getAndSet(null)?.cancel()
    }

    override fun generate(request: ChatRequest): String {
        val body = buildRequestBody(request, stream = false).toString()
        return withRetry {
            val call = client.newCall(client.buildRequest(body, stream = false))
            activeCall.set(call)
            call.execute().use { resp ->
                captureTurnState(resp)
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
                parseNonStream(resp.body?.string() ?: "")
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
            val toolCallsAcc = mutableListOf<FunctionCall>() // W2：completed 事件工具调用收集
            var failure: String? = null
            // 有的代理只发 done 事件不发 delta：sawContentDelta 用于去重（delta 已收则忽略 done 全文）。
            var sawContentDelta = false
            try {
                client.newSseRequest(body, stream = true, control).forEach { event ->
                    if (event.type.startsWith("response.function_call_arguments.") ||
                        event.obj.optJSONObject("item")?.optString("type") == "function_call"
                    ) control.toolStarted()
                    when (val effect = effectOf(event)) {
                        is Effect.ContentDelta -> {
                            sawContentDelta = true
                            content.append(effect.text)
                            onChunk(effect.text, "")
                        }
                        is Effect.ReasoningDelta -> {
                            reasoning.append(effect.text)
                            onChunk("", effect.text)
                        }
                        is Effect.TextDone -> {
                            if (!sawContentDelta && effect.text.isNotEmpty()) {
                                content.append(effect.text)
                                onChunk(effect.text, "")
                            }
                        }
                        is Effect.Completed -> {
                            effect.usage?.let { usage = it }
                            if (effect.functionCalls.isNotEmpty()) {
                                control.toolStarted()
                                toolCallsAcc += effect.functionCalls
                            }
                        }
                        is Effect.Failed -> failure = effect.message
                        Effect.Ignored -> Unit
                    }
                }
                failure?.let { error(it) }
                // W2：Responses API 提供真实 call_id（无合成）
                return StreamResult(
                    content.toString(), reasoning.toString(), usage,
                    toolCallsAcc.map { ToolCall(it.callId, it.name, it.arguments) },
                )
            } catch (e: Exception) {
                control.ensureRunning()
                val started = control.sawTool || content.isNotEmpty() || reasoning.isNotEmpty() || usage != null
                if (started || attempt >= maxRetries || !isRetryable(e)) throw e
                attempt++
                Thread.sleep(backoffMs(attempt))
            }
        }
    }

    // ---- 请求构造（纯函数，单测覆盖） ----

    /** Responses 端点：baseUrl 已以 /responses 结尾则原样，否则追加 /responses。 */
    internal fun endpointUrl(): String {
        val base = baseUrl.trimEnd('/')
        return if (base.endsWith("/responses")) base else "$base/responses"
    }

    /**
     * 请求体构造。`input` 为 Responses API 的消息项数组；
     * 若 `params["input_items"]` 提供原始项数组（含 function_call_output 等）则直接透传。
     */
    internal fun buildRequestBody(request: ChatRequest, stream: Boolean): JSONObject {
        val body = JSONObject()
        body.put("model", request.modelConfigId ?: "")
        body.put("input", buildInput(request))
        if (stream) body.put("stream", true)
        val params = request.params
        (params["temperature"] as? Number)?.let { body.put("temperature", it) }
        (params["top_p"] as? Number)?.let { body.put("top_p", it) }
        // Responses API 用 max_output_tokens（非 chat 的 max_tokens）
        (params["max_tokens"] as? Number)?.let { body.put("max_output_tokens", it) }
        // 工具定义（协议层支持；编排属领域层）
        val passthroughTools = params["tools"] as? JSONArray
        when {
            passthroughTools != null -> body.put("tools", passthroughTools) // 原始透传优先
            request.tools.isNotEmpty() -> body.put( // W2：request.tools → Responses API 扁平声明
                "tools", JSONArray().apply {
                    request.tools.forEach { td ->
                        put(
                            JSONObject()
                                .put("type", "function")
                                .put("name", td.name)
                                .put("description", td.description)
                                .put("parameters", runCatching { JSONObject(td.parametersJson) }.getOrDefault(JSONObject())),
                        )
                    }
                },
            )
        }
        // 思考档位 → reasoning.effort
        val rParam = params["reasoning_param"] as? String
        val rLevel = params["reasoning_level"] as? String
        if (rParam == "reasoning_effort" && rLevel != null && rLevel != "off") {
            body.put("reasoning", JSONObject().put("effort", rLevel))
        }
        // 供应商级额外参数（不覆盖标准项）
        extraParams.forEach { (k, v) -> if (!body.has(k)) runCatching { body.put(k, JSONObject.wrap(v)) } }
        // 模型级 extra JSON：逐键合并且不覆盖标准项
        (params["extra"] as? JSONObject)?.let { extra ->
            extra.keys().asSequence().forEach { k -> if (!body.has(k)) body.put(k, extra.get(k)) }
        }
        // Codex CLI 总是 store:false（无状态请求，client.rs:1559）；如需 store 可由 extra/extraParams 覆盖
        if (!body.has("store")) body.put("store", false)
        // 诊断日志：确认 wire 上 input 条目数与模型（排查「编辑后上下文未更新」）。
        runCatching {
            android.util.Log.i(
                "CtxDebug",
                "codex req: stream=$stream model=${body.optString("model")} inputItems=${body.optJSONArray("input")?.length()}",
            )
        }
        return body
    }

    /** ChatMessage 列表 → Responses `input` 项数组。 */
    internal fun buildInput(request: ChatRequest): JSONArray {
        // 高级透传：原始 input 项（function_call / function_call_output 等工具结果回传）
        (request.params["input_items"] as? JSONArray)?.let { return it }
        val input = JSONArray()
        request.messages.forEach { m ->
            // W2：role=tool → function_call_output 项（call_id 关联——Responses API 协议）
            if (m.role == "tool" && m.toolCallId != null) {
                input.put(
                    JSONObject()
                        .put("type", "function_call_output")
                        .put("call_id", m.toolCallId)
                        .put("output", m.content),
                )
                return@forEach
            }
            // W2：assistant toolCallsJson → function_call 项（回传上下文，模型可见自己的工具请求）
            m.toolCallsJson?.let { tj ->
                runCatching { JSONArray(tj) }.getOrNull()?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val tc = arr.optJSONObject(i) ?: continue
                        val fn = tc.optJSONObject("function") ?: continue
                        val name = fn.optString("name", "")
                        if (name.isEmpty()) continue
                        input.put(
                            JSONObject()
                                .put("type", "function_call")
                                .put("call_id", tc.optString("id", ""))
                                .put("name", name)
                                .put("arguments", fn.optString("arguments", "{}")),
                        )
                    }
                }
            }
            val parts = JSONArray()
            if (m.content.isNotBlank()) {
                val textType = if (m.role.equals("assistant", true)) "output_text" else "input_text"
                parts.put(JSONObject().put("type", textType).put("text", m.content))
            }
            m.images.forEach { img ->
                parts.put(
                    JSONObject().put("type", "input_image")
                        .put("image_url", ImageSupport.toOpenAiImageUrl(img)),
                )
            }
            if (parts.length() == 0) return@forEach
            input.put(
                JSONObject().put("type", "message").put("role", m.role).put("content", parts),
            )
        }
        return input
    }

    /** 汇总本次请求实际发送的全部头（含身份头与 turn-state 回放），便于审计与单测。 */
    internal fun requestHeaders(stream: Boolean): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        m["Authorization"] = "Bearer $apiKey"
        m["Content-Type"] = "application/json"
        m["Accept"] = if (stream) "text/event-stream" else "application/json"
        m.putAll(identity.baseHeaders())
        val ts = turnState.get()
        if (ts != null && identity.extraHeaders["x-codex-turn-state"] == null) {
            m["x-codex-turn-state"] = ts
        }
        return m
    }

    // ---- SSE / 响应解析（纯函数，单测覆盖） ----

    internal data class SseEvent(val type: String, val obj: JSONObject)

    /** 解析 SSE `data:` 行；以 JSON 的 `type` 字段区分事件（Responses 规范）。 */
    internal fun parseSseLine(line: String): SseEvent? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        val obj = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        val type = obj.optString("type")
        if (type.isEmpty()) return null
        return SseEvent(type, obj)
    }

    /** SSE 事件的处理效果（纯函数 [effectOf] 的返回，便于单测分发逻辑）。 */
    internal sealed class Effect {
        data class ContentDelta(val text: String) : Effect()
        data class ReasoningDelta(val text: String) : Effect()
        /** done 事件携带的全文（部分代理不发增量 delta，只发 done）。 */
        data class TextDone(val text: String) : Effect()
        data class Completed(val usage: Usage?, val functionCalls: List<FunctionCall> = emptyList()) : Effect()
        data class Failed(val message: String) : Effect()
        object Ignored : Effect()
    }

    /** 把单个 Responses SSE 事件映射为处理效果（正文/推理增量、完成用量、失败）。 */
    internal fun effectOf(event: SseEvent): Effect = when (event.type) {
        // 正文增量
        "response.output_text.delta" -> {
            val d = event.obj.optString("delta")
            if (d.isNotEmpty()) Effect.ContentDelta(d) else Effect.Ignored
        }
        // 部分代理/网关的正文增量事件名变体
        "response.text.delta" -> {
            val d = event.obj.optString("delta")
            if (d.isNotEmpty()) Effect.ContentDelta(d) else Effect.Ignored
        }
        // done 事件携带全文：流里若从未收到 delta，用它兜底（防空回）。
        "response.output_text.done", "response.text.done" -> {
            val t = event.obj.optString("text")
            if (t.isNotEmpty()) Effect.TextDone(t) else Effect.Ignored
        }
        // 推理增量（不同后端事件名可能为 reasoning_summary_text / reasoning_text）
        "response.reasoning_summary_text.delta",
        "response.reasoning_text.delta",
        -> {
            val d = event.obj.optString("delta")
            if (d.isNotEmpty()) Effect.ReasoningDelta(d) else Effect.Ignored
        }
        // 完成：取用量
        "response.completed" -> {
            val resp = event.obj.optJSONObject("response")
            Effect.Completed(
                parseUsage(resp?.optJSONObject("usage")),
                // W2：completed 事件全量 output 中的工具调用（复用 parseFunctionCalls——response 对象含 output 数组）
                parseFunctionCalls(resp?.toString() ?: "{}"),
            )
        }
        // 失败 / 不完整
        "response.failed", "response.incomplete" -> Effect.Failed(extractResponseError(event.obj))
        // 顶层错误事件
        "error" -> Effect.Failed(
            event.obj.optJSONObject("error")?.optString("message")?.ifBlank { null }
                ?: event.obj.optString("message").ifBlank { "error" },
        )
        else -> Effect.Ignored
    }

    /** 非流式响应 → 正文全文（汇总 output 中 message 项的文本部分）。 */
    internal fun parseNonStream(body: String): String {
        val obj = JSONObject(body)
        obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }?.let { error(it) }
        val output = obj.optJSONArray("output") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            if (item.optString("type") != "message") continue
            val content = item.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.optJSONObject(j) ?: continue
                val t = part.optString("type")
                if (t == "output_text" || t == "text") sb.append(part.optString("text"))
            }
        }
        return sb.toString()
    }

    /** 非流式响应中的工具调用项（协议层支持；编排属领域层）。 */
    internal fun parseFunctionCalls(body: String): List<FunctionCall> {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val output = obj.optJSONArray("output") ?: return emptyList()
        val calls = mutableListOf<FunctionCall>()
        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            if (item.optString("type") == "function_call") {
                calls.add(
                    FunctionCall(
                        callId = item.optString("call_id"),
                        name = item.optString("name"),
                        arguments = item.optString("arguments"),
                    ),
                )
            }
        }
        return calls
    }

    internal data class FunctionCall(val callId: String, val name: String, val arguments: String)

    /** Responses usage → 应用内 Usage（input/output/total/reasoning_tokens）。 */
    internal fun parseUsage(obj: JSONObject?): Usage? {
        obj ?: return null
        val input = obj.optInt("input_tokens", -1)
        val output = obj.optInt("output_tokens", -1)
        val total = obj.optInt("total_tokens", -1)
        val reasoning = obj.optJSONObject("output_tokens_details")
            ?.optInt("reasoning_tokens", -1)?.takeIf { it >= 0 }
        return Usage(
            promptTokens = if (input >= 0) input else null,
            completionTokens = if (output >= 0) output else null,
            reasoningTokens = reasoning,
            totalTokens = if (total >= 0) total else null,
        )
    }

    private fun extractResponseError(obj: JSONObject): String {
        val resp = obj.optJSONObject("response")
        val msg = resp?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: resp?.optString("incomplete_details")?.takeIf { it.isNotBlank() && it != "{}" }
            ?: obj.optString("message")
        return msg.ifBlank { obj.optString("type", "response error") }
    }

    // ---- 网络执行 ----

    private fun OkHttpClient.newSseRequest(body: String, stream: Boolean, control: StreamControl): Sequence<SseEvent> =
        newCall(buildRequest(body, stream)).also { activeCall.set(it) }.let { call ->
            sequence {
                control.ensureRunning()
                call.execute().use { resp ->
                    captureTurnState(resp)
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

    private fun OkHttpClient.buildRequest(body: String, stream: Boolean): Request {
        val builder = Request.Builder().url(endpointUrl())
        requestHeaders(stream).forEach { (k, v) -> if (v.isNotEmpty()) builder.addHeader(k, v) }
        return builder.post(body.toRequestBody("application/json".toMediaType())).build()
    }

    private fun captureTurnState(resp: okhttp3.Response) {
        resp.header("x-codex-turn-state")?.takeIf { it.isNotBlank() }?.let { turnState.set(it) }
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

    companion object {
        fun defaultClient(timeoutMs: Long = 120_000L): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(timeoutMs.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
            .build()
    }
}
