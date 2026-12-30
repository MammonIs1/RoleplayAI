package ai.roleplay.ui.components.rendering

import org.intellij.markdown.MarkdownElementTypes as Md
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import java.net.URI

internal data class BodyRefs(val ids: List<String> = emptyList(), val notice: String? = null)

/** 从 GFM 输入剔除整个只读区域；只过滤解析结果仍可能让里面的链接定义影响相邻正文。 */
internal val FoldParser.Segment.sourceMarkdown: String
    get() = if (kind == FoldParser.Kind.JSX || table is TableBlock.Limited) "" else rawText

/**
 * 不替换正文，不让预取正则、工具轨迹或“最近一批搜索”决定哪些来源被引用。
 * JetBrains GFM 把独立的 [ref:id] 解析为 SHORT_REFERENCE_LINK，相邻两个可能合为 FULL。
 * 只认这两种节点的完整字面拼写；真正的 Markdown 链接、代码、图片和 JSX 均不参与。
 */
internal fun bodyReferences(segments: List<FoldParser.Segment>): BodyRefs {
    if (segments.sumOf { it.sourceMarkdown.length.toLong() + 1 } > 65_537L) {
        return BodyRefs(notice = "正文过长，未生成来源卡；请查看原文引用。")
    }
    // 保留 GFM 自己的围栏、引用块、列表等上下文。整块 JSX 的属性与子树由原生组件处理。
    val text = segments.joinToString("\n") { it.sourceMarkdown }
    if ("[ref:" !in text) return BodyRefs()
    val blocked = BooleanArray(text.length)
    var start = 0
    for (s in segments) {
        val length = s.sourceMarkdown.length
        if (s.kind == FoldParser.Kind.FENCE || s.kind == FoldParser.Kind.CHART ||
            s.kind == FoldParser.Kind.FILE || s.kind == FoldParser.Kind.LINK
        ) blocked.fill(true, start, start + length)
        start += length + 1
    }
    val root = try {
        MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(text)
    } catch (_: Exception) {
        return BodyRefs(notice = "未能解析来源，请查看原文引用。")
    }
    val definitions = mutableSetOf<String>()
    val candidates = mutableListOf<List<String>>()
    val stack = ArrayDeque<ASTNode>()
    stack.add(root)
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        when (node.type) {
            Md.CODE_FENCE, Md.CODE_BLOCK, Md.CODE_SPAN, Md.INLINE_LINK, Md.AUTOLINK,
            Md.IMAGE, Md.HTML_BLOCK -> Unit
            Md.LINK_DEFINITION -> node.children.firstOrNull { it.type == Md.LINK_LABEL }?.let {
                definitions.add(it.getTextInNode(text).toString().lowercase())
            }
            Md.SHORT_REFERENCE_LINK, Md.FULL_REFERENCE_LINK -> {
                if (blocked[node.startOffset]) continue
                val parts = node.children.filter { it.type == Md.LINK_LABEL || it.type == Md.LINK_TEXT }
                val ids = parts.mapNotNull { part ->
                    CitationRefs.bracket.matchEntire(part.getTextInNode(text))?.groupValues?.get(1)
                }
                if (ids.size == if (node.type == Md.SHORT_REFERENCE_LINK) 1 else 2) candidates.add(ids)
            }
            else -> node.children.asReversed().forEach(stack::addLast)
        }
    }
    val distinct = linkedSetOf<String>()
    for (ids in candidates) {
        if (ids.any { "[ref:${it.lowercase()}]" in definitions }) continue
        distinct.addAll(ids)
        if (distinct.size > 24) return BodyRefs(distinct.take(24), "仅列出前 24 个来源；其余引用见原文。")
    }
    return BodyRefs(distinct.toList())
}

internal data class SourceCard(val id: String, val title: String, val url: String? = null, val error: Boolean = false)

/** 登记不是可信 URL 的证明。只提供网页的显式跳转；不自动下载图片或打开文件/自定义协议。 */
private fun webDestination(value: String?): String? {
    if (value == null || value.length > 4096) return null
    // 孤立代理项能通过 URI 构造，但在 JDK 的 toASCIIString 内抛异常；不让损坏的登记拖垮组合。
    if (value.any { it.isSurrogate() } && !Charsets.UTF_8.newEncoder().canEncode(value)) return null
    val uri = try { URI(value) } catch (_: java.net.URISyntaxException) { return null }
    if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank() ||
        uri.rawUserInfo != null || uri.port > 65535 || uri.port == 0
    ) return null
    return uri.toASCIIString()
}

internal fun sourceCards(refs: BodyRefs, lookup: (String) -> CitationOutcome): List<SourceCard> =
    refs.ids.map { id ->
        when (val outcome = lookup(id)) {
            CitationOutcome.Loading -> SourceCard(id, "来源加载中…")
            CitationOutcome.Missing -> SourceCard(id, "本会话未登记此来源", error = true)
            is CitationOutcome.Failed -> SourceCard(id, "来源查询失败", error = true)
            is CitationOutcome.Found -> {
                val url = webDestination(outcome.entity.uri)
                val title = outcome.entity.name.take(256).ifBlank { "未命名来源" }
                SourceCard(id, if (url == null) "$title（无可打开的网页）" else title, url)
            }
        }
    }
