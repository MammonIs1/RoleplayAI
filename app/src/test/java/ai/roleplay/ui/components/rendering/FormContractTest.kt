package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.ui.chat.appendFormDraft
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 经实际页计划、活动块和原树验证 §9.11/12 的本地子集。设备点击仍须另验。 */
class FormContractTest {
    private class Page(raw: String, val live: MessageScope = MessageScope()) {
        val segments = FoldParser.parse(raw, "m:1")
        val first = segments.first()
        val block = first.jsx as JsxBlock.Parsed
        val page = componentPlanState(segments, live)
        val snapshot get() = page.value.scope!!
        val plan get() = page.value.plans.getValue(block) as JsxPlan.Ready
        val root get() = plan.roots.single() as Element
        val fields get() = root.children.filterIsInstance<Element>()
        val text get() = textContent(((page.value.plans.values.last() as JsxPlan.Ready).roots.single() as Element).children)
        val drafts = mutableListOf<Map<String, Any?>>()
        var input = ""
        val events = BlockEvents(live, block, page, plan, {
            drafts.add(it)
            input = appendFormDraft(input, it)
        }, first.rawText, first.blockSeed)
        init { events.attach() }
        fun key(index: Int = 0) = controlKey(first.rawText, first.blockSeed, emptyList(), fields[index].original)
        fun refresh() = events.update(plan, snapshot.revision, aliases = snapshot.aliases)
        fun fill(button: Element, owner: Element = root) = events.fillDraft(owner, button, events.revision)
        fun project() = projectForm(first.rawText, first.blockSeed, root, live, events.aliases, events::keyAllowed)
    }

    @Test fun onlyUnambiguousAndIdleSubmitButtonsCanOfferLocalDrafts() {
        fun allowed(attrs: String) = offersDraftAction(Page("<button $attrs/>").root.original)
        assertTrue(allowed("submit loading='false' disabled='false'"))
        assertTrue(allowed("submit='true' onClick={neverCall()}"))
        for (attrs in listOf("submit loading", "submit loading='maybe'", "submit loading={false}",
            "submit submit='false'", "submit disabled='false' disabled", "submit unknownCallback={run()}",
            "submit loading='false' loading", "onClick={go()}", "submit={true}")) assertFalse(attrs, allowed(attrs))
    }

    @Test fun explicitFalseWinsAndRequiredFollowsTheCurrentCheckboxNotItsPayload() {
        for (initial in listOf("'false'", "{false}")) {
            val p = Page("<form><checkbox id='ok' checked=$initial defaultChecked required value='yes' onChange={run()}/>" +
                "<button submit/></form>\n<text>{ok ? '已勾选' : '待确认'}</text>")
            assertEquals(false, p.snapshot.get("ok"))
            assertEquals("待确认", p.text)
            assertTrue(p.project() is FormProjection.Blocked)
            assertTrue(p.live.writtenKeys().isEmpty())
            p.events.choose(p.key(), true, p.events.revision)
            p.refresh()
            assertEquals("已勾选", p.text)
            assertEquals(mapOf("ok" to true), (p.project() as FormProjection.Ready).values)
        }
    }

    @Test fun explicitEmptyAndWhitespaceTextDoNotReactivateDefaults() {
        val p = Page("<form><input id='q' value='' defaultValue='旧'/><textarea id='n' value='  笔记  '/></form>")
        assertEquals("", p.snapshot.get("q"))
        assertEquals("  笔记  ", p.snapshot.get("n"))
        assertEquals(mapOf("q" to "", "n" to "  笔记  "), (p.project() as FormProjection.Ready).values)
    }

    @Test fun malformedDeclarationsCannotLeakAliasesOrPartOfADraft() {
        for (bad in listOf("input disabled='false' disabled", "textarea id='x'", "checkbox checked={unknown}",
            "checkbox defaultChecked='yes'", "input value={unknown} defaultValue='旧'", "slider min='0' min='3'",
            "input inputType='text' inputType='password'", "input name={unknown}", "input onInvented={run()}")) {
            val p = Page("<form><${bad.substringBefore(' ')} id='q' ${bad.substringAfter(' ')}/><input name='kept'/></form>")
            assertFalse(bad, p.snapshot.has("q"))
            assertFalse(bad, p.events.keyAllowed(p.key()))
            assertTrue(bad, p.project() is FormProjection.Blocked)
        }
    }

    @Test fun malformedFormsAndNestedLeafContentsCannotProducePartialDrafts() {
        for (raw in listOf("<form onSubmit={a} onSubmit={b}><input/></form>", "<form action='post'><input/></form>",
            "<form><input><input id='secret'/></input><textarea/></form>",
            "<form><checkbox><button submit/></checkbox><input/></form>")) {
            assertTrue(raw, Page(raw).project() is FormProjection.Blocked)
        }
    }

    @Test fun typedEventsRejectWrongRoutesAndNonFiniteWrites() {
        val p = Page("<form><checkbox/><input/><textarea/><slider max='10' step='2'/></form>")
        p.events.edit(p.key(), true)
        p.events.choose(p.key(), "true")
        for (i in 1..2) {
            p.events.choose(p.key(i), "不可离散写")
            p.events.edit(p.key(i), false)
        }
        p.events.choose(p.key(3), 4.0)
        for (bad in listOf(null, false, "0", Double.NaN, Double.POSITIVE_INFINITY)) p.events.edit(p.key(3), bad)
        assertTrue(p.live.writtenKeys().isEmpty())
        p.events.edit(p.key(3), 3.1)
        assertEquals(4.0, p.live.peek(p.key(3)))
    }

    @Test fun historicalSliderAndContinuousWritesUseOneDisplayedValue() {
        val p = Page("<form><slider id='s' max='10' step='2'/></form>\n<text>{s}</text>")
        p.live.set(p.key(), 19.0)
        p.refresh()
        assertEquals("10", p.text)
        assertEquals(10.0, (p.project() as FormProjection.Ready).values["s"])
        p.events.edit(p.key(), 3.1)
        p.refresh()
        assertEquals("4", p.text)
        assertEquals(4.0, (p.project() as FormProjection.Ready).values["s"])
    }

    @Test fun foreignHistoryIsNotAnExpressionOrDraftValue() {
        for ((tag, foreign) in listOf("input" to true, "textarea" to 42.0, "checkbox" to "yes", "slider" to "55")) {
            val p = Page("<form><$tag id='q'/><input name='kept'/></form>\n<text>{q}</text>")
            p.live.set(p.key(), foreign)
            p.refresh()
            assertFalse(tag, p.snapshot.has("q"))
            assertNull(tag, p.snapshot.get("q"))
            assertEquals(tag, "{q}", p.text)
            assertTrue(tag, p.project() is FormProjection.Blocked)
        }
    }

    @Test fun aWrittenNullDoesNotReinstateARadioDefaultOrEnterAnOptionalDraft() {
        val p = Page("<form><radio-group id='r' value='a'><radio value='a'/></radio-group><button submit/></form>")
        assertEquals("a", p.snapshot.get("r"))
        p.live.set(p.key(), null)
        p.refresh()
        assertFalse(p.snapshot.has("r"))
        assertTrue(p.project() is FormProjection.Blocked)
        p.fill(p.fields.last())
        assertTrue(p.drafts.isEmpty())
    }

    @Test fun onlyCurrentFormButtonPairsMayFillAndNestedFormsDoNotBorrowEachOther() {
        val p = Page("<form><input name='a' value='外'/><form><input name='b' value='内'/><button submit/></form>" +
            "<card><col><row><button submit/></row></col></card></form>")
        val nested = p.fields[1]
        val inner = nested.children.last() as Element
        fun Element.only() = children.single() as Element
        val outer = p.fields.last().only().only().only()
        p.fill(outer, nested)
        p.fill(inner, p.root)
        assertTrue(p.drafts.isEmpty())
        p.fill(inner, nested)
        p.fill(outer)
        assertEquals(listOf(mapOf("b" to "内"), mapOf("a" to "外")), p.drafts)
    }

    @Test fun hiddenOrIneligibleActionsDoNotInheritAnOtherwiseValidForm() {
        for (wrapper in listOf("box", "text", "list", "pressable", "badge")) {
            val p = Page("<form><input id='q'/><$wrapper><button submit/></$wrapper><button submit/></form>")
            val hidden = p.fields[1].children.single() as Element
            assertTrue(p.project() is FormProjection.Ready)
            assertFalse(p.events.ownsDraftAction(p.root, hidden))
            p.fill(hidden)
            assertTrue(p.drafts.isEmpty())
            p.fill(p.fields.last())
            assertEquals(1, p.drafts.size)
        }
        val p = Page("<form><input/><button submit loading/><button submit disabled/><button submit submit/>" +
            "<button onClick={go()}/><button submit><text>去支付</text></button></form>")
        for (button in p.fields.drop(1)) p.fill(button)
        assertTrue(p.drafts.isEmpty())
    }

    @Test fun pageRepublishedAtSameRevisionRejectsBothStalePressAndMixedInstances() {
        val p = Page("<form><input id='q' value='现值'/><button submit/></form>")
        val state = mutableStateOf(p.page.value)
        val events = BlockEvents(p.live, p.block, state, p.plan, { p.drafts.add(it) }, p.first.rawText, p.first.blockSeed)
        events.attach()
        state.value = expandComponentPage(p.segments, p.live.snapshot())
        val next = state.value.plans.getValue(p.block) as JsxPlan.Ready
        val form = next.roots.single() as Element
        val button = form.children.last() as Element
        events.fillDraft(p.root, p.fields.last(), 0)
        events.update(next, 0, aliases = state.value.scope!!.aliases)
        events.fillDraft(p.root, p.fields.last(), 0)
        events.fillDraft(form, p.fields.last(), 0)
        events.fillDraft(p.root, button, 0)
        assertTrue(p.drafts.isEmpty())
        events.fillDraft(form, button, 0)
        assertEquals(listOf(mapOf("q" to "现值")), p.drafts)
    }

    @Test fun modelCallbacksAreInertAndEachExplicitPressAppendsExactlyOnce() {
        val p = Page("<form onSubmit={send()}><input id='q' value='原值' onChange={call()}/>" +
            "<button label='已发送' submit onClick={run()}/></form>")
        p.input = "原有草稿  "
        p.events.edit(p.key(), "新值")
        p.refresh()
        assertEquals("原有草稿  ", p.input)
        p.fill(p.fields.last())
        p.fill(p.fields.last())
        assertEquals("原有草稿  " + "\n\n【表单提交】\n- q: 新值".repeat(2), p.input)
        p.events.dispose()
        p.fill(p.fields.last())
        assertEquals(2, p.drafts.size)
        assertEquals("  \n\n【表单提交】\n- q: x", appendFormDraft("  ", mapOf("q" to "x")))
        assertEquals("原值", appendFormDraft("原值", emptyMap()))
    }

    @Test fun publishedTripSampleSupportsAllFourScalarFieldsWithoutSendingOrReplaying() {
        val p = Page(RenderSamples.tripForm)
        assertEquals("待命名 · 2 人 · 待确认", p.text)
        p.fill(p.fields[5])
        assertTrue(p.input.isEmpty())
        p.events.edit(p.key(0), "海边")
        p.events.edit(p.key(1), "第一行\n第二行")
        p.events.edit(p.key(3), 4.0)
        p.refresh()
        p.events.choose(p.key(4), true)
        p.refresh()
        assertEquals("海边 · 4 人 · 已确认", p.text)
        p.fill(p.fields[6])
        p.fill(p.fields[7])
        assertTrue(p.input.isEmpty())
        p.fill(p.fields[5])
        assertEquals("【表单提交】\n- trip: 海边\n- notes: 第一行\n第二行\n- people: 4\n- ok: 已勾选", p.input)
        p.events.choose(p.key(4), false)
        p.refresh()
        p.fill(p.fields[5])
        assertEquals(1, p.drafts.size)
    }
}
