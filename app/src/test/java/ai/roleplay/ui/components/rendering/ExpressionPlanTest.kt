package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.ExprEvalScope
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.RenderPart
import ai.roleplay.domain.rendering.expandJsx
import ai.roleplay.ui.settings.RenderSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 从 FoldParser 真正接入展开、选项和表单，不能以独立求值器绿测代替。 */
class ExpressionPlanTest {
    private fun parse(source: String) = FoldParser.parse(source, "m:v9")
    private fun plans(source: String, env: ExprEvalScope = MessageScope()): List<JsxPlan> {
        val blocks = parse(source).map { it.jsx as JsxBlock.Parsed }
        val plans = expandJsx(blocks, env)
        return blocks.map(plans::getValue)
    }

    private fun JsxPlan.root() = (this as JsxPlan.Ready).roots.single() as Element
    private fun JsxPlan.reason() = (this as JsxPlan.Literal).reason
    private val chain = List(500) { "1" }.joinToString("+") // 节点 + 运算符恰好 1,000 步

    @Test fun rawLimitAppliesBeforeAnyDirectiveWhitespaceTrimming() {
        val padding = " ".repeat(8192)
        for (expr in listOf("{${padding}1}", "{#if ${padding}true}<input/>{/if}", "{#each ${padding}[] as v}{/each}")) {
            val source = "<form>$expr<button submit/></form>"
            val segment = parse(source).single()
            assertTrue((segment.jsx as JsxBlock.Literal).reason.contains("原文"))
            assertEquals(source, SourcePages(segment.rawText).wholeForCopy)
        }
    }

    @Test fun tokenLimitDistinguishesSyntaxFallbackFromWholeBlockBudgetFailure() {
        val tooMany = "1+".repeat(512) + "1"
        assertTrue(plans("<form><input/>{$tooMany}<button submit/></form>").single().reason().contains("词元"))
        assertTrue(plans("<segmented-control options={$tooMany}/>").single().reason().contains("词元"))
        assertTrue(parse("<card>{#if $tooMany}x{/if}</card>").single().jsx is JsxBlock.Literal)
        assertTrue(parse("<card>{#each $tooMany as v}x{/each}</card>").single().jsx is JsxBlock.Literal)
        assertEquals("{1+}{missing}", textContent(plans("<badge>{1+}{missing}</badge>").single().root().children))
    }

    @Test fun conditionsAcceptAnObjectEndingWithABraceAndTreatZeroAsFalse() {
        val source = "<text>{#if {v:1}}ok{/if}{#if x}yes{:else}no{/if}</text>"
        val env = MessageScope().apply { set("x", 0) }
        assertEquals("okno", textContent(plans(source, env).single().root().children))
    }

    @Test fun oneSharedBudgetCoversIfEachInlineAndOptionsAcrossBlocks() {
        val trap = object : ExprEvalScope {
            override fun has(name: String): Boolean = throw AssertionError("预算耗尽仍访问变量")
            override fun get(name: String): Any = throw AssertionError("预算耗尽仍读取变量")
        }
        val first = "<text>" + "{$chain}".repeat(10) + "</text>"
        val rest = listOf(
            "<card>{#if v}a{/if}</card>", "<card>{#each v as x}{x}{/each}</card>",
            "<text>{v}</text>", "<segmented-control options={v}/>", "<badge>ok</badge>",
        )
        val all = plans((listOf(first) + rest).joinToString("\n"), trap)
        assertEquals("500".repeat(10), textContent(all.first().root().children))
        assertTrue(all.subList(1, 5).all { it.reason().contains("步骤") })
        assertEquals("ok", textContent(all.last().root().children))
        assertTrue(plans("<text>{1}</text>").single() is JsxPlan.Ready)
    }

    @Test fun oneRepeatedTemplateSpendsFuelEvenWithoutOutputButNotInSkippedBranches() {
        val env = MessageScope().apply { set("xs", List(10) { it }) }
        val body = "{#each xs as x}{#if $chain}{/if}{/each}"
        assertTrue(plans("<card>$body</card>", env).single().reason().contains("步骤"))
        val safe = "<text>{#if false}$body{:else}ok{/if}</text>"
        assertEquals("ok", textContent(plans(safe, env).single().root().children))
    }

    @Test fun failuresDoNotRefundFuelAndPlansDoNotCacheScopeValues() {
        val failure = "<card>" + "{$chain}".repeat(9) + "{#if unknown}bad{/if}</card>"
        val plan = plans("$failure\n<text>{$chain}</text>")
        assertTrue(plan.first().reason().contains("条件"))
        assertTrue(plan.last().reason().contains("步骤"))
        val body = "<text>{#each [2,4,6] as n}{n+1}{/each}</text>"
        assertEquals("357", textContent(plans(body).single().root().children))
    }

    @Test fun repeatedReadsChargeStringWorkEvenWhenOnlyBooleansAreEmitted() {
        val env = MessageScope().apply { set("v", "x".repeat(65536)) }
        val one = "<text>{v=='x'}</text>"
        val results = plans(List(8) { one }.joinToString("\n"), env)
        assertTrue(results.take(7).all { it is JsxPlan.Ready })
        assertTrue(results.last().reason().contains("文字处理量"))
    }

    @Test fun staticAndDynamicOptionsCannotReadOrScanOverBudgetValues() {
        val items = object : AbstractList<Any>() {
            override val size = Int.MAX_VALUE
            override fun get(index: Int): Any = throw AssertionError("先查大小")
        }
        val env = MessageScope().apply { set("opts", items) }
        val source = "<segmented-control options={opts}/>"
        assertTrue(plans(source, env).single().reason().contains("选项"))
        val spaced = "<segmented-control options=\"${" ".repeat(8192)}[]\"/>"
        assertTrue(plans(spaced).single().reason().contains("原文"))
        for (field in listOf("value", "label")) {
            env.set("opts", listOf(mapOf("value" to "a", field to " ".repeat(65537))))
            assertTrue(plans(source, env).single().reason().contains("文字"))
        }
    }

    @Test fun aHundredLabelValuePairsRemainSelectable() {
        val options = List(100) { "{label:'选项$it',value:$it}" }.joinToString(",", "[", "]")
        val source = "<form><segmented-control label='pick' options={$options} value='99'/><button submit/></form>"
        val scope = MessageScope()
        val form = plans(source, scope).single().root()
        val entries = (form.children.first() as Element).options!!
        assertEquals(100, entries.size)
        assertEquals("选项99" to 99.0, entries.last())
        assertEquals(mapOf("pick" to 99.0), (projectForm(source, "s", form, scope) as FormProjection.Ready).values)
    }

    @Test fun oversizeArrayTemplatesNeverResolveTheirElements() {
        val trap = object : ExprEvalScope {
            override fun has(name: String): Boolean = throw AssertionError("集合已超限")
            override fun get(name: String): Any = throw AssertionError("集合已超限")
        }
        val source = List(101) { "missing" }.joinToString(",", "[", "]")
        assertTrue(plans("<card>{#each $source as x}{x}{/each}</card>", trap).single().reason().contains("单次"))
        assertTrue(plans("<segmented-control options={$source}/>", trap).single().reason().contains("选项"))
    }

    @Test fun formRecheckRejectsChangedOptionDataAndInvalidatesStaleActions() {
        val source = "<form><input name='first' value='x'/><segmented-control label='pick' options={opts} value='a'/><button submit/></form>"
        val env = MessageScope().apply { set("opts", listOf("a", "b")) }
        val segments = parse(source)
        val plans = componentPlans(segments, env)
        val block = segments.single().jsx as JsxBlock.Parsed
        val ready = plans.value.getValue(block) as JsxPlan.Ready
        fun recheck() = projectForm(source, segments.single().blockSeed, ready.root(), env)
        assertEquals("a", (recheck() as FormProjection.Ready).values["pick"])
        var clicks = 0
        val old = guardDraft(plans, block, ready) { clicks++ }
        env.set("opts", List(101) { it })
        assertTrue(recheck() is FormProjection.Blocked)
        assertTrue(plans.value.getValue(block).reason().contains("选项"))
        old(emptyMap())
        env.set("opts", listOf("a"))
        assertTrue(recheck() is FormProjection.Ready)
        old(emptyMap())
        assertEquals(0, clicks)
    }

    @Test fun formDoesNotResetFuelForEachField() {
        val source = buildString {
            append("<form>")
            repeat(10) { append("<segmented-control label='q$it' options={[$chain]} value='500'/>") }
            append("<button submit/></form>")
        }
        val block = parse(source).single().jsx as JsxBlock.Parsed
        val root = (block.roots.single() as RenderPart.Nodes).nodes.single()
        val form = (root as ContentNode.Component).node
        assertTrue(collectFormValues(source, "test", -1, form, MessageScope()) is FormProjection.Blocked)
        assertTrue(plans(source).single().reason().contains("步骤"))
    }

    @Test fun realSamplePreservesEntireSourceAndStaticNeighborWhenIntermediateConcatFails() {
        val source = RenderSamples.samples.single { it.first == "组件 · 表达式预算与短路" }.second
        val segments = parse(source)
        val (first, failed, after) = componentPlans(segments, null).value.values.toList()
        assertEquals("5050 · 正常", textContent(first.root().children))
        assertTrue(failed.reason().contains("拼接"))
        assertEquals(source.lines()[1], SourcePages(segments[1].rawText).wholeForCopy)
        assertEquals("后续组件正常显示", textContent(after.root().children))
    }
}
