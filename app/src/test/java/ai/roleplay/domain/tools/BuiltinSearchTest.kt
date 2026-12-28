package ai.roleplay.domain.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * 内置兜底搜索测试——BingEngine 解析（程序化构造逼真 fixture：b_algo 块 + u=a1 URL-safe base64 跳转链接）
 * + BuiltinSearchProvider 路由/降级（HTTP 注入 fake）。
 */
class BuiltinSearchTest {

    /** 构造 Bing 跳转链接 href（u=a1<URL-safe base64>，&amp; 实体——与真实页面一致）。 */
    private fun bingHref(realUrl: String): String {
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(realUrl.toByteArray())
        return "https://www.bing.com/ck/a?!&amp;&amp;p=abc123&amp;u=a1$b64&amp;ntb=1"
    }

    private val engine = BingEngine()

    @Test
    fun decodeBingUrlExtractsRealUrl() {
        val real = "https://example.com/article?x=1"
        assertEquals(real, BingEngine.decodeBingUrl(bingHref(real)))
    }

    @Test
    fun decodeBingUrlPlainHttpPassesThrough() {
        assertEquals("https://direct.example.com/", BingEngine.decodeBingUrl("https://direct.example.com/"))
    }

    @Test
    fun decodeBingUrlBingWithoutParamIsNull() {
        assertNull(BingEngine.decodeBingUrl("https://www.bing.com/search?q=x"))
    }

    @Test
    fun parseBAlgoBlocksExtractsTitleUrlSnippet() {
        val url1 = "https://example.com/one"
        val url2 = "https://other.org/two"
        val html = """
            <ol id="b_results">
            <li class="b_algo"><h2><a href="${bingHref(url1)}" h="ID=serp">示例文章标题</a></h2>
            <div class="b_caption"><p>这是示例文章的片段摘要。</p></div></li>
            <li class="b_algo"><h2><a href="${bingHref(url2)}">第二条结果</a></h2><p>第二条片段。</p></li>
            </ol>
        """.trimIndent()
        val results = engine.parse(html, 5)
        assertEquals(2, results.size)
        assertEquals("示例文章标题", results[0].title)
        assertEquals(url1, results[0].url)
        assertEquals("这是示例文章的片段摘要。", results[0].snippet)
        assertEquals(url2, results[1].url)
    }

    @Test
    fun parseRealBingStructureFixture() {
        // 真实 Bing 结构 fixture（2026-12-28 本机实抓核验：python.org 结果）。
        // u=a1 base64 为真实数据：aHR0cHM6Ly93d3cucHl0aG9uLm9yZy8 → https://www.python.org/
        // 标题含嵌套 <strong>（cleanText 须剥离）；片段含日期前缀 + &#183; 实体（解码须正确）。
        val realHref = "https://www.bing.com/ck/a?!&amp;&amp;p=efe51378&amp;ptn=3&amp;ver=2&amp;u=a1aHR0cHM6Ly93d3cucHl0aG9uLm9yZy8&amp;ntb=1"
        val html = """
            <li class="b_algo" data-id iid=SERP.5346>
            <h2><a target="_blank" href="$realHref">Welcome to <strong>Python.org</strong></a></h2>
            <p>2013年5月8日 &nbsp;&#183; The mission of the Python Software Foundation is to promote and advance Python.</p>
            </li>
        """.trimIndent()
        val results = engine.parse(html, 5)
        assertEquals(1, results.size)
        assertEquals("https://www.python.org/", results[0].url)
        assertEquals("Welcome to Python.org", results[0].title) // 嵌套 strong 剥离
        assertTrue(results[0].snippet.contains("Python Software Foundation"))
    }

    @Test
    fun parseFallsBackToH2AnchorsWithoutBAlgo() {
        val url = "https://fallback.example.com/"
        val html = """<div><h2><a href="${bingHref(url)}">回落标题</a></h2></div>"""
        val results = engine.parse(html, 5)
        assertEquals(1, results.size)
        assertEquals("回落标题", results[0].title)
        assertEquals(url, results[0].url)
    }

    @Test
    fun parseDedupesByUrl() {
        val url = "https://dup.example.com/"
        val html = """
            <li class="b_algo"><h2><a href="${bingHref(url)}">A</a></h2></li>
            <li class="b_algo"><h2><a href="${bingHref(url)}">B</a></h2></li>
        """.trimIndent()
        assertEquals(1, engine.parse(html, 5).size)
    }

    @Test
    fun parseRespectsMaxResults() {
        val html = (1..5).joinToString("") { i ->
            """<li class="b_algo"><h2><a href="${bingHref("https://e$i.com/")}">标题$i</a></h2></li>"""
        }
        assertEquals(2, engine.parse(html, 2).size)
    }

    @Test
    fun providerSuccessViaInjectedHttp() = runBlocking {
        val url = "https://provider.example.com/"
        val html = """<li class="b_algo"><h2><a href="${bingHref(url)}">提供者标题</a></h2><p>片段</p></li>"""
        val provider = BuiltinSearchProvider(httpGet = { html })
        assertTrue(provider.available)
        val outcome = provider.search("测试", 5)
        assertTrue(outcome is SearchOutcome.Success)
        assertEquals(url, (outcome as SearchOutcome.Success).results[0].url)
    }

    @Test
    fun providerEmptyHtmlIsFailure() = runBlocking {
        val provider = BuiltinSearchProvider(httpGet = { "<html><body>无结果</body></html>" })
        val outcome = provider.search("测试", 5)
        assertTrue(outcome is SearchOutcome.Failure)
        assertTrue((outcome as SearchOutcome.Failure).message.contains("无结果"))
    }

    @Test
    fun providerHttpExceptionIsFailureNotThrow() = runBlocking {
        val provider = BuiltinSearchProvider(httpGet = { throw IllegalStateException("反爬拦截") })
        val outcome = provider.search("测试", 5)
        assertTrue(outcome is SearchOutcome.Failure)
        assertTrue((outcome as SearchOutcome.Failure).message.contains("反爬拦截"))
    }

    @Test
    fun multiEngineFirstFailsSecondSucceeds() = runBlocking {
        val url = "https://second.example.com/"
        val html = """<li class="b_algo"><h2><a href="${bingHref(url)}">第二引擎</a></h2></li>"""
        val failing = object : SearchEngine {
            override val id = "fail"; override val label = "失败引擎"
            override fun searchUrl(q: String) = "https://fail.example/"
            override fun parse(html: String, max: Int) = throw IllegalStateException("boom")
        }
        val provider = BuiltinSearchProvider(engines = listOf(failing, engine), httpGet = { html })
        val outcome = provider.search("测试", 5)
        assertTrue("首引擎失败应续试第二引擎", outcome is SearchOutcome.Success)
        assertEquals(url, (outcome as SearchOutcome.Success).results[0].url)
    }

    @Test
    fun decodeHtmlEntitiesHandlesCommonAndNumeric() {
        assertEquals("a & b", decodeHtmlEntities("a &amp; b"))
        assertEquals("<tag>", decodeHtmlEntities("&lt;tag&gt;"))
        assertEquals("it's", decodeHtmlEntities("it&#39;s"))
        assertEquals("中", decodeHtmlEntities("&#20013;"))
        assertEquals("A", decodeHtmlEntities("&#x41;"))
    }

    @Test
    fun cleanTextStripsTagsAndCollapses() {
        assertEquals("hello world", cleanText("<b>hello</b>   <i>world</i>"))
        assertFalse(cleanText("<script>x</script>real").contains("script"))
    }
}