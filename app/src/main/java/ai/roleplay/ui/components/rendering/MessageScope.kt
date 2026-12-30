package ai.roleplay.ui.components.rendering

import androidx.compose.runtime.mutableStateMapOf
import ai.roleplay.domain.rendering.ExprEvalScope

/**
 * N-4-2 · 消息作用域状态容器（specs/05 §3.2，PART 9.1）。
 *
 * - 每消息一个实例（VM 层持有——滚出组合不丢状态；ChatViewModel.messageScopeFor）；
 * - 键 = 控件 id 属性优先，否则 {tag}@{start} 派生（v1 派生，N-5 身份层正式化）；
 * - Compose state（mutableStateMapOf）天然驱动重组 → 表达式重求值（9.12 #4 闭环）；
 * - 读侧 = [ExprEvalScope] 实现（{temp} → map["temp"]，表达式引擎直接消费）；
 * - 写侧 = [set]（控件 onChange 事件——组合外写入，无组合期 state 写纪律问题）；
 * - [current] 读取=交互值优先、声明初值兜底（**不写**——初值不落入 scope，避免组合期写）。
 *
 * DIL.useState 语法不解析（ChatGPT 宿主专有封装）——本容器为等价承接（如实登记，specs/05 §3.2）。
 */
class MessageScope : ExprEvalScope {
    private val map = mutableStateMapOf<String, Any?>()
    internal val hasEdits: Boolean get() = map.isNotEmpty()
    private var revision = 0L
    private var aliasPage: Any? = null

    /** AR-26（specs/06 §3.2 修订版/D-N5A-2；GPT-6.3 Astra④「N-5A 重开」）：作用域内别名映射。
     *
     *  背景：N-5A-2 移除控件 id 键路径后，`{temp}` 表达式与 `<input id="temp">` 读写断链
     *  （9.12 #4 控件改变→展示同步 闭环回归）。Astra 建议：作用域内唯一 alias→canonicalKey 映射，
     *  查到重复即禁用（**非全局裸 id 双写**）。
     *
     *  语义：
     *  - [registerAlias]：id → canonicalKey（控件位置键）+声明初值；**幂等**（同条目重复注册=无操作）；
     *    同 alias 不同 canonicalKey/初值 = **歧义**（诚实：不静默取第一个——控件侧 [isAliasAmbiguous] 禁用，
     *    表达式侧 get/has 解析失败 → Err → 字面量降级）。
     *  - [get]/[has]：直接键优先；别名解析 → canonical 交互值，无交互值时**初值兜底**
     *    （9.12 #4：未交互时 {temp} 显示 defaultValue——完整闭环）。
     *  - 非 state（plain map）：注册为组合期幂等副作用（NativeJsxBlock 渲染前遍历注册，先于子级表达式读取）；
     *    别名变化不触发重组（读取发生在同一组合期）。
     *
     *  已知局限（如实登记）：#each 内同 id 控件=歧义禁用（重复 id 模式；实例级别名隔离待身份层迭代穿透——N-5 后续）。
     */
    private data class AliasEntry(val canonicalKey: String?, val initial: Any?)
    private val aliases = mutableMapOf<String, AliasEntry>()

    /** 不把可变作用域带入后台或旧计划：每次展开读取一份只读的页级快照。 */
    internal fun snapshot(): MessageScopeSnapshot = MessageScopeSnapshot(
        revision = revision,
        values = map.toMap(),
        aliases = aliases.mapValues { (_, entry) ->
            MessageScopeSnapshot.Alias(entry.canonicalKey, entry.initial)
        },
    )

    /** 新页面只复用交互值，不复用上一个页面的别名声明。 */
    internal fun beginAliasPage(page: Any) {
        if (aliasPage === page) return
        aliasPage = page
        aliases.clear()
        revision++
    }

    /** 别名注册（幂等）：canonicalKey=null 或条目冲突 → 歧义态。 */
    fun registerAlias(alias: String, canonicalKey: String?, initial: Any?) {
        val existing = aliases[alias]
        when {
            existing == null -> {
                aliases[alias] = AliasEntry(canonicalKey, initial)
                revision++
            }
            existing.canonicalKey == canonicalKey && existing.initial == initial -> {} // 幂等：同条目重复注册
            else -> {
                aliases[alias] = AliasEntry(null, null) // 冲突=歧义（不静默取第一个）
                revision++
            }
        }
    }

    /** 别名歧义判定（控件禁用决策；Astra：查到重复即禁用）。 */
    fun isAliasAmbiguous(alias: String): Boolean {
        val entry = aliases[alias] ?: return false
        return entry.canonicalKey == null
    }

    override fun has(name: String): Boolean {
        if (map.containsKey(name)) return true
        val entry = aliases[name] ?: return false
        val canonical = entry.canonicalKey ?: return false // 歧义别名 → has=false（表达式 Err→字面量降级）
        return map.containsKey(canonical) || entry.initial != null
    }

    override fun get(name: String): Any? {
        if (map.containsKey(name)) return map[name]
        val entry = aliases[name] ?: return null
        val canonical = entry.canonicalKey ?: return null // 歧义 → null（Err）
        return if (map.containsKey(canonical)) map[canonical] else entry.initial // 交互值优先，初值兜底
    }

    /** 控件写侧（onChange 事件 → scope → 重组 → 展示同步）。 */
    fun set(key: String, value: Any?) {
        map[key] = value
        revision++
    }

    /** 读取：交互值优先，声明初值兜底（只读不写——初值不入 scope）。 */
    fun current(key: String, initial: Any?): Any? = map[key] ?: initial

    /** 只读当前值（不触发初值语义；诊断/测试用）。 */
    fun peek(key: String): Any? = map[key]

    /** 已交互写入的键（诊断用）。 */
    fun writtenKeys(): Set<String> = map.keys.toSet()
}

/** MessageScope 的不可变读侧；只读值和别名声明，不持有 Compose state 或可变 map。 */
internal data class MessageScopeSnapshot(
    val revision: Long,
    private val values: Map<String, Any?>,
    private val aliases: Map<String, Alias>,
) : ExprEvalScope {
    internal data class Alias(val canonicalKey: String?, val initial: Any?)

    override fun has(name: String): Boolean {
        if (values.containsKey(name)) return true
        val entry = aliases[name] ?: return false
        val canonical = entry.canonicalKey ?: return false
        return values.containsKey(canonical) || entry.initial != null
    }

    override fun get(name: String): Any? {
        if (values.containsKey(name)) return values[name]
        val entry = aliases[name] ?: return null
        val canonical = entry.canonicalKey ?: return null
        return if (values.containsKey(canonical)) values[canonical] else entry.initial
    }

    internal fun isAliasAmbiguous(alias: String): Boolean = aliases[alias]?.let { it.canonicalKey == null } ?: false
    internal fun current(key: String, initial: Any?): Any? = values[key] ?: initial
    internal fun peek(key: String): Any? = values[key]
}
