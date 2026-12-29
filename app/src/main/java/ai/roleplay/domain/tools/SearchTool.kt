package ai.roleplay.domain.tools

import ai.roleplay.data.db.entity.ToolServiceEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** 搜索结果条目。 */
data class SearchResult(val title: String, val url: String, val snippet: String)

/**
 * T-TOOLS 一期：搜索服务执行器。
 *
 * 服务配置（tool_services 表）：
 * - requestTemplateJson: {"method":"GET","path":"/search","headers":{...},"queryTemplate":"?q={query}&key={key}","bodyTemplate":null}
 * - responseParseJson: {"resultsPath":"$.web.results","titlePath":"$.title","urlPath":"$.url","snippetPath":"$.content"}
 *
 * 安全：baseUrl 仅允许 https（SSRF 防护基础）；Key 由调用方解密传入；结果截断。
 */
object SearchTemplate {

    fun substitute(template: String?, query: String, key: String): String? =
        template?.replace("{query}", URLEncoder.encode(query, "UTF-8"))
            ?.replace("{key}", key)

    fun buildUrl(baseUrl: String, path: String?, queryTemplate: String?, query: String, key: String): String {
        val base = baseUrl.trimEnd('/')
        val p = (path ?: "").let { if (it.startsWith("/")) it else "/$it" }
        val q = substitute(queryTemplate, query, key).orEmpty()
        return base + p + q
    }

    /**
     * 简易 JSONPath：支持 "$.a.b"、"a.b"、"a.b[0].c"、通配 "*"（取数组全部元素的字段拼接由调用方处理）。
     * 返回 null 表示路径不存在。
     */
    fun resolvePath(root: Any?, path: String): Any? {
        var cleaned = path.trim()
        if (cleaned.startsWith("$.")) cleaned = cleaned.removePrefix("$.")
        else if (cleaned.startsWith("$")) cleaned = cleaned.removePrefix("$")
        if (cleaned.isEmpty()) return root
        var current: Any? = root
        // 按 . 与 [n] 分段解析
        val tokens = mutableListOf<String>()
        val sb = StringBuilder()
        for (ch in cleaned) {
            when {
                ch == '.' -> { if (sb.isNotEmpty()) { tokens += sb.toString(); sb.clear() } }
                ch == '[' -> { if (sb.isNotEmpty()) { tokens += sb.toString(); sb.clear() }; tokens += "[" }
                ch == ']' -> { tokens += "]" }
                else -> sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) tokens += sb.toString()
        for (tk in tokens) {
            current = when {
                tk == "[" -> continue
                tk == "]" -> continue
                tk.toIntOrNull() != null -> {
                    val arr = current as? JSONArray ?: return null
                    val idx = tk.toInt()
                    if (idx < 0 || idx >= arr.length()) return null else arr[idx]
                }
                current is JSONObject -> {
                    if (!current.has(tk) || current.isNull(tk)) return null else current.opt(tk)
                }
                else -> return null
            }
        }
        return current
    }

    /** resultsPath 指向数组 → 解析为条目列表；每项按 title/url/snippet 相对路径取值。 */
    fun parseResults(root: Any?, resultsPath: String, titlePath: String, urlPath: String, snippetPath: String, maxResults: Int): List<SearchResult> {
        val arr = resolvePath(root, resultsPath) as? JSONArray ?: return emptyList()
        val out = mutableListOf<SearchResult>()
        for (i in 0 until minOf(arr.length(), maxResults)) {
            val item = arr.opt(i) as? JSONObject ?: continue
            val title = resolvePath(item, titlePath)?.toString().orEmpty()
            val url = resolvePath(item, urlPath)?.toString().orEmpty()
            val snippet = resolvePath(item, snippetPath)?.toString().orEmpty().take(300)
            if (title.isBlank() && url.isBlank()) continue
            out += SearchResult(title.ifBlank { url }, url, snippet)
        }
        return out
    }
}

/** 执行结果。 */
sealed class SearchOutcome {
    data class Success(val results: List<SearchResult>, val durationMs: Long) : SearchOutcome()
    data class Failure(val message: String) : SearchOutcome()
}

class SearchExecutor {

    companion object { private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 } // E-06

    /** W0-07：手动重定向跟随——逐跳 validatePublicUrl，最多 3 跳。 */
    private suspend fun executeWithRedirects(
        req: Request, timeoutMs: Long, consume: (okhttp3.Response) -> SearchOutcome,
    ): SearchOutcome {
        var current = req
        var hops = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val call = client.newCall(current)
            call.timeout().timeout(timeoutMs.coerceIn(3_000L, 120_000L), TimeUnit.MILLISECONDS)
            var redirect: String? = null
            val outcome = call.consumeCancellable { resp ->
                if (resp.code in 300..399 && hops < 3) {
                    redirect = resp.header("Location")?.let { current.url.resolve(it)?.toString() }
                }
                if (redirect == null) consume(resp) else null
            }
            if (outcome != null) return outcome
            val next = checkNotNull(redirect)
            validatePublicUrl(next) // 逐跳复验（防重定向绕过 SSRF 防护）
            current = current.newBuilder().url(next).build()
            hops++
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false) // W0-07：禁自动重定向——手动跟随+逐跳安全校验
        .build()

    /**
     * @param apiKey 已解密的 Key（调用方负责 SecretCipher.decrypt）
     */
    suspend fun execute(service: ToolServiceEntity, apiKey: String?, query: String): SearchOutcome =
        withContext(Dispatchers.IO) {
            val t0 = System.currentTimeMillis()
            runCatching {
                // SSRF 基础防护：仅 https
                require(service.baseUrl.startsWith("https://")) { "搜索服务地址必须为 https" }
                // W0-07：目标地址校验（拦截 loopback/私网/link-local/云元数据/组播/ULA/CGNAT）
                validatePublicUrl(service.baseUrl)
                val req = buildRequest(service, apiKey, query)
                // W0-07：手动重定向（逐跳复验）；E-06：整 Call 超时生效
                executeWithRedirects(req, service.timeoutMs) { resp ->
                    // E-06 修复：响应体 2MB 上限，超限立即中止（防超大响应耗尽内存）
                    val body = resp.body?.let { b ->
                        val ins = b.byteStream()
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        var n: Int
                        while (ins.read(buf).also { n = it } != -1) {
                            total += n
                            if (total > MAX_RESPONSE_BYTES) throw java.io.InterruptedIOException("响应超过 2MB 上限，已中止")
                            out.write(buf, 0, n)
                        }
                        out.toString("UTF-8")
                    }.orEmpty()
                    if (!resp.isSuccessful) {
                        return@executeWithRedirects SearchOutcome.Failure("HTTP ${resp.code}：${body.take(200)}")
                    }
                    val root = Jparse(body)
                    val parse = runCatching { JSONObject(service.responseParseJson) }.getOrNull() ?: JSONObject()
                    val results = SearchTemplate.parseResults(
                        root = root,
                        resultsPath = parse.optString("resultsPath", "$"),
                        titlePath = parse.optString("titlePath", "title"),
                        urlPath = parse.optString("urlPath", "url"),
                        snippetPath = parse.optString("snippetPath", "snippet"),
                        maxResults = service.maxResults.coerceIn(1, 20),
                    )
                    SearchOutcome.Success(results, System.currentTimeMillis() - t0)
                }
            }.fold(
                onSuccess = { it as SearchOutcome },
                onFailure = { if (it is CancellationException) throw it
                    SearchOutcome.Failure(it.message ?: it.javaClass.simpleName) },
            )
        }

    private fun buildRequest(service: ToolServiceEntity, apiKey: String?, query: String): Request {
        val tmpl = runCatching { JSONObject(service.requestTemplateJson) }.getOrDefault(JSONObject())
        val method = tmpl.optString("method", "GET").uppercase()
        val key = apiKey.orEmpty()
        val url = SearchTemplate.buildUrl(service.baseUrl, tmpl.optString("path").ifBlank { null }, tmpl.optString("queryTemplate").ifBlank { null }, query, key)
        val headers = tmpl.optJSONObject("headers") ?: JSONObject()
        val builder = Request.Builder().url(url)
        headers.keys().forEach { h ->
            builder.addHeader(h, SearchTemplate.substitute(headers.optString(h), query, key) ?: headers.optString(h))
        }
        when (service.authMode) {
            "header_bearer" -> if (key.isNotEmpty()) builder.addHeader("Authorization", "Bearer $key")
            "header_x_key" -> if (key.isNotEmpty()) builder.addHeader("X-Api-Key", key)
            // query_param：Key 已由 {key} 占位符替换进 queryTemplate
            else -> Unit
        }
        val bodyTmpl = tmpl.optString("bodyTemplate").ifBlank { null }
        return when {
            method == "GET" -> builder.get()
            else -> {
                val body = if (bodyTmpl != null) {
                    SearchTemplate.substitute(bodyTmpl, query, key).orEmpty()
                } else {
                    JSONObject().put("query", query).put("api_key", key).toString()
                }
                builder.method(method, body.toRequestBody("application/json".toMediaType()))
            }
        }.build()
    }

    private fun Jparse(body: String): Any? =
        runCatching { JSONObject(body) }.getOrNull() ?: runCatching { JSONArray(body) }.getOrNull()
}
/**
 * W0-07 SSRF 防护：校验目标 URL——仅 https；DNS 解析后**全部**记录校验，拦截：
 * loopback / 私网（10/8、172.16/12、192.168/16、fec0::/10）/ link-local（169.254/16 含 AWS-GCP 元数据
 * 169.254.169.254、fe80::/10）/ 组播 / unspecified（0.0.0.0、::）/ IPv6 ULA fc00::/7（含 AWS fd00:ec2::254）/
 * CGNAT 100.64/10（含阿里云元数据 100.100.100.200）/ 0/8。
 * 残余风险（记录于 DECISIONS）：DNS 解析与建连之间的 TOCTOU（rebinding）——生产级加固需连接层 IP pinning，当前未做。
 * 局域网自建搜索后端（SearXNG 等）当前被拦截；服务级「允许内网」显式开关随 v13 迁移批次提供。
 */
internal fun validatePublicUrl(url: String) {
    val parsed = runCatching { url.toHttpUrl() }.getOrElse { throw IllegalArgumentException("无效 URL：$url") }
    require(parsed.scheme == "https") { "搜索服务地址必须为 https" }
    val host = parsed.host
    require(host.isNotBlank()) { "URL 缺少主机" }
    val addrs = runCatching { InetAddress.getAllByName(host) }
        .getOrElse { throw IllegalArgumentException("主机解析失败：$host") }
    require(addrs.isNotEmpty()) { "主机无解析结果：$host" }
    require(addrs.none { isBlockedAddress(it) }) { "地址被安全策略拦截（loopback/私网/link-local/云元数据/ULA/CGNAT）：$host" }
}

/**
 * N-3b-2（specs/04 §3.4，D-N3b-3 宽松白名单）：图片 src 的 SSRF 校验——
 * 与 validatePublicUrl 同一地址策略（loopback/私网/link-local/云元数据/ULA/CGNAT/0-8 拦截），
 * 但 **http 放行**（图片场景 http 常见；搜索服务的 https 强制是另一决策，不混用）。
 * 在 IO 线程调用（DNS 解析）；失败抛 IllegalArgumentException（调用方 runCatching → 诚实失败态）。
 */
internal fun validateImageUrl(url: String) {
    val parsed = runCatching { url.toHttpUrl() }.getOrElse { throw IllegalArgumentException("无效 URL：$url") }
    require(parsed.scheme == "http" || parsed.scheme == "https") { "图片地址仅支持 http/https：$url" }
    val host = parsed.host
    require(host.isNotBlank()) { "URL 缺少主机" }
    val addrs = runCatching { InetAddress.getAllByName(host) }
        .getOrElse { throw IllegalArgumentException("主机解析失败：$host") }
    require(addrs.isNotEmpty()) { "主机无解析结果：$host" }
    require(addrs.none { isBlockedAddress(it) }) { "地址被安全策略拦截（loopback/私网/link-local/云元数据/ULA/CGNAT）：$host" }
}

internal fun isBlockedAddress(addr: InetAddress): Boolean {
    if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress ||
        addr.isMulticastAddress || addr.isSiteLocalAddress
    ) return true
    val b = addr.address
    if (b.size == 4) {
        val a0 = b[0].toInt() and 0xFF
        val a1 = b[1].toInt() and 0xFF
        if (a0 == 100 && a1 in 64..127) return true // CGNAT 100.64/10（含阿里云元数据 100.100.100.200）
        if (a0 == 0) return true // 0/8「本网络」
    }
    if (b.size == 16) {
        val b0 = b[0].toInt() and 0xFF
        if (b0 == 0xFC || b0 == 0xFD) return true // IPv6 ULA fc00::/7（含 AWS fd00:ec2::254）
    }
    return false
}


/** 在 IO 线程执行，取消钩子覆盖连接和读取响应体的整个过程。 */
internal suspend fun <T> okhttp3.Call.consumeCancellable(consume: (okhttp3.Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        if (continuation.isActive) continuation.resumeWith(runCatching { execute().use(consume) })
    }
