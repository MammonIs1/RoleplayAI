package ai.roleplay.ui.components.rendering

import androidx.compose.ui.text.style.TextAlign

/** 语法不成立仍按普通正文处理；超限不可再交给任何 Markdown 解释器。 */
sealed interface TableBlock {
    data object Invalid : TableBlock
    class Ready(val table: ParsedTable) : TableBlock
    class Limited internal constructor(val notice: String, internal val pages: SourcePages) : TableBlock
}

/** 一次消息分段独占；只对成功表格扣布局额度，失败不影响仍能放下的小表。 */
internal class TableMessageBudget {
    companion object {
        // 行含表头，不含分隔行。按补空后的矩形计费，不能只数实际竖线。
        const val MAX_CHARS = 16_384
        const val MAX_ROWS = 128
        const val MAX_COLUMNS = 16
        const val MAX_CELLS = 512
        const val MAX_CELL_CHARS = 512
        const val MAX_BLOCKS = 32 // FoldParser 还要限制只读卡片数
        private val separator = Regex(":?-+:?")
    }

    private var charsLeft = 32_768
    private var rowsLeft = 256
    private var columnsLeft = 128
    private var cellsLeft = 1_024L

    fun take(text: String, lines: List<String>, checkpoint: () -> Unit): TableBlock {
        checkpoint()
        fun limited(reason: String) = TableBlock.Limited("$reason，以下为表格原文。", SourcePages(text, checkpoint))
        fun wide() = limited("表格超过 $MAX_COLUMNS 列或单元格过长")
        fun full() = limited("本条消息的表格排版额度不足")
        if (text.length > MAX_CHARS) return limited("表格原文过长")
        val rows = lines.size - 1
        if (rows < 1) return TableBlock.Invalid
        if (rows > MAX_ROWS) return limited("表格超过 $MAX_ROWS 行")
        if (text.length > charsLeft || rows > rowsLeft) return full()

        val header = cells(lines[0]) ?: return wide()
        val columns = header.size
        val area = columns.toLong() * rows
        if (area > MAX_CELLS) return limited("补齐后的表格超过 $MAX_CELLS 个单元格")
        if (columns > columnsLeft || area > cellsLeft) return full()
        val sep = cells(lines[1]) ?: return wide()
        if (sep.any { !separator.matches(it) }) return TableBlock.Invalid
        val aligns = sep.map {
            when {
                it.startsWith(':') && it.endsWith(':') -> TextAlign.Center
                it.endsWith(':') -> TextAlign.Right
                it.startsWith(':') -> TextAlign.Start
                else -> TextAlign.Unspecified // 仅省略对齐时允许数字列/默认模板接管
            }
        }

        // 即将截掉的尾列也要检查。全表通过后才按表头补空，绝不发布半张表。
        val data = ArrayList<List<String>>(rows - 1)
        for (i in 2 until lines.size) {
            checkpoint()
            data.add(cells(lines[i]) ?: return wide())
        }
        val padded = data.map { row ->
            checkpoint()
            if (row.size == columns) row else List(columns) { row.getOrElse(it) { "" } }
        }
        charsLeft -= text.length
        rowsLeft -= rows
        columnsLeft -= columns
        cellsLeft -= area
        return TableBlock.Ready(ParsedTable(header, aligns, padded))
    }

    /** 不先 split 整行；保留原先的可选首尾竖线、反斜杠转义和空单元格。 */
    private fun cells(line: String): List<String>? {
        val s = line.trim()
        var start = if (s.startsWith('|')) 1 else 0
        val end = if (s.length > start && s.endsWith('|') && !s.endsWith("\\|")) s.length - 1 else s.length
        val result = mutableListOf<String>()
        for (i in start..end) {
            if (i != end && (s[i] != '|' || (i > start && s[i - 1] == '\\'))) continue
            if (result.size >= MAX_COLUMNS || i - start > MAX_CELL_CHARS) return null
            result.add(s.substring(start, i).replace("\\|", "|").trim())
            start = i + 1
        }
        return result
    }
}

/** 兼容单表调用。生产分段使用消息级预算并保留失败类型，不能根据 null 选择 UI 退路。 */
fun parseMarkdownTable(text: String): ParsedTable? {
    if (text.length > TableMessageBudget.MAX_CHARS) return null
    val lines = text.lineSequence().filter { '|' in it }.take(TableMessageBudget.MAX_ROWS + 2).toList()
    return (TableMessageBudget().take(text, lines) {} as? TableBlock.Ready)?.table
}
