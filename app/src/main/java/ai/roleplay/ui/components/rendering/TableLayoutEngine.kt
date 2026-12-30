package ai.roleplay.ui.components.rendering

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.max
import kotlin.math.min

/**
 * 表格排版引擎（屏上渲染与图片导出共用）。
 * 规范来源：用户 2026-12-27 排版规范（docs/research/11-table-typography-spec.md）：
 * - 列宽 = 最宽单元格的真实渲染宽（样式感知：表头粗体大字号/粗体标记/等宽内容），
 *   英文单词（≤15 字母）word-safe 不推开不拆断；总宽超出 → 横向滚动，不压缩列；
 *   仅当内容真的很长（>260dp 上限）才换行。
 * - 单元格分类：正文段落（justify 候选）/ 数字列（右对齐）/ 短标签/状态（左对齐）/ 表头（永不 justify）。
 */
object TableLayoutEngine {

    // 词字符集含 /（「Token/s」「and/or」视为整体，word-safe 保护）
    internal val WORD_RE = Regex("[A-Za-z0-9][A-Za-z0-9_'.\\/-]*")
    private val NUMERIC_RE = Regex(
        """^[¥$€￥]?\s*[-+]?\d[\d,]*(\.\d+)?\s*(%|°|元|块|分|秒|毫秒|万|亿|[kmb]?|s|ms|px|dp|pt)?\s*([/\\-~—]\s*\d[\d,]*(\.\d+)?\s*\S*)?$"""
    )
    private val DATE_RE = Regex(
        """^\d{4}[-/年]\d{1,2}[-/月]\d{1,2}日?([ T]\d{1,2}:\d{2}(:\d{2})?)?$|^\d{1,2}:\d{2}(:\d{2})?$"""
    )
    private val STATUS_SHORT = setOf(
        "启用", "停用", "开启", "关闭", "是", "否", "完成", "未完成", "进行中", "待命",
        "正常", "异常", "在线", "离线", "成功", "失败", "✓", "✗", "✔", "✘", "-", "—", "/", "…",
    )

    fun newPaint(density: Float, textSizeSp: Float, bold: Boolean = false, mono: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textSizeSp * density
            typeface = when {
                bold && mono -> Typeface.DEFAULT_BOLD.let { Typeface.MONOSPACE }
                bold -> Typeface.DEFAULT_BOLD
                mono -> Typeface.MONOSPACE
                else -> Typeface.DEFAULT
            }
        }

    /** 测量请求：调用方按 style 映射到各自引擎（屏上=Compose TextMeasurer；图片=Paint）。 */
    data class MeasureRequest(
        val text: String,
        val isHeader: Boolean,
        val bold: Boolean = false,
        val mono: Boolean = false,
    )

    /**
     * 列宽（px）——用户规则：列宽 = 最宽单元格（表头/数据一起比）；仅「真的很长」的正文段落允许换行。
     *
     * 关键教训（「Token/s」折行事故）：测量引擎必须与渲染引擎一致——屏上用 Compose TextMeasurer、
     * 图片导出用 Paint；混用会产生度量差，按 A 引擎精确设置的宽度在 B 引擎渲染仍会折行。
     * 另：+2dp 保险吸收舍入/字形边缘差异；word-safe 只保护 ≤15 字母英文单词（词字符集含 /）。
     */
    fun columnWidths(
        table: ParsedTable,
        density: Float,
        measure: (MeasureRequest) -> Float,
    ): FloatArray {
        val dp = { v: Float -> v * density }
        val minW = dp(64f); val maxW = dp(400f); val pad = dp(24f)
        val paraCap = dp(240f) // 正文段落（≥10 字符非数字/标签）允许换行 → 宽度贡献封顶
        val rowsData: List<List<String>> = listOf(table.headers) + table.rows
        val cols = table.headers.size
        val spaceW = measure(MeasureRequest(" ", false))
        return FloatArray(cols).also { widths ->
            for (c in 0 until cols) {
                var contentMax = 0f
                var wordSafe = 0f
                rowsData.forEachIndexed { ri, r ->
                    val cell = r.getOrElse(c) { "" }
                    if (cell.isEmpty()) return@forEachIndexed
                    val isHeader = ri == 0
                    val w = measureCellWidth(cell, isHeader, measure)
                    // 段落封顶换行；短标签/数字/表头/英文词——全宽不折（用户规则）
                    contentMax = max(contentMax, if (!isHeader && isBodyParagraph(cell)) min(w, paraCap) else w)
                    WORD_RE.findAll(cell).forEach { m ->
                        if (m.value.length <= 15) {
                            wordSafe = max(wordSafe, measure(MeasureRequest(m.value, isHeader)))
                            if (!isHeader) wordSafe = max(wordSafe, measure(MeasureRequest(m.value, false, bold = true)))
                        }
                    }
                }
                widths[c] = (max(contentMax, wordSafe + spaceW) + pad + dp(2f)).coerceIn(minW, maxW)
            }
        }
    }

    /** 单元格真实渲染宽（样式感知：粗体标记/等宽标记/JSON 分别按对应字体量，取最大）。 */
    private fun measureCellWidth(text: String, isHeader: Boolean, measure: (MeasureRequest) -> Float): Float {
        if (isHeader) return measure(MeasureRequest(text, true))
        var w = measure(MeasureRequest(text, false))
        if (text.contains("*")) w = max(w, measure(MeasureRequest(text.replace("*", ""), false, bold = true)))
        if (text.contains("`")) w = max(w, measure(MeasureRequest(text.replace("`", ""), false, mono = true)))
        if (InlineSpans.isJsonLike(text)) w = max(w, measure(MeasureRequest(text, false, mono = true)))
        return w
    }

    /** 数字/日期列（规范 3：如需对齐用右对齐）。 */
    fun isNumericColumn(table: ParsedTable, c: Int): Boolean {
        val cells = table.rows.map { it.getOrElse(c) { "" } }.filter { it.isNotBlank() }
        if (cells.isEmpty()) return false
        return cells.all {
            val t = it.trim()
            NUMERIC_RE.matches(t) || DATE_RE.matches(t)
        }
    }

    /** 正文段落单元格（justify 唯一适用对象，规范 1/3）：≥10 字符且非数字/日期/状态/代码/链接。 */
    fun isBodyParagraph(text: String): Boolean {
        val t = text.trim()
        if (t.length < 10) return false
        if (NUMERIC_RE.matches(t) || DATE_RE.matches(t)) return false
        if (STATUS_SHORT.contains(t)) return false
        if (t.startsWith("`") || t.startsWith("http")) return false
        return true
    }

    /**
     * 列对齐决策（优先级）：
     * 表头 → GFM 显式（仅 center/right）否则左（规范 3/13：表头永不 justify/撑满）；
     * GFM 显式 start/center/right → 尊重；
     * 数字列 → 右（规范 3）；
     * 其余 → 设置默认（0左/1中/2右/3正文justify）。
     */
    fun columnAlign(table: ParsedTable, c: Int, isHeader: Boolean, settingsHAlign: Int): TextAlign {
        val gfm = table.aligns.getOrNull(c)
        if (isHeader) {
            return if (gfm == TextAlign.Center || gfm == TextAlign.Right) gfm else TextAlign.Start
        }
        if (gfm == TextAlign.Start || gfm == TextAlign.Center || gfm == TextAlign.Right) return gfm
        if (isNumericColumn(table, c)) return TextAlign.Right
        return when (settingsHAlign) {
            1 -> TextAlign.Center
            2 -> TextAlign.Right
            3 -> TextAlign.Justify
            else -> TextAlign.Start
        }
    }

    /** 单元格最终对齐（justify 仅正文段落生效；其余回落左对齐——规范 1/3/4）。 */
    fun cellAlign(colAlign: TextAlign, cellText: String): TextAlign {
        if (colAlign == TextAlign.Justify) {
            return if (isBodyParagraph(cellText)) TextAlign.Justify else TextAlign.Start
        }
        return colAlign
    }

    /** 字号档位 → sp（与 TableStyleController 一致）。 */
    fun bodyFontSizeSp(style: TableStyle): Float = when (style.fontSize) { 0 -> 12f; 2 -> 15f; else -> 13.5f }
    fun headerFontSizeSp(style: TableStyle): Float = when (style.fontSize) { 0 -> 12.5f; 2 -> 15.5f; else -> 14f }
    /** 行高 1.8（规范 6：1.7~1.9 取中上）。 */
    fun lineHeightSp(fontSizeSp: Float): Float = fontSizeSp * 1.8f
}
