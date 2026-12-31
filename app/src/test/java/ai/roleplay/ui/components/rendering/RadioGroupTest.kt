package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ComponentTreeBuilder
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.ui.chat.formatFormSummary
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 驱动实际分段、页快照和事件权限；组合挂载及重绘手动模拟，不替代设备交互。 */
class RadioGroupTest {
    private val items = "<radio id='aId' value='a'> 甲 </radio>\n<radio value='b'/><radio disabled value='c'>丙</radio>"
    private fun group(attrs: String = "id='pick'", body: String = items) = "<radio-group $attrs>$body</radio-group>"
    private fun form(body: String) = "<form>$body<button submit/></form>"
    private fun parse(raw: String) = FoldParser.parse(raw, "m:1")
    private fun page(raw: String) = expandComponentPage(parse(raw), MessageScope().snapshot())
    private fun Element.fields() = children.filterIsInstance<Element>()

    private inner class Display(raw: String, val live: MessageScope? = MessageScope()) {
        val drafts = mutableListOf<Map<String, Any?>>()
        private val segments = parse(raw)
        private val segment = segments.first()
        private val block = segment.jsx as JsxBlock.Parsed
        private val state = componentPlanState(segments, live)
        val page get() = state.value
        private val plan get() = page.plans.getValue(block) as JsxPlan.Ready
        val root get() = plan.roots.single() as Element
        val events = BlockEvents(live, block, state, plan, { drafts.add(it) }, segment.rawText, segment.blockSeed)
        init { events.attach() }
        fun key(node: Element) = controlKey(segment.rawText, segment.blockSeed, node.eachPath, node.original)
        fun refresh(ready: Boolean = true) = events.update(plan, page.revision, readyForRevision = ready,
            aliases = page.scope?.aliases.orEmpty())
        fun project(form: Element = root) = projectForm(segment.rawText, segment.blockSeed, form, live,
            events.aliases, events::keyAllowed)
        fun fill(form: Element = root) = events.fillDraft(form, form.children.last() as Element, events.revision)
    }

    @Test fun onlyGroupDeclaresOneStaticValueAndPlainLabels() {
        val d = Display(form(group("name='n' id='pick' label='模式' direction='horizontal' defaultValue='b' value='a' onChange={run()}")))
        val node = d.root.fields().first()
        val spec = node.original.radioGroup!!
        assertEquals(listOf("甲", "b", "丙"), spec.options.map { it.label })
        assertEquals(listOf(false, false, true), spec.options.map { it.disabled })
        assertTrue(node.children.isEmpty()) // 子项只作静态内容，不另走 Markdown、回调或下层控件
        assertEquals(setOf("pick"), d.events.aliases.keys)
        assertEquals("a", d.page.scope!!.get("pick"))
        assertTrue(d.live!!.writtenKeys().isEmpty())
        d.fill()
        assertEquals(listOf(mapOf("pick" to "a")), d.drafts)
    }

    @Test fun localChoiceReevaluatesReaderAndOnlyExplicitFreshClickFillsDraft() {
        val d = Display(form(group("id='pick' defaultValue='a'")) + "\n<text>选择：{pick}</text>")
        fun text() = textContent(((d.page.plans.values.last() as JsxPlan.Ready).roots.single() as Element).children)
        val key = d.key(d.root.fields().first())
        assertEquals("选择：a", text())
        val old = d.events.revision
        d.events.choose(key, "b", old)
        assertEquals("选择：b", text())
        assertEquals(setOf(key), d.live!!.writtenKeys())
        d.events.choose(key, "a", old)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.refresh(ready = false)
        d.events.choose(key, "a")
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.refresh()
        d.events.choose(key, "a", old)
        d.fill()
        assertEquals(listOf(mapOf("pick" to "b")), d.drafts)
        assertFalse(d.live.has("pick"))
        d.events.dispose()
        d.events.choose(key, "a")
        assertEquals("b", d.live.peek(key))
    }

    @Test fun directChoiceCannotInjectDisabledMissingOrWrongTypeAndEditCannotBypass() {
        val d = Display(group(body = items + "<radio value='1'/>"))
        val key = d.key(d.root)
        assertTrue(d.events.keyAllowed(key))
        for (bad in listOf(null, true, 1, "c", "missing", " b ", "")) d.events.choose(key, bad)
        d.events.edit(key, "b")
        assertEquals(0L, d.live!!.revision)
        d.events.choose(key, "1")
        assertEquals("1", d.live.peek(key))
    }

    @Test fun requiredOnGroupOrAnyEnabledChildRequiresSelectionButNotThatChild() {
        for (control in listOf(group("id='pick' required"), group(body = items.replace("id='aId'", "required")))) {
            val d = Display(form(control + "<input id='other' value='visible'/>"))
            assertTrue(d.project() is FormProjection.Blocked)
            d.fill()
            assertTrue(d.drafts.isEmpty())
            d.events.choose(d.key(d.root.fields().first()), "b")
            d.refresh()
            d.fill()
            assertEquals(listOf(mapOf("pick" to "b", "other" to "visible")), d.drafts)
        }
    }

    @Test fun unselectedOptionalIsExplicitlyEmptyAndDoesNotInventExpressionValue() {
        val d = Display(form(group(body = items.replace("disabled", "disabled required"))))
        assertFalse(d.page.scope!!.has("pick"))
        assertNull(d.page.scope!!.get("pick"))
        d.fill()
        assertEquals("【表单提交】\n- pick: （空）", formatFormSummary(d.drafts.single()))
    }

    @Test fun anonymousGroupsUseNameThenLabelThenIndexWithoutPublishingAliases() {
        val d = Display(form(group("name='n' label='l' value='a'") + group("label='l' value='b'") + group("value='a'")))
        assertTrue(d.events.aliases.isEmpty())
        d.fill()
        assertEquals(mapOf("n" to "a", "l" to "b", "radio-group#2" to "a"), d.drafts.single())
    }

    @Test fun disabledGroupAndUnknownDisableExpressionStayOutOfEventsAliasesAndDraft() {
        for (flag in listOf("disabled", "disabled={false}", "disabled='unknown'")) {
            val d = Display(form(group("id='pick' required $flag") + "<input id='other' value='ok'/>"))
            val key = d.key(d.root.fields().first())
            assertFalse(d.events.keyAllowed(key))
            assertFalse("pick" in d.events.aliases)
            d.events.choose(key, "a")
            d.events.edit(key, "b")
            assertTrue(d.live!!.writtenKeys().isEmpty())
            d.fill()
            assertEquals(mapOf("other" to "ok"), d.drafts.single())
        }
    }

    @Test fun crossBlockDuplicateAndFormNameConflictPreventDraft() {
        val d = Display(form(group("id='pick' value='a'")) + "\n<input id='pick' value='other'/>")
        assertTrue(d.events.aliases.isAmbiguous("pick"))
        assertFalse(d.events.keyAllowed(d.key(d.root.fields().first())))
        d.fill()
        assertTrue(d.drafts.isEmpty())
        val duplicate = Display(form(group("name='q'") + "<input name='q'/>"))
        assertTrue(duplicate.project() is FormProjection.Blocked)
    }

    @Test fun changedOptionsAtSameAnchorCannotExposeStaleValueThroughInitialAliasOrDraft() {
        fun raw(value: String, disabled: String) = form(group("id='pick' value='a'",
            "<radio value='a'/><radio value='$value' disabled='$disabled'/>")) + "\n<text>{pick}</text>"
        val first = Display(raw("b", "false"))
        val key = first.key(first.root.fields().first())
        first.events.choose(key, "b")
        first.events.dispose()
        for (src in listOf(raw("z", "false"), raw("b", "true"))) {
            val d = Display(src, first.live)
            assertEquals(key, d.key(d.root.fields().first()))
            assertFalse(d.page.scope!!.has("pick"))
            assertNull(d.page.scope!!.get("pick"))
            val text = (d.page.plans.values.last() as JsxPlan.Ready).roots.single() as Element
            assertEquals("{pick}", textContent(text.children))
            assertTrue(d.project() is FormProjection.Blocked)
            d.events.dispose()
        }
        val corrected = Display(raw("z", "false"), first.live)
        corrected.events.choose(key, "z")
        corrected.refresh()
        corrected.fill()
        assertEquals(mapOf("pick" to "z"), corrected.drafts.single())
    }

    @Test fun invalidGroupsAndOrphansPreserveWholeBlockAndDoNotPoisonNeighbors() {
        val bad = listOf("<radio value='a'/>", "<row><radio value='a'/></row>", group(body = ""),
            group(body = "<radio/>"), group(body = "<radio value=' '/>"), group(body = "<radio value={1}/>"),
            group(body = "<radio value='a' value='b'/>"), group(body = "<radio value='a' disabled/>"),
            group(body = "<radio value='a' disabled={false}/>"), group(body = "<radio value='a\nb'/>"),
            group(body = items + "<radio value=' a '/>"), group(body = "<radio value='a' onClick={x}/>"),
            group("value='not-present'"), group("value='c'"), group("value={pick} defaultValue='a'"),
            group("id={dynamic}"), group("name='a\nb'"), group("disabled='false' disabled"))
        for (control in bad) {
            val source = form("<input id='early' value='a'/>$control")
            val p = page("$source\n<input id='neighbor' value='ok'/>")
            assertTrue(control, p.plans.values.first() is JsxPlan.Literal)
            assertEquals(control, setOf("neighbor"), p.scope!!.aliases.keys)
            val raw = ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
            val original = (raw.roots.single() as ContentNode.Component).node
            assertTrue(control, collectFormValues(source, "b", -1, original, MessageScope()) is FormProjection.Blocked)
        }
    }

    @Test fun optionsCannotActivateNestedControlsDynamicContentOrHiddenBranches() {
        for (body in listOf("text$items", "<row>$items</row>", "<radio value='a'>{pick}</radio>",
            "<radio value='a'><input id='secret'/><button submit/></radio>", "{#if true}$items{/if}",
            "{#each [1] as i}$items{/each}", items + "{#if false}<input id='hidden'/>{/if}")) {
            val p = page(form(group(body = body)))
            assertTrue(body, p.plans.values.single() is JsxPlan.Literal)
            assertTrue(p.scope!!.aliases.isEmpty())
        }
    }

    @Test fun optionCardinalityIsBoundedBeforeExpansionAndLoopCopiesPayForEveryChild() {
        fun numbered(n: Int) = group(body = (1..n).joinToString("") { "<radio value='$it'/>" })
        assertTrue(page(numbered(100)).plans.values.single() is JsxPlan.Ready)
        assertTrue(page(numbered(101)).plans.values.single() is JsxPlan.Literal)
        val many = "<card>{#each [1,2,3,4,5,6,7,8,9,10] as i}${numbered(100)}{/each}</card>"
        assertTrue((page(many).plans.values.single() as JsxPlan.Literal).reason.contains("节点"))
        val long = group(body = "<radio value='x'>${"x".repeat(33_000)}</radio>")
        val repeated = "<card>{#each [1,2] as i}$long{/each}</card>"
        assertTrue((page(repeated).plans.values.single() as JsxPlan.Literal).reason.contains("文字"))
    }

    @Test fun loopAndConditionalFormDoNotBecomeStaticJustBecauseChildrenWereResolved() {
        val d = Display(form("{#each [1,2] as i}${group()}{/each}"))
        assertTrue(d.events.aliases.isEmpty())
        for (node in d.root.fields().filter { it.tag == "radio-group" }) {
            assertFalse(d.events.keyAllowed(d.key(node)))
            d.events.choose(d.key(node), "a")
        }
        assertTrue(d.live!!.writtenKeys().isEmpty())
        assertTrue(d.project() is FormProjection.Blocked)
        val conditional = Display(form("{#if true}${group("id='pick' value='a'")}{/if}"))
        assertEquals("a", conditional.page.scope!!.get("pick"))
        assertTrue(conditional.project() is FormProjection.Blocked)
    }

    @Test fun readOnlyAndIncompleteBlocksRejectEvenDirectEvents() {
        for (d in listOf(Display(group(), null), Display(group().removeSuffix("</radio-group>")))) {
            assertFalse(d.events.editable)
            assertTrue(d.events.aliases.isEmpty())
            d.events.choose(d.key(d.root), "a")
            assertTrue(d.live?.writtenKeys().isNullOrEmpty())
        }
    }

    @Test fun unsupportedWrapperCannotSubmitInitialValuesOfDisabledDisplayFields() {
        for (field in listOf(group("id='pick' value='a'"), "<input id='q' value='old'/>")) {
            val d = Display("<box>${form(field)}</box>")
            val nested = d.root.fields().single()
            assertFalse(d.events.keyAllowed(d.key(nested.fields().first())))
            assertTrue(d.project(nested) is FormProjection.Blocked)
            d.fill(nested)
            assertTrue(d.drafts.isEmpty())
        }
    }

    @Test fun pendingSnapshotCannotAuthorizeDiscreteEventsEvenBeforeUpdate() {
        val segment = parse(group()).single()
        val block = segment.jsx as JsxBlock.Parsed
        val live = MessageScope()
        val page = expandComponentPage(listOf(segment), live.snapshot())
        val state = mutableStateOf(page)
        val plan = page.plans.getValue(block) as JsxPlan.Ready
        val key = page.scope!!.aliases.getValue("pick").canonicalKey!!
        val events = BlockEvents(live, block, state, plan, null, segment.rawText, segment.blockSeed)
        events.attach()
        assertTrue(events.offersChoice)
        state.value = page.copy(computedRevision = null)
        assertFalse(events.offersChoice)
        events.choose(key, "a")
        state.value = page.copy(scope = live.snapshot()) // 同一棵树但声明已被撤销
        assertFalse(events.offersChoice)
        events.choose(key, "a")
        assertTrue(live.writtenKeys().isEmpty())
        state.value = page
        events.choose(key, "b")
        assertEquals("b", live.peek(key))
        assertFalse(events.offersChoice)
    }

    @Test fun gallerySampleStartsAtDawnAndOnlyManualClickUpdatesLocalPreview() {
        val d = Display(RenderSamples.radioForm)
        val key = d.key(d.root.fields().first())
        assertEquals("清晨", d.page.scope!!.get("period"))
        d.events.choose(key, "深夜")
        assertTrue(d.live!!.writtenKeys().isEmpty())
        d.events.choose(key, "午后")
        d.refresh()
        assertTrue(d.drafts.isEmpty())
        val text = (d.page.plans.values.last() as JsxPlan.Ready).roots.single() as Element
        assertEquals("当前选择：午后", textContent(text.children))
        d.fill()
        assertEquals("【表单提交】\n- period: 午后", formatFormSummary(d.drafts.single()))
    }
}
