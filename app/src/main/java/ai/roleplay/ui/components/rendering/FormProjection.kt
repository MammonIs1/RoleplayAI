package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.BlockDirective
import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.ComponentNode
import ai.roleplay.domain.rendering.ContentNode
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.ExpressionSession
import ai.roleplay.domain.rendering.JsxAttrValue
import ai.roleplay.domain.rendering.JsxLimit
import ai.roleplay.domain.rendering.choiceDomain
import ai.roleplay.domain.rendering.fmt
import ai.roleplay.domain.rendering.isOptionField
import ai.roleplay.domain.rendering.isTrueAttr
import kotlin.math.abs
import kotlin.math.round

internal val formControlTags = setOf("input", "textarea", "checkbox", "radio-group", "segmented-control", "select", "slider", "date-picker")
private val fieldContainers = setOf("row", "col", "card")
private val supportedInputTypes = setOf("text", "number", "numeric", "decimal", "email", "url", "tel", "phone")

/** 来自消息的表单不是凭据输入界面。未知输入类型、动态类型和掩码字段也不开放输入。 */
internal fun blockedInput(node: ComponentNode): Boolean {
    if (node.tag != "input") return false
    val type = node.attrs["inputType"]
    return "mask" in node.attrs || (type != null && staticText(type)?.lowercase() !in supportedInputTypes)
}

/** 只接受裸 submit 或明确的静态 true；字符串乱码、表达式和 disabled 都不是授权。 */
internal fun offersDraftAction(button: ComponentNode): Boolean =
    button.tag == "button" && isTrueAttr(button.attrs["submit"]) && !button.flag("disabled")

/** 数值和步数须可由 Compose Float 滑块准确表示。无效刻度不能静默换成另一套步进。 */
internal data class SliderSpec(val low: Float, val high: Float, val steps: Int, val initial: Float) {
    fun displayed(value: Any?): Float {
        val raw = (value as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: initial
        val bounded = raw.coerceIn(low, high)
        if (steps == 0) return bounded
        val fraction = (bounded - low) / (high - low)
        val snapped = round(fraction * (steps + 1)) / (steps + 1)
        return (low + (high - low) * snapped).coerceIn(low, high)
    }
}

internal fun sliderSpec(node: ComponentNode): SliderSpec? {
    fun number(key: String, default: Float): Float? {
        val attr = node.attrs[key] ?: return default
        val raw = when (attr) {
            is JsxAttrValue.Static -> attr.text
            is JsxAttrValue.Expr -> attr.raw
            JsxAttrValue.Bare -> return null
        }
        return raw.trim().toFloatOrNull()?.takeIf { it.isFinite() }
    }
    val lo = number("min", 0f) ?: return null
    val hi = number("max", 100f) ?: return null
    val range = hi - lo
    if (!range.isFinite() || range <= 0f) return null
    val steps = if ("step" in node.attrs) {
        val step = number("step", 0f) ?: return null
        val intervals = range.toDouble() / step
        val count = round(intervals)
        if (!intervals.isFinite() || count !in 2.0..1001.0 || abs(intervals - count) > 0.0001) return null
        count.toInt() - 1
    } else 0
    val initial = number(if ("value" in node.attrs) "value" else "defaultValue", lo) ?: return null
    return SliderSpec(lo, hi, steps, initial)
}

internal fun controlInitial(node: ComponentNode): Any? = when (node.tag) {
    "checkbox" -> isTrueAttr(node.attrs["defaultChecked"]) || isTrueAttr(node.attrs["checked"])
    "slider" -> sliderSpec(node)?.displayed(null)?.toDouble()
    "radio-group" -> node.radioGroup?.initial
    "date-picker" -> (node.dateDomain?.resolve(false, null) as? ChoiceState.Selected)?.value
    "segmented-control", "select" -> staticText(node.attrs["value"] ?: node.attrs["defaultValue"])
    else -> staticText(node.attrs["value"]) ?: staticText(node.attrs["defaultValue"]) ?: ""
}

/** 无效快照永远不携带半份结果。调用者只能把 Ready.values 填入草稿，不执行任何模型动作。 */
internal sealed interface FormProjection {
    data class Ready(val values: Map<String, Any?>) : FormProjection
    data class Blocked(val reason: String) : FormProjection
}

/** 保留实际选项类型；仅转成用户审阅的文本时，布尔选项不能被误译为“已勾选/未勾选”。 */
internal class ProjectedFields : LinkedHashMap<String, Any?>() {
    private val choiceNames = mutableSetOf<String>()

    fun putField(node: ComponentNode, name: String, value: Any?) {
        put(name, value)
        if (node.isOptionField) choiceNames += name
    }

    fun choiceText(name: String): String? = if (name in choiceNames) get(name)?.let(::fmt) else null
}

/** 不能把展开后的可见字段误作静态表单：原树保留未命中的分支及循环声明。 */
internal fun projectForm(
    source: String,
    blockSeed: String,
    form: ExpandedNode.Element,
    scope: MessageScope?,
    aliases: ControlAliases = emptyMap(),
    keyAllowed: (String) -> Boolean = { true },
): FormProjection = if (form.conditional) FormProjection.Blocked("条件内的表单暂不支持回填。")
else collectFormValues(source, blockSeed, form.eachInstance, form.original, scope, aliases, keyAllowed)

internal fun collectFormValues(
    source: String,
    blockSeed: String,
    eachInstance: Int,
    form: ComponentNode,
    scope: MessageScope?,
    aliases: ControlAliases = emptyMap(),
    keyAllowed: (String) -> Boolean = { true },
): FormProjection {
    if (scope == null) return FormProjection.Blocked("此处为只读预览。")
    if (eachInstance >= 0) return FormProjection.Blocked("循环内的表单暂不支持回填。")
    val out = ProjectedFields()
    val expressions = ExpressionSession()
    val expressionScope by lazy(LazyThreadSafetyMode.NONE) { scope.snapshot(aliases) }
    fun walk(nodes: List<ContentNode>, visible: Boolean): String? {
        for (content in nodes) {
            if (content is ContentNode.Expr && BlockDirective.directiveKind(content.raw) != null) {
                return "含条件或循环的表单暂不支持回填。"
            }
            val node = (content as? ContentNode.Component)?.node ?: continue
            if (node.tag == "form") continue // 独立的提交边界，由内层按钮处理
            if (node.tag == "radio" || (node.tag == "radio-group" && node.radioGroup == null)) {
                return "单选组声明无效，无法回填。"
            }
            if (node.tag == "date-picker" && node.dateDomain == null) return "日期控件声明无效，无法回填。"
            if (node.tag !in formControlTags) {
                walk(node.children, visible && node.tag in fieldContainers)?.let { return it }
                continue
            }
            if (!visible) return "有字段位于不支持的容器中，无法确认显示内容。"
            if (blockedInput(node)) return "为保护隐私，含敏感或不支持的输入类型时不回填。"
            if (node.flag("disabled")) continue
            val id = staticText(node.attrs["id"])
            val name = id ?: staticText(node.attrs["name"]) ?: staticText(node.attrs["label"]) ?: "${node.tag}#${out.size}"
            if (name in out || (id != null && aliases.isAmbiguous(id))) return "字段名称重复，无法区分。"
            if (node.flag("invalid")) return "请先检查无效字段。"
            val key = controlKey(source, blockSeed, emptyList(), node)
            if (!keyAllowed(key)) return "有字段在当前页面不可操作，无法回填。"
            val raw = scope.current(key, controlInitial(node))
            val value = when (node.tag) {
                "slider" -> sliderSpec(node)?.displayed(raw)?.toDouble() ?: return "滑块范围或步长无效。"
                "date-picker" -> when (val date = node.dateDomain?.current(scope, key)) {
                    null, ChoiceState.Invalid -> return "请重新选择范围内的有效日期。"
                    ChoiceState.Cleared, ChoiceState.Unset -> {
                        if (node.flag("required")) return "请先选择日期。"
                        null
                    }
                    is ChoiceState.Selected -> date.value
                }
                "radio-group" -> {
                    val group = node.radioGroup ?: return "单选组声明无效。"
                    if (raw == null) {
                        if (group.required) return "请完成必选的单选组。"
                        null // 可选且未选择，草稿中明确标为空；不同于已失效的历史值。
                    } else group.selection(raw) ?: return "请重新选择有效的单选项。"
                }
                "segmented-control", "select" -> {
                    val choices = expressions.choiceDomain(node, expressionScope) ?: return "选项无法解析。"
                    when (val selection = choices.current(scope, key)) {
                        ChoiceState.Invalid -> return "请重新选择有效选项。"
                        ChoiceState.Unset, ChoiceState.Cleared -> {
                            if (node.tag == "segmented-control" || node.flag("required")) return "请先选择一项。"
                            null
                        }
                        is ChoiceState.Selected -> selection.value
                    }
                }
                else -> raw
            }
            if (node.flag("required") && (value == null || (node.tag == "checkbox" && value == false) || value is String && value.isBlank())) {
                return "请填写或勾选所有必填项。"
            }
            out.putField(node, name, value)
        }
        return null
    }
    try {
        walk(form.children, true)?.let { return FormProjection.Blocked(it) }
    } catch (_: JsxLimit) {
        return FormProjection.Blocked("选项超过计算限制，不回填。")
    }
    if (out.isEmpty()) return FormProjection.Blocked("没有可以回填的字段。")
    return FormProjection.Ready(out)
}
