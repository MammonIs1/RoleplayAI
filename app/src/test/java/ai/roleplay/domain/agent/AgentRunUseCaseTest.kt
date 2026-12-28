package ai.roleplay.domain.agent

import ai.roleplay.domain.runtime.RunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** W2 核心：AgentRunUseCase——状态机驱动/循环上限/步骤记录/中断恢复（FakeAgentRunDao 镜像 SQL 语义）。 */
class AgentRunUseCaseTest {

    private var t = 0L
    private fun tickClock(): Long { t += 100; return t }
    private var idSeq = 0
    private fun nextId(): String { idSeq++; return "id-$idSeq" }

    private fun newUseCase(dao: FakeAgentRunDao = FakeAgentRunDao()) =
        AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })

    @Test
    fun startRunCreatesPendingWithDefaults() {
        val uc = newUseCase()
        val run = uc.startRun("conv1", "ag1")
        assertEquals("pending", run.status)
        assertEquals(0, run.loopCount)
        assertEquals(8, run.maxLoops)
        assertEquals("conv1", run.conversationId)
        assertEquals("ag1", run.agentId)
        assertEquals("{}", run.inputJson)
        assertTrue(run.createdAt > 0)
        assertNull(run.finishedAt)
    }

    @Test
    fun startRunClampsMaxLoops() {
        val uc = newUseCase()
        assertEquals(64, uc.startRun("c", null, maxLoops = 100).maxLoops)
        assertEquals(1, uc.startRun("c", null, maxLoops = 0).maxLoops)
    }

    @Test
    fun legalTransitionPathPersists() {
        val uc = newUseCase()
        val dao = FakeAgentRunDao()
        val uc2 = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc2.startRun("conv1", null)
        uc2.transition(run.id, RunStatus.RUNNING)
        assertEquals("running", dao.getRun(run.id)!!.status)
        assertNull(dao.getRun(run.id)!!.finishedAt) // 非终态不落 finishedAt
        uc2.transition(run.id, RunStatus.SUCCESS)
        val done = dao.getRun(run.id)!!
        assertEquals("success", done.status)
        assertNotNull("终态自动落 finishedAt", done.finishedAt)
    }

    @Test
    fun illegalTransitionThrows() {
        val uc = newUseCase()
        val run = uc.startRun("conv1", null)
        try {
            uc.transition(run.id, RunStatus.SUCCESS) // PENDING 不能直跳 SUCCESS
            fail("非法转移应抛")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("非法状态转移"))
        }
    }

    @Test
    fun transitionUnknownRunThrows() {
        val uc = newUseCase()
        try {
            uc.transition("nope", RunStatus.RUNNING)
            fail("run 不存在应抛")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("run 不存在"))
        }
    }

    @Test
    fun stepsRecordedOrderedAndResumePoint() {
        val dao = FakeAgentRunDao()
        val uc = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc.startRun("conv1", "ag1")
        uc.transition(run.id, RunStatus.RUNNING)
        val s1 = uc.beginStep(run.id, "model_call", """{"turn":1}""")
        val s2 = uc.beginStep(run.id, "tool_call", """{"tool":"search"}""")
        val s3 = uc.beginStep(run.id, "model_call", """{"turn":2}""")
        assertEquals(listOf(s1.id, s2.id, s3.id), dao.stepsOf(run.id).map { it.id }) // createdAt 升序
        assertEquals("running", s1.status)
        assertNotNull(s1.startedAt)

        uc.finishStep(s1.id, RunStatus.SUCCESS, outputJson = """{"text":"你好"}""")
        val after1 = dao.getStep(s1.id)!!
        assertEquals("success", after1.status)
        assertEquals("""{"text":"你好"}""", after1.outputJson)
        assertNotNull(after1.finishedAt)
        assertEquals(s3.id, uc.resumePoint(run.id)?.id) // 最后非终态步骤=s3（本场景 s2/s3 均 running；顺序执行时恒只有一个 running 步）

        uc.finishStep(s2.id, RunStatus.SUCCESS)
        uc.finishStep(s3.id, RunStatus.SUCCESS)
        assertNull("步骤全定格 → 从头开始", uc.resumePoint(run.id))
    }

    @Test
    fun stepFinishKeepsOldOutputOnNull() {
        val dao = FakeAgentRunDao()
        val uc = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc.startRun("conv1", null)
        val s = uc.beginStep(run.id, "model_call")
        uc.finishStep(s.id, RunStatus.RUNNING, outputJson = "partial") // 非终态续记
        uc.finishStep(s.id, RunStatus.SUCCESS) // outputJson=null → COALESCE 保留 "partial"
        assertEquals("partial", dao.getStep(s.id)!!.outputJson)
    }

    @Test
    fun loopCapEnforced() {
        val dao = FakeAgentRunDao()
        val uc = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc.startRun("conv1", "ag1", maxLoops = 2)
        assertTrue(uc.canLoop(dao.getRun(run.id)!!))    // loopCount=0 < 2
        uc.incrementLoop(run.id)
        assertTrue(uc.canLoop(dao.getRun(run.id)!!))    // 1 < 2
        uc.incrementLoop(run.id)
        assertFalse(uc.canLoop(dao.getRun(run.id)!!))   // 2 >= 2 达上限
        assertEquals(2, dao.getRun(run.id)!!.loopCount)
        uc.incrementLoop(run.id)
        assertEquals(3, dao.getRun(run.id)!!.loopCount) // 计数仍可增（闸门由上层 canLoop 把关，不强制截断）
    }

    @Test
    fun interruptedRunRecovery() {
        val dao = FakeAgentRunDao()
        val uc = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc.startRun("conv1", "ag1")
        uc.transition(run.id, RunStatus.RUNNING)
        val s1 = uc.beginStep(run.id, "model_call")
        uc.finishStep(s1.id, RunStatus.SUCCESS)
        uc.beginStep(run.id, "tool_call") // 进行中步骤
        dao.failStaleRuns(tickClock())    // 模拟进程死亡后启动扫描
        val failed = dao.getRun(run.id)!!
        assertEquals("failed", failed.status)
        assertTrue(failed.error!!.contains("进程中断"))
        val interrupted = uc.findInterruptedRuns("conv1")
        assertEquals(1, interrupted.size)
        assertEquals(run.id, interrupted[0].id)
        // 续跑点 = 进行中的 tool_call 步骤
        val resume = uc.resumePoint(run.id)
        assertNotNull(resume)
        assertEquals("tool_call", resume!!.kind)
        assertEquals("running", resume.status)
    }

    @Test
    fun failStaleLeavesTerminalRunsUntouched() {
        val dao = FakeAgentRunDao()
        val uc = AgentRunUseCase(dao, clock = { tickClock() }, idGen = { nextId() })
        val run = uc.startRun("conv1", null)
        uc.transition(run.id, RunStatus.RUNNING)
        uc.transition(run.id, RunStatus.SUCCESS)
        dao.failStaleRuns(tickClock())
        assertEquals("success", dao.getRun(run.id)!!.status) // 终态不受清扫影响
        assertTrue(uc.findInterruptedRuns("conv1").isEmpty())
    }
}
