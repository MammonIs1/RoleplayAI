package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.CitationEntity

/**
 * N-3b-1 · 引用/绑定登记数据访问（citations + bindings 同 DAO——同属登记侧基础设施，specs/04 D-N3b-2）。
 * REPLACE upsert 安全性：两表均无 CASCADE 外键子表（D7 红线不适用——新表无子表级联风险）。
 */
@Dao
interface RegistryDao {

    // ---- citations ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertCitation(entity: CitationEntity)

    @Query("SELECT * FROM citations WHERE id = :id")
    fun getCitation(id: String): CitationEntity?

    @Query("SELECT * FROM citations WHERE conversationId = :cid ORDER BY createdAt DESC LIMIT :limit")
    fun citationsOfConversation(cid: String, limit: Int = 50): List<CitationEntity>

    // AR-2 残余：分页/首页补齐——按 id 集合定点补拉；GPT-6.3 Astra③：会话限定（与预载口径一致）
    @Query("SELECT * FROM citations WHERE id IN (:ids) AND conversationId = :cid")
    fun citationsByIds(ids: List<String>, cid: String): List<CitationEntity>

    @Query("SELECT * FROM citations WHERE runId = :runId ORDER BY createdAt ASC")
    fun citationsOfRun(runId: String): List<CitationEntity>

    // ---- bindings ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertBinding(entity: BindingEntity)

    // AR-6：只供 VersionBindings 在同一事务中读；不加载消息/工具正文、提示或未核准的 payload。
    data class BindingOwner(val speakerType: String, val speakerId: String?, val metadataJson: String)

    @Query("""
        SELECT m.speakerType, m.speakerId, v.metadataJson
        FROM messages m JOIN message_versions v ON v.messageId = m.id
        WHERE m.conversationId = :cid AND m.id = :mid AND v.id = :vid
          AND v.source = 'AI_GENERATION' AND v.parentVersionId IS NULL
          AND length(CAST(v.metadataJson AS BLOB)) <= 16384
    """)
    fun bindingOwner(cid: String, mid: String, vid: String): BindingOwner?

    @Query("""
        SELECT EXISTS(SELECT 1 FROM agent_runs WHERE id = :runId AND conversationId = :cid
            AND agentId = :agentId AND status = 'success' AND loopCount = :loops AND loopCount <= maxLoops)
    """)
    fun matchesBindingRun(cid: String, runId: String, agentId: String, loops: Int): Boolean

    // 只需区分 0、1、≥2；必须先查重，再核步骤，不能用 stepId 静默消掉冲突记录。
    @Query("SELECT id FROM bindings WHERE conversationId = :cid AND runId = :runId AND refName = :refName LIMIT 2")
    fun bindingCandidateIds(cid: String, runId: String, refName: String): List<String>

    // 无匹配行和已匹配但过大分开；不能先把大字段放进 CursorWindow 才在 Kotlin 判限。
    class BindingPayload(val payloadJson: String?)

    @Query("""
        SELECT CASE WHEN length(CAST(b.payloadJson AS BLOB)) <= :maxBytes THEN b.payloadJson END AS payloadJson
        FROM bindings b JOIN run_steps s ON s.id = b.stepId AND s.runId = b.runId
        WHERE b.id = :id AND b.conversationId = :cid AND b.runId = :runId AND b.stepId = :stepId
          AND b.refName = :refName AND b.toolKind = :toolKind AND s.kind = 'tool_call' AND s.status = 'success'
    """)
    fun bindingPayload(
        id: String, cid: String, runId: String, stepId: String, refName: String, toolKind: String, maxBytes: Int,
    ): BindingPayload?

    @Query("SELECT * FROM bindings WHERE runId = :runId ORDER BY createdAt ASC")
    fun bindingsOfRun(runId: String): List<BindingEntity>

    // ---- AR-9/AR-10 生命周期契约：全量备份导出 + 会话作用域删除（无 FK 级联，删除会话须显式清理） ----

    @Query("SELECT * FROM citations")
    fun allCitations(): List<CitationEntity>

    @Query("SELECT * FROM bindings")
    fun allBindings(): List<BindingEntity>

    @Query("DELETE FROM citations WHERE conversationId = :cid")
    fun deleteCitationsOfConversation(cid: String)

    @Query("DELETE FROM bindings WHERE conversationId = :cid")
    fun deleteBindingsOfConversation(cid: String)
}
