package ai.roleplay.domain.rendering

internal val ComponentNode.isOptionField get() = tag == "select" || tag == "segmented-control"

/** 只有选中值或明确清除的 null 可以被读取。未选与失效的草稿策略不同。 */
internal sealed interface ChoiceState {
    data class Selected(val value: Any) : ChoiceState
    data object Unset : ChoiceState
    data object Cleared : ChoiceState
    data object Invalid : ChoiceState
}

/** PART 9.7/8：静态属性按唯一显示串定位一次，用户选择与历史值只认实际类型。 */
internal class ChoiceDomain(
    val entries: List<Pair<String, Any>>,
    private val initial: ChoiceState,
    val clearable: Boolean,
) {
    fun entry(value: Any?): Pair<String, Any>? = entries.firstOrNull { it.second == value }

    fun resolve(written: Boolean, value: Any?): ChoiceState = when {
        !written -> initial
        value == null && clearable -> ChoiceState.Cleared
        else -> entry(value)?.let { ChoiceState.Selected(it.second) } ?: ChoiceState.Invalid
    }
}

private fun String.singleLineToken() = isNotBlank() && none { it.isISOControl() || it == '\u2028' || it == '\u2029' }

/** 生产展开及原树复核使用同一受限会话；不在组件、别名或事件中另开求值器。 */
internal fun ExpressionSession.choiceDomain(node: ComponentNode, scope: ExprEvalScope): ChoiceDomain? {
    if (node.issues.isNotEmpty() || node.children.any { it !is ContentNode.Text || it.raw.isNotBlank() }) return null
    for (key in listOf("id", "name", "label")) {
        val attr = node.attrs[key] ?: continue
        if (attr !is JsxAttrValue.Static || !attr.text.trim().singleLineToken()) return null
    }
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
    val byToken = mutableMapOf<String, Any>()
    fun scalar(value: Any): String? {
        if (value is String) chargeChars(value.length) // 在散列、判空与去重比较前检查
        return fmt(value)?.takeIf { it.singleLineToken() }
    }
    val entries = List(size) { index ->
        val item = items[index]
        val obj = item as? Map<*, *>
        // 未支持的 disabled 等语义不能当作普通可选项。先限大小，不遍历外部对象。
        if (obj != null && obj.size != (if ("label" in obj) 2 else 1)) return null
        val value = if (obj != null) obj["value"] else item
        val token = scalar(value ?: return null) ?: return null
        if (token != token.trim() || byToken.put(token, value) != null) return null
        val label = if (obj != null && "label" in obj) scalar(obj["label"] ?: return null) ?: return null else token
        label to value
    }
    val initial = when (val attr = node.attrs["value"] ?: node.attrs["defaultValue"]) {
        null -> ChoiceState.Unset
        is JsxAttrValue.Static -> {
            chargeChars(attr.text.length)
            byToken[attr.text.trim()]?.let { ChoiceState.Selected(it) } ?: ChoiceState.Invalid
        }
        is JsxAttrValue.Expr -> {
            // 仅接受与选项类型相同的标量字面量；不执行动态 value 或 onChange。
            val expr = compile(attr.raw)
            val literal = when {
                expr is ExprNode.BoolLit || expr is ExprNode.NumberLit || expr is ExprNode.StringLit ||
                    (expr is ExprNode.Unary && expr.op == "-" && expr.operand is ExprNode.NumberLit) ->
                    (evaluate(expr, EmptyExprScope) as? EvalOutcome.Ok)?.value
                else -> null
            }
            entries.firstOrNull { it.second == literal }?.let { ChoiceState.Selected(it.second) } ?: ChoiceState.Invalid
        }
        JsxAttrValue.Bare -> ChoiceState.Invalid
    }
    return ChoiceDomain(entries, initial, node.tag == "select" && isTrueAttr(node.attrs["clearable"]))
}
