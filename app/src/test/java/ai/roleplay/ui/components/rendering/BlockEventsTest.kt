package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 驱动真实计划、作用域与表单投影；手动模拟组合挂载和撤销，不等同于设备事件分发测试。 */
class BlockEventsTest {
    private val form = "<form><input id='q' value='原值'/><button submit/></form>"
    private val sent = mutableListOf<Map<String, Any?>>()

    private inner class Display(
        val scope: MessageScope? = MessageScope(),
        source: String = form,
        seed: String = "message:version",
        submit: ((Map<String, Any?>) -> Unit)? = { sent.add(it) },
    ) {
        val segments = FoldParser.parse(source, seed)
        val last = segments.last { it.jsx is JsxBlock.Parsed }
        val block = last.jsx as JsxBlock.Parsed
        val page = componentPlanState(segments, scope)
        val displayed = page.value.plans.getValue(block) as JsxPlan.Ready
        val events = BlockEvents(scope, block, page, displayed, submit, last.rawText, last.blockSeed)
        val root get() = displayed.roots.single() as ExpandedNode.Element
        val fieldKey get() = controlKey(last.rawText, last.blockSeed, emptyList(),
            (root.children.first() as ExpandedNode.Element).original)
        fun fill(revision: Long = events.revision, form: ExpandedNode.Element = root) =
            events.fillDraft(form, form.children.last() as ExpandedNode.Element, revision)
    }

    @Test fun abandonedCompositionCannotMutateOrSubmit() {
        val d = Display()
        d.events.edit(d.fieldKey, "输入")
        d.events.choose("flag", true)
        d.fill()
        assertTrue(d.scope!!.writtenKeys().isEmpty())
        assertTrue(sent.isEmpty())
    }

    @Test fun currentFrameSupportsConsecutiveInputAndRechecksFormOnClick() {
        val d = Display()
        d.events.attach()
        d.events.edit(d.fieldKey, "今")
        d.events.edit(d.fieldKey, "今天")
        d.events.edit(d.fieldKey, "今天好")
        d.fill()
        assertEquals(listOf(mapOf("q" to "今天好")), sent)
    }

    @Test fun sameVersionAndContentReenteredDoNotReviveOldCallbacks() {
        val scope = MessageScope()
        val old = Display(scope)
        old.events.attach()
        old.events.edit(old.fieldKey, "保留")
        old.events.dispose()
        val returned = Display(scope)
        returned.events.attach()
        old.events.choose("flag", true)
        old.events.edit(old.fieldKey, "过期")
        old.fill()
        returned.fill()
        assertNull(scope.peek("flag"))
        assertEquals(listOf(mapOf("q" to "保留")), sent)
    }

    @Test fun contentReplacementAtSameBlockAnchorRevokesPriorSubmission() {
        val scope = MessageScope()
        val first = Display(scope)
        first.events.attach()
        first.events.dispose()
        val latest = Display(scope, source = "$form\n后续正文")
        latest.events.attach()
        assertEquals(first.fieldKey, latest.fieldKey)
        first.fill()
        latest.fill()
        assertEquals(listOf(mapOf("q" to "原值")), sent)
    }

    @Test fun versionSwapCannotUpdateEitherScopeWithOldCallbacks() {
        val first = Display(seed = "m:a")
        first.events.attach()
        first.events.dispose()
        val other = Display(seed = "m:b")
        other.events.attach()
        first.events.edit(first.fieldKey, "错误版本")
        first.events.choose("flag", false)
        first.fill()
        assertTrue(first.scope!!.writtenKeys().isEmpty())
        assertTrue(other.scope!!.writtenKeys().isEmpty())
        assertTrue(sent.isEmpty())
        other.fill()
        assertEquals(1, sent.size)
    }

    @Test fun noScopeAndUnclosedBlocksRejectEvenDirectEvents() {
        for (d in listOf(Display(scope = null), Display(source = "<card><input id='q'/>"))) {
            d.events.attach()
            assertFalse(d.events.editable)
            assertFalse(d.events.offersDraft)
            d.events.edit("key", "改变")
            d.events.choose("flag", true)
            d.fill()
            assertTrue(d.scope?.writtenKeys().isNullOrEmpty())
        }
    }

    @Test fun noSubmitHandlerStillAllowsLocalChanges() {
        val d = Display(submit = null)
        d.events.attach()
        d.events.choose(d.fieldKey, "选择")
        assertNull("文本输入只接受连续编辑", d.scope!!.peek(d.fieldKey))
        d.events.edit(d.fieldKey, "本地")
        d.fill()
        assertEquals("本地", d.scope.peek(d.fieldKey))
        assertEquals(setOf(d.fieldKey), d.scope.writtenKeys())
        assertTrue(sent.isEmpty())
    }

    @Test fun changedBranchBlocksPriorChoiceAndSubmitEvenBeforeDisposal() {
        val scope = MessageScope()
        val source = "<text>{flag}</text>\n<form><checkbox id='flag'/><button submit/></form>"
        val d = Display(scope, source)
        d.events.attach()
        d.events.choose(d.fieldKey, true)
        assertEquals(true, scope.peek(d.fieldKey))
        d.events.choose(d.fieldKey, false)
        d.fill()
        assertTrue(sent.isEmpty())
        assertEquals(true, scope.peek(d.fieldKey))
        d.events.dispose()
        val next = Display(scope, source)
        next.events.attach()
        next.fill()
        assertEquals(1, sent.size)
    }

    @Test fun originalTemplateStillBlocksConditionalFormWhenConditionIsTrue() {
        val d = Display(source = "<form>{#if true}<input id='q'/>{/if}<button submit/></form>")
        d.events.attach()
        d.fill()
        assertTrue(sent.isEmpty())
    }

    @Test fun callbacksFromAnOlderEditGenerationCannotWriteOrSubmit() {
        val d = Display()
        d.events.attach()
        val oldRevision = d.events.revision
        d.scope!!.set("generation", oldRevision + 1)
        val newRevision = d.scope.snapshot().revision
        d.events.update(d.displayed, newRevision)

        d.events.edit(d.fieldKey, "旧代", oldRevision)
        assertNull("旧代 IME 回调不得写入", d.scope!!.peek(d.fieldKey))
        d.fill(oldRevision)
        assertTrue(sent.isEmpty())

        val currentRevision = d.events.revision
        d.events.edit(d.fieldKey, "当前代", currentRevision)
        d.fill(currentRevision)
        assertEquals("当前代", d.scope.peek(d.fieldKey))
        assertEquals(listOf(mapOf("q" to "当前代")), sent)
    }

    @Test fun pendingPlanKeepsContinuousInputButRejectsDiscreteActions() {
        val d = Display()
        d.events.attach()
        val oldRevision = d.events.revision
        d.scope!!.set("generation", oldRevision + 1)
        val newRevision = d.scope.snapshot().revision
        d.events.update(d.displayed, newRevision, readyForRevision = false)

        d.events.edit(d.fieldKey, "输入", newRevision)
        assertEquals("输入", d.scope.peek(d.fieldKey))
        d.events.choose("flag", true, newRevision)
        assertNull("后台展开期间离散点击不得写入", d.scope.peek("flag"))
        d.fill(newRevision)
        assertTrue(sent.isEmpty())

        val ready = d.page.value.plans.getValue(d.block) as JsxPlan.Ready
        d.events.update(ready, d.scope.snapshot().revision, readyForRevision = true)
        d.fill(form = ready.roots.single() as ExpandedNode.Element)
        assertEquals(listOf(mapOf("q" to "输入")), sent)
    }
}
