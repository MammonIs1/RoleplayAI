package ai.roleplay.ui.components.rendering

import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 表格解析（自研 MarkdownTable，绕开 mikepenz 0.27.0 无表格组件）+ FoldParser 表格段。 */
class TableDebugTest {

    @Test
    fun foldParserProducesSingleTableSegment() {
        val content = """
| 角色 | 阵营 | 好感度 |
|---|---|---|
| 林霜 | 守序 | 82 |
| 陆吾 | 中立 | 45 |
        """.trimIndent()
        val segs = FoldParser.parse(content, "dbg")
        assertEquals(1, segs.size)
        assertEquals(FoldParser.Kind.TABLE, segs[0].kind)
    }

    @Test
    fun parseBasicTable() {
        val t = parseMarkdownTable(
            """
| 角色 | 阵营 | 好感度 |
|---|---|---|
| 林霜 | 守序 | 82 |
| 陆吾 | 中立 | 45 |
            """.trimIndent(),
        )
        assertNotNull(t)
        assertEquals(listOf("角色", "阵营", "好感度"), t!!.headers)
        assertEquals(2, t.rows.size)
        assertEquals(listOf("林霜", "守序", "82"), t.rows[0])
    }

    @Test
    fun parseAlignmentSyntax() {
        val t = parseMarkdownTable(
            """
| L | C | R |
|:---|:---:|---:|
| a | b | c |
            """.trimIndent(),
        )
        assertNotNull(t)
        assertEquals(
            listOf(TextAlign.Start, TextAlign.Center, TextAlign.Right),
            t!!.aligns,
        )
    }

    @Test
    fun escapedPipeStaysInCell() {
        val t = parseMarkdownTable(
            """
| A | B |
|---|---|
| 含竖线 | a \| b |
            """.trimIndent(),
        )
        assertNotNull(t)
        assertEquals(listOf("含竖线", "a | b"), t!!.rows[0])
    }

    @Test
    fun missingSeparatorIsNotTable() {
        assertNull(parseMarkdownTable("| 这 | 种 | 表格 |\n缺少分隔行 | GFM | 不识别 |"))
    }

    @Test
    fun shortRowPadded() {
        val t = parseMarkdownTable(
            """
| A | B | C |
|---|---|---|
| 1 |
            """.trimIndent(),
        )
        assertNotNull(t)
        assertEquals(listOf("1", "", ""), t!!.rows[0])
    }

    @Test
    fun noLeadingTrailingPipes() {
        val t = parseMarkdownTable(
            """
模型 | 状态
--- | ---
gpt | 启用
            """.trimIndent(),
        )
        assertNotNull(t)
        assertEquals(listOf("模型", "状态"), t!!.headers)
        assertEquals(listOf("gpt", "启用"), t.rows[0])
    }
}