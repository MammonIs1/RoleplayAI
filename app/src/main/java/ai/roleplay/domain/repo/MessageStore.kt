package ai.roleplay.domain.repo

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource

/**
 * 消息存储契约（见 docs/message-system.md、docs/schema.sql）。
 * 实现：InMemoryMessageStore（单测/开发）、RoomMessageStore（P0-2 数据层）。
 *
 * 核心不变量由实现方保证：
 * - 内容只存在于版本（MessageVersionRow）；
 * - branch_messages 锁定 (message_id, version_id)；
 * - 删除为软删（deleted 标记），支持撤销。
 */
/** 消息级搜索命中行（A1-P1-1 会话内搜索，全分支）。 */
data class SearchHitRow(
    val messageId: String,
    val position: Int,
    val speakerType: String?,
    val content: String,
)

interface MessageStore {
    // ---- 会话 ----
    fun createConversation(row: ConversationRow)
    fun getConversation(id: String): ConversationRow?
    fun setActiveBranch(conversationId: String, branchId: String)
    /** 会话级模型配置（P0-3 模型路由入口）。 */
    fun setModelConfig(conversationId: String, modelConfigId: String?)
    /** 会话级思考档位（null=模型默认）。 */
    fun setReasoningLevel(conversationId: String, level: String?)
    /** 批次2：会话模式切换。 */
    fun setMode(conversationId: String, mode: ConversationMode)
    /** 会话级温度覆盖（null=模型/供应商默认）。 */
    fun setTemperatureOverride(conversationId: String, temperature: Double?)
    /** 自动生成标题（titleAuto=1，只发生一次）。 */
    fun setAutoTitle(conversationId: String, title: String)
    /** 用户重命名（titleAuto=0，之后永不自动更新）。 */
    fun renameConversation(conversationId: String, title: String)
    /** P2-12：归档/取消归档。 */
    fun setArchived(conversationId: String, archived: Boolean)

    /** P1-6：会话级设置标志（settingsJson 键）——pinned/locked 等；默认 false。 */
    fun getConversationFlag(conversationId: String, key: String): Boolean

    fun setConversationFlag(conversationId: String, key: String, value: Boolean)

    /** AR-27b：会话级 Agent 绑定（settingsJson.agentId，零迁移；specs/07 §3.2）——null=未绑定（普通生成）。 */
    fun getConversationAgentId(conversationId: String): String?

    fun setConversationAgentId(conversationId: String, agentId: String?)

    /** A1-P1-5：会话绑定角色（覆盖 characterIdsJson；空列表=解绑）。 */
    fun setCharacterIds(conversationId: String, characterIds: List<String>)
    /**
     * P2-12：级联删除会话——消息版本、分支排列、统计一并清理。
     * 实现方须保证原子性（Room 实现应在事务内执行）。
     */
    fun deleteConversationCascade(conversationId: String)
    /** 全部会话。实现方可自行排序（Room 按更新时间降序），展示顺序由 UI 决定。 */
    fun allConversations(): List<ConversationRow>

    // ---- 分支 ----
    fun createBranch(row: BranchRow)
    fun getBranch(id: String): BranchRow?
    fun branchesOf(conversationId: String): List<BranchRow>
    fun renameBranch(branchId: String, name: String)
    /** 删除分支及其 branch_messages 排列（消息实体与版本保留，其它分支不受影响）。 */
    fun deleteBranch(branchId: String)

    // ---- 消息实体（不含内容） ----
    fun createMessage(row: MessageRow)
    fun getMessage(id: String): MessageRow?

    // ---- 消息版本（内容唯一来源） ----
    fun createVersion(row: MessageVersionRow)
    fun getVersion(id: String): MessageVersionRow?
    fun versionsOf(messageId: String): List<MessageVersionRow>
    /** 原地更新版本内容与元数据（流式生成期间增量持久化用；不产生新版本）。 */
    fun updateVersionContent(versionId: String, content: String, metadataJson: String = "{}")

    // ---- 分支有效历史 ----
    /** 追加到分支末尾，返回新 position。 */
    /** 孤儿消息：有消息/版本行但无任何分支行（历史 REPLACE+CASCADE 缺陷遗留，W0-09 已修根因）。 */
    fun findOrphanMessages(): List<MessageRow>

    /** A1-P1-1：分支级消息搜索（LIKE 全文；调用方负责转义通配符）。 */
    fun searchMessages(branchId: String, query: String, limit: Int = 200): List<SearchHitRow>

    fun appendToBranch(branchId: String, messageId: String, versionId: String): Int
    /** 在指定 position 插入（原位置及之后整体后移）。 */
    fun insertIntoBranch(branchId: String, position: Int, messageId: String, versionId: String)
    fun branchMessages(branchId: String, includeDeleted: Boolean = false): List<BranchMessageRow>
    /** 批次1：单查询取分支消息（含版本内容/消息信息/版本数），消除 N+1。孤儿行字段为 null，调用方自行兜底。 */
    fun branchMessagesWithContent(branchId: String, fromPosition: Int = 0): List<BranchMessageFullRow>

    /** T-PERF：分支最大 position（分页地板计算）。 */
    fun maxPosition(branchId: String): Int
    /** 编辑语义核心：仅改该分支中此消息锁定的版本指针。 */
    fun pinVersion(branchId: String, messageId: String, versionId: String)
    fun softDeleteBranchMessage(branchId: String, messageId: String)
    /** T-LOCK：切换锁定。 */
    fun toggleLocked(branchId: String, messageId: String)
    fun restoreBranchMessage(branchId: String, messageId: String)
}

data class ConversationRow(
    val id: String,
    val title: String,
    val mode: ConversationMode,
    val activeBranchId: String?,
    val archived: Boolean = false,
    val modelConfigId: String? = null,
    val reasoningLevel: String? = null,
    val temperature: Double? = null,
    val titleAuto: Boolean = false,
    val characterIdsJson: String = "[]",
    val orchestratorPolicy: String = "fixed",
    val promptPresetId: String? = null,
    /** T-CONFARCH/P1-6：会话级设置 JSON（pinned/locked/工具开关等；默认 {}）。 */
    val settingsJson: String = "{}",
    val updatedAt: Long = 0,
)

data class BranchRow(
    val id: String,
    val conversationId: String,
    val name: String,
    val parentBranchId: String?,
    val forkMessageId: String?,
    val isMain: Boolean,
)

data class MessageRow(
    val id: String,
    val conversationId: String,
    val speakerId: String?,
    val speakerType: SpeakerType,
)

data class MessageVersionRow(
    val id: String,
    val messageId: String,
    val content: String,
    val source: VersionSource,
    val parentVersionId: String?,
    val modelConfigId: String? = null,
    val metadataJson: String = "{}",
    val createdAt: Long = 0,
)

data class BranchMessageRow(
    val position: Int,
    val messageId: String,
    val versionId: String,
    val deleted: Boolean = false,
    /** T-LOCK：锁定关键剧情。 */
    val locked: Boolean = false,
)

/** branchMessagesWithContent 的返回行（JOIN 投影；孤儿行 content/speakerType 等为 null）。 */
data class BranchMessageFullRow(
    val position: Int,
    val messageId: String,
    val versionId: String,
    val speakerType: String?,
    val speakerId: String?,
    val content: String?,
    val metadataJson: String?,
    val createdAt: Long?,
    val versionCount: Int,
    val locked: Boolean = false,
)
