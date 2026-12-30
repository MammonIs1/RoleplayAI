package ai.roleplay.ui.chat

import ai.roleplay.ui.components.rendering.MessageScope
import androidx.compose.runtime.mutableIntStateOf

/** VM / 主线程专用。不能以当前分页窗口判断消息是否已删除，也不为新消息牺牲已编辑表单。 */
internal class MessageScopeCache(private val limit: Int = 2_000) {
    init { require(limit > 0) }

    private data class Key(val messageId: String, val versionId: String)
    private val entries = LinkedHashMap<Key, MessageScope>(16, 0.75f, true)
    private val vacancies = mutableIntStateOf(0)

    fun scopeFor(message: ChatUiMessage, regenerating: Boolean): MessageScope? {
        // 重生成展示的是新内容，即使某个 JSX 块已经闭合，也不能注册别名或提交到旧版本。
        if (regenerating || message.isUser || '<' !in message.content) return null
        val key = Key(message.messageId, message.versionId)
        entries[key]?.let { return it }
        if (entries.size >= limit) {
            val clean = entries.entries.firstOrNull { !it.value.hasEdits }
            if (clean == null) {
                // 只在容量不足时订阅，清理后允许重新组合、恢复交互。
                vacancies.intValue
                return null
            }
            entries.remove(clean.key)
        }
        return MessageScope().also { entries[key] = it }
    }

    /** 只清理查询开始时的候选；后续新加载的消息、撤销窗口和其他分支引用均保留。 */
    fun messageIds(): Set<String> = entries.keys.mapTo(mutableSetOf()) { it.messageId }

    fun discardDetached(candidates: Set<String>, live: Set<String>, undoable: String?) {
        val removed = entries.keys.removeAll {
            it.messageId in candidates && it.messageId !in live && it.messageId != undoable
        }
        if (removed) vacancies.intValue++
    }
}
