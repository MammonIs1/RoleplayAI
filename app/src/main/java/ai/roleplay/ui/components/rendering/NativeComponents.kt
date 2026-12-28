package ai.roleplay.ui.components.rendering

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ComponentTreeBuilder
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.JsxAttrValue
import ai.roleplay.domain.rendering.JsxGrid
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.domain.rendering.JsxTableGridModel
import ai.roleplay.domain.rendering.extractTableSpec
import ai.roleplay.domain.rendering.isTrueAttr
import ai.roleplay.ui.theme.RSpacing

/**
 * N-1b · 原生组件渲染器——specs/01 PART 4/5/6 静态子集（renderableV1 14 件）Compose 原生渲染。
 *
 * 数据链路：FoldParser Kind.JSX 块 → [NativeJsxBlock]（JsxScanner 扫描 → ComponentTreeBuilder
 * 建树（N-1a）→ 本渲染器）。降级策略（PART 18，一律保内容）：
 * - 根级 Text → [RichMarkdown]（Markdown 支持）；
 * - 根级 Expr → 等宽 {表达式} 字面（数据绑定求值 = N-4，不伪造结果）；
 * - renderableV1 组件 → 原生渲染；
 * - 其他已注册组件 → 子级递归渲染（容器降级，内容保留）；无子级 → 原文等宽字面。
 *
 * 属性值约定（PART 5.1）：数字 = 4pt 单位；字符串支持 px/rem/pt；% 与非法值回落默认。
 * 真机验证列设备清单（Compose 渲染无法 JVM 单测，网格模型/建树已纯函数覆盖）。
 */
@Composable
fun NativeJsxBlock(source: String, modifier: Modifier = Modifier) {
    val tree = remember(source) {
        ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
    }
    Column(modifier) {
        tree.roots.forEach { renderContentNode(source, it) }
    }
}

@Composable
private fun renderContentNode(source: String, node: ContentNode) {
    when (node) {
        is ContentNode.Text -> RichMarkdown(node.raw, Modifier.fillMaxWidth())
        is ContentNode.Expr -> Text(
            "{${node.raw}}",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is ContentNode.Component -> renderComponent(source, node.node)
    }
}

@Composable
private fun renderComponent(source: String, c: ComponentNode) {
    when (c.tag) {
        "badge" -> renderBadge(c, source)
        "text" -> renderStyledText(c, source, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface)
        "title" -> renderStyledText(c, source, MaterialTheme.typography.titleMedium, MaterialTheme.colorScheme.onSurface)
        "caption" -> renderStyledText(c, source, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
        "row" -> renderRow(c, source)
        "col" -> renderCol(c, source)
        "card" -> renderCard(c, source)
        "divider" -> renderDivider(c)
        "list" -> renderList(c, source)
        "table" -> renderJsxTable(c, source, Modifier.fillMaxWidth())
        // table-section/table-row/table-cell 由 renderJsxTable 消费，不单独渲染
        "table-section", "table-row", "table-cell" -> Unit
        else -> renderFallbackComponent(c, source)
    }
}

// ---- PART 4 文本组件 ----

@Composable
private fun renderBadge(c: ComponentNode, source: String) {
    val fg = semanticColor(staticText(c.attrs["color"])) ?: MaterialTheme.colorScheme.primary
    val pill = staticText(c.attrs["pill"])?.lowercase() != "false" // 默认胶囊形；pill="false" 调方角
    Surface(
        shape = if (pill) RoundedCornerShape(percent = 50) else RoundedCornerShape(6.dp),
        color = fg.copy(alpha = 0.12f),
        border = androidx.compose.foundation.BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
    ) {
        val content = textContent(c.children, source)
        if (content != null) {
            Text(
                content,
                style = MaterialTheme.typography.labelMedium.copy(color = fg, fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(horizontal = RSpacing.x2, vertical = 2.dp),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        } else {
            // 罕见：badge 内含组件子级——降级内联渲染
            Row(Modifier.padding(horizontal = RSpacing.x2, vertical = 2.dp)) {
                c.children.forEach { renderContentNode(source, it) }
            }
        }
    }
}

@Composable
private fun renderStyledText(
    c: ComponentNode,
    source: String,
    baseStyle: androidx.compose.ui.text.TextStyle,
    defaultColor: Color,
) {
    val color = semanticColor(staticText(c.attrs["color"])) ?: defaultColor
    val style = sizeOf(c.attrs["size"], baseStyle).copy(
        color = color,
        fontWeight = weightOf(c.attrs["weight"], c.attrs["strong"]),
        fontStyle = if (isTrueAttr(c.attrs["italic"])) FontStyle.Italic else FontStyle.Normal,
        textDecoration = decorationOf(c.attrs),
    )
    val align = textAlignOf(c.attrs["textAlign"])
    val content = textContent(c.children, source)
    if (content != null) {
        Text(
            content,
            style = style,
            modifier = Modifier.fillMaxWidth(),
            textAlign = align ?: TextAlign.Start,
        )
    } else {
        Row(Modifier.fillMaxWidth()) { c.children.forEach { renderContentNode(source, it) } }
    }
}

// ---- PART 5 布局组件 ----

@Composable
private fun renderRow(c: ComponentNode, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    val vAlign = when (staticText(c.attrs["align"])?.lowercase()) {
        "center" -> Alignment.CenterVertically
        "end", "flex-end" -> Alignment.Bottom
        else -> Alignment.Top
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = vAlign,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        c.children.forEach { renderContentNode(source, it) }
    }
}

@Composable
private fun renderCol(c: ComponentNode, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        c.children.forEach { renderContentNode(source, it) }
    }
}

@Composable
private fun renderCard(c: ComponentNode, source: String) {
    val pad = parseSpacing(c.attrs["padding"]) ?: RSpacing.x3
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(pad),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            c.children.forEach { renderContentNode(source, it) }
        }
    }
}

@Composable
private fun renderDivider(c: ComponentNode) {
    val color = semanticColor(staticText(c.attrs["color"])) ?: MaterialTheme.colorScheme.outlineVariant
    HorizontalDivider(
        thickness = parseSpacing(c.attrs["size"]) ?: 1.dp,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = parseSpacing(c.attrs["spacing"]) ?: RSpacing.x2),
    )
}

@Composable
private fun renderList(c: ComponentNode, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    val numbered = staticText(c.attrs["marker"])?.lowercase() == "number"
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        var n = 0
        c.children.forEach { child ->
            val comp = (child as? ContentNode.Component)?.node
            if (comp != null && comp.tag == "list-item") {
                n++
                renderListItem(comp, source, numbered, n)
            } else {
                renderContentNode(source, child)
            }
        }
    }
}

@Composable
private fun renderListItem(c: ComponentNode, source: String, numbered: Boolean, index: Int) {
    val label = staticText(c.attrs["label"])
    val description = staticText(c.attrs["description"])
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(RSpacing.x2),
    ) {
        Text(
            if (numbered) "$index." else "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(20.dp),
        )
        Column(Modifier.weight(1f)) {
            if (label != null) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (c.children.isNotEmpty()) {
                c.children.forEach { renderContentNode(source, it) }
            }
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---- PART 6 表格（R-3 colspan/rowSpan） ----

@Composable
private fun renderJsxTable(c: ComponentNode, source: String, modifier: Modifier) {
    val spec = remember(c) { extractTableSpec(c) }
    val grid: JsxGrid = remember(spec) { JsxTableGridModel.build(spec) }
    val dividersOff = staticText(c.attrs["dividers"])?.lowercase() == "none"
    val cellPad = RSpacing.x2
    // 列数 > 4：固定列宽 + 横滚（超宽表不压缩）；否则等权分配
    val fixedColumn = if (grid.columnCount > 4) 110.dp else null

    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(
            Modifier.then(
                if (fixedColumn != null) Modifier.width(fixedColumn * grid.columnCount)
                else Modifier.fillMaxWidth(),
            ),
        ) {
            for (r in 0 until grid.rowCount) {
                val cells = grid.cellsOfRow(r)
                Row(Modifier.fillMaxWidth()) {
                    var col = 0
                    for (cell in cells) {
                        if (cell.col > col) Spacer(Modifier.weight((cell.col - col).toFloat()))
                        JsxTableCell(
                            cell = cell,
                            cellNode = spec.getOrNull(r)?.cells?.getOrNull(cell.cellIndex)?.node,
                            source = source,
                            showBorder = !dividersOff,
                            pad = cellPad,
                            modifier = Modifier.weight(cell.colSpan.toFloat()),
                        )
                        col = cell.col + cell.colSpan
                    }
                    if (col < grid.columnCount) Spacer(Modifier.weight((grid.columnCount - col).toFloat()))
                }
            }
        }
    }
}

@Composable
private fun JsxTableCell(
    cell: ai.roleplay.domain.rendering.PlacedJsxCell,
    cellNode: ComponentNode?,
    source: String,
    showBorder: Boolean,
    pad: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
) {
    val bg = if (cell.header) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) else Color.Transparent
    Box(
        modifier
            .background(bg)
            .then(
                if (showBorder) Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                else Modifier,
            )
            .padding(pad),
        contentAlignment = when (cell.align) {
            "center" -> Alignment.Center
            "end" -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        },
    ) {
        if (cellNode != null && cellNode.children.isNotEmpty()) {
            Column(horizontalAlignment = when (cell.align) {
                "center" -> Alignment.CenterHorizontally
                "end" -> Alignment.End
                else -> Alignment.Start
            }) {
                cellNode.children.forEach { renderContentNode(source, it) }
            }
        }
    }
}

// ---- 降级（PART 18） ----

@Composable
private fun renderFallbackComponent(c: ComponentNode, source: String) {
    if (c.children.isNotEmpty()) {
        // 容器类降级：子级递归渲染（内容保留，布局语义丢失——如实降级）
        Column(Modifier.fillMaxWidth()) { c.children.forEach { renderContentNode(source, it) } }
    } else {
        Text(
            source.substring(c.start, c.end),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- 属性解析工具 ----

private fun staticText(v: JsxAttrValue?): String? = (v as? JsxAttrValue.Static)?.text?.trim()?.takeIf { it.isNotEmpty() }

/** 4pt 数字（PART 5.1）/ px / rem / pt；% 与非法 → null。 */
private fun parseSpacing(v: JsxAttrValue?): androidx.compose.ui.unit.Dp? = when (v) {
    is JsxAttrValue.Expr -> v.raw.trim().removeSurrounding("\"").toFloatOrNull()?.let { (it * 4).dp }
    is JsxAttrValue.Static -> {
        val t = v.text.trim()
        when {
            t.endsWith("px") -> t.dropLast(2).trim().toFloatOrNull()?.dp
            t.endsWith("rem") -> t.dropLast(3).trim().toFloatOrNull()?.let { (it * 16).dp }
            t.endsWith("pt") -> t.dropLast(2).trim().toFloatOrNull()?.dp
            else -> t.toFloatOrNull()?.dp
        }
    }
    else -> null
}

/** 语义色（规范 color 属性值域）；暗色主题提亮。未识别 → null（调用方回落主题色）。 */
@Composable
private fun semanticColor(name: String?): Color? {
    val isDark = isSystemInDarkTheme()
    return when (name?.lowercase()) {
        null, "", "default", "neutral" -> null
        "success" -> if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
        "warning" -> if (isDark) Color(0xFFFFB74D) else Color(0xFFEF6C00)
        "danger", "error" -> if (isDark) Color(0xFFE57373) else Color(0xFFC62828)
        "info" -> if (isDark) Color(0xFF64B5F6) else Color(0xFF1565C0)
        "secondary", "muted" -> MaterialTheme.colorScheme.onSurfaceVariant
        "primary", "accent" -> MaterialTheme.colorScheme.primary
        else -> runCatching { Color(android.graphics.Color.parseColor(name)) }.getOrNull()
    }
}

private fun weightOf(weight: JsxAttrValue?, strong: JsxAttrValue?): FontWeight? = when {
    isTrueAttr(strong) || staticText(weight)?.lowercase() in setOf("bold", "semibold", "strong", "heavy") -> FontWeight.Bold
    staticText(weight)?.lowercase() == "medium" -> FontWeight.Medium
    else -> null
}

private fun decorationOf(attrs: Map<String, JsxAttrValue>): TextDecoration? {
    val u = isTrueAttr(attrs["underline"])
    val s = isTrueAttr(attrs["lineThrough"])
    return when {
        u && s -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        u -> TextDecoration.Underline
        s -> TextDecoration.LineThrough
        else -> null
    }
}

private fun sizeOf(size: JsxAttrValue?, base: androidx.compose.ui.text.TextStyle): androidx.compose.ui.text.TextStyle {
    val scale = when (staticText(size)?.lowercase()) {
        "xs", "sm", "small" -> 0.85f
        "md", "base", "medium" -> 1f
        "lg", "large" -> 1.15f
        "xl" -> 1.4f
        "2xl" -> 1.7f
        "3xl" -> 2f
        else -> null
    } ?: return base
    return base.copy(fontSize = base.fontSize * scale)
}

private fun textAlignOf(v: JsxAttrValue?): TextAlign? = when (staticText(v)?.lowercase()) {
    "start", "left" -> TextAlign.Start
    "center" -> TextAlign.Center
    "end", "right" -> TextAlign.End
    "justify" -> TextAlign.Justify
    else -> null
}

/** 子级全为 Text/Expr 时拼接纯文本（badge/文本组件的常见形态）；含组件子级 → null（走降级分支）。 */
private fun textContent(nodes: List<ContentNode>, source: String): String? {
    val sb = StringBuilder()
    for (n in nodes) {
        when (n) {
            is ContentNode.Text -> sb.append(n.raw)
            is ContentNode.Expr -> sb.append("{").append(n.raw).append("}")
            is ContentNode.Component -> return null
        }
    }
    return sb.toString().ifEmpty { null }
}
