package ai.roleplay.domain.tools

import ai.roleplay.data.db.dao.ToolDao
import ai.roleplay.data.db.entity.ToolRunEntity
import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.data.db.entity.AppDefaultsEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W0-10 Tool Run 生命周期单测：pending→running→success/failed/cancelled 状态完整、
 * 异常不遗留 pending、记录失败不影响主流程（runCatching）、failStaleRuns 语义。
 * （failStaleRuns 的 SQL 本体属 Room 层，此处按 SQL 语义在 fake 中镜像验证调用侧逻辑；SQL 真机验证列入设备清单。）
 */
class ToolRunRecorderTest {

    private class FakeToolDao : ToolDao {
        val runs = mutableMapOf<String, ToolRunEntity>()
        var throwOnUpsert = false

        // ---- ToolServiceEntity：no-op（本测试只用 run 侧）----
        override fun upsert(entity: ToolServiceEntity) {}
        override fun update(entity: ToolServiceEntity) {}
        override fun getService(id: String): ToolServiceEntity? = null
        override fun byKind(kind: String): List<ToolServiceEntity> = emptyList()
        override fun all(): List<ToolServiceEntity> = emptyList()
        override fun delete(id: String) {}
        override fun upsertDefaults(entity: AppDefaultsEntity) {}
        override fun getDefaults(): AppDefaultsEntity? = null

        // ---- ToolRunEntity：内存 map ----
        override fun upsert(entity: ToolRunEntity) {
            if (throwOnUpsert) throw IllegalStateException("db down")
            runs[entity.id] = entity
        }

        override fun getRun(id: String): ToolRunEntity? = runs[id]

        override fun forConversation(cid: String, limit: Int): List<ToolRunEntity> =
            runs.values.filter { it.conversationId == cid }.sortedByDescending { it.createdAt }.take(limit)

        // 镜像真实 SQL：UPDATE tool_runs SET status='failed', error='进程中断（启动扫描标记）' WHERE status IN ('pending','running') AND createdAt < :before（AR-3 时间边界）
        override fun failStaleRuns(before: Long) {
            runs.values.filter { (it.status == "pending" || it.status == "running") && it.createdAt < before }.forEach {
                runs[it.id] = it.copy(status = "failed", error = "进程中断（启动扫描标记）", finishedAt = System.currentTimeMillis())
            }
        }

        // ---- AR-9/AR-10 生命周期契约镜像 ----
        override fun allRuns(): List<ToolRunEntity> = runs.values.toList()

        override fun deleteRunsOfConversation(cid: String) {
            runs.entries.removeAll { it.value.conversationId == cid }
        }

        override fun recent(limit: Int): List<ToolRunEntity> =
            runs.values.sortedByDescending { it.createdAt }.take(limit)

        override fun deleteOlderThan(before: Long): Int {
            val ids = runs.values.filter { it.createdAt < before }.map { it.id }
            ids.forEach { runs.remove(it) }
            return ids.size
        }
    }

    // AR-28：startToolRun/handle 全 suspend+IO（线程安全类型化）——测试经 runBlocking 驱动
    private suspend fun start(dao: ToolDao, kind: String = "search", name: String = "测试服务"): ToolRunHandle =
        dao.startToolRun("conv1", "msg1", "svc1", kind, name, "{\"query\":\"x\"}")

    @Test
    fun startToolRunCreatesPending() = runBlocking {
        val dao = FakeToolDao()
        val handle = start(dao)
        val row = dao.runs[handle.runIdForTest()]
        assertNotNull("startToolRun 应落 pending 行", row)
        assertEquals("pending", row!!.status)
        assertEquals("conv1", row.conversationId)
        assertEquals("msg1", row.messageId)
        assertEquals("svc1", row.serviceId)
        assertEquals("search", row.kind)
        assertEquals("测试服务", row.toolName)
        assertTrue(row.createdAt > 0)
        assertNull(row.finishedAt)
    }

    @Test
    fun lifecyclePendingRunningSuccess() = runBlocking {
        val dao = FakeToolDao()
        val handle = start(dao)
        val id = handle.runIdForTest()
        handle.running()
        assertEquals("running", dao.runs[id]!!.status)
        handle.success("{\"results\":3}")
        val row = dao.runs[id]!!
        assertEquals("success", row.status)
        assertEquals("{\"results\":3}", row.resultJson)
        assertNotNull(row.finishedAt)
        assertTrue("durationMs 应为非负实数", row.durationMs >= 0)
        assertNull(row.error)
    }

    @Test
    fun lifecycleFailureRecordsError() = runBlocking {
        val dao = FakeToolDao()
        val handle = start(dao)
        val id = handle.runIdForTest()
        handle.running()
        handle.failure("HTTP 500：boom")
        val row = dao.runs[id]!!
        assertEquals("failed", row.status)
        assertEquals("HTTP 500：boom", row.error)
        assertNotNull(row.finishedAt)
    }

    @Test
    fun lifecycleCancelled() = runBlocking {
        val dao = FakeToolDao()
        val handle = start(dao)
        val id = handle.runIdForTest()
        handle.cancelled()
        val row = dao.runs[id]!!
        assertEquals("cancelled", row.status)
        assertEquals("已取消", row.error)
    }

    @Test
    fun missingRunIsNoOp() = runBlocking {
        val dao = FakeToolDao()
        val handle = start(dao)
        val id = handle.runIdForTest()
        dao.runs.remove(id) // 模拟行被外部清理
        handle.running()   // 不得崩溃
        handle.success("x")
        handle.failure("y")
        assertNull("行已删则更新静默跳过", dao.runs[id])
    }

    @Test
    fun daoFailureNeverBreaksMainFlow() = runBlocking {
        val dao = FakeToolDao().apply { throwOnUpsert = true }
        val handle = start(dao)          // upsert 抛异常 → runCatching 吞掉，不崩
        handle.running()
        handle.success("x")
        handle.failure("y")
        handle.cancelled()
        assertTrue("异常时不得有半截行", dao.runs.isEmpty())
    }

    @Test
    fun failStaleRunsMarksOnlyNonTerminal() = runBlocking {
        val dao = FakeToolDao()
        val pending = start(dao)
        val running = start(dao).apply { running() }
        val done = start(dao).apply { running(); success("ok") }
        val failed = start(dao).apply { failure("e") }
        val cancelled = start(dao).apply { cancelled() }
        dao.failStaleRuns(Long.MAX_VALUE)
        assertEquals("failed", dao.runs[pending.runIdForTest()]!!.status)
        assertEquals("failed", dao.runs[running.runIdForTest()]!!.status)
        assertTrue(dao.runs[pending.runIdForTest()]!!.error!!.contains("进程中断"))
        assertEquals("success", dao.runs[done.runIdForTest()]!!.status)   // 终态不动
        assertEquals("failed", dao.runs[failed.runIdForTest()]!!.status)
        assertEquals("cancelled", dao.runs[cancelled.runIdForTest()]!!.status)
    }

    @Test
    fun failStaleRunsTimeBoundary() {
        // AR-3 边界（Astra 裁决）：严格 < 清扫（< 清/＝不清/＞不清=新起 run）+ 终态保留不论时间
        // fake 镜像 SQL 语义（项目先例：SQL 本体属 Room 层，真实 SQL 边界列设备清单）
        val dao = FakeToolDao()
        val before = 500L
        dao.upsert(ToolRunEntity(id = "old-pending", conversationId = "c", messageId = null, serviceId = null, kind = "search", toolName = "web_search", status = "pending", createdAt = 499L))
        dao.upsert(ToolRunEntity(id = "exact", conversationId = "c", messageId = null, serviceId = null, kind = "search", toolName = "web_search", status = "running", createdAt = 500L))
        dao.upsert(ToolRunEntity(id = "new-run", conversationId = "c", messageId = null, serviceId = null, kind = "search", toolName = "web_search", status = "pending", createdAt = 501L))
        dao.upsert(ToolRunEntity(id = "old-success", conversationId = "c", messageId = null, serviceId = null, kind = "search", toolName = "web_search", status = "success", createdAt = 100L))
        dao.failStaleRuns(before)
        assertEquals("failed", dao.runs["old-pending"]!!.status)   // < before → 清扫
        assertEquals("running", dao.runs["exact"]!!.status)        // = before → 不清（严格 <）
        assertEquals("pending", dao.runs["new-run"]!!.status)      // > before → 不清（进程启动后新起 run）
        assertEquals("success", dao.runs["old-success"]!!.status)  // 终态保留
    }

    @Test
    fun concurrentRunsIndependent() = runBlocking {
        val dao = FakeToolDao()
        val h1 = start(dao, name = "服务A")
        val h2 = start(dao, name = "服务B")
        h1.success("a")
        h2.running()
        assertEquals("success", dao.runs[h1.runIdForTest()]!!.status)
        assertEquals("running", dao.runs[h2.runIdForTest()]!!.status)
        assertEquals(2, dao.runs.size)
    }
}

/** 测试辅助：取句柄内部 run id（生产 API 不暴露 id；测试经单行 map 定位）。 */
private fun ToolRunHandle.runIdForTest(): String {
    // ToolRunHandle 无公开 id——用「最近写入的行」定位（单 run 场景安全）；
    // 多 run 场景由调用方按 toolName/顺序区分。
    val field = this.javaClass.getDeclaredField("id")
    field.isAccessible = true
    return field.get(this) as String
}