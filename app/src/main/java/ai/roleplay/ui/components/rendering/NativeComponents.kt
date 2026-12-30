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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import ai.roleplay.domain.rendering.BlockDirective
import ai.roleplay.domain.rendering.EachBudget
import ai.roleplay.domain.rendering.ChildScope
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ComponentRegistry
import ai.roleplay.domain.rendering.ComponentTreeBuilder
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.EmptyExprScope
import ai.roleplay.domain.rendering.EvalOutcome
import ai.roleplay.domain.rendering.ExprEvalScope
import ai.roleplay.domain.rendering.JsxAttrValue
import ai.roleplay.domain.rendering.RenderBudgets
import ai.roleplay.domain.rendering.JsxGrid
import ai.roleplay.domain.rendering.JsxScanner
import ai.roleplay.domain.rendering.JsxTableGridModel
import ai.roleplay.domain.rendering.RenderPart
import ai.roleplay.domain.rendering.evaluateExpression
import ai.roleplay.domain.rendering.extractTableSpec
import ai.roleplay.domain.rendering.fmt
import ai.roleplay.domain.rendering.isTrueAttr
import ai.roleplay.domain.rendering.parseExpression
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
fun NativeJsxBlock(
    source: String,
    modifier: Modifier = Modifier,
    citationLookup: ((String) -> CitationOutcome)? = null, // N-3b-2+AR-2 残余：引用校验入口（null=本界面未启用校验；三态结果见 CitationOutcome）
    exprScope: ExprEvalScope? = null, // N-4-1c：表达式求值作用域（null=EmptyExprScope 默认拒绝——{x} 字面量，与现状一致）
    messageScope: MessageScope? = null, // N-4-2：消息作用域状态（控件读写；读侧兼作表达式作用域——null=控件禁用态）
    blockSeed: String = "", // N-5A-1（specs/06 §3.1）：结构派生块身份 seed（控件身份元组的块维度；空=未传，v1 过渡期 controlKey 兼用 source 指纹）
    complete: Boolean = true, // N-5A-4（specs/06 §3.5）：JSX 块完成标记——false=流式中/未闭合（控件禁用态，状态无稳定身份可挂）
    onFormSubmit: ((Map<String, Any?>) -> Unit)? = null, // 表单批：提交处理器（null=submit 按钮禁用态——诚实；白名单本地动作）
) {
    // AR-15 渲染负载预算（GPT-6.3 Astra⑤⑥）：源大小前置检查（防超大源解析）——超限诚实降级（保留原文+提示，不静默截断）
    if (source.length > RenderBudgets.maxSourceChars) {
        Text(
            "〔组件块未渲染：源码超预算（${source.length} 字符 > ${RenderBudgets.maxSourceChars}）——按字面保留〕",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.error,
            modifier = modifier,
        )
        return
    }
    val tree = remember(source) {
        ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
    }
    // AR-15：节点数/深度后置检查（建树后）——超限诚实降级
    if (tree.nodeCount > RenderBudgets.maxNodes || tree.maxDepth > RenderBudgets.maxDepth) {
        val reason = if (tree.nodeCount > RenderBudgets.maxNodes)
            "节点数超预算（${tree.nodeCount} > ${RenderBudgets.maxNodes}）"
        else
            "树深度超预算（${tree.maxDepth} > ${RenderBudgets.maxDepth}）"
        Text(
            "〔组件块未渲染：$reason——按字面保留〕",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.error,
            modifier = modifier,
        )
        return
    }
    // N-4-1c：块指令静态配对（remember 级——结构确定性）；条件/迭代解析每组合成（scope 依赖）
    val structure = remember(tree) { BlockDirective.process(tree.roots) }
    val scope = exprScope ?: messageScope ?: EmptyExprScope
    // AR-26：控件 id 别名注册（specs/06 §3.2 修订版；GPT-6.3 Astra④）——渲染前遍历注册（先于子级表达式读取，
    // 同期组合一致）；幂等；组合期副作用如实登记。#each 内 id 控件=歧义禁用。
    messageScope?.let { ms -> registerControlAliases(source, blockSeed, ms, structure) }
    CompositionLocalProvider(
        LocalCitationLookup provides citationLookup,
        LocalExprScope provides scope,
        LocalMessageScope provides messageScope,
        LocalBlockSeed provides blockSeed, // N-5A-2：块身份 seed 下发（控件键结构派生，specs/06 §3.1/3.2）
        LocalJsxComplete provides complete, // N-5A-4：完成标记下发（流式门控，specs/06 §3.5）
        LocalFormSubmitHandler provides onFormSubmit, // 表单批：提交处理器下发（form 容器消费）
    ) {
        Column(modifier) {
            renderParts(source, structure, scope)
        }
    }
}

/**
 * N-4-1c · RenderPart 树渲染（每组合成解析）：
 * - Nodes → 常规节点（内联 Expr 经 LocalExprScope 求值：Ok=结果文本 / Err=字面量 {raw}）；
 * - Degraded → 指令源文字面 + 子内容照常（诚实降级，不隐藏）；
 * - IfBlock → resolveIf 选支（Selected=渲染该支 / None=不渲染 / Degrade=指令字面+全部子内容照常）；
 * - EachBlock → resolveEach 迭代（ChildScope 注入 item/index 逐项渲染；Degrade=指令字面+body 一次照常）。
 */
@Composable
private fun renderParts(
    source: String,
    parts: List<RenderPart>,
    scope: ExprEvalScope,
    // AR-15：#each 累积展开预算线程化（嵌套 EachBlock 共享同一实例——覆盖乘积；每组合 pass 新建）
    eachBudget: EachBudget = EachBudget(RenderBudgets.maxEachTotal),
) {
    parts.forEach { part ->
        when (part) {
            is RenderPart.Nodes -> part.nodes.forEach { renderContentNode(source, it) }
            is RenderPart.Degraded -> {
                Text(
                    part.rawText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                renderParts(source, part.children, scope, eachBudget)
            }
            is RenderPart.IfBlock -> when (val r = BlockDirective.resolveIf(part.branches, scope)) {
                is BlockDirective.IfResolution.Selected -> renderParts(source, part.branches[r.branchIndex].parts, scope, eachBudget)
                BlockDirective.IfResolution.None -> {} // 无 truthy 且无 else → 不渲染（条件语义正常路径）
                is BlockDirective.IfResolution.Degrade -> {
                    Text(
                        part.rawText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    renderParts(source, part.branches.flatMap { it.parts }, scope, eachBudget)
                }
            }
            is RenderPart.EachBlock -> when (val r = BlockDirective.resolveEach(part.itemsExpr, scope)) {
                is BlockDirective.EachResolution.Items -> {
                    // AR-15：单层+累积预算（超限=诚实降级提示，不静默截断/不展开巨型列表）
                    if (r.items.size > RenderBudgets.maxEachItems) {
                        Text(
                            "〔#each 展开超预算（${r.items.size} 项 > 单层上限 ${RenderBudgets.maxEachItems}）——未展开〕",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (!eachBudget.tryConsume(r.items.size)) {
                        Text(
                            "〔#each 累积展开超预算（已用 ${eachBudget.used} + ${r.items.size} > 上限 ${eachBudget.maxTotal}）——未展开〕",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else r.items.forEachIndexed { i, item ->
                        // N-5A-3：实例索引穿透——LocalEachInstance 注入（控件键含实例段，同节点多实例独立状态）
                        CompositionLocalProvider(
                            LocalExprScope provides ChildScope(scope, part.itemName, item, part.indexName, i),
                            LocalEachInstance provides i,
                        ) {
                            renderParts(source, part.body, ChildScope(scope, part.itemName, item, part.indexName, i), eachBudget)
                        }
                    }
                }
                is BlockDirective.EachResolution.Degrade -> {
                    Text(
                        part.rawText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    renderParts(source, part.body, scope, eachBudget)
                }
            }
        }
    }
}

/**
 * N-3b-2 · 引用查找 CompositionLocal——ChatScreen 注入 vm::citationLookup（AR-2 残余：三态结果）；
 * 渲染器（cite/filecite/link/async-image ref）经此校验 ref 真实性（PART 12「不得编造引用 ID」：
 * Found=有效态；Missing=诚实错误态；Loading=加载进行态；Failed=诚实失败态；null=该界面未启用校验，照现状呈现）。
 */
val LocalCitationLookup = compositionLocalOf<((String) -> CitationOutcome)?> { null }

/**
 * N-4-1c · 表达式求值作用域 CompositionLocal——NativeJsxBlock 注入（exprScope ?: EmptyExprScope）；
 * 内联 Expr 渲染与 {#each} 项作用域（ChildScope 逐层 provide）经此取值。
 * 默认 EmptyExprScope=默认拒绝（标识符全未声明 → 字面量降级，行为与 N-4 前一致）。
 * N-4-2 MessageScope 接入后：state 变更 → 重组 → 重求值（9.12 #4 闭环）。
 */
val LocalExprScope = compositionLocalOf<ExprEvalScope> { EmptyExprScope }

/**
 * N-4-2 · 消息作用域 CompositionLocal——NativeJsxBlock 注入 messageScope（null=无状态容器：
 * 控件渲染禁用态而非假可操作——9.12 #1/#7 诚实纪律）。控件经 [MessageScope.current/set]
 * 读写；表达式读侧同走 LocalExprScope（MessageScope 实现 ExprEvalScope）。
 */
val LocalMessageScope = compositionLocalOf<MessageScope?> { null }

/** N-5A-2 · 块身份 seed CompositionLocal——NativeJsxBlock 注入 blockSeed（specs/06 §3.1）；
 *  控件键结构派生优先（流式稳定）；空=未传（v1 过渡，controlKey 兼用 source 指纹）。 */
val LocalBlockSeed = compositionLocalOf<String> { "" }

/** N-5A-3 · #each 实例索引 CompositionLocal（specs/06 §3.3）——EachBlock 渲染时注入迭代索引；
 *  控件键含实例段（同节点多实例独立状态）；-1=不在 #each 内（无实例段）。 */
val LocalEachInstance = compositionLocalOf<Int> { -1 }

/** N-5A-4 · JSX 块完成标记 CompositionLocal（specs/06 §3.5）——NativeJsxBlock 注入 complete；
 *  false=流式中/未闭合（控件禁用态，状态无稳定身份可挂）；true=完成块（控件可交互）。 */
val LocalJsxComplete = compositionLocalOf<Boolean> { true }

/** 表单批 · 提交处理器 CompositionLocal——NativeJsxBlock 注入 onFormSubmit（null=submit 按钮禁用态，诚实）。 */
val LocalFormSubmitHandler = compositionLocalOf<((Map<String, Any?>) -> Unit)?> { null }

/** 表单批 · 表单上下文——collect（遍历子树读控件值）+ submit（白名单本地动作→回填输入框→用户明确发送）。
 *  诚实边界（Astra）：不自动发送、不执行模型任意回调；submit=唯一放行的本地动作。
 *  已知局限（登记）：form 内 #each 控件静态遍历共享键→单值收集（实例级收集待身份层迭代穿透）。 */
data class FormContext(val collect: () -> Map<String, Any?>, val submit: (Map<String, Any?>) -> Unit)
val LocalFormContext = compositionLocalOf<FormContext?> { null }

/** 表单批 · 控件标签集（值收集范围——与 PART 9 注册控件一致）。 */
private val formControlTags = setOf("input", "textarea", "checkbox", "segmented-control", "slider")

/** AR-26 · 控件声明初值派生（collectFormValues 与别名注册共用——防两处派生分歧）。 */
private fun controlInitial(node: ComponentNode): Any? = when (node.tag) {
    "checkbox" -> isTrueAttr(node.attrs["defaultChecked"]) || isTrueAttr(node.attrs["checked"])
    "slider" -> (staticText(node.attrs["value"]) ?: staticText(node.attrs["defaultValue"]))?.toDoubleOrNull()
        ?: (staticText(node.attrs["min"])?.toDoubleOrNull() ?: 0.0)
    else -> staticText(node.attrs["value"]) ?: staticText(node.attrs["defaultValue"]) ?: ""
}

/** AR-26 · 别名注册遍历（specs/06 §3.2 修订版；GPT-6.3 Astra④）。
 *  #each 外控件 id → canonicalKey（instance=-1，与控件渲染一致）+初值；
 *  #each 内 id 控件 → 歧义（重复 id 模式——禁用；实例级别名隔离待身份层迭代穿透，如实登记）。
 *  幂等（每组合期执行安全）；组合期副作用如实登记（注册先于 renderParts——同期表达式读取一致）。 */
private fun registerControlAliases(
    source: String,
    blockSeed: String,
    scope: MessageScope,
    parts: List<RenderPart>,
) {
    fun walkNodes(nodes: List<ContentNode>, inEach: Boolean) {
        for (n in nodes) when (n) {
            is ContentNode.Component -> {
                val node = n.node
                if (node.tag in formControlTags) {
                    val idAttr = staticText(node.attrs["id"])
                    if (idAttr != null) {
                        if (inEach) {
                            scope.registerAlias(idAttr, null, null) // 歧义（重复 id 模式）
                        } else {
                            scope.registerAlias(idAttr, controlKey(source, blockSeed, -1, node), controlInitial(node))
                        }
                    }
                }
                walkNodes(node.children, inEach)
            }
            is ContentNode.Text, is ContentNode.Expr -> {} // 无控件
        }
    }
    fun walkParts(parts: List<RenderPart>, inEach: Boolean) {
        for (p in parts) when (p) {
            is RenderPart.Nodes -> walkNodes(p.nodes, inEach)
            is RenderPart.Degraded -> walkParts(p.children, inEach)
            is RenderPart.IfBlock -> p.branches.forEach { walkParts(it.parts, inEach) }
            is RenderPart.EachBlock -> walkParts(p.body, true) // body 恒按 #each 内处理
        }
    }
    walkParts(parts, false)
}

/** 表单批 · 表单值收集（纯函数——生产胶水可测）：遍历子树读控件交互值（MessageScope），初值兜底。
 *  键名：id → name → label → tag#序号 兜底（与控件状态键派生同源 controlKey）。 */
internal fun collectFormValues(
    source: String,
    blockSeed: String,
    eachInstance: Int,
    form: ComponentNode,
    scope: MessageScope?,
): Map<String, Any?> {
    val out = LinkedHashMap<String, Any?>()
    if (scope == null) return out // 无状态容器→控件禁用态→无值可收（诚实）
    var auto = 0
    fun walk(nodes: List<ContentNode>) {
        for (n in nodes) when (n) {
            is ContentNode.Component -> {
                val node = n.node
                if (node.tag in formControlTags) {
                    val key = controlKey(source, blockSeed, eachInstance, node)
                    val initial = controlInitial(node) // AR-26：与别名注册共用派生（防分歧）
                    val name = staticText(node.attrs["id"]) ?: staticText(node.attrs["name"])
                        ?: staticText(node.attrs["label"]) ?: "${node.tag}#${auto}"
                    out[name] = scope.current(key, initial)
                    auto++
                }
                walk(node.children)
            }
            is ContentNode.Text, is ContentNode.Expr -> {} // 无控件
        }
    }
    walk(form.children)
    return out
}

/** 控件状态键（N-5A-3，specs/06 §3.2/3.3）：blockSeed 优先（结构派生，流式稳定）→ source 指纹（过渡）→ tag@start 兜底。
 *  #each 实例段：eachInstance≥0 时拼入（同节点多实例独立状态）；-1=不在 #each 内（无实例段）。
 *  实例索引经参数传入（非 @Composable 属性读取——controlKey 非 @Composable 上下文）。
 *  局限如实登记：重复显式 id 歧义检测待 N-5A-2b（本批先落实例身份，重复 id 行为不变）。 */
private fun controlKey(source: String, blockSeed: String, eachInstance: Int, c: ComponentNode): String {
    val instanceSeg = if (eachInstance >= 0) "@$eachInstance" else ""
    return when {
        blockSeed.isNotEmpty() -> "$blockSeed:${c.tag}@${c.start}$instanceSeg"
        else -> "${c.tag}@${c.start}:${source.hashCode()}$instanceSeg"
    }
}

/** AR-11b（GPT-6.3 Astra P1-C）：容器子级带块指令渲染——原容器直接 forEach renderContentNode，
 *  内部 {#if}/{#each} 被当普通表达式解析失败→字面泄漏。现走 BlockDirective.process + renderParts
 *  （与顶层 NativeJsxBlock 同一处理器）；无指令内容行为不变（process 归并单 Nodes 部分）。
 *  局限登记：renderList 的 list-item 编号迭代特殊处理未接入（指令×编号交互待后续）；表格单元格同。 */
@Composable
private fun renderChildrenWithDirectives(source: String, children: List<ContentNode>) {
    renderParts(source, BlockDirective.process(children), LocalExprScope.current)
}

@Composable
private fun renderContentNode(source: String, node: ContentNode) {
    when (node) {
        is ContentNode.Text -> RichMarkdown(node.raw, Modifier.fillMaxWidth())
        is ContentNode.Expr -> {
            // N-4-1c：表达式求值（默认拒绝作用域）——Ok=结果文本（纯文本呈现，不注入 Markdown=安全）；
            // Err/解析失败=字面量 {raw}（现状回退，诚实降级）
            val scope = LocalExprScope.current
            val outcome = parseExpression(node.raw)?.let { evaluateExpression(it, scope) }
            if (outcome is EvalOutcome.Ok) {
                Text(fmt(outcome.value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            } else {
                Text(
                    "{${node.raw}}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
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
        "async-image" -> renderAsyncImage(c)
        "async-image-group" -> renderImageGroup(c)
        // PART 9 交互控件（N-4-2 首批六件；AR-8：控件键需 source 指纹 → 透传 source）
        "form" -> renderForm(source, c) // 表单批：form 容器（FormContext 下发——collect+submit 白名单本地动作）
        "button" -> renderButton(c)
        "checkbox" -> renderCheckbox(source, c)
        "input" -> renderInput(source, c)
        "textarea" -> renderTextarea(source, c)
        "segmented-control" -> renderSegmented(source, c)
        "slider" -> renderSlider(source, c)
        // PART 12 引用组件（N-3c）
        "link" -> renderJsxLink(c)
        "cite" -> renderCiteBadge(c)
        "codecite" -> renderCodeCiteBadge(c)
        "filecite" -> renderFileCiteCard(c)
        "filenavlist" -> renderFileNavList(c)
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
        val content = textContent(c.children, source, LocalExprScope.current)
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
    val content = textContent(c.children, source, LocalExprScope.current)
    if (content != null) {
        Text(
            content,
            style = style,
            modifier = Modifier.fillMaxWidth(),
            textAlign = align ?: TextAlign.Start,
        )
    } else {
        Row(Modifier.fillMaxWidth()) { renderChildrenWithDirectives(source, c.children) } // AR-11b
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
        renderChildrenWithDirectives(source, c.children) // AR-11b：容器内块指令处理
    }
}

@Composable
private fun renderCol(c: ComponentNode, source: String) {
    val gap = parseSpacing(c.attrs["gap"]) ?: RSpacing.x2
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        renderChildrenWithDirectives(source, c.children) // AR-11b：容器内块指令处理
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
            renderChildrenWithDirectives(source, c.children) // AR-11b：容器内块指令处理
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
                    onLongClick = {
                        val path = LocalSaver.savePng(context, "image-${LocalSaver.stamp()}.png", bmp)
                        LocalSaver.toast(context, if (path != null) "图片已保存：$path" else "图片保存失败")
                    },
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
private fun renderImageGroup(c: ComponentNode) {
    val layout = staticText(c.attrs["layout"])?.lowercase()
    // 收集可渲染图片子项（async-image 直接子级；carousel-item/carousel-media-item 取其内首个 async-image）
    val items = c.children.mapNotNull { node ->
        val comp = (node as? ContentNode.Component)?.node ?: return@mapNotNull null
        when (comp.tag) {
            "async-image" -> comp
            "carousel-item", "carousel-media-item" ->
                comp.children.mapNotNull { (it as? ContentNode.Component)?.node }
                    .firstOrNull { it.tag == "async-image" }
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
/** 表单批 · form 容器（5.1）——提供 FormContext 给子级（collect 遍历子树读控件值 + submit 白名单本地动作）。
 *  无处理器（onFormSubmit=null）→ 不下发上下文 → submit 按钮保持禁用态（诚实——不自动发送、不执行模型任意回调）。 */
@Composable
private fun renderForm(source: String, c: ComponentNode) {
    val scope = LocalMessageScope.current
    val handler = LocalFormSubmitHandler.current
    val blockSeed = LocalBlockSeed.current
    val instance = LocalEachInstance.current
    Column(Modifier.fillMaxWidth()) {
        if (handler != null) {
            CompositionLocalProvider(
                LocalFormContext provides FormContext(
                    collect = { collectFormValues(source, blockSeed, instance, c, scope) },
                    submit = { handler(it) },
                )
            ) { c.children.forEach { renderContentNode(source, it) } }
        } else {
            c.children.forEach { renderContentNode(source, it) }
        }
    }
}

@Composable
private fun renderButton(c: ComponentNode) {
    val label = staticText(c.attrs["label"]) ?: textContent(c.children, "", LocalExprScope.current)?.ifBlank { null } ?: "Button"
    // AR-1 修复：v1 回调执行基础设施未就绪 → 一律禁用态呈现（诚实纪律 9.12 #5/#7）。
    // 表单批唯一例外（Astra 裁决「白名单本地动作」）：form 内 submit 按钮且有本地提交处理器 →
    // 收集控件值→回填输入框→用户明确发送（不自动发送、不执行模型任意回调——9.12 #8 边界不变）。
    // GPT-6.3 Astra④ 门控强化：complete（流式门控）+非空 scope+submit 已知形态（Bare/Static≠false）；
    // 未知表达式（Expr）→ 不启用（不假装可操作）；disabled=Expr → 保守禁用（诚实纪律，如实登记）。
    val submitMode = when (val sa = c.attrs["submit"]) {
        is JsxAttrValue.Bare -> true
        is JsxAttrValue.Static -> sa.text.lowercase() != "false"
        else -> false // null/Expr=未知形态 → 不启用
    }
    val formCtx = LocalFormContext.current
    val attrDisabled = isTrueAttr(c.attrs["disabled"]) || c.attrs["disabled"] is JsxAttrValue.Expr
    val enabled = submitMode && formCtx != null && !attrDisabled &&
        LocalJsxComplete.current && LocalMessageScope.current != null
    val onClick: () -> Unit = if (enabled && formCtx != null) {{ formCtx.submit(formCtx.collect()) }} else {{}}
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

/** checkbox（9.5）——checked/defaultChecked 初值；scope 读写（9.12 #3）；无 scope/禁用属性 → 禁用态。 */
@Composable
private fun renderCheckbox(source: String, c: ComponentNode) {
    val scope = LocalMessageScope.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachInstance.current, c)
    val label = staticText(c.attrs["label"])
    val initial = isTrueAttr(c.attrs["defaultChecked"]) || isTrueAttr(c.attrs["checked"])
    val checked = (scope?.current(key, initial) as? Boolean) ?: initial
    // AR-26：id 别名歧义 → 禁用（Astra：查到重复即禁用——不静默取第一个/不假装可操作）
    val disabled = isTrueAttr(c.attrs["disabled"]) || scope == null || !LocalJsxComplete.current ||
        (staticText(c.attrs["id"])?.let { idA -> scope?.isAliasAmbiguous(idA) } == true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { scope?.set(key, it) }, enabled = !disabled)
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
    val scope = LocalMessageScope.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachInstance.current, c)
    val placeholder = staticText(c.attrs["placeholder"])
    val initial = staticText(c.attrs["value"]) ?: staticText(c.attrs["defaultValue"]) ?: ""
    val value = (scope?.current(key, initial) as? String) ?: initial
    // AR-26：id 别名歧义 → 禁用（Astra：查到重复即禁用——不静默取第一个/不假装可操作）
    val disabled = isTrueAttr(c.attrs["disabled"]) || scope == null || !LocalJsxComplete.current ||
        (staticText(c.attrs["id"])?.let { idA -> scope?.isAliasAmbiguous(idA) } == true)
    val keyboard = when (staticText(c.attrs["inputType"])?.lowercase()) {
        "number", "numeric", "decimal" -> KeyboardType.Number
        "email" -> KeyboardType.Email
        "url" -> KeyboardType.Uri
        "tel", "phone" -> KeyboardType.Phone
        "password" -> KeyboardType.Password
        else -> KeyboardType.Text
    }
    OutlinedTextField(
        value = value,
        onValueChange = { scope?.set(key, it) },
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
    val scope = LocalMessageScope.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachInstance.current, c)
    val placeholder = staticText(c.attrs["placeholder"])
    val initial = staticText(c.attrs["value"]) ?: staticText(c.attrs["defaultValue"]) ?: ""
    val value = (scope?.current(key, initial) as? String) ?: initial
    // AR-26：id 别名歧义 → 禁用（Astra：查到重复即禁用——不静默取第一个/不假装可操作）
    val disabled = isTrueAttr(c.attrs["disabled"]) || scope == null || !LocalJsxComplete.current ||
        (staticText(c.attrs["id"])?.let { idA -> scope?.isAliasAmbiguous(idA) } == true)
    Box(
        Modifier
            .fillMaxWidth()
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = { scope?.set(key, it) },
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

/**
 * segmented-control（9.8）——options JS 数组/对象字面量求值（N-4-2 字面量前提）；
 * 自组分段控件（M3 SegmentedButton API 版本敏感——自定义等价实现，版本确认后回访=如实登记）。
 * 不可解析 options → 诚实占位（不伪造控件）。
 */
@Composable
private fun renderSegmented(source: String, c: ComponentNode) {
    val scope = LocalMessageScope.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachInstance.current, c)
    val optionsRaw = (c.attrs["options"] as? JsxAttrValue.Expr)?.raw
    // AR-7 修复：evaluateExpression 返回 EvalOutcome——原实现直接 as? List 必失败=options 必落占位（该件从未可用）；
    // 解包 Ok.value 再类型判定（Err/不可解析→占位=诚实降级不变）
    val options = optionsRaw?.let { raw ->
        val outcome = runCatching { parseExpression(raw)?.let { evaluateExpression(it, LocalExprScope.current) } }.getOrNull()
        (outcome as? ai.roleplay.domain.rendering.EvalOutcome.Ok)?.value as? List<*>
    }
    if (options.isNullOrEmpty()) {
        Text(
            "〔segmented-control options 不可解析或为空〕",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val entries = options.map { o ->
        when (o) {
            is Map<*, *> -> {
                val label = (o["label"] ?: o["value"] ?: o.toString()).toString()
                label to o["value"]
            }
            else -> o.toString() to o
        }
    }
    val initial = staticText(c.attrs["value"]) ?: staticText(c.attrs["defaultValue"])
    val currentVal = scope?.current(key, initial)
    val selectedIdx = entries.indexOfFirst { it.second?.toString() == currentVal?.toString() }
    // AR-26：id 别名歧义 → 禁用（Astra：查到重复即禁用——不静默取第一个/不假装可操作）
    val disabled = isTrueAttr(c.attrs["disabled"]) || scope == null || !LocalJsxComplete.current ||
        (staticText(c.attrs["id"])?.let { idA -> scope?.isAliasAmbiguous(idA) } == true)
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
                    .then(if (!disabled) Modifier.clickable { scope?.set(key, value) } else Modifier),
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
    val scope = LocalMessageScope.current
    val key = controlKey(source, LocalBlockSeed.current, LocalEachInstance.current, c)
    val min = staticText(c.attrs["min"])?.toDoubleOrNull() ?: 0.0
    val max = staticText(c.attrs["max"])?.toDoubleOrNull() ?: 100.0
    val step = staticText(c.attrs["step"])?.toDoubleOrNull()
    val initial = (staticText(c.attrs["value"]) ?: staticText(c.attrs["defaultValue"]))?.toDoubleOrNull() ?: min
    val value = ((scope?.current(key, initial) as? Number)?.toDouble()) ?: initial
    // AR-26：id 别名歧义 → 禁用（Astra：查到重复即禁用——不静默取第一个/不假装可操作）
    val disabled = isTrueAttr(c.attrs["disabled"]) || scope == null || !LocalJsxComplete.current ||
        (staticText(c.attrs["id"])?.let { idA -> scope?.isAliasAmbiguous(idA) } == true)
    val lo = minOf(min, max).toFloat()
    val hi = maxOf(min, max).toFloat()
    val clamped = value.toFloat().coerceIn(lo, hi)
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = clamped,
            onValueChange = { scope?.set(key, it.toDouble()) },
            enabled = !disabled,
            valueRange = lo..hi,
            steps = if (step != null && step > 0f && hi > lo) (((hi - lo) / step).toInt() - 1).coerceAtLeast(0) else 0,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            fmt(clamped.toDouble()),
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
private fun renderFileNavList(c: ComponentNode) {
    val itemsRaw = c.attrs["items"]
    val raw = (itemsRaw as? JsxAttrValue.Expr)?.raw ?: (itemsRaw as? JsxAttrValue.Static)?.text
    val items: List<String> = raw?.let { r ->
        runCatching {
            val arr = org.json.JSONArray(r)
            (0 until arr.length()).map { i ->
                val v = arr.opt(i)
                when (v) {
                    is org.json.JSONObject ->
                        v.optString("name").ifBlank { v.optString("label") }.ifBlank { v.toString() }
                    else -> v?.toString() ?: ""
                }
            }
        }.getOrNull()
    } ?: emptyList()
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
private fun renderFallbackComponent(c: ComponentNode, source: String) {
    if (c.children.isNotEmpty()) {
        // 容器类降级：子级递归渲染（内容保留，布局语义丢失——如实降级）
        Column(Modifier.fillMaxWidth()) { renderChildrenWithDirectives(source, c.children) } // AR-11b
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

/** 子级全为 Text/Expr 时拼接纯文本（badge/文本组件的常见形态）；含组件子级 → null（走降级分支）。
 * AR-11a 修复：Expr 子节点经 scope 求值（Ok=结果文本 / Err 或不可解析=字面量 {raw} 回退——与顶层 renderParts 内联求值同语义；
 * 原实现把 Expr 拼字面量=<text>{temp+1}</text> 在 scope 有值时也永不求值）。 */
private fun textContent(nodes: List<ContentNode>, source: String, scope: ExprEvalScope): String? {
    val sb = StringBuilder()
    for (n in nodes) {
        when (n) {
            is ContentNode.Text -> sb.append(n.raw)
            is ContentNode.Expr -> {
                val outcome = runCatching { parseExpression(n.raw)?.let { evaluateExpression(it, scope) } }.getOrNull()
                if (outcome is ai.roleplay.domain.rendering.EvalOutcome.Ok) sb.append(fmt(outcome.value))
                else sb.append("{").append(n.raw).append("}") // Err/不可解析=字面量回退（诚实降级）
            }
            is ContentNode.Component -> return null
        }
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
