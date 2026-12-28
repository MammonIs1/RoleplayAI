package ai.roleplay.domain.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 阅读器模式提取结果（标题 + 干净正文）。 */
data class ReadableContent(val title: String, val text: String)

/**
 * 阅读器模式提取（纯函数，可单测）：剥离脚本/样式/导航/页脚等噪声标签 → 提取 <title> →
 * 剩余标签转空格 → 实体解码 → 空白规整。LLM 读「意义」而非「标记」，天然不怕页面结构变化。
 *
 * 诚实边界：启发式提取（非完整 Readability 算法），主正文判定从简；升级位=接入 Readability 库。
 */
internal fun extractReadable(html: String): ReadableContent {
    val title = Regex("""<title[^>]*>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1)?.let { cleanText(it) } ?: ""
    var body = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL).replace(html, "")
    for (tag in listOf("script", "style", "noscript", "svg", "nav", "header", "footer", "aside", "form", "iframe", "button")) {
        body = Regex("""<$tag\b[^>]*>.*?</$tag>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).replace(body, "")
        body = Regex("""<$tag\b[^>]*/?>""", RegexOption.IGNORE_CASE).replace(body, "")
    }
    val text = decodeHtmlEntities(Regex("""<[^>]+>""").replace(body, " "))
        .replace(Regex("""[ \t\f\r]+"""), " ")
        .replace(Regex("""\n\s*\n+"""), "\n")
        .trim()
    return ReadableContent(title, text)
}

/** web_fetch 结果。 */
sealed class WebFetchOutcome {
    data class Success(val url: String, val title: String, val text: String) : WebFetchOutcome()
    data class Failure(val message: String) : WebFetchOutcome()
}

/**
 * web_fetch——阅读器模式抓取任意网页 → 干净正文（喂给 LLM，token 高效且抗结构变化）。
 * 另供 [downloadHtml] 给内置搜索引擎取原始 HTML（解析结果链接/片段用，非提取正文）。
 *
 * 防护与 SearchExecutor 同款：SSRF（validatePublicUrl，仅 https + 公网）/ 2MB 上限 /
 * 整 Call 超时 / 手动重定向逐跳复验（≤3 跳）/ 取消钩子（consumeCancellable）。
 */
class WebFetcher {

    companion object {
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 // E-06 同款
        const val MAX_TEXT_CHARS = 12_000 // 正文截断（防上下文膨胀；完整内容可分页/分段抓取）
        const val MAX_REDIRECTS = 3
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false) // 手动跟随 + 逐跳 SSRF 复验
        .build()

    /**
     * 下载原始 HTML（SSRF 门 + 手动重定向逐跳复验 + 2MB 上限 + 取消钩子）。失败抛异常。
     * 内置搜索引擎经此取页面源码自行解析；[fetch] 经此取页面后做阅读器提取。
     */
    suspend fun downloadHtml(url: String): String = withContext(Dispatchers.IO) {
        validatePublicUrl(url) // SSRF 基础门（仅 https + 公网；与搜索同源防护）
        var current = Request.Builder().url(url).build()
        var hops = 0
        var html: String? = null
        while (html == null) {
            var redirect: String? = null
            val body: String? = client.newCall(current).consumeCancellable { r ->
                if (r.code in 300..399 && hops < MAX_REDIRECTS) {
                    redirect = r.header("Location")?.let { current.url.resolve(it)?.toString() }
                    if (redirect == null) readCappedBody(r) else null
                } else {
                    if (!r.isSuccessful) error("HTTP ${r.code}")
                    readCappedBody(r)
                }
            }
            val next = redirect
            if (next != null) {
                validatePublicUrl(next) // 逐跳复验（防重定向绕过 SSRF）
                current = current.newBuilder().url(next).build()
                hops++
            } else {
                html = body.orEmpty()
            }
        }
        html.orEmpty()
    }

    /** 阅读器模式抓取：[downloadHtml] + [extractReadable]，正文截断 [MAX_TEXT_CHARS]。 */
    suspend fun fetch(url: String): WebFetchOutcome = withContext(Dispatchers.IO) {
        runCatching {
            val readable = extractReadable(downloadHtml(url))
            WebFetchOutcome.Success(url, readable.title, readable.text.take(MAX_TEXT_CHARS))
        }.fold(
            onSuccess = { it },
            onFailure = {
                if (it is kotlinx.coroutines.CancellationException) throw it
                WebFetchOutcome.Failure((it.message ?: it.javaClass.simpleName).take(300))
            },
        )
    }

    /** 2MB 上限读取响应体（超限立即中止，防超大页面耗尽内存）。 */
    private fun readCappedBody(r: okhttp3.Response): String {
        val body = r.body?.let { b ->
            val ins = b.byteStream()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            var n: Int
            while (ins.read(buf).also { n = it } != -1) {
                total += n
                if (total > MAX_RESPONSE_BYTES) throw java.io.InterruptedIOException("页面超过 2MB 上限，已中止")
                out.write(buf, 0, n)
            }
            out.toString("UTF-8")
        }.orEmpty()
        return body
    }
}
