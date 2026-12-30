package ai.roleplay.ui.components.rendering

import java.text.Bidi
import java.text.BreakIterator
import java.util.Locale

/** 在平台字符边界上补旧字符库缺少的常见 emoji 规则。每次只处理已准入的一格。 */
private fun clusterEnds(text: String): List<Int> {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    val ends = ArrayList<Int>(text.length)
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        if (end == text.length) {
            ends.add(end)
            break
        }
        val next = text.codePointAt(end)
        val previous = text.codePointBefore(end)
        // 旗帜两两成对，已由平台配好的一对不要与下一面旗合并。
        val flag = previous in 0x1f1e6..0x1f1ff && next in 0x1f1e6..0x1f1ff &&
            end - (ends.lastOrNull() ?: 0) == 2
        if (!flag && previous != 0x200d && next != 0x200d && next !in 0x1f3fb..0x1f3ff &&
            next !in 0xfe00..0xfe0f && next !in 0xe0020..0xe007f
        ) ends.add(end)
        end = iterator.next()
    }
    return ends
}

/**
 * 先选自然断点；整词独占一行仍放不下才按簇折行。保护与列宽相同的短词（含 Token/s）。
 * 每个候选都按实际绘制的整段测量，不假设各簇宽度可加。空列表让尺寸计划拒绝整张表。
 */
internal fun wrapTableText(text: String, width: Float, measure: (String) -> Float): List<String> {
    if (text.length > TableMessageBudget.MAX_CELL_CHARS || !width.isFinite() || width <= 0f) return emptyList()
    if (text.isEmpty()) return listOf("")
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        if (cp in 0xd800..0xdfff) return emptyList()
        index += Character.charCount(cp)
    }
    fun fits(value: String) = measure(value) in 0f..width
    if (fits(text)) return listOf(text)

    val ends = clusterEnds(text)
    val natural = BreakIterator.getLineInstance(Locale.ROOT).apply { setText(text) }
    val insideWord = BooleanArray(text.length + 1)
    TableLayoutEngine.WORD_RE.findAll(text).forEach { word ->
        if (word.value.length <= 15) {
            for (i in word.range.first + 1..word.range.last) insideWord[i] = true
        }
    }
    val lines = mutableListOf<String>()
    var first = 0
    fun start(i: Int) = if (i == 0) 0 else ends[i - 1]
    // 仅在软换行处消耗普通分隔空格；行内的连续空格按原文计宽。
    fun space(i: Int) = ends[i] == start(i) + 1 && text[start(i)] == ' '
    while (first < ends.size) {
        val from = start(first)
        var lastFit = first
        var preferred = first
        for (i in first until ends.size) {
            val end = ends[i]
            if (insideWord[end]) continue
            if (!fits(text.substring(from, end))) break
            lastFit = i + 1
            if (end == text.length || space(i + 1) || natural.isBoundary(end)) preferred = lastFit
        }
        if (lastFit == first) return emptyList()
        val next = if (preferred > first) preferred else lastFit
        var visible = next
        if (next < ends.size) while (visible > first && space(visible - 1)) visible--
        if (visible > first) lines.add(text.substring(from, start(visible)))
        first = next
        while (first < ends.size && space(first)) first++
    }
    return lines
}

internal data class TableRun(val text: String, val offset: Float)

/** 仅正文非末行调用。保留空格本身的 advance；无词间空格时只在中日韩文字之间分配。 */
internal fun justifyTableLine(line: String, width: Float, measure: (String) -> Float): List<TableRun> {
    fun plain() = listOf(TableRun(line, 0f))
    if (line.isBlank() || !width.isFinite() || measure(line) >= width ||
        Bidi.requiresBidi(line.toCharArray(), 0, line.length)
    ) return plain()
    val spaces = mutableListOf<Int>()
    val cjk = mutableListOf<Int>()
    fun isCjk(at: Int): Boolean {
        val cp = line.codePointAt(at)
        return Character.isIdeographic(cp) || cp in 0x3040..0x30ff || cp in 0xac00..0xd7a3
    }
    var start = 0
    for (end in clusterEnds(line)) {
        if (end == line.length) break
        if (line[start] == ' ' && line[end] != ' ') spaces.add(end)
        if (isCjk(start) && isCjk(end)) cjk.add(end)
        start = end
    }
    val gaps = spaces.ifEmpty { cjk }
    if (gaps.isEmpty()) return plain()
    val runs = mutableListOf<TableRun>()
    var used = 0f
    start = 0
    for (end in gaps + line.length) {
        val part = line.substring(start, end)
        runs.add(TableRun(part, used))
        val advance = measure(part)
        if (!advance.isFinite() || advance < 0f) return plain()
        used += advance
        start = end
    }
    // 分段会改变字偶距，实际各段总宽不一定等于整行宽；不能用负间距去挤。
    if (used >= width) return plain()
    val extra = (width - used) / gaps.size
    return runs.mapIndexed { i, run -> run.copy(offset = run.offset + extra * i) }
}
