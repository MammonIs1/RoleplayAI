package ai.roleplay.domain.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class SearchTemplateTest {

    @Test
    fun substituteEncodesQuery() {
        val out = SearchTemplate.substitute("?q={query}&key={key}", "你好 world", "SEC")
        assertEquals("?q=%E4%BD%A0%E5%A5%BD+world&key=SEC", out)
    }

    @Test
    fun buildUrlCombines() {
        val url = SearchTemplate.buildUrl("https://api.search.com/v1/", "/search", "?q={query}", "cat", "")
        assertEquals("https://api.search.com/v1/search?q=cat", url)
    }

    @Test
    fun resolvePathDottedAndIndexed() {
        val root = JSONObject("""{"web":{"results":[{"title":"T","url":"U"},{"title":"T2"}]}}""")
        assertEquals("T", SearchTemplate.resolvePath(root, "$.web.results[0].title"))
        assertEquals("T2", SearchTemplate.resolvePath(root, "web.results[1].title"))
        assertNull(SearchTemplate.resolvePath(root, "$.web.missing"))
        assertNull(SearchTemplate.resolvePath(root, "$.web.results[9].title"))
        assertEquals(root, SearchTemplate.resolvePath(root, "$"))
    }

    @Test
    fun parseResultsMapsFields() {
        val arr = JSONArray().apply {
            put(JSONObject("""{"title":"结果一","url":"https://a.com","content":"摘要一"}"""))
            put(JSONObject("""{"title":"结果二","url":"https://b.com","content":"摘要二"}"""))
            put(JSONObject("""{"nothing":true}"""))
        }
        val root = JSONObject().put("web", JSONObject().put("results", arr))
        val out = SearchTemplate.parseResults(root, "$.web.results", "title", "url", "content", 5)
        assertEquals(2, out.size) // 无 title/url 的条目被跳过
        assertEquals("结果一", out[0].title)
        assertEquals("https://a.com", out[0].url)
    }

    @Test
    fun parseResultsRespectsMax() {
        val arr = JSONArray().apply {
            repeat(10) { put(JSONObject("""{"title":"t$it","url":"u$it","content":"c"}""")) }
        }
        val out = SearchTemplate.parseResults(arr, "$", "title", "url", "content", 3)
        assertEquals(3, out.size)
    }

    @Test
    fun parseResultsHandlesMissingPath() {
        val root = JSONObject("""{"other":1}""")
        assertTrue(SearchTemplate.parseResults(root, "$.web.results", "title", "url", "content", 5).isEmpty())
    }
}