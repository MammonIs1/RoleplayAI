package ai.roleplay.domain.rendering

import org.json.JSONObject

/**
 * N-2a · 行式图表协议模型与解析器——ChatGPT 风格原生输出规范
 * （docs/specs/01-chatgpt-native-output-v1.0.md）PART 7 的协议对齐层。
 *
 * 协议差（A3 盘点 §1.0，N-2 的存在理由）：
 * - 规范 = 行式：{chartType, xKey, series:[{dataKey,label}], data:[{xKey 值, dataKey 值…}]}
 *   ——data 是对象行数组，series 用 dataKey 引用行内字段；饼图用 nameKey/valueKey（7.4）。
 * - 我方既有 = 列式：{type, categories, series:[{name, values}]}（ChartBlock.parseChartSpec）。
 *
 * 本件职责（N-2a，纯数据层，零渲染改动）：
 * 把行式 JSON 解析为类型化模型 [ChartRowChart]（含全部 7.6 可选字段），并预提取
 * categories/series 列视图（line/bar/pie/donut 可直接消费；scatter/band 的坐标与区间
 * 数据保留在 rows/series 内供渲染侧使用）。行式→列式 [ChartSpec] 的转换与渲染接线
 * （可空值模型/断线/空柱/饼跳过/compact 格式化/轴透传/scatter Canvas/band 带/横条）
 * = N-2b（下一子轮，消费本件经测试的输出）。
 *
 * 诚实原则（7.7「不要丢弃负数、零值或缺失值」）：
 * - 缺失值（行内无该 dataKey / JSON null / 非数值）→ null（绝不静默置 0——置 0 = 虚构数据）；
 * - 负数/零值原样保留；
 * - 7.8 边界：雷达/热力/面积/桑基等未实现类型 → knownType=false（渲染侧走显式降级，
 *   不得静默当成已支持）；donut 为我方已实现的超集资产（A3 §1.8 裁决保留）→ known。
 *
 * 行式检测（与列式围栏通道共存）：顶层含 "chartType" → 行式；含 "type" → 列式（既有）。
 * 检测歧义时按列式（保守，不改变既有行为）。
 */

/** 行式系列（7.6 series 级字段全量提取）。 */
data class ChartRowSeries(
    val dataKey: String,
    /** label ?: dataKey（模型未给 label 时的诚实回落）。 */
    val label: String,
    /** 与 data 行一一对应；null = 缺失（行内无该字段 / JSON null / 非数值）。 */
    val values: List<Double?>,
    val valueFormatCompact: Boolean = false,
    val valuePrefix: String? = null,
    /** band=true 且 lowerKey/upperKey 存在时的区间界（与行一一对应，null=缺失）。 */
    val hasBand: Boolean = false,
    val bandLower: List<Double?> = emptyList(),
    val bandUpper: List<Double?> = emptyList(),
)

/** 行式图表解析结果（7.1-7.6 全量）。 */
data class ChartRowChart(
    /** 归一化小写类型：line/bar/pie/donut/scatter/其他原文。 */
    val chartType: String,
    /** 渲染器可画类型（line/bar/pie/donut/scatter）；7.8 未实现类型 = false → 显式降级。 */
    val knownType: Boolean,
    val title: String?,
    val xKey: String?,
    val nameKey: String?,
    val valueKey: String?,
    /** 列视图：line/bar/scatter = 各行 xKey 值；pie = 各行 nameKey 值。行缺失该键 → ""（诚实：不虚构）。 */
    val categories: List<String>,
    val series: List<ChartRowSeries>,
    /** scatter 数值 x 值（7.5：xKey 为数值坐标非类别；逐行与 data 对齐，缺失→null）。非 scatter 为空。 */
    val xValues: List<Double?> = emptyList(),
    /** layout="vertical" → 横向条形图（7.3 扩展；渲染 = N-2b）。 */
    val layoutVertical: Boolean = false,
    val xAxisLabel: String? = null,
    /** axisLabel（7.6 顶层字段，y 轴标签语义）。 */
    val yAxisLabel: String? = null,
    val valueSuffix: String? = null,
    val yAxisMin: Double? = null,
    val yAxisMax: Double? = null,
    val xAxisScale: String? = null,
) {
    /** 有可渲染数据（任一系列至少一个非缺失值）；否则渲染侧应降级。 */
    val hasData: Boolean
        get() = series.any { s -> s.values.any { it != null } }
}

object ChartRowParser {

    /** 顶层含 chartType → 行式协议（列式用 type；歧义按列式，保守不变既有行为）。 */
    fun isRowFormat(json: JSONObject): Boolean = json.has("chartType")

    /** 容错提取（首 { 尾 } 截取，与 parseChartSpec 同范式）+ 行式解析；非行式/畸形 → null。 */
    fun parse(raw: String): ChartRowChart? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val o = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
        if (!isRowFormat(o)) return null
        return fromJson(o)
    }

    fun fromJson(o: JSONObject): ChartRowChart {
        val chartType = normType(o.optString("chartType"))
        val known = chartType in KNOWN_TYPES
        val title = o.optString("title").ifBlank { null }
        val xKey = o.optString("xKey").ifBlank { null }
        val nameKey = o.optString("nameKey").ifBlank { null }
        val valueKey = o.optString("valueKey").ifBlank { null }

        val dataArr = o.optJSONArray("data")
        val rowCount = dataArr?.length() ?: 0

        // 行数据读取助手
        fun rowStr(r: Int, key: String?): String? {
            if (key == null || dataArr == null || r >= rowCount) return null
            val v = dataArr.optJSONObject(r)?.opt(key) ?: return null
            return when (v) {
                is String -> v
                is Number -> v.toString()
                else -> null // JSONObject.NULL/布尔/对象等 → 缺失（不虚构字符串）
            }
        }
        fun rowNum(r: Int, key: String?): Double? {
            if (key == null || dataArr == null || r >= rowCount) return null
            val v = dataArr.optJSONObject(r)?.opt(key) ?: return null
            return when (v) {
                is Number -> v.toDouble()
                is String -> v.trim().toDoubleOrNull() // 模型偶发字符串数值：可解析才接受
                else -> null
            }
        }

        // categories：pie 用 nameKey，其余用 xKey（行缺失 → ""，不虚构）
        val catKey = if (chartType == "pie" || chartType == "donut") (nameKey ?: xKey) else xKey
        val categories = (0 until rowCount).map { rowStr(it, catKey) ?: "" }

        // scatter 数值 x 值（增量 2b：散点 x 轴为数值域，非类别槽位）
        val xValues = if (chartType == "scatter") (0 until rowCount).map { rowNum(it, xKey) } else emptyList()

        // series：饼图单系列走 valueKey；其余按 series[].dataKey（无 series 数组时尽力从行推断——诚实回落空）
        val seriesArr = o.optJSONArray("series")
        val series = mutableListOf<ChartRowSeries>()
        // 行读取器显式传参（无共享可变状态——并发安全由设计保证）
        fun seriesOf(dataKey: String, label: String, sObj: JSONObject): ChartRowSeries {
            val values = (0 until rowCount).map { rowNum(it, dataKey) }
            val lowerKey = sObj.optString("lowerKey")
            val upperKey = sObj.optString("upperKey")
            val hasBand = sObj.optBoolean("band") && (lowerKey.isNotBlank() || upperKey.isNotBlank())
            return ChartRowSeries(
                dataKey = dataKey,
                label = label,
                values = values,
                valueFormatCompact = sObj.optString("valueFormat").equals("compact", ignoreCase = true),
                valuePrefix = sObj.optString("valuePrefix").ifBlank { null },
                hasBand = hasBand,
                bandLower = if (lowerKey.isNotBlank()) (0 until rowCount).map { rowNum(it, lowerKey) } else emptyList(),
                bandUpper = if (upperKey.isNotBlank()) (0 until rowCount).map { rowNum(it, upperKey) } else emptyList(),
            )
        }
        if ((chartType == "pie" || chartType == "donut") && valueKey != null) {
            // 系列级属性（valueFormat/valuePrefix/band）优先取 series 数组首项；无 series 数组回落顶层
            val firstSeries = seriesArr?.optJSONObject(0) ?: o
            series += seriesOf(valueKey, valueKey, firstSeries)
        } else if (seriesArr != null) {
            for (si in 0 until seriesArr.length()) {
                val s = seriesArr.optJSONObject(si) ?: continue
                val dk = s.optString("dataKey")
                if (dk.isBlank()) continue
                series += seriesOf(dk, s.optString("label").ifBlank { dk }, s)
            }
        }

        return ChartRowChart(
            chartType = chartType,
            knownType = known,
            title = title,
            xKey = xKey,
            nameKey = nameKey,
            valueKey = valueKey,
            categories = categories,
            series = series,
            xValues = xValues,
            layoutVertical = o.optString("layout").equals("vertical", ignoreCase = true),
            xAxisLabel = o.optString("xAxisLabel").ifBlank { null },
            yAxisLabel = o.optString("axisLabel").ifBlank { null },
            valueSuffix = o.optString("valueSuffix").ifBlank { null },
            yAxisMin = o.optNullableNum("yAxisMin"),
            yAxisMax = o.optNullableNum("yAxisMax"),
            xAxisScale = o.optString("xAxisScale").ifBlank { null },
        )
    }

    private fun JSONObject.optNullableNum(key: String): Double? {
        val v = opt(key) ?: return null
        return when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }
    }

    /** 类型归一（中英别名，与 ChartBlock.normType 同语义 + scatter/散点；小写化）。 */
    private fun normType(t: String): String {
        val s = t.trim().lowercase()
        return when {
            s.contains("line") || s.contains("折线") -> "line"
            s.contains("bar") || s.contains("柱") -> "bar"
            s.contains("donut") || s.contains("ring") || s.contains("环") -> "donut"
            s.contains("pie") || s.contains("扇") || s.contains("饼") -> "pie"
            s.contains("scatter") || s.contains("散点") -> "scatter"
            else -> s
        }
    }

    /** 渲染器可画类型（N-2b 交付 scatter Canvas 后仍在此集合——knownType 语义=已规划实现）。 */
    private val KNOWN_TYPES = setOf("line", "bar", "pie", "donut", "scatter")
}
