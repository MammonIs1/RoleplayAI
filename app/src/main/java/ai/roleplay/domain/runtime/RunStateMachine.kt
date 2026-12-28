package ai.roleplay.domain.runtime

/**
 * A-3：AgentRun 状态机——合法转移表 + 终态判定 + DB 字符串往返。
 *
 * 设计决策 D-R1（docs/specs/02-agent-runtime-v13-design.md）：
 * 「INTERRUPTED」不是独立状态——进程中断=启动扫描标 failed+error 文本
 * （与 tool_runs failStaleRuns 先例一致，RunStatus 六态与 tool_runs 字符串对齐不被破坏）。
 *
 * 转移表：
 * PENDING → RUNNING | CANCELLED | FAILED
 * RUNNING → SUCCESS | FAILED | CANCELLED | TIMEOUT
 * 终态（SUCCESS/FAILED/CANCELLED/TIMEOUT）不可再转移。
 */
object RunStateMachine {

    private val transitions: Map<RunStatus, Set<RunStatus>> = mapOf(
        RunStatus.PENDING to setOf(RunStatus.RUNNING, RunStatus.CANCELLED, RunStatus.FAILED),
        RunStatus.RUNNING to setOf(RunStatus.SUCCESS, RunStatus.FAILED, RunStatus.CANCELLED, RunStatus.TIMEOUT),
        RunStatus.SUCCESS to emptySet(),
        RunStatus.FAILED to emptySet(),
        RunStatus.CANCELLED to emptySet(),
        RunStatus.TIMEOUT to emptySet(),
    )

    fun canTransition(from: RunStatus, to: RunStatus): Boolean = transitions[from]?.contains(to) == true

    fun isTerminal(status: RunStatus): Boolean = transitions[status]?.isEmpty() == true

    /** 合法转移；非法转移抛 IllegalStateException（状态机违约语义，较 require 的 IAE 更准确）。 */
    fun requireTransition(from: RunStatus, to: RunStatus) {
        if (!canTransition(from, to)) throw IllegalStateException("非法状态转移：$from → $to")
    }

    /** DB 存储格式（小写，与 tool_runs/agent_runs status 列对齐）。 */
    fun toDb(status: RunStatus): String = status.name.lowercase()

    /** DB 读取；未知值回落 FAILED（防御，不抛）。 */
    fun fromDb(value: String): RunStatus =
        runCatching { RunStatus.valueOf(value.uppercase()) }.getOrDefault(RunStatus.FAILED)
}