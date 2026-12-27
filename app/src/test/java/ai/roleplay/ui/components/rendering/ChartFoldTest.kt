package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 图表/文件/链接块的 FoldParser 分类测试（2026-12-27 用户需求）。 */
class ChartFoldTest {

    @Test
    fun chartFenceBecomesChartKind() {
        val content = """
前置文本
```chart
{"type":"line","categories":["a"],"series":[{"name":"s","values":[1,2]}]}
```
后置文本
""".trimIndent()
        val segs = FoldParser.parse(content, "t")
        val kinds = segs.map { it.kind }
        assertTrue("应含 CHART：$kinds", kinds.contains(FoldParser.Kind.CHART))
        val chart = segs.first { it.kind == FoldParser.Kind.CHART }
        assertTrue("标题应含类型：${chart.title}", chart.title.contains("line"))
        assertTrue("前后文本保留", kinds.contains(FoldParser.Kind.TEXT))
    }

    @Test
    fun fileFenceBecomesFileKind() {
        val content = """
```file
{"name":"backup.json","type":"json","size":"1 MB"}
```
""".trimIndent()
        val segs = FoldParser.parse(content, "t")
        assertEquals(FoldParser.Kind.FILE, segs.first { it.kind == FoldParser.Kind.FILE }.kind)
        assertTrue(segs.first { it.kind == FoldParser.Kind.FILE }.title.contains("backup.json"))
    }

    @Test
    fun standaloneUrlBecomesLinkKind() {
        val content = """
文档在这里：
https://developer.android.com/jetpack/compose
下一行
""".trimIndent()
        val segs = FoldParser.parse(content, "t")
        val link = segs.firstOrNull { it.kind == FoldParser.Kind.LINK }
        assertTrue("应有 LINK 段", link != null)
        assertEquals("https://developer.android.com/jetpack/compose", link!!.rawText.trim())
    }

    @Test
    fun inlineUrlStaysText() {
        // 行内 URL（非独立行）不进 LINK 块——仍走文本/mikepenz autolink
        val content = "看看 https://example.com 这个链接。"
        val segs = FoldParser.parse(content, "t")
        assertTrue(segs.none { it.kind == FoldParser.Kind.LINK })
    }

    @Test
    fun chartNeverCollapses() {
        val big = (1..80).joinToString(",") { "$it" }
        val content = "```chart\n{\"type\":\"bar\",\"categories\":[\"a\",\"b\"],\"series\":[{\"name\":\"s\",\"values\":[$big]}]}\n```"
        val segs = FoldParser.parse(content, "t")
        val chart = segs.first { it.kind == FoldParser.Kind.CHART }
        assertTrue("图表块永不自动折叠", !chart.autoCollapse)
    }

    @Test
    fun parseChartSpecFromFencedRaw() {
        // 渲染级回归（用户实测 bug）：CHART 段 rawText 含围栏行，必须能提取 JSON 解析
        val content = """
```chart
{"type":"pie","title":"流量","categories":["搜索","社交"],"series":[{"name":"份额","values":[70,30]}]}
```
""".trimIndent()
        val seg = FoldParser.parse(content, "t").first { it.kind == FoldParser.Kind.CHART }
        val spec = parseChartSpec(seg.rawText)
        assertTrue("围栏内 JSON 必须解析成功", spec != null)
        assertEquals("pie", spec!!.type)
        assertEquals(listOf("搜索", "社交"), spec.categories)
        assertEquals(listOf(70f, 30f), spec.series[0].values)
    }

    @Test
    fun parseFileSpecFromFencedRaw() {
        val content = """
```file
{"name":"backup.json","type":"json","size":"1 MB","desc":"备份"}
```
""".trimIndent()
        val seg = FoldParser.parse(content, "t").first { it.kind == FoldParser.Kind.FILE }
        val spec = parseFileSpec(seg.rawText)
        assertTrue("围栏内文件 JSON 必须解析成功", spec != null)
        assertEquals("backup.json", spec!!.name)
        assertEquals("1 MB", spec.size)
    }

    @Test
    fun parseChartSpecInvalidReturnsNull() {
        assertTrue(parseChartSpec("```chart\nnot json at all\n```") == null)
        assertTrue(parseChartSpec("") == null)
    }
}
