package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-1b · FoldParser JSX 组件块检测测试——块边界（标签平衡）/ 混合内容 / 未闭合 / 降级。 */
class FoldParserJsxTest {

    private fun parse(content: String) = FoldParser.parse(content, "m1")

    private fun parse(content: String, seed: String) = FoldParser.parse(content, seed)

    @Test
    fun singleLineBadgeIsJsxBlock() {
        val segs = parse("""状态：<badge color="success">正常</badge>""")
        // 「状态：」前缀非标签开头 → 普通文本；badge 行首…实际整行以「状态：」开头，不触发 JSX
        assertTrue("行首非标签不应触发 JSX 块", segs.none { it.kind == FoldParser.Kind.JSX })
    }

    @Test
    fun lineStartingWithKnownTagIsJsx() {
        val segs = parse("""<badge color="success">正常</badge>""")
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals(1, jsx.lineCount)
        assertFalse("组件块不自动折叠", jsx.autoCollapse)
        assertTrue(jsx.rawText.contains("badge"))
    }

    @Test
    fun multilineBlockConsumesUntilBalanced() {
        val src = """
            <row align="center" gap={2}>
              <icon name="check-circle" color="success"/>
              **任务完成**
              <spacer/>
            </row>
            后续普通文本
        """.trimIndent()
        val segs = parse(src)
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals("块应止于 </row>（<row> 起 5 行），不含后续文本", 5, jsx.lineCount)
        assertTrue(jsx.rawText.trimEnd().endsWith("</row>"))
        // 后续文本独立成段
        assertTrue(segs.any { it.kind == FoldParser.Kind.TEXT && it.rawText.contains("后续普通文本") })
    }

    @Test
    fun nestedTableBlockFromSpecExample() {
        val src = """
            <table>
              <table-section header>
                <table-row>
                  <table-cell header>模型</table-cell>
                </table-row>
              </table-section>
              <table-row>
                <table-cell>GPT</table-cell>
              </table-row>
            </table>
        """.trimIndent()
        val segs = parse(src)
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals(src.trim().lines().size, jsx.lineCount)
        assertTrue(jsx.rawText.contains("<table>"))
    }

    @Test
    fun unclosedBlockTakesUntilEof() {
        val src = "<card padding={3}>\n  未完成的内容\n  还在写"
        val segs = parse(src)
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals("未闭合块取到文尾（树构建器 PART 16 自动补齐）", 3, jsx.lineCount)
    }

    @Test
    fun unknownTagNotJsx() {
        val segs = parse("<div>未知标签</div>")
        assertTrue("注册表外标签不触发 JSX（按普通文本/Markdown）", segs.none { it.kind == FoldParser.Kind.JSX })
    }

    @Test
    fun jsxBetweenTextParagraphs() {
        val src = """
            第一段文字。

            <badge color="success">NEW</badge>

            第三段文字。
        """.trimIndent()
        val segs = parse(src)
        val kinds = segs.map { it.kind }
        assertTrue("应含 JSX 块", kinds.contains(FoldParser.Kind.JSX))
        assertTrue("JSX 前后文本仍保留", segs.any { it.rawText.contains("第一段") } && segs.any { it.rawText.contains("第三段") })
    }

    @Test
    fun twoAdjacentJsxBlocksSeparate() {
        val src = "<badge>a</badge>\n<badge>b</badge>"
        val segs = parse(src)
        assertEquals("两个单行平衡块应各自独立", 2, segs.count { it.kind == FoldParser.Kind.JSX })
    }

    @Test
    fun selfClosingOnlyBlock() {
        val segs = parse("<spacer/>")
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals(1, jsx.lineCount)
    }

    @Test
    fun asyncImageLineStartIsJsxBlock() {
        // N-3a：行首 async-image 自闭合 → JSX 块（注册表已知标签触发）
        val src = """<async-image src="https://example.com/a.png" alt="示例"/>"""
        val segs = parse(src)
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals(1, jsx.lineCount)
        assertFalse(jsx.autoCollapse)
        assertTrue(jsx.rawText.contains("async-image"))
    }

    @Test
    fun multilineImageGroupIsOneJsxBlock() {
        // N-3d：多行 async-image-group（标签平衡跨行累积）→ 单一 JSX 块
        val src = """
            <async-image-group layout="bento-six">
              <async-image src="a.png"/>
              <async-image src="b.png"/>
            </async-image-group>
            后续文本
        """.trimIndent()
        val segs = parse(src)
        val jsx = segs.single { it.kind == FoldParser.Kind.JSX }
        assertEquals("块应止于 </async-image-group>（开标签+两子项+闭标签=4 行）", 4, jsx.lineCount)
        assertTrue(segs.any { it.kind == FoldParser.Kind.TEXT && it.rawText.contains("后续文本") })
    }

    @Test
    fun jsxNotInterferingWithExistingKinds() {
        // 回归护栏：普通 Markdown/代码围栏/表格不受 JSX 检测影响
        val src = "# 标题\n\n```kotlin\nval x = 1\n```\n\n| a | b |\n|---|---|\n| 1 | 2 |"
        val segs = parse(src)
        assertTrue(segs.any { it.kind == FoldParser.Kind.FENCE })
        assertTrue(segs.any { it.kind == FoldParser.Kind.TABLE })
        assertTrue(segs.none { it.kind == FoldParser.Kind.JSX })
    }

    @Test
    fun orphanClosingTagIsTextNotBlockStart() {
        // AR-17：行首孤立闭合标签（常见 LLM 错误）= 普通文本，不吞余下文档当 JSX 块
        val src = "</text>\n<badge>ok</badge>\n| a | b |\n|---|---|\n| 1 | 2 |"
        val segs = parse(src)
        assertTrue("孤立闭合标签应降级为文本", segs.any { it.kind == FoldParser.Kind.TEXT && it.rawText.contains("</text>") })
        assertTrue("后续 JSX 块应仍识别", segs.any { it.kind == FoldParser.Kind.JSX })
        assertTrue("后续表格应仍识别", segs.any { it.kind == FoldParser.Kind.TABLE })
    }

    // ---- N-5A-1（specs/06 §3.1）：blockSeed 结构派生——流式追加既有块身份稳定 ----

    @Test
    fun jsxBlockSeedStableOnStreamingAppend() {
        val before = """<card><text>你好</text></card>"""
        val after = """<card><text>你好，世界</text></card>"""
        val s1 = parse(before, "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        val s2 = parse(after, "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        assertEquals("文本追加不改结构派生块身份（流式稳定）", s1, s2)
    }

    @Test
    fun jsxBlockSeedChangesOnStructureChange() {
        val a = parse("""<card><text>你好</text></card>""", "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        val b = parse("""<badge>你好</badge>""", "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        assertTrue("结构变化（tag 序列不同）应改块身份", a != b)
    }

    @Test
    fun jsxBlockSeedDiffersPerMessageSeed() {
        val src = """<card><text>你好</text></card>"""
        val s1 = parse(src, "msg1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        val s2 = parse(src, "msg2").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        assertTrue("不同消息 seed 应隔离块身份", s1 != s2)
    }

    @Test
    fun jsxBlockSeedAttrValueChangeKeepsIdentity() {
        // 属性值变化=状态变化（如 checkbox checked），结构未变 → 块身份不变（N-5A 语义）
        val a = parse("""<checkbox label="x" defaultChecked="true"/>""", "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        val b = parse("""<checkbox label="y" defaultChecked="false"/>""", "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed
        assertEquals("属性名序列相同（值变=状态变非结构变）→ 块身份不变", a, b)
    }

    @Test
    fun jsxBlockSeedStableAcrossIdenticalReparse() {
        val src = """<card><text>你好</text></card>"""
        assertEquals(parse(src, "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed,
            parse(src, "m1").first { it.kind == FoldParser.Kind.JSX }.blockSeed)
    }

    // ---- N-5A-4（specs/06 §3.4/3.5）：折叠身份+流式门控 ----

    @Test
    fun jsxCompleteFlagForClosedBlock() {
        val closed = parse("""<card><text>你好</text></card>""", "m1").first { it.kind == FoldParser.Kind.JSX }
        assertTrue("闭合块 complete=true", closed.complete)
    }

    @Test
    fun ar29JsxCompleteRequiresWellFormedClose() {
        // AR-29②（GPT-6.3 Astra 实测）：栈式标签匹配——良构闭合=complete；错闭（闭合标签不匹配栈顶）= incomplete
        val ok = parse("<form>\n<div></div>\n</form>", "m1").first { it.kind == FoldParser.Kind.JSX }
        assertTrue("良构闭合 complete=true", ok.complete)
        val bad = parse("<form>\n<div></row>\n</form>", "m1").first { it.kind == FoldParser.Kind.JSX }
        assertFalse("错闭块 complete=false（控件禁用，诚实方向）", bad.complete)
    }

    @Test
    fun ar29SectionWithJsxNotSwallowed() {
        // AR-29①（GPT-6.3 Astra 实测）：含 JSX 的长章节（>60 行、无围栏/列表/表格）不再整体吞成 SECTION——内嵌 JSX 保留
        val prose = (1..62).joinToString("\n") { "正文行 $it" }
        val src = "# 标题\n$prose\n<badge>状态</badge>"
        val segs = parse(src)
        assertTrue("含 JSX 章节不应变 SECTION", segs.none { it.kind == FoldParser.Kind.SECTION })
        assertTrue("内嵌 JSX 应保留为 JSX 段", segs.any { it.kind == FoldParser.Kind.JSX })
    }

    @Test
    fun jsxIncompleteFlagForUnclosedBlock() {
        // 流式中/未闭合（sawElement=false 或 balance>0）→ complete=false（控件禁用态）
        val unclosed = parse("""<card><text>你好""", "m1").first { it.kind == FoldParser.Kind.JSX }
        assertFalse("未闭合块 complete=false（流式门控）", unclosed.complete)
    }

    @Test
    fun fenceBlockSeedStableOnStreamingAppend() {
        val before = parse("```kotlin\nval x = 1", "m1").first { it.kind == FoldParser.Kind.FENCE }
        val after = parse("```kotlin\nval x = 1\nval y = 2\n```", "m1").first { it.kind == FoldParser.Kind.FENCE }
        assertEquals(before.blockSeed, after.blockSeed)
        assertTrue("blockSeed 含 lang", before.blockSeed.contains("kotlin"))
    }

    @Test fun jsxIdentityUsesAllAttributeNamesNotValues() {
        fun key(attr: String) = parse("""<input id="x" $attr/>""", "m").single().blockSeed
        assertTrue(key("value=\"a\"") != key("placeholder=\"a\""))
        assertEquals(key("value=\"a\""), key("value=\"b\""))
    }

    @Test fun voidDividerDoesNotSwallowFollowingInput() {
        val blocks = parse("<divider>\n<input/>", "m")
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it.complete })
    }

    @Test fun stableAnchorsForGrowingTablesListsAndSections() {
        val cases = listOf(
            "| A | B |\n|---|---|\n| a | b |" to "\n| c | d |",
            "- 一\n- 二" to "\n- 三",
            ("# 章\n" + "正文\n".repeat(62)) to "尾段",
        )
        for ((prefix, tail) in cases) {
            val seed = parse(prefix, "m").single().blockSeed
            assertTrue(seed.isNotBlank())
            assertEquals(seed, parse(prefix + tail, "m").single().blockSeed)
        }
    }

    @Test
    fun textBlockSeedPresent() {
        val seg = parse("普通文本", "m1").first { it.kind == FoldParser.Kind.TEXT }
        assertTrue("TEXT 块也有 blockSeed（N-5A-4 全 Kind 覆盖）", seg.blockSeed.isNotEmpty())
    }
}
