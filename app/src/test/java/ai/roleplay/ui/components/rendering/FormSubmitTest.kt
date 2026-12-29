package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ComponentTreeBuilder
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.ui.chat.formatFormSummary
import org.junit.Assert.assertEquals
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

    @Test
    fun collectFormValuesReadsInitials() {
        // 初值收集：input defaultValue / checkbox defaultChecked（无交互→初值兜底）
        val source = """<form><input name="q" defaultValue="hello"/><checkbox name="agree" defaultChecked="true"/></form>"""
        val values = collectFormValues(source, "", -1, firstForm(source), MessageScope())
        assertEquals("hello", values["q"])
        assertEquals(true, values["agree"])
    }

    @Test
    fun collectFormValuesNamingFallbacks() {
        // 键名回退链：id → name → label → tag#序号
        val source = """<form><input id="uid" defaultValue="a"/><input name="n2" defaultValue="b"/><input label="问题" defaultValue="c"/><textarea defaultValue="d"/></form>"""
        val values = collectFormValues(source, "", -1, firstForm(source), MessageScope())
        assertEquals("a", values["uid"])
        assertEquals("b", values["n2"])
        assertEquals("c", values["问题"])
        assertTrue("无名 textarea 回退 tag#序号（auto 全局递增）", values.keys.any { it.startsWith("textarea#") })
    }

    @Test
    fun collectFormValuesNoScopeIsEmpty() {
        // 无状态容器→控件禁用态→无值可收（诚实）
        val source = """<form><input name="q" defaultValue="hello"/></form>"""
        assertTrue(collectFormValues(source, "", -1, firstForm(source), null).isEmpty())
    }

    @Test
    fun collectFormValuesNestedAndSegmented() {
        // 嵌套容器遍历 + segmented 初值（value 属性）。
        // 注意：segmented-control 白名单（A3 9.8）无 name 属性——键名走 label 回退（name 会被校验剔除）。
        val source = """<form><row><col><input name="deep" defaultValue="x"/></col></row><segmented-control label="mode" value="b" options='[{"label":"A","value":"a"},{"label":"B","value":"b"}]'/></form>"""
        val values = collectFormValues(source, "", -1, firstForm(source), MessageScope())
        assertEquals("x", values["deep"])
        assertEquals("b", values["mode"])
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