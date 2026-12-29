package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import ai.roleplay.data.db.entity.AppDefaultsEntity
import ai.roleplay.data.db.entity.ToolRunEntity
import ai.roleplay.data.db.entity.ToolServiceEntity

/** 工具生态 DAO（T-CONFARCH v10）。 */
@Dao
interface ToolDao {

    // ---- tool_services ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: ToolServiceEntity)

    @Update
    fun update(entity: ToolServiceEntity)

    @Query("SELECT * FROM tool_services WHERE id = :id")
    fun getService(id: String): ToolServiceEntity?

    @Query("SELECT * FROM tool_services WHERE kind = :kind ORDER BY sortOrder, createdAt")
    fun byKind(kind: String): List<ToolServiceEntity>

    @Query("SELECT * FROM tool_services ORDER BY kind, sortOrder, createdAt")
    fun all(): List<ToolServiceEntity>

    @Query("DELETE FROM tool_services WHERE id = :id")
    fun delete(id: String)

    // ---- tool_runs ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: ToolRunEntity)

    @Query("SELECT * FROM tool_runs WHERE id = :id")
    fun getRun(id: String): ToolRunEntity?

    @Query("SELECT * FROM tool_runs WHERE conversationId = :cid ORDER BY createdAt DESC LIMIT :limit")
    fun forConversation(cid: String, limit: Int = 50): List<ToolRunEntity>
    // W0-10：启动扫描——进程死亡遗留的 pending/running 标记为 failed（不伪装完成）
    // AR-3 加固（Astra 裁决）：时间边界——仅清扫进程启动前创建的 run（tool_runs 无 updatedAt 列，用 createdAt）；
    // 默认 MAX_VALUE=旧语义（测试镜像）；AppContainer 传进程启动时刻 → 新起 run 不与清扫竞态
    @Query("UPDATE tool_runs SET status = 'failed', error = '进程中断（启动扫描标记）' WHERE status IN ('pending', 'running') AND createdAt < :before")
    fun failStaleRuns(before: Long = Long.MAX_VALUE)

    @Query("SELECT * FROM tool_runs ORDER BY createdAt DESC LIMIT :limit")
    fun recent(limit: Int = 100): List<ToolRunEntity>

    @Query("DELETE FROM tool_runs WHERE createdAt < :before")
    fun deleteOlderThan(before: Long): Int

    // ---- AR-9/AR-10 生命周期契约：全量备份导出 + 会话作用域删除（无 FK 级联，删除会话须显式清理） ----

    @Query("SELECT * FROM tool_runs")
    fun allRuns(): List<ToolRunEntity>

    @Query("DELETE FROM tool_runs WHERE conversationId = :cid")
    fun deleteRunsOfConversation(cid: String)

    // ---- app_defaults ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertDefaults(entity: AppDefaultsEntity)

    @Query("SELECT * FROM app_defaults WHERE id = 'default'")
    fun getDefaults(): AppDefaultsEntity?
}