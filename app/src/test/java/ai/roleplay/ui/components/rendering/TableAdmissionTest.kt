package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.ui.settings.RenderSamples
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TableAdmissionTest {
    private fun parse(text: String) = FoldParser.parse(text, "m:v")
    private fun tables(text: String) = parse(text).mapNotNull { it.table }
    private fun ready(text: String) = (tables(text).single() as TableBlock.Ready).table
    private fun limited(text: String): TableBlock.Limited {
        val segment = parse(text).single()
        assertEquals(FoldParser.Kind.TABLE, segment.kind)
        assertEquals(text, segment.rawText)
        assertFalse(segment.autoCollapse)
        assertTrue(segment.previewLines.isEmpty())
        assertEquals("", segment.sourceMarkdown)
        val block = segment.table as TableBlock.Limited
        assertEquals(text, (0 until block.pages.count).joinToString("") { block.pages[it] })
        return block
    }

    /** rows 含表头。正文只填一列，防止用输入中实际单元格数代替补齐面积。 */
    private fun table(columns: Int, rows: Int) = buildString {
        append("|h".repeat(columns)).append("|\n")
        append("|-".repeat(columns)).append('|')
        repeat(rows - 1) { append("\n|x|") }
    }

    private fun exactSource() = table(1, 1) + ("\n|" + "文".repeat(508) + "|").repeat(32) +
        "\n|" + "甲".repeat(22) + "|"

    @Test fun areaIncludesHeaderAndShortRowPadding() {
        val ok = table(16, 32)
        val t = ready(ok)
        assertEquals(512, t.headers.size + t.rows.sumOf { it.size })
        assertEquals(listOf("x") + List(15) { "" }, t.rows.last())
        assertEquals(t, parseMarkdownTable(ok))
        val bad = table(16, 33)
        assertTrue(limited(bad).notice.contains("512"))
        assertNull(parseMarkdownTable(bad))
    }

    @Test fun preflightRejectsImpossibleDimensionsBeforeReadingRows() {
        fun probe(size: Int, header: String? = null) = object : AbstractList<String>() {
            override val size = size
            override fun get(index: Int): String {
                if (index == 0 && header != null) return header
                throw AssertionError("must not read line $index")
            }
        }
        val budget = TableMessageBudget()
        assertTrue(budget.take("", probe(Int.MAX_VALUE)) {} is TableBlock.Limited)
        assertTrue(budget.take("", probe(34, "|h".repeat(16))) {} is TableBlock.Limited)
        assertTrue(budget.take("x".repeat(16_385), probe(2)) {} is TableBlock.Limited)
    }

    @Test fun sourceCeilingIncludesOriginalCrLfBeforeNormalization() {
        val text = exactSource()
        assertEquals(16_384, text.length)
        assertEquals(33, ready(text).rows.size)
        val over = text.replaceFirst("\n", "\r\n")
        assertEquals(over, limited(over).pages.wholeForCopy)
        assertNull(parseMarkdownTable(over))
    }

    @Test fun rowLimitIsIndependentOfAreaAndCollapse() {
        assertEquals(127, ready(table(1, 128)).rows.size)
        assertTrue(limited(table(1, 129)).notice.contains("128"))
        val small = parse(table(1, 15)).single()
        val large = parse(table(1, 16)).single()
        assertFalse(small.autoCollapse)
        assertTrue(large.autoCollapse)
        assertEquals(small.blockSeed, large.blockSeed)
    }

    @Test fun columnLimitIsCheckedEvenOnSeparatorAndDiscardedCells() {
        assertEquals(16, ready(table(16, 1)).headers.size)
        limited(table(17, 1))
        limited("|h|\n" + "|-".repeat(17) + "|")
        limited("|h|\n|-|\n" + "|x".repeat(17) + "|")
        limited("|h|\n|-|\n|x|" + "a".repeat(513) + "|")
    }

    @Test fun cellLimitCountsUtf16BeforeUnescapeAndTrim() {
        val header = table(1, 1)
        val exact = "😀".repeat(256)
        assertEquals(exact, ready("$header\n|$exact|").rows.single().single())
        limited("$header\n|$exact |")
        limited("$header\n|" + "\\|".repeat(257) + "|")
        limited("|$exact!|\n|-|")
    }

    @Test fun validSyntaxKeepsEmptyEscapedAndTruncatedCellsAndAlignments() {
        val text = " 名称 |金额| 说明 \r\n :-- | --: | :--: \r\n | | 120 | A \\| B | 多余 |\r\n|尾\\|"
        val t = ready(text)
        assertEquals(t, parseMarkdownTable(text))
        assertEquals(listOf(TextAlign.Start, TextAlign.Right, TextAlign.Center), t.aligns)
        assertEquals(listOf(listOf("", "120", "A | B"), listOf("尾|", "", "")), t.rows)
        assertEquals(text, parse(text).single().rawText)
    }

    @Test fun malformedSyntaxIsNotAnOversizeTable() {
        for (text in listOf("|h|\n|abc|", "a|b\n---", "|h|\n|--||--|")) {
            assertNull(parseMarkdownTable(text))
            assertTrue(tables(text).isEmpty())
        }
        val text = "|h|\n|bad|"
        assertSame(TableBlock.Invalid, TableMessageBudget().take(text, text.lines()) {})
    }

    @Test fun messageSharesIndependentBudgetsAndResetsPerParse() {
        for ((sample, count) in listOf(table(16, 32) to 2, table(1, 128) to 2, table(16, 1) to 8, exactSource() to 2)) {
            val text = (List(count) { sample } + table(1, 1)).joinToString("\n\n")
            val results = tables(text)
            assertEquals(count + 1, results.size)
            assertTrue(results.take(count).all { it is TableBlock.Ready })
            assertTrue((results.last() as TableBlock.Limited).notice.contains("消息"))
            assertNotSame(results.first(), tables(sample).single() as TableBlock.Ready)
        }
    }

    @Test fun failedPreflightDoesNotConsumeRoomForSmallerNeighbor() {
        val text = listOf(table(16, 32), table(16, 31), table(2, 9), table(16, 1)).joinToString("\n\n")
        val blocks = tables(text)
        assertEquals(listOf(true, true, false, true), blocks.map { it is TableBlock.Ready })
        assertTrue((blocks[2] as TableBlock.Limited).notice.contains("消息"))
    }

    @Test fun tooManyTablesUseOneLiteralTailEvenWhenAllAreAlreadyLimited() {
        for (first in listOf(table(1, 1), table(17, 1))) {
            val prefix = (first + "\r\n\r\n").repeat(32)
            val tail = table(1, 1) + "\r\n<input/>\r\n[ref:hidden]\r\n" + table(1, 1) + "\r\n"
            val segments = parse(prefix + tail)
            assertEquals(33, segments.count { it.table != null })
            val card = segments.last().table as TableBlock.Limited
            assertTrue(card.notice.contains("过多"))
            assertEquals(tail, card.pages.wholeForCopy)
            assertTrue(segments.none { it.jsx != null })
            assertEquals(BodyRefs(), bodyReferences(segments))
        }
    }

    @Test fun limitedBlockIsNotMarkdownOrJsxAndDoesNotSuppressNeighbors() {
        val raw = table(17, 1).replace("\n", "\r\n") +
            "\r\n|![x](https://example.test/i)|[ref:hidden]|<input/>|\r\n[ref:before]: https://example.test/|"
        val segments = parse("[ref:before]\r\n$raw\r\n<badge>正常</badge>\r\n[ref:after]")
        assertEquals(raw, (segments[1].table as TableBlock.Limited).pages.wholeForCopy)
        assertEquals("", segments[1].sourceMarkdown)
        assertTrue(segments[2].jsx is JsxBlock.Parsed)
        assertTrue(segments[2].blockSeed.startsWith("m:v:J5:"))
        assertEquals(listOf("before", "after"), bodyReferences(segments).ids)
    }

    @Test fun veryLongLiteralCannotExhaustNeighborCitationWindowOrBinderCopy() {
        val raw = "|[ref:hidden]" + "文".repeat(131_072) + "|\n|-|"
        assertNull(limited(raw).pages.wholeForCopy)
        val segments = parse("$raw\n```\n[ref:code]\n```\n[ref:shown]")
        assertEquals(BodyRefs(listOf("shown")), bodyReferences(segments))
    }

    @Test fun longChapterStillAdmitsTablesWithoutOuterPipes() {
        val wide = List(17) { "h" }.joinToString("|") + "\n" + List(17) { "-" }.joinToString("|")
        for (text in listOf(wide, "a|b\n---|---\nx|y")) {
            val blocks = parse("# 章\n" + "文 | 说明\n".repeat(62) + "\n$text\n后文")
            assertTrue(blocks.none { it.kind == FoldParser.Kind.SECTION })
            val table = blocks.single { it.table != null }
            assertEquals(text == wide, table.table is TableBlock.Limited)
            assertEquals("后文", blocks.last().rawText)
        }
        assertEquals(FoldParser.Kind.SECTION, parse("# 章\n" + "文 | 说明\n".repeat(62)).single().kind)
    }

    @Test fun earlierTablesInFencesNeverInheritOrConsumeQuota() {
        val inside = (table(16, 32) + "\n\n").repeat(3)
        val blocks = parse("```md\n$inside```\n" + table(16, 32))
        assertEquals(FoldParser.Kind.FENCE, blocks.first().kind)
        assertTrue(blocks.last().table is TableBlock.Ready)
    }

    @Test fun cooperativeCancellationPropagatesDuringCellChecksAndPadding() {
        val text = table(16, 32)
        val lines = text.lines()
        for (at in listOf(3, 34)) {
            var remaining = at
            assertThrows(CancellationException::class.java) {
                TableMessageBudget().take(text, lines) { if (--remaining == 0) throw CancellationException() }
            }
        }
    }

    @Test fun backgroundPageHasCompletedTablesButNoSourceTriggerFromLiteral() = runBlocking {
        val source = table(16, 33) + "\n|[ref:no]|"
        val load = FoldLoad(source, "m:v", 40)
        load.load()
        val result = load.page as FoldPage.Ready
        assertFalse(result.mayHaveRefs)
        assertEquals(source, (result.segments.single().table as TableBlock.Limited).pages.wholeForCopy)
        val ok = FoldLoad("|h|\n|-|\n|[ref:yes]|", "m:v", 40)
        ok.load()
        val next = ok.page as FoldPage.Ready
        assertTrue(next.mayHaveRefs)
        assertTrue(next.segments.single().table is TableBlock.Ready)
        assertEquals(listOf("yes"), bodyReferences(next.segments).ids)
    }

    @Test fun galleryExerciseIsSmallAndContainsBothSuccessAndLiteralPaths() {
        val source = RenderSamples.samples.single { it.first == "表格 · 原文回退与未闭合标记" }.second
        val (first, middle, last) = tables(source)
        assertEquals(listOf("未闭合 *", "[1,2]"), (first as TableBlock.Ready).table.rows.single())
        assertTrue((middle as TableBlock.Limited).pages.count > 1)
        assertEquals(listOf("A | B", "**完成**"), (last as TableBlock.Ready).table.rows.single())
    }
}
