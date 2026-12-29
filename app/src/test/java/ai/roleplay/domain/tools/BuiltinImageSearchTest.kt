package ai.roleplay.domain.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-3b-3 · Bing 图片解析测试——m= 属性夹具按 2026-12-29 /images/async 端点实测结构构造
 * （HTML 实体编码 JSON：murl/purl/t/desc；本机实测键集 cid/cturl/desc/md5/mid/murl/purl/shkey/sid/t/turl）。
 */
class BuiltinImageSearchTest {

    /** 实测结构夹具：m="实体编码 JSON"。 */
    private fun mAttr(
        murl: String?,
        purl: String = "https://page.example/x",
        t: String = "标题A",
        desc: String? = "描述A",
    ): String {
        val sb = StringBuilder("{")
        if (murl != null) sb.append(""""murl":"$murl",""")
        sb.append(""""purl":"$purl","t":"$t"""")
        if (desc != null) sb.append(""","desc":"$desc"""")
        sb.append("}")
        // 模拟真实页面：& 与 " 实体编码
        return "m=\"" + sb.toString().replace("&", "&amp;").replace("\"", "&quot;") + "\""
    }

    @Test
    fun parsesBasicResults() {
        val html = "<div>${mAttr("https://img.example/a.jpg")}</div><div>${mAttr("https://img.example/b.jpg", t = "标题B", desc = null)}</div>"
        val r = BuiltinImageSearchProvider.parseImageResults(html, 10)
        assertEquals(2, r.size)
        assertEquals("https://img.example/a.jpg", r[0].imageUrl)
        assertEquals("https://page.example/x", r[0].pageUrl)
        assertEquals("标题A", r[0].title)
        assertEquals("描述A", r[0].description)
        assertNull("desc 缺失 → null（不虚构）", r[1].description)
    }

    @Test
    fun skipsMissingOrNonHttpMurl() {
        val html = "<div>${mAttr(null)}</div><div>${mAttr("ftp://img.example/a.jpg")}</div><div>${mAttr("https://img.example/ok.jpg")}</div>"
        val r = BuiltinImageSearchProvider.parseImageResults(html, 10)
        assertEquals(1, r.size)
        assertEquals("https://img.example/ok.jpg", r[0].imageUrl)
    }

    @Test
    fun dedupesByMurl() {
        val html = "<div>${mAttr("https://img.example/same.jpg")}</div><div>${mAttr("https://img.example/same.jpg", t = "重复")}</div>"
        val r = BuiltinImageSearchProvider.parseImageResults(html, 10)
        assertEquals(1, r.size)
        assertEquals("标题A", r[0].title) // 首现保留
    }

    @Test
    fun capsAtMaxResults() {
        val html = (1..5).joinToString("") { "<div>${mAttr("https://img.example/$it.jpg")}</div>" }
        val r = BuiltinImageSearchProvider.parseImageResults(html, 2)
        assertEquals(2, r.size)
    }

    @Test
    fun titleFallsBackToMurlWhenEmpty() {
        val html = "<div>${mAttr("https://img.example/a.jpg", t = "")}</div>"
        val r = BuiltinImageSearchProvider.parseImageResults(html, 10)
        assertEquals("https://img.example/a.jpg", r[0].title)
    }

    @Test
    fun malformedJsonSkippedNoThrow() {
        val html = """<div>m="{&quot;broken&quot;:truncated"</div><div>${mAttr("https://img.example/ok.jpg")}</div>"""
        val r = BuiltinImageSearchProvider.parseImageResults(html, 10)
        assertEquals(1, r.size) // 畸形 JSON 跳过，有效结果保留
        assertEquals("https://img.example/ok.jpg", r[0].imageUrl)
    }

    @Test
    fun emptyHtmlYieldsEmpty() {
        assertTrue(BuiltinImageSearchProvider.parseImageResults("<html></html>", 10).isEmpty())
    }

    @Test
    fun providerRejectsBlankQuery() = kotlinx.coroutines.runBlocking {
        val p = BuiltinImageSearchProvider(httpGet = { error("不应抓取") })
        val outcome = p.search("   ", 5)
        assertTrue(outcome is ImageSearchOutcome.Failure)
    }

    @Test
    fun providerHttpFailureBecomesFailureOutcome() = kotlinx.coroutines.runBlocking {
        val p = BuiltinImageSearchProvider(httpGet = { throw java.io.IOException("网络断开") })
        val outcome = p.search("猫", 5)
        assertTrue(outcome is ImageSearchOutcome.Failure)
        assertTrue((outcome as ImageSearchOutcome.Failure).message.contains("抓取失败"))
    }

    @Test
    fun providerUnparseableYieldsFailure() = kotlinx.coroutines.runBlocking {
        val p = BuiltinImageSearchProvider(httpGet = { "<html>反爬壳页</html>" })
        val outcome = p.search("猫", 5)
        assertTrue(outcome is ImageSearchOutcome.Failure)
        assertTrue((outcome as ImageSearchOutcome.Failure).message.contains("未解析到图片结果"))
    }
}