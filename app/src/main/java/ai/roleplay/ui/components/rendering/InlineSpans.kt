package ai.roleplay.ui.components.rendering

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/**
 * 轻量内联 markdown 渲染（表格单元格等场景；不依赖 mikepenz）。
 * 支持：**粗** *斜* ~~删~~ `码` [链](url)、颜色指令 [color=X]Y[/color]、
 * 白名单 HTML <font color>/<span style="color:">（仅颜色，其余标签按字面量）、
 * JSON/YAML 探测（{ [ 开头 → 整体等宽）。
 * 流式安全：未闭合标记按字面量显示（扫描器天然满足）。
 */
object InlineSpans {

    /** 颜色解析：Android parseColor 支持 #rgb/#rrggbb/#aarrggbb 与常见 CSS 命名色。 */
    private fun parseColor(raw: String): Color? {
        val v = raw.trim()
        if (v.isEmpty()) return null
        return runCatching { Color(android.graphics.Color.parseColor(v)) }.getOrNull()
    }

    /** 内联渲染入口（基础样式由调用方 Text(style=...) 承载，span 仅覆盖差异）。 */
    fun build(text: String, linkColor: Color): AnnotatedString {
        val b = AnnotatedString.Builder()
        scan(text, 0, text.length, b, linkColor, false, false, false, false, null)
        return b.toAnnotatedString()
    }

    /** JSON/YAML 探测（{ [ 开头 → 调用方用等宽小一号基础样式）。 */
    fun isJsonLike(text: String): Boolean {
        val t = text.trimStart()
        return (t.startsWith("{") || t.startsWith("[")) && t.length > 2 &&
            !t.startsWith("[color=") && !Regex("""^\[[^\]]+\]\(""").containsMatchIn(t.take(60))
    }

    private fun scan(
        text: String, from: Int, to: Int, b: AnnotatedString.Builder, linkColor: Color,
        bold: Boolean, italic: Boolean, strike: Boolean, code: Boolean, color: Color?, depth: Int = 0,
    ) {
        if (depth >= 12) {
            b.append(text.substring(from, to))
            return
        }
        var i = from
        val sb = StringBuilder()
        fun flush() {
            if (sb.isEmpty()) return
            b.withStyle(
                SpanStyle(
                    fontWeight = if (bold) FontWeight.Bold else null,
                    fontStyle = if (italic) FontStyle.Italic else null,
                    textDecoration = if (strike) TextDecoration.LineThrough else null,
                    fontFamily = if (code) FontFamily.Monospace else null,
                    color = color ?: Color.Unspecified,
                ),
            ) { append(sb.toString()) }
            sb.setLength(0)
        }
        while (i < to) {
            fun starts(marker: String, ignoreCase: Boolean = false) =
                marker.length <= to - i && text.startsWith(marker, i, ignoreCase)
            when {
                text[i] == '`' && !code -> {
                    val end = text.indexOf('`', i + 1)
                    if (end in (i + 1) until to) {
                        flush(); scan(text, i + 1, end, b, linkColor, bold, italic, strike, true, color, depth + 1)
                        i = end + 1; continue
                    }
                }
                starts("**") -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2 && end <= to - 2) {
                        flush(); scan(text, i + 2, end, b, linkColor, true, italic, strike, code, color, depth + 1)
                        i = end + 2; continue
                    }
                }
                starts("~~") -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end > i + 2 && end <= to - 2) {
                        flush(); scan(text, i + 2, end, b, linkColor, bold, italic, true, code, color, depth + 1)
                        i = end + 2; continue
                    }
                }
                text[i] == '*' || text[i] == '_' -> {
                    val marker = text[i]
                    val end = text.indexOf(marker, i + 1)
                    if (end > i + 1 && end < to && (end + 1 == to || text[end + 1] != marker)) {
                        flush(); scan(text, i + 1, end, b, linkColor, bold, true, strike, code, color, depth + 1)
                        i = end + 1; continue
                    }
                }
                starts("[color=") -> {
                    val close = text.indexOf(']', i)
                    val tagEnd = text.indexOf("[/color]", i)
                    if (close in (i + 1) until to && tagEnd > close && tagEnd <= to - 8) {
                        val c = parseColor(text.substring(i + 7, close))
                        if (c != null) {
                            flush(); scan(text, close + 1, tagEnd, b, linkColor, bold, italic, strike, code, c, depth + 1)
                            i = tagEnd + 8; continue
                        }
                    }
                }
                starts("<font", ignoreCase = true) -> {
                    val close = text.indexOf('>', i)
                    val tagEnd = text.indexOf("</font>", i, ignoreCase = true)
                    if (close in i until to && tagEnd > close && tagEnd <= to - 7) {
                        val attr = text.substring(i, close + 1)
                        val m = Regex("""color\s*=\s*["']?([^"'>\s]+)""", RegexOption.IGNORE_CASE).find(attr)
                        val c = m?.let { parseColor(it.groupValues[1]) }
                        if (c != null) {
                            flush(); scan(text, close + 1, tagEnd, b, linkColor, bold, italic, strike, code, c, depth + 1)
                            i = tagEnd + 7; continue
                        }
                    }
                }
                starts("<span", ignoreCase = true) -> {
                    val close = text.indexOf('>', i)
                    val tagEnd = text.indexOf("</span>", i, ignoreCase = true)
                    if (close in i until to && tagEnd > close && tagEnd <= to - 7) {
                        val attr = text.substring(i, close + 1)
                        val m = Regex("""color\s*:\s*([^;"']+)""", RegexOption.IGNORE_CASE).find(attr)
                        val c = m?.let { parseColor(it.groupValues[1]) }
                        if (c != null) {
                            flush(); scan(text, close + 1, tagEnd, b, linkColor, bold, italic, strike, code, c, depth + 1)
                            i = tagEnd + 7; continue
                        }
                    }
                }
                text[i] == '[' -> {
                    val close = text.indexOf(']', i)
                    if (close in (i + 1) until to - 1 && text[close + 1] == '(') {
                        val urlEnd = text.indexOf(')', close + 1)
                        if (urlEnd > close + 1 && urlEnd < to) {
                            flush()
                            b.withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                                append(text.substring(i + 1, close))
                            }
                            i = urlEnd + 1; continue
                        }
                    }
                }
            }
            // 只有完整且范围内的标记才会 continue；不匹配（包括 [ref:…] 和 JSON）也必须消费字符。
            sb.append(text[i++])
        }
        flush()
    }
}
