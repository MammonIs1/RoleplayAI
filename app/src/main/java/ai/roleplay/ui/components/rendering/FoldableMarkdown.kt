package ai.roleplay.ui.components.rendering

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.roleplay.domain.rendering.EmptyExprScope
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.expandJsx
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** AR-21：只存偏离默认值的折叠选择。显式记录写入顺序，不依赖快照 Map 的迭代顺序。 */
internal class FoldStateCache(private val limit: Int = 2_000) {
    init { require(limit > 0) }
    private val overrides = mutableStateMapOf<String, Long>()
    private var sequence = 0L

    operator fun get(key: String): Boolean = key in overrides

    fun put(key: String, value: Boolean) {
        if (!value) {
            overrides.remove(key)
            return
        }
        if (overrides.size >= limit && key !in overrides) {
            overrides.remove(overrides.minBy { it.value }.key)
        }
        overrides[key] = ++sequence
    }
}

internal val FoldCollapseCache = FoldStateCache()

/** mikepenz 返回合并文本中的绝对偏移；还原为原分段的锚点 + 段内偏移（D8、AR-16）。 */
internal class MarkdownRun(private val segments: List<FoldParser.Segment>) {
    private val starts = IntArray(segments.size)
    val text = buildString {
        segments.forEachIndexed { i, segment ->
            if (i > 0) append("\n\n")
            starts[i] = length
            append(segment.rawText)
        }
    }

    fun codeKeyAt(offset: Int): String? {
        val index = starts.binarySearch(offset).let { if (it < 0) -it - 2 else it }
        val segment = segments.getOrNull(index) ?: return null
        val relative = offset - starts[index]
        if (relative !in segment.rawText.indices || segment.blockSeed.isEmpty()) return null
        return "code:${segment.blockSeed}:$relative"
    }
}

/** 一条页面的只读展开结果；后台/旧回调只应看到这份快照，不应持有 MessageScope。 */
internal data class ComponentPlanSnapshot(
    val plans: Map<JsxBlock.Parsed, JsxPlan>,
    val scope: MessageScopeSnapshot?,
    /** Null while the immutable snapshot is being expanded off the UI thread. */
    val computedRevision: Long? = scope?.revision,
) {
    val revision: Long get() = scope?.revision ?: 0L
    val ready: Boolean get() = computedRevision == revision
}

/** 所有块先声明静态别名，随后在同一个只读值快照中展开。 */
internal fun componentPlanState(
    segments: List<FoldParser.Segment>,
    scope: MessageScope?,
    pageKey: Any = segments,
): State<ComponentPlanSnapshot> {
    val blockSegments = segments.mapNotNull { seg ->
        val block = seg.jsx as? JsxBlock.Parsed ?: return@mapNotNull null
        seg to block
    }
    val blocks = blockSegments.map { it.second }
    scope?.beginAliasPage(pageKey)
    if (scope != null) {
        // beginAliasPage 先清理本页之外的声明，再以同一页快照注册全部块。
        blockSegments.forEach { (seg, block) ->
            registerControlAliases(seg.rawText, seg.blockSeed, scope, block)
        }
    }
    return derivedStateOf {
        val snapshot = scope?.snapshot()
        ComponentPlanSnapshot(expandJsx(blocks, snapshot ?: EmptyExprScope), snapshot, snapshot?.revision ?: 0L)
    }
}

/**
 * Production plan loader. Alias registration stays on the Compose side, but expansion only
 * receives the immutable [MessageScopeSnapshot] and runs on Default. While a new generation
 * is pending, the previous tree remains mounted so IME/slider callbacks do not lose focus;
 * [BlockEvents] rejects discrete actions until the matching plan is published.
 */
@Composable
internal fun rememberComponentPlanState(
    segments: List<FoldParser.Segment>,
    scope: MessageScope?,
    pageKey: Any,
): State<ComponentPlanSnapshot> {
    val blockSegments = remember(segments) {
        segments.mapNotNull { segment ->
            val block = segment.jsx as? JsxBlock.Parsed ?: return@mapNotNull null
            segment to block
        }
    }
    val blocks = remember(blockSegments) { blockSegments.map { it.second } }

    scope?.beginAliasPage(pageKey)
    if (scope != null) {
        blockSegments.forEach { (segment, block) ->
            registerControlAliases(segment.rawText, segment.blockSeed, scope, block)
        }
    }
    val snapshot = scope?.snapshot()
    val snapshotRevision = snapshot?.revision ?: 0L
    val holder = remember(pageKey, scope) {
        mutableStateOf(ComponentPlanSnapshot(emptyMap(), snapshot, null))
    }
    val exposed = remember(holder, snapshotRevision) {
        derivedStateOf {
            val current = holder.value
            if (current.computedRevision == snapshotRevision) current
            else ComponentPlanSnapshot(current.plans, snapshot, null)
        }
    }
    androidx.compose.runtime.LaunchedEffect(pageKey, snapshotRevision) {
        val requested = snapshot
        holder.value = ComponentPlanSnapshot(holder.value.plans, requested, null)
        val result = withContext(Dispatchers.Default) {
            currentCoroutineContext().ensureActive()
            val plans = expandJsx(blocks, requested ?: EmptyExprScope)
            currentCoroutineContext().ensureActive()
            ComponentPlanSnapshot(plans, requested, requested?.revision ?: 0L)
        }
        // LaunchedEffect cancellation normally rejects stale work; recheck the live
        // revision at the UI boundary as a second guard for a non-cooperative pure
        // planner that happened to finish in the same frame as another edit.
        val liveRevision = scope?.snapshot()?.revision ?: 0L
        if (liveRevision == snapshotRevision) {
            holder.value = result
        }
    }
    return exposed
}

/** 兼容纯 JVM 测试的旧 map 入口；生产 UI 使用 [componentPlanState] 携带代次和快照。 */
internal fun componentPlans(
    segments: List<FoldParser.Segment>,
    scope: MessageScope?,
): State<Map<JsxBlock.Parsed, JsxPlan>> {
    val state = componentPlanState(segments, scope)
    return derivedStateOf { state.value.plans }
}

/** 一次输入可能使同消息另一块抢先耗尽额度。重组前旧按钮的回调也不能把已降级表单写入草稿。 */
internal fun guardDraft(
    plans: State<Map<JsxBlock.Parsed, JsxPlan>>,
    block: JsxBlock.Parsed,
    displayed: JsxPlan.Ready,
    submit: (Map<String, Any?>) -> Unit,
): (Map<String, Any?>) -> Unit = { values ->
    if (block.complete && plans.value[block] === displayed) submit(values)
}

/**
 * 一份已显示的块计划持有一次交互权限。组合提交后才启用；计划替换或气泡离开时旧回调失效。
 * 输入允许同帧连续的 IME 事件，不在每个字符到达时强制重算整条消息；提交另由 guardDraft 复核。
 */
internal class BlockEvents(
    val scope: MessageScope?,
    private val block: JsxBlock.Parsed,
    private val plans: State<Map<JsxBlock.Parsed, JsxPlan>>,
    private val displayed: JsxPlan.Ready,
    submit: ((Map<String, Any?>) -> Unit)?,
    private val source: String = "",
    private val blockSeed: String = "",
) {
    private var active = false
    private var displayedPlan: JsxPlan.Ready = displayed
    private var displayedRevision = scope?.snapshot()?.revision ?: 0L
    private var activeKeys: Set<String> = controlKeys(displayed, source, blockSeed)
    private var sendToDraft = submit
    // A discrete choice invalidates the currently displayed plan immediately. Continuous
    // text/slider updates are allowed to arrive before Compose has had a chance to call
    // update(), so they do not set this flag themselves.
    private var discretePlanInvalidated = false
    private var lastWriteRevision = displayedRevision
    private var generationPending = false
    val editable = scope != null && block.complete
    val offersDraft: Boolean get() = editable && !generationPending && sendToDraft != null

    val revision: Long get() = displayedRevision

    fun attach() { active = true }
    fun dispose() { active = false }

    /** 计划重算不替换事件对象；仅更新当前只读计划、代次和仍可编辑的控件键。 */
    fun update(
        displayed: JsxPlan.Ready,
        revision: Long,
        submit: ((Map<String, Any?>) -> Unit)? = sendToDraft,
        readyForRevision: Boolean = true,
    ) {
        displayedPlan = displayed
        displayedRevision = revision
        activeKeys = controlKeys(displayed, source, blockSeed)
        sendToDraft = submit
        generationPending = !readyForRevision
        if (readyForRevision) discretePlanInvalidated = false
        lastWriteRevision = revision
    }

    private fun current(expectedRevision: Long?): Boolean =
        active && editable &&
            (expectedRevision == null || expectedRevision == displayedRevision) &&
            plans.value[block] === displayedPlan

    private fun keyAllowed(key: String): Boolean = source.isEmpty() || key in activeKeys

    private fun revisionAllowed(expectedRevision: Long?): Boolean {
        if (expectedRevision != null && expectedRevision != displayedRevision) return false
        val scopeRevision = scope?.snapshot()?.revision ?: displayedRevision
        return scopeRevision == displayedRevision || scopeRevision == lastWriteRevision
    }

    /** 连续 IME/滑块事件允许沿用同一帧旧代次，但已移除的控件键不能写回。 */
    fun edit(key: String, value: Any?, expectedRevision: Long? = null) {
        // 连续输入不因同帧重算而丢失；activeKeys 仍会阻止已从当前计划移除的旧控件。
        if (active && editable &&
            revisionAllowed(expectedRevision) &&
            keyAllowed(key)
        ) {
            scope?.set(key, value)
            lastWriteRevision = scope?.snapshot()?.revision ?: displayedRevision
        }
    }

    /** 离散点击与连续键入不同：若条件/选项已变化，即使尚未重组，也不要写回旧选择。 */
    fun choose(key: String, value: Any?, expectedRevision: Long? = null) {
        if (generationPending) return
        if (current(expectedRevision) && keyAllowed(key)) {
            scope?.set(key, value)
            lastWriteRevision = scope?.snapshot()?.revision ?: displayedRevision
            discretePlanInvalidated = true
        }
    }

    fun fillDraft(project: () -> FormProjection) {
        fillDraft(null, project)
    }

    fun fillDraft(expectedRevision: Long?, project: () -> FormProjection) {
        if (!active || !offersDraft || discretePlanInvalidated || generationPending) return
        if (!revisionAllowed(expectedRevision)) return
        val form = project() as? FormProjection.Ready ?: return
        sendToDraft?.invoke(form.values)
    }

    private fun controlKeys(plan: JsxPlan.Ready, source: String, blockSeed: String): Set<String> {
        if (source.isEmpty() || blockSeed.isEmpty()) return emptySet()
        val out = mutableSetOf<String>()
        fun walk(nodes: List<ai.roleplay.domain.rendering.ExpandedNode>) {
            nodes.forEach { node ->
                val element = node as? ai.roleplay.domain.rendering.ExpandedNode.Element ?: return@forEach
                if (element.tag in formControlTags) {
                    out += controlKey(source, blockSeed, element.eachInstance, element.original)
                }
                walk(element.children)
            }
        }
        walk(plan.roots)
        return out
    }
}

/**
 * T-FOLDSYS F1：可折叠消息渲染。
 *
 * - 按 [FoldParser] 规则表切块：超长代码/结构化数据/表格/列表/章节自动折叠；
 * - 折叠态：标题行（类型徽标+标题+行数）+ 首行预览 + 复制本块；
 * - 展开态：完整渲染（RichMarkdown）+ 收起；
 * - 状态按 seed（含 versionId）隔离：编辑/重生成/分支不串扰；
 * - 连续非折叠块合并为一次 RichMarkdown 渲染（避免逐段渲染的间距漂移）。
 */
@Composable
fun FoldableMarkdown(
    content: String,
    seed: String,
    modifier: Modifier = Modifier,
    citationLookup: ((String) -> CitationOutcome)? = null, // 已提交版本的正文与 JSX 共用同一会话快照
    messageScope: MessageScope? = null, // N-4-2：消息作用域状态（控件受控接线；null=控件禁用态）
    onFormSubmit: ((Map<String, Any?>) -> Unit)? = null, // 表单批：提交处理器（null=submit 按钮禁用态）
) {
    when (val page = rememberFoldPage(content, seed)) {
        is FoldPage.Loading -> Text(page.text, modifier, style = MaterialTheme.typography.bodyLarge)
        is FoldPage.Failed -> Column(modifier) { ComponentSource(page.pages, "未能排版，以下为消息原文。") }
        is FoldPage.Ready -> key(page) {
            FoldContent(page, modifier, citationLookup, messageScope, onFormSubmit)
        }
    }
}

@Composable
private fun FoldContent(
    page: FoldPage.Ready,
    modifier: Modifier,
    citationLookup: ((String) -> CitationOutcome)?,
    messageScope: MessageScope?,
    onFormSubmit: ((Map<String, Any?>) -> Unit)?,
) {
    val segments = page.segments
    val planState = rememberComponentPlanState(segments, messageScope, page)
    val plans = remember(planState) { derivedStateOf { planState.value.plans } }
    // 用户显式展开/折叠覆盖（null=跟随自动规则）
    // blockSeed 已含消息和版本，独立区分自动折叠卡与卡内代码块。
    fun foldKey(seg: FoldParser.Segment) = "fold:${seg.blockSeed}"
    val clipboard = LocalClipboardManager.current
    var copiedId by remember { mutableStateOf<String?>(null) }

    Column(modifier) {
        var textRun = mutableListOf<FoldParser.Segment>()
        @Composable
        fun flushTextRun() {
            if (textRun.isNotEmpty()) {
                val run = MarkdownRun(textRun)
                RichMarkdown(run.text, Modifier.fillMaxWidth(), run::codeKeyAt)
                textRun = mutableListOf()
            }
        }
        segments.forEach { seg ->
            // 表格不走 mikepenz（0.27.0 无表格渲染组件，真机诊断确认逐格纯文本）：自研 MarkdownTable
            if (seg.kind == FoldParser.Kind.TABLE) {
                val table = when (val block = checkNotNull(seg.table)) {
                    TableBlock.Invalid -> {
                        textRun.add(seg)
                        return@forEach
                    }
                    is TableBlock.Limited -> {
                        flushTextRun()
                        ComponentSource(block.pages, block.notice)
                        return@forEach
                    }
                    is TableBlock.Ready -> block.table
                }
                flushTextRun()
                if (!seg.autoCollapse) {
                    MarkdownTable(table, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    return@forEach
                }
                val expandedT = FoldCollapseCache[foldKey(seg)]
                FoldSegmentCard(
                    segment = seg,
                    expanded = expandedT,
                    onToggle = { FoldCollapseCache.put(foldKey(seg), !expandedT) },
                    onCopy = {
                        clipboard.setText(AnnotatedString(seg.rawText))
                        copiedId = seg.id
                    },
                    copied = copiedId == seg.id,
                    expandedContent = { MarkdownTable(table, Modifier.fillMaxWidth()) },
                )
                return@forEach
            }
            // 图表/交付文件/链接卡：视觉块，不折叠、不进 textRun
            if (seg.kind == FoldParser.Kind.CHART) {
                flushTextRun()
                ChartBlock(seg.rawText, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                return@forEach
            }
            if (seg.kind == FoldParser.Kind.FILE) {
                flushTextRun()
                FileBlock(seg.rawText, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                return@forEach
            }
            if (seg.kind == FoldParser.Kind.LINK) {
                flushTextRun()
                LinkPreviewCard(seg.rawText.trim(), Modifier.fillMaxWidth().padding(vertical = 2.dp))
                return@forEach
            }
            // N-1b · JSX 组件块：原生渲染（specs/01 PART 4/5/6 静态子集；不折叠、不进 textRun）
            // N-3b-2：citationLookup 透传（ref 校验——主聊天界面启用）
            val jsx = seg.jsx
            if (jsx != null) {
                flushTextRun()
                if (jsx is JsxBlock.Literal) {
                    ComponentSource(page.literals.getValue(jsx), "未渲染组件：${jsx.reason}")
                    return@forEach
                }
                val parsed = jsx as JsxBlock.Parsed
                val pageSnapshot = planState.value
                val plan = pageSnapshot.plans[parsed]
                if (plan == null) {
                    key(seg.blockSeed, seg.rawText) { ComponentSource(seg.rawText, "正在准备组件快照…") }
                    return@forEach
                }
                if (plan is JsxPlan.Literal) {
                    key(seg.blockSeed, seg.rawText) { ComponentSource(seg.rawText, plan.reason) }
                    return@forEach
                }
                if (messageScope == null && onFormSubmit != null) {
                    Text("交互缓存已满。为保留已填写的内容，本块暂为只读。", style = MaterialTheme.typography.bodySmall)
                }
                val ready = plan as JsxPlan.Ready
                val events = remember(page, parsed, messageScope) {
                    BlockEvents(messageScope, parsed, plans, ready, onFormSubmit, seg.rawText, seg.blockSeed)
                }
                events.update(ready, pageSnapshot.revision, onFormSubmit, pageSnapshot.ready)
                DisposableEffect(events) {
                    events.attach()
                    onDispose { events.dispose() }
                }
                NativeJsxBlock(
                    seg.rawText,
                    ready,
                    events,
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    citationLookup = citationLookup,
                    blockSeed = seg.blockSeed, // N-5A-1：结构派生块身份（流式追加稳定，specs/06 §3.1）
                )
                return@forEach
            }
            if (seg.kind == FoldParser.Kind.TEXT || !seg.autoCollapse) {
                textRun.add(seg)
                return@forEach
            }
            flushTextRun()
            val expanded = FoldCollapseCache[foldKey(seg)]
            FoldSegmentCard(
                segment = seg,
                expanded = expanded,
                onToggle = { FoldCollapseCache.put(foldKey(seg), !expanded) },
                onCopy = {
                    clipboard.setText(AnnotatedString(seg.rawText)) // 复制当前块原始内容（含全部后代）
                    copiedId = seg.id
                },
                copied = copiedId == seg.id,
            )
        }
        flushTextRun()
        if (citationLookup != null && page.mayHaveRefs) {
            // 外层 key(page) 整体替换来源投影，不向新版本发布旧来源。
            val refs by produceState<BodyRefs?>(null) {
                value = withContext(Dispatchers.Default) { bodyReferences(segments) }
            }
            refs?.let { found ->
                sourceCards(found, citationLookup).forEach { card -> key(card.id, card.url) { SourceRow(card) } }
                found.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun SourceRow(card: SourceCard) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    var openFailed by remember { mutableStateOf(false) }
    val url = card.url
    val open = if (url == null) Modifier else Modifier.clickable(onClickLabel = "打开来源网页") {
        openFailed = try { uriHandler.openUri(url); false } catch (_: Exception) { true }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).then(open),
        shape = MaterialTheme.shapes.small,
        color = colors.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("来源 · [ref:${card.id}]", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(card.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, color = if (card.error) colors.error else colors.onSurface)
            if (url != null) Text(url, style = MaterialTheme.typography.bodySmall, color = colors.primary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (openFailed) Text("无法打开此网页", style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}

@Composable
private fun FoldSegmentCard(
    segment: FoldParser.Segment,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    copied: Boolean,
    expandedContent: (@Composable () -> Unit)? = null,
) {
    // 用户需求：折叠内容特别长时——展开限高 60% 屏 + 卡内独立滚动 + 一键回顶部
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val maxExpandedHeight = LocalConfiguration.current.screenHeightDp.dp * 0.6f
    val scrolledDown = scrollState.value > 240
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.padding(horizontal = RSpacing.x3, vertical = RSpacing.x2)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    if (segment.kind == FoldParser.Kind.FENCE) Icons.Filled.Code else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(18.dp),
                )
                Spacer(Modifier.width(RSpacing.x2))
                Text(
                    segment.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = onCopy) {
                    Icon(
                        if (copied) Icons.Filled.ContentCopy else Icons.Filled.ContentCopy,
                        contentDescription = "复制本块",
                        tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(18.dp),
                    )
                }
                if (expanded && scrolledDown) {
                    // 一键回到折叠块顶部（卡内滚动回 0）
                    IconButton(onClick = { scope.launch { scrollState.animateScrollTo(0) } }) {
                        Icon(
                            Icons.Filled.KeyboardArrowUp,
                            contentDescription = "回到顶部",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(18.dp),
                        )
                    }
                }
                Text(
                    if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(onClick = onToggle)
                        .padding(horizontal = RSpacing.x2, vertical = 4.dp),
                )
            }
            AnimatedVisibility(visible = !expanded) {
                segment.previewLines.firstOrNull()?.let { preview ->
                    Text(
                        preview,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(Modifier.height(RSpacing.x1))
                    // 限高 60% 屏：超长内容卡内滚动，卡头（含收起/回顶部）始终可达
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxExpandedHeight)
                            .verticalScroll(scrollState),
                    ) {
                        if (expandedContent != null) {
                            expandedContent()
                        } else {
                            val run = MarkdownRun(listOf(segment))
                            RichMarkdown(run.text, Modifier.fillMaxWidth(), run::codeKeyAt)
                        }
                    }
                }
            }
        }
    }
}
