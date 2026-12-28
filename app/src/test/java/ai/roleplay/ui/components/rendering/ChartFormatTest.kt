package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-2b 增量 2a · 值格式化纯函数测试（specs/01 7.6：valueFormat=compact 如 1.2万/1.2K +
 * valuePrefix/valueSuffix）+ 行式可选字段透传 ChartSpec。
 */
class ChartFormatTest {

    // ---- compactNumber（万/亿/K 缩写） ----

    @Test
    fun compactBelowThousandUnchanged() {
        assertEquals("999", compactNumber(999f))
        assertEquals("0", compactNumber(0f))
        assertEquals("12.5", compactNumber(12.5f))
    }

    @Test
    fun compactKilobyteRange() {
        assertEquals("1K", compactNumber(1000f))
        assertEquals("1.2K", compactNumber(1200f))
        assertEquals("9.9K", compactNumber(9949f)) // K 区间上限（9950 起舍入进位到万）
    }

    @Test
    fun compactRolloverAtUnitBoundary() {
        // 舍入进位：9999→「1.0万」而非「10.0K」；99,500,000→「1.0亿」而非「9950.0万」
        // （测试值避开 Float 精度陷阱：1e8 附近间距=8，99,499,999f 实际等于 99,500,000f）
        assertEquals("1.0万", compactNumber(9999f))
        assertEquals("1.0万", compactNumber(9950f))
        assertEquals("1.0亿", compactNumber(99_500_000f))
        assertEquals("9940万", compactNumber(99_400_000f)) // 亿阈值下仍走万（9940.0 整数去 .0）
    }

    @Test
    fun compactWanRange() {
        assertEquals("1万", compactNumber(10000f))
        assertEquals("1.2万", compactNumber(12000f))
        assertEquals("12.3万", compactNumber(123456f))
        assertEquals("999.9万", compactNumber(9999000f))
    }

    @Test
    fun compactYiRange() {
        assertEquals("1亿", compactNumber(1e8f))
        assertEquals("1.2亿", compactNumber(120000000f))
        assertEquals("3.5亿", compactNumber(350000000f))
    }

    @Test
    fun compactNegativeKeepsSign() {
        assertEquals("-1.2K", compactNumber(-1200f))
        assertEquals("-5万", compactNumber(-50000f))
        assertEquals("-1.2亿", compactNumber(-120000000f))
    }

    // ---- formatValue（前缀+数值+后缀组合） ----

    @Test
    fun formatValueCombinations() {
        assertEquals("1200", formatValue(1200f))
        assertEquals("1.2K", formatValue(1200f, compact = true))
        assertEquals("¥1.2万", formatValue(12000f, prefix = "¥", compact = true))
        assertEquals("1.2ms", formatValue(1.2f, suffix = "ms"))
        assertEquals("¥999", formatValue(999f, prefix = "¥"))
        assertEquals("-1.2K ms", formatValue(-1200f, suffix = " ms", compact = true))
    }

    // ---- 行式可选字段透传 ChartSpec（7.6 顶层+系列级） ----

    @Test
    fun rowOptionalFieldsPassthrough() {
        val src = """
            {"chartType":"bar","title":"t","xKey":"k","series":[{"dataKey":"v","valueFormat":"compact","valuePrefix":"¥"}],
             "data":[{"k":"a","v":12500}],
             "valueSuffix":"元","xAxisLabel":"模型","axisLabel":"消耗","yAxisMin":0,"yAxisMax":20000}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals("元", spec.valueSuffix)
        assertEquals("模型", spec.xAxisLabel)
        assertEquals("消耗", spec.yAxisLabel)
        assertEquals(0f, spec.yAxisMin)
        assertEquals(20000f, spec.yAxisMax)
        assertEquals("¥", spec.series[0].valuePrefix)
        assertEquals(true, spec.series[0].valueCompact)
    }

    @Test
    fun columnFormatDefaultsUnchanged() {
        // 列式旧数据：新字段全默认（零行为变化）
        val spec = parseChartSpec("""{"type":"line","categories":["a"],"series":[{"name":"s","values":[1]}]}""")!!
        assertEquals(null, spec.valueSuffix)
        assertEquals(null, spec.xAxisLabel)
        assertEquals(null, spec.yAxisLabel)
        assertEquals(null, spec.yAxisMin)
        assertEquals(null, spec.yAxisMax)
        assertEquals(null, spec.series[0].valuePrefix)
        assertEquals(false, spec.series[0].valueCompact)
    }

    @Test
    fun pieSeriesFormatFieldsPassthrough() {
        val src = """
            {"chartType":"pie","nameKey":"n","valueKey":"v","series":[{"dataKey":"v","valueFormat":"compact"}],
             "data":[{"n":"a","v":15000}],"valueSuffix":"次"}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals(true, spec.series[0].valueCompact)
        assertEquals("次", spec.valueSuffix)
    }
}