package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-FOLDSYS F1：折叠解析器规则表与稳定性测试。 */
class FoldParserTest {

    private fun codeFence(lang: String, bodyLines: Int): String =
        "```$lang\n" + (1..bodyLines).joinToString("\n") { "val line$it = $it" } + "\n```"

    @Test
    fun shortCodeNotCollapsed() {
        val segs = FoldParser.parse(codeFence("kotlin", 20), "m1")
        val fence = segs.first { it.kind == FoldParser.Kind.FENCE }
        assertFalse("20 行代码不应自动折叠", fence.autoCollapse)
        assertTrue(fence.title.contains("kotlin"))
    }

    @Test
    fun longCodeCollapsed() {
        val segs = FoldParser.parse(codeFence("python", 50), "m1")
        val fence = segs.first { it.kind == FoldParser.Kind.FENCE }
        assertTrue("50 行代码应自动折叠", fence.autoCollapse)
    }

    @Test
    fun boundaryExactly40NotCollapsed() {
        val segs = FoldParser.parse(codeFence("js", FoldParser.CODE_MAX_LINES), "m1")
        val fence = segs.first { it.kind == FoldParser.Kind.FENCE }
        assertFalse("恰好 40 行 body 不应折叠（> 才折）", fence.autoCollapse)
    }

    @Test
    fun jsonWithManyFieldsCollapsed() {
        val body = (1..30).joinToString("\n") { """  "field$it": $it,""" }
        val segs = FoldParser.parse("```json\n{\n$body\n}\n```", "m1")
        val fence = segs.first { it.kind == FoldParser.Kind.FENCE }
        assertTrue("30 字段 JSON 应折叠", fence.autoCollapse)
        assertTrue(fence.title.contains("字段"))
    }

    @Test
    fun tableRule() {
        val rows = buildString {
            appendLine("| a | b |")
            appendLine("|---|---|")
            repeat(20) { appendLine("| $it | x |") }
        }
        val segs = FoldParser.parse(rows, "m1")
        val table = segs.first { it.kind == FoldParser.Kind.TABLE }
        assertTrue("20 行表格应折叠", table.autoCollapse)

        val small = buildString {
            appendLine("| a | b |")
            appendLine("|---|---|")
            repeat(3) { appendLine("| $it | x |") }
        }
        val segs2 = FoldParser.parse(small, "m1")
        val table2 = segs2.first { it.kind == FoldParser.Kind.TABLE }
        assertFalse("3 行表格不应折叠", table2.autoCollapse)
    }

    @Test
    fun listRule() {
        val long = (1..25).joinToString("\n") { "- item $it" }
        val segs = FoldParser.parse(long, "m1")
        val list = segs.first { it.kind == FoldParser.Kind.LIST }
        assertTrue("25 项列表应折叠", list.autoCollapse)

        val short = (1..5).joinToString("\n") { "- item $it" }
        val segs2 = FoldParser.parse(short, "m1")
        val list2 = segs2.first { it.kind == FoldParser.Kind.LIST }
        assertFalse("5 项列表不应折叠", list2.autoCollapse)
    }

    @Test
    fun longSectionCollapsedShortSectionPassthrough() {
        val longBody = (1..70).joinToString("\n") { "正文行 $it" }
        val longSec = FoldParser.parse("# 大章节\n$longBody", "m1")
        assertTrue("70 行章节应折叠为 SECTION", longSec.any { it.kind == FoldParser.Kind.SECTION && it.autoCollapse })

        val shortSec = FoldParser.parse("# 小章节\n几行字\n\n# 二\n更多字", "m1")
        assertFalse("短章节不应产生折叠 SECTION", shortSec.any { it.kind == FoldParser.Kind.SECTION })
    }

    @Test
    fun idsStableAndSeedScoped() {
        val content = codeFence("kotlin", 50) + "\n\n普通段落\n\n| a |\n|---|\n| 1 |"
        val a = FoldParser.parse(content, "ver1")
        val b = FoldParser.parse(content, "ver1")
        assertEquals("同输入两次解析 ID 应一致", a.map { it.id }, b.map { it.id })
        val c = FoldParser.parse(content, "ver2")
        assertFalse("版本变更（seed 变）ID 应不同——状态隔离", a.map { it.id } == c.map { it.id })
    }

    @Test
    fun rawTextCoversAllLines() {
        val content = codeFence("kotlin", 45) + "\n\n段落文字\n\n- 甲\n- 乙\n"
        val segs = FoldParser.parse(content, "m1")
        val covered = segs.sumOf { it.lineCount }
        val original = content.split("\n").size
        assertTrue("折叠切块不得丢内容（覆盖 $covered vs 原 $original）", covered >= original - 2)
    }

    @Test
    fun plainShortMessageNeverFolds() {
        val short = "你好呀\n\n**粗体** 和 `代码`。\n- 项目一\n- 项目二"
        val segs = FoldParser.parse(short, "m1")
        assertTrue("短消息任何块都不应自动折叠", segs.none { it.autoCollapse })
    }

    // ---- 表格边界实证（用户反馈「表格渲染失败」定位）----

    @Test
    fun tableAfterParagraphNoBlankLine() {
        val md = "前置段落\n| 列一 | 列二 |\n|---|---|\n| 1 | 2 |\n后续段落"
        val segs = FoldParser.parse(md, "m1")
        assertTrue("表格应被识别为 TABLE 块", segs.any { it.kind == FoldParser.Kind.TABLE })
    }

    @Test
    fun tableWithAlignmentSyntax() {
        val md = "| L | C | R |\n|:---|:---:|---:|\n| a | b | c |"
        val segs = FoldParser.parse(md, "m1")
        assertTrue("对齐语法分隔行应识别", segs.any { it.kind == FoldParser.Kind.TABLE })
    }

    @Test
    fun tableWithoutSeparatorIsText() {
        val md = "| 这 | 种 |\n没有分隔 | 表格 |"
        val segs = FoldParser.parse(md, "m1")
        assertTrue("无分隔行不识别为表格（降级为文本）", segs.none { it.kind == FoldParser.Kind.TABLE })
    }

    @Test
    fun tableAsFirstAndLastBlock() {
        val md = "| a | b |\n|---|---|\n| 1 | 2 |"
        val segs = FoldParser.parse(md, "m1")
        assertEquals("单独表格应恰为一个 TABLE 块", 1, segs.count { it.kind == FoldParser.Kind.TABLE })
    }

    @Test
    fun textRunJoinPreservesTableIntegrity() {
        val md = "段落一\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n段落二"
        val segs = FoldParser.parse(md, "m1")
        val table = segs.first { it.kind == FoldParser.Kind.TABLE }
        val lines = table.rawText.split("\n")
        assertEquals("表格 rawText 应含 3 行", 3, lines.size)
        assertTrue("首行应为表头", lines[0].startsWith("|"))
    }

    // ---- 09-render-bugs 回归（P0 长章节吞表 / P1 表格识别）----

    @Test
    fun tableInsideLongSectionNotSwallowed() {
        val md = "# 大章节\n" + (1..30).joinToString("\n") { "散文行 $it" } +
            "\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n" + (1..40).joinToString("\n") { "散文行2 $it" }
        val segs = FoldParser.parse(md, "m1")
        assertTrue("表格必须独立成 TABLE 块（不被章节吞掉）", segs.any { it.kind == FoldParser.Kind.TABLE })
        assertFalse("含结构化内容的章节不得折叠为 SECTION", segs.any { it.kind == FoldParser.Kind.SECTION })
    }

    @Test
    fun tableWithoutLeadingPipeDetected() {
        val md = "模型 | 状态\n--- | ---\ngpt | 启用"
        val segs = FoldParser.parse(md, "m1")
        assertTrue("无前导竖线的 GFM 表格应识别", segs.any { it.kind == FoldParser.Kind.TABLE })
    }

    @Test
    fun pureProseLongSectionStillFolds() {
        val md = "# 纯散文\n" + (1..70).joinToString("\n") { "行 $it" }
        val segs = FoldParser.parse(md, "m1")
        assertTrue("纯散文长章节仍应折叠", segs.any { it.kind == FoldParser.Kind.SECTION })
    }
}
