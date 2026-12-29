package ai.roleplay.ui.components.rendering

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
/**
 * 自研表格渲染（mikepenz 0.27.0 无表格组件——表格 AST 无渲染器导致逐格纯文本，
 * 真机视觉诊断确认）。解析 GFM 表格（含对齐语法/转义竖线/空单元格）。
 */

data class ParsedTable(
    val headers: List<String>,
    val aligns: List<TextAlign>,
    val rows: List<List<String>>,
)

/** 解析表格 markdown；非合法 GFM 表（缺分隔行等）返回 null（调用方降级纯文本）。 */
fun parseMarkdownTable(text: String): ParsedTable? = runCatching {
    val lines = text.lines().filter { it.contains("|") && it.isNotBlank() }
    if (lines.size < 2) return null
    fun cells(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0, s.length - 1)
        return s.split(Regex("(?<!\\\\)\\|")).map { it.replace("\\|", "|").trim() }
    }
    val header = cells(lines[0])
    val sep = cells(lines[1])
    if (sep.isEmpty() || sep.any { !it.matches(Regex(":?-{1,}:?")) }) return null
    val aligns = sep.map { c ->
        when {
            c.startsWith(":") && c.endsWith(":") -> TextAlign.Center
            c.endsWith(":") -> TextAlign.Right
            else -> TextAlign.Start
        }
    }
    val rows = lines.drop(2).map { line ->
        val cs = cells(line)
        // 列数对齐：缺列补空，多列截断
        when {
            cs.size < header.size -> cs + List(header.size - cs.size) { "" }
            cs.size > header.size -> cs.take(header.size)
            else -> cs
        }
    }
    ParsedTable(header, aligns, rows)
}.getOrNull()

/**
 * 表格渲染（用户排版规范 2026-12-27，docs/research/11-table-typography-spec.md）：
 * - 列宽内容感知（英文单词 ≤15 字母 word-safe；总宽超出 → 横向滚动不压缩列）；
 * - 对齐优先级：GFM 显式 > 数字列右对齐 > 设置默认（含正文两端对齐）；
 *   表头永不 justify；justify 仅多行正文段落（引擎级 TextAlign.Justify，末行自然不拉伸）；
 * - 单元格 vertical-align: top（可设置）、内边距 12/10dp、行高 1.8；
 * - 单元格内联渲染（InlineSpans：粗/斜/删/码/链/颜色指令/JSON 等宽）；长按保存为图片。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarkdownTable(table: ParsedTable, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val style = TableStyleController.style
    val density = LocalDensity.current
    val context = LocalContext.current
    val gridColor = TableStyleController.gridColor(scheme.onSurface, scheme.primary)
    val linkColor = scheme.primary
    val headerBg = TableStyleController.headerBackground(scheme.surfaceVariant, scheme.primaryContainer)

    val bodyFs = TableLayoutEngine.bodyFontSizeSp(style)
    val headerFs = TableLayoutEngine.headerFontSizeSp(style)
    val bodyStyle = TextStyle(
        fontSize = bodyFs.sp,
        lineHeight = TableLayoutEngine.lineHeightSp(bodyFs).sp,
        color = scheme.onSurface,
    )
    val headerTextStyle = TextStyle(
        fontSize = headerFs.sp,
        lineHeight = TableLayoutEngine.lineHeightSp(headerFs).sp,
        color = scheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (style.borders) Modifier.border(1.dp, gridColor, RoundedCornerShape(10.dp)) else Modifier)
            // 用户需求：长按表格保存为图片（下载/RoleplayAI）
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    val bmp = renderTableToBitmap(table, density.density)
                    val path = LocalSaver.savePng(context, "table-${LocalSaver.stamp()}.png", bmp)
                    LocalSaver.toast(context, if (path != null) "表格已保存：$path" else "表格保存失败")
                },
            ),
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        // 用户规则：列宽=最宽单元格；仅长段落允许换行。
        // 测量用 Compose TextMeasurer（与渲染同引擎，度量一致——Paint 混用会度量差折行，「Token/s」事故根因）
        val textMeasurer = rememberTextMeasurer()
        val mBody = remember(bodyFs) { TextStyle(fontSize = bodyFs.sp, lineHeight = TableLayoutEngine.lineHeightSp(bodyFs).sp) }
        val mHeader = remember(headerFs) { TextStyle(fontSize = headerFs.sp, fontWeight = FontWeight.SemiBold, lineHeight = TableLayoutEngine.lineHeightSp(headerFs).sp) }
        val mBold = remember(bodyFs) { TextStyle(fontSize = bodyFs.sp, fontWeight = FontWeight.Bold, lineHeight = TableLayoutEngine.lineHeightSp(bodyFs).sp) }
        val mMono = remember(bodyFs) { TextStyle(fontSize = bodyFs.sp * 0.92, fontFamily = FontFamily.Monospace, lineHeight = TableLayoutEngine.lineHeightSp(bodyFs).sp) }
        val widths = remember(table, textMeasurer, mBody, mHeader, mBold, mMono) {
            TableLayoutEngine.columnWidths(table, density.density) { req ->
                val st = when {
                    req.isHeader -> mHeader
                    req.bold -> mBold
                    req.mono -> mMono
                    else -> mBody
                }
                textMeasurer.measure(req.text, st).size.width.toFloat()
            }
        }
        val total = widths.sum()
        // AR-19：全空表格 total=0 → weight(w/total)=0/0=NaN 或 x/0=Infinity 布局风险（render-reviewer 确证）；
        // 空表回落等分（每列权重 1，有限值）
        val colWeight: (Float) -> Float = { w -> if (total <= 0f) 1f else w / total }
        val scrollable = total > maxWidthPx
        val bodyVAlign = when (style.vAlign) {
            1 -> Alignment.CenterVertically
            2 -> Alignment.Bottom
            else -> Alignment.Top
        }
        // 单元格内容垂直对齐（Box contentAlignment；边框由 fillMaxHeight 拉通行高）
        val bodyContentAlignment = when (style.vAlign) {
            1 -> Alignment.CenterStart
            2 -> Alignment.BottomStart
            else -> Alignment.TopStart
        }
        val headerAligns = remember(table, style.hAlign) {
            table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, true, style.hAlign) }
        }
        val colAligns = remember(table, style.hAlign) {
            table.headers.indices.map { TableLayoutEngine.columnAlign(table, it, false, style.hAlign) }
        }
        Column(
            if (scrollable) Modifier.horizontalScroll(rememberScrollState())
            else Modifier.fillMaxWidth()
        ) {
            // 表头（永不 justify；底色由模板决定）
            // IntrinsicSize.Min：行高=最高单元格；fillMaxHeight：每格边框拉通整行高（用户反馈修复）
            Row(
                Modifier
                    .then(if (!scrollable) Modifier.fillMaxWidth() else Modifier)
                    .height(IntrinsicSize.Min),
            ) {
                table.headers.forEachIndexed { i, h ->
                    val w = widths.getOrElse(i) { 64f * density.density }
                    Box(
                        Modifier
                            .then(if (scrollable) Modifier.width(with(density) { w.toDp() }) else Modifier.weight(colWeight(w)))
                            .fillMaxHeight()
                            .then(if (style.borders) Modifier.border(0.5.dp, gridColor) else Modifier)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            InlineSpans.build(h, linkColor),
                            style = headerTextStyle,
                            textAlign = headerAligns.getOrElse(i) { TextAlign.Start },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // 数据行（对齐/justify/JSON 等宽按规范决策；边框拉通最高单元格行高）
            table.rows.forEach { row ->
                Row(
                    Modifier
                        .then(if (!scrollable) Modifier.fillMaxWidth() else Modifier)
                        .height(IntrinsicSize.Min),
                ) {
                    row.forEachIndexed { i, c ->
                        val w = widths.getOrElse(i) { 64f * density.density }
                        val cellAlign = TableLayoutEngine.cellAlign(colAligns.getOrElse(i) { TextAlign.Start }, c)
                        val cellBase = if (InlineSpans.isJsonLike(c)) {
                            bodyStyle.copy(fontFamily = FontFamily.Monospace, fontSize = bodyFs.sp * 0.92)
                        } else bodyStyle
                        Box(
                            Modifier
                                .then(if (scrollable) Modifier.width(with(density) { w.toDp() }) else Modifier.weight(colWeight(w)))
                                .fillMaxHeight()
                                .then(if (style.borders) Modifier.border(0.5.dp, gridColor) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = bodyContentAlignment,
                        ) {
                            Text(
                                InlineSpans.build(c, linkColor),
                                style = cellBase,
                                textAlign = cellAlign,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
