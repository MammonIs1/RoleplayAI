package ai.roleplay.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ================= A-3 / v13 batch-1：W2 Agent Runtime 数据层 =================
// 设计文档：docs/specs/02-agent-runtime-v13-design.md（契约蓝本：domain/runtime/RuntimeContracts）
// 纯增量迁移：新表 + tool_runs 加列，v12 数据零风险。

/** 一次 Agent 任务 = 一个 run（inputJson/resultJson 快照=审计素材——截断预览且缺协议字段，非完整可恢复 checkpoint；Astra 交叉审计裁决如实化）。 */
@Entity(
    tableName = "agent_runs",
    indices = [Index(value = ["conversationId"], name = "index_agent_runs_conversationId")],
)
data class AgentRunEntity(
    @PrimaryKey val id: String,
    val conversationId: String?,
    val agentId: String?,
    /** RunStatus 小写：pending|running|success|failed|cancelled|timeout（与 tool_runs 对齐）。 */
    val status: String = "pending",
    /** 输入快照（任务描述/上下文摘要——审计预览素材：截断且缺协议字段，非可恢复 checkpoint；Astra 裁决如实化）。 */
    val inputJson: String = "{}",
    /** 结果快照。 */
    val resultJson: String? = null,
    val error: String? = null,
    /** 已循环轮数（循环上限计数）。 */
    val loopCount: Int = 0,
    /** 循环上限（防失控，默认 8）。 */
    val maxLoops: Int = 8,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val finishedAt: Long? = null,
)

/** run 内步骤（model_call|tool_call|approval|custom——审计与断点恢复粒度）。 */
@Entity(
    tableName = "run_steps",
    indices = [Index(value = ["runId"], name = "index_run_steps_runId")],
)
data class RunStepEntity(
    @PrimaryKey val id: String,
    val runId: String,
    /** model_call|tool_call|approval|custom */
    val kind: String,
    /** RunStatus 小写。 */
    val status: String = "pending",
    val inputJson: String = "{}",
    val outputJson: String? = null,
    val error: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val createdAt: Long = 0,
)