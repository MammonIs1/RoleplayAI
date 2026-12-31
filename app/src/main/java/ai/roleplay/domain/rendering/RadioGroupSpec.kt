package ai.roleplay.domain.rendering

/** PART 9.6 静态子集。子项 id 不声明状态，只有组拥有控件键。 */
internal class RadioOption(val value: String, val label: String, val disabled: Boolean)

internal class RadioGroupSpec(
    val options: List<RadioOption>,
    val initial: String?,
    val required: Boolean,
    val contentNodes: Int,
) {
    private val available = options.filterNot { it.disabled }.mapTo(mutableSetOf()) { it.value }

    /** 同一结构位置可以被新选项表复用；旧值失效时不能退回初值或向表达式泄露旧值。 */
    fun selection(raw: Any?): String? = (raw as? String)?.takeIf { it in available }
}

/** 无效声明不产生局部可用的选项表。组内指令、表达式、嵌套控件均不作为选项或标签执行。 */
internal fun parseRadioGroup(group: ComponentNode): RadioGroupSpec? {
    fun ComponentNode.token(key: String): String? = (attrs[key] as? JsxAttrValue.Static)?.text?.trim()
        ?.takeIf { it.isNotEmpty() && it.none { c -> c.isISOControl() || c == '\u2028' || c == '\u2029' } }

    if (group.issues.isNotEmpty()) return null
    for (key in listOf("id", "name", "label", "value", "defaultValue")) {
        if (key in group.attrs && group.token(key) == null) return null
    }
    val initial = group.token("value") ?: group.token("defaultValue")
    val options = mutableListOf<RadioOption>()
    val seen = mutableSetOf<String>()
    var required = group.flag("required")
    var nodes = group.children.size
    for (child in group.children) {
        if (child is ContentNode.Text && child.raw.isBlank()) continue
        val item = (child as? ContentNode.Component)?.node ?: return null
        if (item.tag != "radio" || item.issues.isNotEmpty() || options.size >= RenderBudgets.maxOptionItems) return null
        val value = item.token("value") ?: return null
        if (!seen.add(value)) return null
        nodes += item.children.size
        val label = buildString {
            for (part in item.children) append((part as? ContentNode.Text)?.raw ?: return null)
        }.trim().ifEmpty { value }
        val disabled = item.flag("disabled")
        if (!disabled && item.flag("required")) required = true
        options += RadioOption(value, label, disabled)
    }
    if (options.isEmpty() || (!group.flag("disabled") && options.all { it.disabled })) return null
    val spec = RadioGroupSpec(options, initial, required, nodes)
    if (initial != null && spec.selection(initial) == null) return null
    return spec
}
