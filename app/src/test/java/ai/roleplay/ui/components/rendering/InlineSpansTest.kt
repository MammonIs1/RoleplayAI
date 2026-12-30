package ai.roleplay.ui.components.rendering

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineSpansTest {
    private fun spans(text: String) = InlineSpans.build(text, Color.Blue)

    @Test(timeout = 5000) fun unmatchedSyntaxNeverStallsTheCell() {
        for (source in listOf("`", "**", "~~x", "_", "*", "[color=x]", "<font>", "<SPAN", "[", "[x](", "[".repeat(512))) {
            assertEquals(source, spans(source).text)
        }
    }

    @Test(timeout = 5000) fun plainRefJsonAndIdentifierSurviveNextToValidMarkup() {
        val text = "[ref:hello] [1,2,3] foo_bar *甲* **乙** ~~丙~~ `丁` [戊](https://example.test/)"
        val result = spans(text)
        assertEquals("[ref:hello] [1,2,3] foo_bar 甲 乙 丙 丁 戊", result.text)
        val styles = result.spanStyles.map { it.item }
        assertTrue(styles.any { it.fontStyle == FontStyle.Italic })
        assertTrue(styles.any { it.fontWeight == FontWeight.Bold })
        assertTrue(styles.any { it.textDecoration == TextDecoration.LineThrough })
        assertTrue(styles.any { it.fontFamily == FontFamily.Monospace })
        assertTrue(styles.any { it.color == Color.Blue && it.textDecoration == TextDecoration.Underline })
    }

    @Test(timeout = 5000) fun invalidColorAndUnclosedTagsStayLiteral() {
        for (text in listOf("[color=]x[/color]", "<font>x</font>", "<span>x</span>", "[x]", "*未闭合")) {
            assertEquals(text, spans(text).text)
        }
    }

    @Test(timeout = 5000) fun nestedTokenCannotReadOutsideItsParent() {
        assertEquals("[label](url)", spans("**[label](**url)").text)
        assertEquals("[label](url)", spans("~~[label]~~(url)").text)
        assertEquals("~~A B~~", spans("**~~A** B~~").text)
        assertEquals("**A B**", spans("`**A` B**").text)
    }

    @Test(timeout = 5000) fun validNestedStylesRemainCombined() {
        val result = spans("**甲 ~~_字_~~ 乙**")
        assertEquals("甲 字 乙", result.text)
        val style = result.spanStyles.single { it.start == 2 }.item
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(FontStyle.Italic, style.fontStyle)
        assertEquals(TextDecoration.LineThrough, style.textDecoration)
    }
}
