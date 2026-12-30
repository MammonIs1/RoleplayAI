package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.domain.rendering.JsxToken

/**
 * T-FOLDSYS F1：消息内容折叠解析器（纯 Kotlin，可单测）。
 *
 * 把 Markdown 内容切成顺序块（FENCE/TABLE/LIST/SECTION/TEXT），按规则表判定自动折叠。
 * 铁律：短消息/短块绝不折叠；ID 稳定（内容哈希+序号，不用可变下标做持久键）。
 */
object FoldParser {

    enum class Kind { FENCE, TABLE, LIST, SECTION, TEXT, CHART, LINK, FILE, JSX }

    data class Segment(
        val id: String,          // seed + ":" + index + ":" + 内容哈希前 8 位
        val kind: Kind,
        val title: String,       // 「代码 · kotlin · 87 行」「表格 · 23 行」等
        val rawText: String,     // 原始文本（复制语义基础，含全部内容）
        val lineCount: Int,
        val autoCollapse: Boolean,
        val previewLines: List<String>, // 折叠态预览（前几行非空内容）
        /** N-5A-1/4（specs/06 §3.1/3.4）：结构派生块身份 seed——
         *  JSX=seed:J{idx}:{结构哈希}；FENCE=seed:F{idx}:{lang}:{行数}；其余=seed:{kind}:{idx}。
         *  流式稳定（文本追加/编辑不改既有块身份）；折叠状态身份基础（N-5A-4）。 */
        val blockSeed: String = "",
        /** N-5A-4（specs/06 §3.5）：JSX 块完成标记——闭合（sawElement 且 balance≤0）=true；
         *  流式中/未闭合=false（控件禁用态，状态无稳定身份可挂）。其余 Kind 恒 true。 */
        val complete: Boolean = true,
    )

    /** 规则表（docs/research/06-folding.md §5）：超出阈值才自动折叠。 */
    const val CODE_MAX_LINES = 40

    /** 自动折叠阈值（行数）——设置页可改（AppSettings.foldCodeLines，启动时同步）。 */
    var codeMaxLines: Int = CODE_MAX_LINES
    const val JSON_MAX_LINES = 40
    const val JSON_MAX_FIELDS = 20
    const val TABLE_MAX_ROWS = 15
    const val LIST_MAX_ITEMS = 20
    const val SECTION_MAX_LINES = 60

    // 允许前导缩进：列表项内缩进的代码围栏（LLM 高频输出）必须识别为围栏，
    // 否则整段代码以纯文本+反引号泄露（用户报告的「嵌套代码块问题」根因之一）。
    private val fenceRegex = Regex("^\\s*(`{3,}|~{3,})\\s*(\\S*)\\s*$")
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val listItemRegex = Regex("^\\s*([-*+]|\\d+[.)])\\s+")
    // 表格分隔行：每格为「可选冒号 + 至少一个 - + 可选冒号」，格间以 | 分隔，首尾 | 可选。
    // 独立 URL 行 → 链接预览卡（行内链接仍走 mikepenz autolink）
    private val linkRegex = Regex("^https?://\\S+$")
    private val tableSeparatorRegex = Regex("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$")
    private val jsonLikeLangs = setOf("json", "json5", "jsonc", "xml", "yaml", "yml")

    // N-1b · JSX 组件块检测（specs/01 原生组件）：行首 <已知标签> 进入组件块，
    // 逐行累积至标签平衡归零（JsxScanner+ComponentRegistry 判定；未闭合取到文尾，
    // 树构建器 PART 16 自动补齐）。注册表外标签（<div> 等）不触发——按普通文本走 Markdown。
    private val jsxStartRegex = Regex("^</?([a-zA-Z][a-zA-Z0-9-]*)")

    // AR-17：块起始=仅开标签。原 ^</?... 也匹配行首孤立闭合标签（</text>——常见 LLM 错误）：
    // consumeJsxBlock 平衡永不 ≥0（sawElement=false）→ 吞掉余下整篇文档当单一 JSX 块（表格/图表/文件卡等全降级丢失）。
    // 孤立闭合标签按普通文本处理（JsxScanner/NativeJsxBlock 内部本有字面量降级）。
    private val jsxOpenStartRegex = Regex("^<([a-zA-Z][a-zA-Z0-9-]*)")

    private fun jsxBlockStarts(line: String): Boolean {
        val m = jsxOpenStartRegex.find(line.trimStart()) ?: return false
        return ComponentRegistry.known(m.groupValues[1])
    }

    // N-5A-1（specs/06 §3.1）：JSX 块结构派生——tag 开合序列+属性名序列（不含属性值/文本内容；
    // 结构变化才改键，流式追加/文本编辑不改既有块身份）。确定性：同结构序列→同键。
    // 诚实边界：属性值含 < > 的畸形 JSX 可能误切（结构派生尽力而为；失配降级=状态不继承，不假装）。
    private val jsxStructRegex = Regex("<(/?)([a-zA-Z][a-zA-Z0-9-]*)((?:\\s+[a-zA-Z][a-zA-Z0-9-]*\\s*=)*)")
    private val jsxAttrNameRegex = Regex("[a-zA-Z][a-zA-Z0-9-]*")

    private fun jsxStructureKey(text: String): String {
        val sb = StringBuilder()
        for (m in jsxStructRegex.findAll(text)) {
            val closing = m.groupValues[1] == "/"
            val tag = m.groupValues[2]
            val attrs = jsxAttrNameRegex.findAll(m.groupValues[3]).joinToString(",") { it.value }
            if (sb.isNotEmpty()) sb.append('|')
            sb.append(if (closing) "/" else "").append(tag)
            if (attrs.isNotEmpty()) sb.append(':').append(attrs)
        }
        return sb.toString()
    }

    /**
     * 累积 JSX 块：返回（块行, 首标签）。
     * 平衡判定：每吞下一行**之前**先检查已累积内容——已平衡（sawElement 且 balance≤0）
     * 即止，避免吞掉相邻的下一个块（单行平衡块各自独立）。块短，逐行重扫 O(n²) 可忽略。
     */
    private fun consumeJsxBlock(lines: List<String>, start: Int): Pair<List<String>, String> {
        val buf = mutableListOf(lines[start])
        var i = start + 1
        while (i < lines.size) {
            val (balance, sawElement) = jsxBlockBalance(buf)
            if (sawElement && balance <= 0) break
            buf.add(lines[i])
            i++
        }
        val firstTag = jsxStartRegex.find(buf.first().trimStart())?.groupValues?.get(1) ?: "component"
        return buf to firstTag
    }

    /** 已累积内容的标签平衡：（开-闭 计数, 是否见过元素）。 */
    private fun jsxBlockBalance(buf: List<String>): Pair<Int, Boolean> {
        // AR-29②（GPT-6.3 Astra 实测）：栈式标签匹配——原纯计数不校验闭合标签匹配栈顶，
        // 错闭（如 <form><div></span></form>）仍 balance=0 → complete=true 误判（控件在破损结构上启用）。
        // 栈式：闭合标签须匹配栈顶才弹栈；错闭/未闭合 → 未完成（控件禁用，诚实方向）。
        val stack = ArrayDeque<String>()
        var sawElement = false
        var mismatched = false
        for (t in JsxScanner.scan(buf.joinToString("\n"), ComponentRegistry.classifier())) {
            when (t) {
                is JsxToken.Element -> {
                    sawElement = true
                    if (!t.selfClosing) stack.addLast(t.tag)
                }
                is JsxToken.ElementClose -> {
                    if (stack.isNotEmpty() && stack.last() == t.tag) stack.removeLast()
                    else mismatched = true // 错闭：不匹配栈顶（不静默吞）
                }
                else -> {}
            }
        }
        // 良构=栈空且无错闭 → balance 0（complete）；否则正值（未完成）。调用方判 balance<=0。
        val balance = if (stack.isEmpty() && !mismatched) 0 else stack.size + 1
        return balance to sawElement
    }

    fun parse(content: String, seed: String): List<Segment> {
        val lines = content.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MutableList<String>>()
        val blockKinds = mutableListOf<Char>() // F/T/L/X(普通)
        val blockMeta = mutableListOf<Pair<String, Int>>() // lang / headingText

        var i = 0
        fun flushText() {
            // 普通文本累积在调用方处理（这里按行归类即可）
        }
        var textBuf = mutableListOf<String>()
        fun flushTextBuf() {
            if (textBuf.isNotEmpty()) {
                blocks.add(textBuf); blockKinds.add('X'); blockMeta.add("0" to 0); textBuf = mutableListOf()
            }
        }
        while (i < lines.size) {
            val line = lines[i]
            val fence = fenceRegex.find(line)
            when {
                jsxBlockStarts(line) -> {
                    flushTextBuf()
                    val (buf, _) = consumeJsxBlock(lines, i)
                    blocks.add(buf.toMutableList()); blockKinds.add('J'); blockMeta.add("0" to 0)
                    i += buf.size
                }
                fence != null -> {
                    flushTextBuf()
                    val lang = fence.groupValues[2].lowercase()
                    val buf = mutableListOf(line)
                    i++
                    while (i < lines.size) {
                        buf.add(lines[i])
                        val close = fenceRegex.find(lines[i])
                        if (close != null && close.groupValues[1].length >= fence.groupValues[1].length) { i++; break }
                        i++
                    }
                    blocks.add(buf)
                    // chart/file 围栏按 lang 标记（JSON 合法性渲染侧验证，非法降级代码块）
                    blockKinds.add(when (lang) { "chart" -> 'C'; "file" -> 'D'; else -> 'F' })
                    blockMeta.add(lang to 0)
                }
                headingRegex.matches(line) -> {
                    // 章节：找到下一个同级或更高级标题的边界
                    val m = headingRegex.find(line)!!
                    val level = m.groupValues[1].length
                    var end = i + 1
                    while (end < lines.size) {
                        val next = headingRegex.find(lines[end])
                        if (next != null && next.groupValues[1].length <= level) break
                        end++
                    }
                    val body = lines.subList(i + 1, end)
                    // 09-render-bugs P0 修复：章节体含结构化内容（表格/围栏/列表）时，
                    // 不再整体吞成 SECTION（会把表格折叠隐藏）——只出标题行，主体交主循环逐块解析。
                    // AR-29①（GPT-6.3 Astra 实测）：JSX 组件块同为结构化内容——原漏检致含 JSX 长章节
                    // （>60 行、无围栏/列表/表格）整体变 SECTION，内嵌 JSX 降级为文本渲染。
                    val bodyHasStructured = body.any { l ->
                        fenceRegex.containsMatchIn(l) || listItemRegex.containsMatchIn(l) ||
                            l.trimStart().startsWith("|") || jsxBlockStarts(l)
                    }
                    if (!bodyHasStructured && body.size > SECTION_MAX_LINES) {
                        // 纯长 prose 章节 → SECTION 折叠
                        val buf = mutableListOf(line)
                        buf.addAll(body)
                        i = end
                        blocks.add(buf); blockKinds.add('S'); blockMeta.add(m.groupValues[2].trim() to level)
                    } else {
                        textBuf.add(line); i++
                    }
                }
                // 09-render-bugs P1 修复：放宽表格起始（前导 | 可选，GFM 合法）；
                // 分隔行正则收紧（每格必须是 - 加可选冒号，拒绝纯空白/纯竖线误判）。
                line.contains("|") && i + 1 < lines.size && tableSeparatorRegex.containsMatchIn(lines[i + 1].trim()) -> {
                    flushTextBuf()
                    val buf = mutableListOf<String>()
                    while (i < lines.size && lines[i].contains("|")) { buf.add(lines[i]); i++ }
                    blocks.add(buf); blockKinds.add('T'); blockMeta.add("0" to 0)
                }
                linkRegex.matches(line.trim()) -> {
                    flushTextBuf()
                    blocks.add(mutableListOf(line.trim())); blockKinds.add('K'); blockMeta.add("0" to 0)
                    i++
                }
                listItemRegex.containsMatchIn(line) -> {
                    flushTextBuf()
                    val buf = mutableListOf<String>()
                    while (i < lines.size && (listItemRegex.containsMatchIn(lines[i]) || (buf.isNotEmpty() && lines[i].isBlank() == false && lines[i].startsWith("    ")))) {
                        buf.add(lines[i]); i++
                    }
                    blocks.add(buf); blockKinds.add('L'); blockMeta.add("0" to 0)
                }
                else -> { textBuf.add(line); i++ }
            }
        }
        flushTextBuf()

        // 生成 Segment + 折叠判定
        val out = mutableListOf<Segment>()
        blocks.forEachIndexed { idx, buf ->
            val kindChar = blockKinds[idx]
            val (metaA, metaB) = blockMeta[idx]
            val text = buf.joinToString("\n")
            val lineCount = buf.size
            val hash = text.hashCode().toString().let { if (it.startsWith("-")) it.drop(1) else it }.take(8)
            val id = "$seed:$idx:$hash"
            when (kindChar) {
                'F' -> {
                    val lang = metaA.ifBlank { "text" }
                    val bodyLines = lineCount - 2 // 去围栏行（近似）
                    val fields = if (lang in jsonLikeLangs) buf.count { Regex("\"[^\"]+\"\\s*:").containsMatchIn(it) } else 0
                    val collapse = when {
                        lang in jsonLikeLangs -> bodyLines > JSON_MAX_LINES || fields > JSON_MAX_FIELDS
                        else -> bodyLines > codeMaxLines
                    }
                    // N-5A-4（specs/06 §3.4）：代码块折叠身份=blockSeed 派生（跨消息不共享+流式稳定）
                    val blockSeed = "$seed:F$idx:$lang:$lineCount"
                    val closed = buf.size >= 2 && fenceRegex.containsMatchIn(buf.last())
                    val unclosedTag = if (closed) "" else " · 未闭合"
                    val title = if (lang in jsonLikeLangs)
                        "结构化数据 · $lang · ${if (fields > 0) "$fields 字段 · " else ""}$lineCount 行$unclosedTag"
                        else "代码 · $lang · $lineCount 行$unclosedTag"
                    // 围栏预览跳过首尾围栏行（视觉审查：预览首行暴露 ```lang）
                    out += Segment(id, Kind.FENCE, title, text, lineCount, collapse, previewOf(buf.drop(1).dropLast(1)), blockSeed = blockSeed)
                }
                'T' -> {
                    val rows = (lineCount - 1).coerceAtLeast(0)
                    out += Segment(id, Kind.TABLE, "表格 · $rows 行", text, lineCount, rows > TABLE_MAX_ROWS, previewOf(buf))
                }
                'L' -> {
                    val items = buf.count { listItemRegex.containsMatchIn(it) }
                    out += Segment(id, Kind.LIST, "列表 · $items 项", text, lineCount, items > LIST_MAX_ITEMS, previewOf(buf))
                }
                'S' -> {
                    val heading = metaA
                    val bodyLines = (lineCount - 1).coerceAtLeast(0)
                    // 长章节才折叠；短章节交回普通渲染（标题由渲染器处理）
                    if (bodyLines > SECTION_MAX_LINES) {
                        out += Segment(id, Kind.SECTION, "章节 · $heading · $lineCount 行", text, lineCount, true, previewOf(buf.drop(1)))
                    } else {
                        out += Segment(id, Kind.TEXT, "", text, lineCount, false, emptyList())
                    }
                }
                'C' -> {
                    val ct = Regex(""""type"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1).orEmpty()
                    out += Segment(id, Kind.CHART, if (ct.isNotEmpty()) "图表 · $ct" else "图表", text, lineCount, false, emptyList())
                }
                'D' -> {
                    val fn = Regex(""""name"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1).orEmpty()
                    out += Segment(id, Kind.FILE, if (fn.isNotEmpty()) "文件 · $fn" else "交付文件", text, lineCount, false, emptyList())
                }
                'K' -> out += Segment(id, Kind.LINK, "链接", text, lineCount, false, emptyList(), blockSeed = "$seed:K$idx")
                'J' -> {
                    // N-5A-1（specs/06 §3.1）：结构派生 blockSeed——tag 序列+属性名序列（文本无关，流式追加稳定）
                    val structHash = jsxStructureKey(text).hashCode().toString()
                        .let { if (it.startsWith("-")) it.drop(1) else it }.take(8)
                    // N-5A-4（specs/06 §3.5）：完成标记——sawElement 且 balance≤0（闭合）；流式中/未闭合=false
                    val (balance, sawElement) = jsxBlockBalance(buf)
                    val complete = sawElement && balance <= 0
                    out += Segment(id, Kind.JSX, "组件", text, lineCount, false, emptyList(),
                        blockSeed = "$seed:J$idx:$structHash", complete = complete)
                }
                else -> out += Segment(id, Kind.TEXT, "", text, lineCount, false, emptyList(), blockSeed = "$seed:X$idx")
            }
        }
        return out
    }

    private fun previewOf(lines: List<String>): List<String> =
        lines.firstOrNull()?.let { listOf(it) } ?: emptyList()
}
