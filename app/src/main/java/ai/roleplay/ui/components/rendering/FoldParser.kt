package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxMessageBudget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * T-FOLDSYS F1：消息内容折叠解析器（纯 Kotlin，可单测）。
 *
 * 把 Markdown 内容切成顺序块（FENCE/TABLE/LIST/SECTION/TEXT），按规则表判定自动折叠。
 * 铁律：短消息/短块绝不折叠；交互身份用 blockSeed，不用随文本变化的内容标识 id。
 */
object FoldParser {

    enum class Kind { FENCE, TABLE, LIST, SECTION, TEXT, CHART, LINK, FILE, JSX }

    data class Segment(
        val id: String,          // 供复制反馈等识别内容变化，非状态键
        val kind: Kind,
        val title: String,       // 「代码 · kotlin · 87 行」「表格 · 23 行」等
        val rawText: String,     // 原始文本（复制语义基础，含全部内容）
        val lineCount: Int,
        val autoCollapse: Boolean,
        val previewLines: List<String>, // 折叠态预览（前几行非空内容）
        /** AR-22：版本内以块起始行定位，不随前面分段数量、当前块长度或内容增长而漂移。 */
        val blockSeed: String = "",
        val jsx: JsxBlock? = null,
        val table: TableBlock? = null,
    ) {
        /** 流式未闭合、错闭或预算不足时不允许交互。 */
        val complete: Boolean get() = kind != Kind.JSX || (jsx as? JsxBlock.Parsed)?.complete == true
    }

    /** 规则表（docs/research/06-folding.md §5）：超出阈值才自动折叠。 */
    const val CODE_MAX_LINES = 40

    /** 设置变更驱动可见消息换代；工作线程只读发起时传入的 Int，不在每个代码块重读。 */
    var codeMaxLines by mutableIntStateOf(CODE_MAX_LINES)
    const val JSON_MAX_LINES = 40
    const val JSON_MAX_FIELDS = 20
    const val TABLE_MAX_ROWS = 15
    const val LIST_MAX_ITEMS = 20
    const val SECTION_MAX_LINES = 60

    // 允许前导缩进：列表项内缩进的代码围栏（LLM 高频输出）必须识别为围栏，
    // 否则整段代码以纯文本+反引号泄露（用户报告的「嵌套代码块问题」根因之一）。
    // info string 可以有多个词。只识别首词会把真正的闭栏误判为下一次开栏，吞掉后面的正文引用。
    private val fenceRegex = Regex("^\\s*(`{3,}|~{3,})(.*)$")
    private fun fenceStart(line: String): MatchResult? = fenceRegex.find(line)?.takeUnless {
        it.groupValues[1][0] == '`' && '`' in it.groupValues[2]
    }

    private fun fenceCloses(line: String, opening: String): Boolean {
        val marker = line.trim()
        return marker.length >= opening.length && marker.all { it == opening[0] }
    }
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val listItemRegex = Regex("^\\s*([-*+]|\\d+[.)])\\s+")
    // 表格分隔行：每格为「可选冒号 + 至少一个 - + 可选冒号」，格间以 | 分隔，首尾 | 可选。
    // 独立 URL 行 → 链接预览卡（行内链接仍走 mikepenz autolink）
    private val linkRegex = Regex("^https?://\\S+$")
    private val separatorCell = Regex("\\s*:?-+:?\\s*")
    private val jsonField = Regex("\"[^\"]+\"\\s*:")
    private val jsonLikeLangs = setOf("json", "json5", "jsonc", "xml", "yaml", "yml")

    // AR-17：仅行首已知的开标签触发；孤立闭合标签不能吞掉余文。
    private val jsxOpenStartRegex = Regex("^<([a-zA-Z][a-zA-Z0-9-]*)")

    private fun jsxBlockStarts(line: String): Boolean {
        val m = jsxOpenStartRegex.find(line.trimStart()) ?: return false
        return ComponentRegistry.known(m.groupValues[1])
    }

    // 不让正则引擎为每一列递归一层；只去掉可选的首尾竖线，内部空列仍不合法。
    private fun isSeparator(line: String, checkpoint: () -> Unit): Boolean =
        line.trim().removePrefix("|").removeSuffix("|").splitToSequence('|').all {
            checkpoint()
            separatorCell.matches(it)
        }

    fun parse(
        content: String,
        seed: String,
        maxCodeLines: Int = codeMaxLines,
        checkpoint: () -> Unit = {},
    ): List<Segment> {
        checkpoint()
        // 按 LF 分段（不把孤立 CR 当换行）。流式替换/移出组合时允许中途取消。
        val lines = content.splitToSequence('\n').map { line ->
            checkpoint()
            line
        }.toMutableList()
        val blocks = mutableListOf<List<String>>()
        val blockKinds = mutableListOf<Char>() // F/T/L/X(普通)
        val blockMeta = mutableListOf<Pair<String, Int>>() // lang / headingText
        // JSX 和表格偏移指向输入原串，避免原文回退时丢失 CRLF。其他 Markdown 沿用归一化行。
        val starts = IntArray(lines.size)
        for (line in 1 until lines.size) {
            checkpoint()
            val previous = lines[line - 1]
            starts[line] = starts[line - 1] + previous.length + 1
            if (previous.endsWith('\r')) lines[line - 1] = previous.dropLast(1)
        }
        val jsxBudget = JsxMessageBudget()
        val jsxBlocks = mutableMapOf<Int, JsxBlock>()
        val tableBudget = TableMessageBudget()
        var tableCount = 0
        fun tableStarts(at: Int) = at + 1 < lines.size && '|' in lines[at] &&
            '|' in lines[at + 1] && isSeparator(lines[at + 1], checkpoint)

        var i = 0
        var textBuf = mutableListOf<String>()
        fun flushTextBuf() {
            if (textBuf.isNotEmpty()) {
                blocks.add(textBuf); blockKinds.add('X'); blockMeta.add("0" to 0); textBuf = mutableListOf()
            }
        }
        while (i < lines.size) {
            checkpoint()
            val line = lines[i]
            val fence = fenceStart(line)
            when {
                jsxBlockStarts(line) -> {
                    flushTextBuf()
                    val first = i
                    val block = jsxBudget.take(content, starts[first], line.length)
                    jsxBlocks[blocks.size] = block
                    val end = starts[first] + block.length
                    do { checkpoint(); i++ } while (i < lines.size && (starts[i] < end || end == content.length))
                    blocks.add(lines.subList(first, i)); blockKinds.add('J'); blockMeta.add("0" to 0)
                }
                fence != null -> {
                    flushTextBuf()
                    val opening = fence.groupValues[1]
                    val info = fence.groupValues[2].trim().lowercase()
                    val lang = info.takeWhile { !it.isWhitespace() }
                    val buf = mutableListOf(line)
                    i++
                    while (i < lines.size) {
                        checkpoint()
                        val next = lines[i++]
                        buf.add(next)
                        if (fenceCloses(next, opening)) break
                    }
                    blocks.add(buf)
                    // chart/file 围栏按 lang 标记（JSON 合法性渲染侧验证，非法降级代码块）
                    blockKinds.add(when (info) { "chart" -> 'C'; "file" -> 'D'; else -> 'F' })
                    blockMeta.add(lang to 0)
                }
                headingRegex.matches(line) -> {
                    // 章节：找到下一个同级或更高级标题的边界
                    val m = headingRegex.find(line)!!
                    val level = m.groupValues[1].length
                    var end = i + 1
                    while (end < lines.size) {
                        checkpoint()
                        val next = headingRegex.find(lines[end])
                        if (next != null && next.groupValues[1].length <= level) break
                        end++
                    }
                    val body = lines.subList(i + 1, end)
                    // 09-render-bugs P0 修复：章节体含结构化内容（表格/围栏/列表）时，
                    // 不再整体吞成 SECTION（会把表格折叠隐藏）——只出标题行，主体交主循环逐块解析。
                    // AR-29①（GPT-6.3 Astra 实测）：JSX 组件块同为结构化内容——原漏检致含 JSX 长章节
                    // （>60 行、无围栏/列表/表格）整体变 SECTION，内嵌 JSX 降级为文本渲染。
                    val bodyHasStructured = (i + 1 until end).any { index ->
                        checkpoint()
                        val l = lines[index]
                        fenceStart(l) != null || listItemRegex.containsMatchIn(l) ||
                            l.trimStart().startsWith("|") || tableStarts(index) || jsxBlockStarts(l)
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
                tableStarts(i) -> {
                    flushTextBuf()
                    if (++tableCount > TableMessageBudget.MAX_BLOCKS) {
                        // 受限提示也有 UI 成本；极多小表时用一张可逐页取回的原文卡收尾。
                        blocks.add(lines.subList(i, lines.size)); blockKinds.add('R'); blockMeta.add("0" to 0)
                        break
                    }
                    val first = i
                    while (i < lines.size && '|' in lines[i]) { checkpoint(); i++ }
                    blocks.add(lines.subList(first, i)); blockKinds.add('T'); blockMeta.add("0" to 0)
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
                        checkpoint()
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
        var lineStart = 0
        blocks.forEachIndexed { idx, buf ->
            checkpoint()
            val kindChar = blockKinds[idx]
            val (metaA, metaB) = blockMeta[idx]
            val jsx = jsxBlocks[idx]
            val lineCount = buf.size
            val text = when {
                jsx != null -> content.substring(starts[lineStart], starts[lineStart] + jsx.length)
                kindChar == 'T' || kindChar == 'R' ->
                    content.substring(starts[lineStart], starts[lineStart + lineCount - 1] + buf.last().length)
                else -> buf.joinToString("\n")
            }
            val anchor = "$seed:$kindChar$lineStart"
            lineStart += lineCount
            val hash = text.hashCode().toString().let { if (it.startsWith("-")) it.drop(1) else it }.take(8)
            val id = "$seed:$idx:$hash"
            when (kindChar) {
                'F' -> {
                    val lang = metaA.ifBlank { "text" }
                    val bodyLines = lineCount - 2 // 去围栏行（近似）
                    val fields = if (lang in jsonLikeLangs) buf.count { checkpoint(); jsonField.containsMatchIn(it) } else 0
                    val collapse = when {
                        lang in jsonLikeLangs -> bodyLines > JSON_MAX_LINES || fields > JSON_MAX_FIELDS
                        else -> bodyLines > maxCodeLines
                    }
                    // N-5A-4（specs/06 §3.4）：代码块折叠身份=blockSeed 派生（跨消息不共享+流式稳定）
                    val blockSeed = "$anchor:$lang"
                    val closed = buf.size >= 2 && fenceCloses(buf.last(), fenceStart(buf.first())!!.groupValues[1])
                    val unclosedTag = if (closed) "" else " · 未闭合"
                    val title = if (lang in jsonLikeLangs)
                        "结构化数据 · $lang · ${if (fields > 0) "$fields 字段 · " else ""}$lineCount 行$unclosedTag"
                        else "代码 · $lang · $lineCount 行$unclosedTag"
                    // 围栏预览跳过首尾围栏行（视觉审查：预览首行暴露 ```lang）
                    out += Segment(id, Kind.FENCE, title, text, lineCount, collapse, previewOf(buf.drop(1).dropLast(1)), blockSeed = blockSeed)
                }
                'T', 'R' -> {
                    val table = if (kindChar == 'T') tableBudget.take(text, buf, checkpoint)
                    else TableBlock.Limited("表格过多，从这里起按原文显示。", SourcePages(text, checkpoint))
                    val rows = (lineCount - 1).coerceAtLeast(0)
                    out += Segment(id, Kind.TABLE, "表格 · $rows 行", text, lineCount,
                        table is TableBlock.Ready && rows > TABLE_MAX_ROWS,
                        if (table is TableBlock.Ready) previewOf(buf) else emptyList(), anchor, table = table)
                }
                'L' -> {
                    val items = buf.count { checkpoint(); listItemRegex.containsMatchIn(it) }
                    out += Segment(id, Kind.LIST, "列表 · $items 项", text, lineCount, items > LIST_MAX_ITEMS, previewOf(buf), anchor)
                }
                'S' -> {
                    val heading = metaA
                    val bodyLines = (lineCount - 1).coerceAtLeast(0)
                    // 长章节才折叠；短章节交回普通渲染（标题由渲染器处理）
                    if (bodyLines > SECTION_MAX_LINES) {
                        out += Segment(id, Kind.SECTION, "章节 · $heading · $lineCount 行", text, lineCount, true, previewOf(buf.drop(1)), anchor)
                    } else {
                        out += Segment(id, Kind.TEXT, "", text, lineCount, false, emptyList(), anchor)
                    }
                }
                'C' -> {
                    val ct = Regex(""""type"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1).orEmpty()
                    out += Segment(id, Kind.CHART, if (ct.isNotEmpty()) "图表 · $ct" else "图表", text, lineCount, false, emptyList(), anchor)
                }
                'D' -> {
                    val fn = Regex(""""name"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1).orEmpty()
                    out += Segment(id, Kind.FILE, if (fn.isNotEmpty()) "文件 · $fn" else "交付文件", text, lineCount, false, emptyList(), anchor)
                }
                'K' -> out += Segment(id, Kind.LINK, "链接", text, lineCount, false, emptyList(), anchor)
                'J' -> {
                    val structHash = (jsx as? JsxBlock.Parsed)?.structureHash ?: "literal"
                    out += Segment(id, Kind.JSX, "组件", text, lineCount, false, emptyList(),
                        blockSeed = "$anchor:$structHash", jsx = jsx)
                }
                else -> out += Segment(id, Kind.TEXT, "", text, lineCount, false, emptyList(), anchor)
            }
        }
        return out
    }

    private fun previewOf(lines: List<String>): List<String> =
        lines.firstOrNull()?.let { listOf(it) } ?: emptyList()
}
