package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ComponentTreeBuilder
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.ui.chat.formatFormSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 表单批 · 最小提交回路纯测试（生产胶水可测——Astra §⑤ 测试①）：
 * collectFormValues（真实 JSX 树遍历）+ formatFormSummary（摘要格式化）。
 * Compose 接线（按钮 enabled/onClick/回填）无 JVM 测试——真机验证列设备清单。
 */
class FormSubmitTest {

    private fun parseRoots(source: String): List<ContentNode> =
        ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier())).roots

    private fun firstForm(source: String): ComponentNode =
        parseRoots(source).filterIsInstance<ContentNode.Component>().first { it.node.tag == "form" }.node

    private fun values(source: String, scope: MessageScope = MessageScope()): Map<String, Any?> =
        (collectFormValues(source, "block", -1, firstForm(source), scope) as FormProjection.Ready).values

    private fun blocked(body: String, instance: Int = -1) {
        val source = "<form><input name=\"first\" defaultValue=\"ok\"/>$body</form>"
        val result = collectFormValues(source, "block", instance, firstForm(source), MessageScope())
        assertTrue("不允许返回部分结果：$body", result is FormProjection.Blocked)
    }

    @Test
    fun collectFormValuesReadsInitials() {
        // 初值收集：input defaultValue / checkbox defaultChecked（无交互→初值兜底）
        val source = """<form><input name="q" defaultValue="hello"/><checkbox name="agree" defaultChecked="true"/></form>"""
        val values = values(source)
        assertEquals("hello", values["q"])
        assertEquals(true, values["agree"])
    }

    @Test
    fun collectFormValuesNamingFallbacks() {
        // 键名回退链：id → name → label → tag#序号
        val source = """<form><input id="uid" defaultValue="a"/><input name="n2" defaultValue="b"/><input label="问题" defaultValue="c"/><textarea defaultValue="d"/></form>"""
        val values = values(source)
        assertEquals("a", values["uid"])
        assertEquals("b", values["n2"])
        assertEquals("c", values["问题"])
        assertTrue("无名 textarea 回退 tag#序号（auto 全局递增）", values.keys.any { it.startsWith("textarea#") })
    }

    @Test
    fun collectFormValuesNoScopeIsBlocked() {
        val source = """<form><input name="q" defaultValue="hello"/></form>"""
        assertTrue(collectFormValues(source, "", -1, firstForm(source), null) is FormProjection.Blocked)
    }

    @Test
    fun collectFormValuesNestedAndSegmented() {
        // 嵌套容器遍历 + segmented 初值（value 属性）。
        // 注意：segmented-control 白名单（A3 9.8）无 name 属性——键名走 label 回退（name 会被校验剔除）。
        val source = """<form><row><col><input name="deep" defaultValue="x"/></col></row><segmented-control label="mode" value="b" options='[{"label":"A","value":"a"},{"label":"B","value":"b"}]'/></form>"""
        val values = values(source)
        assertEquals("x", values["deep"])
        assertEquals("b", values["mode"])
    }

    @Test fun editedValuesUseActualControlKeysAndRequiredFieldsAreRechecked() {
        val source = """<form><input id="q" required/><checkbox name="ok" required/></form>"""
        val form = firstForm(source)
        val fields = form.children.filterIsInstance<ContentNode.Component>()
        val scope = MessageScope()
        fun write(index: Int, value: Any) = scope.set(controlKey(source, "block", -1, fields[index].node), value)
        write(0, "draft")
        assertTrue(collectFormValues(source, "block", -1, form, scope) is FormProjection.Blocked)
        write(1, true)
        assertEquals(mapOf("q" to "draft", "ok" to true), values(source, scope))
        write(0, "  ")
        assertTrue(collectFormValues(source, "block", -1, form, scope) is FormProjection.Blocked)
    }

    @Test fun protectedInputsNeverEnterDraft() {
        blocked("""<input inputType="Password" name="p" defaultValue="example"/>""")
        blocked("""<input mask="***"/>""")
        blocked("""<input inputType={type}/>""")
        blocked("""<input inputType="hidden"/>""")
    }

    @Test fun aliasesCannotExposeProtectedOrRepeatedContainerInputs() {
        val source = """<card><input id="p" inputType="password" value="example"/>
            {#each [1,2] as i}<input id="item" value="x"/>{/each}<input id="normal" value="ok"/></card>"""
        val scope = MessageScope()
        val block = FoldParser.parse(source, "b").single().jsx as JsxBlock.Parsed
        registerControlAliases(source, "b", scope, block)
        assertFalse(scope.has("p"))
        assertFalse(scope.has("item"))
        assertEquals("ok", scope.get("normal"))
    }

    @Test fun submitRequiresAnExplicitLocalActionAndCannotBeDisabled() {
        fun allowed(attrs: String) = offersDraftAction((parseRoots("<button $attrs/>").single() as ContentNode.Component).node)
        assertTrue(allowed("submit"))
        assertTrue(allowed("submit=\"true\" disabled=\"false\""))
        for (attrs in listOf("submit={false}", "submit=\"garbage\"", "submit=\" false \"", "submit disabled={true}", "onClick={run}")) {
            assertFalse(attrs, allowed(attrs))
        }
    }

    @Test fun disabledFieldsAndNestedFormDoNotLeakIntoOuterDraft() {
        val source = """<form><input name="a" value="kept"/><form><input name="inner"/></form>
            <input name="hidden" disabled={true}/><checkbox name="off" disabled/></form>"""
        assertEquals(mapOf("a" to "kept"), values(source))
    }

    @Test fun dynamicAndAmbiguousFormsDoNotCreatePartialDrafts() {
        blocked("""<row>{#if false}<input name="hidden"/>{/if}</row>""")
        blocked("""{#each [1,2] as item}<input name="repeated"/>{/each}""")
        blocked("", instance = 0)
        blocked("""<input name="first"/>""")
        blocked("""<button><input name="invisible"/></button>""")
        blocked("""<textarea invalid/>""")
    }

    @Test fun sliderRangeAndStepAreBoundedAndDisplayEqualsDraft() {
        val source = """<form><slider name="a" max="10" value="12"/><slider name="b" min={0} max={10} step={2} value={3.1}/></form>"""
        assertEquals(mapOf("a" to 10.0, "b" to 4.0), values(source))
        for (bad in listOf("step=\"1e-30\"", "step=\"3\"", "max=\"Infinity\"", "min=\"NaN\"", "min=\"100\"", "max=\"-2\"")) {
            blocked("<slider $bad/>")
        }
    }

    @Test fun segmentedValuesMustBeSelectableAndUnambiguous() {
        blocked("""<segmented-control options={missing} value="none"/>""")
        blocked("""<segmented-control options={['a','b']} value="x"/>""")
        blocked("""<segmented-control options={['a','a']} value="a"/>""")
        val source = """<form><segmented-control label="pick" options={['a','b']} value="a"/></form>"""
        assertEquals(mapOf("pick" to "a"), values(source))
    }

    @Test
    fun formatSummaryCases() {
        assertEquals("【表单提交】（无字段值）", formatFormSummary(emptyMap()))
        val s = formatFormSummary(
            linkedMapOf(
                "问题" to "你好",
                "同意" to true,
                "拒绝" to false,
                "标签" to listOf("a", "b"),
                "空" to null,
            )
        )
        assertTrue(s.startsWith("【表单提交】"))
        assertTrue(s.contains("- 问题: 你好"))
        assertTrue(s.contains("- 同意: 已勾选"))
        assertTrue(s.contains("- 拒绝: 未勾选"))
        assertTrue(s.contains("- 标签: a, b"))
        assertTrue(s.contains("- 空: （空）"))
    }
}
