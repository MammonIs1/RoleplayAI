package ai.roleplay.data.db

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.data.db.dao.MessageDao
import ai.roleplay.data.db.entity.BranchEntity
import ai.roleplay.data.db.entity.BranchMessageEntity
import ai.roleplay.data.db.entity.ConversationEntity
import ai.roleplay.data.db.entity.MessageEntity
import ai.roleplay.data.db.entity.MessageVersionEntity
import ai.roleplay.domain.repo.BranchMessageRow
import ai.roleplay.domain.repo.BranchMessageFullRow
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.repo.MessageVersionRow

/**
 * MessageStore 的 Room 实现，契约与 InMemoryMessageStore（已通过 T1–T10）完全一致。
 *
 * 同步实现：必须在后台线程（Dispatchers.IO）调用，由 UI/ViewModel 层保证。
 * 枚举以 name 字符串存库，映射在本类完成——domain 层保持零 Android 依赖。
 */
class RoomMessageStore(
    private val dao: MessageDao,
    private val db: AppDatabase, // AR-9/10：AppDatabase 类型——生命周期契约需 registry/agentRun/tool DAO（同包免导入）
    private val statsDao: ai.roleplay.data.db.dao.StatsDao,
    private val promptDao: ai.roleplay.data.db.dao.PromptDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : MessageStore {

    // ---- 会话 ----
    override fun createConversation(row: ConversationRow) {
        val now = clock()
        dao.upsertConversation(
            ConversationEntity(
                row.id, row.title, row.mode.name, row.activeBranchId,
                row.modelConfigId, row.reasoningLevel, row.temperature, row.titleAuto,
                row.characterIdsJson, row.orchestratorPolicy, row.promptPresetId,
                row.archived, "{}", now, now,
            )
        )
    }

    override fun getConversation(id: String): ConversationRow? =
        dao.getConversation(id)?.let {
            ConversationRow(
                it.id, it.title, ConversationMode.valueOf(it.mode),
                it.activeBranchId, it.archived, it.modelConfigId, it.reasoningLevel,
                it.temperature, it.titleAuto, it.characterIdsJson, it.orchestratorPolicy, it.promptPresetId, it.settingsJson,
                it.updatedAt,
            )
        }

    override fun allConversations(): List<ConversationRow> =
        dao.allConversations().map {
            ConversationRow(
                it.id, it.title, ConversationMode.valueOf(it.mode),
                it.activeBranchId, it.archived, it.modelConfigId, it.reasoningLevel, it.temperature, it.titleAuto,
                it.characterIdsJson, it.orchestratorPolicy, it.promptPresetId, it.settingsJson,
                it.updatedAt,
            )
        }

    override fun setActiveBranch(conversationId: String, branchId: String) {
        dao.setActiveBranch(conversationId, branchId, clock())
    }

    override fun setModelConfig(conversationId: String, modelConfigId: String?) {
        dao.setModelConfig(conversationId, modelConfigId, clock())
    }

    override fun setReasoningLevel(conversationId: String, level: String?) {
        dao.setReasoningLevel(conversationId, level)
    }

    override fun setMode(conversationId: String, mode: ConversationMode) {
        dao.setMode(conversationId, mode.name, clock())
    }

    override fun setTemperatureOverride(conversationId: String, temperature: Double?) {
        dao.setTemperature(conversationId, temperature)
    }

    override fun setAutoTitle(conversationId: String, title: String) {
        dao.setAutoTitle(conversationId, title, clock())
    }

    override fun renameConversation(conversationId: String, title: String) {
        dao.renameConversation(conversationId, title, clock())
    }

    override fun setArchived(conversationId: String, archived: Boolean) {
        dao.setArchived(conversationId, archived, clock())
    }

    // ---- P1-6：会话级设置标志（settingsJson 合并写，不动其他键）----
    override fun getConversationFlag(conversationId: String, key: String): Boolean {
        val c = dao.getConversation(conversationId) ?: return false
        return runCatching { org.json.JSONObject(c.settingsJson).optBoolean(key, false) }.getOrDefault(false)
    }

    override fun setConversationFlag(conversationId: String, key: String, value: Boolean) {
        val c = dao.getConversation(conversationId) ?: return
        val obj = runCatching { org.json.JSONObject(c.settingsJson) }.getOrDefault(org.json.JSONObject())
        obj.put(key, value)
        dao.updateSettingsJson(conversationId, obj.toString(), clock())
    }

    // ---- AR-27b：会话级 Agent 绑定（settingsJson 合并写，零迁移；specs/07 §3.2）----
    override fun getConversationAgentId(conversationId: String): String? {
        val c = dao.getConversation(conversationId) ?: return null
        return runCatching {
            val v = org.json.JSONObject(c.settingsJson).opt("agentId")
            if (v == null || v == org.json.JSONObject.NULL || (v is String && v.isEmpty())) null else v.toString()
        }.getOrNull()
    }

    override fun setConversationAgentId(conversationId: String, agentId: String?) {
        val c = dao.getConversation(conversationId) ?: return
        val obj = runCatching { org.json.JSONObject(c.settingsJson) }.getOrDefault(org.json.JSONObject())
        if (agentId == null) obj.remove("agentId") else obj.put("agentId", agentId)
        dao.updateSettingsJson(conversationId, obj.toString(), clock())
    }

    override fun setCharacterIds(conversationId: String, characterIds: List<String>) {
        dao.setCharacterIdsJson(conversationId, org.json.JSONArray(characterIds).toString())
    }

    // P2-12：级联删除在单一事务内完成，避免半删状态。
    override fun deleteConversationCascade(conversationId: String) {
        // 调用方保证在 Dispatchers.IO（阻塞式事务可接受）。
        db.runInTransaction {
            val msgIds = dao.messageIdsOf(conversationId)
            if (msgIds.isNotEmpty()) dao.deleteVersionsOf(msgIds)
            dao.deleteMessagesOf(conversationId)
            val brIds = dao.branchIdsOf(conversationId)
            if (brIds.isNotEmpty()) dao.deleteBranchMessagesOf(brIds)
            dao.deleteBranchesOf(conversationId)
            dao.deleteConversation(conversationId)
            statsDao.deleteOf(conversationId)
            promptDao.deleteBuildsOf(conversationId) // E-08 修复：同事务清理 prompt_builds
            // AR-10 生命周期契约：新表无 FK 级联——删除会话须显式清理（否则遗留孤儿登记/运行快照，Astra P1-F）：
            // v10 tool_runs / v13 agent_runs+run_steps（子查询先删步骤）/ v14 citations+bindings
            db.toolDao().deleteRunsOfConversation(conversationId)
            db.agentRunDao().deleteStepsOfConversation(conversationId)
            db.agentRunDao().deleteRunsOfConversation(conversationId)
            db.registryDao().deleteCitationsOfConversation(conversationId)
            db.registryDao().deleteBindingsOfConversation(conversationId)
        }
    }

    // ---- 分支 ----
    override fun createBranch(row: BranchRow) {
        dao.upsertBranch(
            BranchEntity(row.id, row.conversationId, row.name, row.parentBranchId, row.forkMessageId, null, row.isMain, clock())
        )
    }

    override fun getBranch(id: String): BranchRow? = dao.getBranch(id)?.toRow()

    override fun branchesOf(conversationId: String): List<BranchRow> =
        dao.branchesOf(conversationId).map { it.toRow() }

    override fun renameBranch(branchId: String, name: String) {
        dao.renameBranch(branchId, name)
    }

    override fun deleteBranch(branchId: String) {
        dao.deleteBranchMessages(branchId)
        dao.deleteBranch(branchId)
    }

    // ---- 消息实体 ----
    override fun createMessage(row: MessageRow) {
        dao.upsertMessage(MessageEntity(row.id, row.conversationId, row.speakerId, row.speakerType.name, clock()))
    }

    override fun getMessage(id: String): MessageRow? =
        dao.getMessage(id)?.let { MessageRow(it.id, it.conversationId, it.speakerId, SpeakerType.valueOf(it.speakerType)) }

    // ---- 版本 ----
    override fun createVersion(row: MessageVersionRow) {
        dao.upsertVersion(
            MessageVersionEntity(
                row.id, row.messageId, row.content, "text", row.metadataJson,
                row.source.name, row.parentVersionId, row.modelConfigId, null, clock(),
            )
        )
    }

    override fun getVersion(id: String): MessageVersionRow? = dao.getVersion(id)?.toRow()

    override fun updateVersionContent(versionId: String, content: String, metadataJson: String) {
        // P0 修复：纯 UPDATE（原 REPLACE 会触发 branch_messages 的 CASCADE 外键删除分支行）
        dao.updateVersionContent(versionId, content, metadataJson)
    }

    override fun versionsOf(messageId: String): List<MessageVersionRow> =
        dao.versionsOf(messageId).map { it.toRow() }

    // ---- 分支有效历史 ----
    override fun searchMessages(branchId: String, query: String, limit: Int): List<ai.roleplay.domain.repo.SearchHitRow> {
        // LIKE 通配符转义（用户输入 % _ \ 不作为模式）
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return dao.searchMessageRows(branchId, escaped, limit)
    }

    override fun findOrphanMessages(): List<MessageRow> = dao.orphanMessages().map {
        MessageRow(
            id = it.id, conversationId = it.conversationId, speakerId = it.speakerId,
            speakerType = runCatching { SpeakerType.valueOf(it.speakerType) }.getOrDefault(SpeakerType.USER),
        )
    }

    override fun appendToBranch(branchId: String, messageId: String, versionId: String): Int {
        val pos = dao.maxPosition(branchId) + 1
        dao.insertBranchMessage(BranchMessageEntity(branchId, pos, messageId, versionId, false, clock()))
        return pos
    }

    override fun insertIntoBranch(branchId: String, position: Int, messageId: String, versionId: String) {
        dao.shiftPositions(branchId, position)
        dao.insertBranchMessage(BranchMessageEntity(branchId, position, messageId, versionId, false, clock()))
    }

    override fun branchMessages(branchId: String, includeDeleted: Boolean): List<BranchMessageRow> =
        (if (includeDeleted) dao.allRows(branchId) else dao.activeRows(branchId))
            .map { BranchMessageRow(it.position, it.messageId, it.versionId, it.deleted, it.locked) }

    // 批次1：单 JOIN 查询（替代逐消息 3 查询 + 版本数计数）。
    override fun maxPosition(branchId: String): Int = dao.maxPosition(branchId)

    override fun branchMessagesWithContent(branchId: String, fromPosition: Int): List<BranchMessageFullRow> =
        (if (fromPosition > 0) dao.branchMessagesFullFrom(branchId, fromPosition) else dao.branchMessagesFull(branchId)).map {
            BranchMessageFullRow(it.position, it.messageId, it.versionId, it.speakerType, it.speakerId, it.content, it.metadataJson, it.createdAt, it.versionCount, it.locked)
        }

    override fun pinVersion(branchId: String, messageId: String, versionId: String) {
        dao.pinVersion(branchId, messageId, versionId)
    }

    override fun softDeleteBranchMessage(branchId: String, messageId: String) {
        dao.softDelete(branchId, messageId)
    }

    override fun toggleLocked(branchId: String, messageId: String) {
        val rows = dao.activeRows(branchId).firstOrNull { it.messageId == messageId } ?: return
        dao.setLocked(branchId, messageId, !rows.locked)
    }

    override fun restoreBranchMessage(branchId: String, messageId: String) {
        dao.restore(branchId, messageId)
    }

    // ---- 映射 ----
    private fun BranchEntity.toRow() =
        BranchRow(id, conversationId, name, parentBranchId, forkMessageId, isMain)

    private fun MessageVersionEntity.toRow() =
        MessageVersionRow(
            id, messageId, content, VersionSource.valueOf(source), parentVersionId,
            modelConfigId, metadataJson, createdAt,
        )
}
