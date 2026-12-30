package ai.roleplay.ui.components.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.max

/**
 * 表格 → Bitmap（手动 Canvas 绘制；用户需求：表格保存为图片本地）。
 * 不依赖 Compose 捕获 API；按点击时的密度和模板，与屏上渲染同排版引擎：
 * 列宽 word-safe / 表头加粗 / 正文段落 justify（末行不拉伸）/ 数字列右对齐 / 行高 1.8。
 */
internal fun exportTableImage(
    table: ParsedTable,
    density: Float,
    style: TableStyle,
    checkpoint: () -> Unit,
    save: (Bitmap) -> PngResult,
): PngResult {
    checkpoint()
    if (!density.isFinite() || density <= 0f) return PngResult.TooLarge
    val scale = density.coerceIn(1f, 3.5f)
    fun dp(v: Float) = v * scale
    val fs = TableLayoutEngine.bodyFontSizeSp(style)
    val gridColor = when (style.borderTone) { 1 -> Color.parseColor("#8A000000"); 2 -> Color.parseColor("#735C4DAB"); else -> Color.parseColor("#BDBDBD") }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs); color = Color.parseColor("#212121") }
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(TableLayoutEngine.headerFontSizeSp(style)); color = Color.parseColor("#212121"); typeface = Typeface.DEFAULT_BOLD
    }
    val linePaint = Paint().apply { color = gridColor; strokeWidth = max(1f, dp(0.6f)) }
    val headerFill = Paint().apply { color = Color.parseColor(if (style.headerStyle == 1) "#E8E3FF" else "#F5F5F5") }
    val padH = dp(12f); val padV = dp(10f) // 内边距 10~12px（规范 6）
    val lineHeight = dp(TableLayoutEngine.lineHeightSp(fs)) // 行高 1.8（规范 6）

    val rowsData: List<List<String>> = listOf(table.headers) + table.rows

    // 列宽：共用排版引擎（最宽单元格定宽 + 表头字体测量 + 英文单词 word-safe）
    val boldMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs); color = Color.parseColor("#212121"); typeface = Typeface.DEFAULT_BOLD }
    val monoMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs * 0.92f); color = Color.parseColor("#212121"); typeface = Typeface.MONOSPACE }
    // 图片导出用 Paint 测量（与绘制同引擎，度量一致）
    val colWidths = TableLayoutEngine.columnWidths(table, scale) { req ->
        checkpoint()
        val p = when {
            req.isHeader -> headerPaint
            req.bold -> boldMeasurePaint
            req.mono -> monoMeasurePaint
            else -> textPaint
        }
        p.measureText(req.text)
    }
    val plan = planTableImage(colWidths, rowsData.size, lineHeight, padV) { index ->
        val paint = if (index == 0) headerPaint else textPaint
        rowsData[index].mapIndexed { c, cell ->
            checkpoint()
            wrapTableText(cell, colWidths[c] - padH * 2, paint::measureText)
        }
    } ?: return PngResult.TooLarge
    val totalW = plan.width
    val totalH = plan.height
    val headerAligns = table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, true, style.hAlign) }
    val bodyAligns = table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, false, style.hAlign) }
    checkpoint()
    // 分配本身仍可能失败，由 pngGate 报错，不降质重试；成功后立即进入释放保护区。
    val bitmap = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    return withOwnedImage(bitmap, Bitmap::recycle) { bmp ->
        checkpoint()
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        var y = 0f
        plan.rows.forEachIndexed { ri, row ->
            checkpoint()
            val rh = plan.rowHeights[ri]
            if (ri == 0 && style.headerStyle != 2) canvas.drawRect(0f, y, totalW.toFloat(), y + rh, headerFill)
            var x = 0f
            row.forEachIndexed { ci, lines ->
                val paint = if (ri == 0) headerPaint else textPaint
                val align = if (ri == 0) headerAligns[ci] else TableLayoutEngine.cellAlign(bodyAligns[ci], rowsData[ri][ci])
                val spare = rh - padV * 2 - lineHeight * lines.size
                val top = y + padV + when {
                    ri == 0 || style.vAlign == 1 -> spare / 2f
                    style.vAlign == 2 -> spare
                    else -> 0f
                }
                lines.forEachIndexed { li, line ->
                    val baseline = top + lineHeight * (li + 1) - dp(4f)
                    val width = colWidths[ci] - padH * 2
                    val left = x + padH
                    if (align == TextAlign.Justify && li < lines.lastIndex) {
                        justifyTableLine(line, width, paint::measureText).forEach { run ->
                            canvas.drawText(run.text, left + run.offset, baseline, paint)
                        }
                    } else {
                        val offset = when (align) {
                            TextAlign.Center -> (width - paint.measureText(line)) / 2f
                            TextAlign.Right -> width - paint.measureText(line)
                            else -> 0f
                        }
                        canvas.drawText(line, left + offset, baseline, paint)
                    }
                }
                x += colWidths[ci]
            }
            if (style.borders) canvas.drawLine(0f, y, totalW.toFloat(), y, linePaint)
            y += rh
        }
        if (style.borders) {
            canvas.drawLine(0f, y, totalW.toFloat(), y, linePaint)
            var vx = 0f
            colWidths.forEach { w ->
                canvas.drawLine(vx, 0f, vx, y, linePaint)
                vx += w
            }
            canvas.drawLine(totalW.toFloat(), 0f, totalW.toFloat(), y, linePaint)
        }
        checkpoint()
        save(bmp)
    }
}
