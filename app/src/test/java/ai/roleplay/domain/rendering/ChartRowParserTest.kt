package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-2a 行式图表协议测试——夹具 = 规范 PART 7.2-7.5 原文 JSON（逐字锚定）+
 * 7.6 可选字段 + 7.7 诚实原则（负数/零值/缺失值不丢弃不虚构）+ 7.8 类型边界。
 */
class ChartRowParserTest {

    // ---- 规范原文夹具 ----

    /** 7.2 折线图原文。 */
    private val lineFixture = """
        {
          "chartType": "line",
          "xKey": "month",
          "series": [
            {"dataKey": "gpt", "label": "GPT"},
            {"dataKey": "gemini", "label": "Gemini"}
          ],
          "data": [
            {"month": "1月", "gpt": 100, "gemini": 80},
            {"month": "2月", "gpt": 150, "gemini": 120}
          ]
        }
    """.trimIndent()

    /** 7.3 柱状图原文。 */
    private val barFixture = """
        {
          "chartType": "bar",
          "xKey": "model",
          "series": [{"dataKey": "usage", "label": "Token 消耗"}],
          "data": [
            {"model": "GPT", "usage": 1200},
            {"model": "Gemini", "usage": 900}
          ]
        }
    """.trimIndent()

    /** 7.4 饼图原文（nameKey/valueKey）。 */
    private val pieFixture = """
        {
          "chartType": "pie",
          "nameKey": "provider",
          "valueKey": "usage",
          "series": [{"dataKey": "usage"}],
          "data": [
            {"provider": "NVIDIA", "usage": 40},
            {"provider": "Google", "usage": 35},
            {"provider": "OpenAI", "usage": 25}
          ]
        }
    """.trimIndent()

    /** 7.5 散点图原文。 */
    private val scatterFixture = """
        {
          "chartType": "scatter",
          "xKey": "latency",
          "series": [{"dataKey": "quality", "label": "性能"}],
          "data": [
            {"latency": 100, "quality": 95},
            {"latency": 150, "quality": 90}
          ]
        }
    """.trimIndent()

    // ---- 7.2-7.5 端到端 ----

    @Test
    fun lineFixtureFromSpec() {
        val c = ChartRowParser.parse(lineFixture)!!
        assertEquals("line", c.chartType)
        assertTrue(c.knownType)
        assertEquals("month", c.xKey)
        assertEquals(listOf("1月", "2月"), c.categories)
        assertEquals(2, c.series.size)
        assertEquals("GPT", c.series[0].label)
        assertEquals(listOf(100.0, 150.0), c.series[0].values)
        assertEquals("Gemini", c.series[1].label)
        assertEquals(listOf(80.0, 120.0), c.series[1].values)
        assertTrue(c.hasData)
    }

    @Test
    fun barFixtureFromSpec() {
        val c = ChartRowParser.parse(barFixture)!!
        assertEquals("bar", c.chartType)
        assertEquals(listOf("GPT", "Gemini"), c.categories)
        assertEquals("Token 消耗", c.series[0].label)
        assertEquals(listOf(1200.0, 900.0), c.series[0].values)
    }

    @Test
    fun pieFixtureUsesNameKeyAndValueKey() {
        val c = ChartRowParser.parse(pieFixture)!!
        assertEquals("pie", c.chartType)
        assertEquals("provider", c.nameKey)
        assertEquals("usage", c.valueKey)
        // categories = nameKey 列；单系列 values = valueKey 列
        assertEquals(listOf("NVIDIA", "Google", "OpenAI"), c.categories)
        assertEquals(1, c.series.size)
        assertEquals(listOf(40.0, 35.0, 25.0), c.series[0].values)
    }

    @Test
    fun scatterFixtureKeepsRowCoords() {
        val c = ChartRowParser.parse(scatterFixture)!!
        assertEquals("scatter", c.chartType)
        assertTrue(c.knownType) // N-2b Canvas 散点分支已规划
        assertEquals("latency", c.xKey)
        assertEquals(listOf(100.0, 150.0), c.categories.map { it.toDouble() }) // x 值作列视图
        assertEquals(listOf(95.0, 90.0), c.series[0].values)
        assertEquals("性能", c.series[0].label)
        // 增量 2b：数值 x 域（散点轴为数值非类别）
        assertEquals(listOf(100.0, 150.0), c.xValues)
    }

    @Test
    fun nonScatterXValuesEmpty() {
        val c = ChartRowParser.parse(lineFixture)!!
        assertTrue("非 scatter 的 xValues 应为空", c.xValues.isEmpty())
    }

    // ---- 7.7 诚实原则：负数/零值/缺失值 ----

    @Test
    fun negativeAndZeroPreserved() {
        val src = """
            {"chartType":"bar","xKey":"k","series":[{"dataKey":"v"}],
             "data":[{"k":"a","v":-5},{"k":"b","v":0}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        assertEquals(listOf(-5.0, 0.0), c.series[0].values)
    }

    @Test
    fun missingValueIsNullNotZero() {
        // 行内无 gemini 字段 → null（绝不静默置 0——置 0 = 虚构数据）
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"a"},{"dataKey":"b"}],
             "data":[{"m":"x","a":1,"b":2},{"m":"y","a":3}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        assertEquals(listOf(1.0, 3.0), c.series[0].values)
        assertEquals(listOf(2.0, null), c.series[1].values)
    }

    @Test
    fun jsonNullAndNonNumericAreMissing() {
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"a"}],
             "data":[{"m":"x","a":null},{"m":"y","a":"abc"},{"m":"z","a":"12.5"}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        // JSON null → null；非数值字符串 → null；数值字符串 → 接受（模型偶发，可解析才收）
        assertEquals(listOf(null, null, 12.5), c.series[0].values)
    }

    @Test
    fun missingCategoryKeyIsEmptyStringNotFabricated() {
        val src = """
            {"chartType":"bar","xKey":"k","series":[{"dataKey":"v"}],
             "data":[{"v":1},{"k":"b","v":2}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        assertEquals(listOf("", "b"), c.categories) // 首行缺 k → ""（不虚构）
    }

    @Test
    fun noDataMeansNoRender() {
        val src = """{"chartType":"line","xKey":"m","series":[{"dataKey":"a"}],"data":[]}"""
        val c = ChartRowParser.parse(src)!!
        assertFalse(c.hasData)
    }

    // ---- 7.6 可选字段 ----

    @Test
    fun topLevelOptionalFieldsExtracted() {
        val src = """
            {"chartType":"line","xKey":"m","series":[{"dataKey":"a"}],
             "data":[{"m":"x","a":1}],
             "title":"趋势","xAxisLabel":"月份","axisLabel":"数值","valueSuffix":"ms",
             "yAxisMin":0,"yAxisMax":100,"xAxisScale":"linear","layout":"vertical"}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        assertEquals("趋势", c.title)
        assertEquals("月份", c.xAxisLabel)
        assertEquals("数值", c.yAxisLabel)
        assertEquals("ms", c.valueSuffix)
        assertEquals(0.0, c.yAxisMin)
        assertEquals(100.0, c.yAxisMax)
        assertEquals("linear", c.xAxisScale)
        assertTrue(c.layoutVertical)
    }

    @Test
    fun seriesLevelOptionalFieldsExtracted() {
        val src = """
            {"chartType":"line","xKey":"m",
             "series":[{"dataKey":"a","label":"A","valueFormat":"compact","valuePrefix":"¥"}],
             "data":[{"m":"x","a":12500}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        val s = c.series[0]
        assertEquals("A", s.label)
        assertTrue(s.valueFormatCompact)
        assertEquals("¥", s.valuePrefix)
    }

    @Test
    fun bandFieldsExtracted() {
        val src = """
            {"chartType":"line","xKey":"m",
             "series":[{"dataKey":"v","band":true,"lowerKey":"lo","upperKey":"hi"}],
             "data":[{"m":"x","v":5,"lo":1,"hi":9},{"m":"y","v":3,"lo":2}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        val s = c.series[0]
        assertTrue(s.hasBand)
        assertEquals(listOf(1.0, 2.0), s.bandLower)
        assertEquals(listOf(9.0, null), s.bandUpper) // 次行缺 hi → null（诚实）
    }

    @Test
    fun labelFallsBackToDataKey() {
        val src = """
            {"chartType":"bar","xKey":"k","series":[{"dataKey":"usage"}],"data":[{"k":"a","usage":1}]}
        """.trimIndent()
        val c = ChartRowParser.parse(src)!!
        assertEquals("usage", c.series[0].label) // 无 label → dataKey 回落
    }

    // ---- 7.8 类型边界与归一 ----

    @Test
    fun unknownTypeNotKnown() {
        // 雷达/热力/面积/桑基未实现 → knownType=false（渲染侧显式降级，不得静默当成已支持）
        for (t in listOf("radar", "雷达图", "heatmap", "热力图", "area", "面积图", "sankey", "桑基图")) {
            val src = """{"chartType":"$t","xKey":"k","series":[{"dataKey":"v"}],"data":[{"k":"a","v":1}]}"""
            val c = ChartRowParser.parse(src)!!
            assertFalse("未实现类型应 knownType=false：$t", c.knownType)
        }
    }

    @Test
    fun donutIsKnownSuperset() {
        // donut=我方已实现超集（A3 §1.8 裁决保留）；环形图中文别名归一
        val src = """{"chartType":"环形图","nameKey":"n","valueKey":"v","series":[{"dataKey":"v"}],"data":[{"n":"a","v":1}]}"""
        val c = ChartRowParser.parse(src)!!
        assertEquals("donut", c.chartType)
        assertTrue(c.knownType)
    }

    @Test
    fun chineseAliasesNormalize() {
        assertEquals("line", ChartRowParser.parse("""{"chartType":"折线图","xKey":"m","series":[{"dataKey":"a"}],"data":[{"m":"x","a":1}]}""")!!.chartType)
        assertEquals("bar", ChartRowParser.parse("""{"chartType":"柱状图","xKey":"m","series":[{"dataKey":"a"}],"data":[{"m":"x","a":1}]}""")!!.chartType)
        assertEquals("pie", ChartRowParser.parse("""{"chartType":"饼图","nameKey":"n","valueKey":"v","series":[{"dataKey":"v"}],"data":[{"n":"a","v":1}]}""")!!.chartType)
        assertEquals("scatter", ChartRowParser.parse("""{"chartType":"散点图","xKey":"x","series":[{"dataKey":"y"}],"data":[{"x":1,"y":2}]}""")!!.chartType)
    }

    // ---- 检测与容错 ----

    @Test
    fun columnFormatNotRowFormat() {
        // 列式（type/categories）→ 非行式，parse 返回 null（既有围栏通道行为不变）
        val col = """{"type":"line","categories":["a"],"series":[{"name":"s","values":[1]}]}"""
        assertNull(ChartRowParser.parse(col))
    }

    @Test
    fun malformedJsonReturnsNull() {
        assertNull(ChartRowParser.parse("not json at all"))
        assertNull(ChartRowParser.parse(""))
        assertNull(ChartRowParser.parse("```chart\n{broken\n```"))
    }

    @Test
    fun fencedRawExtractsJsonObject() {
        // 围栏通道原文（含 ```chart 行）——首 { 尾 } 容错提取（与 parseChartSpec 同范式）
        val raw = "```chart\n$lineFixture\n```"
        val c = ChartRowParser.parse(raw)!!
        assertEquals("line", c.chartType)
        assertEquals(listOf("1月", "2月"), c.categories)
    }

    @Test
    fun isRowFormatDetectsChartTypeOnly() {
        val row = org.json.JSONObject("""{"chartType":"line"}""")
        val col = org.json.JSONObject("""{"type":"line"}""")
        assertTrue(ChartRowParser.isRowFormat(row))
        assertFalse(ChartRowParser.isRowFormat(col))
    }
}