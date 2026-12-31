package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DateFieldTest {
    private fun utc(day: String) = Instant.parse("${day}T00:00:00Z").toEpochMilli()
    private fun date(attrs: String = "") = "<date-picker id='day' $attrs/>"
    private fun form(content: String) = "<form>$content<button submit/></form>\n<text>{day}</text>"

    private class Display(source: String, val live: MessageScope = MessageScope()) {
        private val segments = FoldParser.parse(source, "m:1")
        private val first = segments.first()
        private val block = first.jsx as JsxBlock.Parsed
        private val page = componentPlanState(segments, live)
        val view get() = page.value.scope!!
        val plan get() = page.value.plans.getValue(block) as JsxPlan.Ready
        private val root get() = plan.roots.single() as Element
        val field get() = root.children.filterIsInstance<Element>().first()
        val key get() = controlKey(first.rawText, first.blockSeed, field.eachPath, field.original)
        val drafts = mutableListOf<Map<String, Any?>>()
        val events = BlockEvents(live, block, page, plan, { drafts.add(it) }, first.rawText, first.blockSeed)
        init { events.attach() }
        val text get() = textContent(((page.value.plans.values.last() as JsxPlan.Ready).roots.single() as Element).children)
        fun refresh() = events.update(plan, view.revision, aliases = view.aliases)
        fun open() = events.openDate(key, field, events.revision)
        fun project() = projectForm(first.rawText, first.blockSeed, root, live, events.aliases, events::keyAllowed)
        fun fill() = events.fillDraft(root, root.children.last() as Element, events.revision)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun checkMaterialDefaultYearRangeAgainstResolvedDependency() {
        assertEquals(1900..2100, DatePickerDefaults.YearRange)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun actualPickerStateShowsOnlyValidMonthAnchorAndKeepsTentativeSelectionLocal() {
        val d = Display(form(date("min='2028-02-29' max='2028-02-29'")))
        val dates = d.field.original.dateDomain!!
        fun open() = dates.calendarState(dates.current(d.live, d.key), LocalDate.of(2030, 1, 1), Locale.CHINA)
        val picker = open()
        assertNull(picker.selectedDateMillis)
        assertEquals(utc("2028-02-01"), picker.displayedMonthMillis)
        assertEquals(2028..2028, picker.yearRange)
        assertFalse(picker.selectableDates.isSelectableYear(2027))
        assertTrue(picker.selectableDates.isSelectableYear(2028))
        assertFalse(picker.selectableDates.isSelectableDate(utc("2028-02-28")))
        assertTrue(picker.selectableDates.isSelectableDate(utc("2028-02-29")))
        assertFalse(picker.selectableDates.isSelectableDate(utc("2028-03-01")))
        picker.selectedDateMillis = utc("2028-02-29")
        assertTrue(d.live.writtenKeys().isEmpty())
        assertNull(open().selectedDateMillis)
        d.events.confirmDate(d.open()!!, picker.selectedDateMillis!!)
        d.refresh()
        assertEquals(utc("2028-02-29"), open().selectedDateMillis)
    }

    @Test fun leapDayAtBothInclusiveBoundsPublishesOnlyItsCanonicalValue() {
        val d = Display(form(date("min='2000-02-29' max='2000-02-29' value='2000-02-29' defaultValue='2000-03-01' required")))
        assertEquals("2000-02-29", d.view.get("day"))
        assertEquals("2000-02-29", d.text)
        d.fill()
        assertEquals(mapOf("day" to "2000-02-29"), d.drafts.single())
        assertTrue(d.live.writtenKeys().isEmpty())
    }

    @Test fun invalidInitialDoesNotFallBackOrAllowPartialDraft() {
        for (value in listOf("'1900-02-29'", "'2027-02-29'", "'2024-04-31'", "'2024-13-01'", "'2024-01-00'",
            "'2024-2-09'", "' 2024-02-09'", "'2024-02-09Z'", "'２０２４-０２-０９'", "'1899-12-31'", "'2101-01-01'",
            "''", "{null}", "{day}", "{'2024-02-09'}")) {
            val d = Display(form(date("value=$value defaultValue='2000-02-29'") + "<input id='other' value='ok'/>"))
            assertFalse(value, d.view.has("day"))
            assertNull(value, d.view.get("day"))
            assertTrue(value, d.project() is FormProjection.Blocked)
            d.fill()
            assertTrue(value, d.drafts.isEmpty())
        }
    }

    @Test fun malformedOrReversedRangeAndNestedContentDropEntireBlockOnly() {
        for (bad in listOf(date("min='2024-03-01' max='2024-02-29'"), date("min='2023-02-29'"), date("max={other}"),
            date("min"), date("max='2101-01-01'"), date("name='bad'"), date("max='2000-01-01' max='2002-01-01'"),
            "<date-picker id='day'><input id='hidden'/></date-picker>", "<date-picker id={name}/>")) {
            val segments = FoldParser.parse(form(bad + "<input id='other'/>"), "m:1")
            val page = expandComponentPage(segments, MessageScope().snapshot())
            assertTrue(bad, page.plans.values.first() is JsxPlan.Literal)
            assertTrue(bad, page.plans.values.last() is JsxPlan.Ready)
            assertTrue(bad, page.scope!!.aliases.isEmpty())
        }
    }

    @Test fun cancelAndStaleDialogsNeverWriteEvenAfterSameRevisionReopen() {
        val d = Display(form(date("clearable value='2028-02-29'")))
        val old = d.open()!!
        assertNull(d.open())
        d.events.dismissDate(old)
        assertTrue(d.live.writtenKeys().isEmpty())
        val current = d.open()!!
        d.events.confirmDate(old, utc("2028-02-28"))
        d.events.clearDate(old)
        d.events.dismissDate(old)
        assertEquals(0L, d.live.revision)
        d.events.confirmDate(current, utc("2028-03-01"))
        d.events.clearDate(current)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.refresh()
        assertEquals(1L, d.live.revision)
        assertEquals("2028-03-01", d.text)
        d.fill()
        assertEquals(mapOf("day" to "2028-03-01"), d.drafts.single())
    }

    @Test fun invalidAndOutOfRangeEventsCannotBypassCalendarOrClearPermission() {
        for (flag in listOf("", "clearable='false'", "clearable='maybe'", "clearable={true}")) {
            val d = Display(form(date("$flag value='2028-02-28' min='2028-02-28' max='2028-03-01'")))
            assertNull(d.events.openDate(d.key, d.field, 4L))
            val dialog = d.open()!!
            d.events.edit(d.key, "2028-02-29")
            d.events.choose(d.key, "2028-02-29")
            d.events.choose(d.key, null)
            d.events.clearDate(dialog)
            for (bad in listOf(utc("2028-02-27"), utc("2028-03-02"), utc("2028-02-29") + 1, Long.MAX_VALUE)) {
                d.events.confirmDate(dialog, bad)
            }
            assertTrue(d.live.writtenKeys().isEmpty())
            d.events.confirmDate(dialog, utc("2028-03-01"))
            assertEquals("2028-03-01", d.live.peek(d.key))
        }
    }

    @Test fun unsetAndExplicitlyClearedStatesHaveDifferentExpressionsButSameOptionalDraft() {
        val empty = Display(form(date("clearable")))
        assertFalse(empty.view.has("day"))
        assertEquals("{day}", empty.text)
        empty.events.clearDate(empty.open()!!)
        assertTrue(empty.live.writtenKeys().isEmpty())
        empty.fill()
        val d = Display(form(date("clearable defaultValue='2000-01-01'")))
        d.events.clearDate(d.open()!!)
        d.refresh()
        assertTrue(d.live.has(d.key))
        assertTrue(d.view.has("day"))
        assertNull(d.view.get("day"))
        assertEquals("null", d.text)
        d.events.clearDate(d.open()!!)
        assertEquals(1L, d.live.revision)
        d.fill()
        assertEquals(mapOf("day" to null), d.drafts.single())
        assertEquals(empty.drafts, d.drafts)
    }

    @Test fun clearedRequiredDateBlocksUntilExplicitReentry() {
        val d = Display(form(date("clearable required value='2028-02-29'") + "<input id='other' value='ok'/>"))
        d.events.clearDate(d.open()!!)
        d.refresh()
        d.fill()
        assertTrue(d.project() is FormProjection.Blocked)
        assertTrue(d.drafts.isEmpty())
        d.events.confirmDate(d.open()!!, utc("2028-02-29"))
        d.refresh()
        d.fill()
        assertEquals(mapOf("day" to "2028-02-29", "other" to "ok"), d.drafts.single())
    }

    @Test fun sameAnchorNarrowerRangeAndRevokedClearRejectOldHistory() {
        fun source(max: String, clear: Boolean) = form(date("max='$max' clearable='$clear' value='2028-02-28'"))
        val old = Display(source("2028-03-01", true))
        old.events.confirmDate(old.open()!!, utc("2028-03-01"))
        old.events.dispose()
        val d = Display(source("2028-02-29", true), old.live)
        assertEquals(old.key, d.key)
        assertFalse(d.view.has("day"))
        assertEquals("{day}", d.text)
        assertTrue(d.project() is FormProjection.Blocked)
        d.events.clearDate(d.open()!!)
        d.events.dispose()
        val revoked = Display(source("2028-02-29", false), d.live)
        assertEquals(d.key, revoked.key)
        assertFalse(revoked.view.has("day"))
        assertTrue(revoked.project() is FormProjection.Blocked)
        revoked.events.confirmDate(revoked.open()!!, utc("2028-02-29"))
        revoked.refresh()
        assertEquals("2028-02-29", revoked.text)
    }

    @Test fun hiddenDisabledAmbiguousAndRepeatedFieldsCannotOpenOrPartiallySubmit() {
        val disabled = Display(form(date("disabled={false} value='2028-02-29'") + "<input id='other'/>"))
        assertNull(disabled.open())
        assertFalse(disabled.view.has("day"))
        disabled.fill()
        assertEquals(mapOf("other" to ""), disabled.drafts.single())
        val duplicate = Display(form(date()) + "\n<input id='day'/>")
        val loop = Display(form("{#each ['a'] as n}" + date() + "{/each}"))
        for (d in listOf(duplicate, loop)) {
            assertFalse(d.view.has("day"))
            assertNull(d.open())
            assertTrue(d.project() is FormProjection.Blocked)
        }
        val dynamic = Display(form("{#if true}" + date("value='2000-01-01'") + "{/if}"))
        assertEquals("2000-01-01", dynamic.text)
        assertTrue(dynamic.project() is FormProjection.Blocked)
        val anonymous = Display(form("<date-picker/>"))
        anonymous.events.confirmDate(anonymous.open()!!, utc("2000-01-02"))
        anonymous.refresh()
        anonymous.fill()
        assertEquals(mapOf("date-picker#0" to "2000-01-02"), anonymous.drafts.single())
    }

    @Test fun publicationReplacementAndDisposalRevokeEvenBeforeUiCallbacksRun() {
        val first = FoldParser.parse(date("clearable value='2000-01-01'"), "m:1").single()
        val block = first.jsx as JsxBlock.Parsed
        val live = MessageScope()
        fun expand() = expandComponentPage(listOf(first), live.snapshot())
        val a = expand()
        val page = mutableStateOf(a)
        val plan = a.plans.getValue(block) as JsxPlan.Ready
        val field = plan.roots.single() as Element
        val key = a.scope!!.aliases.getValue("day").canonicalKey!!
        val events = BlockEvents(live, block, page, plan, null, first.rawText, first.blockSeed)
        assertNull(events.openDate(key, field, 0L))
        events.attach()
        val old = events.openDate(key, field, 0L)!!
        fun replay(token: BlockEvents.DateDialog) {
            events.confirmDate(token, utc("2000-01-02"))
            events.clearDate(token)
            assertTrue(live.writtenKeys().isEmpty())
        }
        page.value = a.copy(computedRevision = null)
        replay(old)
        events.update(plan, 0L, readyForRevision = false)
        page.value = a
        events.update(plan, 0L)
        replay(old)
        val reopened = events.openDate(key, field, 0L)!!
        val replacement = expand()
        page.value = replacement
        replay(reopened)
        val next = replacement.plans.getValue(block) as JsxPlan.Ready
        events.update(next, 0L, aliases = replacement.scope!!.aliases)
        replay(reopened)
        assertNull(events.openDate(key, field, 0L))
        val last = events.openDate(key, next.roots.single() as Element, 0L)!!
        events.dispose()
        events.attach()
        replay(last)
    }

    @Test fun sameFrameEditsAndSubsequentRevisionsBlockEarlierDialog() {
        val d = Display(form(date("value='2028-02-28' clearable")))
        val old = d.open()!!
        d.live.set("elsewhere", 1.0)
        d.events.confirmDate(old, utc("2000-01-02"))
        d.events.clearDate(old)
        d.fill()
        assertTrue(d.drafts.isEmpty())
        d.refresh()
        d.events.clearDate(old)
        assertEquals(1L, d.live.revision)
        assertEquals("2028-02-28", d.text)
        assertNull(d.events.openDate(d.key, d.field, 0L))
    }

    @Test fun galleryPreviewRequiresSeparateExplicitConfirmationAndFill() {
        val d = Display(RenderSamples.dateForm)
        assertEquals("出发日：2028-02-29", d.text)
        val dialog = d.open()!!
        d.events.confirmDate(dialog, utc("2028-03-01"))
        d.refresh()
        assertEquals("出发日：2028-03-01", d.text)
        assertTrue(d.drafts.isEmpty())
        d.fill()
        d.events.clearDate(d.open()!!)
        d.refresh()
        assertEquals("出发日：未选择", d.text)
        d.fill()
        assertEquals(mapOf("day" to "2028-03-01"), d.drafts.single())
    }

    @Test fun dateExpansionIsChargedForEveryRepeatedTagAndSharesForwardReadBudget() {
        val live = MessageScope().apply { set("rows", List(100) { it }) }
        val repeated = "<card>{#each rows as r}" + date("placeholder='${"x".repeat(680)}'") + "{/each}</card>"
        val loop = "{#each rows as r}{/each}"
        val source = "<card>{day}$loop</card>\n" + "<card>$loop</card>\n".repeat(9) + date("value='2000-01-01'")
        val page = expandComponentPage(FoldParser.parse(source, "m:1"), live.snapshot())
        assertTrue(page.plans.values.all { it is JsxPlan.Ready })
        assertEquals("2000-01-01", page.scope!!.get("day"))
        val heavy = expandComponentPage(FoldParser.parse(repeated, "m:1"), live.snapshot())
        assertTrue(heavy.plans.values.single() is JsxPlan.Literal)
        assertTrue(heavy.scope!!.aliases.isEmpty())
    }
}
