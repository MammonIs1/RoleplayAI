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
import ai.roleplay.domain.rendering.ChoiceDomain
import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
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

/** 同步适配只用于 JVM 验证，规划和生产走同一入口。 */
internal fun componentPlanState(
    segments: List<FoldParser.Segment>,
    scope: MessageScope?,
): State<ComponentPlanSnapshot> = derivedStateOf { expandComponentPage(segments, scope?.snapshot()) }

/**
 * Production plan loader. Alias resolution and expansion only receive the immutable
 * [MessageScopeSnapshot] and run on Default. While a new generation
 * is pending, the previous tree remains mounted so IME/slider callbacks do not lose focus;
 * [BlockEvents] rejects discrete actions until the matching plan is published.
 */
@Composable
internal fun rememberComponentPlanState(
    segments: List<FoldParser.Segment>,
    scope: MessageScope?,
    pageKey: Any,
): State<ComponentPlanSnapshot> {
    val snapshotRevision = scope?.revision ?: 0L
    val snapshot = remember(scope, snapshotRevision) { scope?.snapshot() }
    val holder = remember(pageKey, scope) {
        mutableStateOf(ComponentPlanSnapshot(emptyMap(), snapshot, null))
    }
    val exposed = remember(holder, scope) {
        derivedStateOf {
            val current = holder.value
            if (current.computedRevision == (scope?.revision ?: 0L)) current
            else ComponentPlanSnapshot(current.plans, scope?.snapshot(current.scope?.aliases.orEmpty()), null)
        }
    }
    androidx.compose.runtime.LaunchedEffect(holder, snapshotRevision) {
        val requested = snapshot
        val result = withContext(Dispatchers.Default) {
            currentCoroutineContext().ensureActive()
            val page = expandComponentPage(segments, requested)
            currentCoroutineContext().ensureActive()
            page
        }
        // LaunchedEffect cancellation normally rejects stale work; recheck the live
        // revision at the UI boundary as a second guard for a non-cooperative pure
        // planner that happened to finish in the same frame as another edit.
        val liveRevision = scope?.revision ?: 0L
        if (liveRevision == snapshotRevision) {
            holder.value = result
        }
    }
    return exposed
}

/** 兼容纯 JVM 测试的旧 map 入口；生产 UI 使用 [rememberComponentPlanState] 携带代次和快照。 */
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
 * 输入允许同帧连续的 IME 事件，不在每个字符到达时强制重算整条消息；回填复核本页已发布的代次及别名。
 */
internal class BlockEvents(
    val scope: MessageScope?,
    private val block: JsxBlock.Parsed,
    private val page: State<ComponentPlanSnapshot>,
    displayed: JsxPlan.Ready,
    submit: ((Map<String, Any?>) -> Unit)?,
    private val source: String,
    private val blockSeed: String,
) {
    private var active = false
    private var displayedPlan: JsxPlan.Ready = displayed
    private var displayedRevision = scope?.revision ?: 0L
    var aliases: ControlAliases = page.value.scope?.aliases.orEmpty()
        private set
    private var controls = controlsOf(displayed)
    private var draftOwners = displayed.draftOwners()
    private var sendToDraft = submit
    // A discrete choice invalidates the currently displayed plan immediately. Continuous
    // text/slider updates are allowed to arrive before Compose has had a chance to call
    // update(), so they do not set this flag themselves.
    private var discretePlanInvalidated = false
    private var lastWriteRevision = displayedRevision
    private var generationPending = false
    private var dateDialog: DateDialog? = null
    val editable = scope != null && block.complete
    val offersDraft: Boolean get() = editable && !generationPending && sendToDraft != null
    /** UI 与回调共用发布检查。pending 可以保留旧树供连续输入，但不能继续显示为可选择。 */
    val offersChoice: Boolean get() {
        val snapshot = page.value
        return editable && !generationPending && !discretePlanInvalidated &&
            scope?.revision == displayedRevision && snapshot.ready && snapshot.revision == displayedRevision &&
            snapshot.plans[block] === displayedPlan && aliases == snapshot.scope?.aliases
    }

    val revision: Long get() = displayedRevision

    fun attach() { active = true }
    fun dispose() {
        active = false
        dateDialog = null
    }

    /** 计划重算不替换事件对象；仅更新当前只读计划、代次和仍可编辑的控件键。 */
    fun update(
        displayed: JsxPlan.Ready,
        revision: Long,
        submit: ((Map<String, Any?>) -> Unit)? = sendToDraft,
        readyForRevision: Boolean = true,
        aliases: ControlAliases = this.aliases,
    ) {
        if (displayedPlan !== displayed || revision != displayedRevision || !readyForRevision || this.aliases != aliases) {
            dateDialog = null
        }
        if (displayedPlan !== displayed) draftOwners = displayed.draftOwners()
        if (displayedPlan !== displayed || this.aliases !== aliases) {
            this.aliases = aliases
            controls = controlsOf(displayed)
        }
        displayedPlan = displayed
        displayedRevision = revision
        sendToDraft = submit
        generationPending = !readyForRevision
        if (readyForRevision) discretePlanInvalidated = false
        lastWriteRevision = revision
    }

    fun keyAllowed(key: String): Boolean = key in controls

    private fun revisionAllowed(expectedRevision: Long?): Boolean {
        if (expectedRevision != null && expectedRevision != displayedRevision) return false
        val scopeRevision = scope?.revision ?: displayedRevision
        return scopeRevision == displayedRevision || scopeRevision == lastWriteRevision
    }

    /** 连续 IME/滑块事件允许沿用同一帧旧代次，但已移除的控件键不能写回。 */
    fun edit(key: String, value: Any?, expectedRevision: Long? = null) {
        if (!active || !editable || !revisionAllowed(expectedRevision)) return
        val field = controls[key] ?: return
        if (field.tag == "checkbox") return // 复选框是离散选择，不能从连续编辑入口写入
        val checked = field.original.scalar?.normalize(value) ?: return
        scope?.set(key, checked)
        lastWriteRevision = scope?.revision ?: displayedRevision
    }

    /** 离散点击与连续键入不同：若条件/选项已变化，即使尚未重组，也不要写回旧选择。 */
    fun choose(key: String, value: Any?, expectedRevision: Long? = null, expectedDomain: ChoiceDomain? = null) {
        if (!active || (expectedRevision != null && expectedRevision != displayedRevision) || !offersChoice) return
        val field = controls[key] ?: return
        when (field.tag) {
            "checkbox" -> if (value !is Boolean) return
            "radio-group", "segmented-control", "select" -> Unit
            else -> return // 文本和滑块只收连续输入；日期只收弹层的确认或清空
        }
        // 相同代次若重新发布计划，也不接受旧弹层的回调；这里比较的是授权实例，不是别名值。
        if (expectedDomain != null && expectedDomain !== field.choices) return
        val radio = field.original.radioGroup
        if (radio != null && radio.selection(value) == null) return
        field.choices?.let { domain ->
            if (value != null) {
                if (domain.entry(value) == null) return
            } else {
                if (!domain.clearable) return
                val state = domain.current(scope, key)
                if (state == ChoiceState.Unset || state == ChoiceState.Cleared) return
            }
        }
        commitChoice(key, value)
    }

    /** 同一代次内重开日历也需要新凭据；不能仅按字段键或复用的静态日期域识别弹层。 */
    class DateDialog(val key: String, val field: ExpandedNode.Element, val revision: Long)

    fun openDate(key: String, field: ExpandedNode.Element, revision: Long): DateDialog? {
        if (!active || !offersChoice || revision != displayedRevision || controls[key] !== field ||
            field.original.dateDomain == null || dateDialog != null) return null
        return DateDialog(key, field, revision).also { dateDialog = it }
    }

    fun dismissDate(dialog: DateDialog) {
        if (dateDialog === dialog) dateDialog = null
    }

    private fun accepts(dialog: DateDialog) = dateDialog === dialog && active && offersChoice &&
        dialog.revision == displayedRevision && controls[dialog.key] === dialog.field

    fun confirmDate(dialog: DateDialog, utcMillis: Long) {
        if (!accepts(dialog)) return
        val date = dialog.field.original.dateDomain?.fromUtc(utcMillis) ?: return
        commitChoice(dialog.key, date)
    }

    fun clearDate(dialog: DateDialog) {
        if (!accepts(dialog)) return
        val domain = dialog.field.original.dateDomain ?: return
        if (domain.canClear(domain.current(scope, dialog.key))) commitChoice(dialog.key, null)
    }

    private fun commitChoice(key: String, value: Any?) {
        dateDialog = null
        scope?.set(key, value)
        lastWriteRevision = scope?.revision ?: displayedRevision
        discretePlanInvalidated = true
    }

    fun draftProjection(form: ExpandedNode.Element) =
        projectForm(source, blockSeed, form, scope, aliases, ::keyAllowed)

    fun ownsDraftAction(form: ExpandedNode.Element, button: ExpandedNode.Element) =
        offersDraft && draftOwners[button] === form

    /** UI 只能提交表单和按钮的实例，不能提供自己的字段、投影逻辑或回调。 */
    fun fillDraft(form: ExpandedNode.Element, button: ExpandedNode.Element, expectedRevision: Long) {
        if (!active || !ownsDraftAction(form, button) || discretePlanInvalidated || !revisionAllowed(expectedRevision)) return
        // IME 写入到下次重组之前也可能出现重复 id，或由相邻块消耗额度使整个表单降级。
        // 仅同步重算已确认同一声明表时才可沿用同帧投影；异步计划 pending 必须拒绝。
        val current = page.value
        if (!current.ready || current.revision != scope?.revision || current.plans[block] !is JsxPlan.Ready ||
            aliases != current.scope?.aliases) return
        if (current.plans[block] !== displayedPlan && (current.revision == displayedRevision ||
                controls.values.any { it.choices != null || it.original.dateDomain != null })) return
        val result = draftProjection(form) as? FormProjection.Ready ?: return
        sendToDraft?.invoke(result.values)
    }

    private fun controlsOf(plan: JsxPlan.Ready): Map<String, ExpandedNode.Element> {
        if (source.isEmpty() || blockSeed.isEmpty()) return emptyMap()
        return buildMap {
            plan.forEachControl { node ->
                val id = staticText(node.attrs["id"])
                if (id == null || !aliases.isAmbiguous(id)) {
                    put(controlKey(source, blockSeed, emptyList(), node.original), node)
                }
            }
        }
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
                    BlockEvents(messageScope, parsed, planState, ready, onFormSubmit, seg.rawText, seg.blockSeed)
                }
                events.update(ready, pageSnapshot.revision, onFormSubmit, pageSnapshot.ready, pageSnapshot.scope?.aliases.orEmpty())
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
