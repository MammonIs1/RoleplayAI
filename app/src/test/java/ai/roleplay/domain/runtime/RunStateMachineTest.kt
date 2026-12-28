package ai.roleplay.domain.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A-3：RunStateMachine——转移表/终态/防御/DB 往返（specs/02 设计文档 §3 锚定）。 */
class RunStateMachineTest {

    @Test
    fun legalTransitions() {
        assertTrue(RunStateMachine.canTransition(RunStatus.PENDING, RunStatus.RUNNING))
        assertTrue(RunStateMachine.canTransition(RunStatus.PENDING, RunStatus.CANCELLED))
        assertTrue(RunStateMachine.canTransition(RunStatus.PENDING, RunStatus.FAILED))
        assertTrue(RunStateMachine.canTransition(RunStatus.RUNNING, RunStatus.SUCCESS))
        assertTrue(RunStateMachine.canTransition(RunStatus.RUNNING, RunStatus.FAILED))
        assertTrue(RunStateMachine.canTransition(RunStatus.RUNNING, RunStatus.CANCELLED))
        assertTrue(RunStateMachine.canTransition(RunStatus.RUNNING, RunStatus.TIMEOUT))
    }

    @Test
    fun illegalTransitionsRejected() {
        assertFalse(RunStateMachine.canTransition(RunStatus.RUNNING, RunStatus.PENDING))
        assertFalse(RunStateMachine.canTransition(RunStatus.PENDING, RunStatus.SUCCESS)) // 必须经 RUNNING
        assertFalse(RunStateMachine.canTransition(RunStatus.PENDING, RunStatus.TIMEOUT))
        RunStatus.values().filter { it != RunStatus.PENDING }.forEach {
            assertFalse("终态/ RUNNING 均不可回 PENDING：$it", RunStateMachine.canTransition(it, RunStatus.PENDING))
        }
    }

    @Test
    fun terminalStatesClosed() {
        listOf(RunStatus.SUCCESS, RunStatus.FAILED, RunStatus.CANCELLED, RunStatus.TIMEOUT).forEach { t ->
            assertTrue("$t 应为终态", RunStateMachine.isTerminal(t))
            RunStatus.values().forEach { to ->
                assertFalse("终态 $t 不可转移到 $to", RunStateMachine.canTransition(t, to))
            }
        }
        assertFalse(RunStateMachine.isTerminal(RunStatus.PENDING))
        assertFalse(RunStateMachine.isTerminal(RunStatus.RUNNING))
    }

    @Test
    fun requireTransitionThrowsOnIllegal() {
        RunStateMachine.requireTransition(RunStatus.PENDING, RunStatus.RUNNING) // 合法不抛
        try {
            RunStateMachine.requireTransition(RunStatus.SUCCESS, RunStatus.RUNNING)
            throw AssertionError("非法转移应抛 IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("非法状态转移"))
        }
    }

    @Test
    fun dbRoundTripAndDefensiveFallback() {
        RunStatus.values().forEach {
            assertEquals(it, RunStateMachine.fromDb(RunStateMachine.toDb(it)))
        }
        assertEquals("running", RunStateMachine.toDb(RunStatus.RUNNING)) // 小写（与 tool_runs/agent_runs 列对齐）
        assertEquals(RunStatus.RUNNING, RunStateMachine.fromDb("RUNNING")) // 大写容错
        assertEquals(RunStatus.FAILED, RunStateMachine.fromDb("garbage"))  // 未知值回落 FAILED（防御不抛）
    }
}