package ai.roleplay.domain.rendering

import kotlin.math.abs
import kotlin.math.round

internal val scalarFieldTags = setOf("input", "textarea", "checkbox", "slider")
private val supportedInputTypes = setOf("text", "number", "numeric", "decimal", "email", "url", "tel", "phone")

/** 声明初值与已写的值分开。历史值类型失效时允许用户重新输入，但不读取、回填或复活默认值。 */
internal sealed interface ScalarField {
    val initial: Any
    fun normalize(value: Any?): Any?

    class Text(override val initial: String) : ScalarField {
        override fun normalize(value: Any?) = value as? String
    }

    class Check(override val initial: Boolean) : ScalarField {
        override fun normalize(value: Any?) = value as? Boolean
    }

    class Slider(val low: Float, val high: Float, val steps: Int, start: Float) : ScalarField {
        override val initial = displayed(start).toDouble()

        override fun normalize(value: Any?): Double? {
            val raw = (value as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null
            return displayed(raw).toDouble()
        }

        private fun displayed(raw: Float): Float {
            val bounded = raw.coerceIn(low, high)
            if (steps == 0) return bounded
            val fraction = (bounded - low) / (high - low)
            val snapped = round(fraction * (steps + 1)) / (steps + 1)
            return (low + (high - low) * snapped).coerceIn(low, high)
        }
    }
}

/** PART 9.3–5、9.9：无子控件，无脚本。保护位和字段名不能由未知或重复声明绕开。 */
internal fun parseScalarField(node: ComponentNode): ScalarField? {
    if (node.issues.isNotEmpty() || node.children.any { it !is ContentNode.Text || it.raw.isNotBlank() }) return null
    val attrs = node.attrs
    for (key in listOf("id", "name", "label")) {
        val attr = attrs[key] ?: continue
        if (attr !is JsxAttrValue.Static || attr.text.isBlank() ||
            attr.text.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) return null
    }
    if (node.tag == "input") {
        // 消息不是凭据输入界面；动态/未知类型、掩码输入一律不暴露可编辑字段。
        val type = attrs["inputType"]
        if ("mask" in attrs || (type != null && (type as? JsxAttrValue.Static)?.text?.trim()?.lowercase() !in supportedInputTypes)) return null
    }
    return when (node.tag) {
        "input", "textarea" -> when (val v = attrs["value"] ?: attrs["defaultValue"]) {
            null -> ScalarField.Text("")
            is JsxAttrValue.Static -> ScalarField.Text(v.text) // 空字符串和空白也是显式值
            else -> null
        }
        "checkbox" -> {
            val checked = when (val v = attrs["checked"] ?: attrs["defaultChecked"]) {
                null -> false
                JsxAttrValue.Bare -> true
                is JsxAttrValue.Static -> v.text.trim().lowercase().toBooleanStrictOrNull()
                is JsxAttrValue.Expr -> v.raw.trim().toBooleanStrictOrNull()
            }
            checked?.let { ScalarField.Check(it) }
        }
        "slider" -> sliderSpec(node)
        else -> null
    }
}

/** 数值和步数须可由 Compose Float 滑块表示，显式步进不能静默换成别的刻度。 */
private fun sliderSpec(node: ComponentNode): ScalarField.Slider? {
    fun number(key: String, default: Float): Float? {
        val raw = when (val attr = node.attrs[key] ?: return default) {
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
    return ScalarField.Slider(lo, hi, steps, initial)
}
