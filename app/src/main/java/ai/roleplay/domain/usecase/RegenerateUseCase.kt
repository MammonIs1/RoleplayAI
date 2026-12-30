package ai.roleplay.domain.usecase

import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.repo.MessageVersionRow
import java.util.UUID

/**
 * 重新生成指定 AI 消息（docs/message-system.md 8.4）。
 *
 * - 上下文 = 目标消息**之前**的全部有效消息（当前分支锁定版本）；
 * - 旧版本完整保留（版本链 parent 指向它）；
 * - 仅目标消息的 pin 改变，其余消息零改动；
 * - 仅由用户显式触发（UI 层保证），本类被动调用模型一次。
 */
class RegenerateUseCase(
    private val store: MessageStore,
    private val contextBuilder: ContextBuilder,
    private val provider: ModelProvider,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {

    fun regenerate(
        conversationId: String,
        targetMessageId: String,
        modelConfigId: String? = null,
        params: Map<String, Any?> = emptyMap(),
        branchId: String? = null, // W0-01 读侧：调用方传冻结分支快照（读写统一）；null=读活跃分支（旧语义）
        prepareRequest: ((List<ChatMessage>) -> List<ChatMessage>)? = null,
    ): MessageVersionRow {
        val history = contextBuilder.buildRequestMessages(conversationId, upToMessageId = targetMessageId, branchId = branchId)
        val messages = prepareRequest?.invoke(history) ?: history
        val text = provider.generate(ChatRequest(messages, modelConfigId = modelConfigId, params = params))

        val bid = branchId ?: run {
            val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
            conv.activeBranchId ?: error("conversation has no active branch")
        }

        val current = store.branchMessages(bid)
            .firstOrNull { it.messageId == targetMessageId && !it.deleted }
            ?.let { store.getVersion(it.versionId) }

        val newVersion = MessageVersionRow(
            id = idGen(),
            messageId = targetMessageId,
            content = text,
            source = VersionSource.AI_GENERATION,
            parentVersionId = current?.id,
            modelConfigId = modelConfigId,
        )
        store.createVersion(newVersion)
        store.pinVersion(bid, targetMessageId, newVersion.id)
        return newVersion
    }

    /**
     * 批次1：写入外部已生成的结果为新版本（流式重新生成：生成过程由 UI 层控制，
     * 本方法只负责版本链写入——parent 指向当前版本、pin 更新，旧版本保留）。
     */
    fun writeVersion(
        conversationId: String,
        targetMessageId: String,
        content: String,
        metadataJson: String = "{}",
        modelConfigId: String? = null,
        branchId: String? = null, // W0-01：生成任务传启动时快照分支
    ): MessageVersionRow {
        val conv = store.getConversation(conversationId) ?: error("conversation not found: $conversationId")
        val bid = branchId ?: conv.activeBranchId ?: error("conversation has no active branch")
        val current = store.branchMessages(bid)
            .firstOrNull { it.messageId == targetMessageId && !it.deleted }
            ?.let { store.getVersion(it.versionId) }
        val newVersion = MessageVersionRow(
            id = idGen(),
            messageId = targetMessageId,
            content = content,
            source = VersionSource.AI_GENERATION,
            parentVersionId = current?.id,
            modelConfigId = modelConfigId,
            metadataJson = metadataJson,
        )
        store.createVersion(newVersion)
        store.pinVersion(bid, targetMessageId, newVersion.id)
        return newVersion
    }
}
