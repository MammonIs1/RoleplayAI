package ai.roleplay.domain.generation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * A-4 第二步：StreamSupervisor 语义锚定测试——与原 ChatViewModel 流式机制逐条对齐
 * （T-PERF 节流 / A1-P1-3 推理计时 / TTFT / drain 定格）。手动时钟保证确定性。
 */
class StreamSupervisorTest {

    private var nowMs = 0L
    private fun clock() = nowMs

    private fun newSup(log: MutableList<Pair<String, String>> = mutableListOf()) =
        StreamSupervisor(onFlush = { c, r -> log.add(c to r) }, clock = { clock() })

    @Test
    fun startResetsBuffersAndTiming() {
        val log = mutableListOf<Pair<String, String>>()
        val s = newSup(log)
        s.start()
        s.accept("a", "r")
        s.tick()
        s.drain()
        s.start() // 清零
        assertEquals("" to "", s.snapshot())
        assertNull(s.ttftMs)
        assertNull(s.reasoningDurationMs)
    }

    @Test
    fun acceptBuffersContentAndReasoning() {
        val s = newSup()
        s.start()
        s.accept("he", "re")
        s.accept("llo", "")
        assertEquals("hello" to "re", s.snapshot())
    }

    @Test
    fun tickFlushesOnlyWhenDirty() {
        val log = mutableListOf<Pair<String, String>>()
        val s = newSup(log)
        s.start()
        s.accept("a", "")
        s.tick()
        assertEquals(1, log.size)
        s.tick() // 非脏不刷
        assertEquals(1, log.size)
        s.accept("b", "")
        s.tick()
        assertEquals(2, log.size)
        assertEquals("ab" to "", log[1])
    }

    @Test
    fun tickFlushesLatestSnapshot() {
        val log = mutableListOf<Pair<String, String>>()
        val s = newSup(log)
        s.start()
        s.accept("a", "")
        s.accept("b", "")
        s.tick()
        assertEquals("ab" to "", log[0]) // 一次 tick 刷最新全量（原语义）
    }

    @Test
    fun drainReturnsFinalAndClearsDirty() {
        val log = mutableListOf<Pair<String, String>>()
        val s = newSup(log)
        s.start()
        s.accept("a", "r")
        assertEquals("a" to "r", s.drain())
        s.tick() // drain 已清脏 → 不刷
        assertTrue(log.isEmpty())
    }

    @Test
    fun emptyAcceptIsNoOp() {
        val log = mutableListOf<Pair<String, String>>()
        val s = newSup(log)
        s.start()
        s.accept("", "")
        assertEquals("" to "", s.snapshot())
        assertNull(s.ttftMs)
        s.tick()
        assertTrue(log.isEmpty())
    }

    @Test
    fun ttftCountsFirstDeltaOfEitherKind() {
        val s = newSup()
        s.start()               // startedAt=0
        assertNull(s.ttftMs)
        nowMs = 500
        s.accept("", "think")   // 推理 delta 也计 TTFT（原语义）
        assertEquals(500L, s.ttftMs)
    }

    @Test
    fun reasoningDurationSealedOnFirstContent() {
        val s = newSup()
        s.start()               // startedAt=0
        nowMs = 500
        s.accept("", "r1")      // 推理起点 500
        assertNull(s.reasoningDurationMs)
        nowMs = 900
        s.accept("c1", "")      // 正文到达 → 定格 400
        assertEquals(400L, s.reasoningDurationMs)
        assertEquals(500L, s.ttftMs) // TTFT=首个 delta（推理先至也计——原 VM 语义：c 或 r 非空即记）
    }

    @Test
    fun sealReasoningIsIdempotent() {
        val s = newSup()
        s.start()
        nowMs = 100
        s.accept("", "r")
        nowMs = 300
        s.sealReasoning()       // 兜底定格 200
        assertEquals(200L, s.reasoningDurationMs)
        nowMs = 999
        s.sealReasoning()       // 二次幂等
        assertEquals(200L, s.reasoningDurationMs)
    }

    @Test
    fun sealWithoutReasoningStaysNull() {
        val s = newSup()
        s.start()
        nowMs = 100
        s.accept("c", "")       // 无推理
        s.sealReasoning()
        assertNull(s.reasoningDurationMs)
    }

    @Test
    fun concurrentAcceptKeepsAllContent() {
        val s = newSup()
        s.start()
        val pool = Executors.newFixedThreadPool(2)
        val latch = CountDownLatch(1)
        repeat(2) { ti ->
            pool.execute {
                try {
                    latch.await()
                    for (i in 0 until 500) s.accept(if (ti == 0) "t$i" else "u$i", "")
                } catch (_: InterruptedException) {
                }
            }
        }
        latch.countDown()
        pool.shutdown()
        pool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)
        val (c, _) = s.snapshot()
        // 锁内 append：两线程内容全部在场（跨线程顺序不定，在场性确定）
        // 在场性=线程安全保证：两线程首尾标记都在（锁内 append，跨线程顺序不定但无丢失）
        assertTrue(c.contains("t0") && c.contains("t499") && c.contains("u0") && c.contains("u499"))
    }
}