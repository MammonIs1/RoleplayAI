package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.BlockDirective
import ai.roleplay.domain.rendering.EachBudget
import ai.roleplay.domain.rendering.EmptyExprScope
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.ExprEvalScope
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.expandJsx
import ai.roleplay.domain.rendering.extractTableSpec
import ai.roleplay.domain.rendering.parseExpression
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.runtime.snapshots.Snapshot
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 从消息真实分段取模板。UI 的列表、表格、表单与文字也消费这里检验的计划。 */
class JsxExpansionTest {
    private fun parse(source: String) = FoldParser.parse(source, "m:v1")
    private fun plans(source: String, scope: ExprEvalScope = EmptyExprScope): List<JsxPlan> {
        val blocks = parse(source).map { it.jsx as JsxBlock.Parsed }
        val plans = expandJsx(blocks, scope)
        return blocks.map(plans::getValue)
    }
    private fun one(source: String, scope: ExprEvalScope = EmptyExprScope) =
        (plans(source, scope).single() as JsxPlan.Ready).roots.single() as Element
    private fun reason(source: String, scope: ExprEvalScope = EmptyExprScope) =
        (plans(source, scope).single() as JsxPlan.Literal).reason
    private fun Element.elements() = children.filterIsInstance<Element>()
    private fun scope(vararg values: Pair<String, Any?>) = MessageScope().also { s ->
        values.forEach { (k, v) -> s.set(k, v) }
    }

    @Test fun oversizeListNeverReadsEvenOneElementOrOverflowsTheCounter() {
        val list = object : AbstractList<Int>() {
            override val size = Int.MAX_VALUE
            override fun get(index: Int): Int = error("列表未通过准入，不应读取")
        }
        assertTrue(reason("<card>{#each xs as x}{x}{/each}</card>", scope("xs" to list)).contains("单次"))
        val budget = EachBudget(Int.MAX_VALUE)
        assertTrue(budget.tryConsume(1))
        assertFalse(budget.tryConsume(Int.MAX_VALUE))
        assertEquals(1, budget.used)
    }

    @Test fun jsonAndListBothReserveBeforeCopyIncludingCumulativeFailure() {
        val json = object : JSONArray() {
            override fun opt(index: Int): Any = error("额度不足，不应读 JSON")
        }
        repeat(2) { json.put(it) }
        val list = object : AbstractList<Int>() {
            override val size = 2
            override fun get(index: Int): Int = error("额度不足，不应读 List")
        }
        val budget = EachBudget(101)
        assertTrue(budget.tryConsume(100))
        fun attempt(items: Any) = BlockDirective.resolveEach(parseExpression("xs")!!, scope("xs" to items), budget)
        assertTrue(attempt(json) is BlockDirective.EachResolution.Limit)
        assertTrue(attempt(list) is BlockDirective.EachResolution.Limit)
        assertEquals(100, budget.used)
        assertEquals(listOf(3), (attempt(JSONArray().put(3)) as BlockDirective.EachResolution.Items).items)
        repeat(99) { json.put(it) }
        assertTrue(reason("<card>{#each xs as x}{/each}</card>", scope("xs" to json)).contains("单次"))
    }

    @Test fun exactlyOneHundredItemsAndOneThousandTotalEvenAcrossNonRenderingContainers() {
        val source = "<card>" + "<row><col>{#each xs as x}{/each}</col></row>".repeat(10) + "</card>"
        val data = scope("xs" to (0..99).toList())
        assertEquals(10, one(source, data).children.size)
        val extra = "<badge>{#each [1] as x}over{/each}</badge>"
        repeat(2) {
            val plans = plans("$source\n$extra\n<text>ok</text>", data)
            assertTrue(plans.first() is JsxPlan.Ready)
            assertTrue((plans[1] as JsxPlan.Literal).reason.contains("累计"))
            assertTrue(plans.last() is JsxPlan.Ready)
        }
    }

    @Test fun nestedAndSiblingLoopsShareOneBudgetNotOnePerContainer() {
        val body = "{#each xs as outer}<box><list><list-item>{#each ys as inner}{/each}</list-item></list></box>{/each}"
        val data = scope("xs" to List(10) { it }, "ys" to List(99) { it })
        assertEquals(10, one("<card>$body</card>", data).elements().size)
        assertTrue(reason("<card>$body<col>{#each [1] as x}{/each}</col></card>", data).contains("累计"))
    }

    @Test fun noOutputStillChargesVisitedDirectives() {
        val checks = "{#if false}{/if}".repeat(40)
        val source = "<card>{#each xs as v}$checks{/each}</card>"
        assertTrue(reason(source, scope("xs" to List(100) { it })).contains("条件或循环"))
    }

    @Test fun emittedNodesCountRatherThanTemplateOrIterations() {
        val body = "{#each xs as x}" + "<divider/>".repeat(10) + "{/each}"
        val data = scope("xs" to List(99) { it })
        val source = "<card>$body" + "<divider/>".repeat(9)
        assertEquals(999, one("$source</card>", data).children.size)
        assertTrue(reason("$source<input/></card>", data).contains("节点"))
    }

    @Test fun repeatedStaticTextLabelsAndComputedValuesChargeUtf16BeforeJoining() {
        val payload = "🍏".repeat(16_384)
        val data = scope("v" to payload)
        val source = "<text>{#each [1,2] as x}{v}{/each}"
        assertEquals(65_536, textContent(one("$source</text>", data).children)?.length)
        assertTrue(reason("${source}a</text>", data).contains("文字"))
        for (body in listOf("${payload}a", "<button label=\"$payload\"/>", "<list-item label=\"$payload\">a</list-item>")) {
            assertTrue(reason("<list>{#each [1,2] as x}$body{/each}</list>").contains("文字"))
        }
    }

    @Test fun expandedMessageHasSeparateNodeAndCharacterCaps() {
        val data = scope("xs" to List(99) { it }, "v" to "文".repeat(65_536))
        val nodes = "<card>{#each xs as x}" + "<divider/>".repeat(10) + "{/each}" + "<divider/>".repeat(9) + "</card>"
        for (unit in listOf(nodes, "<badge>{v}</badge>")) {
            val plans = plans(List(5) { unit }.joinToString("\n"), data)
            assertTrue(plans.take(4).all { it is JsxPlan.Ready })
            assertTrue((plans.last() as JsxPlan.Literal).reason.contains("本条消息"))
        }
    }

    @Test fun failedPlanNeverExposesAPartialFormOrRefundsWork() {
        val block = "<form><input/><button submit/>{#each xs as x}{/each}{#if missing}a{/if}</form>"
        val all = plans(("$block\n").repeat(10) + "<card>{#each [1] as x}{/each}</card>", scope("xs" to List(100) { it }))
        assertTrue(all.take(10).all { it is JsxPlan.Literal && it.reason.contains("条件") })
        assertTrue((all.last() as JsxPlan.Literal).reason.contains("累计"))
    }

    @Test fun unresolvedBranchesNeverReadChildrenAndSkippedBranchesNeverSpendBudget() {
        val guarded = object : ExprEvalScope {
            override fun has(name: String): Boolean { check(name != "trap"); return false }
            override fun get(name: String): Any = error("未命中分支不可取值")
        }
        val danger = "{#each trap as item}<input/>{/each}"
        val source = "<badge>{#if false}$danger{:else if true}ok{:else}{trap}{/if}</badge>"
        assertEquals("ok", textContent(one(source, guarded).children))
        assertTrue(reason(source.replace("false", "unknown"), guarded).contains("条件"))
        assertTrue(reason("<card>{#each missing as x}{trap}{/each}</card>", guarded).contains("循环"))
        assertTrue(reason("<card>{#each [ as x}{trap}{/each}</card>", guarded).contains("指令"))
        assertTrue(reason("<card>{#if true}{trap}</card>", guarded).contains("指令"))
    }

    @Test fun malformedDelimitersCannotExposeActiveSiblings() {
        for (body in listOf(
            "{#each xs}<input/>{/each}", "{:else}<input/>", "{#if true}{:else}<input/>{:else}{/if}",
            "{#iftrue}<input/>{/if}", "{#if true}<input/>{/iffy}", "{#if false}{:elsewhere}<input/>{/if}",
            "{#each [1] as ,i}<input/>{/each}", "{#each [1] as x,x}<input/>{/each}",
        )) {
            val segment = parse("<form>$body<button submit/></form>").single()
            assertTrue(segment.jsx is JsxBlock.Literal)
            assertFalse(segment.complete)
        }
    }

    @Test fun textAndOptionsAreFrozenPerItemAndNeverReinterpretedAsMarkup() {
        val source = "<card>{#each rows as r, i}<text>{i+1} {r.name}</text><segmented-control options={r.items}/>{/each}</card>"
        val rows = listOf(mapOf("name" to "[a](x)", "items" to listOf("A")), mapOf("name" to "b", "items" to listOf("B")))
        val data = scope("rows" to rows)
        val children = one(source, data).elements()
        data.set("rows", emptyList<Any>())
        assertEquals(listOf(0, 0, 1, 1), children.map { it.eachInstance })
        assertEquals("1 [a](x)", textContent(children[0].children))
        assertFalse((children[0].children.last() as ExpandedNode.Text).markdown)
        assertEquals("A", children[1].options!!.single().first)
        assertEquals("2 b", textContent(children[2].children))
        assertEquals("B", children[3].options!!.single().first)
    }

    @Test fun nestedShadowingRestoresOuterAndEvaluatesInlineOnce() {
        var reads = 0
        val data = object : ExprEvalScope {
            override fun has(name: String) = true
            override fun get(name: String) = ++reads
        }
        val block = one("<text>{#each ['A','B'] as i}{i}{#each [2] as i}{i}{/each}{i}{once}{/each}</text>", data)
        repeat(3) { assertEquals("A2A1B2B2", textContent(block.children)) }
        assertEquals(2, reads)
    }

    @Test fun unknownInlineExpressionsAndStructuredValuesAreLiteralNotMarkdown() {
        val payload = object : AbstractList<Any>() {
            override val size = Int.MAX_VALUE
            override fun get(index: Int): Any = error("不应将集合隐式转成文字")
        }
        val badge = one("<badge>{unknown}{payload}{null}</badge>", scope("payload" to payload))
        assertEquals("{unknown}{payload}null", textContent(badge.children))
        assertTrue(badge.children.take(2).all { it is ExpandedNode.Text && it.literal && !it.markdown })
    }

    @Test fun tableSectionRowCellAndCellChildrenConsumeTheSelectedPlan() {
        val table = one("<table>{#if true}<table-section header>{#each ['a','b'] as r}<table-row>" +
            "{#if r=='a'}<table-cell>{r}</table-cell>{:else}<table-cell>乙{#if false}<input/>{/if}</table-cell>{/if}" +
            "</table-row>{/each}</table-section>{:else}<table-row/>{/if}</table>")
        val cells = extractTableSpec(table).map { it.cells.single() }
        assertTrue(cells.all { it.header })
        assertEquals(listOf(0, 1), cells.map { it.node!!.eachInstance })
        assertEquals(listOf("a", "乙"), cells.map { textContent(it.node!!.children) })
    }

    @Test fun tableSpansOptionsAndFileCardsCannotMultiplyPastNodeLimit() {
        val body = "<table-cell colSpan='99' rowSpan='99'/>".repeat(4)
        assertTrue(reason("<table><table-row>$body</table-row></table>").contains("节点"))
        val data = scope("xs" to List(100) { it })
        assertTrue(reason("<row>{#each xs as x}<segmented-control options={xs}/>{/each}</row>", data).contains("节点"))
        val files = List(1000) { "\"n\"" }.joinToString(",")
        assertTrue(reason("<filenavlist items={[$files]}/>").contains("节点"))
        assertEquals(listOf("a", "b"), one("<filenavlist items={[{\"name\":\"a\"},\"b\"]}/>").fileNames)
        assertTrue(reason("<filenavlist items='${"[".repeat(129)}'/>").contains("结构"))
    }

    @Test fun groupsAndListItemsCannotSeeUnselectedImagesOrInputs() {
        val group = one("<async-image-group>{#if false}<async-image/>{:else}<carousel-item>" +
            "{#each [1,2] as i}{#if i==2}<async-image alt='shown'/>{/if}{/each}</carousel-item>{/if}</async-image-group>")
        val image = group.elements().single().elements().single()
        assertEquals(1, image.eachInstance)
        assertEquals("shown", staticText(image.attrs["alt"]))
        val list = one("<list>{#each [0,1] as i}<list-item>{#if i}<button>{i}</button>{:else}zero{/if}</list-item>{/each}</list>")
        assertEquals("zero", textContent(list.elements().first().children))
        assertNull(textContent(list.elements().last().children))
        assertEquals("1", textContent(list.elements().last().elements().single().children))
    }

    @Test fun projectedFormsStillCheckTheOriginalTemplateAndEnclosingDirectives() {
        val body = "<input name='q' value='hello'/><button submit/>"
        val data = MessageScope()
        val form = one("<form>{#if false}<input/>{/if}$body</form>")
        assertEquals(2, form.children.size)
        assertTrue(projectForm("", "s", form, data) is FormProjection.Blocked)
        for (source in listOf("{#if true}<form>$body</form>{/if}", "{#each [1] as v}<form>$body</form>{/each}")) {
            val enclosed = one("<card>$source</card>").elements().single()
            assertTrue(projectForm("", "s", enclosed, data) is FormProjection.Blocked)
        }
        val plain = one("<form>$body</form>")
        assertEquals(mapOf("q" to "hello"), (projectForm("", "s", plain, data) as FormProjection.Ready).values)
    }

    @Test fun snapshotChangesRecomputeEntireMessageWithoutChargingRepeatedReads() {
        val data = scope("xs" to List(100) { it })
        val block = "<card>{#each xs as n}{/each}</card>"
        val segments = parse(List(10) { block }.joinToString("\n"))
        val plans = componentPlans(segments, data)
        val first = plans.value
        assertTrue(first.values.all { it is JsxPlan.Ready })
        repeat(5) { assertSame(first, plans.value) }
        Snapshot.withMutableSnapshot { data.set("xs", List(101) { it }) }
        assertTrue(plans.value.values.all { it is JsxPlan.Literal })
        Snapshot.withMutableSnapshot { data.set("xs", List(100) { it }) }
        assertTrue(plans.value.values.all { it is JsxPlan.Ready })
        assertTrue(componentPlans(segments, data).value.values.all { it is JsxPlan.Ready })
    }

    @Test fun aliasesAreRegisteredBeforeSelectionAndUserEditInvalidatesPlan() {
        val segments = parse("<text>{#if q}{q}{:else}none{/if}</text>\n<input id='q' value='start'/>")
        val data = MessageScope()
        val plans = componentPlans(segments, data)
        fun first() = (plans.value.values.first() as JsxPlan.Ready).roots.single() as Element
        val input = (plans.value.values.last() as JsxPlan.Ready).roots.single() as Element
        assertEquals("start", textContent(first().children))
        val second = segments.last()
        data.set(controlKey(second.rawText, second.blockSeed, emptyList(), input.original), "")
        assertEquals("none", textContent(first().children))
    }

    @Test fun staleButtonCannotSubmitAfterAnotherBlockConsumesMessageBudget() {
        val data = scope("v" to "ok")
        val segments = parse("<text>{v}</text>\n".repeat(4) + "<form><input/><button submit/></form>")
        val plans = componentPlans(segments, data)
        val block = segments.last().jsx as JsxBlock.Parsed
        var calls = 0
        fun action() = guardDraft(plans, block, plans.value.getValue(block) as JsxPlan.Ready) { calls++ }
        val old = action()
        old(emptyMap())
        assertEquals(1, calls)
        data.set("v", "文".repeat(65_536))
        old(emptyMap())
        assertTrue(plans.value.getValue(block) is JsxPlan.Literal)
        data.set("v", "ok")
        old(emptyMap())
        assertEquals(1, calls)
        action()(emptyMap())
        assertEquals(2, calls)
    }

    @Test fun realDeviceFixtureKeepsNeighborsAndExactOriginalWithoutAFormPlan() {
        val source = RenderSamples.samples.single { it.first == "组件 · 跨容器循环与整块回退" }.second
        val segments = parse(source)
        val (before, failed, after) = componentPlans(segments, null).value.values.toList()
        val list = (before as JsxPlan.Ready).roots.single() as Element
        assertEquals(listOf("1 · 甲", "2 · 乙"), list.elements().map { textContent(it.elements().single().children) })
        assertTrue((failed as JsxPlan.Literal).reason.contains("节点"))
        assertEquals(source.lines()[1], SourcePages(segments[1].rawText).wholeForCopy)
        assertTrue(after is JsxPlan.Ready)
    }
}
