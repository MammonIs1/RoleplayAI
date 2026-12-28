package ai.roleplay.domain.agent

import ai.roleplay.data.db.dao.AgentRunDao
import ai.roleplay.data.db.entity.AgentRunEntity
import ai.roleplay.data.db.entity.RunStepEntity
import ai.roleplay.domain.runtime.RunStateMachine
import ai.roleplay.domain.runtime.RunStatus
import java.util.UUID

/**
 * W2 核心：AgentRun 执行 use case——状态机驱动 + 循环上限 + 步骤记录 + 中断恢复原语。
 *
 * 设计（specs/02 + MASTER_TASKS §D-A-3）：
 * - 状态转移全走 [RunStateMachine.requireTransition]（非法转移抛，防状态漂移）；
 * - 循环上限 maxLoops（默认 8，钳制 1..64）防失控；
 * - 步骤（model_call|tool_call|approval|custom）= 审计与断点恢复粒度（checkpointer 思想）；
 * - 中断恢复（D-R1）：启动扫描（AppContainer 已接线 failStaleRuns）把 pending/running 标
 *   failed+「进程中断」；[findInterruptedRuns] 找出、[resumePoint] 定位最后未完成步骤，调用方据此续跑。
 *
 * 依赖倒置：DAO 注入（[FakeAgentRunDao] 测试）；clock/idGen 可注入。
 * 上层编排循环（provider 流式 + 工具循环 + 落库）由 W2 UI 层组合——本 use case 只管状态/步骤/循环/恢复。
 */
class AgentRunUseCase(
    private val runDao: AgentRunDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGen: () -> String = { UUID.randomUUID().toString() },
) {
    /** 启动一个 run（PENDING 落库；maxLoops 钳制 1..64）。 */
    fun startRun(
        conversationId: String?,
        agentId: String?,
        inputJson: String = "{}",
        maxLoops: Int = 8,
    ): AgentRunEntity {
        val now = clock()
        val run = AgentRunEntity(
            id = idGen(), conversationId = conversationId, agentId = agentId,
            status = RunStateMachine.toDb(RunStatus.PENDING),
            inputJson = inputJson, loopCount = 0, maxLoops = maxLoops.coerceIn(1, 64),
            createdAt = now, updatedAt = now,
        )
        runDao.upsert(run)
        return run
    }

    /** 状态推进（状态机校验；非法转移抛 IllegalStateException；run 不存在抛）。 */
    fun transition(runId: String, to: RunStatus, error: String? = null) {
        val run = runDao.getRun(runId) ?: error("run 不存在: $runId")
        val from = RunStateMachine.fromDb(run.status)
        RunStateMachine.requireTransition(from, to)
        runDao.updateStatus(runId, RunStateMachine.toDb(to), error = error, now = clock())
    }

    /** 创建步骤（RUNNING + startedAt 同步记录）。 */
    fun beginStep(runId: String, kind: String, inputJson: String = "{}"): RunStepEntity {
        val now = clock()
        val step = RunStepEntity(
            id = idGen(), runId = runId, kind = kind,
            status = RunStateMachine.toDb(RunStatus.RUNNING),
            inputJson = inputJson, startedAt = now, createdAt = now,
        )
        runDao.upsertStep(step)
        return step
    }

    /** 步骤定格（终态落 finishedAt；非终态保持可续）。 */
    fun finishStep(stepId: String, status: RunStatus, outputJson: String? = null, error: String? = null) {
        runDao.updateStepStatus(
            stepId, RunStateMachine.toDb(status),
            outputJson = outputJson, error = error, now = clock(),
        )
    }

    /** 读取 run 现值（编排循环 canLoop 闸门用）。 */
    fun getRun(runId: String): AgentRunEntity? = runDao.getRun(runId)

    /** 循环是否可继续（loopCount < maxLoops）。 */
    fun canLoop(run: AgentRunEntity): Boolean = run.loopCount < run.maxLoops

    /** 循环计数 +1。 */
    fun incrementLoop(runId: String) {
        val run = runDao.getRun(runId) ?: return
        runDao.setLoopCount(runId, run.loopCount + 1, clock())
    }

    /** 中断的 run（failed+「进程中断」标记——D-R1）；调用方决定是否续跑。会话维度（W2 主场景）。 */
    fun findInterruptedRuns(conversationId: String): List<AgentRunEntity> =
        runDao.forConversation(conversationId, 200).filter {
            it.status == "failed" && (it.error ?: "").contains("进程中断")
        }

    /** 续跑点：run 内最后一个非终态步骤（null=步骤全定格，从头开始）。 */
    fun resumePoint(runId: String): RunStepEntity? =
        runDao.stepsOf(runId).lastOrNull {
            it.status !in setOf("success", "failed", "cancelled", "timeout")
        }
}