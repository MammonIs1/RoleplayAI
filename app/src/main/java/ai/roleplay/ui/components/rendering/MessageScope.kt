package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ChoiceDomain
import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.DateDomain
import ai.roleplay.domain.rendering.ExprEvalScope
import ai.roleplay.domain.rendering.RadioGroupSpec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue

/** VM 保存每个消息版本的交互值，不保存页面、模板或别名。别名只属于一次已核验的展开。 */
class MessageScope : ExprEvalScope {
    private val map = mutableStateMapOf<String, Any?>()
    internal val hasEdits: Boolean get() = map.isNotEmpty()
    internal var revision by mutableLongStateOf(0L)
        private set

    /** 仅在 UI 边界复制，后台不读可变的 Compose state。生产交互值是标量。 */
    internal fun snapshot(aliases: ControlAliases = emptyMap()) = MessageScopeSnapshot(revision, map.toMap(), aliases)

    override fun has(name: String): Boolean = map.containsKey(name)
    override fun get(name: String): Any? = map[name]

    fun set(key: String, value: Any?) {
        map[key] = value
        // 即使新旧值相等，离散控件也必须收到新代次，不能永久停留在失效态。
        revision++
    }

    fun current(key: String, initial: Any?): Any? = if (map.containsKey(key)) map[key] else initial
    fun peek(key: String): Any? = map[key]
    fun writtenKeys(): Set<String> = map.keys.toSet()
}

internal fun ChoiceDomain.current(scope: MessageScope?, key: String) = resolve(scope?.has(key) == true, scope?.peek(key))
internal fun DateDomain.current(scope: MessageScope?, key: String) = resolve(scope?.has(key) == true, scope?.peek(key))

internal data class ControlAlias(
    val canonicalKey: String?,
    val initial: Any?,
    val radioGroup: RadioGroupSpec? = null,
    /** 此页按实际值域核过的读数（包括文本、复选框与滑块），不能再从位置键读出旧的原始值。 */
    val resolved: ChoiceState? = null,
)
internal typealias ControlAliases = Map<String, ControlAlias>

internal fun ControlAliases.isAmbiguous(id: String): Boolean = get(id)?.let { it.canonicalKey == null } == true

/** null canonicalKey 表示歧义，重复注册同一个位置则幂等。只在构造一份计划时使用。 */
internal fun MutableMap<String, ControlAlias>.declare(id: String, entry: ControlAlias) {
    val old = this[id]
    this[id] = if (old == null || old == entry) entry else ControlAlias(null, null)
}

/** 直接键优先。未交互时引用声明初值，但不把初值写进用户状态。 */
internal data class MessageScopeSnapshot(
    val revision: Long,
    private val values: Map<String, Any?>,
    val aliases: ControlAliases,
) : ExprEvalScope {
    internal fun hasDirect(name: String) = values.containsKey(name)

    override fun has(name: String): Boolean {
        if (hasDirect(name)) return true
        val entry = aliases[name] ?: return false
        val canonical = entry.canonicalKey ?: return false
        if (entry.resolved != null) return entry.resolved is ChoiceState.Selected || entry.resolved == ChoiceState.Cleared
        if (entry.radioGroup != null) return get(name) != null
        return values.containsKey(canonical) || entry.initial != null
    }

    override fun get(name: String): Any? {
        if (hasDirect(name)) return values[name]
        val entry = aliases[name] ?: return null
        val canonical = entry.canonicalKey ?: return null
        if (entry.resolved != null) return (entry.resolved as? ChoiceState.Selected)?.value
        if (entry.radioGroup != null) return entry.radioGroup.selection(if (hasDirect(canonical)) values[canonical] else entry.initial)
        return if (values.containsKey(canonical)) values[canonical] else entry.initial
    }

    internal fun peek(key: String): Any? = values[key]
}
