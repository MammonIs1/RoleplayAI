package ai.roleplay.ui.components.rendering

import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableImageTextTest {
    private fun advance(s: String) = s.codePointCount(0, s.length).toFloat()
    private fun wrap(text: String, width: Int) = wrapTableText(text, width.toFloat(), ::advance)

    @Test fun longWordIsSplitRepeatedlyNotOnce() {
        val word = "abcdefghijklmnopqrstuvwxyz".repeat(10)
        val lines = wrap(word, 7)
        assertEquals(word.chunked(7), lines)
        assertEquals(word, lines.joinToString(""))
    }

    @Test fun normalWordMovesWholeWithSlashAndPunctuation() {
        assertEquals(listOf("前文", "Token/s"), wrap("前文Token/s", 8))
        assertEquals(listOf("hello", "there"), wrap("hello there", 5))
        assertEquals(listOf("a b", "c d"), wrap("a b c d", 3))
        assertEquals(listOf("a   b", "c"), wrap("a   b c", 5))
    }

    @Test fun widthContradictingProtectedShortWordIsRejected() {
        val short = "x".repeat(15)
        assertTrue(wrap(short, 14).isEmpty())
        assertEquals(listOf(short, "x"), wrap(short + "x", 15))
        assertEquals(listOf("1", short), wrap("1 $short", 15))
    }

    @Test fun clusterDoesNotFitRejectsEvenAfterValidPrefix() {
        for (cluster in listOf("🧑🏾‍💻", "🇨🇳", "a\u0301", "♥️")) {
            assertTrue(cluster, wrap("中${cluster}文", 1).isEmpty())
            val lines = wrap("中${cluster}文", advance(cluster).toInt())
            assertEquals(listOf("中", cluster, "文"), lines)
        }
        assertEquals(listOf("中", "😀", "𠀀"), wrap("中😀𠀀", 1))
    }

    @Test fun invalidDimensionsAndMalformedUtf16CannotYieldPartialTable() {
        for (width in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertTrue(wrapTableText("测试", width, ::advance).isEmpty())
        }
        for (text in listOf("\ud800", "\udfff", "X\ud800Y", "x".repeat(513))) assertTrue(wrap(text, 20).isEmpty())
        assertTrue(wrapTableText("测试", 10f) { Float.NaN }.isEmpty())
        assertEquals(listOf(""), wrap("", 1))
    }

    @Test fun adjacentFlagsAndModifiedEmojiAreNeitherSplitNorFused() {
        val icons = listOf("🇨🇳", "🇨🇦", "👍🏽", "🇸🇬")
        assertEquals(icons, wrap(icons.joinToString(""), 2))
    }

    @Test fun fullRunShapingRatherThanSumOfAdvancesSetsBreak() {
        val lines = wrapTableText("甲乙丙丁", 3f) { if (it.contains("乙丙")) 8f else advance(it) }
        assertEquals(listOf("甲乙", "丙丁"), lines)
    }

    @Test fun allGraphemesSurviveAcrossWidthsAndEveryAcceptedLineFits() {
        val text = "中𠀀💙🧑🏽‍🎓🇨🇦b\u0301☑️日".repeat(15)
        for (width in 4..48) {
            val lines = wrap(text, width)
            assertEquals(text, lines.joinToString(""))
            assertTrue(lines.all { advance(it) <= width && it.isNotEmpty() })
        }
    }

    @Test fun gapsKeepOriginalSpacesAndEndAtRightEdge() {
        val runs = justifyTableLine("a  b cd", 11f, ::advance)
        assertEquals(listOf(TableRun("a  ", 0f), TableRun("b ", 5f), TableRun("cd", 9f)), runs)
    }

    @Test fun justifyUsesActualShapedRunSizesNeverNegativeSpacing() {
        val runs = justifyTableLine("foo bar", 12f) { if (it == "foo ") 6f else advance(it) }
        assertEquals(9f, runs.last().offset)
        val plain = justifyTableLine("foo bar", 8f) { if (it == "foo ") 6f else advance(it) }
        assertEquals(listOf(TableRun("foo bar", 0f)), plain)
    }

    @Test fun cjkNeverSplitsLatinEmojiOrCombiningSequences() {
        val text = "中文🧑🏽‍💻Token/s文\u0301𠀀"
        val runs = justifyTableLine(text, 25f, ::advance)
        assertEquals(listOf("中", "文🧑🏽‍💻Token/s文\u0301", "𠀀"), runs.map { it.text })
        assertEquals(25f, runs.last().offset + advance(runs.last().text))
        for (s in listOf("word", "😀😺", "A\u0301", "שלום עולם", "")) {
            assertEquals(listOf(TableRun(s, 0f)), justifyTableLine(s, 100f, ::advance))
        }
    }

    @Test fun explicitLeftBeatsTemplateAndNumbersOnlyImplicitColumnsInherit() {
        val t = parseMarkdownTable("|A|B|C|D|\n|:-|-|:-|-|\n|123|123|这是一段完整正文足够长|这是一段完整正文足够长|")!!
        val aligns = t.headers.indices.map { TableLayoutEngine.columnAlign(t, it, false, 3) }
        assertEquals(listOf(TextAlign.Start, TextAlign.Right, TextAlign.Start, TextAlign.Justify), aligns)
        assertTrue(t.headers.indices.all { TableLayoutEngine.columnAlign(t, it, true, 3) == TextAlign.Start })
        assertEquals(TextAlign.Start, TableLayoutEngine.cellAlign(aligns.last(), "短标签"))
    }
}
