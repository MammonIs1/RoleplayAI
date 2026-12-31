package ai.roleplay.domain.rendering

import java.time.LocalDate
import java.time.format.DateTimeParseException

// 日期不是时间戳。M3 的日期值是当天的 UTC 零点，不经设备时区，也不接受半天或溢出后取整。
private const val MILLIS_PER_DAY = 86_400_000L
private fun LocalDate.utcMillis() = toEpochDay() * MILLIS_PER_DAY
private val firstDay = LocalDate.of(1900, 1, 1)
private val lastDay = LocalDate.of(2100, 12, 31)

private fun calendarDay(raw: Any?): LocalDate? {
    if (raw !is String || raw.length != 10) return null
    return try {
        LocalDate.parse(raw).takeIf { it in firstDay..lastDay && it.toString() == raw }
    } catch (_: DateTimeParseException) {
        null
    }
}

/** PART 9.10。只在建树时解释静态声明；初值、交互和历史共用同一个闭区间。 */
internal class DateDomain private constructor(
    val min: LocalDate,
    val max: LocalDate,
    val clearable: Boolean,
    initialAttr: JsxAttrValue?,
) {
    val years = min.year..max.year
    private val utcRange = min.utcMillis()..max.utcMillis()
    private val initial = if (initialAttr == null) ChoiceState.Unset else selection((initialAttr as? JsxAttrValue.Static)?.text)

    private fun day(value: Any?) = calendarDay(value)?.takeIf { it in min..max }
    private fun selection(value: Any?) = day(value)?.let { ChoiceState.Selected(it.toString()) } ?: ChoiceState.Invalid

    fun resolve(written: Boolean, value: Any?): ChoiceState = when {
        !written -> initial
        value == null && clearable -> ChoiceState.Cleared
        else -> selection(value)
    }

    fun canClear(state: ChoiceState) = clearable && (state is ChoiceState.Selected || state == ChoiceState.Invalid)
    fun acceptsUtc(millis: Long) = millis in utcRange && millis % MILLIS_PER_DAY == 0L
    fun fromUtc(millis: Long): String? = if (acceptsUtc(millis)) LocalDate.ofEpochDay(millis / MILLIS_PER_DAY).toString() else null
    fun selectedUtc(state: ChoiceState): Long? = day((state as? ChoiceState.Selected)?.value)?.utcMillis()

    /** 只约束首次展示月份，绝不把今天或边界写成初选。 */
    fun displayAnchorUtc(state: ChoiceState, today: LocalDate) = selectedUtc(state) ?: today.coerceIn(min, max).utcMillis()

    companion object {
        fun parse(node: ComponentNode): DateDomain? {
            if (node.issues.isNotEmpty() || node.children.any { it !is ContentNode.Text || it.raw.isNotBlank() }) return null
            val attrs = node.attrs
            if ("id" in attrs) {
                val id = (attrs["id"] as? JsxAttrValue.Static)?.text ?: return null
                if (id.isBlank() || id.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) return null
            }
            fun bound(name: String, fallback: LocalDate) = if (name in attrs) {
                calendarDay((attrs[name] as? JsxAttrValue.Static)?.text)
            } else fallback
            val min = bound("min", firstDay) ?: return null
            val max = bound("max", lastDay) ?: return null
            if (min > max) return null
            return DateDomain(min, max, isTrueAttr(attrs["clearable"]), attrs["value"] ?: attrs["defaultValue"])
        }
    }
}
