package ai.roleplay.ui.components.rendering

import kotlin.math.ceil

/** 仅限导出：ARGB_8888 单张像素数据至多 16 MiB，不含绘制及压缩临时开销。 */
private const val MAX_EDGE = 8_192
private const val MAX_PIXELS = 4_194_304L

internal class TableImagePlan(
    val width: Int,
    val height: Int,
    val rows: List<List<List<String>>>,
    val rowHeights: FloatArray,
)

/** 必须先排版成功再分配位图；换行前先看最低高度，每行换完随即检查实际面积。 */
internal fun planTableImage(
    widths: FloatArray,
    rowCount: Int,
    lineHeight: Float,
    padV: Float,
    wrapRow: (Int) -> List<List<String>>,
): TableImagePlan? {
    if (rowCount !in 1..TableMessageBudget.MAX_ROWS || widths.size !in 1..TableMessageBudget.MAX_COLUMNS ||
        widths.size.toLong() * rowCount > TableMessageBudget.MAX_CELLS ||
        !lineHeight.isFinite() || lineHeight <= 0 || !padV.isFinite() || padV < 0 ||
        widths.any { !it.isFinite() || it <= 0 }
    ) return null
    val totalWidth = widths.sum()
    if (totalWidth > MAX_EDGE) return null
    val width = ceil(totalWidth).toInt()
    fun fits(height: Float) = height.isFinite() && height > 0 && height <= MAX_EDGE &&
        width.toLong() * ceil(height).toInt() <= MAX_PIXELS

    if (!fits((lineHeight + padV * 2) * rowCount)) return null
    val rows = ArrayList<List<List<String>>>(rowCount)
    val rowHeights = FloatArray(rowCount)
    var height = 0f
    for (index in 0 until rowCount) {
        val row = wrapRow(index)
        if (row.size != widths.size || row.any { it.isEmpty() }) return null
        val rowHeight = row.maxOf { it.size } * lineHeight + padV * 2
        height += rowHeight
        if (!fits(height)) return null
        rows.add(row)
        rowHeights[index] = rowHeight
    }
    return TableImagePlan(width, ceil(height).toInt(), rows, rowHeights)
}
