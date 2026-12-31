package ai.roleplay.ui.components.rendering

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.Link
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ai.roleplay.data.db.entity.CitationEntity
import ai.roleplay.ui.components.UriGuard
import ai.roleplay.domain.tools.validateImageUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.Base64
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.JsxAttrValue
import ai.roleplay.domain.rendering.JsxGrid
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.JsxTableGridModel
import ai.roleplay.domain.rendering.extractTableSpec
import ai.roleplay.domain.rendering.fmt
import ai.roleplay.domain.rendering.isTrueAttr
import ai.roleplay.ui.theme.RSpacing

/**
 * N-1b · 原生组件渲染器——specs/01 PART 4/5/6 静态子集（renderableV1 14 件）Compose 原生渲染。
 *
 * 数据链路：FoldParser 分词、建树、静态配对 → componentPlans 快照展开 → [NativeJsxBlock]。
 * 降级策略（PART 18，一律保内容）：
 * - 根级 Text → [RichMarkdown]（Markdown 支持）；
 * - 内联表达式结果只作纯文本；失败用等宽字面；
 * - renderableV1 组件 → 原生渲染；
 * - 其他已注册组件 → 子级递归渲染（容器降级，内容保留）；无子级 → 原文等宽字面。
 *
 * 属性值约定（PART 5.1）：数字 = 4pt 单位；字符串支持 px/rem/pt；% 与非法值回落默认。
 * 真机验证列设备清单（Compose 渲染无法 JVM 单测，网格模型/建树已纯函数覆盖）。
 */
@Composable
internal fun NativeJsxBlock(
    source: String,
    plan: JsxPlan.Ready,
    events: BlockEvents,
    modifier: Modifier = Modifier,
    citationLookup: ((String) -> CitationOutcome)? = null, // N-3b-2+AR-2 残余：引用校验入口（null=本界面未启用校验；三态结果见 CitationOutcome）
    blockSeed: String = "", // N-5A-1（specs/06 §3.1）：结构派生块身份 seed（控件身份元组的块维度；空=未传，v1 过渡期 controlKey 兼用 source 指纹）
) {
    CompositionLocalProvider(
        LocalCitationLookup provides citationLookup,
        LocalBlockEvents provides events,
        LocalBlockSeed provides blockSeed, // N-5A-2：块身份 seed 下发（控件键结构派生，specs/06 §3.1/3.2）
        LocalBlockRevision provides events.revision,
    ) {
        Column(modifier) {
            plan.roots.forEach { renderContentNode(source, it) }
        }
    }
}

/**
 * N-3b-2 · 引用查找 CompositionLocal——ChatScreen 注入 vm::citationLookup（AR-2 残余：三态结果）；
 * 渲染器（cite/filecite/link/async-image ref）经此校验 ref 真实性（PART 12「不得编造引用 ID」：
 * Found=有效态；Missing=诚实错误态；Loading=加载进行态；Failed=诚实失败态；null=该界面未启用校验，照现状呈现）。
 */
val LocalCitationLookup = compositionLocalOf<((String) -> CitationOutcome)?> { null }

/** 读侧仍从消息作用域取当前值；写入与草稿回填必须经过本次显示的块，不能直接捕获 VM 或 scope 写入。 */
private val LocalBlockEvents = compositionLocalOf<BlockEvents> { error("组件未绑定显示计划") }

/** N-5A-2 · 块身份 seed CompositionLocal——NativeJsxBlock 注入 blockSeed（specs/06 §3.1）；
 *  控件键结构派生优先（流式稳定）；空=未传（v1 过渡，controlKey 兼用 source 指纹）。 */
val LocalBlockSeed = compositionLocalOf<String> { "" }

/** 索引路径只区分本次显示的实例，不作为可编辑数据的业务身份。 */
private val LocalEachPath = compositionLocalOf<List<Int>> { emptyList() }

/** 页级只读快照的编辑代次；离散回调必须匹配，连续 IME 由 BlockEvents 按当前控件键放行。 */
val LocalBlockRevision = compositionLocalOf<Long> { 0L }

/** 只有验证通过的本地表单才能提供「填入草稿」动作；无动作时必须遮蔽外层表单。 */
private val LocalFillDraft = compositionLocalOf<((Long) -> Unit)?> { null }

/** 非循环、单层旧键不变。层间加分隔符，例如 @1@23 与 @12@3 不会混同。 */
internal fun controlKey(source: String, blockSeed: String, eachPath: List<Int>, c: ComponentNode): String {
    val instanceSeg = eachPath.joinToString("") { "@$it" }
    return when {
        blockSeed.isNotEmpty() -> "$blockSeed:${c.tag}@${c.start}$instanceSeg"
        else -> "${c.tag}@${c.start}:${source.hashCode()}$instanceSeg"
    }
}

@Composable
private fun renderChildren(source: String, parent: Element) {
    parent.children.forEach { renderContentNode(source, it) }
}

@Composable
private fun renderContentNode(source: String, node: ExpandedNode) {
    when (node) {
        is ExpandedNode.Text -> when {
            node.markdown -> RichMarkdown(node.value, Modifier.fillMaxWidth())
            node.literal -> Text(
                node.value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> Text(node.value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        is Element -> key(controlKey(source, LocalBlockSeed.current, node.eachPath, node.original)) {
            // Keep the same control subtree when a conditional sibling appears/disappears
            // or a new snapshot is published; node start + block seed is stable for a page.
            CompositionLocalProvider(LocalEachPath provides node.eachPath) {
                renderComponent(source, node)
            }
        }
    }
}

@Composable
private fun renderComponent(source: String, c: Element) {
    when (c.tag) {
        "badge" -> renderBadge(c, source)
        "text" -> renderStyledText(c, source, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface)
        "title" -> renderStyledText(c, source, MaterialTheme.typography.titleMedium, MaterialTheme.colorScheme.onSurface)
        "caption" -> renderStyledText(c, source, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
        "row" -> renderRow(c, source)
        "col" -> renderCol(c, source)
        "card" -> renderCard(c, source)
        "divider" -> renderDivider(c.original)
        "list" -> renderList(c, source)
        "table" -> renderJsxTable(c, source, Modifier.fillMaxWidth())
        "async-image" -> renderAsyncImage(c.original)
        "async-image-group" -> renderImageGroup(c)
        // PART 9 交互控件（N-4-2 首批六件；AR-8：控件键需 source 指纹 → 透传 source）
        "form" -> renderForm(source, c) // AR-31：仅提供经验证的本地回填动作
        "button" -> renderButton(c)
        "checkbox" -> renderCheckbox(source, c.original)
        "input" -> renderInput(source, c.original)
        "textarea" -> renderTextarea(source, c.original)
        "radio-group" -> renderRadioGroup(source, c.original)
        "segmented-control" -> renderSegmented(source, c.original, c.options)
        "slider" -> renderSlider(source, c.original)
        // PART 12 引用组件（N-3c）
        "link" -> renderJsxLink(c.original)
        "cite" -> renderCiteBadge(c.original)
        "codecite" -> renderCodeCiteBadge(c.original)
        "filecite" -> renderFileCiteCard(c.original)
        "filenavlist" -> renderFileNavList(c.fileNames)
        // table-section/table-row/table-cell 由 renderJsxTable 消费，不单独渲染
        "table-section", "table-row", "table-cell" -> Unit
        else -> renderFallbackComponent(c, source)
    }
}

// ---- PART 4 文本组件 ----

@Composable
private fun renderBadge(c: Element, source: String) {
    val fg = semanticColor(staticText(c.attrs["color"])) ?: MaterialTheme.colorScheme.primary
    val pill = staticText(c.attrs["pill"])?.lowercase() != "false" // 默认胶囊形；pill="false" 调方角
    Surface(
        shape = if (pill) RoundedCornerShape(percent = 50) else RoundedCornerShape(6.dp),
        color = fg.copy(alpha = 0.12f),
        border = androidx.compose.foundation.BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
    ) {
        val content = textContent(c.children)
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
    c: Element,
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
    val content = textContent(c.children)
    if (content != null) {
        Text(
            content,
            style = style,
            modifier = Modifier.fillMaxWidth(),
            textAlign = align ?: TextAlign.Start,
        )
    } else {
        Row(Modifier.fillMaxWidth()) { renderChildren(source, c) }
    }
}

// ---- PART 5 布局组件 ----

@Composable
private fun renderRow(c: Element, source: String) {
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
        renderChildren(source, c)
    }
}

@Composable
private fun renderCol(c: Element, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        renderChildren(source, c)
    }
}

@Composable
private fun renderCard(c: Element, source: String) {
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
            renderChildren(source, c)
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
private fun renderList(c: Element, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    val numbered = staticText(c.attrs["marker"])?.lowercase() == "number"
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        var n = 0
        c.children.forEach { child ->
            if (child is Element && child.tag == "list-item") {
                n++
                key(controlKey(source, LocalBlockSeed.current, child.eachPath, child.original)) {
                    renderListItem(child, source, numbered, n)
                }
            } else {
                renderContentNode(source, child)
            }
        }
    }
}

@Composable
private fun renderListItem(c: Element, source: String, numbered: Boolean, index: Int) {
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
private fun renderJsxTable(c: Element, source: String, modifier: Modifier) {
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
    cellNode: Element?,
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

// ---- PART 8.1 async-image（N-3a：静态 src 渲染；query/ref 来源诚实占位=N-3b） ----

@Composable
private fun renderAsyncImage(c: ComponentNode) {
    val src = staticText(c.attrs["src"])
    val alt = staticText(c.attrs["alt"])
    val fallback = staticText(c.attrs["fallback"])
    if (src == null) {
        // N-3b-2：ref 来源校验——存在且有 uri=加载登记 uri；缺失=诚实错误态；query 来源=N-3b-3 工具层
        val ref = staticText(c.attrs["ref"])
        if (ref != null) {
            val lookup = LocalCitationLookup.current
            // AR-2 残余：三态结果——Loading/Failed 不与 Missing 混同（假缺失/吞失败缺口关闭）
            when (val outcome = lookup?.invoke(ref)) {
                null -> Text(
                    fallback ?: "〔图片来源（ref）——本界面未启用校验〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is CitationOutcome.Found -> if (!outcome.entity.uri.isNullOrBlank())
                    JsxImage(url = outcome.entity.uri!!, alt = outcome.entity.name, fallback = fallback, fit = staticText(c.attrs["fit"]), node = c)
                else Text(
                    "〔引用 $ref 无 uri〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CitationOutcome.Loading -> Text(
                    "〔引用 $ref 加载中——缓存未就绪〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is CitationOutcome.Failed -> Text(
                    "〔引用 $ref 查询失败：${outcome.reason}〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                CitationOutcome.Missing -> Text(
                    "〔引用不存在：$ref〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            // query 来源：渲染器不做运行时 IO（诚实边界）——N-3b-3 后模型侧路径=image_search 工具
            // （结果登记 citations kind=image）→ 模型经 ref/src 引用；占位如实引导，不伪造图片（PART 8）
            Text(
                fallback ?: "〔图片来源（query）：请让模型调用 image_search 工具后以 ref/src 引用〕",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    JsxImage(url = src, alt = alt ?: "图片", fallback = fallback, fit = staticText(c.attrs["fit"]), node = c)
}

/**
 * async-image 加载渲染——复用 RichImage 同管线模式（预研 a36002c：无需 Coil）：
 * data:/http（8s/15s 超时）/file+UriGuard（W0-13 沙箱安全门）三来源 + decodeSampled 降采样
 * + 失败态 fallback（PART 18）+ 加载占位 + 点按开浏览器（http）/长按保存（LocalSaver）。
 *
 * v1 边界（如实登记）：尺寸属性仅 width="100%" 生效（余走默认 fillMaxWidth+heightIn(240dp)，
 * 与 RichImage 一致）；aspectRatio/frame/group/mode/query_metadata 忽略；fit 映射
 * cover→Crop / fill→FillBounds / none→None / 其余（contain/默认）→Fit；
 * src 信任模型=与消息内图片同等（http 无 SSRF 防护=既有行为，PROJECT_STATE 安全观察项在案）。
 */
@OptIn(ExperimentalFoundationApi::class) // combinedClickable（RichImage 同范式）
@Composable
private fun JsxImage(
    url: String, alt: String, fallback: String?, fit: String?, node: ComponentNode,
    cellMode: Boolean = false, // N-3d：图片组单元——容器定尺寸（aspectRatio/weight），图 fillMaxSize+Crop 填充
) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            runCatching<android.graphics.Bitmap?> {
                // AR-4 修复：收敛共享助手 loadImageBytes——SSRF 重定向逐跳复验+12MB 大小上限（原双实现无复验无上限）
                val bytes: ByteArray = loadImageBytes(context, url)
                decodeSampled(bytes)
            }
                // AR-4 v2（Astra 裁决）：CancellationException 显式透传——取消不当失败吞（withContext 返回会再次传播取消）
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()?.let { bitmap = it } ?: run { failed = true }
        }
    }
    val bmp = bitmap
    val contentScale = if (cellMode) ContentScale.Crop else when (fit?.lowercase()) {
        "cover" -> ContentScale.Crop
        "fill" -> ContentScale.FillBounds
        "none" -> ContentScale.None
        else -> ContentScale.Fit
    }
    val radiusDp = staticText(node.attrs["radius"])?.toFloatOrNull()?.dp ?: 12.dp
    val baseMod = when {
        cellMode -> Modifier.fillMaxSize() // 网格/轮播单元：容器定尺寸
        staticText(node.attrs["width"]) == "100%" -> Modifier.fillMaxWidth().heightIn(max = 240.dp)
        else -> Modifier.heightIn(max = 240.dp)
    }
    when {
        bmp != null -> Image(
            bmp.asImageBitmap(),
            contentDescription = alt,
            contentScale = contentScale,
            modifier = baseMod
                .clip(RoundedCornerShape(radiusDp))
                .combinedClickable(
                    onClick = {
                        if (url.startsWith("http")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    },
                    onLongClick = imageSaveAction(bmp),
                ),
        )
        failed -> Text(
            fallback ?: "图片加载失败：$alt",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        else -> Box(
            Modifier.fillMaxWidth().height(60.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("图片加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- PART 8.2 async-image-group（N-3d 图片组：bento 网格+只读轮播；query/refs 来源=N-3b） ----

@Composable
private fun renderImageGroup(c: Element) {
    val layout = staticText(c.attrs["layout"])?.lowercase()
    // 收集可渲染图片子项（async-image 直接子级；carousel-item/carousel-media-item 取其内首个 async-image）
    val items = c.children.mapNotNull { node ->
        val comp = node as? Element ?: return@mapNotNull null
        when (comp.tag) {
            "async-image" -> comp.original
            "carousel-item", "carousel-media-item" ->
                comp.children.filterIsInstance<Element>().firstOrNull { it.tag == "async-image" }?.original
            else -> null
        }
    }
    if (items.isEmpty()) {
        // query/refs 来源（N-3b 绑定层）或无可解析子项 → 诚实占位（不伪造图片组）
        Text(
            "〔图片组无可渲染子项（query/refs 来源=N-3b）〕",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    when (layout) {
        "bento-four" -> BentoGrid(items, cols = 2)
        "bento-six" -> BentoGrid(items, cols = 3)
        else -> ReadOnlyCarousel(items) // carousel/缺省 → 只读首图+指示点（交互=锚定库就绪后，降级决策在案）
    }
}

/** 图片组单元图片（cellMode：容器定尺寸，图填充+Crop——竖图居中裁切=主流 bento 网格行为）。 */
@Composable
private fun JsxGroupImage(comp: ComponentNode) {
    JsxImage(
        url = staticText(comp.attrs["src"]) ?: "",
        alt = staticText(comp.attrs["alt"]) ?: "图片",
        fallback = staticText(comp.attrs["fallback"]),
        fit = staticText(comp.attrs["fit"]),
        node = comp,
        cellMode = true,
    )
}

/** bento 网格（bento-four=2×2 / bento-six=3×2）：方形单元+裁切；尾行空格补位保持网格整齐。 */
@Composable
private fun BentoGrid(items: List<ComponentNode>, cols: Int) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.chunked(cols).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val padded = rowItems + List(cols - rowItems.size) { null }
                padded.forEach { comp ->
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(scheme.surfaceVariant.copy(alpha = 0.3f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (comp != null) JsxGroupImage(comp)
                    }
                }
            }
        }
    }
}

/** 只读轮播（v1）：首图+指示点（N=项数，首枚点亮）；滑动/箭头/activeIndex=锚定库就绪后（降级决策在案）。 */
@Composable
private fun ReadOnlyCarousel(items: List<ComponentNode>) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            JsxGroupImage(items.first())
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            items.forEachIndexed { i, _ ->
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (i == 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.4f)),
                )
                if (i < items.size - 1) Spacer(Modifier.width(4.dp))
            }
        }
    }
}

// ---- PART 9 交互控件（N-4-2 首批六件；受控接线 specs/05 §3.2/3.3） ----

/**
 * button（9.2）——v1 诚实边界：回调执行基础设施未就绪（9.12 #8 外部行为走授权接口=v3+ 议题；
 * 表达式子集无函数支持=模型回调不可执行）→ **禁用态呈现**（9.12 #5/#7：禁装饰性控件、不假装可操作）。
 * variant=outlined → OutlinedButton；余 filled Button。label 属性优先，子文本兜底。
 */
/** AR-31：组合时声明可用性，点击时再次读取当前值并重验；绝不自动发送。 */
@Composable
private fun renderForm(source: String, c: Element) {
    val events = LocalBlockEvents.current
    val blockSeed = LocalBlockSeed.current
    fun project() = projectForm(source, blockSeed, c, events.scope, events.aliases, events::keyAllowed)
    val projection = if (events.offersDraft) project() else null
    val fillDraft: ((Long) -> Unit)? = if (projection is FormProjection.Ready) {
        { revision -> events.fillDraft(revision, ::project) }
    } else null
    Column(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalFillDraft provides fillDraft) {
            c.children.forEach { renderContentNode(source, it) }
        }
        if (projection is FormProjection.Blocked) {
            Text(projection.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun renderButton(c: Element) {
    // 不允许模型标签把本地回填伪装成外部操作；未授权的任意回调保持禁用。
    val label = if (isTrueAttr(c.attrs["submit"])) "填入草稿" else staticText(c.attrs["label"])
        ?: textContent(c.children)?.ifBlank { null } ?: "Button"
    val fillDraft = LocalFillDraft.current
    val revision = LocalBlockRevision.current
    val enabled = offersDraftAction(c.original) && fillDraft != null &&
        LocalBlockEvents.current.offersDraft && LocalEachPath.current.isEmpty()
    val onClick: () -> Unit = if (enabled) ({ fillDraft?.invoke(revision) }) else ({})
    val variant = staticText(c.attrs["variant"])?.lowercase()
    // pill 默认胶囊（percent 50）；pill="false" → 8dp 方角（Dp/percent 类型分立，if 分支）
    val shape = if (staticText(c.attrs["pill"])?.lowercase() == "false") {
        RoundedCornerShape(8.dp)
    } else {
        RoundedCornerShape(percent = 50)
    }
    val content: @Composable () -> Unit = {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    if (variant == "outlined" || variant == "outline") {
        OutlinedButton(onClick = onClick, enabled = enabled, shape = shape) { content() }
    } else {
        Button(onClick = onClick, enabled = enabled, shape = shape) { content() }
    }
}

/** 循环索引不能证明重排前后的业务身份，继续只读。 */
@Composable
private fun controlDisabled(key: String, events: BlockEvents): Boolean =
    !events.editable || LocalEachPath.current.isNotEmpty() || !events.keyAllowed(key)

/** checkbox（9.5）——checked/defaultChecked 初值；scope 读写（9.12 #3）；无 scope/禁用属性 → 禁用态。 */
@Composable
private fun renderCheckbox(source: String, c: ComponentNode) {
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    val label = staticText(c.attrs["label"])
    val initial = controlInitial(c) as Boolean
    val checked = (events.scope?.current(key, initial) as? Boolean) ?: initial
    val disabled = controlDisabled(key, events) || !events.offersChoice
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { if (!disabled) events.choose(key, it, revision) }, enabled = !disabled)
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/** input（9.3）——value/defaultValue 初值；scope 受控（9.12 #2）；inputType 键盘映射（v1 基础五型）。 */
@Composable
private fun renderInput(source: String, c: ComponentNode) {
    if (blockedInput(c)) {
        Text("此输入类型不可用。请勿在消息表单中填写密码或验证码。", style = MaterialTheme.typography.bodySmall)
        return
    }
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    val placeholder = staticText(c.attrs["placeholder"])
    val initial = controlInitial(c) as String
    val value = (events.scope?.current(key, initial) as? String) ?: initial
    val disabled = controlDisabled(key, events)
    val keyboard = when (staticText(c.attrs["inputType"])?.lowercase()) {
        "number", "numeric", "decimal" -> KeyboardType.Number
        "email" -> KeyboardType.Email
        "url" -> KeyboardType.Uri
        "tel", "phone" -> KeyboardType.Phone
        else -> KeyboardType.Text
    }
    OutlinedTextField(
        value = value,
        onValueChange = { if (!disabled) events.edit(key, it, revision) },
        enabled = !disabled,
        placeholder = placeholder?.let { p -> { Text(p, style = MaterialTheme.typography.bodySmall) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

/** textarea（9.4）——BasicTextField 自增高（rows/maxRows v1 呈现忽略=如实登记）；placeholder 空值叠层。 */
@Composable
private fun renderTextarea(source: String, c: ComponentNode) {
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    val placeholder = staticText(c.attrs["placeholder"])
    val initial = controlInitial(c) as String
    val value = (events.scope?.current(key, initial) as? String) ?: initial
    val disabled = controlDisabled(key, events)
    Box(
        Modifier
            .fillMaxWidth()
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = { if (!disabled) events.edit(key, it, revision) },
            enabled = !disabled,
            textStyle = MaterialTheme.typography.bodyMedium,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
        )
        if (value.isEmpty() && placeholder != null) {
            Text(placeholder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 9.6：整行一个可选择语义节点，子按钮不另加点击入口；只执行本地受控写入。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun renderRadioGroup(source: String, c: ComponentNode) {
    val group = c.radioGroup ?: return // 无效声明已在计划阶段整体降级
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    val disabled = controlDisabled(key, events) || !events.offersChoice
    val raw = events.scope?.current(key, group.initial) ?: group.initial
    val selected = group.selection(raw)
    val label = staticText(c.attrs["label"]) ?: staticText(c.attrs["name"]) ?: staticText(c.attrs["id"])
    val choices: @Composable () -> Unit = {
        for (option in group.options) {
            val checked = option.value == selected
            val enabled = !disabled && !option.disabled
            Row(
                Modifier.heightIn(min = 48.dp).selectable(
                    selected = checked, enabled = enabled, role = Role.RadioButton,
                    onClick = { if (enabled) events.choose(key, option.value, revision) },
                ).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = checked, onClick = null, enabled = enabled)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(option.label, style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (option.label != option.value) {
                        Text(option.value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        if (label != null || group.required) {
            Text((label ?: "单选") + if (group.required) "（必选）" else "", style = MaterialTheme.typography.labelLarge)
        }
        when (staticText(c.attrs["direction"])?.lowercase()) {
            "horizontal", "row" -> FlowRow { choices() }
            else -> choices()
        }
        if (raw != null && selected == null) {
            Text("原选择已失效。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

/**
 * segmented-control（9.8）——options JS 数组/对象字面量求值（N-4-2 字面量前提）；
 * 自组分段控件（M3 SegmentedButton API 版本敏感——自定义等价实现，版本确认后回访=如实登记）。
 * 不可解析 options → 诚实占位（不伪造控件）。
 */
@Composable
private fun renderSegmented(source: String, c: ComponentNode, entries: List<Pair<String, Any>>?) {
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    if (entries == null) {
        Text(
            "〔segmented-control options 不可解析或为空〕",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val initial = controlInitial(c)
    val currentVal = events.scope?.current(key, initial) ?: initial
    val currentKey = currentVal?.let(::fmt)
    val selectedIdx = if (currentKey == null) -1 else entries.indexOfFirst { fmt(it.second) == currentKey }
    val disabled = controlDisabled(key, events) || !events.offersChoice
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.forEachIndexed { i, (label, value) ->
            val selected = i == selectedIdx
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent,
                border = androidx.compose.foundation.BorderStroke(
                    if (selected) 1.dp else 0.5.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .weight(1f)
                    .then(if (!disabled) Modifier.clickable { events.choose(key, value, revision) } else Modifier),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** slider（9.9）——min/max/step 属性（v1 marks/sliderStyle 忽略=如实登记）；scope 受控 Double；值显显反馈。 */
@Composable
private fun renderSlider(source: String, c: ComponentNode) {
    val events = LocalBlockEvents.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachPath.current, c)
    val revision = LocalBlockRevision.current
    val spec = sliderSpec(c)
    if (spec == null) {
        Text("滑块范围或步长无效，无法显示。", style = MaterialTheme.typography.bodySmall)
        return
    }
    val disabled = controlDisabled(key, events)
    val clamped = spec.displayed(events.scope?.peek(key))
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = clamped,
            onValueChange = { if (!disabled) events.edit(key, spec.displayed(it).toDouble(), revision) },
            enabled = !disabled,
            valueRange = spec.low..spec.high,
            steps = spec.steps,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            fmt(clamped.toDouble()).orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- PART 12 引用组件（N-3c：对齐 FileBlock/LinkPreviewCard；引用登记表校验=N-3b） ----

@Composable
private fun renderJsxLink(c: ComponentNode) {
    val url = staticText(c.attrs["url"])
    val title = staticText(c.attrs["title"])
    val ref = staticText(c.attrs["ref"])
    val lookup = LocalCitationLookup.current
    when {
        url != null && title != null -> JsxLinkTitleCard(url = url, title = title)
        url != null -> LinkPreviewCard(url, Modifier.fillMaxWidth().padding(vertical = 2.dp))
        ref != null -> {
            // N-3b-2+AR-2 残余：ref 校验三态——Found 有 uri=有效态（title 卡可点）；Missing=诚实错误态；
            // Loading/Failed 区分呈现；null=未启用校验
            when (val outcome = lookup?.invoke(ref)) {
                null -> Text(
                    "〔链接引用 $ref——本界面未启用校验〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is CitationOutcome.Found -> if (!outcome.entity.uri.isNullOrBlank())
                    JsxLinkTitleCard(url = outcome.entity.uri!!, title = outcome.entity.name)
                else Text(
                    "〔引用 $ref 无 uri〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CitationOutcome.Loading -> Text(
                    "〔引用 $ref 加载中——缓存未就绪〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is CitationOutcome.Failed -> Text(
                    "〔引用 $ref 查询失败：${outcome.reason}〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                CitationOutcome.Missing -> Text(
                    "〔引用不存在：$ref〕",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        else -> Text(
            "〔link 缺少 url/ref〕",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** title 卡——LinkPreviewCard 同风格（title 主线 + url 副行 + 点按打开）。 */
@Composable
private fun JsxLinkTitleCard(url: String, title: String) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(
        Modifier.fillMaxWidth()
            .border(1.dp, scheme.outline, RoundedCornerShape(10.dp))
            .clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        shape = RoundedCornerShape(10.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.3f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Link, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(url, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.Launch, contentDescription = "打开", tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun renderCiteBadge(c: ComponentNode) {
    val ref = staticText(c.attrs["ref"])
    val refsRaw = c.attrs["refs"]
    val lookup = LocalCitationLookup.current
    var error = false
    val label = when {
        ref != null -> {
            // N-3b-2+AR-2 残余：ref 校验三态（PART 12）——Found=有效态（显示登记名）；Missing=诚实错误态；
            // Loading=加载占位；Failed=失败可见；null=未启用校验照现状
            when (val outcome = lookup?.invoke(ref)) {
                null -> "引用 · $ref"
                is CitationOutcome.Found -> "引用 · ${outcome.entity.name}"
                CitationOutcome.Loading -> "引用 · $ref（加载中）"
                is CitationOutcome.Failed -> { error = true; "引用查询失败：$ref" }
                CitationOutcome.Missing -> { error = true; "引用不存在：$ref" }
            }
        }
        refsRaw is JsxAttrValue.Expr -> {
            // refs=JS 数组表达式：JSON 解析显示数量；不可解析仅「引用」（诚实，不伪造计数）
            val n = runCatching { org.json.JSONArray(refsRaw.raw).length() }.getOrNull()
            if (n != null && n > 0) "引用 ×$n" else "引用"
        }
        else -> "引用"
    }
    CitationPill(label, error = error)
}

@Composable
private fun renderCodeCiteBadge(c: ComponentNode) {
    val start = staticText(c.attrs["line_range_start"])
    val end = staticText(c.attrs["line_range_end"])
    val tool = staticText(c.attrs["tool"])
    val cid = staticText(c.attrs["citation_id"])
    val range = when {
        start != null && end != null -> " L$start-$end"
        start != null -> " L$start"
        else -> ""
    }
    val tail = listOfNotNull(tool?.let { " · $it" }, cid?.let { " · $it" }).joinToString("")
    CitationPill("代码引用$range$tail")
}

/** 引用徽标——badge 视觉词表对齐（pill/primary 12% 底）；error=true=引用不存在错误态（PART 18 诚实降级）。 */
@Composable
private fun CitationPill(label: String, error: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val fg = if (error) scheme.error else scheme.primary
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = fg.copy(alpha = 0.12f),
        border = androidx.compose.foundation.BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(color = fg, fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(horizontal = RSpacing.x2, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun renderFileCiteCard(c: ComponentNode) {
    val ref = staticText(c.attrs["ref"])
    if (ref == null) {
        Text("〔filecite 缺少 ref〕", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        return
    }
    val start = staticText(c.attrs["line_range_start"])
    val end = staticText(c.attrs["line_range_end"])
    val rangeMeta = when {
        start != null && end != null -> "L$start-$end"
        start != null -> "L$start"
        else -> null
    }
    // N-3b-2+AR-2 残余：ref 校验三态（PART 12「必须真实文件引用」）——Found=有效态（登记名/uri）；
    // Missing=诚实错误态；Loading/Failed 区分呈现；null=未启用校验照现状
    val lookup = LocalCitationLookup.current
    when (val outcome = lookup?.invoke(ref)) {
        null -> FileCiteCard(name = ref.substringAfterLast('/').ifBlank { ref }, rangeMeta = rangeMeta)
        is CitationOutcome.Found ->
            FileCiteCard(name = outcome.entity.name, rangeMeta = rangeMeta, subtitle = outcome.entity.uri)
        CitationOutcome.Loading ->
            Text("〔引用 $ref 加载中——缓存未就绪〕", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        is CitationOutcome.Failed ->
            Text("〔引用 $ref 查询失败：${outcome.reason}〕", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        CitationOutcome.Missing ->
            Text("〔引用不存在：$ref〕", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** 文件引用卡——FileBlock 同族（图标容器+名称+行号区间）；subtitle=登记 uri（N-3b-2 有效态）；无 uri → 无打开按钮（诚实，PART 18）。 */
@Composable
private fun FileCiteCard(name: String, rangeMeta: String?, subtitle: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().border(1.dp, scheme.outline, RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.3f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(scheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(fileIconFor(FileSpec(name = name, type = null, size = null, desc = null, uri = null)), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val meta = listOfNotNull(rangeMeta, subtitle?.let { "· $it" }).joinToString(" ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun renderFileNavList(items: List<String>) {
    if (items.isEmpty()) {
        // 不可解析/空 → 诚实占位（不伪造导航列表）
        Text("〔filenavlist 无可解析 items〕", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { name -> FileCiteCard(name = name, rangeMeta = null) }
    }
}

// ---- 降级（PART 18） ----

@Composable
private fun renderFallbackComponent(c: Element, source: String) {
    if (c.original.children.isNotEmpty()) {
        // 容器类降级：子级递归渲染（内容保留，布局语义丢失——如实降级）
        Column(Modifier.fillMaxWidth()) { renderChildren(source, c) }
    } else {
        Text(
            source.substring(c.original.start, c.original.end),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- 属性解析工具 ----

internal fun staticText(v: JsxAttrValue?): String? = (v as? JsxAttrValue.Static)?.text?.trim()?.takeIf { it.isNotEmpty() }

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

/** 只拼接计划中已选中的文字；含组件则逐节点渲染，绝不再求值。 */
internal fun textContent(nodes: List<ExpandedNode>): String? {
    val sb = StringBuilder()
    for (n in nodes) {
        if (n !is ExpandedNode.Text) return null
        sb.append(n.value)
    }
    return sb.toString().ifEmpty { null }
}

/**
 * AR-4 修复：图片字节加载共享助手（JsxImage/RichImage 同族逻辑收敛单实现——双实现是原安全缺口温床）。
 * 安全与诚实边界（失败=failed 态可见反馈）：
 * - http/https：validateImageUrl 逐跳（初始+每一重定向目标——原实现自动重定向无复验=SSRF 可绕私网）；
 *   instanceFollowRedirects=false 手动跟随≤3 跳；读取大小上限 12MB（原 readBytes 无上限=内存耗尽；降采样在全量读入后，上限必须前置）。
 * - AR-4 加固（Astra 裁决）：suspend+逐跳/读循环 ensureActive 取消桥（组合离开→协程取消→加载停止）；
 *   30s 总 deadline；重定向前断开前一跳连接（原 finally 只关最后一跳）。
 * - 残余登记：DNS 校验与实际连接分离的重解析窗口（TOCTOU，与 W0-07 同类；IP pinning 未做——未攻击复现）。
 * - data:image：base64 预检+解码后双上限。
 * - file/裸路径：UriGuard 沙箱门（W0-13 语义不变）。
 */
internal suspend fun loadImageBytes(context: android.content.Context, url: String): ByteArray {
    currentCoroutineContext().ensureActive() // AR-4 v2（Astra 裁决）：入口取消检查（file/data 分支亦覆盖）
    val maxBytes = 12L * 1024 * 1024
    if (url.startsWith("data:image")) {
        val encoded = url.substringAfter("base64,", "")
        if (encoded.length.toLong() * 3 / 4 > maxBytes) error("图片数据超大小上限")
        val bytes = Base64.getMimeDecoder().decode(encoded)
        if (bytes.size > maxBytes) error("图片超大小上限（${bytes.size} 字节）")
        return bytes
    }
    if (url.startsWith("http")) {
        var current = url
        var hops = 0
        // AR-4 加固 v2（Astra 复审）：单调时钟（elapsedRealtime，不受系统时间调整影响）+ 读完成复核（跨 deadline 的 EOF 正常返回不算成功）
        val deadline = android.os.SystemClock.elapsedRealtime() + 30_000L
        var conn: java.net.HttpURLConnection? = null
        try {
            while (true) {
                currentCoroutineContext().ensureActive() // 协作式取消检查（Astra 登记：仅阻塞调用前检查，不能打断进行中的阻塞读——软取消边界如实）
                if (android.os.SystemClock.elapsedRealtime() > deadline) error("图片加载超时（>30s）")
                validateImageUrl(current) // 逐跳复验（AR-4：SSRF 收口完整）
                val c = URL(current).openConnection() as java.net.HttpURLConnection
                // AR-4 v2（Astra 裁决）：connect/read 超时按剩余预算缩短（不超总 deadline——阻塞阶段剩余约束）
                val remaining = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                c.connectTimeout = minOf(8000L, remaining).toInt().coerceAtLeast(1)
                c.readTimeout = minOf(15000L, remaining).toInt().coerceAtLeast(1)
                c.instanceFollowRedirects = false // AR-4：禁自动重定向——手动逐跳 SSRF 复验
                runCatching { conn?.disconnect() } // AR-4 加固：重定向前释放前一跳连接
                conn = c
                val code = c.responseCode
                if (code in 301..308) {
                    val loc = c.getHeaderField("Location") ?: error("重定向缺 Location 头")
                    if (++hops > 3) error("重定向过多（>3）")
                    runCatching { c.disconnect() } // AR-4 加固 v2：Location 分支立即释放（Astra 复审：原实现到下一跳才断）
                    current = URL(URL(current), loc).toString() // 相对 Location 解析（URL context 构造）
                    continue
                }
                if (code !in 200..299) error("HTTP $code")
                val out = java.io.ByteArrayOutputStream()
                c.inputStream.use { input ->
                    val buf = ByteArray(8192)
                    while (true) {
                        currentCoroutineContext().ensureActive() // 协作式取消检查（同上，软边界）
                        if (android.os.SystemClock.elapsedRealtime() > deadline) error("图片加载超时（>30s）")
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (out.size() + n > maxBytes) error("图片超大小上限（>${maxBytes / 1024 / 1024}MB）")
                        out.write(buf, 0, n)
                    }
                }
                // AR-4 加固 v2：读完成复核——最后一次 read 跨 deadline 后返回 EOF 不得算成功（Astra 复审）
                if (android.os.SystemClock.elapsedRealtime() > deadline) error("图片加载超时（>30s）")
                return out.toByteArray()
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
    // W0-13：file/裸路径仅限应用私有沙箱，其余拦截（落入失败态可见反馈）
    if (!UriGuard.isReadable(context, url)) error("图片地址在应用沙箱外，已被安全策略拦截")
    val f = File(url.removePrefix("file://"))
    if (f.length() > maxBytes) error("图片超大小上限")
    return f.readBytes()
}
