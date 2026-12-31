package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ChoiceDomain
import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.Expansion
import ai.roleplay.domain.rendering.ExprEvalScope
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.domain.rendering.RenderPart
import ai.roleplay.domain.rendering.expandJsx
import ai.roleplay.domain.rendering.extractTableSpec
import ai.roleplay.domain.rendering.isOptionField
import ai.roleplay.domain.rendering.scalarFieldTags

private val containers = setOf("badge", "text", "title", "caption", "row", "col", "card", "list", "list-item", "form")

private fun ComponentNode.canDeclare(): Boolean = tag in formControlTags &&
    !flag("disabled") && (tag !in scalarFieldTags || scalar != null) &&
    (tag != "radio-group" || radioGroup != null) && (tag != "date-picker" || dateDomain != null)

/** 与渲染器一致，只遍历能到达的字段。不能把按钮的标签、图片组或表格中被忽略的子节点当控件。 */
internal fun JsxPlan.Ready.forEachControl(visit: (ExpandedNode.Element) -> Unit) {
    fun walk(nodes: List<ExpandedNode>) {
        for (node in nodes) {
            if (node !is ExpandedNode.Element || node.eachPath.isNotEmpty()) continue
            when (node.tag) {
                in containers -> walk(node.children)
                "table" -> extractTableSpec(node).forEach { row ->
                    row.cells.forEach { cell -> cell.node?.let { walk(it.children) } }
                }
                else -> if (node.original.canDeclare() && (!node.original.isOptionField || node.choices != null)) {
                    visit(node)
                }
            }
        }
    }
    walk(roots)
}

private class PageBlock(val segment: FoldParser.Segment, val block: JsxBlock.Parsed) {
    private val reads = mutableMapOf<String, ControlAlias?>()
    var declarations: ControlAliases = emptyMap()
        private set
    lateinit var plan: JsxPlan
        private set

    private fun MutableMap<String, ControlAlias>.add(
        node: ComponentNode,
        scope: MessageScopeSnapshot,
        domain: ChoiceDomain? = null,
    ) {
        val name = staticText(node.attrs["id"]) ?: return
        val key = controlKey(segment.rawText, segment.blockSeed, emptyList(), node)
        val initial = controlInitial(node)
        // 候选只引导首轮。最终选项声明必须经过 forEachControl 和当前域校验；相同标量无需再耗一次预算。
        val resolved = when {
            node.scalar != null -> {
                val value = if (scope.hasDirect(key)) scope.peek(key) else initial
                val displayed = node.scalar.normalize(value)
                // 输入值变化不等于声明变化。只有失效或钳位后的不同读数才需覆盖快照中的直接键。
                when {
                    displayed == null -> ChoiceState.Invalid
                    displayed == value -> null
                    else -> ChoiceState.Selected(displayed)
                }
            }
            node.dateDomain != null -> node.dateDomain.resolve(scope.hasDirect(key), scope.peek(key))
            !node.isOptionField -> null
            domain != null -> domain.resolve(scope.hasDirect(key), scope.peek(key))
            scope.hasDirect(key) -> scope.peek(key)?.let { ChoiceState.Selected(it) } ?: ChoiceState.Cleared
            initial != null -> ChoiceState.Selected(initial)
            else -> ChoiceState.Unset
        }
        declare(name, ControlAlias(key, initial, node.radioGroup, resolved))
    }

    /** 只用无条件声明引导同块和向前引用，不能把候选表直接交给 UI。 */
    fun seed(scope: MessageScopeSnapshot) {
        if (!block.complete) return
        declarations = buildMap {
            fun walk(parts: List<RenderPart>) {
                for (part in parts) {
                    if (part !is RenderPart.Nodes) continue
                    for (child in part.nodes) {
                        val node = (child as? ContentNode.Component)?.node ?: continue
                        if (node.canDeclare()) add(node, scope)
                        else if (node.tag in containers) walk(block.partsOf(node))
                    }
                }
            }
            walk(block.roots)
        }
    }

    fun expand(planner: Expansion, scope: MessageScopeSnapshot) {
        reads.clear()
        // 记录查不到的名字，才能在另一块选中声明后修复向前引用。ChildScope 的同名项不会穿透。
        val tracked = object : ExprEvalScope {
            private fun track(name: String) {
                if (!scope.hasDirect(name)) reads[name] = scope.aliases[name]
            }
            override fun has(name: String): Boolean { track(name); return scope.has(name) }
            override fun get(name: String): Any? { track(name); return scope.get(name) }
        }
        val result = planner.plan(block, tracked)
        plan = result
        declarations = if (result is JsxPlan.Ready && block.complete) buildMap {
            result.forEachControl { add(it.original, scope, it.choices) }
        } else emptyMap()
    }

    fun stale(current: ControlAliases): Boolean = reads.any { (id, entry) -> current[id] != entry }

    fun revoke() {
        declarations = emptyMap()
        plan = JsxPlan.Literal("控件引用随条件变化，无法确定唯一声明，保留原文")
    }
}

/** 一页只拥有一个 Expansion：修正仍消耗原总额度，不给失败块退款或重置表达式燃料。 */
internal fun expandComponentPage(
    segments: List<FoldParser.Segment>,
    snapshot: MessageScopeSnapshot?,
): ComponentPlanSnapshot {
    val blocks = segments.mapNotNull { segment -> (segment.jsx as? JsxBlock.Parsed)?.let { PageBlock(segment, it) } }
    if (snapshot == null) return ComponentPlanSnapshot(expandJsx(blocks.map { it.block }), null, 0L)
    fun aliases(): ControlAliases = buildMap {
        for (block in blocks) block.declarations.forEach { (id, entry) -> declare(id, entry) }
    }
    val planner = Expansion()
    blocks.forEach { it.seed(snapshot) }
    val seeded = snapshot.copy(aliases = aliases())
    blocks.forEach { it.expand(planner, seeded) }
    var current = snapshot.copy(aliases = aliases())
    // 只重算确实读过变化别名的块，最多一次；未命中或已降级的字段都没有声明。
    val repairs = blocks.filter { it.stale(current.aliases) }
    if (repairs.isNotEmpty()) {
        repairs.forEach { it.expand(planner, current) }
        current = snapshot.copy(aliases = aliases())
        // 循环依赖、再次改变分支、修正时超限：单调撤销不一致的读者及其声明，绝不再次求值。
        while (true) {
            val invalid = blocks.filter { it.plan is JsxPlan.Ready && it.stale(current.aliases) }
            if (invalid.isEmpty()) break
            invalid.forEach { it.revoke() }
            current = snapshot.copy(aliases = aliases())
        }
    }
    return ComponentPlanSnapshot(blocks.associate { it.block to it.plan }, current)
}
