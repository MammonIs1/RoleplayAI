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

    // AR-6 修复：会话作用域+确定性排序（最早登记优先）——refName 跨 run 同构再生，无作用域=跨会话误绑定
    @Query("SELECT * FROM bindings WHERE refName = :refName AND ((:cid IS NULL AND conversationId IS NULL) OR conversationId = :cid) ORDER BY createdAt ASC LIMIT 1")
    fun getBinding(refName: String, cid: String?): BindingEntity?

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
