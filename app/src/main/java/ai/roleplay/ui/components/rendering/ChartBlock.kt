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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

/**
 * 图表渲染（用户需求 2026-12-27：折线图/柱状图/扇形图）。
 * AI 以 ```chart 围栏输出 JSON 规范；原生 Compose Canvas 绘制（无 WebView 依赖）。
 * 解析失败降级为代码块展示（内容不丢）。
 *
 * 规范：{"type":"line|bar|pie|donut","title":"...","categories":[...],
 *       "series":[{"name":"...","values":[...]}]}（values/data 键皆兼容；type 支持中文别名）
 */

data class ChartSeries(val name: String, val values: List<Float>)

data class ChartSpec(
    val type: String,
    val title: String?,
    val categories: List<String>,
    val series: List<ChartSeries>,
)

fun parseChartSpec(raw: String): ChartSpec? = runCatching {
    // rawText 含围栏行（```chart ... ```）——先提取 JSON 主体再解析（否则整段进 JSONObject 必失败）
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val o = JSONObject(raw.substring(start, end + 1))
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
                values = vals?.let { v -> (0 until v.length()).map { v.optDouble(it).toFloat() } } ?: emptyList(),
            )
        }
    } ?: emptyList()
    ChartSpec(type, title, cats, series).takeIf { it.series.isNotEmpty() && it.series.any { s -> s.values.isNotEmpty() } }
}.getOrNull()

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
                PieChart(spec, palette, donut = spec.type == "donut")
                Spacer(Modifier.height(8.dp))
                PieLegend(spec, palette)
            } else {
                CartesianChart(spec, palette, isLine = spec.type == "line")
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
        val allVals = spec.series.flatMap { it.values }
        val maxV = (allVals.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val niceMax = niceCeil(maxV)
        // 文本绘制：Compose 1.7 无 DrawScope.drawText 公共扩展——官方路径 drawIntoCanvas+nativeCanvas+Paint
        val paintY = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.RIGHT
        }.applyColor(labelColor)
        val paintX = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
        }.applyColor(labelColor)
        // 网格 + Y 轴标签（4 等分）
        for (g in 0..4) {
            val y = padT + plotH * (1f - g / 4f)
            drawLine(gridColor, Offset(padL, y), Offset(w - padR, y), strokeWidth = 1.dp.toPx())
            val label = formatNum(niceMax * g / 4f)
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
            // 柱状：分组柱
            val groupW = slot * 0.72f
            val barW = groupW / spec.series.size
            spec.series.forEachIndexed { si, s ->
                val c = palette[si % palette.size]
                s.values.forEachIndexed { ci, v ->
                    val barH = plotH * (v / niceMax)
                    val left = padL + ci * slot + (slot - groupW) / 2f + si * barW
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(left + 1.dp.toPx(), padT + plotH - barH),
                        size = Size((barW - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()), barH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                }
            }
        } else {
            // 折线：路径 + 数据点
            spec.series.forEachIndexed { si, s ->
                val c = palette[si % palette.size]
                val pts = s.values.mapIndexed { ci, v ->
                    Offset(padL + ci * slot + slot / 2f, padT + plotH * (1f - v / niceMax))
                }
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(path, color = c, style = Stroke(width = 2.dp.toPx()))
                }
                pts.forEach {
                    drawCircle(color = scheme.surface, center = it, radius = 4.5.dp.toPx())
                    drawCircle(color = c, center = it, radius = 3.dp.toPx())
                }
            }
        }
        // 轴线
        val axisColor = scheme.onSurface.copy(alpha = 0.35f)
        drawLine(axisColor, Offset(padL, padT), Offset(padL, padT + plotH), strokeWidth = 1.dp.toPx())
        drawLine(axisColor, Offset(padL, padT + plotH), Offset(w - padR, padT + plotH), strokeWidth = 1.dp.toPx())
    }
}

// ---- 饼/环 ----
@Composable
private fun PieChart(spec: ChartSpec, palette: List<Color>, donut: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val vals = spec.series.first().values
    val total = vals.sum().coerceAtLeast(0.0001f)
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
            val sweep = 360f * v / total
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
            // 百分比标签（>8% 的扇区，径向中点；纯 Float 三角，避免 Double 混算推断问题）
            if (v / total > 0.08f) {
                // 标签径向位置：纯 Double 算术 + java.lang.Math（规避 Kotlin 浮点重载推断陷阱），末端一次性收敛 Float
                val labelR = (if (donut) r - strokeW / 2 else r * 0.62).toDouble()
                val midRad = Math.toRadians((start + sweep / 2f).toDouble())
                val lx = (cx + labelR * Math.cos(midRad)).toFloat()
                val ly = (cy + labelR * Math.sin(midRad)).toFloat()
                drawIntoCanvas { it.nativeCanvas.drawText("${(v / total * 100).toInt()}%", lx, ly + 4.dp.toPx(), paintPie) }
            }
            start += sweep
        }
        if (donut) {
            // 环心总量
            drawIntoCanvas { it.nativeCanvas.drawText(formatNum(total), cx, cy + 5.dp.toPx(), paintDonut) }
        }
    }
}

@Composable
private fun PieLegend(spec: ChartSpec, palette: List<Color>) {
    val scheme = MaterialTheme.colorScheme
    val vals = spec.series.first().values
    val total = vals.sum().coerceAtLeast(0.0001f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        spec.categories.forEachIndexed { i, cat ->
            val v = vals.getOrElse(i) { 0f }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(palette[i % palette.size]))
                Spacer(Modifier.width(6.dp))
                Text(cat, style = MaterialTheme.typography.bodySmall, color = scheme.onSurface, modifier = Modifier.weight(1f))
                Text(
                    "${formatNum(v)} · ${(v / total * 100).toInt()}%",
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
