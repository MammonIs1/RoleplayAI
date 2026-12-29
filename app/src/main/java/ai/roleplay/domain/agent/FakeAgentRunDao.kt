package ai.roleplay.domain.agent

import ai.roleplay.data.db.dao.AgentRunDao
import ai.roleplay.data.db.entity.AgentRunEntity
import ai.roleplay.data.db.entity.RunStepEntity

/**
 * W2：AgentRunDao 内存实现——镜像真实 SQL 语义（终态自动 finishedAt/COALESCE 保旧值/failStaleRuns 清扫），
 * 供 AgentRunUseCase 与后续 W2 编排测试（与 FakeProvider/InMemoryMessageStore 同先例：测试替身入主源）。
 */
class FakeAgentRunDao : AgentRunDao {

    val runs = LinkedHashMap<String, AgentRunEntity>()
    val steps = LinkedHashMap<String, RunStepEntity>()

    private val terminalStatuses = setOf("success", "failed", "cancelled", "timeout")

    // ---- agent_runs ----

    override fun upsert(entity: AgentRunEntity) {
        runs[entity.id] = entity
    }

    override fun getRun(id: String): AgentRunEntity? = runs[id]

    override fun forConversation(cid: String, limit: Int): List<AgentRunEntity> =
        runs.values.filter { it.conversationId == cid }.sortedByDescending { it.createdAt }.take(limit)

    override fun updateStatus(id: String, status: String, error: String?, now: Long) {
        val cur = runs[id] ?: return
        runs[id] = cur.copy(
            status = status,
            updatedAt = now,
            finishedAt = if (status in terminalStatuses) now else cur.finishedAt,
            error = error ?: cur.error, // COALESCE 语义
        )
    }

    override fun setLoopCount(id: String, loops: Int, now: Long) {
        runs[id]?.let { runs[id] = it.copy(loopCount = loops, updatedAt = now) }
    }

    // 镜像真实 SQL：UPDATE ... SET status='failed', error='进程中断（启动扫描标记）' WHERE status IN ('pending','running')
    override fun failStaleRuns(now: Long, before: Long) {
        // 镜像真实 SQL：pending/running 且 updatedAt < before（AR-3 时间边界）
        runs.values.filter { (it.status == "pending" || it.status == "running") && it.updatedAt < before }.forEach {
            runs[it.id] = it.copy(status = "failed", error = "进程中断（启动扫描标记）", updatedAt = now)
        }
    }

    // ---- AR-9/AR-10 生命周期契约镜像 ----
    override fun allRuns(): List<AgentRunEntity> = runs.values.toList()

    override fun allSteps(): List<RunStepEntity> = steps.values.toList()

    /** 镜像子查询语义：删该会话 runs 的步骤（须先于 deleteRunsOfConversation）。 */
    override fun deleteStepsOfConversation(cid: String) {
        val runIds = runs.values.filter { it.conversationId == cid }.map { it.id }.toSet()
        steps.entries.removeAll { it.value.runId in runIds }
    }

    override fun deleteRunsOfConversation(cid: String) {
        runs.entries.removeAll { it.value.conversationId == cid }
    }

    // ---- run_steps ----

    override fun upsertStep(entity: RunStepEntity) {
        steps[entity.id] = entity
    }

    override fun stepsOf(rid: String): List<RunStepEntity> =
        steps.values.filter { it.runId == rid }.sortedBy { it.createdAt }

    override fun getStep(id: String): RunStepEntity? = steps[id]

    override fun updateStepStatus(id: String, status: String, outputJson: String?, error: String?, now: Long) {
        val cur = steps[id] ?: return
        steps[id] = cur.copy(
            status = status,
            outputJson = outputJson ?: cur.outputJson, // COALESCE 语义
            error = error ?: cur.error,
            finishedAt = if (status in terminalStatuses) now else cur.finishedAt,
        )
    }
}