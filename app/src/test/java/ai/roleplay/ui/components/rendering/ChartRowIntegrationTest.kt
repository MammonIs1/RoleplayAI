package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-2b · 行式协议端到端集成测试——parseChartSpec 双通道（行式 chartType / 列式 type）：
 * 行式夹具 = 规范 PART 7.2-7.5 原文；显式降级（7.8 未知类型 / 无数据）→ null=代码块。
 * 增量 2b/2c 后 scatter/band/横条已交付（不再降级）。
 * 可空值模型：缺失 → null 不置 0（7.7 不虚构数据）。
 */
class ChartRowIntegrationTest {

    private val lineRow = """
        {
          "chartType": "line", "xKey": "month",
          "series": [{"dataKey": "gpt", "label": "GPT"}, {"dataKey": "gemini", "label": "Gemini"}],
          "data": [
            {"month": "1月", "gpt": 100, "gemini": 80},
            {"month": "2月", "gpt": 150, "gemini": 120}
          ]
        }
    """.trimIndent()

    @Test
    fun rowLineEndToEnd() {
        val spec = parseChartSpec(lineRow)!!
        assertEquals("line", spec.type)
        assertEquals(listOf("1月", "2月"), spec.categories)
        assertEquals(2, spec.series.size)
        assertEquals("GPT", spec.series[0].name)
        assertEquals(listOf(100f, 150f), spec.series[0].values)
        assertEquals("Gemini", spec.series[1].name)
        assertEquals(listOf(80f, 120f), spec.series[1].values)
    }

    @Test
    fun rowBarEndToEnd() {
        val src = """
            {"chartType":"bar","xKey":"model","series":[{"dataKey":"usage","label":"Token 消耗"}],
             "data":[{"model":"GPT","usage":1200},{"model":"Gemini","usage":900}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals("bar", spec.type)
        assertEquals(listOf("GPT", "Gemini"), spec.categories)
        assertEquals(listOf(1200f, 900f), spec.series[0].values)
    }

    @Test
    fun rowPieEndToEnd() {
        val src = """
            {"chartType":"pie","nameKey":"provider","valueKey":"usage","series":[{"dataKey":"usage"}],
             "data":[{"provider":"NVIDIA","usage":40},{"provider":"Google","usage":35},{"provider":"OpenAI","usage":25}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals("pie", spec.type)
        assertEquals(listOf("NVIDIA", "Google", "OpenAI"), spec.categories)
        assertEquals(listOf(40f, 35f, 25f), spec.series[0].values)
    }

    @Test
    fun rowDonutChineseAlias() {
        val src = """
            {"chartType":"环形图","nameKey":"n","valueKey":"v","series":[{"dataKey":"v"}],
             "data":[{"n":"a","v":60},{"n":"b","v":40}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals("donut", spec.type)
        assertEquals(listOf(60f, 40f), spec.series[0].values)
    }

    @Test
    fun invalidPieAndDonutCannotProduceSlices() {
        val sources = listOf(
            """{"chartType":"pie","nameKey":"n","valueKey":"v","series":[{"dataKey":"v"}],"data":[{"n":"a","v":5},{"n":"b","v":-1}]}""",
            """{"type":"环形图","series":[{"values":[-7,-1]}]}""",
            """{"type":"donut","series":[{"values":[0,null,0]}]}""",
            """{"type":"pie","series":[{"values":[null,null]}]}""",
            """{"type":"pie","series":[{"values":[1,1e50]}]}""",
        )
        for (source in sources) {
            val spec = parseChartSpec(source)!!
            assertTrue(spec.type in setOf("pie", "donut"))
            assertNull(source, pieTotalOrNull(spec.series.first().values))
        }
        assertNull(pieTotalOrNull(listOf(Float.NaN, 1f)))
    }

    @Test
    fun pieUsesActualTotalAtBothFloatExtremes() {
        val tiny = 1e-9f
        assertEquals(tiny.toDouble(), pieTotalOrNull(listOf(null, 0f, tiny))!!, 0.0)
        assertEquals(2.0 * Float.MAX_VALUE, pieTotalOrNull(listOf(Float.MAX_VALUE, Float.MAX_VALUE))!!, 0.0)
    }

    @Test
    fun rowMissingValueIsNullNotZero() {
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"a"},{"dataKey":"b"}],
             "data":[{"m":"x","a":1,"b":2},{"m":"y","a":3}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals(listOf(1f, 3f), spec.series[0].values)
        assertEquals(listOf(2f, null), spec.series[1].values) // 缺失 → null（不置 0）
    }

    @Test
    fun rowNegativeAndZeroPreserved() {
        val src = """
            {"chartType":"bar","xKey":"k","series":[{"dataKey":"v"}],
             "data":[{"k":"a","v":-5},{"k":"b","v":0},{"k":"c","v":3}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals(listOf(-5f, 0f, 3f), spec.series[0].values)
    }

    @Test
    fun rowPieMissingRowFilteredWithCategory() {
        // 饼图缺失行：类别与值同步滤除（无数据类别不进饼，保持对齐）
        val src = """
            {"chartType":"pie","nameKey":"n","valueKey":"v","series":[{"dataKey":"v"}],
             "data":[{"n":"a","v":60},{"n":"b"},{"n":"c","v":40}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals(listOf("a", "c"), spec.categories)
        assertEquals(listOf(60f, 40f), spec.series[0].values)
    }

    @Test
    fun rowUnknownTypeDegradesToNull() {
        // 7.8：雷达/热力/面积/桑基未实现 → null（渲染侧降级代码块，不静默当成已支持）
        for (t in listOf("radar", "雷达图", "heatmap", "面积图", "sankey")) {
            val src = """{"chartType":"$t","xKey":"k","series":[{"dataKey":"v"}],"data":[{"k":"a","v":1}]}"""
            assertNull("未知类型应降级：$t", parseChartSpec(src))
        }
    }

    @Test
    fun rowVerticalBarNowParsesAsHorizontal() {
        // 增量 2c：横条（layout=vertical）已交付——horizontal 标志（转置渲染）
        val vertical = """
            {"chartType":"bar","xKey":"k","layout":"vertical","series":[{"dataKey":"v"}],
             "data":[{"k":"a","v":1},{"k":"b","v":2}]}
        """.trimIndent()
        val spec = parseChartSpec(vertical)!!
        assertEquals("bar", spec.type)
        assertTrue(spec.horizontal)
        assertEquals(listOf("a", "b"), spec.categories)
        assertEquals(listOf(1f, 2f), spec.series[0].values)
    }

    @Test
    fun verticalLayoutIgnoredForNonBar() {
        // layout=vertical 仅对 bar 有意义（7.3）；line 带该字段 → horizontal=false（不假装转置）
        val src = """
            {"chartType":"line","xKey":"m","layout":"vertical","series":[{"dataKey":"v"}],
             "data":[{"m":"x","v":1}]}
        """.trimIndent()
        assertFalse(parseChartSpec(src)!!.horizontal)
    }

    @Test
    fun regularBarNotHorizontal() {
        val src = """
            {"chartType":"bar","xKey":"k","series":[{"dataKey":"v"}],"data":[{"k":"a","v":1}]}
        """.trimIndent()
        assertFalse(parseChartSpec(src)!!.horizontal)
    }

    @Test
    fun rowScatterNowParsesWithNumericX() {
        // 增量 2b：scatter 已交付——数值 x 域（scatterX）+ y 值
        val src = """
            {"chartType":"scatter","xKey":"latency","series":[{"dataKey":"quality","label":"性能"}],
             "data":[{"latency":100,"quality":95},{"latency":150,"quality":90}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals("scatter", spec.type)
        assertEquals(listOf(100f, 150f), spec.scatterX)
        assertEquals(listOf(95f, 90f), spec.series[0].values)
        assertEquals("性能", spec.series[0].name)
    }

    @Test
    fun rowScatterMissingXPointKeptAsNull() {
        // 散点缺失 x → null（渲染侧该点不绘制，不虚构坐标）
        val src = """
            {"chartType":"scatter","xKey":"latency","series":[{"dataKey":"quality"}],
             "data":[{"latency":100,"quality":95},{"quality":90}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertEquals(listOf(100f, null), spec.scatterX)
        assertEquals(listOf(95f, 90f), spec.series[0].values)
    }

    @Test
    fun rowBandNowParsesWithArrays() {
        // 增量 2b：band 已交付——系列级上下界数组与 values 逐行对齐
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"v","band":true,"lowerKey":"lo","upperKey":"hi"}],
             "data":[{"m":"x","v":5,"lo":1,"hi":9},{"m":"y","v":3,"lo":2}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        val s = spec.series[0]
        assertEquals(listOf(1f, 2f), s.bandLower)
        assertEquals(listOf(9f, null), s.bandUpper) // 次行缺 hi → null（该段不绘带，诚实）
    }

    @Test
    fun rowBandWithoutFlagStaysNull() {
        // band=false/缺失 → 不带（bandLower/Upper=null，渲染侧零开销）
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"v"}],
             "data":[{"m":"x","v":5}]}
        """.trimIndent()
        val spec = parseChartSpec(src)!!
        assertNull(spec.series[0].bandLower)
        assertNull(spec.series[0].bandUpper)
    }

    @Test
    fun rowXAxisScalePassthrough() {
        val src = """
            {"chartType":"line","xKey":"m","xAxisScale":"linear","series":[{"dataKey":"v"}],
             "data":[{"m":"x","v":1}]}
        """.trimIndent()
        assertEquals("linear", parseChartSpec(src)!!.xAxisScale)
    }

    @Test
    fun rowEmptyDataDegradesToNull() {
        val src = """{"chartType":"line","xKey":"m","series":[{"dataKey":"a"}],"data":[]}"""
        assertNull(parseChartSpec(src))
    }

    @Test
    fun rowInFenceParses() {
        val spec = parseChartSpec("```chart\n$lineRow\n```")!!
        assertEquals("line", spec.type)
        assertEquals(listOf(100f, 150f), spec.series[0].values)
    }

    @Test
    fun columnFormatUnchangedRegression() {
        // 列式既有协议零行为变化（全数值数据）
        val src = """{"type":"line","title":"t","categories":["a","b"],"series":[{"name":"s","values":[1,2]}]}"""
        val spec = parseChartSpec(src)!!
        assertEquals("line", spec.type)
        assertEquals("t", spec.title)
        assertEquals(listOf("a", "b"), spec.categories)
        assertEquals(listOf(1f, 2f), spec.series[0].values)
    }

    @Test
    fun columnFormatNullElementBecomesNull() {
        // 列式可空值升级：JSON null 元素 → null（不再静默 0）
        val src = """{"type":"bar","categories":["a","b"],"series":[{"name":"s","values":[1,null]}]}"""
        val spec = parseChartSpec(src)!!
        assertEquals(listOf(1f, null), spec.series[0].values)
    }

    @Test
    fun malformedStillNull() {
        assertNull(parseChartSpec("not json"))
        assertNull(parseChartSpec(""))
    }

    @Test
    fun rowTitlePassthrough() {
        val src = """
            {"chartType":"line","title":"模型延迟趋势","xKey":"m","series":[{"dataKey":"a"}],
             "data":[{"m":"x","a":1}]}
        """.trimIndent()
        assertEquals("模型延迟趋势", parseChartSpec(src)!!.title)
    }

    @Test
    fun seriesWithAllNullValuesDegrades() {
        // 系列全缺失 → takeIf 兜底（无有效数据不渲染假图）
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"a"}],
             "data":[{"m":"x"},{"m":"y"}]}
        """.trimIndent()
        assertNull(parseChartSpec(src))
    }
}
