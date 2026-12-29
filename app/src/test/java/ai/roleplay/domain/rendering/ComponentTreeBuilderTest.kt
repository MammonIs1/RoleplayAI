package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-1 组件树构建器测试——规范原文示例端到端（扫描器→构建器）+ PART 18 降级策略逐项验证。
 */
class ComponentTreeBuilderTest {

    private fun build(src: String): BuildResult =
        ComponentTreeBuilder.build(src, JsxScanner.scan(src, ComponentRegistry.classifier()))

    private fun comp(node: ContentNode): ComponentNode? = (node as? ContentNode.Component)?.node

    private fun textsOf(nodes: List<ContentNode>): String =
        nodes.joinToString("") { if (it is ContentNode.Text) it.raw else "" }

    // ---- 规范原文示例端到端 ----

    @Test
    fun tableExampleFromSpecParsesClean() {
        // 规范 PART 6.4 示例原文
        val src = """
            <table>
              <table-section header>
                <table-row>
                  <table-cell header>模型</table-cell>
                  <table-cell header align="end">延迟</table-cell>
                  <table-cell header>状态</table-cell>
                </table-row>
              </table-section>
              <table-row>
                <table-cell>GPT</table-cell>
                <table-cell align="end">120ms</table-cell>
                <table-cell><badge color="success">正常</badge></table-cell>
              </table-row>
            </table>
        """.trimIndent()
        val r = build(src)
        assertTrue("规范示例应零问题，实际：${r.issues}", r.issues.isEmpty())
        val table = comp(r.roots.single())!!
        assertEquals("table", table.tag)
        val sections = table.children.mapNotNull { comp(it) }.filter { it.tag == "table-section" }
        assertEquals(1, sections.size)
        assertEquals(JsxAttrValue.Bare, sections[0].attrs["header"]) // 裸属性 header=true
        val headerRow = sections[0].children.mapNotNull { comp(it) }.single { it.tag == "table-row" }
        val headerCells = headerRow.children.mapNotNull { comp(it) }.filter { it.tag == "table-cell" }
        assertEquals(3, headerCells.size)
        assertTrue(headerCells.all { it.attrs["header"] == JsxAttrValue.Bare })
        assertEquals("模型", textsOf(headerCells[0].children))
        assertEquals(JsxAttrValue.Static("end"), headerCells[1].attrs["align"])
        // 数据行单元格内嵌 badge（嵌套组件）
        val dataRow = table.children.mapNotNull { comp(it) }.filter { it.tag == "table-row" }.single()
        val lastCell = dataRow.children.mapNotNull { comp(it) }.last { it.tag == "table-cell" }
        val badge = comp(lastCell.children.single())!!
        assertEquals("badge", badge.tag)
        assertEquals(JsxAttrValue.Static("success"), badge.attrs["color"])
        assertEquals("正常", textsOf(badge.children))
    }

    @Test
    fun listExampleFromSpecParsesClean() {
        // 规范 PART 5.11 示例
        val src = """
            <list connector="solid" marker="number" gap={3}>
              <list-item label="第一步">获取数据</list-item>
              <list-item label="第二步">分析数据</list-item>
              <list-item label="第三步">生成结果</list-item>
            </list>
        """.trimIndent()
        val r = build(src)
        assertTrue(r.issues.isEmpty())
        val list = comp(r.roots.single())!!
        assertEquals(
            mapOf(
                "connector" to JsxAttrValue.Static("solid"),
                "marker" to JsxAttrValue.Static("number"),
                "gap" to JsxAttrValue.Expr("3"),
            ),
            list.attrs,
        )
        val items = list.children.mapNotNull { comp(it) }.filter { it.tag == "list-item" }
        assertEquals(3, items.size)
        assertEquals(JsxAttrValue.Static("第一步"), items[0].attrs["label"])
        assertEquals("获取数据", textsOf(items[0].children))
    }

    @Test
    fun rowWithIconAndSpacerParsesClean() {
        // 规范 PART 5.3 示例（icon 自闭合 + spacer 空元素 + Markdown 文本混排）
        val src = """<row align="center" gap={2}>
  <icon name="check-circle" color="success"/>
  **任务完成**
  <spacer/>
</row>"""
        val r = build(src)
        assertTrue(r.issues.isEmpty())
        val row = comp(r.roots.single())!!
        assertEquals(JsxAttrValue.Static("center"), row.attrs["align"])
        assertEquals(JsxAttrValue.Expr("2"), row.attrs["gap"])
        val icon = row.children.mapNotNull { comp(it) }.filter { it.tag == "icon" }.single()
        assertTrue(icon.selfClosing)
        assertEquals(JsxAttrValue.Static("check-circle"), icon.attrs["name"])
        val spacer = row.children.mapNotNull { comp(it) }.filter { it.tag == "spacer" }.single()
        assertTrue("spacer 应即时成节点（空元素）", spacer.children.isEmpty())
        assertTrue(textsOf(row.children).contains("**任务完成**")) // Markdown 原样直通
    }

    @Test
    fun stackExampleFromSpecParsesClean() {
        // 规范 PART 5.8 示例（stack-item 在 stack 内 → 父级约束满足，placement 枚举合法）
        val src = """
            <stack>
              <box background="surface-secondary" radius="lg" padding={4}>
                主内容
              </box>
              <stack-item placement="end-end" inset={2}>
                <badge color="success">NEW</badge>
              </stack-item>
            </stack>
        """.trimIndent()
        val r = build(src)
        assertTrue("合法 stack 示例不应有父级约束/枚举问题：${r.issues}", r.issues.isEmpty())
        val stack = comp(r.roots.single())!!
        val si = stack.children.mapNotNull { comp(it) }.filter { it.tag == "stack-item" }.single()
        assertEquals(JsxAttrValue.Static("end-end"), si.attrs["placement"])
        assertEquals(JsxAttrValue.Expr("2"), si.attrs["inset"])
    }

    @Test
    fun cardExampleFromSpecParsesClean() {
        // 规范 PART 5.7 示例
        val src = """
            <card padding={3} gap={2}>
              **模型状态**
              <title size="2xl" color="success">在线</title>
              <text color="secondary">服务正常运行</text>
            </card>
        """.trimIndent()
        val r = build(src)
        assertTrue(r.issues.isEmpty())
        val card = comp(r.roots.single())!!
        assertEquals(JsxAttrValue.Expr("3"), card.attrs["padding"])
        val title = card.children.mapNotNull { comp(it) }.filter { it.tag == "title" }.single()
        assertEquals("在线", textsOf(title.children))
    }

    // ---- PART 18 降级策略逐项 ----

    @Test
    fun unknownAttrIgnoredAndReported() {
        val r = build("""<badge foo="x">y</badge>""")
        assertEquals(listOf(IssueKind.UNKNOWN_ATTR), r.issues.map { it.kind })
        val badge = comp(r.roots.single())!!
        assertTrue("无效属性应被剔除", badge.attrs.isEmpty())
        assertEquals("y", textsOf(badge.children))
    }

    @Test
    fun duplicateAttrKeepsFirstValue() {
        val r = build("""<badge color="a" color="b">x</badge>""")
        assertEquals(listOf(IssueKind.DUPLICATE_ATTR), r.issues.map { it.kind })
        val badge = comp(r.roots.single())!!
        assertEquals(JsxAttrValue.Static("a"), badge.attrs["color"])
    }

    @Test
    fun missingRequiredReportedNodeKept() {
        val r = build("<icon/>")
        assertEquals(listOf(IssueKind.MISSING_REQUIRED), r.issues.map { it.kind })
        val icon = comp(r.roots.single())!!
        assertEquals("icon", icon.tag) // 节点保留——渲染层按 issues 显示错误态
    }

    @Test
    fun badEnumIgnoredAndReported() {
        val src = """<stack><stack-item placement="middle">x</stack-item></stack>"""
        val r = build(src)
        assertEquals(listOf(IssueKind.BAD_ENUM), r.issues.map { it.kind })
        val si = r.roots.single().let { comp(it) }!!.children.mapNotNull { comp(it) }.single { it.tag == "stack-item" }
        assertFalse("非法枚举值应被剔除", si.attrs.containsKey("placement"))
        assertEquals("x", textsOf(si.children))
    }

    @Test
    fun bareAttrOnEnumAttrRejected() {
        val src = "<stack><stack-item placement>x</stack-item></stack>"
        val r = build(src)
        assertEquals(listOf(IssueKind.BAD_ENUM), r.issues.map { it.kind })
    }

    @Test
    fun orphanCloseIgnoredContentKept() {
        val r = build("text</badge>more")
        assertEquals(listOf(IssueKind.ORPHAN_CLOSE), r.issues.map { it.kind })
        assertEquals("textmore", textsOf(r.roots)) // 内容保留（相邻性由源区间决定，此处两段独立保留）
        assertEquals(2, r.roots.size)
    }

    @Test
    fun unclosedElementAutoClosedAtEof() {
        val src = """<badge color="x">y"""
        val r = build(src)
        assertEquals(listOf(IssueKind.UNCLOSED_AUTO), r.issues.map { it.kind })
        val badge = comp(r.roots.single())!!
        assertEquals("y", textsOf(badge.children)) // PART 16：未闭合不丢消息
        assertEquals(src.length, badge.end)
    }

    @Test
    fun mismatchCloseHealsIntermediateElements() {
        val r = build("<row><col>x</row>y")
        assertEquals(listOf(IssueKind.MISMATCH_CLOSE), r.issues.map { it.kind })
        val row = comp(r.roots[0])!!
        assertEquals("row", row.tag)
        val col = row.children.mapNotNull { comp(it) }.single { it.tag == "col" }
        assertEquals("x", textsOf(col.children))
        assertEquals("y", textsOf(r.roots.drop(1))) // row 之后的文本仍在根部
    }

    @Test
    fun parentConstraintViolatedReportedNodeKept() {
        val src = """<badge><stack-item placement="end-end">x</stack-item></badge>"""
        val r = build(src)
        assertEquals(listOf(IssueKind.PARENT_CONSTRAINT), r.issues.map { it.kind })
        // 节点保留在 badge 内（内容不丢），仅报告约束违反
        val badge = comp(r.roots.single())!!
        assertTrue(badge.children.mapNotNull { comp(it) }.any { it.tag == "stack-item" })
    }

    @Test
    fun voidElementExplicitCloseIsOrphan() {
        val r = build("<divider>x</divider>")
        // divider 为 void：即时成节点；x 归父级；</divider> 按孤儿报告——内容全保留
        assertEquals(listOf(IssueKind.ORPHAN_CLOSE), r.issues.map { it.kind })
        assertTrue(comp(r.roots[0])!!.tag == "divider")
        assertEquals("x", textsOf(r.roots.drop(1)))
    }

    @Test
    fun commentExpressionDiscarded() {
        val r = build("{/* hidden */}visible")
        assertEquals(1, r.roots.size)
        assertEquals("visible", (r.roots[0] as ContentNode.Text).raw)
    }

    @Test
    fun expressionContentPreservedAsExprNode() {
        val r = build("""<text>{value}</text>""")
        assertTrue(r.issues.isEmpty())
        val text = comp(r.roots.single())!!
        val expr = text.children.single() as ContentNode.Expr
        assertEquals("value", expr.raw)
    }

    @Test
    fun unknownTagDefensiveFallbackKeepsLiteral() {
        // 防御路径：未经扫描器降级的注册表外标签直达构建器 → 字面保留 + 报告
        val src = "<div>hi</div>"
        val tokens = listOf(
            JsxToken.Element(0, 5, "div", emptyList(), false),
            JsxToken.Text(5, 7, "hi"),
        )
        val r = ComponentTreeBuilder.build(src, tokens)
        assertEquals(listOf(IssueKind.UNKNOWN_TAG), r.issues.map { it.kind })
        assertTrue(textsOf(r.roots).contains("<div>"))
        assertTrue(textsOf(r.roots).contains("hi"))
    }

    @Test
    fun escapeContentBecomesPlainTextInTree() {
        // PART 2.3：escape 内容在树中为普通文本（扫描器已直通）
        val r = build("""pH<escape><</escape>7.3""")
        assertTrue(r.issues.isEmpty())
        assertEquals("pH<7.3", textsOf(r.roots))
    }

    @Test
    fun asyncImageSelfClosingParsesWithAttrs() {
        // N-3a：async-image 自闭合 → 组件节点（src/alt/fit 属性就位；渲染=N-3a JsxImage）
        val src = """<async-image src="https://example.com/a.png" alt="示例图" fit="cover" radius={2}/>"""
        val r = build(src)
        assertTrue("合法 async-image 不应有问题：${r.issues}", r.issues.isEmpty())
        val img = comp(r.roots.single())!!
        assertEquals("async-image", img.tag)
        assertTrue(img.selfClosing)
        assertEquals(JsxAttrValue.Static("https://example.com/a.png"), img.attrs["src"])
        assertEquals(JsxAttrValue.Static("示例图"), img.attrs["alt"])
        assertEquals(JsxAttrValue.Static("cover"), img.attrs["fit"])
        assertEquals(JsxAttrValue.Expr("2"), img.attrs["radius"])
    }

    @Test
    fun asyncImageUnknownAttrIgnored() {
        val r = build("""<async-image src="x.png" bogus="1"/>""")
        assertEquals(listOf(IssueKind.UNKNOWN_ATTR), r.issues.map { it.kind })
        val img = comp(r.roots.single())!!
        assertFalse(img.attrs.containsKey("bogus"))
    }

    @Test
    fun citationComponentsParse() {
        // N-3c：PART 12 引用组件树构建（link/cite/filecite 属性就位；渲染=NativeJsxBlock）
        val r = build(
            """<link url="https://example.com" title="示例链接"/>
<cite ref="doc-1"/>
<filecite ref="/data/report.pdf" line_range_start={10} line_range_end={20}/>""",
        )
        assertTrue("合法引用组件不应有问题：${r.issues}", r.issues.isEmpty())
        val nodes = r.roots.mapNotNull { comp(it) }
        assertEquals(3, nodes.size)
        assertEquals("link", nodes[0].tag)
        assertEquals(JsxAttrValue.Static("https://example.com"), nodes[0].attrs["url"])
        assertEquals(JsxAttrValue.Static("示例链接"), nodes[0].attrs["title"])
        assertEquals("cite", nodes[1].tag)
        assertEquals(JsxAttrValue.Static("doc-1"), nodes[1].attrs["ref"])
        assertEquals("filecite", nodes[2].tag)
        assertEquals(JsxAttrValue.Static("/data/report.pdf"), nodes[2].attrs["ref"])
        assertEquals(JsxAttrValue.Expr("10"), nodes[2].attrs["line_range_start"])
        assertEquals(JsxAttrValue.Expr("20"), nodes[2].attrs["line_range_end"])
    }

    @Test
    fun fileNavListItemsExpressionPreserved() {
        // items=JS 数组表达式 → Expr 原样保留（JSON 解析在渲染层，失败诚实占位）
        val r = build("""<filenavlist items={["a.pdf","b.pdf"]}/>""")
        assertTrue(r.issues.isEmpty())
        val nav = comp(r.roots.single())!!
        assertEquals("""["a.pdf","b.pdf"]""", (nav.attrs["items"] as JsxAttrValue.Expr).raw)
    }

    @Test
    fun imageGroupWithChildrenParses() {
        // N-3d：async-image-group（bento-four）+ 子级 async-image/carousel-item 树构建
        val src = """
            <async-image-group layout="bento-four">
              <async-image src="a.png" alt="A"/>
              <async-image src="b.png"/>
              <carousel-item><async-image src="c.png"/></carousel-item>
              <async-image src="d.png"/>
            </async-image-group>
        """.trimIndent()
        val r = build(src)
        assertTrue("合法图片组不应有问题：${r.issues}", r.issues.isEmpty())
        val group = comp(r.roots.single())!!
        assertEquals("async-image-group", group.tag)
        assertEquals(JsxAttrValue.Static("bento-four"), group.attrs["layout"])
        // 直接子级组件 4 个（carousel-item 为容器组件，其内 async-image 由渲染层取）
        val childComps = group.children.mapNotNull { comp(it) }
        assertEquals(4, childComps.size)
        assertEquals("async-image", childComps[0].tag)
        assertEquals("carousel-item", childComps[2].tag)
    }

    @Test
    fun mixedDocumentPreservesOrderAndContent() {
        val src = """前文<badge color="success">NEW</badge>后文{text}尾<spacer/>末"""
        val r = build(src)
        assertTrue(r.issues.isEmpty())
        // 顺序：Text(前文) → badge → Text(后文) → Expr → Text(尾) → spacer → Text(末)
        assertEquals(7, r.roots.size)
        assertTrue(r.roots[0] is ContentNode.Text)
        assertEquals("badge", comp(r.roots[1])!!.tag)
        assertEquals("后文", (r.roots[2] as ContentNode.Text).raw)
        assertEquals("text", (r.roots[3] as ContentNode.Expr).raw)
        assertEquals("尾", (r.roots[4] as ContentNode.Text).raw)
        assertEquals("spacer", comp(r.roots[5])!!.tag)
        assertEquals("末", (r.roots[6] as ContentNode.Text).raw)
    }
}