package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.domain.rendering.JsxToken
import ai.roleplay.domain.rendering.RenderBudgets
import ai.roleplay.domain.rendering.RenderPart
import ai.roleplay.ui.settings.RenderSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AR-15a：从真实分段开始，不用人工拼接的节点代替生产路径。 */
class JsxAdmissionTest {
    private fun parse(text: String) = FoldParser.parse(text, "msg:v1")

    private fun literal(text: String): JsxBlock.Literal {
        val segment = parse(text).single()
        assertEquals(FoldParser.Kind.JSX, segment.kind)
        assertFalse(segment.complete)
        assertEquals(text, segment.rawText)
        return segment.jsx as JsxBlock.Literal
    }

    private fun cardOfSize(size: Int) = "<card>" + "文".repeat(size - 13) + "</card>"

    @Test fun exactSourceWindowAcceptsFollowingCrLfButNeverTruncatesAnExtraCharacter() {
        val source = cardOfSize(RenderBudgets.maxSourceChars)
        val (first, next) = parse("$source\r\n<badge>ok</badge>")
        assertEquals(source, first.rawText)
        assertTrue(first.complete && next.complete)
        assertTrue(literal(source + "!").reason.contains("首行"))
    }

    @Test fun oversizedFirstLineBypassesEvenMalformedInputAndLeavesTheRemainderPassive() {
        val tail = "<card>" + "{".repeat(70_000) + "\r\n</card>\r\n<input/>\r\n[ref:xyz]\r\n"
        val (badge, raw) = parse("<badge/>\n$tail")
        assertTrue(badge.complete)
        assertEquals(tail, raw.rawText)
        assertTrue((raw.jsx as JsxBlock.Literal).reason.contains("首行"))
        assertEquals(tail, SourcePages(raw.rawText).wholeForCopy)
    }

    @Test fun windowEndingAtAnUnbalancedNewlineDoesNotRestartAnInnerControl() {
        val source = "<card>\n" + "x".repeat(RenderBudgets.maxSourceChars - 7) + "\n<input/>\n</card>\n尾"
        assertTrue(literal(source).reason.contains("源码"))
    }

    @Test fun genuineManyLineBlockIsOnePassAndDoesNotReadTheLargeNextLine() {
        val block = "<card>\n" + "a\n".repeat(25_000) + "</card>"
        val text = "$block\n" + "z".repeat(70_000)
        val scan = JsxScanner.firstBlock(text, 0, RenderBudgets.maxSourceChars, Long.MAX_VALUE)
        assertEquals(block.length, scan.length)
        assertTrue(scan.reads < 2L * block.length)
        val (first, tail) = parse(text)
        assertEquals(25_002, first.lineCount)
        assertTrue(first.complete)
        assertEquals(70_000, tail.rawText.length)
    }

    @Test fun nestedEscapesBracesAndQuotedMultilineAttributesUseTheSameTokensAsTheTree() {
        val block = "<card title=\"a>\\\"\r\n</card>\">\r\n" +
            "<escape></card></escape>\r\n{\"</card>\"}\r\n<row gap={{x:\"}\"}}>ok</row>\r\n</card>"
        val (intro, jsx, tail) = parse("前言\r\n$block\r\n<badge>后续</badge>")
        assertEquals("前言", intro.rawText)
        assertEquals(block, jsx.rawText)
        assertTrue(jsx.complete && tail.complete)
        assertTrue(tail.blockSeed.startsWith("msg:v1:J7:"))
        val parsed = jsx.jsx as JsxBlock.Parsed
        val root = ((parsed.roots.single() as RenderPart.Nodes).nodes.single() as ContentNode.Component).node
        assertEquals(block, block.substring(root.start, root.end))
        val row = root.children.filterIsInstance<ContentNode.Component>().single().node
        assertEquals("<row gap={{x:\"}\"}}>ok</row>", block.substring(row.start, row.end))
        assertTrue(parsed.partsOf(root) === parsed.partsOf(root))
    }

    @Test fun multilineTokenAfterAClosedRootNeverActivatesEmbeddedInput() {
        for (suffix in listOf("<card title=\"a>\n<input/>\n\"/>", "<escape>\n<input/>\n</escape>", "{\"\n<input/>\n\"}")) {
            val line = "<badge/>$suffix"
            val (block, next) = parse("$line\n<divider>")
            assertEquals(line, block.rawText)
            assertTrue(next.complete)
            val parts = (block.jsx as JsxBlock.Parsed).roots.single() as RenderPart.Nodes
            assertFalse(parts.nodes.filterIsInstance<ContentNode.Component>().any { it.node.tag == "input" })
        }
    }

    @Test fun unfinishedAttributeDoesNotTreatEmbeddedInputsAsSiblings() {
        for (start in listOf("\"", "'", "{")) {
            val text = "<badge/><card title=$start>\n<input/>\n<input/>"
            assertTrue(literal(text).reason.contains("属性"))
        }
    }

    @Test fun closingLineStopsBeforeTheNextFenceIncludingAfterMalformedSuffixes() {
        for (suffix in listOf(" {", " <unknown", " <escape>")) {
            val line = "<badge/>$suffix"
            val segments = parse("$line\r\n~~~demo words\r\n<input/>\r\n~~~\r\n[ref:hello]")
            assertEquals(line, segments[0].rawText)
            assertEquals(FoldParser.Kind.FENCE, segments[1].kind)
            assertEquals(listOf("hello"), bodyReferences(segments).ids)
        }
    }

    @Test fun malformedBraceStormStopsByFuelAndCannotExposeAControl() {
        val source = "<card>" + "{".repeat(60_000) + "</card>\n<input/>"
        assertTrue(literal(source).reason.contains("复杂"))
        val single = JsxScanner.scan(source, ComponentRegistry.classifier()).single() as JsxToken.Text
        assertEquals(source, single.raw)
    }

    @Test fun contiguousUnknownTagsProduceOneTextSliceWithoutLosingTheSource() {
        val text = "<unknown>".repeat(6000)
        val parsed = parse("<card>$text</card>").single().jsx as JsxBlock.Parsed
        val root = ((parsed.roots.single() as RenderPart.Nodes).nodes.single() as ContentNode.Component).node
        assertEquals(text, (root.children.single() as ContentNode.Text).raw)
    }

    @Test fun voidAndSelfClosingLeavesCountTowardTheDepthLimit() {
        fun nested(n: Int, leaf: String) = "<col>".repeat(n) + leaf + "</col>".repeat(n)
        for (leaf in listOf("<divider>", "<input/>")) {
            assertTrue(parse(nested(31, leaf)).single().complete)
            assertTrue(literal(nested(32, leaf)).reason.contains("嵌套"))
        }
    }

    @Test fun directiveDepthIncludesUnselectedBranchesAndUnclosedFramesBeforeAliasTraversal() {
        fun nested(n: Int) = "<card>" + "{#if false}".repeat(n) + "<input/>" + "{/if}".repeat(n) + "</card>"
        assertTrue(parse(nested(30)).single().complete)
        assertTrue(literal(nested(31)).reason.contains("指令"))
        assertTrue(literal("<card>" + "{#each [1] as i}".repeat(900)).reason.contains("指令"))
    }

    @Test fun tooManyNodesRejectOnlyThatBlockEvenWithPendingFrames() {
        val exact = "<card>" + "<input/>".repeat(999) + "</card>"
        val over = "<card>" + "<input/>".repeat(1000) + "</card>"
        val (accepted, rejected, next) = parse("$exact\n$over\n<badge/>")
        assertTrue(accepted.complete && next.complete)
        assertEquals(over, rejected.rawText)
        assertTrue((rejected.jsx as JsxBlock.Literal).reason.contains("节点"))
        assertTrue(literal(over.removeSuffix("</card>")).reason.contains("节点"))
    }

    @Test fun sharedMessageBudgetIsFreshOnReparseAndCannotBeResetByAdjacentBlocks() {
        val fixtures = listOf(
            "<badge/>" to 128,
            cardOfSize(65_536) to 4,
            "<input/>".repeat(1000) to 4,
        )
        for ((unit, count) in fixtures) {
            val input = (unit + "\n").repeat(count) + "<input/>\n余文"
            repeat(2) {
                val segments = parse(input)
                assertEquals(count + 1, segments.size)
                assertTrue(segments.take(count).all { it.complete })
                assertEquals("<input/>\n余文", segments.last().rawText)
                assertTrue(segments.last().jsx is JsxBlock.Literal)
            }
        }
    }

    @Test fun literalPagesPreserveAllCodeUnitsWithoutSplittingEmojiOrCrLf() {
        val text = "文".repeat(511) + "🪐" + "文".repeat(511) + "\r\n" + "x\n".repeat(70_000)
        val pages = SourcePages(text)
        assertNull(pages.wholeForCopy)
        val recovered = buildString {
            repeat(pages.count) {
                val part = pages[it]
                assertFalse(part.last().isHighSurrogate() || part.last() == '\r')
                assertTrue(part.length <= 513 && part.count { ch -> ch == '\n' } <= 12)
                append(part)
            }
        }
        assertEquals(text, recovered)
    }

    @Test fun deviceFixtureUsesRealMixedDepthAndItsFollowingBadgeStaysIndependent() {
        val source = RenderSamples.samples.single { it.first == "组件 · 超深时只显示原文" }.second
        val (first, badge) = parse(source)
        assertTrue((first.jsx as JsxBlock.Literal).reason.contains("指令"))
        val pages = SourcePages(first.rawText)
        assertTrue(pages.count > 1)
        assertEquals(source.substringBeforeLast('\n'), pages.wholeForCopy)
        assertTrue(badge.complete)
    }
}
