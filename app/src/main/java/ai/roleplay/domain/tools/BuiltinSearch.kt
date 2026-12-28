package ai.roleplay.domain.tools

import kotlinx.coroutines.CancellationException
import java.util.Base64

/**
 * 内置兜底搜索引擎接口——可插拔（Bing/百度/…各一个实现；一个被反爬拦截不影响其他）。
 *
 * [searchUrl] 给出查询页 URL；[parse] 从返回 HTML 提取 [SearchResult] 列表（尽力而为：
 * 标题+URL 为核心，片段尽量提取；页面结构变化时只改对应引擎实现，不动路由层）。
 */
interface SearchEngine {
    val id: String
    val label: String
    fun searchUrl(query: String): String
    fun parse(html: String, maxResults: Int): List<SearchResult>
}

/**
 * Bing 网页搜索抓取引擎（2026-12-28 本机实测可用：结果在 <li class="b_algo"> 块，
 * 链接为 bing.com/ck/a 跳转包装，真实 URL 藏在 u=a1<base64> 参数；&amp; 实体需先解码）。
 *
 * 诚实边界：网页抓取属尽力而为（页面结构变化/反爬升级会失效——内置兜底层定位）；
 * 片段提取为邻近 <p> 启发式，可能缺失。正规替代是搜索 API 层（用户后续配置）。
 */
class BingEngine : SearchEngine {
    override val id = "bing"
    override val label = "Bing"

    override fun searchUrl(query: String): String =
        "https://www.bing.com/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") + "&count=10"

    override fun parse(html: String, maxResults: Int): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        val seen = mutableSetOf<String>()
        // 首选：b_algo 结果块（h2 标题链接 + 邻近 p 片段）；回落：裸 h2 锚点。
        val blocks = Regex("""<li class="b_algo"[^>]*>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(html).map { it.groupValues[1] }.toList()
        val sources: List<String> = if (blocks.isNotEmpty()) blocks
        else Regex("""<h2[^>]*>\s*<a\b[^>]*>.*?</a>\s*</h2>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(html).map { it.value }.toList()
        for (block in sources) {
            if (results.size >= maxResults) break
            // 标题链接显式锚定 <h2> 内（真实 Bing 核验：h2 前可能出现其他链接，须定位标题而非首个 a）
            val h2 = Regex("""<h2[^>]*>(.*?)</h2>""", RegexOption.DOT_MATCHES_ALL).find(block) ?: continue
            val anchor = Regex("""<a\b[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                .find(h2.groupValues[1]) ?: continue
            val url = decodeBingUrl(anchor.groupValues[1]) ?: continue
            if (!seen.add(url)) continue
            val title = cleanText(anchor.groupValues[2])
            val snippet = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.let { cleanText(it.groupValues[1]) } ?: ""
            if (title.isEmpty() && snippet.isEmpty()) continue
            results += SearchResult(title.ifEmpty { url }, url, snippet)
        }
        return results
    }

    companion object {
        /** bing.com/ck/a 跳转链接 → 真实 URL（u=a1<base64> 参数；先解 HTML 实体，再补 base64 padding）。 */
        internal fun decodeBingUrl(href: String): String? {
            val decoded = decodeHtmlEntities(href)
            val b64 = Regex("""u=a1([A-Za-z0-9_\-]+)""").find(decoded)?.groupValues?.get(1)
            if (b64 != null) {
                val normalized = b64.replace('-', '+').replace('_', '/')
                val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
                return runCatching { String(Base64.getDecoder().decode(padded), Charsets.UTF_8) }.getOrNull()
                    ?.takeIf { it.startsWith("http") }
            }
            return decoded.takeIf { it.startsWith("http") && !it.contains("bing.com") }
        }
    }
}

/** HTML 实体解码（&amp;/&lt;/&gt;/&quot;/&#39;/&nbsp; + 数字实体）——抓取解析的公共原语。 */
internal fun decodeHtmlEntities(s: String): String {
    if (!s.contains('&')) return s
    return s.replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
        m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
    }.replace(Regex("""&#(\d+);""")) { m ->
        m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
    }.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
}

/** 标签剥离 + 实体解码 + 空白规整——标题/片段/正文提取的公共原语。 */
internal fun cleanText(html: String): String =
    decodeHtmlEntities(Regex("""<[^>]+>""").replace(html, " "))
        .replace(Regex("""\s+"""), " ").trim()

/**
 * 内置兜底搜索提供方——免配置、恒可用；多引擎按序尝试，首个非空结果即返回（按 URL 去重合并）。
 *
 * HTTP 注入（[httpGet]）：生产走 OkHttp（容器组装），测试喂 HTML fixture。
 * 全部引擎失败/空 → [SearchOutcome.Failure]（诚实降级，路由器可继续尝试其他提供方）。
 */
class BuiltinSearchProvider(
    private val engines: List<SearchEngine> = listOf(BingEngine()),
    private val httpGet: suspend (String) -> String,
    private val defaultMaxResults: Int = 5,
) : SearchProvider {
    override val id = "builtin"
    override val kind = SearchProviderKind.BUILTIN
    override val label = "内置搜索（尽力而为）"
    override val available: Boolean = true

    override suspend fun search(query: String, maxResults: Int): SearchOutcome {
        val limit = maxResults.coerceIn(1, 20)
        val errors = mutableListOf<String>()
        for (engine in engines) {
            val outcome = try {
                val html = httpGet(engine.searchUrl(query))
                engine.parse(html, limit)
            } catch (ce: CancellationException) {
                throw ce // 取消透传纪律
            } catch (e: Exception) {
                errors += "${engine.label}：${(e.message ?: e.javaClass.simpleName).take(120)}"
                continue
            }
            if (outcome.isNotEmpty()) return SearchOutcome.Success(outcome.take(limit), System.currentTimeMillis())
            errors += "${engine.label}：无结果（可能被反爬拦截或页面结构变化）"
        }
        return SearchOutcome.Failure(errors.joinToString("；").take(300).ifEmpty { "内置搜索无结果" })
    }
}
