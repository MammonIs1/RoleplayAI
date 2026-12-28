package ai.roleplay.domain.rendering

/**
 * N-0 · JsxScanner —— ChatGPT 风格原生内容输出规范
 * （docs/specs/01-chatgpt-native-output-v1.0.md）的 JSX 风格标签扫描层。
 *
 * 职责与边界（MASTER_TASKS §3.8-C N-0）：
 * - 纯 Kotlin 零依赖：字符级单遍扫描，输出扁平 token 流（元素树构建 = N-1 注册表层职责）。
 * - 流式安全（规范 PART 16）：不完整语法一律降级为字面文本——未闭合标签、未闭合属性字符串、
 *   EOF 截断的表达式都不丢内容；扫描器无状态，调用方随流增长重复全量重扫即可增量解析
 *   （与现有 FoldParser/100ms 节流管线同模式），最终一次扫描产出完整 token。
 * - 注册表外标签降级（规范 PART 17.11/17.12 + PART 18）：[JsxTagClassifier] 不认的标签
 *   整体降级为字面文本，绝不静默当成可信组件。
 * - `<escape>` 为保留协议组件（规范 PART 2.3）：内容直通为字面文本直到 `</escape>`，
 *   内部不做标签解析——`pH<escape><</escape>7.3` 因此能安全表达字面小于号。
 *
 * 集成契约（N-1/N-5 消费方必读）：
 * - 扫描器是上下文无关的：不识别 Markdown 围栏代码块。调用方（FoldParser Kind 路由）
 *   必须保证传入内容不含需要原样保留的代码块正文（FENCE 段不得经过本扫描器），
 *   否则围栏内的示例标签会被分词（降级路径下仍为字面文本，不丢内容，但 token 边界失真）。
 * - token 的 start/end 为原字符串下标（end -exclusive）；N-5 组件身份/状态持久可由其派生。
 * - 完备性：token 按位置有序、互不重叠；降级/字面区域全部由 Text token 覆盖，
 *   任何输入扫描后无字符丢失（Text.raw 拼接 + 各 token 区间可还原原文）。
 * - 已知的刻意宽松：注释 `{/*…*/}` 内含花括号时按括号配对截断（病态输入，v1 不处理）；
 *   降级路径以第一个 `>` 为界（属性字符串内的 `>` 会截短降级区间，区域仍全为字面文本，无损）。
 */

/** 标签注册表判定（N-0 提供机制，N-1 注入真实注册表；测试注入轻量集合）。 */
fun interface JsxTagClassifier {
    fun isKnown(tag: String): Boolean
}

/** 属性值形态：静态字符串 / {表达式} / 裸属性（布尔简写 = true，规范 PART 2.2）。 */
sealed class JsxAttrValue {
    data class Static(val text: String) : JsxAttrValue()
    data class Expr(val raw: String) : JsxAttrValue()
    data object Bare : JsxAttrValue()
}

data class JsxAttr(val name: String, val value: JsxAttrValue)

/** 扁平 token 流（元素树构建 = N-1；本层只做诚实分词 + 安全降级）。 */
sealed class JsxToken {
    abstract val start: Int
    abstract val end: Int

    data class Text(override val start: Int, override val end: Int, val raw: String) : JsxToken()

    data class Element(
        override val start: Int,
        override val end: Int,
        val tag: String,
        val attrs: List<JsxAttr>,
        val selfClosing: Boolean,
    ) : JsxToken()

    data class ElementClose(override val start: Int, override val end: Int, val tag: String) : JsxToken()

    /** {表达式}；isComment=true 为 {/*…*/}（渲染器应忽略）。raw 不含外层花括号。 */
    data class Expression(
        override val start: Int,
        override val end: Int,
        val raw: String,
        val isComment: Boolean,
    ) : JsxToken()
}

object JsxScanner {

    private const val ESCAPE_TAG = "escape"
    private const val ESCAPE_CLOSE = "</escape>"

    fun scan(content: String, classifier: JsxTagClassifier): List<JsxToken> {
        if (content.isEmpty()) return emptyList()
        val n = content.length
        val out = mutableListOf<JsxToken>()
        var i = 0
        var textStart = -1

        fun flush() {
            if (textStart >= 0) {
                out += JsxToken.Text(textStart, i, content.substring(textStart, i))
                textStart = -1
            }
        }

        while (i < n) {
            when (val c = content[i]) {
                '<' -> when (val r = scanTag(content, i, classifier)) {
                    is TagScan.Tag -> {
                        flush()
                        out += r.token
                        i = r.end
                    }
                    is TagScan.Escape -> {
                        flush()
                        if (r.contentEnd > r.contentStart) {
                            out += JsxToken.Text(r.contentStart, r.contentEnd, content.substring(r.contentStart, r.contentEnd))
                        }
                        i = r.end
                    }
                    is TagScan.Demoted -> {
                        flush()
                        out += JsxToken.Text(r.start, r.end, content.substring(r.start, r.end))
                        i = r.end
                    }
                    TagScan.NotATag -> {
                        if (textStart < 0) textStart = i
                        i++
                    }
                }
                '{' -> {
                    val expr = scanExpression(content, i)
                    if (expr != null) {
                        flush()
                        out += expr
                        i = expr.end
                    } else {
                        if (textStart < 0) textStart = i
                        i++
                    }
                }
                else -> {
                    if (textStart < 0) textStart = i
                    i++
                }
            }
        }
        flush()
        return out
    }

    // ---- 标签扫描 ----

    private sealed interface TagScan {
        /** 良构且注册表已知的开/闭/自闭合标签。 */
        data class Tag(val token: JsxToken, val end: Int) : TagScan

        /** `<escape>内容</escape>`：内容直通字面文本（contentStart..contentEnd），end 为闭标签之后。 */
        data class Escape(val contentStart: Int, val contentEnd: Int, val end: Int) : TagScan

        /** `<` 后不是合法标签名起始（如 `<3`、`< b`、`<>`）——`<` 按字面文本，继续扫描。 */
        object NotATag : TagScan

        /** 未知标签或畸形标签——[start, end) 整体降级字面文本（end 为第一个 `>` 之后或文尾）。 */
        data class Demoted(val start: Int, val end: Int) : TagScan
    }

    private fun scanTag(content: String, i: Int, classifier: JsxTagClassifier): TagScan {
        val n = content.length
        var j = i + 1
        if (j >= n) return TagScan.Demoted(i, n) // 文尾孤立 `<` → 字面

        val isClose = content[j] == '/'
        if (isClose) j++

        val nameStart = j
        if (j >= n || !isNameStart(content[j])) return TagScan.NotATag
        while (j < n && isNameChar(content[j])) j++
        val name = content.substring(nameStart, j)

        while (j < n && content[j].isWhitespace()) j++

        if (isClose) {
            return if (j < n && content[j] == '>') {
                val end = j + 1
                if (classifier.isKnown(name)) TagScan.Tag(JsxToken.ElementClose(i, end, name), end)
                else TagScan.Demoted(i, end)
            } else {
                demoteToAngle(content, i)
            }
        }

        // `<escape>` 为保留协议组件，先于注册表判定；仅接受裸开标签 `<escape>`。
        if (name == ESCAPE_TAG) {
            if (j < n && content[j] == '>') {
                val openEnd = j + 1
                val idx = content.indexOf(ESCAPE_CLOSE, openEnd)
                return if (idx < 0) TagScan.Demoted(i, n) // 未闭合 → 整体字面（流式安全）
                else TagScan.Escape(openEnd, idx, idx + ESCAPE_CLOSE.length)
            }
            return demoteToAngle(content, i)
        }

        if (!classifier.isKnown(name)) return demoteToAngle(content, i)

        // 已知标签：逐属性扫描
        val attrs = mutableListOf<JsxAttr>()
        while (true) {
            while (j < n && content[j].isWhitespace()) j++
            if (j >= n) return demoteToAngle(content, i) // 未闭合（流式截断）→ 字面
            val c = content[j]
            if (c == '>') return TagScan.Tag(JsxToken.Element(i, j + 1, name, attrs, false), j + 1)
            if (c == '/') {
                return if (j + 1 < n && content[j + 1] == '>') {
                    TagScan.Tag(JsxToken.Element(i, j + 2, name, attrs, true), j + 2)
                } else {
                    demoteToAngle(content, i)
                }
            }
            if (!isAttrNameStart(c)) return demoteToAngle(content, i)

            val anStart = j
            while (j < n && isAttrNameChar(content[j])) j++
            val attrName = content.substring(anStart, j)

            while (j < n && content[j].isWhitespace()) j++
            if (j < n && content[j] == '=') {
                j++
                while (j < n && content[j].isWhitespace()) j++
                if (j >= n) return demoteToAngle(content, i)
                val value = scanAttrValue(content, j) { end -> j = end }
                    ?: return demoteToAngle(content, i)
                attrs += JsxAttr(attrName, value)
            } else {
                attrs += JsxAttr(attrName, JsxAttrValue.Bare) // 裸属性 = true
            }
        }
    }

    /** 从 [from] 起扫描属性值；成功时通过 [moveTo] 回传新位置，失败（畸形/未闭合）返回 null。 */
    private fun scanAttrValue(content: String, from: Int, moveTo: (Int) -> Unit): JsxAttrValue? {
        val n = content.length
        val quote = content[from]
        if (quote == '"' || quote == '\'') {
            var j = from + 1
            val sb = StringBuilder()
            while (j < n) {
                val ch = content[j]
                if (ch == '\\' && j + 1 < n) {
                    sb.append(content[j + 1])
                    j += 2
                    continue
                }
                if (ch == quote) {
                    moveTo(j + 1)
                    return JsxAttrValue.Static(sb.toString())
                }
                sb.append(ch)
                j++
            }
            return null // 字符串未闭合
        }
        if (quote == '{') {
            val end = matchBrace(content, from) ?: return null
            moveTo(end)
            return JsxAttrValue.Expr(content.substring(from + 1, end - 1))
        }
        return null // `=` 后非法字符
    }

    // ---- 表达式扫描 ----

    private fun scanExpression(content: String, i: Int): JsxToken.Expression? {
        val end = matchBrace(content, i) ?: return null
        val raw = content.substring(i + 1, end - 1)
        return JsxToken.Expression(i, end, raw, raw.trimStart().startsWith("/*"))
    }

    /** 花括号配对（字符串感知：引号内的 { } 不计数，反斜杠转义生效）。返回匹配 `}` 的下一位，未闭合返回 null。 */
    private fun matchBrace(content: String, openIdx: Int): Int? {
        var j = openIdx + 1
        var depth = 1
        var quote = '\u0000'
        while (j < content.length) {
            val c = content[j]
            if (quote != '\u0000') {
                when {
                    c == '\\' -> j++ // 转义：跳过下一字符（即使是引号/花括号）
                    c == quote -> quote = '\u0000'
                }
            } else when (c) {
                '"', '\'' -> quote = c
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return j + 1
                }
            }
            j++
        }
        return null
    }

    // ---- 降级路径 ----

    /** 从 [start]（`<` 处）降级到第一个 `>` 之后；无 `>` 则到文尾。 */
    private fun demoteToAngle(content: String, start: Int): TagScan.Demoted {
        val idx = content.indexOf('>', start)
        return TagScan.Demoted(start, if (idx < 0) content.length else idx + 1)
    }

    // ---- 字符类 ----

    private fun isNameStart(c: Char) = Character.isLetter(c) || c == '_' || c == '$'
    private fun isNameChar(c: Char) = Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == '$'
    private fun isAttrNameStart(c: Char) = Character.isLetter(c) || c == '_' || c == '$'
    private fun isAttrNameChar(c: Char) = Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == ':' || c == '$'
}