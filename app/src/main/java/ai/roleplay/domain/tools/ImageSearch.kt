package ai.roleplay.domain.tools

import org.json.JSONObject

/**
 * N-3b-3 · 图片搜索领域件（specs/04 §3.3）——async-image query 来源解锁。
 *
 * 架构：ImageSearchProvider 接口（与 SearchProvider 同构：id/label/available/search），
 * BuiltinImageSearchProvider = Bing 图片兜底（/images/async 端点，2026-12-29 本机实测：
 * 静态页为 JS 壳不可解析，async 端点返回 m= 属性 JSON——murl 图片直链/purl 源页/t 标题/desc）。
 * 诚实边界（同 BuiltinSearchProvider 定位）：图片抓取属尽力而为（页面结构变化/反爬升级会失效）；
 * 正规替代=搜索 API image 端点（用户配置服务后扩展，接口已备）。
 *
 * 消费链：image_search 工具（SearchToolRegistry）→ 结果 resourcesJson(kind=image) →
 * 编排器登记钩子 → citations(kind=image)+bindings → 模型经 [ref:id] 引用 →
 * async-image ref 渲染（N-3b-2 lookup → JsxImage 加载 murl，validateImageUrl SSRF 守护）。
 */

/** 图片搜索结果。 */
data class ImageSearchResult(
    /** 图片直链（murl）——JsxImage 加载对象（N-3b-2 validateImageUrl 守护）。 */
    val imageUrl: String,
    /** 源页面（purl；可空——诚实，不虚构来源）。 */
    val pageUrl: String?,
    /** 标题（t；缺失回落图片直链）。 */
    val title: String,
    /** 描述（desc；可空）。 */
    val description: String? = null,
)

sealed class ImageSearchOutcome {
    data class Success(val results: List<ImageSearchResult>, val latencyMs: Long) : ImageSearchOutcome()
    data class Failure(val message: String) : ImageSearchOutcome()
}

interface ImageSearchProvider {
    val id: String
    val label: String
    val available: Boolean
    suspend fun search(query: String, maxResults: Int): ImageSearchOutcome
}

/**
 * Bing 图片兜底提供方（内置恒可用——零配置图片搜索，同 BuiltinSearchProvider 定位）。
 * httpGet 注入（WebFetcher.downloadHtml：SSRF/2MB/超时/重定向逐跳复验全在位）。
 */
class BuiltinImageSearchProvider(
    private val httpGet: suspend (String) -> String,
) : ImageSearchProvider {

    override val id = "bing-images"
    override val label = "Bing 图片"
    override val available = true

    override suspend fun search(query: String, maxResults: Int): ImageSearchOutcome {
        if (query.isBlank()) return ImageSearchOutcome.Failure("查询为空")
        val url = "https://www.bing.com/images/async?q=" +
            java.net.URLEncoder.encode(query, "UTF-8") +
            "&first=0&count=" + maxResults.coerceIn(1, 35) + "&mmasync=1"
        val html = runCatching { httpGet(url) }.getOrElse {
            return ImageSearchOutcome.Failure("图片搜索抓取失败：${(it.message ?: it.javaClass.simpleName).take(120)}")
        }
        val results = parseImageResults(html, maxResults)
        return if (results.isEmpty()) {
            ImageSearchOutcome.Failure("未解析到图片结果（页面结构变化或反爬——内置兜底为尽力而为）")
        } else {
            ImageSearchOutcome.Success(results, 0)
        }
    }

    companion object {
        /**
         * m= 属性 JSON 解析（/images/async 端点，2026-12-29 本机实测结构）：
         * m= 值为 HTML 实体编码 JSON——解码后取 murl（图片直链，必需；非 http(s) 跳过=诚实）/
         * purl（源页）/t（标题，缺失回落直链）/desc（描述）；murl 去重；maxResults 截断。
         */
        internal fun parseImageResults(html: String, maxResults: Int): List<ImageSearchResult> {
            val results = mutableListOf<ImageSearchResult>()
            val seen = mutableSetOf<String>()
            val ms = Regex("""m="([^"]+)"""").findAll(html).map { it.groupValues[1] }.toList()
            for (raw in ms) {
                if (results.size >= maxResults) break
                val json = runCatching { JSONObject(decodeHtmlEntities(raw)) }.getOrNull() ?: continue
                val murl = json.optString("murl")
                if (!murl.startsWith("http") || !seen.add(murl)) continue // 无直链/非 http/重复 → 跳过
                results += ImageSearchResult(
                    imageUrl = murl,
                    pageUrl = json.optString("purl").ifBlank { null },
                    title = json.optString("t").ifBlank { murl },
                    description = json.optString("desc").ifBlank { null },
                )
            }
            return results
        }
    }
}