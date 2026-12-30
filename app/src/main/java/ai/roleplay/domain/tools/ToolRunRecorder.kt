package ai.roleplay.domain.tools

import ai.roleplay.data.db.dao.ToolDao
import ai.roleplay.data.db.entity.ToolRunEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * W0-10：工具 Run 生命周期记录——pending→running→success/failed/cancelled。
 * tool_runs 表此前零写入（审计证实，W2 Agent 审计/恢复的地基）。
 * 记录失败不影响主流程（全程 runCatching）。
 *
 * AR-28 修复（GPT-6.3 Astra⑧）：全方法 suspend + DAO 访问内部 withContext(Dispatchers.IO)。
 * 原实现同步 DAO+runCatching——Main scope 调用（手动搜索对话框/连接测试）Room 主线程异常被吞
 * =tool_runs 静默零写入（与 AR-2 同族缺口）。类型级线程安全：调用方无需关心线程（W0-01 GenerationContext 同哲学）。
 * cancelled() 用 NonCancellable+IO——取消路径的终态记录仍可达（取消协程中普通 withContext 立即抛）。
 */
class ToolRunHandle(
    private val dao: ToolDao,
    private val id: String,
    private val t0: Long,
) {
    suspend fun running() = update("running")
    suspend fun success(resultSummary: String?) = update("success", resultJson = resultSummary)
    suspend fun failure(error: String?) = update("failed", error = error)
    suspend fun cancelled() =
        withContext(NonCancellable + Dispatchers.IO) { update("cancelled", error = "已取消") }

    private suspend fun update(status: String, resultJson: String? = null, error: String? = null) {
        runCatching {
            withContext(Dispatchers.IO) {
                val cur = dao.getRun(id)
                if (cur != null) { // 行已删则静默跳过（原 ?: return 在 suspend 内联 lambda 中被禁——null 守卫等价）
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
    }
}

/** 创建 pending run 并返回句柄；状态推进由调用方驱动（running/success/failure/cancelled）。
 *  AR-28：suspend+IO（同 [ToolRunHandle] 线程安全语义）。 */
suspend fun ToolDao.startToolRun(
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
        withContext(Dispatchers.IO) {
            upsert(
                ToolRunEntity(
                    id = id, conversationId = conversationId, messageId = messageId,
                    serviceId = serviceId, kind = kind, toolName = toolName,
                    argsJson = argsJson, status = "pending", createdAt = now,
                ),
            )
        }
    }
    return ToolRunHandle(this, id, now)
}