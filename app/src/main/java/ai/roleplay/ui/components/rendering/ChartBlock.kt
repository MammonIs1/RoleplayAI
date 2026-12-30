package ai.roleplay.ui.components.rendering

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import ai.roleplay.domain.rendering.ChartRowParser
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

/**
 * 图表渲染（用户需求 2026-12-27：折线图/柱状图/扇形图）。
 * AI 以 ```chart 围栏输出 JSON 规范；原生 Compose Canvas 绘制（无 WebView 依赖）。
 * 解析失败降级为代码块展示（内容不丢）。
 *
 * 列式规范：{"type":"line|bar|pie|donut","title":"...","categories":[...],
 *       "series":[{"name":"...","values":[...]}]}（values/data 键皆兼容；type 支持中文别名）
 * 行式规范（N-2b，specs/01 PART 7）：{"chartType":...,"xKey":...,"series":[...],"data":[...]}
 *       → ChartRowParser 协议映射（缺失值=null 不置 0；scatter/band/横条=增量 2 显式降级）。
 *
 * 可空值模型（N-2b 增量 1，7.7「不丢弃缺失值」）：values 元素 Float?=null 表示缺失——
 * 折线断线不跨接（不虚构趋势）、柱状无柱（类别标签仍在）、饼图无扇区（图例标「缺失」，
 * 其余扇区按非缺失总和重归一）；列式旧数据的 JSON null/非数值亦映射 null（不再静默 0）。
 */

data class ChartSeries(
    val name: String,
    val values: List<Float?>,
    // N-2b 增量 2a（specs/01 7.6 series 级扩展字段；列式旧数据默认值=零行为变化）
    val valuePrefix: String? = null,
    val valueCompact: Boolean = false,
    // N-2b 增量 2b（7.6 band 区间带：lowerKey/upperKey 上下界，与 values 逐行对齐；null=无带）
    val bandLower: List<Float?>? = null,
    val bandUpper: List<Float?>? = null,
)

data class ChartSpec(
    val type: String,
    val title: String?,
    val categories: List<String>,
    val series: List<ChartSeries>,
    // N-2b 增量 2a（specs/01 7.6 顶层扩展字段；默认值=向后兼容）
    val valueSuffix: String? = null,
    val xAxisLabel: String? = null,
    /** axisLabel（7.6 顶层字段，y 轴标签语义）。 */
    val yAxisLabel: String? = null,
    val yAxisMin: Float? = null,
    val yAxisMax: Float? = null,
    // N-2b 增量 2b（scatter 数值 x 域，逐行与 data 对齐；null=非散点）
    val scatterX: List<Float?>? = null,
    // N-2b 增量 2b（7.6 xAxisScale 透传：v1 仅线性渲染，log 未实现=如实登记；字段保留供后续）
    val xAxisScale: String? = null,
    // N-2b 增量 2c（7.3 layout="vertical" 横条转置：类别纵排/数值横轴；仅 bar 有意义，其余类型忽略=false）
    val horizontal: Boolean = false,
)

fun parseChartSpec(raw: String): ChartSpec? = runCatching {
    // rawText 含围栏行（```chart ... ```）——先提取 JSON 主体再解析（否则整段进 JSONObject 必失败）
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val o = JSONObject(raw.substring(start, end + 1))
    // N-2b：行式（chartType，specs/01 PART 7）→ 协议映射；列式（type）→ 既有路径（旧数据零行为变化，
    // 仅可空值升级：JSON null/缺失/非数值 → null，不再静默 0——7.7 不虚构数据）
    if (ChartRowParser.isRowFormat(o)) parseRowChart(o) else parseColumnChart(o)
}.getOrNull()

/** 列式（既有协议）。 */
private fun parseColumnChart(o: JSONObject): ChartSpec? {
    fun normType(t: String): String = when {
        t.contains("line") || t.contains("折线") -> "line"
        t.contains("bar") || t.contains("柱") -> "bar"
        t.contains("donut") || t.contains("ring") || t.contains("环") -> "donut"
        t.contains("pie") || t.contains("扇") || t.contains("饼") -> "pie"
        else -> t.lowercase()
    }
    val type = normType(o.optString("type", "line"))
    val title = o.optString("title").ifBlank { null }
    val cats = o.optJSONArray("categories")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    val seriesArr = o.optJSONArray("series") ?: o.optJSONArray("datasets")
    val series = seriesArr?.let { a ->
        (0 until a.length()).map { si ->
            val s = a.getJSONObject(si)
            val vals = s.optJSONArray("values") ?: s.optJSONArray("data")
            ChartSeries(
                name = s.optString("name").ifBlank { "系列${si + 1}" },
                values = vals?.let { v ->
                    (0 until v.length()).map { idx ->
                        val ev = v.opt(idx)
                        (ev as? Number)?.toFloat() // null/缺失/非数值 → null（可空值模型）
                    }
                } ?: emptyList(),
            )
        }
    } ?: emptyList()
    return ChartSpec(type, title, cats, series).takeIf { it.series.isNotEmpty() && it.series.any { s -> s.values.isNotEmpty() } }
}

/**
 * 行式（specs/01 PART 7）→ ChartSpec（N-2b 增量 1）。
 * 显式降级（→null=代码块，内容不丢）：未知类型（7.8 雷达/热力/面积/桑基不得静默当成已支持）/
 * 无数据 → 降级；scatter/band（增量 2b）与横条 layout=vertical（增量 2c）已交付。
 * N-2 图表协议对齐至此全清（xAxisScale=log 除外——如实登记未实现）。
 */
private fun parseRowChart(o: JSONObject): ChartSpec? {
    val row = ChartRowParser.fromJson(o)
    if (!row.knownType || !row.hasData) return null
    val spec = if (row.chartType == "pie" || row.chartType == "donut") {
        // 饼图：缺失值行连同类别一并滤除（无数据的类别不进饼——渲染侧 null 安全双保险）
        val rs = row.series.firstOrNull() ?: return null
        val pairs = row.categories.mapIndexed { i, c -> c to rs.values.getOrElse(i) { null } }
            .filter { it.second != null }
        if (pairs.isEmpty()) return null
        ChartSpec(
            row.chartType, row.title, pairs.map { it.first },
            listOf(
                ChartSeries(
                    rs.label, pairs.map { it.second!!.toFloat() }, rs.valuePrefix, rs.valueFormatCompact,
                    bandLower = if (rs.hasBand) rs.bandLower.map { it?.toFloat() } else null,
                    bandUpper = if (rs.hasBand) rs.bandUpper.map { it?.toFloat() } else null,
                ),
            ),
            valueSuffix = row.valueSuffix,
            xAxisLabel = row.xAxisLabel,
            yAxisLabel = row.yAxisLabel,
            yAxisMin = row.yAxisMin?.toFloat(),
            yAxisMax = row.yAxisMax?.toFloat(),
        )
    } else {
        ChartSpec(
            row.chartType, row.title, row.categories,
            row.series.map { s ->
                ChartSeries(
                    s.label, s.values.map { it?.toFloat() }, s.valuePrefix, s.valueFormatCompact,
                    bandLower = if (s.hasBand) s.bandLower.map { it?.toFloat() } else null,
                    bandUpper = if (s.hasBand) s.bandUpper.map { it?.toFloat() } else null,
                )
            },
            valueSuffix = row.valueSuffix,
            xAxisLabel = row.xAxisLabel,
            yAxisLabel = row.yAxisLabel,
            yAxisMin = row.yAxisMin?.toFloat(),
            yAxisMax = row.yAxisMax?.toFloat(),
            scatterX = if (row.chartType == "scatter") row.xValues.map { it?.toFloat() } else null,
            xAxisScale = row.xAxisScale,
            // layout="vertical" 仅对 bar 有意义（7.3 柱状图扩展）；其余类型忽略（诚实：不假装转置）
            horizontal = row.chartType == "bar" && row.layoutVertical,
        )
    }
    return spec.takeIf { it.series.isNotEmpty() && it.series.any { s -> s.values.isNotEmpty() } }
}

/** 图表主题色板（首色=主题强调色，后续固定协调色）。 */
@Composable
fun chartPalette(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return listOf(
        scheme.primary, Color(0xFF26A69A), Color(0xFFFFA726), Color(0xFF7E57C2),
        Color(0xFFEC407A), Color(0xFF42A5F5), Color(0xFF66BB6A), scheme.tertiary,
    )
}

@Composable
fun ChartBlock(raw: String, modifier: Modifier = Modifier) {
    val spec = remember(raw) { parseChartSpec(raw) }
    if (spec == null) {
        // 降级：按代码块展示原始内容（不丢）
        RichMarkdown(
            if (!raw.contains("```")) "```json\n$raw\n```" else raw,
            modifier,
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val palette = chartPalette()
    val isPie = spec.type == "pie" || spec.type == "donut"
    Surface(
        modifier.border(1.dp, scheme.outline, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.25f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            spec.title?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
            }
            if (isPie) {
                // AR-20：饼/环只绘首个序列，画布、图例和环心必须使用同一个真实总量。
                val total = remember(spec) { pieTotalOrNull(spec.series.first().values) }
                if (total == null) {
                    Text(
                        "无法绘制饼图：数值须为有限非负数，且总和须大于零。以下是原始数据：",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                    Text(raw, style = MaterialTheme.typography.bodySmall)
                } else {
                    PieChart(spec, palette, total, donut = spec.type == "donut")
                    Spacer(Modifier.height(8.dp))
                    PieLegend(spec, palette, total)
                }
            } else {
                // N-2b：scatter=数值双轴散点（2b）；horizontal=横条转置（2c）；其余=直角坐标
                when {
                    spec.type == "scatter" -> ScatterChart(spec, palette)
                    spec.horizontal -> HorizontalBarChart(spec, palette)
                    else -> CartesianChart(spec, palette, isLine = spec.type == "line")
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    spec.series.forEachIndexed { i, s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(palette[i % palette.size]))
                            Spacer(Modifier.width(4.dp))
                            Text(s.name, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ---- 直角坐标（折线/柱状）----
@Composable
private fun CartesianChart(spec: ChartSpec, palette: List<Color>, isLine: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val gridColor = scheme.outline
    val labelColor = scheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val w = size.width; val h = size.height
        val padL = 38.dp.toPx(); val padR = 8.dp.toPx(); val padT = 8.dp.toPx(); val padB = 24.dp.toPx()
        val plotW = w - padL - padR; val plotH = h - padT - padB
        // N-2b 增量 1：可空值（缺失不入轴域）+ 轴域泛化 [niceMin, niceMax]（负数基线，7.7；
        // 无负数时 niceMin=0，与旧行为逐像素一致——向后兼容）
        val allVals = spec.series.flatMap { it.values }.filterNotNull()
        val minV = allVals.minOrNull() ?: 0f
        val maxV = (allVals.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        // N-2b 增量 2a：yAxisMin/yAxisMax 显式轴域（7.6 顶层字段，优先于 nice 取整）
        val niceMax = spec.yAxisMax ?: niceCeil(maxV)
        val niceMin = spec.yAxisMin ?: if (minV < 0f) -niceCeil(-minV) else 0f
        val range = (niceMax - niceMin).coerceAtLeast(0.0001f)
        fun yPos(v: Float) = padT + plotH * (1f - (v - niceMin) / range)
        // 文本绘制：Compose 1.7 无 DrawScope.drawText 公共扩展——官方路径 drawIntoCanvas+nativeCanvas+Paint
        val paintY = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.RIGHT
        }.applyColor(labelColor)
        val paintX = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(labelColor)
        // 网格 + Y 轴标签（4 等分，值域 [niceMin, niceMax]；刻度格式=顶层 suffix+任一系列 compact）
        val anyCompact = spec.series.any { it.valueCompact }
        for (g in 0..4) {
            val y = padT + plotH * (1f - g / 4f)
            drawLine(gridColor, Offset(padL, y), Offset(w - padR, y), strokeWidth = 1.dp.toPx())
            val label = formatValue(niceMin + range * g / 4f, suffix = spec.valueSuffix, compact = anyCompact)
            drawIntoCanvas { it.nativeCanvas.drawText(label, padL - 5.dp.toPx(), y, paintY) }
        }
        val n = spec.categories.size.coerceAtLeast(1)
        val slot = plotW / n
        // X 轴标签（过密时跳步）
        val step = kotlin.math.ceil(n / (plotW / 44.dp.toPx())).toInt().coerceAtLeast(1)
        spec.categories.forEachIndexed { ci, cat ->
            if (ci % step == 0) {
                drawIntoCanvas { it.nativeCanvas.drawText(cat, padL + ci * slot + slot / 2, h - padB + 14.dp.toPx(), paintX) }
            }
        }
        if (!isLine) {
            // 柱状：分组柱（零基线=零值线；缺失值无柱——不虚构；负值柱向下延伸）
            val groupW = slot * 0.72f
            val barW = groupW / spec.series.size
            val yZero = yPos(0f)
            spec.series.forEachIndexed { si, s ->
                val c = palette[si % palette.size]
                s.values.forEachIndexed { ci, v ->
                    if (v == null) return@forEachIndexed // 缺失 → 无柱（类别标签仍在 X 轴）
                    val yV = yPos(v)
                    val barH = abs(yV - yZero)
                    if (barH <= 0f) return@forEachIndexed // 零值 → 零高度（诚实：值为 0 即无柱）
                    val top = minOf(yV, yZero)
                    val left = padL + ci * slot + (slot - groupW) / 2f + si * barW
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(left + 1.dp.toPx(), top),
                        size = Size((barW - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()), barH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                }
            }
        } else {
            // 折线：缺失断线（连续非缺失 run 各画折线，不跨接缺失——不虚构趋势）+ 全部非缺失数据点
            spec.series.forEachIndexed { si, s ->
                val c = palette[si % palette.size]
                // band 区间带（N-2b 增量 2b，7.6：上下界填充绘于折线之前；两端均非缺失的连续段才绘制）
                val lo = s.bandLower
                val hi = s.bandUpper
                if (lo != null && hi != null) {
                    var bi = 0
                    while (bi < s.values.size) {
                        if (lo[bi] == null || hi[bi] == null) { bi++; continue }
                        var bj = bi
                        while (bj < s.values.size && lo[bj] != null && hi[bj] != null) bj++
                        if (bj - bi >= 2) {
                            val bandPath = Path().apply {
                                for (k in bi until bj) {
                                    val px = padL + k * slot + slot / 2f
                                    if (k == bi) moveTo(px, yPos(hi[k]!!)) else lineTo(px, yPos(hi[k]!!))
                                }
                                for (k in bj - 1 downTo bi) {
                                    val px = padL + k * slot + slot / 2f
                                    lineTo(px, yPos(lo[k]!!))
                                }
                                close()
                            }
                            drawPath(bandPath, color = c.copy(alpha = 0.15f))
                        }
                        bi = bj
                    }
                }
                var i = 0
                while (i < s.values.size) {
                    if (s.values[i] == null) { i++; continue }
                    var j = i
                    while (j < s.values.size && s.values[j] != null) j++
                    val pts = (i until j).map { ci ->
                        Offset(padL + ci * slot + slot / 2f, yPos(s.values[ci]!!))
                    }
                    if (pts.size >= 2) {
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, color = c, style = Stroke(width = 2.dp.toPx()))
                    }
                    i = j
                }
                s.values.forEachIndexed { ci, v ->
                    if (v != null) {
                        val pt = Offset(padL + ci * slot + slot / 2f, yPos(v))
                        drawCircle(color = scheme.surface, center = pt, radius = 4.5.dp.toPx())
                        drawCircle(color = c, center = pt, radius = 3.dp.toPx())
                    }
                }
            }
        }
        // 轴线
        val axisColor = scheme.onSurface.copy(alpha = 0.35f)
        drawLine(axisColor, Offset(padL, padT), Offset(padL, padT + plotH), strokeWidth = 1.dp.toPx())
        drawLine(axisColor, Offset(padL, padT + plotH), Offset(w - padR, padT + plotH), strokeWidth = 1.dp.toPx())
        drawAxisTitles(spec, padL, padT, plotW, plotH, w, h, labelColor)
    }
}

/**
 * 轴标题绘制（N-2b 增量 2a 提取，2b 散点图共用）：
 * xAxisLabel 底部居中 / axisLabel(yAxisLabel) 左侧竖排（nativeCanvas 旋转，本文件既有范式）。
 */
private fun DrawScope.drawAxisTitles(
    spec: ChartSpec, padL: Float, padT: Float, plotW: Float, plotH: Float,
    w: Float, h: Float, labelColor: Color,
) {
    spec.xAxisLabel?.let { lbl ->
        val paintXT = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(labelColor)
        drawIntoCanvas { it.nativeCanvas.drawText(lbl, padL + plotW / 2f, h - 3.dp.toPx(), paintXT) }
    }
    spec.yAxisLabel?.let { lbl ->
        val paintYT = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.LEFT
        }.applyColor(labelColor)
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.rotate(-90f, 9.dp.toPx(), padT + plotH / 2f)
            nc.drawText(lbl, 9.dp.toPx(), padT + plotH / 2f, paintYT)
            nc.restore()
        }
    }
}

// ---- 散点图（N-2b 增量 2b：数值双轴 + 点标记，specs/01 7.5） ----
@Composable
private fun ScatterChart(spec: ChartSpec, palette: List<Color>) {
    val scheme = MaterialTheme.colorScheme
    val gridColor = scheme.outline
    val labelColor = scheme.onSurfaceVariant
    val xs = spec.scatterX
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val w = size.width; val h = size.height
        val padL = 38.dp.toPx(); val padR = 8.dp.toPx(); val padT = 8.dp.toPx(); val padB = 24.dp.toPx()
        val plotW = w - padL - padR; val plotH = h - padT - padB
        // 数值双轴（nice 取整；退化域兜底——单点/空域不除零，缺失轴值点不绘制=诚实）
        val allX = xs?.filterNotNull() ?: emptyList()
        val xMinRaw = allX.minOrNull() ?: 0f
        val xMaxRaw = allX.maxOrNull() ?: 1f
        val allY = spec.series.flatMap { it.values }.filterNotNull()
        val yMinRaw = allY.minOrNull() ?: 0f
        val yMaxRaw = (allY.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val xMin = if (xMinRaw < 0f) -niceCeil(-xMinRaw) else 0f
        val xMax = if (xMaxRaw > xMin) niceCeil(xMaxRaw) else xMin + 1f
        val yMin = spec.yAxisMin ?: if (yMinRaw < 0f) -niceCeil(-yMinRaw) else 0f
        val yMax = spec.yAxisMax ?: niceCeil(yMaxRaw)
        val xRange = (xMax - xMin).coerceAtLeast(0.0001f)
        val yRange = (yMax - yMin).coerceAtLeast(0.0001f)
        fun xPix(v: Float) = padL + plotW * ((v - xMin) / xRange)
        fun yPix(v: Float) = padT + plotH * (1f - (v - yMin) / yRange)
        val paintY = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.RIGHT
        }.applyColor(labelColor)
        val paintX = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(labelColor)
        val anyCompact = spec.series.any { it.valueCompact }
        // 网格 + 双轴标签（各 4 等分）
        for (g in 0..4) {
            val y = padT + plotH * (1f - g / 4f)
            drawLine(gridColor, Offset(padL, y), Offset(w - padR, y), strokeWidth = 1.dp.toPx())
            drawIntoCanvas { it.nativeCanvas.drawText(formatValue(yMin + yRange * g / 4f, suffix = spec.valueSuffix, compact = anyCompact), padL - 5.dp.toPx(), y, paintY) }
            val x = padL + plotW * (g / 4f)
            drawLine(gridColor, Offset(x, padT), Offset(x, padT + plotH), strokeWidth = 1.dp.toPx())
            drawIntoCanvas { it.nativeCanvas.drawText(formatValue(xMin + xRange * g / 4f, compact = anyCompact), x, h - padB + 14.dp.toPx(), paintX) }
        }
        // 数据点（每系列一色；x 或 y 缺失的点不绘制）
        spec.series.forEachIndexed { si, s ->
            val c = palette[si % palette.size]
            s.values.forEachIndexed { i, v ->
                if (v != null) {
                    val xv = xs?.getOrNull(i)
                    if (xv != null) {
                        drawCircle(color = c, center = Offset(xPix(xv), yPix(v)), radius = 3.5.dp.toPx())
                    }
                }
            }
        }
        // 轴线
        val axisColor = scheme.onSurface.copy(alpha = 0.35f)
        drawLine(axisColor, Offset(padL, padT), Offset(padL, padT + plotH), strokeWidth = 1.dp.toPx())
        drawLine(axisColor, Offset(padL, padT + plotH), Offset(w - padR, padT + plotH), strokeWidth = 1.dp.toPx())
        drawAxisTitles(spec, padL, padT, plotW, plotH, w, h, labelColor)
    }
}

// ---- 横向条形图（N-2b 增量 2c：7.3 layout="vertical" 转置——类别纵排/数值横轴） ----
@Composable
private fun HorizontalBarChart(spec: ChartSpec, palette: List<Color>) {
    val scheme = MaterialTheme.colorScheme
    val gridColor = scheme.outline
    val labelColor = scheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val w = size.width; val h = size.height
        val padL = 70.dp.toPx(); val padR = 8.dp.toPx(); val padT = 8.dp.toPx(); val padB = 24.dp.toPx()
        val plotW = w - padL - padR; val plotH = h - padT - padB
        // 值轴（横轴）域：全部系列值（负数基线泛化同 Cartesian；yAxisMin/Max 解释为约束值轴——如实登记）
        val allVals = spec.series.flatMap { it.values }.filterNotNull()
        val minV = allVals.minOrNull() ?: 0f
        val maxV = (allVals.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val niceMax = spec.yAxisMax ?: niceCeil(maxV)
        val niceMin = spec.yAxisMin ?: if (minV < 0f) -niceCeil(-minV) else 0f
        val range = (niceMax - niceMin).coerceAtLeast(0.0001f)
        fun xPix(v: Float) = padL + plotW * ((v - niceMin) / range)
        val paintV = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(labelColor)
        val paintCat = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.RIGHT
        }.applyColor(labelColor)
        val anyCompact = spec.series.any { it.valueCompact }
        // 竖网格 + 值轴标签（底部 4 等分）
        for (g in 0..4) {
            val x = padL + plotW * (g / 4f)
            drawLine(gridColor, Offset(x, padT), Offset(x, padT + plotH), strokeWidth = 1.dp.toPx())
            drawIntoCanvas { it.nativeCanvas.drawText(formatValue(niceMin + range * g / 4f, suffix = spec.valueSuffix, compact = anyCompact), x, h - padB + 14.dp.toPx(), paintV) }
        }
        // 类别行标签（左侧右对齐；measureText 超宽截断加省略号——诚实不溢出）
        val n = spec.categories.size.coerceAtLeast(1)
        val slot = plotH / n
        spec.categories.forEachIndexed { ci, cat ->
            val yMid = padT + ci * slot + slot / 2f
            var label = cat
            if (paintCat.measureText(label) > padL - 6.dp.toPx()) {
                while (label.length > 1 && paintCat.measureText(label + "…") > padL - 6.dp.toPx()) {
                    label = label.dropLast(1)
                }
                label += "…"
            }
            drawIntoCanvas { it.nativeCanvas.drawText(label, padL - 5.dp.toPx(), yMid + 3.dp.toPx(), paintCat) }
        }
        // 分组横条（零基线=零值线；缺失无条；负值向左延伸；零值无条）
        val groupH = slot * 0.72f
        val barH = groupH / spec.series.size
        val xZero = xPix(0f)
        spec.series.forEachIndexed { si, s ->
            val c = palette[si % palette.size]
            s.values.forEachIndexed { ci, v ->
                if (v == null) return@forEachIndexed
                val xV = xPix(v)
                val barLen = abs(xV - xZero)
                if (barLen <= 0f) return@forEachIndexed
                val left = minOf(xV, xZero)
                val top = padT + ci * slot + (slot - groupH) / 2f + si * barH
                drawRoundRect(
                    color = c,
                    topLeft = Offset(left + 1.dp.toPx(), top + 1.dp.toPx()),
                    size = Size(
                        (barLen - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()),
                        (barH - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()),
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }
        }
        // 轴线（左侧类别轴原点线 + 底部值轴）
        val axisColor = scheme.onSurface.copy(alpha = 0.35f)
        drawLine(axisColor, Offset(padL, padT), Offset(padL, padT + plotH), strokeWidth = 1.dp.toPx())
        drawLine(axisColor, Offset(padL, padT + plotH), Offset(w - padR, padT + plotH), strokeWidth = 1.dp.toPx())
        drawAxisTitles(spec, padL, padT, plotW, plotH, w, h, labelColor)
    }
}

// ---- 饼/环 ----
/** 缺失项不入分母。不伪造最小分母，也不让 Float 求和或 360 * v 溢出。 */
internal fun pieTotalOrNull(values: List<Float?>): Double? {
    var total = 0.0
    for (v in values) {
        if (v == null) continue
        if (!v.isFinite() || v < 0f) return null
        total += v.toDouble()
    }
    return total.takeIf { it > 0.0 }
}

private fun pieValueLabel(value: Double, series: ChartSeries, suffix: String?): String {
    // 极小正值沿用单小数格式会读作 0.0；多个有限 Float 的总和也可能超出 Float 范围。
    if (value > Float.MAX_VALUE || value > 0.0 && value < 0.05) {
        return series.valuePrefix.orEmpty() + String.format(java.util.Locale.US, "%.4g", value) + suffix.orEmpty()
    }
    return formatValue(value.toFloat(), series.valuePrefix, suffix, series.valueCompact)
}

@Composable
private fun PieChart(spec: ChartSpec, palette: List<Color>, total: Double, donut: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val vals = spec.series.first().values
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val r = (min(size.width, size.height) / 2f - 10.dp.toPx())
        val cx = size.width / 2f; val cy = size.height / 2f
        val strokeW = r * 0.42f
        val paintPie = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(Color.White)
        val paintDonut = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(scheme.onSurface)
        var start = -90f
        vals.forEachIndexed { i, v ->
            if (v == null || v == 0f) return@forEachIndexed // 保留 palette 槽位，与图例对齐
            val fraction = v / total
            val sweep = (360.0 * fraction).toFloat()
            val c = palette[i % palette.size]
            if (donut) {
                drawArc(
                    color = c, startAngle = start, sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(cx - r + strokeW / 2, cy - r + strokeW / 2),
                    size = Size((r - strokeW / 2) * 2, (r - strokeW / 2) * 2),
                    style = Stroke(width = strokeW),
                )
            } else {
                drawArc(
                    color = c, startAngle = start, sweepAngle = sweep, useCenter = true,
                    topLeft = Offset(cx - r, cy - r), size = Size(r * 2, r * 2),
                )
            }
            // 百分比标签（>8% 的扇区，径向中点）
            if (fraction > 0.08) {
                // 标签径向位置：纯 Double 算术 + java.lang.Math（规避 Kotlin 浮点重载推断陷阱），末端一次性收敛 Float
                val labelR = (if (donut) r - strokeW / 2 else r * 0.62).toDouble()
                val midRad = Math.toRadians((start + sweep / 2f).toDouble())
                val lx = (cx + labelR * Math.cos(midRad)).toFloat()
                val ly = (cy + labelR * Math.sin(midRad)).toFloat()
                drawIntoCanvas { it.nativeCanvas.drawText("${(fraction * 100).toInt()}%", lx, ly + 4.dp.toPx(), paintPie) }
            }
            start += sweep
        }
        if (donut) {
            // 环心总量
            val rs = spec.series.first()
            val totalLabel = pieValueLabel(total, rs, spec.valueSuffix)
            drawIntoCanvas { it.nativeCanvas.drawText(totalLabel, cx, cy + 5.dp.toPx(), paintDonut) }
        }
    }
}

@Composable
private fun PieLegend(spec: ChartSpec, palette: List<Color>, total: Double) {
    val scheme = MaterialTheme.colorScheme
    val rs = spec.series.first()
    val vals = rs.values
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        spec.categories.forEachIndexed { i, cat ->
            val v = vals.getOrElse(i) { null }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(palette[i % palette.size]))
                Spacer(Modifier.width(6.dp))
                Text(cat, style = MaterialTheme.typography.bodySmall, color = scheme.onSurface, modifier = Modifier.weight(1f))
                Text(
                    if (v == null) "$cat · 缺失" else "${pieValueLabel(v.toDouble(), rs, spec.valueSuffix)} · ${(v / total * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---- 工具 ----
private fun niceCeil(v: Float): Float {
    if (v <= 0f) return 1f
    val exp = floor(log10(v.toDouble())).toInt()
    val base = 10.0.pow(exp).toFloat()
    val frac = v / base
    val nice = when {
        frac <= 1f -> 1f
        frac <= 2f -> 2f
        frac <= 5f -> 5f
        else -> 10f
    }
    return nice * base
}

private fun formatNum(v: Float): String =
    if (v == v.toLong().toFloat() && kotlin.math.abs(v) < 1_000_000f) v.toLong().toString()
    else String.format(java.util.Locale.US, "%.1f", v)

/**
 * compact 缩写（7.6 valueFormat=compact，如 1.2万/1.2K）：
 * ≥1亿→X.X亿 / ≥1万→X.X万 / ≥1000→X.XK / 其余同 formatNum 精度；整数去 .0；负数保留符号。
 * 单位阈值含舍入进位（9950→「1.0万」而非「10.0K」；9.95e7→「1.0亿」而非「9950.0万」）。
 * 纯函数（可单测锚定）。
 */
fun compactNumber(v: Float): String {
    val a = abs(v)
    val sign = if (v < 0f) "-" else ""
    fun scaled(div: Float, unit: String): String {
        val n = a / div
        val s = if (n == n.toLong().toFloat()) n.toLong().toString() else String.format(java.util.Locale.US, "%.1f", n)
        return "$sign$s$unit"
    }
    return when {
        a >= 9.95e7f -> scaled(1e8f, "亿")
        a >= 9950f -> scaled(1e4f, "万")
        a >= 1000f -> scaled(1000f, "K")
        else -> formatNum(v)
    }
}

/**
 * 值格式化统一入口（前缀+数值+后缀；compact 按标志切换缩写）。
 * v1 应用面（如实登记）：饼图图例/环心总量用系列级 prefix/compact+顶层 suffix；
 * 直角坐标 Y 轴刻度用顶层 suffix + 「任一系列 compact 即 compact」（多系列混合格式=边缘，未区分）；
 * 折线/柱状逐点数值标签 v1 不绘制（防 clutter），系列级 prefix/compact 仅饼图语境生效。
 */
fun formatValue(v: Float, prefix: String? = null, suffix: String? = null, compact: Boolean = false): String =
    (prefix ?: "") + (if (compact) compactNumber(v) else formatNum(v)) + (suffix ?: "")
/** compose Color → android.graphics.Paint 颜色。 */
private fun android.graphics.Paint.applyColor(c: Color): android.graphics.Paint {
    color = android.graphics.Color.argb(
        (c.alpha * 255).toInt().coerceIn(0, 255),
        (c.red * 255).toInt().coerceIn(0, 255),
        (c.green * 255).toInt().coerceIn(0, 255),
        (c.blue * 255).toInt().coerceIn(0, 255),
    )
    return this
}
