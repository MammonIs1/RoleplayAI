package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.ui.chat.formatFormSummary
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通过真实模板、展开计划、事件及静态投影核对离散选项，不模拟菜单触摸。 */
class OptionFieldsTest {
    private fun segment(attrs: String) = "<segmented-control id='pick' $attrs/>"
    private fun select(attrs: String) = "<select id='pick' $attrs/>"
    private fun form(field: String) = "<form>$field<button submit/></form>\n<text>{pick}</text>"

    private class Display(raw: String, val live: MessageScope = MessageScope()) {
        private val segments = FoldParser.parse(raw, "m:1")
        private val first = segments.first()
        private val block = first.jsx as JsxBlock.Parsed
        private val state = componentPlanState(segments, live)
        val page get() = state.value
        val view get() = page.scope!!
        private val plan get() = page.plans.getValue(block) as JsxPlan.Ready
        val root get() = plan.roots.single() as Element
        val field get() = root.children.filterIsInstance<Element>().first()
        val key get() = keyOf(field)
        fun keyOf(node: Element) = controlKey(first.rawText, first.blockSeed, node.eachPath, node.original)
        val drafts = mutableListOf<Map<String, Any?>>()
        val events = BlockEvents(live, block, state, plan, { drafts.add(it) }, first.rawText, first.blockSeed)
        init { events.attach() }
        val text get() = textContent(((page.plans.values.last() as JsxPlan.Ready).roots.single() as Element).children)
        fun refresh(ready: Boolean = true) = events.update(plan, page.revision, readyForRevision = ready, aliases = view.aliases)
        fun project() = projectForm(first.rawText, first.blockSeed, root, live, events.aliases, events::keyAllowed)
        fun fill() = events.fillDraft(root, root.children.last() as Element, events.revision)
        fun choose(value: Any?) = events.choose(key, value, events.revision)
    }

    @Test fun invalidInitialCannotReachSameBlockOrAdjacentReaderUntilReselected() {
        val d = Display(form(segment("options={['a','b']} value='x'") + "<text>{pick}</text>"))
        assertFalse(d.view.has("pick"))
        assertNull(d.view.get("pick"))
        assertEquals("{pick}", d.text)
        assertEquals("{pick}", textContent((d.root.children[1] as Element).children))
        assertTrue(d.project() is FormProjection.Blocked)
        d.choose("b")
        d.refresh()
        assertEquals("b", d.text)
        assertEquals("b", textContent((d.root.children[1] as Element).children))
        d.fill()
        assertEquals(mapOf("pick" to "b"), d.drafts.single())
    }

    @Test fun staticAttributeMatchesOneDisplayTokenButAliasAndDraftHaveTheActualType() {
        val d = Display(form(segment("options={[1,2]} value='1'")) + "\n<text>{pick + 2}</text>")
        assertEquals(1.0, d.view.get("pick"))
        assertEquals("3", d.text)
        d.fill()
        assertEquals(mapOf("pick" to 1.0), d.drafts.single())
        assertTrue(d.live.writtenKeys().isEmpty())
    }

    @Test fun sameFrameAndChangedDomainCannotAcceptOldEventsOrLeakWrittenValue() {
        val d = Display(form(segment("options={opts} value='a'")), MessageScope().apply { set("opts", listOf("a", "b")) })
        d.choose("b")
        d.refresh()
        val previous = d.events.revision
        d.live.set("opts", listOf("a", "c"))
        d.events.choose(d.key, "a", previous)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        assertEquals("b", d.live.peek(d.key))
        assertFalse(d.view.has("pick"))
        assertEquals("{pick}", d.text)
        d.refresh()
        assertTrue(d.project() is FormProjection.Blocked)
        d.events.choose(d.key, "c", previous)
        d.choose("b")
        assertEquals(previous + 1, d.live.revision)
        d.choose("c")
        d.refresh()
        d.fill()
        assertEquals(mapOf("pick" to "c"), d.drafts.single())
    }

    @Test fun previouslyWrittenTextIsNotANumberOnReplacementAtSameAnchor() {
        val old = Display(form(segment("options={['1']} value='1'")))
        old.choose("1")
        old.events.dispose()
        val d = Display(form(segment("options={[1]} value='1'")), old.live)
        assertEquals(old.key, d.key)
        assertFalse(d.view.has("pick"))
        assertTrue(d.project() is FormProjection.Blocked)
        old.choose("1")
        d.choose(1.0)
        d.refresh()
        assertEquals(1.0, d.view.get("pick"))
        assertEquals(2L, d.live.revision)
    }

    @Test fun forgedChoiceAndContinuousEditCannotBypassCurrentEntries() {
        for (invalid in listOf(null, true, "1", "missing", 7.0, Double.NaN)) {
            val d = Display(form(segment("options={[1,2]}")))
            d.choose(invalid)
            assertEquals(0L, d.live.revision)
            d.events.edit(d.key, 1.0)
            assertEquals(0L, d.live.revision)
            d.choose(1.0)
            assertEquals(1.0, d.live.peek(d.key))
        }
    }

    @Test fun clearIsAnExplicitNullNeverAnImplicitDefaultOrMissingField() {
        val d = Display(form(select("clearable options={['a','b']} defaultValue='a'")))
        assertEquals("a", d.text)
        d.choose(null)
        assertTrue(d.live.has(d.key))
        assertNull(d.live.current(d.key, "a"))
        assertTrue(d.view.has("pick"))
        assertNull(d.view.get("pick"))
        assertEquals("null", d.text)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.refresh()
        d.choose(null)
        assertEquals(1L, d.live.revision)
        d.fill()
        assertEquals("【表单提交】\n- pick: （空）", formatFormSummary(d.drafts.single()))
        d.choose("b")
        d.refresh()
        d.fill()
        assertEquals(mapOf("pick" to "b"), d.drafts.last())
    }

    @Test fun optionalUnsetAndRequiredClearedDoNotFabricateDefaultsOrPartialDrafts() {
        val empty = Display(form(select("clearable options={['a']}")))
        assertFalse(empty.view.has("pick"))
        empty.choose(null)
        assertTrue(empty.live.writtenKeys().isEmpty())
        empty.fill()
        assertEquals(mapOf("pick" to null), empty.drafts.single())
        val d = Display(form(select("clearable required options={['a']} defaultValue='a'") + "<input id='other' value='ok'/>"))
        d.choose(null)
        d.refresh()
        assertTrue(d.project() is FormProjection.Blocked)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.choose("a")
        d.refresh()
        d.fill()
        assertEquals(mapOf("pick" to "a", "other" to "ok"), d.drafts.single())
    }

    @Test fun onlyExplicitClearPermissionAllowsNullAndRemovedPermissionInvalidatesHistory() {
        for (flag in listOf("", "clearable='false'", "clearable={true}", "clearable='unknown'")) {
            val d = Display(form(select("$flag options={['a']} value='a'")))
            d.choose(null)
            d.choose("b")
            d.events.edit(d.key, "a")
            assertEquals(0L, d.live.revision)
        }
        fun source(flag: Boolean) = form(select("clearable='$flag' options={['a']} value='a'"))
        val old = Display(source(true))
        old.choose(null)
        old.events.dispose()
        val d = Display(source(false), old.live)
        assertEquals(old.key, d.key)
        assertFalse(d.view.has("pick"))
        assertTrue(d.project() is FormProjection.Blocked)
    }

    @Test fun booleanFalseIsAValidRequiredChoiceNotAnUncheckedBox() {
        val d = Display(form(select("required options={[{label:'关闭',value:false},true]} value={false}") +
            "<checkbox id='notify'/><select name='number' options='[42]' value='42'/>"))
        assertEquals(false, d.view.get("pick"))
        assertEquals("false", d.text)
        d.fill()
        val fields = d.drafts.single()
        assertEquals(mapOf("pick" to false, "notify" to false, "number" to 42.0), fields)
        assertEquals("【表单提交】\n- pick: false\n- notify: 未勾选\n- number: 42", formatFormSummary(fields))
        d.choose("true")
        assertTrue(d.live.writtenKeys().isEmpty())
        d.choose(true)
        assertEquals(true, d.view.get("pick"))
    }

    @Test fun literalInitialIsTypedAndAnInvalidExplicitValueNeverFallsBackToDefault() {
        for (v in listOf("{'1'}", "{pick}", "{run()}", "{1+0}", "'missing'", "''")) {
            val d = Display(form(select("options={[1,2]} defaultValue='2' value=$v")))
            assertFalse(v, d.view.has("pick"))
            assertTrue(v, d.project() is FormProjection.Blocked)
            d.choose(2.0)
            d.refresh()
            assertEquals(2.0, d.view.get("pick"))
        }
        assertEquals(-1.0, Display(form(select("options={[-1,2]} value={-1}"))).view.get("pick"))
    }

    @Test fun malformedEntriesRejectWholeFieldIncludingHiddenDisabledOrAmbiguousChoices() {
        for (expr in listOf("[]", "[1,'1']", "[null]", "['']", "['   ']", "[' x']", "[{value:'x',label:null}]", "[{value:'x',disabled:true}]",
            "[{label:'x'}]", "[{value:'x',label:[1]}]", "[1/0]", "missing", "[{value:'',label:'x'}]")) {
            val d = Display(form(select("options={$expr} value='x'")))
            assertFalse(expr, "pick" in d.view.aliases)
            assertFalse(expr, d.events.keyAllowed(d.key))
            assertNull(expr, d.field.choices)
            d.choose("x")
            assertTrue(expr, d.live.writtenKeys().isEmpty())
            assertTrue(expr, d.project() is FormProjection.Blocked)
        }
    }

    @Test fun namedAndAnonymousSelectsAreGuardedByCurrentDomainEvenWithoutAlias() {
        val d = Display(form("<select name='n' options={['a']}/><select options={['b']} value='b'/>"))
        assertTrue(d.view.aliases.isEmpty())
        d.choose("b")
        assertTrue(d.live.writtenKeys().isEmpty())
        d.choose("a")
        d.refresh()
        d.fill()
        assertEquals(mapOf("n" to "a", "select#1" to "b"), d.drafts.single())
    }

    @Test fun disabledDuplicateAndRepeatedFieldsDoNotAcquireMenuPermissions() {
        val disabled = Display(form(select("options={['a']} disabled={false} defaultValue='a'") + "<input id='ok'/>"))
        assertFalse(disabled.events.keyAllowed(disabled.key))
        assertFalse(disabled.view.has("pick"))
        disabled.fill()
        assertEquals(mapOf("ok" to ""), disabled.drafts.single())
        val duplicate = Display(form(select("options={['a']}")) + "\n" + segment("options={['b']}"))
        assertTrue(duplicate.view.aliases.isAmbiguous("pick"))
        assertFalse(duplicate.events.keyAllowed(duplicate.key))
        assertTrue(duplicate.project() is FormProjection.Blocked)
        val loop = Display(form("{#each ['a','b'] as v}" + select("options={[v]}") + "{/each}"))
        assertFalse(loop.view.has("pick"))
        assertFalse(loop.events.keyAllowed(loop.key))
        assertTrue(loop.project() is FormProjection.Blocked)
        val conditional = Display(form("{#if true}" + select("options={['a']} defaultValue='a'") + "{/if}"))
        assertEquals("a", conditional.view.get("pick"))
        assertTrue(conditional.project() is FormProjection.Blocked)
    }

    @Test fun pendingReplacementAndDisposalRevokePopupChoicesAndClearEvenBeforeRecomposition() {
        val first = FoldParser.parse(select("options={['a','b']} value='a' clearable"), "m:1").single()
        val block = first.jsx as JsxBlock.Parsed
        val live = MessageScope()
        fun expand() = expandComponentPage(listOf(first), live.snapshot())
        val a = expand()
        val page = mutableStateOf(a)
        val plan = a.plans.getValue(block) as JsxPlan.Ready
        val key = a.scope!!.aliases.getValue("pick").canonicalKey!!
        val events = BlockEvents(live, block, page, plan, null, first.rawText, first.blockSeed)
        events.attach()
        for (next in listOf(a.copy(computedRevision = null), expand())) {
            page.value = next
            assertFalse(events.offersChoice)
            events.choose(key, null, a.revision)
            events.choose(key, "b", a.revision)
        }
        val replacement = page.value
        events.update(replacement.plans.getValue(block) as JsxPlan.Ready, replacement.revision,
            aliases = replacement.scope!!.aliases)
        assertTrue(events.offersChoice)
        val oldDomain = (plan.roots.single() as Element).choices!!
        events.choose(key, "b", a.revision, oldDomain)
        events.choose(key, null, a.revision, oldDomain)
        events.dispose()
        events.choose(key, "b", a.revision)
        assertTrue(live.writtenKeys().isEmpty())
    }

    @Test fun identicalSelectionDoesNotTriggerASecondExpansionAtTheIterationLimit() {
        val live = MessageScope().apply { set("rows", List(100) { it }) }
        val loop = "{#each rows as r}{/each}"
        val source = "<card>{pick}$loop</card>\n" + "<card>$loop</card>\n".repeat(9) +
            select("options={['a','b']} value='a'")
        val page = expandComponentPage(FoldParser.parse(source, "m:1"), live.snapshot())
        assertTrue(page.plans.values.all { it is JsxPlan.Ready })
        assertEquals("a", page.scope!!.get("pick"))
    }

    @Test fun selectHonorsSharedBudgetAndRejectsNestedControls() {
        val items = (1..100).joinToString(",", "[", "]")
        val hundred = Display(form(select("options={$items} defaultValue='100'")))
        assertEquals(100, hundred.field.options!!.size)
        assertEquals(100.0, hundred.view.get("pick"))
        val oversized = (1..101).joinToString(",", "[", "]")
        for (bad in listOf(select("options={$oversized}"),
            "<card>{#each $items as i}" + select("options={$items}") + "{/each}</card>",
            "<select options={['a']}><input id='hidden'/></select>")) {
            val page = expandComponentPage(FoldParser.parse("$bad\n<text>ok</text>", "m:1"), MessageScope().snapshot())
            assertTrue(page.plans.values.first() is JsxPlan.Literal)
            assertTrue(page.plans.values.last() is JsxPlan.Ready)
            assertTrue(page.scope!!.aliases.isEmpty())
        }
    }

    @Test fun galleryRouteChangesInvalidateStationAndRequireExplicitReentry() {
        val d = Display(RenderSamples.selectForm)
        val station = d.keyOf(d.root.children[1] as Element)
        assertEquals("当前路线：山线", d.text)
        assertEquals("松林", d.view.get("pick"))
        d.events.choose(station, "石桥")
        d.refresh()
        d.fill()
        assertEquals(mapOf("route" to "山线", "pick" to "石桥"), d.drafts.single())
        d.choose("海线")
        d.refresh()
        assertEquals("当前路线：海线", d.text)
        assertFalse(d.view.has("pick"))
        d.events.choose(station, "石桥")
        assertTrue(d.project() is FormProjection.Blocked)
        d.events.choose(station, null)
        d.refresh()
        assertTrue(d.view.has("pick"))
        assertNull(d.view.get("pick"))
        assertTrue(d.project() is FormProjection.Blocked)
        d.events.choose(station, "灯塔")
        d.refresh()
        assertEquals("灯塔", d.view.get("pick"))
        assertEquals(1, d.drafts.size)
        d.fill()
        assertEquals(mapOf("route" to "海线", "pick" to "灯塔"), d.drafts.last())
    }
}
