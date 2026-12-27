package ai.roleplay.data.provider

import ai.roleplay.data.db.dao.ProviderDao
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 模型路由（docs/providers.md §3）。
 * - resolve：解析供应商+模型 → Resolved（含协议、自定义 Header、超时、重试、供应商级额外参数）。
 * - newProvider：按 protocol 构造适配器（openai_compat/custom → OpenAiCompat；gemini → Gemini；anthropic → Anthropic）。
 * - resolveChain：主配置 + fallbackConfigId 备用链（跳过停用/不可用，防环）。
 * 路由优先级（任务级 > Agent 级 > 角色级 > 会话级 > 默认）由调用方传 configId 决定。
 */
class ProviderRouter(
    private val dao: ProviderDao,
    private val cipher: SecretCipher,
) {

    data class Resolved(
        val providerId: String,
        val baseUrl: String,
        val model: String,
        val apiKey: String,
        val params: Map<String, Any?>,
        val protocol: String = "openai_compat",
        val headers: Map<String, String> = emptyMap(),
        val timeoutMs: Long = 120_000L,
        val maxRetries: Int = 0,
        val extraParams: Map<String, Any?> = emptyMap(),
    )

    data class TestResult(
        val success: Boolean,
        val latencyMs: Long?,
        val snippet: String?,
        val error: String?,
    )

    data class Target(val configId: String, val resolved: Resolved)

    /** 解析主配置及其备用链（fallbackConfigId），跳过不可用/停用的配置，最多 maxHops 个。 */
    fun resolveChain(configId: String, maxHops: Int = 4): List<Target> {
        val out = mutableListOf<Target>()
        val seen = mutableSetOf<String>()
        var current: String? = configId
        while (current != null && out.size < maxHops && seen.add(current)) {
            val resolved = resolve(current)
            if (resolved != null) out += Target(current, resolved)
            current = dao.getModelConfig(current)?.fallbackConfigId
        }
        return out
    }

    fun resolve(configId: String): Resolved? {
        val cfg = dao.getModelConfig(configId) ?: return null
        val prov = dao.getProvider(cfg.providerId) ?: return null
        if (!prov.enabled) return null
        val key = prov.apiKeyEnc?.let { runCatching { cipher.decrypt(it) }.getOrNull() } ?: ""
        return Resolved(
            providerId = prov.id,
            baseUrl = prov.baseUrl,
            model = cfg.model,
            apiKey = key,
            params = parseParams(cfg.paramsJson),
            protocol = prov.protocol,
            headers = parseStringMap(prov.headersJson),
            timeoutMs = prov.timeoutMs.coerceAtLeast(5_000L),
            maxRetries = prov.maxRetries.coerceAtLeast(0),
            extraParams = parseParams(prov.extraParamsJson),
        )
    }

    /** 按协议构造适配器（超时来自供应商 timeoutMs；Header/额外参数/重试一并传入）。 */
    fun newProvider(r: Resolved): ModelProvider {
        val client = OpenAiCompatProvider.defaultClient(r.timeoutMs)
        return when (r.protocol.lowercase()) {
            "gemini" -> GeminiProvider(r.baseUrl, r.apiKey, client, r.maxRetries)
            "anthropic" -> AnthropicProvider(r.baseUrl, r.apiKey, client, r.maxRetries)
            // Codex 交互式协议（Responses API）：身份头由 CodexIdentity 提供，
            // 供应商自定义 headers_json 作为 extraHeaders 合并（优先级最高）。
            "codex" -> CodexResponsesProvider(
                r.baseUrl, r.apiKey, client,
                identity = CodexIdentity(extraHeaders = r.headers),
                extraParams = r.extraParams,
                maxRetries = r.maxRetries,
            )
            else -> OpenAiCompatProvider(
                r.baseUrl, r.apiKey, client, r.headers, r.extraParams, r.maxRetries,
            )
        }
    }

    /** 连通性测试：最小请求 ping（max_tokens=8），记录耗时与返回片段。 */
    fun testConnection(configId: String): TestResult {
        val r = resolve(configId) ?: return TestResult(false, null, null, "模型配置或供应商不存在/已停用")
        return try {
            val t0 = System.nanoTime()
            val text = newProvider(r).generate(
                ChatRequest(
                    listOf(ChatMessage("user", "ping")),
                    modelConfigId = r.model,
                    params = mapOf("max_tokens" to 8),
                ),
            )
            TestResult(true, (System.nanoTime() - t0) / 1_000_000, text.take(80), null)
        } catch (e: Exception) {
            TestResult(false, null, null, e.message ?: e.javaClass.simpleName)
        }
    }

    /** 按供应商拉取模型列表（openai_compat/custom → /models 双端点；gemini → /v1beta/models；anthropic → /v1/models；codex → /models 尽力）。 */
    fun listModelsForProvider(providerId: String): List<String> {
        val p = dao.getProvider(providerId) ?: error("供应商不存在")
        val key = p.apiKeyEnc?.let { runCatching { cipher.decrypt(it) }.getOrNull() } ?: ""
        val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
        return when (p.protocol.lowercase()) {
            "gemini" -> {
                val base = p.baseUrl.trimEnd('/')
                val versioned = if (base.endsWith("/v1beta") || base.endsWith("/v1")) base else "$base/v1beta"
                val body = getJson(client, "$versioned/models", mapOf(), queryKey = key)
                val arr = JSONObject(body).optJSONArray("models") ?: return emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.optString("name")?.removePrefix("models/")?.ifBlank { null }
                }.distinct().sorted()
            }
            "anthropic" -> {
                val base = p.baseUrl.trimEnd('/')
                val versioned = if (base.endsWith("/v1")) base else "$base/v1"
                val body = getJson(
                    client, "$versioned/models",
                    mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
                )
                val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.optString("id")?.ifBlank { null }
                }.distinct().sorted()
            }
            // Codex：尽力带身份头 GET /models；服务方未开放该端点时失败，由用户手填 Model ID。
            "codex" -> {
                val identity = CodexIdentity(extraHeaders = parseStringMap(p.headersJson))
                val base = p.baseUrl.trimEnd('/')
                val url = if (base.endsWith("/models")) base else "$base/models"
                val hdrs = identity.baseHeaders() + mapOf(
                    "Authorization" to "Bearer $key",
                    "Accept" to "application/json",
                )
                OpenAiCompatProvider(base, key).parseModelsBody(getJson(client, url, hdrs))
            }
            else -> OpenAiCompatProvider(p.baseUrl, key).listModels()
        }
    }

    private fun getJson(client: OkHttpClient, url: String, headers: Map<String, String>, queryKey: String? = null): String {
        val full = if (queryKey != null) "$url?key=$queryKey" else url
        val req = Request.Builder().url(full).apply { headers.forEach { (k, v) -> addHeader(k, v) } }.get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseParams(json: String): Map<String, Any?> = runCatching {
        val obj = JSONObject(json)
        obj.keys().asSequence().associateWith { k -> obj.get(k) }
    }.getOrDefault(emptyMap())

    private fun parseStringMap(json: String): Map<String, String> = runCatching {
        val obj = JSONObject(json)
        obj.keys().asSequence().associateWith { k -> obj.optString(k) }.filterValues { it.isNotBlank() }
    }.getOrDefault(emptyMap())
}
