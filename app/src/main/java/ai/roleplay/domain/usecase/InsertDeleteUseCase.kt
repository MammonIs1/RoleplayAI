package ai.roleplay.domain.usecase

import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.repo.MessageVersionRow
import java.util.UUID

/**
 * 插入 / 删除 / 撤销 / 版本切换（docs/message-system.md 8.5、8.6、8.3）。
 *
 * 全部为精确数据操作：只增删改 branch_messages 的行或 pin，
 * 不触碰其他消息内容，不调用模型。删除为软删，可撤销。
 */
class InsertDeleteUseCase(
    private val store: MessageStore,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {

    /** 在指定位置插入已存在的 (消息, 版本)。后续 position 整体后移。 */
    fun insert(conversationId: String, position: Int, messageId: String, versionId: String) {
        store.insertIntoBranch(activeBranch(conversationId), position, messageId, versionId)
    }

    /** 新建用户消息实体+版本并插入指定位置。返回 (messageId, versionId)。 */
    fun insertUserMessage(
        conversationId: String,
        position: Int,
        content: String,
        speakerId: String? = null,
        branchId: String? = null, // W0-01：生成任务传启动时快照分支，防切换分支竞态
    ): Pair<String, String> {
        val mid = idGen()
        val vid = idGen()
        store.createMessage(MessageRow(mid, conversationId, speakerId, SpeakerType.USER))
        store.createVersion(MessageVersionRow(vid, mid, content, VersionSource.INSERT, null))
        store.insertIntoBranch(branchId ?: activeBranch(conversationId), position, mid, vid)
        return mid to vid
    }

    /**
     * 批次2「继续生成」：在指定位置插入一条 AI 消息（沿用目标消息的 speakerId，
     * source=AI_GENERATION）。position 取目标 position+1 即紧跟其后。
     */
    fun insertAgentMessage(
        conversationId: String,
        position: Int,
        content: String,
        speakerId: String? = null,
        metadataJson: String = "{}",
        branchId: String? = null, // W0-01：生成任务传启动时快照分支
        modelConfigId: String? = null, // 版本模型归属（AI 生成路径传入；静态开场白等无模型场景留空）
    ): Pair<String, String> {
        val mid = idGen()
        val vid = idGen()
        store.createMessage(MessageRow(mid, conversationId, speakerId, SpeakerType.AGENT))
        store.createVersion(MessageVersionRow(vid, mid, content, VersionSource.AI_GENERATION, null, modelConfigId = modelConfigId, metadataJson = metadataJson))
        store.insertIntoBranch(branchId ?: activeBranch(conversationId), position, mid, vid)
        return mid to vid
    }

    /** 新建消息并追加到分支末尾（「从此处继续」生成用户续写等场景）。 */
    fun appendMessage(
        conversationId: String,
        content: String,
        speakerType: SpeakerType,
        speakerId: String? = null,
        source: VersionSource = VersionSource.USER_INPUT,
        metadataJson: String = "{}",
        branchId: String? = null, // W0-01：生成任务传启动时快照分支（flushPartial/完成/异常保存全路径）
        modelConfigId: String? = null, // 版本模型归属（AI 生成路径传入 resolved.model；用户消息/静态插入留空）
        // 需要冻结新消息与版本身份时，在首次 INSERT 前生成，避免 REPLACE 或事后补写。
        versionMetadata: ((messageId: String, versionId: String) -> String)? = null,
    ): Pair<String, String> {
        val mid = idGen()
        val vid = idGen()
        val metadata = versionMetadata?.invoke(mid, vid) ?: metadataJson
        store.createMessage(MessageRow(mid, conversationId, speakerId, speakerType))
        store.createVersion(MessageVersionRow(vid, mid, content, source, null, modelConfigId = modelConfigId, metadataJson = metadata))
        store.appendToBranch(branchId ?: activeBranch(conversationId), mid, vid)
        return mid to vid
    }

    /** 孤儿消息修复报告。 */
    data class RepairReport(val fixed: Int, val byConversation: Map<String, Int>, val skipped: Int)

    /**
     * 孤儿消息修复（W0-09 后续，主代理自主决策 2026-12-28）：
     * 有版本但无分支行的消息（历史 REPLACE+CASCADE 缺陷遗留，根因已修）按版本时间序接回
     * 会话当前分支（无活跃分支回退主线）末尾。修复可逆：聊天中软删即撤销。
     * 会话已删/无版本者跳过并计入 skipped。
     */
    fun repairOrphanMessages(): RepairReport {
        val orphans = store.findOrphanMessages()
        if (orphans.isEmpty()) return RepairReport(0, emptyMap(), 0)
        var fixed = 0
        var skipped = 0
        val byConv = mutableMapOf<String, Int>()
        orphans.map { m -> m to (store.versionsOf(m.id).maxByOrNull { it.createdAt }?.createdAt ?: 0L) }
            .sortedBy { it.second }
            .forEach { (m, _) ->
                runCatching {
                    val conv = store.getConversation(m.conversationId)
                    val branchId = conv?.activeBranchId
                        ?: conv?.let { c -> store.branchesOf(c.id).firstOrNull { it.isMain }?.id }
                    val v = store.versionsOf(m.id).maxByOrNull { it.createdAt }
                    if (branchId == null || v == null) {
                        skipped++
                    } else {
                        store.appendToBranch(branchId, m.id, v.id)
                        fixed++
                        byConv[m.conversationId] = (byConv[m.conversationId] ?: 0) + 1
                    }
                }.onFailure { skipped++ }
            }
        return RepairReport(fixed, byConv, skipped)
    }

    /** 软删：仅标记，行保留，可撤销；不触碰其他消息。 */
    fun delete(conversationId: String, messageId: String) {
        store.softDeleteBranchMessage(activeBranch(conversationId), messageId)
    }

    /** 批次1复查 P3：按显式分支软删（VM 已记录分支用于撤销，避免二次解析活跃分支）。 */
    fun deleteInBranch(branchId: String, messageId: String) {
        store.softDeleteBranchMessage(branchId, messageId)
    }

    /**
     * 软删指定消息之后的所有消息（ChatGPT「编辑并重发」语义：
     * 从该消息重新生成，后续旧回复全部作废）。仅标记，行保留。
     */
    fun deleteAfter(conversationId: String, messageId: String) {
        val branchId = activeBranch(conversationId)
        val target = store.branchMessages(branchId).firstOrNull { it.messageId == messageId } ?: return
        store.branchMessages(branchId)
            .filter { it.position > target.position }
            .forEach { store.softDeleteBranchMessage(branchId, it.messageId) }
    }

    fun undoDelete(conversationId: String, messageId: String) {
        store.restoreBranchMessage(activeBranch(conversationId), messageId)
    }

    /** P1 修复：按显式分支恢复（删除后切换分支再撤销不会恢复到错误分支）。 */
    fun undoDeleteInBranch(branchId: String, messageId: String) {
        store.restoreBranchMessage(branchId, messageId)
    }

    /** 切换该消息在当前分支锁定的版本（历史版本全部保留）。 */
    fun switchVersion(conversationId: String, messageId: String, versionId: String) {
        store.pinVersion(activeBranch(conversationId), messageId, versionId)
    }

    private fun activeBranch(conversationId: String): String =
        store.getConversation(conversationId)?.activeBranchId
            ?: error("conversation has no active branch: $conversationId")
}
