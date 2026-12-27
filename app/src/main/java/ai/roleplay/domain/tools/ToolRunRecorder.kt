package ai.roleplay.domain.tools

import ai.roleplay.data.db.dao.ToolDao
import ai.roleplay.data.db.entity.ToolRunEntity
import java.util.UUID

/**
 * W0-10：工具 Run 生命周期记录——pending→running→success/failed/cancelled。
 * tool_runs 表此前零写入（审计证实，W2 Agent 审计/恢复的地基）。
 * 记录失败不影响主流程（全程 runCatching）。
 */
class ToolRunHandle(
    private val dao: ToolDao,
    private val id: String,
    private val t0: Long,
) {
    fun running() = update("running")
    fun success(resultSummary: String?) = update("success", resultJson = resultSummary)
    fun failure(error: String?) = update("failed", error = error)
    fun cancelled() = update("cancelled", error = "已取消")

    private fun update(status: String, resultJson: String? = null, error: String? = null) {
        runCatching {
            val cur = dao.getRun(id) ?: return
            val now = System.currentTimeMillis()
            dao.upsert(
                cur.copy(
                    status = status,
                    resultJson = resultJson ?: cur.resultJson,
                    error = error,
                    finishedAt = now,
                    durationMs = now - t0,
                ),
            )
        }
    }
}

/** 创建 pending run 并返回句柄；状态推进由调用方驱动（running/success/failure/cancelled）。 */
fun ToolDao.startToolRun(
    conversationId: String?,
    messageId: String?,
    serviceId: String?,
    kind: String,
    toolName: String,
    argsJson: String,
): ToolRunHandle {
    val id = UUID.randomUUID().toString()
    val now = System.currentTimeMillis()
    runCatching {
        upsert(
            ToolRunEntity(
                id = id, conversationId = conversationId, messageId = messageId,
                serviceId = serviceId, kind = kind, toolName = toolName,
                argsJson = argsJson, status = "pending", createdAt = now,
            ),
        )
    }
    return ToolRunHandle(this, id, now)
}
