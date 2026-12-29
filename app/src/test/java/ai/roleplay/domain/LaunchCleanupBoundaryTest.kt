package ai.roleplay.domain

import ai.roleplay.data.db.entity.AgentRunEntity
import ai.roleplay.domain.agent.FakeAgentRunDao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * AR-3 边界测试（Astra 裁决）：agent_runs failStaleRuns 时间边界语义——fake 镜像 SQL
 * （项目先例：SQL 本体属 Room 层，真实 SQL 边界列设备清单；ToolDao 侧边界见 ToolRunRecorderTest）。
 *
 * 条件如实标注（Astra 裁决）：本补丁关闭「新起 run 被误清扫」窄竞态的前提=
 * 生产时钟未回拨 + 全部新 run 用当下时间；wall clock 回拨仍可能误伤、未来时间旧 run 可能漏扫；
 * 强契约=就绪门或 session 归属（残余登记）。后台失败仍 runCatching 吞（消费者不能等待清扫完成=如实边界）。
 */
class LaunchCleanupBoundaryTest {

    @Test
    fun agentRunCleanupTimeBoundary() {
        val dao = FakeAgentRunDao()
        val now = 1000L
        val before = 500L // 进程启动时刻
        // before 边界：严格 < 清扫 / = 不清 / > 不清（进程启动后新起 run）
        dao.upsert(AgentRunEntity(id = "old-pending", conversationId = "c", agentId = null, status = "pending", updatedAt = 499L))
        dao.upsert(AgentRunEntity(id = "exact-before", conversationId = "c", agentId = null, status = "running", updatedAt = 500L))
        dao.upsert(AgentRunEntity(id = "new-pending", conversationId = "c", agentId = null, status = "pending", updatedAt = 501L))
        // 终态保留（不论时间）
        dao.upsert(AgentRunEntity(id = "old-success", conversationId = "c", agentId = null, status = "success", updatedAt = 100L))
        dao.upsert(AgentRunEntity(id = "old-failed", conversationId = "c", agentId = null, status = "failed", updatedAt = 100L))
        dao.upsert(AgentRunEntity(id = "old-cancelled", conversationId = "c", agentId = null, status = "cancelled", updatedAt = 100L))

        dao.failStaleRuns(now = now, before = before)

        assertEquals("failed", dao.getRun("old-pending")?.status)    // < before → 清扫
        assertEquals("running", dao.getRun("exact-before")?.status)  // = before → 不清（严格 <）
        assertEquals("pending", dao.getRun("new-pending")?.status)   // > before → 不清（新起 run）
        assertEquals("success", dao.getRun("old-success")?.status)   // 终态保留
        assertEquals("failed", dao.getRun("old-failed")?.status)
        assertEquals("cancelled", dao.getRun("old-cancelled")?.status)
        assertEquals(now, dao.getRun("old-pending")?.updatedAt)      // 清扫写 updatedAt=now
        assertNull(dao.getRun("old-pending")?.finishedAt)            // finishedAt 不写（COALESCE 保旧值语义）
    }

    @Test
    fun defaultBeforeCleansAllStale() {
        // 默认 before=MAX_VALUE=旧语义（测试/兼容基线）：全部 pending/running 清扫
        val dao = FakeAgentRunDao()
        dao.upsert(AgentRunEntity(id = "r1", conversationId = "c", agentId = null, status = "pending", updatedAt = 999999L))
        dao.failStaleRuns(now = 1000L) // before 默认 MAX_VALUE
        assertEquals("failed", dao.getRun("r1")?.status)
    }
}