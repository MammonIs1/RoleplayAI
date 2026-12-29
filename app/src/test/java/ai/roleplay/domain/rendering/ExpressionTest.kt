package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-4-1a · 表达式子集测试——规范原文锚点（specs/01 PART 10：{2 + 3}/{value}/{condition ? "正常" : "异常"}）
 * + 值语义（JS-lite 如实）+ 安全红线（函数调用拒绝/未声明标识符默认拒绝）+ 语法容错（Err→字面量降级面）。
 */
class ExpressionTest {

    /** 空作用域（默认拒绝基线）。 */
    private val emptyScope = object : ExprEvalScope {
        override fun has(name: String) = false
        override fun get(name: String): Any? = null
    }

    private fun eval(raw: String, scope: ExprEvalScope = emptyScope): Any? {
        val node = parseExpression(raw) ?: error("解析失败应返回 null：$raw")
        return when (val o = evaluateExpression(node, scope)) {
            is EvalOutcome.Ok -> o.value
            is EvalOutcome.Err -> error("求值失败：${o.reason}（$raw）")
        }
    }

    private fun err(raw: String, scope: ExprEvalScope = emptyScope): String? {
        val node = parseExpression(raw) ?: return "PARSE"
        return (evaluateExpression(node, scope) as? EvalOutcome.Err)?.reason
    }

    // ---- 规范原文锚点（specs/01 PART 10.1：{2 + 3} / {value} / {condition ? "正常" : "异常"}） ----

    @Test
    fun specAnchorArithmetic() {
        assertEquals(5.0, eval("2 + 3"))
    }

    @Test
    fun specAnchorTernary() {
        val scope = object : ExprEvalScope {
            override fun has(name: String) = name == "condition"
            override fun get(name: String): Any? = true
        }
        assertEquals("正常", eval("""condition ? "正常" : "异常"""", scope))
        assertEquals("异常", eval("""condition ? "正常" : "异常"""", object : ExprEvalScope {
            override fun has(name: String) = name == "condition"
            override fun get(name: String): Any? = false
        }))
    }

    @Test
    fun specAnchorIdentifier() {
        val scope = object : ExprEvalScope {
            override fun has(name: String) = name == "value"
            override fun get(name: String): Any? = 42.0
        }
        assertEquals(42.0, eval("value", scope))
    }

    // ---- 算术 ----

    @Test
    fun arithmeticPrecedenceAndParens() {
        assertEquals(14.0, eval("2 + 3 * 4"))
        assertEquals(20.0, eval("(2 + 3) * 4"))
        assertEquals(2.5, eval("10 / 4"))
        assertEquals(1.0, eval("7 % 3"))
        assertEquals(-10.0, eval("10 - 20"))
        assertEquals(-5.0, eval("-5"))
        assertEquals(12.0, eval("2 * 6"))
    }

    @Test
    fun stringConcatAndEscape() {
        assertEquals("ab", eval("\"a\" + \"b\""))
        assertEquals("a1", eval("\"a\" + 1")) // JS 语义：+ 含字符串 → 拼接（整数去 .0）
        assertEquals("a\nb", eval("\"a\\nb\""))
        assertEquals("x=5", eval("\"x=\" + 5"))
    }

    // ---- 比较/逻辑/三元 ----

    @Test
    fun comparisonTypedEquality() {
        assertEquals(true, eval("1 < 2"))
        assertEquals(true, eval("\"a\" <= \"b\""))
        assertEquals(false, eval("""1 == "1"""")) // 类型相等（无隐式转换——子集简化，文档化）
        assertEquals(true, eval("1 === 1"))
        assertEquals(true, eval("null == null"))
        assertEquals(false, eval("1 == true"))
    }

    @Test
    fun logicalOperandSemantics() {
        assertEquals(false, eval("true && false"))
        assertEquals("x", eval("""false || "x"""")) // 返回操作数（JS 语义非布尔）
        assertEquals(false, eval("!true"))
        assertEquals("d", eval("""0 || "d""""))    // 0 falsy → 返回右操作数
        assertEquals(1.0, eval("0 || 1"))
        assertEquals("", eval("true && \"\""))      // truthy → 返回右操作数（空串字面量）
    }

    @Test
    fun ternaryShortCircuit() {
        assertEquals("a", eval("""true ? "a" : "b""""))
        assertEquals("n", eval("1 > 2 ? \"y\" : \"n\""))
    }

    // ---- 安全红线（默认拒绝） ----

    @Test
    fun functionCallsRejected() {
        // {fetch("…")}/{eval(…)} → 函数调用=语法错误 → 字面量降级（10.5 禁止清单落地）
        assertNull(parseExpression("""fetch("http://x")"""))
        assertNull(parseExpression("""eval("1")"""))
    }

    @Test
    fun globalThisDeniedByScopeNotParser() {
        // globalThis 单独出现=合法标识符（解析成功）；**求值**默认拒绝（未声明）→ 字面量降级
        // ——「未注入即不可用」比黑名单拦截更稳（specs/05 D-N4-2）
        assertTrue(parseExpression("globalThis") != null)
        assertTrue(err("globalThis")?.contains("未声明") == true)
    }

    @Test
    fun undeclaredIdentifierDenied() {
        val reason = err("nope")
        assertTrue("未声明标识符应失败：$reason", reason?.contains("未声明") == true)
    }

    @Test
    fun dilSyntaxDeniedAsLiteral() {
        // {@body const [v] = DIL.useState(0)}（ChatGPT 宿主专有）→ '@' 非法字符 → 解析失败 → 字面量
        assertNull(parseExpression("@body const [value, setValue] = DIL.useState(0)"))
    }

    // ---- 语法容错（Err/null → 调用方降级字面量） ----

    @Test
    fun malformedExpressionsReturnNull() {
        assertNull(parseExpression("2 +"))
        assertNull(parseExpression("(2"))
        assertNull(parseExpression(")"))
        assertNull(parseExpression("\"unterminated"))
        assertNull(parseExpression("2 + 3 extra"))
        assertNull(parseExpression(""))
        assertNull(parseExpression("   "))
        assertNull(parseExpression("2 @ 3"))
    }

    @Test
    fun divZeroIsHonestError() {
        assertTrue(err("1 / 0")?.contains("除零") == true)
        assertTrue(err("1 % 0")?.contains("模零") == true)
    }

    @Test
    fun mixedTypeComparisonFails() {
        assertTrue(err("""1 < "a"""")?.contains("类型不匹配") == true)
    }

    @Test
    fun whitespaceTolerated() {
        assertEquals(5.0, eval("  2  +  3  "))
    }
}