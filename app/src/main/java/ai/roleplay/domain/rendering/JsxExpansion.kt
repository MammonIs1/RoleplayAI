package ai.roleplay.domain.rendering

/** 一次快照只展开一次。UI 不接触指令、迭代器或预算；原节点只供读取属性、身份和静态表单校验。 */
internal sealed interface ExpandedNode {
    class Text(val value: String, val markdown: Boolean, val literal: Boolean = false) : ExpandedNode

    class Element(
        val original: ComponentNode,
        val children: List<ExpandedNode>,
        /** 从最外层到最内层；同一节点在不同父迭代下不能共享实例键。 */
        val eachPath: List<Int>,
        val conditional: Boolean,
        val options: List<Pair<String, Any>>?,
        val fileNames: List<String>,
    ) : ExpandedNode {
        val tag get() = original.tag
        val attrs get() = original.attrs
        val eachInstance get() = eachPath.lastOrNull() ?: -1
    }
}

internal sealed interface JsxPlan {
    class Ready(val roots: List<ExpandedNode>) : JsxPlan
    class Literal(val reason: String) : JsxPlan
}

/**
 * 同一消息的相邻块共享工作额度。失败只退回所在块，不退款：否则可用连续的失败块反复消耗。
 * 计数止于本次调用，无可变状态进入 Compose；同一输入重算结果与子级调用顺序无关。
 */
internal fun expandJsx(
    blocks: List<JsxBlock.Parsed>,
    scope: ExprEvalScope = EmptyExprScope,
): Map<JsxBlock.Parsed, JsxPlan> {
    val planner = Expansion()
    return blocks.associateWith { block -> planner.plan(block, scope) }
}

internal class Expansion {
    private val iterations = EachBudget(RenderBudgets.maxEachTotal)
    private val expressions = ExpressionSession()
    private var visits = RenderBudgets.maxDirectiveVisits
    private var remainingNodes = RenderBudgets.maxExpandedNodesTotal
    private var remainingChars = RenderBudgets.maxExpandedCharsTotal
    private var nodes = 0
    private var chars = 0

    private fun visit() {
        if (visits <= 0) throw JsxLimit("本条消息的条件或循环过多")
        visits--
    }

    private fun chargeNodes(count: Int = 1) {
        if (count > nodes) throw JsxLimit("展开后组件节点过多")
        if (count > remainingNodes) throw JsxLimit("本条消息展开后组件节点过多")
        nodes -= count
        remainingNodes -= count
    }

    private fun chargeChars(count: Int) {
        if (count > chars) throw JsxLimit("展开后组件文字过长")
        if (count > remainingChars) throw JsxLimit("本条消息展开后组件文字过长")
        chars -= count
        remainingChars -= count
    }

    fun plan(block: JsxBlock.Parsed, scope: ExprEvalScope): JsxPlan = try {
        nodes = RenderBudgets.maxExpandedNodes
        chars = RenderBudgets.maxExpandedChars
        JsxPlan.Ready(buildList { appendParts(block, block.roots, scope, emptyList(), false) })
    } catch (limit: JsxLimit) {
        JsxPlan.Literal(limit.reason)
    }

    private fun MutableList<ExpandedNode>.appendParts(
        block: JsxBlock.Parsed,
        parts: List<RenderPart>,
        scope: ExprEvalScope,
        instance: List<Int>,
        conditional: Boolean,
    ) {
        for (part in parts) when (part) {
            is RenderPart.Nodes -> for (node in part.nodes) {
                chargeNodes()
                add(when (node) {
                    is ContentNode.Text -> {
                        chargeChars(node.raw.length)
                        ExpandedNode.Text(node.raw, markdown = true)
                    }
                    is ContentNode.Expr -> {
                        val result = expressions.compile(node.raw)?.let { expressions.evaluate(it, scope) }
                        val scalar = (result as? EvalOutcome.Ok)?.let { fmt(it.value) }
                        chargeChars(scalar?.length ?: (node.raw.length + 2))
                        val value = scalar ?: "{${node.raw}}"
                        // 表达式结果即使形似 Markdown 也只能进入 Text，不得变成链接或图片。
                        ExpandedNode.Text(value, markdown = false, literal = scalar == null)
                    }
                    is ContentNode.Component -> element(block, node.node, scope, instance, conditional)
                })
            }
            is RenderPart.Degraded -> throw JsxLimit("条件或循环指令未闭合或无法解析")
            is RenderPart.IfBlock -> when (val r = BlockDirective.resolveIf(part.branches, scope, ::visit, expressions::evaluate)) {
                BlockDirective.IfResolution.None -> Unit
                is BlockDirective.IfResolution.Selected ->
                    appendParts(block, part.branches[r.branchIndex].parts, scope, instance, true)
                is BlockDirective.IfResolution.Degrade -> throw JsxLimit("条件无法确定，保留原文")
            }
            is RenderPart.EachBlock -> {
                visit()
                when (val r = BlockDirective.resolveEach(part.itemsExpr, scope, iterations, expressions::evaluate)) {
                    is BlockDirective.EachResolution.Limit -> throw JsxLimit(r.reason)
                    is BlockDirective.EachResolution.Degrade -> throw JsxLimit("循环数据不可用，保留原文")
                    is BlockDirective.EachResolution.Items -> r.items.forEachIndexed { i, item ->
                        val child = ChildScope(scope, part.itemName, item, part.indexName, i)
                        appendParts(block, part.body, child, instance + i, conditional)
                    }
                }
            }
        }
    }

    private fun element(
        block: JsxBlock.Parsed,
        node: ComponentNode,
        scope: ExprEvalScope,
        instance: List<Int>,
        conditional: Boolean,
    ): ExpandedNode.Element {
        // 合法 radio 只会由组一次性消费。单独到达这里的是孤儿或错父项，不能递归激活其内容。
        if (node.tag == "radio") throw JsxLimit("单选项必须直接位于单选组内，保留原文")
        if (node.tag == "radio-group") {
            val group = node.radioGroup ?: throw JsxLimit("单选组无效、含动态选项或选项过多，保留原文")
            // 不再展开标签文本，但每次迭代都要按全部子节点及完整组原文记账。
            chargeNodes(group.contentNodes)
            chargeChars(node.end - node.start)
            return ExpandedNode.Element(node, emptyList(), instance, conditional, null, emptyList())
        }
        // 叶节点按整个标签计费，含未知/不可渲染组件的源码回退；容器只收自身属性，不重计子树。
        if (node.children.isEmpty()) chargeChars(node.end - node.start)
        else for (attr in node.attrs.values) when (attr) {
            is JsxAttrValue.Static -> chargeChars(attr.text.length)
            is JsxAttrValue.Expr -> chargeChars(attr.raw.length)
            JsxAttrValue.Bare -> Unit
        }
        if (node.tag == "table-cell") {
            fun span(key: String) = (parseIntAttr(node.attrs[key]) ?: 1).coerceIn(1, JsxTableGridModel.MAX_SPAN)
            chargeNodes(span("rowSpan") * span("colSpan") - 1)
        }
        val options = if (node.tag == "segmented-control") expressions.segmentOptions(node, scope) else null
        if (options != null) {
            chargeNodes(options.size)
            options.forEach { (label, value) ->
                chargeChars(label.length)
                if (value is String && value != label) chargeChars(value.length)
            }
        }
        val files = if (node.tag == "filenavlist") fileNames(node.attrs["items"]) else emptyList()
        val children = if (node.children.isEmpty()) emptyList() else buildList {
            appendParts(block, block.partsOf(node), scope, instance, conditional)
        }
        return ExpandedNode.Element(node, children, instance, conditional, options, files)
    }

    /** Android 的 JSON 解析器会递归下降；解析前保守限制开括号总量（含引号内），再限实际卡片数。 */
    private fun fileNames(attr: JsxAttrValue?): List<String> {
        val raw = when (attr) {
            is JsxAttrValue.Static -> attr.text
            is JsxAttrValue.Expr -> attr.raw
            else -> return emptyList()
        }
        if (raw.count { it == '[' || it == '{' } > 128) throw JsxLimit("文件列表结构过于复杂")
        val array = try {
            org.json.JSONArray(raw)
        } catch (_: org.json.JSONException) {
            return emptyList()
        }
        chargeNodes(array.length())
        return List(array.length()) { i ->
            val item = array.opt(i)
            val name = if (item is org.json.JSONObject) {
                item.optString("name").ifBlank { item.optString("label") }.ifBlank { item.toString() }
            } else item?.toString().orEmpty()
            chargeChars(name.length)
            name
        }
    }
}

/** 选项渲染和回填共用同一解释。静态 JSON 与表达式均只走本地受限表达式解析器。 */
internal fun ExpressionSession.segmentOptions(node: ComponentNode, scope: ExprEvalScope): List<Pair<String, Any>>? {
    val raw = when (val attr = node.attrs["options"]) {
        is JsxAttrValue.Expr -> attr.raw
        is JsxAttrValue.Static -> attr.text
        else -> return null
    }
    val expression = compile(raw) ?: return null
    if (expression is ExprNode.ArrayLit && expression.items.size > RenderBudgets.maxOptionItems) {
        throw JsxLimit("表达式选项过多")
    }
    val result = evaluate(expression, scope) as? EvalOutcome.Ok ?: return null
    val items = result.value as? List<*> ?: return null
    val size = items.size
    if (size <= 0) return null
    if (size > RenderBudgets.maxOptionItems) throw JsxLimit("表达式选项过多")
    chargeSteps(size)
    val seen = mutableSetOf<String>()
    fun scalar(value: Any): String? {
        if (value is String) chargeChars(value.length) // 在散列、判空与去重比较前检查
        return fmt(value)
    }
    return List(size) { index ->
        val item = items[index]
        val value = if (item is Map<*, *>) item["value"] else item
        val key = scalar(value ?: return null) ?: return null
        if (!seen.add(key)) return null
        val label = (item as? Map<*, *>)?.get("label")?.let { scalar(it) ?: return null }
            ?.takeIf { it.isNotBlank() } ?: key
        if (label.isBlank()) return null
        label to value
    }
}
