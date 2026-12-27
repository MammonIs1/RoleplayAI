package ai.roleplay.domain.usecase

import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.repo.MessageVersionRow
import java.util.UUID

/**
 * 保存编辑（docs/message-system.md 操作语义表）。
 *
 * 写入恰好两处：
 * 1. INSERT 一条新 message_versions（source=USER_EDIT，parent=旧版本）；
 * 2. UPDATE 当前分支 branch_messages 中该消息的 version_id。
 *
 * 其余消息、其他分支、模型调用：零。
 * 这是精确数据修改操作，不是 AI 创作任务——本类不依赖任何 ModelProvider。
 */
class EditMessageUseCase(
    private val store: MessageStore,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {

    fun saveEdit(conversationId: String, messageId: String, newContent: String): MessageVersionRow {
        val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
        val branchId = conv.activeBranchId ?: error("conversation has no active branch")

        val current = currentPinnedVersion(branchId, messageId)
        val newVersion = MessageVersionRow(
            id = idGen(),
            messageId = messageId,
            content = newContent,
            source = VersionSource.USER_EDIT,
            parentVersionId = current?.id,
        )
        store.createVersion(newVersion)
        store.pinVersion(branchId, messageId, newVersion.id)
        return newVersion
    }

    private fun currentPinnedVersion(branchId: String, messageId: String): MessageVersionRow? =
        store.branchMessages(branchId)
            .firstOrNull { it.messageId == messageId && !it.deleted }
            ?.let { store.getVersion(it.versionId) }
}