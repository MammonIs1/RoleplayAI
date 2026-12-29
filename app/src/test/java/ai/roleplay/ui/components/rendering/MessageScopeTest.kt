package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.EvalOutcome
import ai.roleplay.domain.rendering.evaluateExpression
import ai.roleplay.domain.rendering.parseExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-4-2 · 消息作用域状态容器测试——current/set 语义（初值兜底不写入/交互值优先）+
 * ExprEvalScope 适配（表达式引擎直接消费，9.12 #4 闭环数据面）。
 */
class MessageScopeTest {

    @Test
    fun currentAndSetSemantics() {
        val s = MessageScope()
        // 初值兜底（只读不写——初值不入 scope，避免组合期 state 写）
        assertEquals("init", s.current("k", "init"))
        assertNull(s.peek("k"))
        assertTrue(s.writtenKeys().isEmpty())
        // 交互写入后优先
        s.set("k", "v")
        assertEquals("v", s.current("k", "init"))
        assertEquals("v", s.peek("k"))
        assertEquals(setOf("k"), s.writtenKeys())
        // 覆盖写
        s.set("k", "v2")
        assertEquals("v2", s.peek("k"))
    }

    @Test
    fun exprScopeAdapterFeedsEvaluator() {
        val s = MessageScope()
        s.set("temp", 42.0)
        // has/get 适配（默认拒绝语义：未注入=无）
        assertTrue(s.has("temp"))
        assertFalse(s.has("nope"))
        assertEquals(42.0, s.get("temp"))
        assertNull(s.get("nope"))
        // 表达式引擎直接消费：{temp + 1} → 43（9.12 #4 数据面：控件写 scope → 表达式重求值）
        val node = parseExpression("temp + 1")!!
        val outcome = evaluateExpression(node, s)
        assertTrue(outcome is EvalOutcome.Ok)
        assertEquals(43.0, (outcome as EvalOutcome.Ok).value)
        // 未声明标识符 → 默认拒绝（Err）
        val bad = parseExpression("nope")!!
        assertTrue(evaluateExpression(bad, s) is EvalOutcome.Err)
    }

    @Test
    fun multiKeyIndependence() {
        val s = MessageScope()
        s.set("a", 1.0)
        s.set("b", "x")
        assertEquals(1.0, s.peek("a"))
        assertEquals("x", s.peek("b"))
        assertEquals(setOf("a", "b"), s.writtenKeys())
    }
}