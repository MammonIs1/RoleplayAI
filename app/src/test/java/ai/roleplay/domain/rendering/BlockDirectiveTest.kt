package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-4-1c · 块级指令处理器测试——静态配对（process）+ 解析（resolveIf/resolveEach）+ ChildScope。
 * 规范锚点：specs/01 PART 10.2/10.3（{#if}/{:else if}/{:else}/{/if}、{#each … as item, i}…{/each}）。
 */
class BlockDirectiveTest {

    private fun expr(raw: String) = ContentNode.Expr(raw, 0, raw.length)
    private fun text(raw: String) = ContentNode.Text(raw, 0, raw.length)

    // ---- 静态配对 ----

    @Test
    fun plainContentSingleNodesPart() {
        val parts = BlockDirective.process(listOf(text("hello"), expr("2 + 3"), text(" world")))
        assertEquals(1, parts.size)
        assertTrue(parts[0] is RenderPart.Nodes)
        assertEquals(3, (parts[0] as RenderPart.Nodes).nodes.size)
    }

    @Test
    fun ar11bContainerChildrenDirectivesProcessable() {
        // AR-11b（GPT-6.3 Astra P1-C）：容器子级走同一指令处理器——验证修复前提：
        // card 子级含 {#if} 指令节点（真实树 raw 无花括号），BlockDirective.process 能配对成 IfBlock。
        val source = "<card>{#if show}yes{/if}</card>"
        val result = ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
        val card = result.roots.filterIsInstance<ContentNode.Component>().first { it.node.tag == "card" }.node
        val parts = BlockDirective.process(card.children)
        assertTrue("card 子级应含 IfBlock（AR-11b 容器指令处理前提）", parts.any { it is RenderPart.IfBlock })
        // 对照：无指令内容 → 单 Nodes 部分（renderChildrenWithDirectives 行为不变）
        val plain = "<card>hello</card>"
        val plainResult = ComponentTreeBuilder.build(plain, JsxScanner.scan(plain, ComponentRegistry.classifier()))
        val plainCard = plainResult.roots.filterIsInstance<ContentNode.Component>().first { it.node.tag == "card" }.node
        val plainParts = BlockDirective.process(plainCard.children)
        assertEquals(1, plainParts.size)
        assertTrue(plainParts[0] is RenderPart.Nodes)
    }

    @Test
    fun ar11bTopLevelNoBraceDirectivesProcessable() {
        // **关键修复验证**（N-4-1c 生产死代码）：顶层 roots 的 {#if} 直接量（真实树 raw 无花括号）
        // → directiveKind 旧实现要求 startsWith("{") 永不匹配 → 块指令生产从未生效；修复后双形态可处理。
        val topLevel = "{#if show}yes{/if}"
        val tlResult = ComponentTreeBuilder.build(topLevel, JsxScanner.scan(topLevel, ComponentRegistry.classifier()))
        val tlParts = BlockDirective.process(tlResult.roots)
        assertTrue("顶层无花括号指令应可处理（N-4-1c 生产死代码修复）", tlParts.any { it is RenderPart.IfBlock })
        // #each 同验（无花括号生产形态）
        val eachTop = "{#each items as item}x{/each}"
        val eachResult = ComponentTreeBuilder.build(eachTop, JsxScanner.scan(eachTop, ComponentRegistry.classifier()))
        val eachParts = BlockDirective.process(eachResult.roots)
        assertTrue("顶层 #each 无花括号应可处理", eachParts.any { it is RenderPart.EachBlock })
    }

    @Test
    fun ifElsePairing() {
        val parts = BlockDirective.process(
            listOf(expr("{#if x}"), text("A"), expr("{:else}"), text("B"), expr("{/if}")),
        )
        assertEquals(1, parts.size)
        val block = parts[0] as RenderPart.IfBlock
        assertEquals(2, block.branches.size)
        assertEquals("x", block.branches[0].condRaw)
        assertEquals(listOf(text("A")), (block.branches[0].parts[0] as RenderPart.Nodes).nodes)
        assertNull("else 分支 condRaw=null", block.branches[1].condRaw)
        assertEquals(listOf(text("B")), (block.branches[1].parts[0] as RenderPart.Nodes).nodes)
    }

    @Test
    fun elseIfMultiBranch() {
        val parts = BlockDirective.process(
            listOf(
                expr("{#if a}"), text("A"), expr("{:else if b}"), text("B"),
                expr("{:else}"), text("C"), expr("{/if}"),
            ),
        )
        val block = parts[0] as RenderPart.IfBlock
        assertEquals(3, block.branches.size)
        assertEquals("a", block.branches[0].condRaw)
        assertEquals("b", block.branches[1].condRaw)
        assertNull(block.branches[2].condRaw)
    }

    @Test
    fun eachPairingWithClause() {
        val parts = BlockDirective.process(
            listOf(expr("{#each xs as item, i}"), text("body"), expr("{/each}")),
        )
        val block = parts[0] as RenderPart.EachBlock
        assertEquals("xs", block.itemsRaw)
        assertEquals("item", block.itemName)
        assertEquals("i", block.indexName)
        assertEquals(1, block.body.size)
    }

    @Test
    fun eachWithoutIndex() {
        val parts = BlockDirective.process(
            listOf(expr("{#each xs as item}"), text("body"), expr("{/each}")),
        )
        val block = parts[0] as RenderPart.EachBlock
        assertEquals("item", block.itemName)
        assertNull(block.indexName)
    }

    @Test
    fun unclosedIfDegrades() {
        // 流式途中未闭合 → 降级：指令字面 + 子内容照常（N-0 范式）
        val parts = BlockDirective.process(listOf(expr("{#if x}"), text("streaming content")))
        assertEquals(1, parts.size)
        val d = parts[0] as RenderPart.Degraded
        assertEquals("{#if x}", d.rawText)
        assertEquals(1, d.children.size)
        assertEquals(listOf(text("streaming content")), (d.children[0] as RenderPart.Nodes).nodes)
    }

    @Test
    fun unclosedEachDegrades() {
        val parts = BlockDirective.process(listOf(expr("{#each xs as item}"), text("body")))
        val d = parts[0] as RenderPart.Degraded
        assertTrue(d.rawText.contains("#each"))
        assertEquals(1, d.children.size)
    }

    @Test
    fun orphanDirectivesBecomeLiteral() {
        val parts = BlockDirective.process(listOf(expr("{:else}"), text("x"), expr("{/if}"), expr("{/each}")))
        // 孤立 :else / /if / /each → 字面 Text（不静默丢弃）
        assertTrue(parts.any { it is RenderPart.Nodes && (it as RenderPart.Nodes).nodes.any { n -> n is ContentNode.Text && n.raw == "{:else}" } })
        assertTrue(parts.any { it is RenderPart.Nodes && (it as RenderPart.Nodes).nodes.any { n -> n is ContentNode.Text && n.raw == "{/if}" } })
        assertTrue(parts.any { it is RenderPart.Nodes && (it as RenderPart.Nodes).nodes.any { n -> n is ContentNode.Text && n.raw == "{/each}" } })
    }

    @Test
    fun malformedEachClauseBecomesLiteral() {
        val parts = BlockDirective.process(listOf(expr("{#each xs notaclause}"), expr("{/each}")))
        assertTrue(parts.any { it is RenderPart.Nodes && (it as RenderPart.Nodes).nodes.any { n -> n is ContentNode.Text && n.raw.contains("notaclause") } })
    }

    @Test
    fun nestedBlocksPairCorrectly() {
        // if 内嵌 each（嵌套栈配对）
        val parts = BlockDirective.process(
            listOf(
                expr("{#if x}"), text("outer"), expr("{#each xs as item}"), text("inner"), expr("{/each}"), expr("{/if}"),
            ),
        )
        val block = parts[0] as RenderPart.IfBlock
        val inner = block.branches[0].parts
        assertEquals(2, inner.size) // Nodes(outer) + EachBlock
        assertTrue(inner[1] is RenderPart.EachBlock)
    }

    // ---- 解析期 ----

    private fun condScope(vararg pairs: Pair<String, Any?>) = object : ExprEvalScope {
        private val map = pairs.toMap()
        override fun has(name: String) = name in map
        override fun get(name: String) = map[name]
    }

    @Test
    fun resolveIfSelectionAndElse() {
        val branches = listOf(
            RenderPart.Branch("x", parseExpression("x"), emptyList()),
            RenderPart.Branch(null, null, emptyList()), // else
        )
        assertEquals(BlockDirective.IfResolution.Selected(0), BlockDirective.resolveIf(branches, condScope("x" to true)))
        assertEquals(BlockDirective.IfResolution.Selected(1), BlockDirective.resolveIf(branches, condScope("x" to false)))
        // 无 truthy 且无 else → None
        val noElse = listOf(RenderPart.Branch("x", parseExpression("x"), emptyList()))
        assertEquals(BlockDirective.IfResolution.None, BlockDirective.resolveIf(noElse, condScope("x" to false)))
    }

    @Test
    fun resolveIfDegradeOnUndeclared() {
        val branches = listOf(RenderPart.Branch("x", parseExpression("x"), emptyList()))
        val r = BlockDirective.resolveIf(branches, condScope()) // x 未声明 → 默认拒绝 → 降级
        assertTrue(r is BlockDirective.IfResolution.Degrade)
    }

    @Test
    fun resolveIfDegradeOnParseFailure() {
        // {#if} 空条件：condRaw="" cond=null → 解析失败降级（不与 :else 混淆）
        val branches = listOf(RenderPart.Branch("", null, emptyList()))
        val r = BlockDirective.resolveIf(branches, condScope())
        assertTrue(r is BlockDirective.IfResolution.Degrade)
    }

    @Test
    fun resolveEachArrayShapes() {
        val itemsExpr = parseExpression("xs")!!
        // JSONArray
        val json = org.json.JSONArray().apply { put(1); put(2); put(3) }
        val r1 = BlockDirective.resolveEach(itemsExpr, condScope("xs" to json))
        assertEquals(listOf<Any?>(1, 2, 3), (r1 as BlockDirective.EachResolution.Items).items)
        // List（MessageScope 前瞻形态）
        val r2 = BlockDirective.resolveEach(itemsExpr, condScope("xs" to listOf("a", "b")))
        assertEquals(listOf<Any?>("a", "b"), (r2 as BlockDirective.EachResolution.Items).items)
        // 非数组 → 降级
        assertTrue(BlockDirective.resolveEach(itemsExpr, condScope("xs" to 5.0)) is BlockDirective.EachResolution.Degrade)
        // null → 降级（无数据）
        assertTrue(BlockDirective.resolveEach(itemsExpr, condScope("xs" to null)) is BlockDirective.EachResolution.Degrade)
        // 未声明 → 降级（默认拒绝）
        assertTrue(BlockDirective.resolveEach(itemsExpr, condScope()) is BlockDirective.EachResolution.Degrade)
    }

    @Test
    fun childScopeInjectionAndFallback() {
        val parent = condScope("outer" to "P", "item" to "shadowed")
        val child = ChildScope(parent, "item", "I", "i", 2)
        assertEquals("I", child.get("item"))     // item 注入优先（遮蔽外层同名）
        assertEquals(2.0, child.get("i"))        // 下标 Double（{i+1} 算术可用）
        assertEquals("P", child.get("outer"))    // 回落外层
        assertTrue(child.has("item"))
        assertTrue(child.has("i"))
        assertTrue(child.has("outer"))
        assertTrue(!child.has("nope"))
    }
}