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

    override fun has(name: String): Boolean = map.containsKey(name)
    override fun get(name: String): Any? = map[name]

    /** 控件写侧（onChange 事件 → scope → 重组 → 展示同步）。 */
    fun set(key: String, value: Any?) {
        map[key] = value
    }

    /** 读取：交互值优先，声明初值兜底（只读不写——初值不入 scope）。 */
    fun current(key: String, initial: Any?): Any? = map[key] ?: initial

    /** 只读当前值（不触发初值语义；诊断/测试用）。 */
    fun peek(key: String): Any? = map[key]

    /** 已交互写入的键（诊断用）。 */
    fun writtenKeys(): Set<String> = map.keys.toSet()
}