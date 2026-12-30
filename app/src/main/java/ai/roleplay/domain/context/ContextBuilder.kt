package ai.roleplay.domain.context

import ai.roleplay.core.model.SpeakerType
import ai.roleplay.domain.agent.isAgentDraft
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.repo.MessageStore

/**
 * 上下文构建器（docs/message-system.md 第 4 节）。
 *
 * 硬约束：**只读**。从当前活跃分支的 branch_messages 读取锁定版本，
 * 组装模型请求历史；全程不写任何消息/版本/分支数据。
 * 用户编辑历史消息后，下一次构建自动使用新版本（pin 已更新），
 * 无需也不得「修复」其他消息。
 */
class ContextBuilder(private val store: MessageStore) {

    /** 当前活跃分支的有效历史行（position 升序，排除软删）。 */
    fun effectiveHistory(conversationId: String): List<ai.roleplay.domain.repo.BranchMessageRow> {
        val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
        val branchId = conv.activeBranchId ?: error("conversation has no active branch: $conversationId")
        return store.branchMessagesWithContent(branchId).filterNot { it.isAgentDraft() }.map {
            ai.roleplay.domain.repo.BranchMessageRow(it.position, it.messageId, it.versionId, locked = it.locked)
        }.sortedBy { it.position }
    }

    /**
     * 构建模型请求历史。
     * @param upToMessageId 非空时只取该消息**之前**的有效消息（重新生成场景：
     *                      目标消息本身及其后内容不进入请求）。
     * @param branchId W0-01 读侧（GPT-6.3 Astra 实测证据）：生成路径传启动时冻结的分支快照
     *                 （与写侧 ctx.branchId 同源——读写统一，杜绝「读 B 写 A」漂移）；
     *                 null=读当前活跃分支（旧语义，非生成场景/向后兼容）。
     */
    fun buildRequestMessages(conversationId: String, upToMessageId: String? = null, branchId: String? = null): List<ChatMessage> {
        // 批次1：单 JOIN 查询替代逐消息 getVersion+getMessage（N+1 修复）。
        val bid = branchId ?: run {
            val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
            conv.activeBranchId ?: error("conversation has no active branch: $conversationId")
        }
        val out = mutableListOf<ChatMessage>()
        for (row in store.branchMessagesWithContent(bid)) {
            if (upToMessageId != null && row.messageId == upToMessageId) break
            // 预算卡（包括无输出）与中断草稿仅供用户查看，不作为下一个角色的事实。
            if (row.isAgentDraft()) continue
            val content = row.content ?: continue // 防御：孤儿行（版本/消息缺失）跳过，不再直接 error
            val speakerType = row.speakerType?.let { runCatching { SpeakerType.valueOf(it) }.getOrNull() } ?: SpeakerType.USER
            out += ChatMessage(
                role = roleOf(speakerType),
                content = content,
                speakerId = row.speakerId,
                pinned = row.locked, // T-LOCK：锁定消息裁剪时最高保留
                sourceVersionId = row.versionId,
            )
        }
        return out
    }

    private fun roleOf(t: SpeakerType): String = when (t) {
        SpeakerType.USER -> "user"
        SpeakerType.SYSTEM -> "system"
        else -> "assistant"
    }
}
