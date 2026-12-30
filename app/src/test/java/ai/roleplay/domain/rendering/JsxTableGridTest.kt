package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-1b / R-3 表格网格模型测试——colSpan/rowSpan 放置、header 继承、跨度钳制、边界。 */
class JsxTableGridTest {

    private fun cell(
        header: Boolean = false,
        colSpan: Int = 1,
        rowSpan: Int = 1,
        align: String? = null,
    ) = JsxCellSpec(header, colSpan, rowSpan, align)

    @Test
    fun simpleGridPlacement() {
        val grid = JsxTableGridModel.build(
            listOf(
                JsxRowSpec(listOf(cell(), cell(), cell())),
                JsxRowSpec(listOf(cell(), cell(), cell())),
            ),
        )
        assertEquals(3, grid.columnCount)
        assertEquals(2, grid.rowCount)
        assertEquals(6, grid.placed.size)
        assertEquals(listOf(0, 1, 2), grid.cellsOfRow(0).map { it.col })
    }

    @Test
    fun colSpanShiftsSubsequentCells() {
        // 首格 colspan=2 → 该行只剩 1 列给下一格；总列数 = max 行宽
        val grid = JsxTableGridModel.build(
            listOf(
                JsxRowSpec(listOf(cell(colSpan = 2), cell())),
                JsxRowSpec(listOf(cell(), cell(), cell())),
            ),
        )
        assertEquals(3, grid.columnCount)
        val row0 = grid.cellsOfRow(0)
        assertEquals(0, row0[0].col)
        assertEquals(2, row0[0].colSpan)
        assertEquals(2, row0[1].col) // 被挤到第 2 列
    }

    @Test
    fun rowSpanOccupiesSubsequentRows() {
        // (0,0) rowSpan=2 → 第 1 行首格被占：两个格顺延到第 1、2 列（列对齐保持）
        val grid = JsxTableGridModel.build(
            listOf(
                JsxRowSpec(listOf(cell(rowSpan = 2), cell())),
                JsxRowSpec(listOf(cell(), cell())),
            ),
        )
        assertEquals(3, grid.columnCount) // 第 1 行第二格落到第 2 列
        assertEquals(2, grid.rowCount)
        val row1 = grid.cellsOfRow(1)
        assertEquals(listOf(1, 2), row1.map { it.col }) // 跳过被 rowSpan 占据的第 0 列
    }

    @Test
    fun rowSpanOverflowExtendsRowCount() {
        val grid = JsxTableGridModel.build(
            listOf(
                JsxRowSpec(listOf(cell(rowSpan = 3))),
                JsxRowSpec(emptyList()),
            ),
        )
        assertEquals(3, grid.rowCount) // rowSpan=3 撑出 3 行
    }

    @Test
    fun headerInheritanceFromCell() {
        val grid = JsxTableGridModel.build(
            listOf(JsxRowSpec(listOf(cell(header = true), cell()))),
        )
        assertTrue(grid.placed[0].header)
        assertEquals(false, grid.placed[1].header)
    }

    @Test
    fun spanClampedToMax() {
        val grid = JsxTableGridModel.build(
            listOf(JsxRowSpec(listOf(cell(colSpan = 999, rowSpan = 999)))),
        )
        assertEquals(JsxTableGridModel.MAX_SPAN, grid.placed[0].colSpan)
        assertEquals(JsxTableGridModel.MAX_SPAN, grid.placed[0].rowSpan)
    }

    @Test
    fun emptyInputSafe() {
        val grid = JsxTableGridModel.build(emptyList())
        assertEquals(1, grid.columnCount)
        assertEquals(1, grid.rowCount)
        assertTrue(grid.placed.isEmpty())
    }

    @Test
    fun alignPassedThrough() {
        val grid = JsxTableGridModel.build(
            listOf(JsxRowSpec(listOf(cell(align = "end")))),
        )
        assertEquals("end", grid.placed[0].align)
    }

    // ---- 属性解析 ----

    @Test
    fun isTrueAttrSemantics() {
        assertTrue(isTrueAttr(JsxAttrValue.Bare))
        assertTrue(isTrueAttr(JsxAttrValue.Static("true")))
        assertTrue(isTrueAttr(JsxAttrValue.Static("TRUE")))
        org.junit.Assert.assertFalse(isTrueAttr(JsxAttrValue.Static("false")))
        org.junit.Assert.assertFalse(isTrueAttr(JsxAttrValue.Static("yes")))
        org.junit.Assert.assertFalse(isTrueAttr(null))
        org.junit.Assert.assertFalse(isTrueAttr(JsxAttrValue.Expr("true")))
    }

    @Test
    fun parseIntAttrSemantics() {
        assertEquals(3, parseIntAttr(JsxAttrValue.Static("3")))
        assertEquals(3, parseIntAttr(JsxAttrValue.Expr("3")))
        assertEquals(1, parseIntAttr(JsxAttrValue.Bare))
        org.junit.Assert.assertNull(parseIntAttr(JsxAttrValue.Static("abc")))
        org.junit.Assert.assertNull(parseIntAttr(null))
    }

    // ---- 从真实扫描、建树、配对与展开计划提取 ----

    private fun extract(src: String): List<JsxRowSpec> {
        val block = JsxMessageBudget().take(src, 0, src.substringBefore('\n').length) as JsxBlock.Parsed
        val plan = expandJsx(listOf(block)).getValue(block) as JsxPlan.Ready
        val table = plan.roots.filterIsInstance<ExpandedNode.Element>().single { it.tag == "table" }
        return extractTableSpec(table)
    }

    @Test
    fun extractFromSpecExample() {
        // 规范 PART 6.4 示例原文
        val src = """
            <table>
              <table-section header>
                <table-row>
                  <table-cell header>模型</table-cell>
                  <table-cell header align="end">延迟</table-cell>
                  <table-cell header>状态</table-cell>
                </table-row>
              </table-section>
              <table-row>
                <table-cell>GPT</table-cell>
                <table-cell align="end">120ms</table-cell>
                <table-cell><badge color="success">正常</badge></table-cell>
              </table-row>
            </table>
        """.trimIndent()
        val rows = extract(src)
        assertEquals(2, rows.size)
        assertTrue("section header 应继承到行与格", rows[0].cells.all { it.header })
        assertEquals("end", rows[0].cells[1].align)
        assertEquals(false, rows[1].cells[0].header) // 数据行不继承
        assertEquals("end", rows[1].cells[1].align)
    }

    @Test
    fun extractColSpanRowSpanAttrs() {
        val src = """<table><table-row>
            <table-cell colSpan={2} rowSpan="2">A</table-cell>
            <table-cell>B</table-cell>
        </table-row></table>"""
        val rows = extract(src)
        assertEquals(2, rows[0].cells[0].colSpan)
        assertEquals(2, rows[0].cells[0].rowSpan)
        assertEquals(1, rows[0].cells[1].colSpan)
    }

    @Test
    fun endToEndGridFromSpecExample() {
        // 端到端：规范示例 → 提取 → 网格（3 列 2 行，无跨度）
        val src = """
            <table>
              <table-section header>
                <table-row>
                  <table-cell header>模型</table-cell>
                  <table-cell header align="end">延迟</table-cell>
                  <table-cell header>状态</table-cell>
                </table-row>
              </table-section>
              <table-row>
                <table-cell>GPT</table-cell>
                <table-cell align="end">120ms</table-cell>
                <table-cell><badge color="success">正常</badge></table-cell>
              </table-row>
            </table>
        """.trimIndent()
        val grid = JsxTableGridModel.build(extract(src))
        assertEquals(3, grid.columnCount)
        assertEquals(2, grid.rowCount)
        assertEquals(6, grid.placed.size)
    }
}
