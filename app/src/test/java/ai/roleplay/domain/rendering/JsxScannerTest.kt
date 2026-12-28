package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-0 JsxScanner 测试——锚点：docs/specs/01 规范原文示例（PART 2/4/5/16/17/18）。
 * 覆盖：良构分词 / 属性三形态 / 表达式与嵌套对象 / 注册表外降级 / 流式安全（未闭合→字面）/
 * escape 保留组件 / 注释 / 无损性质（token 有序不重叠、字面区域拼接还原原文）。
 */
class JsxScannerTest {

    private val known = JsxTagClassifier { t -> t in TAGS }

    private companion object {
        val TAGS = setOf(
            "badge", "text", "title", "caption", "label", "math", "icon",
            "box", "row", "col", "card", "spacer", "Chart",
        )
    }

    private fun scan(s: String) = JsxScanner.scan(s, known)

    /** 由 token 区间还原原文：token 间空隙必须为空，Text 用 raw、其余按区间切原串——扫描无损的最强验证。 */
    private fun reconstruct(src: String, tokens: List<JsxToken>): String {
        val sb = StringBuilder()
        var cursor = 0
        for (t in tokens) {
            sb.append(src, cursor, t.start)
            sb.append(if (t is JsxToken.Text) t.raw else src.substring(t.start, t.end))
            cursor = t.end
        }
        sb.append(src, cursor, src.length)
        return sb.toString()
    }

    // ---- 良构分词（规范原文示例） ----

    @Test
    fun simpleBadgeWithStaticAttr() {
        val tokens = scan("""<badge color="success">成功</badge>""")
        assertEquals(3, tokens.size)
        val open = tokens[0] as JsxToken.Element
        assertEquals("badge", open.tag)
        assertFalse(open.selfClosing)
        assertEquals(listOf(JsxAttr("color", JsxAttrValue.Static("success"))), open.attrs)
        assertEquals("成功", (tokens[1] as JsxToken.Text).raw)
        assertEquals("badge", (tokens[2] as JsxToken.ElementClose).tag)
    }

    @Test
    fun layoutWithMixedAttrForms() {
        // 规范 PART 5.3：<row align="center" gap={2}>
        val tokens = scan("""<row align="center" gap={2}>""")
        val open = tokens[0] as JsxToken.Element
        assertEquals("row", open.tag)
        assertEquals(
            listOf(
                JsxAttr("align", JsxAttrValue.Static("center")),
                JsxAttr("gap", JsxAttrValue.Expr("2")),
            ),
            open.attrs,
        )
    }

    @Test
    fun selfClosingTags() {
        // 规范 PART 4.11：<icon name="settings"/> 与 PART 5.3：<spacer/>
        val tokens = scan("""<icon name="settings"/><spacer/>""")
        assertEquals(2, tokens.size)
        val icon = tokens[0] as JsxToken.Element
        assertTrue(icon.selfClosing)
        assertEquals(listOf(JsxAttr("name", JsxAttrValue.Static("settings"))), icon.attrs)
        val spacer = tokens[1] as JsxToken.Element
        assertTrue(spacer.selfClosing)
        assertTrue(spacer.attrs.isEmpty())
    }

    @Test
    fun bareAttrIsBooleanTrue() {
        // 规范 PART 4.10：<math block value="E=mc^2"/>
        val tokens = scan("""<math block value="E=mc^2"/>""")
        val math = tokens[0] as JsxToken.Element
        assertTrue(math.selfClosing)
        assertEquals(
            listOf(
                JsxAttr("block", JsxAttrValue.Bare),
                JsxAttr("value", JsxAttrValue.Static("E=mc^2")),
            ),
            math.attrs,
        )
    }

    @Test
    fun nestedObjectExpressionAttr() {
        // 规范 PART 2.2：<Chart content={{"chartType":"line","xKey":"month","series":[],"data":[]}}/>
        val src = """<Chart content={{"chartType":"line","xKey":"month","series":[],"data":[]}}/>"""
        val tokens = scan(src)
        val chart = tokens[0] as JsxToken.Element
        assertEquals("Chart", chart.tag) // 规范原文示例即大写标签
        assertTrue(chart.selfClosing)
        val content = chart.attrs.single()
        assertEquals("content", content.name)
        assertEquals(
            """{"chartType":"line","xKey":"month","series":[],"data":[]}""",
            (content.value as JsxAttrValue.Expr).raw,
        )
    }

    @Test
    fun braceInsideStringDoesNotCloseExpression() {
        // 字符串感知：引号内的 } { 不参与括号配对
        val tokens = scan("""<text data={{"note":"a}b{c"}}>x</text>""")
        val open = tokens[0] as JsxToken.Element
        assertEquals("""{"note":"a}b{c"}""", (open.attrs.single().value as JsxAttrValue.Expr).raw)
        assertEquals("x", (tokens[1] as JsxToken.Text).raw)
        assertEquals("text", (tokens[2] as JsxToken.ElementClose).tag)
    }

    @Test
    fun textExpressionAndElementChild() {
        // 规范 PART 2.1/2.2：{2 + 3} 与 <text>{value}</text>
        val t1 = scan("当前计算结果：{2 + 3}")
        assertEquals(2, t1.size)
        assertEquals("当前计算结果：", (t1[0] as JsxToken.Text).raw)
        assertEquals("2 + 3", (t1[1] as JsxToken.Expression).raw)

        val t2 = scan("<text>{value}</text>")
        assertEquals(3, t2.size)
        assertTrue(t2[0] is JsxToken.Element)
        assertEquals("value", (t2[1] as JsxToken.Expression).raw)
        assertEquals("text", (t2[2] as JsxToken.ElementClose).tag)
    }

    @Test
    fun multilineAttributesAndNewlineContent() {
        val src = "<row\n  align=\"center\"\n  gap={2}\n>\n**内容**\n</row>"
        val tokens = scan(src)
        val open = tokens[0] as JsxToken.Element
        assertEquals(2, open.attrs.size)
        assertEquals("\n**内容**\n", (tokens[1] as JsxToken.Text).raw)
        assertEquals("row", (tokens[2] as JsxToken.ElementClose).tag)
    }

    @Test
    fun quotedAttrMayContainAngleBracket() {
        val tokens = scan("""<text title="a>b">x</text>""")
        val open = tokens[0] as JsxToken.Element
        assertEquals("a>b", (open.attrs.single().value as JsxAttrValue.Static).text)
    }

    @Test
    fun backslashEscapeInsideQuotedAttr() {
        val tokens = scan("""<text title="say \"hi\"">x</text>""")
        val open = tokens[0] as JsxToken.Element
        assertEquals("""say "hi"""", (open.attrs.single().value as JsxAttrValue.Static).text)
    }

    @Test
    fun markdownInsideComponentPassesThroughRaw() {
        // 规范 PART 5.2：<box> 内含 Markdown 与嵌套组件——扫描器只分词，Markdown 原样直通
        val src = "<box padding={3} gap={2}>\n  **内容区域**\n  <text color=\"secondary\">说明文字</text>\n</box>"
        val tokens = scan(src)
        val box = tokens[0] as JsxToken.Element
        assertEquals("box", box.tag)
        assertEquals(
            listOf(
                JsxAttr("padding", JsxAttrValue.Expr("3")),
                JsxAttr("gap", JsxAttrValue.Expr("2")),
            ),
            box.attrs,
        )
        assertEquals("\n  **内容区域**\n  ", (tokens[1] as JsxToken.Text).raw)
        assertTrue(tokens[2] is JsxToken.Element) // 嵌套 <text>
        assertEquals(src, reconstruct(src, tokens))
    }

    // ---- 注册表外降级（PART 17.11/17.12 + PART 18） ----

    @Test
    fun unknownTagDemotedToLiteralText() {
        val src = """<div class="x">hi</div>"""
        val tokens = scan(src)
        assertTrue("未知标签应全部降级为字面文本", tokens.all { it is JsxToken.Text })
        assertEquals(src, reconstruct(src, tokens))
    }

    @Test
    fun knownTagInsideUnknownParentStillTokenized() {
        val src = "<div><badge>x</badge></div>"
        val tokens = scan(src)
        assertTrue(tokens[0] is JsxToken.Text) // <div> 降级
        assertTrue(tokens[1] is JsxToken.Element)
        assertEquals("badge", (tokens[1] as JsxToken.Element).tag)
        assertEquals("x", (tokens[2] as JsxToken.Text).raw)
        assertEquals("badge", (tokens[3] as JsxToken.ElementClose).tag)
        assertTrue(tokens[4] is JsxToken.Text) // </div> 降级
        assertEquals(src, reconstruct(src, tokens))
    }

    @Test
    fun loneLessThanIsNotATag() {
        // 规范 PART 2.3：小于号必须能正确解析（`<3`、`< b`、`<>` 均非标签）
        val src = "a < b，pH<7.3，温度<3，空<>对"
        val tokens = scan(src)
        assertEquals(1, tokens.size)
        assertEquals(src, (tokens[0] as JsxToken.Text).raw)
    }

    // ---- 流式安全（PART 16：未闭合不丢消息） ----

    @Test
    fun unclosedPartialTagAtEofBecomesLiteral() {
        val src = "前文<badge colo"
        val tokens = scan(src)
        assertEquals(src, reconstruct(src, tokens))
        assertTrue(tokens.all { it is JsxToken.Text })
    }

    @Test
    fun unclosedAttrStringAtEofBecomesLiteral() {
        val src = """<badge color="abc"""
        val tokens = scan(src)
        assertEquals(src, reconstruct(src, tokens))
    }

    @Test
    fun unterminatedExpressionAtEofBecomesLiteral() {
        val src = "结果：{2 + "
        val tokens = scan(src)
        assertEquals(src, reconstruct(src, tokens))
        assertTrue(tokens.all { it is JsxToken.Text })
    }

    @Test
    fun completePrefixStableUnderStreamingRescan() {
        // 流式重扫语义：任一前缀重扫都不得丢字符；完整输入产出稳定 token 数
        val full = """前文<badge color="success">成功</badge>尾巴{expr}"""
        for (len in 1..full.length) {
            val prefix = full.substring(0, len)
            assertEquals(prefix, reconstruct(prefix, scan(prefix)))
        }
        assertEquals(6, scan(full).size)
    }

    // ---- escape 保留组件（PART 2.3） ----

    @Test
    fun escapeContentIsLiteral() {
        val src = """pH<escape><</escape>7.3"""
        val tokens = scan(src)
        assertEquals(3, tokens.size)
        assertEquals("pH", (tokens[0] as JsxToken.Text).raw)
        assertEquals("<", (tokens[1] as JsxToken.Text).raw) // escape 内容直通（显示为字面 <）
        assertEquals("7.3", (tokens[2] as JsxToken.Text).raw)
    }

    @Test
    fun unterminatedEscapeBecomesLiteral() {
        val src = "<escape><abc"
        val tokens = scan(src)
        assertEquals(src, reconstruct(src, tokens))
    }

    // ---- 注释与其他 ----

    @Test
    fun commentExpressionFlagged() {
        val tokens = scan("{/* hidden */}")
        val expr = tokens[0] as JsxToken.Expression
        assertTrue(expr.isComment)
        assertEquals("/* hidden */", expr.raw) // raw = 花括号间完整内容（含注释标记，渲染层负责剥离）
    }

    @Test
    fun orphanCloseTagIsTokenized() {
        val tokens = scan("</badge>")
        assertEquals(1, tokens.size)
        assertEquals("badge", (tokens[0] as JsxToken.ElementClose).tag)
    }

    @Test
    fun emptyInputYieldsNoTokens() {
        assertTrue(scan("").isEmpty())
    }

    @Test
    fun tokenSpansAreOrderedAndLosslessOnCorpus() {
        val corpus = listOf(
            """<row align="center" gap={2}><icon name="check-circle" color="success"/>**任务完成**<spacer/></row>""",
            "<div><badge color=\"success\">NEW</badge></div> 混合{text}与 <escape><</escape> 文本",
            """<card padding={3} gap={2}><title size="xl" color="success">98.6%</title><caption>说明</caption></card>""",
            "未闭合<badge 与表达式 {a 与普通文本",
            """<math block value="E=mc^2"/>公式与 <text color="secondary">辅助</text> 混排""",
        )
        for (src in corpus) {
            val tokens = scan(src)
            var prevEnd = 0
            for (t in tokens) {
                assertTrue("token 不得越界：$src", t.start >= prevEnd && t.end <= src.length && t.start < t.end)
                prevEnd = t.end
            }
            assertEquals("扫描必须无损：$src", src, reconstruct(src, tokens))
        }
    }
}