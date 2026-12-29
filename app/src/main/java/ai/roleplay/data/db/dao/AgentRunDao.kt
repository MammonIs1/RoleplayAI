package ai.roleplay.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ai.roleplay.data.db.entity.AgentRunEntity
import ai.roleplay.data.db.entity.RunStepEntity

/**
 * A-3：Agent 运行数据访问（runs + steps 同 DAO——steps 恒按 run 查询）。
 * 状态字符串 = RunStatus 小写（与 tool_runs 对齐，见 specs/02 设计文档 D-R1）。
 */
@Dao
interface AgentRunDao {

    // ---- agent_runs ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: AgentRunEntity)

    @Query("SELECT * FROM agent_runs WHERE id = :id")
    fun getRun(id: String): AgentRunEntity?

    @Query("SELECT * FROM agent_runs WHERE conversationId = :cid ORDER BY createdAt DESC LIMIT :limit")
    fun forConversation(cid: String, limit: Int = 20): List<AgentRunEntity>

    /** 状态推进；终态自动落 finishedAt；error 用 COALESCE 保留旧值语义（传 null 不清除）。 */
    @Query(
        """
        UPDATE agent_runs
        SET status = :status,
            updatedAt = :now,
            finishedAt = CASE WHEN :status IN ('success','failed','cancelled','timeout') THEN :now ELSE finishedAt END,
            error = COALESCE(:error, error)
        WHERE id = :id
        """
    )
    fun updateStatus(id: String, status: String, error: String? = null, now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_runs SET loopCount = :loops, updatedAt = :now WHERE id = :id")
    fun setLoopCount(id: String, loops: Int, now: Long = System.currentTimeMillis())

    /** A-3 启动清扫：进程死亡遗留 pending/running → failed+中断标记（与 tool_runs failStaleRuns 同语义，D-R1）。
     * AR-3 加固：before=时间边界（仅清扫进程启动前更新的 run——新起 run 不与清扫竞态；默认 MAX_VALUE=旧语义）。 */
    @Query(
        """
        UPDATE agent_runs
        SET status = 'failed', error = '进程中断（启动扫描标记）', updatedAt = :now
        WHERE status IN ('pending','running') AND updatedAt < :before
        """
    )
    fun failStaleRuns(now: Long = System.currentTimeMillis(), before: Long = Long.MAX_VALUE)

    // ---- run_steps ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertStep(entity: RunStepEntity)

    @Query("SELECT * FROM run_steps WHERE runId = :rid ORDER BY createdAt ASC")
    fun stepsOf(rid: String): List<RunStepEntity>

    @Query("SELECT * FROM run_steps WHERE id = :id")
    fun getStep(id: String): RunStepEntity?

    @Query(
        """
        UPDATE run_steps
        SET status = :status,
            outputJson = COALESCE(:outputJson, outputJson),
            error = COALESCE(:error, error),
            finishedAt = CASE WHEN :status IN ('success','failed','cancelled','timeout') THEN :now ELSE finishedAt END
        WHERE id = :id
        """
    )
    fun updateStepStatus(
        id: String,
        status: String,
        outputJson: String? = null,
        error: String? = null,
        now: Long = System.currentTimeMillis(),
    )

    // ---- AR-9/AR-10 生命周期契约：全量备份导出 + 会话作用域删除（无 FK 级联，删除会话须显式清理） ----

    @Query("SELECT * FROM agent_runs")
    fun allRuns(): List<AgentRunEntity>

    @Query("SELECT * FROM run_steps")
    fun allSteps(): List<RunStepEntity>

    /** 删除会话的 run 步骤（子查询：runId ∈ 该会话的 runs——须先于 deleteRunsOfConversation 执行）。 */
    @Query("DELETE FROM run_steps WHERE runId IN (SELECT id FROM agent_runs WHERE conversationId = :cid)")
    fun deleteStepsOfConversation(cid: String)

    @Query("DELETE FROM agent_runs WHERE conversationId = :cid")
    fun deleteRunsOfConversation(cid: String)
}