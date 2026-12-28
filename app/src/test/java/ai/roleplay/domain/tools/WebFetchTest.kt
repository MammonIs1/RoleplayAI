package ai.roleplay.domain.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 阅读器模式提取测试（纯函数 extractReadable——LLM 读「意义」而非「标记」的基石）。 */
class WebFetchTest {

    @Test
    fun extractsTitleAndMainText() {
        val html = """
            <html><head><title>测试页面标题</title><style>body{color:red}</style></head>
            <body><nav>导航 首页 关于</nav><h1>大标题</h1><p>正文第一段内容。</p>
            <script>var x = 1;</script><footer>页脚版权</footer></body></html>
        """.trimIndent()
        val r = extractReadable(html)
        assertEquals("测试页面标题", r.title)
        assertTrue(r.text.contains("大标题"))
        assertTrue(r.text.contains("正文第一段内容。"))
        assertFalse("脚本应被剥离", r.text.contains("var x"))
        assertFalse("样式应被剥离", r.text.contains("color:red"))
        assertFalse("页脚应被剥离", r.text.contains("页脚版权"))
    }

    @Test
    fun stripsNavigationAndHeader() {
        val html = """<html><body><header>站点头部</header><nav>菜单项</nav>
            <article><p>真正的正文在这里。</p></article></body></html>"""
        val r = extractReadable(html)
        assertTrue(r.text.contains("真正的正文在这里。"))
        assertFalse(r.text.contains("菜单项"))
    }

    @Test
    fun decodesEntitiesAndCollapsesWhitespace() {
        val html = "<html><body><p>内容 &amp; 符号</p>\n\n\n<p>第二段</p></body></html>"
        val r = extractReadable(html)
        assertTrue(r.text.contains("内容 & 符号"))
        assertFalse("连续空白应规整", r.text.contains("\n\n\n"))
    }

    @Test
    fun htmlWithoutTitleYieldsEmptyTitle() {
        val r = extractReadable("<html><body><p>无标题页面</p></body></html>")
        assertEquals("", r.title)
        assertTrue(r.text.contains("无标题页面"))
    }

    @Test
    fun commentsRemoved() {
        val r = extractReadable("<html><body><!-- 隐藏注释内容 --><p>可见正文</p></body></html>")
        assertFalse(r.text.contains("隐藏注释内容"))
        assertTrue(r.text.contains("可见正文"))
    }
}