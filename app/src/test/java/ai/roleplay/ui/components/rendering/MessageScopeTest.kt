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

    // ---- AR-26（specs/06 §3.2 修订版；GPT-6.3 Astra④）：id 别名→canonicalKey 映射 ----

    @Test
    fun aliasResolvesWithInitialFallback() {
        val s = MessageScope()
        // 注册别名（canonical=控件位置键，initial=声明初值）——未交互时 {temp} 显示 defaultValue（9.12 #4 完整闭环）
        s.registerAlias("temp", "bs:input@5", "hello")
        assertTrue(s.has("temp"))
        assertEquals("hello", s.get("temp"))
        // 表达式集成：{temp} → Ok("hello")
        val node = parseExpression("temp")!!
        val outcome = evaluateExpression(node, s)
        assertTrue(outcome is EvalOutcome.Ok)
        assertEquals("hello", (outcome as EvalOutcome.Ok).value)
    }

    @Test
    fun aliasInteractionValueWinsOverInitial() {
        val s = MessageScope()
        s.registerAlias("temp", "bs:input@5", "hello")
        // 控件交互写 canonical 键 → 别名解析交互值优先
        s.set("bs:input@5", "world")
        assertEquals("world", s.get("temp"))
        val node = parseExpression("temp + \"!\"")!!
        assertEquals("world!", (evaluateExpression(node, s) as EvalOutcome.Ok).value)
    }

    @Test
    fun duplicateAliasBecomesAmbiguous() {
        val s = MessageScope()
        s.registerAlias("temp", "bs:input@5", "a")
        assertFalse("首次注册非歧义", s.isAliasAmbiguous("temp"))
        // 同 id 不同 canonical（重复 id 模式/#each）→ 歧义
        s.registerAlias("temp", "bs:input@9", "b")
        assertTrue(s.isAliasAmbiguous("temp"))
        assertFalse("歧义别名 has=false（表达式 Err→字面量降级）", s.has("temp"))
        assertNull(s.get("temp"))
        // 显式歧义注册（canonicalKey=null，#each 内 id 控件）
        val s2 = MessageScope()
        s2.registerAlias("loop-id", null, null)
        assertTrue(s2.isAliasAmbiguous("loop-id"))
        assertFalse(s2.has("loop-id"))
    }

    @Test
    fun aliasRegistrationIdempotent() {
        val s = MessageScope()
        s.registerAlias("temp", "bs:input@5", "hello")
        s.registerAlias("temp", "bs:input@5", "hello") // 同条目重复注册（每组合期执行）
        assertFalse("幂等注册不得误判歧义", s.isAliasAmbiguous("temp"))
        assertEquals("hello", s.get("temp"))
    }

    @Test
    fun directKeyWriteBackwardCompatible() {
        // 既有语义不回归：直接 set 字面键（无别名）→ 表达式可读（MessageScopeTest 既有范式）
        val s = MessageScope()
        s.set("temp", 42.0)
        val node = parseExpression("temp + 1")!!
        assertEquals(43.0, (evaluateExpression(node, s) as EvalOutcome.Ok).value)
    }

    @Test
    fun pageSnapshotFreezesValuesAndAliasesArePageScoped() {
        val s = MessageScope()
        val pageA = Any()
        s.beginAliasPage(pageA)
        s.registerAlias("temp", "block-a:input@1", "初值")
        s.set("block-a:input@1", "A")
        val first = s.snapshot()

        s.set("block-a:input@1", "B")
        assertEquals("A", first.get("temp"))
        assertTrue(first.revision < s.snapshot().revision)

        val pageB = Any()
        s.beginAliasPage(pageB)
        val second = s.snapshot()
        assertFalse("换页不得复用旧别名声明", second.has("temp"))
        // 交互值可以保留，但没有本页别名时不能通过旧 id 读取。
        assertEquals("B", second.peek("block-a:input@1"))
    }
}
