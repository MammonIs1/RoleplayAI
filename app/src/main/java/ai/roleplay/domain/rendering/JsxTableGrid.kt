package ai.roleplay.domain.rendering

/**
 * N-1b / R-3 · JSX 表格网格模型——纯函数（可单测，零 Android 依赖）。
 *
 * 把 table-section / table-row / table-cell（含 colSpan/rowSpan，规范 PART 6）转成放置网格：
 * - 每格放在「首块可用区域」：从第 0 列起找第一个 colSpan 列 × rowSpan 行全部未被占用的位置；
 * - 占用格登记后，后续行跳过（rowSpan 垂直合并的数据基础）；
 * - columnCount = 所有放置的 col 右边界最大值（超宽表渲染侧横滚的依据）。
 *
 * v1 渲染语义（如实登记）：colSpan 完整支持（权重分配列对齐）；rowSpan 锚点行渲染、
 * 后续行对应列留空占位（对齐保持，垂直合并的视觉无缝渲染待 foundation-table 或自研合并绘制）。
 */

/** 从 ComponentNode 提取的单元格规格（提取逻辑纯函数，见 [extractTableSpec]）。 */
data class JsxCellSpec(
    val header: Boolean,
    val colSpan: Int,
    val rowSpan: Int,
    val align: String?,
    /** 来源单元格节点（渲染侧取内容用；网格模型忽略——纯数据测试不构造）。 */
    val node: ComponentNode? = null,
)

data class JsxRowSpec(val cells: List<JsxCellSpec>)

/** 放置结果：cellIndex = 该行 cells 列表中的原始下标（渲染侧据此取回内容）。 */
data class PlacedJsxCell(
    val row: Int,
    val col: Int,
    val rowSpan: Int,
    val colSpan: Int,
    val header: Boolean,
    val align: String?,
    val cellIndex: Int,
)

data class JsxGrid(
    val columnCount: Int,
    val rowCount: Int,
    val placed: List<PlacedJsxCell>,
) {
    /** 该行放置的格（按列序）；rowSpan 覆盖格与空格不在此列（渲染侧用 columnCount 补占位）。 */
    fun cellsOfRow(row: Int): List<PlacedJsxCell> = placed.filter { it.row == row }.sortedBy { it.col }
}

object JsxTableGridModel {

    /** 单格跨度钳制（规范未定义上限；防恶意超大 span 撑爆布局）。 */
    const val MAX_SPAN = 16

    fun build(rows: List<JsxRowSpec>): JsxGrid {
        val occupied = mutableSetOf<Pair<Int, Int>>()
        val placed = mutableListOf<PlacedJsxCell>()
        var maxCol = 0
        var maxRow = rows.size

        rows.forEachIndexed { r, row ->
            row.cells.forEachIndexed { ci, cell ->
                val cs = cell.colSpan.coerceIn(1, MAX_SPAN)
                val rs = cell.rowSpan.coerceIn(1, MAX_SPAN)
                var c = 0
                while (true) {
                    val fits = (0 until rs).all { dr -> (0 until cs).all { dc -> (r + dr to c + dc) !in occupied } }
                    if (fits) {
                        for (dr in 0 until rs) for (dc in 0 until cs) occupied += (r + dr) to (c + dc)
                        placed += PlacedJsxCell(r, c, rs, cs, cell.header, cell.align, ci)
                        maxCol = maxOf(maxCol, c + cs)
                        maxRow = maxOf(maxRow, r + rs)
                        break
                    }
                    c++ // 理论上有界（最坏落到 maxCol），不会死循环
                }
            }
        }
        return JsxGrid(maxOf(maxCol, 1), maxOf(maxRow, 1), placed)
    }
}

/** 属性值布尔判定：裸属性（=true）或 Static "true"。 */
fun isTrueAttr(v: JsxAttrValue?): Boolean =
    v is JsxAttrValue.Bare || (v is JsxAttrValue.Static && v.text.trim().equals("true", ignoreCase = true))

/** 属性值整数解析（colSpan/rowSpan 等）；非法/缺失 = null。 */
fun parseIntAttr(v: JsxAttrValue?): Int? = when (v) {
    is JsxAttrValue.Static -> v.text.trim().toIntOrNull()
    is JsxAttrValue.Expr -> v.raw.trim().removeSurrounding("\"").toIntOrNull()
    is JsxAttrValue.Bare -> 1
    null -> null
}

/**
 * 从 table 组件节点提取行规格（递归 table-section，继承 header 标记；顶层 table-row 亦收）。
 * 非 table-cell 子节点忽略；缺失 colSpan/rowSpan 默认 1；header 继承自 section/行/cell 任一为 true。
 */
fun extractTableSpec(table: ComponentNode): List<JsxRowSpec> {
    val rows = mutableListOf<JsxRowSpec>()

    fun walk(node: ContentNode, inheritedHeader: Boolean) {
        val c = node as? ContentNode.Component ?: return
        val spec = c.node
        when (spec.tag) {
            "table-section" ->
                spec.children.forEach { walk(it, inheritedHeader || isTrueAttr(spec.attrs["header"])) }
            "table-row" -> {
                val rowHeader = inheritedHeader || isTrueAttr(spec.attrs["header"])
                val cells = spec.children.mapNotNull { it as? ContentNode.Component }
                    .filter { it.node.tag == "table-cell" }
                    .map { cellNode ->
                        JsxCellSpec(
                            header = rowHeader || isTrueAttr(cellNode.node.attrs["header"]),
                            colSpan = parseIntAttr(cellNode.node.attrs["colSpan"]) ?: 1,
                            rowSpan = parseIntAttr(cellNode.node.attrs["rowSpan"]) ?: 1,
                            align = (cellNode.node.attrs["align"] as? JsxAttrValue.Static)?.text?.trim()?.lowercase(),
                            node = cellNode.node,
                        )
                    }
                rows += JsxRowSpec(cells)
            }
            else -> spec.children.forEach { walk(it, inheritedHeader) }
        }
    }

    table.children.forEach { walk(it, false) }
    return rows
}
