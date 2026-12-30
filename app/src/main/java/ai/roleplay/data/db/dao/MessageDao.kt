package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ai.roleplay.data.db.entity.BranchEntity
import ai.roleplay.data.db.entity.BranchMessageEntity
import ai.roleplay.data.db.entity.ConversationEntity
import ai.roleplay.data.db.entity.MessageEntity
import ai.roleplay.data.db.entity.MessageVersionEntity

/**
 * 消息系统 DAO（同步方法；RoomMessageStore 保证在后台线程调用）。
 * 查询语义与 docs/schema.sql 一致。
 */
@Dao
interface MessageDao {

    // ---- conversations ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertConversation(entity: ConversationEntity)

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun getConversation(id: String): ConversationEntity?

    @Query("UPDATE conversations SET activeBranchId = :branchId, updatedAt = :now WHERE id = :id")
    fun setActiveBranch(id: String, branchId: String, now: Long)

    @Query("UPDATE conversations SET modelConfigId = :configId, updatedAt = :now WHERE id = :id")
    fun setModelConfig(id: String, configId: String?, now: Long)

    @Query("UPDATE conversations SET reasoningLevel = :level WHERE id = :id")
    fun setReasoningLevel(id: String, level: String?)

    @Query("UPDATE conversations SET temperature = :temperature WHERE id = :id")
    fun setTemperature(id: String, temperature: Double?)

    @Query("UPDATE conversations SET title = :title, titleAuto = 1, updatedAt = :now WHERE id = :id")
    fun setAutoTitle(id: String, title: String, now: Long)

    @Query("UPDATE conversations SET title = :title, titleAuto = 0, updatedAt = :now WHERE id = :id")
    fun renameConversation(id: String, title: String, now: Long)

    // P2-12：会话归档。
    @Query("UPDATE conversations SET archived = :archived, updatedAt = :now WHERE id = :id")
    fun setArchived(id: String, archived: Boolean, now: Long)

    // P1-6：会话级设置 JSON 更新（pinned/locked 等标志）
    @Query("UPDATE conversations SET settingsJson = :json, updatedAt = :now WHERE id = :id")
    fun updateSettingsJson(id: String, json: String, now: Long)

    // A1-P1-5：会话绑定角色（characterIdsJson 序列化）
    @Query("UPDATE conversations SET characterIdsJson = :json WHERE id = :id")
    fun setCharacterIdsJson(id: String, json: String)

    // 批次2：会话模式切换（普通/角色扮演/群聊/对抗）。
    @Query("UPDATE conversations SET mode = :mode, updatedAt = :now WHERE id = :id")
    fun setMode(id: String, mode: String, now: Long)

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun allConversations(): List<ConversationEntity>

    // ---- branches ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertBranch(entity: BranchEntity)

    @Query("SELECT * FROM branches WHERE id = :id")
    fun getBranch(id: String): BranchEntity?

    @Query("SELECT * FROM branches WHERE conversationId = :cid ORDER BY createdAt")
    fun branchesOf(cid: String): List<BranchEntity>

    @Query("UPDATE branches SET name = :name WHERE id = :id")
    fun renameBranch(id: String, name: String)

    @Query("DELETE FROM branches WHERE id = :id")
    fun deleteBranch(id: String)

    @Query("DELETE FROM branch_messages WHERE branchId = :bid")
    fun deleteBranchMessages(bid: String)

    // ---- messages ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertMessage(entity: MessageEntity)

    @Query("SELECT * FROM messages WHERE id = :id")
    fun getMessage(id: String): MessageEntity?

    // 孤儿消息（有消息无分支行）——数据管理页修复工具用
    @Query("SELECT * FROM messages WHERE id NOT IN (SELECT messageId FROM branch_messages)")
    fun orphanMessages(): List<MessageEntity>

    // A1-P1-1：分支级消息搜索（会话内查找；LIKE 通配符由调用方转义，ESCAPE '\'）
    @Query(
        """
        SELECT bm.messageId AS messageId, bm.position AS position, m.speakerType AS speakerType, mv.content AS content
        FROM branch_messages bm
        JOIN messages m ON m.id = bm.messageId
        JOIN message_versions mv ON mv.id = bm.versionId
        WHERE bm.branchId = :bid AND bm.deleted = 0 AND mv.content LIKE '%' || :q || '%' ESCAPE '\\'
        ORDER BY bm.position DESC
        LIMIT :limit
        """
    )
    fun searchMessageRows(bid: String, q: String, limit: Int): List<ai.roleplay.domain.repo.SearchHitRow>

    @Query("SELECT COUNT(*) FROM messages")
    fun messageCount(): Int

    @Query("SELECT COUNT(*) FROM conversations")
    fun conversationCount(): Int

    @Query("SELECT COUNT(*) FROM message_versions")
    fun versionCount(): Int

    @Query("DELETE FROM conversations WHERE id = :id")
    fun deleteConversation(id: String)

    // P2-12：会话级联删除辅助查询。
    @Query("SELECT id FROM messages WHERE conversationId = :cid")
    fun messageIdsOf(cid: String): List<String>

    @Query("DELETE FROM message_versions WHERE messageId IN (:ids)")
    fun deleteVersionsOf(ids: List<String>)

    @Query("DELETE FROM messages WHERE conversationId = :cid")
    fun deleteMessagesOf(cid: String)

    @Query("SELECT id FROM branches WHERE conversationId = :cid")
    fun branchIdsOf(cid: String): List<String>

    @Query("DELETE FROM branch_messages WHERE branchId IN (:ids)")
    fun deleteBranchMessagesOf(ids: List<String>)

    @Query("DELETE FROM branches WHERE conversationId = :cid")
    fun deleteBranchesOf(cid: String)

    @Query("SELECT * FROM messages")
    fun allMessages(): List<MessageEntity>

    @Query("SELECT * FROM message_versions")
    fun allVersions(): List<MessageVersionEntity>

    @Query("SELECT * FROM branches")
    fun allBranches(): List<BranchEntity>

    @Query("SELECT * FROM branch_messages")
    fun allBranchMessages(): List<BranchMessageEntity>

    // ---- message_versions ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertVersion(entity: MessageVersionEntity)

    // P0 修复（回复消失根因）：原地 UPDATE，禁用 REPLACE——
    // REPLACE 在 SQLite 中=先 DELETE 再 INSERT，而 branch_messages.versionId 对
    // message_versions.id 有 onDelete=CASCADE 外键，REPLACE 会触发级联删除分支行，
    // 导致「回复完毕后消息必定消失」（DB 实证：8/21 条 AGENT 消息成孤儿）。
    @Query("UPDATE message_versions SET content = :content, metadataJson = :metadataJson WHERE id = :id")
    fun updateVersionContent(id: String, content: String, metadataJson: String)

    @Query("SELECT * FROM message_versions WHERE id = :id")
    fun getVersion(id: String): MessageVersionEntity?

    @Query("SELECT * FROM message_versions WHERE messageId = :mid ORDER BY createdAt, rowid")
    fun versionsOf(mid: String): List<MessageVersionEntity>

    // ---- branch_messages ----
    @Query("SELECT COALESCE(MAX(position), 0) FROM branch_messages WHERE branchId = :bid")
    fun maxPosition(bid: String): Int

    @Insert
    fun insertBranchMessage(entity: BranchMessageEntity)

    @Query("SELECT * FROM branch_messages WHERE branchId = :bid AND deleted = 0 ORDER BY position")
    fun activeRows(bid: String): List<BranchMessageEntity>

    /** AR-21：同一消息可在其他分支仍可见；仅读 ID，不扫描/装载历史正文。 */
    @Query("""
        SELECT DISTINCT bm.messageId FROM branch_messages bm
        JOIN branches b ON b.id = bm.branchId
        WHERE b.conversationId = :cid AND bm.deleted = 0 AND bm.messageId IN (:ids)
    """)
    fun referencedMessageIds(cid: String, ids: List<String>): List<String>

    @Query("SELECT * FROM branch_messages WHERE branchId = :bid ORDER BY position")
    fun allRows(bid: String): List<BranchMessageEntity>

    // 批次1：分支消息 JOIN 投影——单查询取消息+版本+版本数，消除刷新/上下文构建的 N+1。
    data class BranchMessageFull(
        val position: Int,
        val messageId: String,
        val versionId: String,
        val speakerType: String?,
        val speakerId: String?,
        val content: String?,
        val metadataJson: String?,
        val createdAt: Long?,
        val versionCount: Int,
        val locked: Boolean,
    )

    @Query("""
        SELECT bm.position AS position, bm.messageId AS messageId, bm.versionId AS versionId,
               m.speakerType AS speakerType, m.speakerId AS speakerId,
               mv.content AS content, mv.metadataJson AS metadataJson, mv.createdAt AS createdAt,
               (SELECT COUNT(*) FROM message_versions vm2 WHERE vm2.messageId = bm.messageId) AS versionCount,
               bm.locked AS locked
        FROM branch_messages bm
        LEFT JOIN messages m ON m.id = bm.messageId
        LEFT JOIN message_versions mv ON mv.id = bm.versionId
        WHERE bm.branchId = :bid AND bm.deleted = 0
        ORDER BY bm.position
    """)
    fun branchMessagesFull(bid: String): List<BranchMessageFull>

    // T-PERF：分页——只取 position > from 的行（UI 渲染窗口，模型上下文不受影响）。
    @Query("""
        SELECT bm.position AS position, bm.messageId AS messageId, bm.versionId AS versionId,
               m.speakerType AS speakerType, m.speakerId AS speakerId,
               mv.content AS content, mv.metadataJson AS metadataJson, mv.createdAt AS createdAt,
               (SELECT COUNT(*) FROM message_versions vm2 WHERE vm2.messageId = bm.messageId) AS versionCount,
               bm.locked AS locked
        FROM branch_messages bm
        LEFT JOIN messages m ON m.id = bm.messageId
        LEFT JOIN message_versions mv ON mv.id = bm.versionId
        WHERE bm.branchId = :bid AND bm.deleted = 0 AND bm.position > :from
        ORDER BY bm.position
    """)
    fun branchMessagesFullFrom(bid: String, from: Int): List<BranchMessageFull>

    // T-LOCK：切换消息锁定状态。
    @Query("UPDATE branch_messages SET locked = :locked WHERE branchId = :bid AND messageId = :mid")
    fun setLocked(bid: String, mid: String, locked: Boolean)

    /** 插入前整体后移（含软删行，保持 position 连续语义）。 */
    @Query("UPDATE branch_messages SET position = position + 1 WHERE branchId = :bid AND position >= :pos")
    fun shiftPositions(bid: String, pos: Int)

    /** 编辑语义核心：仅改该分支中此消息锁定的版本指针。 */
    @Query("UPDATE branch_messages SET versionId = :vid WHERE branchId = :bid AND messageId = :mid")
    fun pinVersion(bid: String, mid: String, vid: String)

    @Query("UPDATE branch_messages SET deleted = 1 WHERE branchId = :bid AND messageId = :mid")
    fun softDelete(bid: String, mid: String)

    @Query("UPDATE branch_messages SET deleted = 0 WHERE branchId = :bid AND messageId = :mid")
    fun restore(bid: String, mid: String)
}
