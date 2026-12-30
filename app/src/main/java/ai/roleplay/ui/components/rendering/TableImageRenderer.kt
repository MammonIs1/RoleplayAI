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
 * 不依赖 Compose 捕获 API（确定性输出）；3x 密度清晰；与屏上渲染同排版引擎：
 * 列宽 word-safe / 表头加粗 / 正文段落 justify（末行不拉伸）/ 数字列右对齐 / 行高 1.8。
 */
internal fun renderTableToBitmap(table: ParsedTable, density: Float, style: TableStyle): Bitmap? {
    if (!density.isFinite() || density <= 0f) return null
    val scale = density.coerceIn(1f, 3.5f)
    fun dp(v: Float) = v * scale
    val fs = TableLayoutEngine.bodyFontSizeSp(style)
    val gridColor = when (style.borderTone) { 1 -> Color.parseColor("#8A000000"); 2 -> Color.parseColor("#735C4DAB"); else -> Color.parseColor("#BDBDBD") }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs); color = Color.parseColor("#212121") }
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(TableLayoutEngine.headerFontSizeSp(style)); color = Color.parseColor("#212121"); typeface = Typeface.DEFAULT_BOLD
    }
    val linePaint = Paint().apply { color = gridColor; strokeWidth = max(1f, dp(0.6f)) }
    val headerFill = Paint().apply { color = Color.parseColor("#F5F5F5") }
    val padH = dp(12f); val padV = dp(10f) // 内边距 10~12px（规范 6）
    val lineHeight = dp(TableLayoutEngine.lineHeightSp(fs)) // 行高 1.8（规范 6）

    val rowsData: List<List<String>> = listOf(table.headers) + table.rows

    // 列宽：共用排版引擎（最宽单元格定宽 + 表头字体测量 + 英文单词 word-safe）
    val boldMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs); color = Color.parseColor("#212121"); typeface = Typeface.DEFAULT_BOLD }
    val monoMeasurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(fs * 0.92f); color = Color.parseColor("#212121"); typeface = Typeface.MONOSPACE }
    // 图片导出用 Paint 测量（与绘制同引擎，度量一致）
    val colWidths = TableLayoutEngine.columnWidths(table, scale) { req ->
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
        rowsData[index].mapIndexed { c, cell -> wrapText(cell, paint, colWidths[c] - padH * 2) }
    } ?: return null
    val totalW = plan.width
    val totalH = plan.height
    val bmp = try {
        Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    } catch (_: OutOfMemoryError) {
        // 边长和面积合规也不等于系统此刻有足够的连续内存，不降质重试。
        return null
    }
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    var y = 0f
    val headerAligns = table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, true, style.hAlign) }
    val bodyAligns = table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, false, style.hAlign) }
    plan.rows.forEachIndexed { ri, row ->
        val rh = plan.rowHeights[ri]
        if (ri == 0 && style.headerStyle != 2) canvas.drawRect(0f, y, totalW.toFloat(), y + rh, headerFill) // 浅色；表头样式随模板
        var x = 0f
        row.forEachIndexed { ci, lines ->
            val p = if (ri == 0) headerPaint else textPaint
            // 对齐决策与屏上一致（表头永不 justify；数字列右；正文段落 justify）
            val rawCell = rowsData[ri].getOrElse(ci) { "" }
            val align = if (ri == 0) {
                headerAligns[ci]
            } else {
                TableLayoutEngine.cellAlign(bodyAligns[ci], rawCell)
            }
            lines.forEachIndexed { li, line ->
                val ty = y + padV + lineHeight * (li + 1) - dp(4f)
                val isLast = li == lines.size - 1
                when (align) {
                    TextAlign.Center, TextAlign.Justify -> {
                        // justify：末行不拉伸（规范 2/13）；其余行引擎级分配（图片=逐词/逐字分布）
                        if (align == TextAlign.Justify && !isLast && line.isNotBlank()) {
                            drawJustifiedLine(canvas, line, x + padH, ty, colWidths[ci] - padH * 2, p)
                        } else {
                            val tw = p.measureText(line)
                            val tx = if (align == TextAlign.Center) x + (colWidths[ci] - tw) / 2f else x + padH
                            canvas.drawText(line, tx, ty, p)
                        }
                    }
                    TextAlign.Right -> {
                        val tw = p.measureText(line)
                        canvas.drawText(line, x + colWidths[ci] - tw - padH, ty, p)
                    }
                    else -> canvas.drawText(line, x + padH, ty, p)
                }
            }
            x += colWidths[ci]
        }
        if (style.borders) canvas.drawLine(0f, y, totalW.toFloat(), y, linePaint)
        y += rh
    }
    if (style.borders) {
        // 右边界 + 底线 + 每条列竖线（贯通）
        canvas.drawLine(0f, y, totalW.toFloat(), y, linePaint)
        var vx = 0f
        colWidths.forEach { w ->
            canvas.drawLine(vx, 0f, vx, y, linePaint)
            vx += w
        }
        canvas.drawLine(totalW.toFloat(), 0f, totalW.toFloat(), y, linePaint)
    }
    return bmp
}

/** 单元格文本换行：CJK 逐字、拉丁按词、空格随词；超宽单字硬拆。 */
private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
    if (text.isEmpty()) return listOf("")
    if (paint.measureText(text) <= maxWidth) return listOf(text)
    fun isCjk(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3000'..'\u303F' || c in '\uFF00'..'\uFFEF'
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    var i = 0
    val n = text.length
    while (i < n) {
        val c = text[i]
        val token: String
        val next: Int
        when {
            isCjk(c) -> { token = c.toString(); next = i + 1 }
            c.isWhitespace() -> {
                var j = i; while (j < n && text[j].isWhitespace()) j++
                token = text.substring(i, j); next = j
            }
            else -> {
                var j = i; while (j < n && !text[j].isWhitespace() && !isCjk(text[j])) j++
                token = text.substring(i, j); next = j
            }
        }
        if (sb.isNotEmpty() && paint.measureText(sb.toString() + token) > maxWidth) {
            out.add(sb.toString().trimEnd())
            sb.setLength(0)
            if (token.isBlank()) { i = next; continue }
        }
        sb.append(token)
        i = next
        // 单 token 超宽：硬拆
        while (sb.length > 1 && paint.measureText(sb.toString()) > maxWidth) {
            val last = sb.last()
            out.add(sb.toString().dropLast(1))
            sb.setLength(0)
            sb.append(last)
        }
    }
    if (sb.isNotEmpty()) out.add(sb.toString().trimEnd())
    return out.ifEmpty { listOf("") }
}
/**
 * justify 行的图片级实现：行内空间分配到词间（拉丁）或字间（CJK/inter-ideograph 近似）。
 * 仅用于非末行（规范 2：末行恒靠左不拉伸）；字距分配属栅格化保真，非伪造对齐（规范 12 约束的是屏上渲染）。
 */
private fun drawJustifiedLine(canvas: Canvas, line: String, x: Float, ty: Float, availW: Float, paint: Paint) {
    val tw = paint.measureText(line)
    val extra = availW - tw
    if (extra <= 1f || line.isBlank()) {
        canvas.drawText(line, x, ty, paint)
        return
    }
    val words = line.split(" ").filter { it.isNotEmpty() }
    if (words.size >= 2) {
        val gaps = words.size - 1
        val dist = extra / gaps
        var cx = x
        words.forEachIndexed { wi, w ->
            canvas.drawText(w, cx, ty, paint)
            cx += paint.measureText(w) + if (wi < gaps) dist else 0f
        }
    } else {
        val chars = line.toList()
        val gaps = (chars.size - 1).coerceAtLeast(1)
        val dist = extra / gaps
        var cx = x
        chars.forEach { ch ->
            canvas.drawText(ch.toString(), cx, ty, paint)
            cx += paint.measureText(ch.toString()) + dist
        }
    }
}
