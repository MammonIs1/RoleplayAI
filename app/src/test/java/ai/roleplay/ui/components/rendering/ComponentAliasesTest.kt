package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 消费实际消息分段、展开器、权限与表单投影。这里不能代替真机 Compose 焦点验证。 */
class ComponentAliasesTest {
    private val live = MessageScope()
    private fun parse(raw: String, seed: String = "m:1") = FoldParser.parse(raw, seed)
    private fun page(raw: String) = expandComponentPage(parse(raw), live.snapshot())
    private fun ComponentPlanSnapshot.root(index: Int = 0) =
        (plans.values.elementAt(index) as JsxPlan.Ready).roots.single() as Element
    private fun ComponentPlanSnapshot.text(index: Int = 0) = textContent(root(index).children)
    private fun Element.elements() = children.filterIsInstance<Element>()

    @Test fun nestedLoopsCarryEveryIndexAcrossContainersAndAreNeverEditable() {
        val source = "<card>{#each [1,2] as i}<row>{#each [1,2] as j}<input id='loop'/>{/each}</row>{/each}</card>"
        val segment = parse(source).single()
        val page = expandComponentPage(listOf(segment), live.snapshot())
        val fields = page.root().elements().flatMap { it.elements() }
        assertEquals(listOf(listOf(0, 0), listOf(0, 1), listOf(1, 0), listOf(1, 1)), fields.map { it.eachPath })
        val keys = fields.map { controlKey(source, segment.blockSeed, it.eachPath, it.original) }
        assertEquals(4, keys.distinct().size)
        assertTrue(keys.last().endsWith("@1@1"))
        assertFalse(page.scope!!.has("loop"))
        val events = events(segment, page)
        for (key in keys) {
            assertFalse(events.keyAllowed(key))
            events.edit(key, "串写")
            events.choose(key, true)
        }
        assertTrue(live.writtenKeys().isEmpty())
    }

    @Test fun selectedBranchesSwitchValueAndDiscardOldAliasesWithoutMutatingScope() {
        val source = "<text>{q}:{other}</text>\n<card>{#if visible}<input id='q' value='A'/>" +
            "{:else}<input id='q' value='B'/><input id='other' value='C'/>{/if}</card>"
        val state = componentPlanState(parse(source), live)
        live.set("visible", true)
        val a = state.value
        assertEquals("A:{other}", a.text())
        val key = a.scope!!.aliases.getValue("q").canonicalKey!!
        live.set(key, "编辑")
        assertEquals("编辑:{other}", state.value.text())
        live.set("visible", false)
        assertEquals("B:C", state.value.text())
        live.set("visible", true)
        assertEquals("编辑:{other}", state.value.text())
        assertEquals("A", a.scope.get("q"))
        assertFalse(live.has("q"))
        assertFalse(live.has("other"))
    }

    @Test fun unconditionalForwardAndSelfReferencesRemainAvailable() {
        val raw = "<text>{#if q}{q}{/if}</text>\n<card>{#if q}<text>{q}</text>{/if}<input id='q' value='ok'/></card>"
        val result = page(raw)
        assertEquals("ok", result.text())
        assertEquals("ok", textContent(result.root(1).elements().first().children))
    }

    @Test fun duplicateAcrossBlocksRevokesBothControlsExpressionsAndDraftThenRecovers() {
        val source = "<form><input id='q' value='A'/><button submit/></form>\n" +
            "<card>{#if show}<input id='q' value='B'/>{/if}</card>\n<text>{q}</text>"
        val segments = parse(source)
        val state = componentPlanState(segments, live)
        live.set("show", false)
        val visible = state.value
        val first = segments.first()
        val key = visible.scope!!.aliases.getValue("q").canonicalKey!!
        val events = events(first, visible)
        assertTrue(events.keyAllowed(key))
        live.set("show", true)
        val both = state.value
        val aliases = both.scope!!.aliases
        assertTrue(aliases.isAmbiguous("q"))
        assertFalse(both.scope.has("q"))
        assertEquals("{q}", both.text(2))
        val firstPlan = both.plans.values.first() as JsxPlan.Ready
        events.update(firstPlan, both.revision, aliases = aliases)
        assertFalse(events.keyAllowed(key))
        events.edit(key, "拒绝")
        assertNull(live.peek(key))
        val secondKey = controlKey(segments[1].rawText, segments[1].blockSeed, emptyList(), both.root(1).elements().first().original)
        assertFalse(events(segments[1], both).keyAllowed(secondKey))
        assertTrue(projectForm(first.rawText, first.blockSeed, both.root(), live, aliases) is FormProjection.Blocked)
        repeat(4) { assertEquals(both.revision, page(source).revision) }
        live.set("show", false)
        val again = state.value
        assertEquals("A", again.text(2))
        assertTrue(projectForm(first.rawText, first.blockSeed, again.root(), live, again.scope!!.aliases) is FormProjection.Ready)
    }

    @Test fun failedBlockDoesNotExportInitialOrEarlierUserEdits() {
        val source = "<text>{q}</text>\n<card><input id='q' value='init'/>{#each rows as r}{r}{/each}</card>"
        val segments = parse(source)
        live.set("rows", emptyList<Int>())
        val state = componentPlanState(segments, live)
        val key = state.value.scope!!.aliases.getValue("q").canonicalKey!!
        live.set(key, "old")
        assertEquals("old", state.value.text())
        live.set("rows", List(101) { it })
        val failed = state.value
        assertTrue(failed.plans.values.last() is JsxPlan.Literal)
        assertFalse(failed.scope!!.has("q"))
        assertEquals("{q}", failed.text())
        assertEquals("old", live.peek(key))
    }

    @Test fun degradedDuplicateDoesNotPoisonAHealthyDeclaration() {
        val plan = page("<text>{q}</text>\n<input id='q' value='正常'/>\n" +
            "<card><input id='q' value='不应出现'/>{#if missing}坏{/if}</card>")
        assertTrue(plan.plans.values.last() is JsxPlan.Literal)
        assertEquals("正常", plan.text())
        assertFalse(plan.scope!!.aliases.isAmbiguous("q"))
    }

    @Test fun protectedDisabledInvalidAndUnrenderedFieldsDoNotDeclareOrAcceptEvents() {
        val source = "<card><input id='p' inputType='password'/><textarea disabled id='d'/>" +
            "<slider id='s' max='0'/><segmented-control id='o' options={missing}/>" +
            "<button><input id='label'/></button><input id='ok'/></card>"
        val segment = parse(source).single()
        val result = expandComponentPage(listOf(segment), live.snapshot())
        assertEquals(setOf("ok"), result.scope!!.aliases.keys)
        val events = events(segment, result)
        result.root().elements().dropLast(1).forEach { element ->
            val field = if (element.tag == "button") element.elements().single() else element
            val key = controlKey(source, segment.blockSeed, field.eachPath, field.original)
            assertFalse(events.keyAllowed(key))
            events.edit(key, "拒绝")
        }
        assertTrue(live.writtenKeys().isEmpty())
    }

    @Test fun incompleteAndLoopInstancesDoNotShadowUnrelatedControls() {
        val result = page("<input id='q' value='root'/>\n<card>{#each [1,2] as q}<text>{q}</text><input id='q'/>{/each}</card>\n" +
            "<card><input id='q' value='半截'/> ")
        assertEquals("root", result.scope!!.get("q"))
        assertEquals(listOf("1", "2"), result.root(1).elements().filter { it.tag == "text" }.map { textContent(it.children) })
    }

    @Test fun unresolvedAliasChainRevokesStaleReadersButPreservesIndependentNeighbors() {
        val plan = page("<card>{#if true}<input id='a' value='1'/>{/if}</card>\n" +
            "<card>{#if a}<input id='b' value='2'/>{/if}</card>\n" +
            "<card><input id='c' value='3'/><text>{b}</text></card>\n<text>{c}</text>\n<text>独立</text>")
        assertTrue(plan.plans.values.elementAt(2) is JsxPlan.Literal)
        assertTrue(plan.plans.values.elementAt(3) is JsxPlan.Literal)
        assertFalse(plan.scope!!.has("c"))
        assertEquals("独立", plan.text(4))
    }

    @Test fun aliasRepairConsumesOriginalIterationBudgetAndNeverGetsFreeRetryFuel() {
        live.set("rows", List(100) { it })
        val loop = "{#each rows as r}{/each}"
        val plan = page("<card>{q}$loop</card>\n" + "<card>$loop</card>\n".repeat(9) +
            "<card>{#if true}<input id='q' value='ok'/>{/if}</card>")
        assertTrue((plan.plans.values.first() as JsxPlan.Literal).reason.contains("累计"))
        assertTrue(plan.plans.values.drop(1).all { it is JsxPlan.Ready })
    }

    @Test fun sameScopeSeparatePagesAndVersionsNeverPublishAliasesToEachOther() {
        val old = componentPlanState(parse("<input id='q' value='A'/>", "m:a"), live)
        val new = componentPlanState(parse("<text>{q}</text>\n<input id='r' value='B'/>", "m:b"), live)
        val a = old.value
        val b = new.value
        live.set(a.scope!!.aliases.getValue("q").canonicalKey!!, "编辑 A")
        assertEquals("{q}", new.value.text())
        assertEquals("B", b.scope!!.get("r"))
        assertEquals("编辑 A", old.value.scope!!.get("q"))
        assertFalse(old.value.scope!!.has("r"))
        assertFalse(live.snapshot().has("q"))
    }

    @Test fun repeatedIdenticalChoiceStillRefreshesGeneration() {
        val state = componentPlanState(parse("<checkbox id='q'/>"), live)
        val key = state.value.scope!!.aliases.getValue("q").canonicalKey!!
        live.set(key, true)
        val first = state.value
        live.set(key, true)
        assertTrue(state.value.revision > first.revision)
        assertEquals(true, state.value.scope!!.get("q"))
    }

    @Test fun staleSameFrameClickCannotUseFrozenPlanAfterExternalWrite() {
        val segment = parse("<checkbox id='ok'/>").single()
        val page = expandComponentPage(listOf(segment), live.snapshot())
        val events = events(segment, page)
        val key = page.scope!!.aliases.getValue("ok").canonicalKey!!
        live.set("dependency", true)
        events.choose(key, true, page.revision)
        assertNull(live.peek(key))
    }

    @Test fun sameFrameInputCannotSubmitAgainstUnpublishedAliases() {
        val segment = parse("<form><input id='q'/><button submit/></form>").single()
        val block = segment.jsx as JsxBlock.Parsed
        val state = mutableStateOf(expandComponentPage(listOf(segment), live.snapshot()))
        val page = state.value
        val key = page.scope!!.aliases.getValue("q").canonicalKey!!
        val sent = mutableListOf<Map<String, Any?>>()
        val events = BlockEvents(live, block, state, page.plans.getValue(block) as JsxPlan.Ready,
            { sent.add(it) }, segment.rawText, segment.blockSeed)
        events.attach()
        events.edit(key, "输入", page.revision)
        events.fillDraft(page.root(), page.root().children.last() as Element, page.revision)
        state.value = page.copy(scope = live.snapshot(events.aliases), computedRevision = null)
        events.fillDraft(page.root(), page.root().children.last() as Element, page.revision)
        assertTrue(sent.isEmpty())
        val ready = expandComponentPage(listOf(segment), live.snapshot())
        state.value = ready
        events.update(ready.plans.getValue(block) as JsxPlan.Ready, ready.revision, aliases = ready.scope!!.aliases)
        events.fillDraft(ready.root(), ready.root().children.last() as Element, ready.revision)
        assertEquals(listOf(mapOf("q" to "输入")), sent)
    }

    @Test fun sameFrameDuplicateFromAnotherBlockRevokesSubmissionEvenWithSynchronousPlanning() {
        val segments = parse("<form><input id='q'/><input id='r'/><button submit/></form>\n<card>{#if q}<input id='r'/>{/if}</card>")
        val state = componentPlanState(segments, live)
        val first = segments.first()
        val block = first.jsx as JsxBlock.Parsed
        val page = state.value
        val events = BlockEvents(live, block, state, page.plans.getValue(block) as JsxPlan.Ready,
            { error("过期表单不得回填") }, first.rawText, first.blockSeed)
        events.attach()
        events.edit(page.scope!!.aliases.getValue("q").canonicalKey!!, "触发条件", page.revision)
        assertTrue(state.value.revision > page.revision)
        events.fillDraft(page.root(), page.root().children.last() as Element, page.revision)
    }

    @Test fun onlyRenderedTableCellsContributeAliases() {
        val result = page("<text>{shown}:{hidden}</text>\n<table><input id='hidden' value='未显示'/>" +
            "<table-row><table-cell><input id='shown' value='显示'/></table-cell></table-row></table>")
        assertEquals("显示:{hidden}", result.text())
        assertEquals(setOf("shown"), result.scope!!.aliases.keys)
    }

    private fun events(segment: FoldParser.Segment, page: ComponentPlanSnapshot): BlockEvents {
        val block = segment.jsx as JsxBlock.Parsed
        val ready = page.plans.getValue(block) as JsxPlan.Ready
        return BlockEvents(live, block, mutableStateOf(page), ready, null, segment.rawText, segment.blockSeed).apply {
            update(ready, page.revision, aliases = page.scope!!.aliases)
            attach()
        }
    }
}
