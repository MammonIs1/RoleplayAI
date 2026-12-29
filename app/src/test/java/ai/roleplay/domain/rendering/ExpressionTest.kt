package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    // ---- N-4-1b：点路径引用（specs/05 §3.4，PART 11 绑定路径求值侧） ----

    /** JSON 作用域夹具（bindings payload 黑盒透传形态）。 */
    private fun jsonScope(json: String): ExprEvalScope = object : ExprEvalScope {
        private val root = org.json.JSONObject(json)
        override fun has(name: String) = name == "a" || name == "xs" || name == "n"
        override fun get(name: String): Any? = when (name) {
            "a" -> root.opt("a"); "xs" -> root.opt("xs"); "n" -> root.opt("n")
            else -> null
        }
    }

    @Test
    fun pathFieldAccess() {
        val scope = jsonScope("""{"a":{"b":42},"xs":[10,20,30],"n":null}""")
        assertEquals(42, eval("a.b", scope))
        assertEquals(43.0, eval("a.b + 1", scope)) // Number 宽容（JSON Int 与字面量同权）
        assertEquals(20, eval("xs[1]", scope))
        assertEquals(40.0, eval("xs[0] + xs[2]", scope))
        assertNull(eval("n", scope)) // 显式 null 值（与未声明区分）
    }

    @Test
    fun pathNestedChain() {
        val scope = jsonScope("""{"a":{"xs":[{"v":"x"}]}}""")
        assertEquals("x", eval("a.xs[0].v", scope))
    }

    @Test
    fun pathFailuresAreHonest() {
        val scope = jsonScope("""{"a":{"b":42},"xs":[10]}""")
        // 缺失字段 / 越界下标 / 标量取段 → Err（不猜测不虚构——11.2 纪律）
        assertTrue(err("a.missing", scope)?.contains("路径不存在") == true)
        assertTrue(err("xs[5]", scope)?.contains("下标越界") == true)
        assertTrue(err("a.b.c", scope)?.contains("路径类型不符") == true)
        assertTrue(err("xs[0].x", scope)?.contains("路径类型不符") == true)
        assertTrue(err("n.x", scope)?.contains("路径中断") == true)
    }

    @Test
    fun mapAndListScopesSupported() {
        // MessageScope 前瞻形态（Map/List）
        val mapScope = object : ExprEvalScope {
            override fun has(name: String) = name == "a"
            override fun get(name: String): Any? = mapOf("b" to 7.0)
        }
        assertEquals(7.0, eval("a.b", mapScope))
        val listScope = object : ExprEvalScope {
            override fun has(name: String) = name == "xs"
            override fun get(name: String): Any? = listOf(1.0, 2.0)
        }
        assertEquals(2.0, eval("xs[1]", listScope))
    }

    @Test
    fun dynamicIndexRejected() {
        // 动态下标/字符串下标 → 解析失败 → 字面量降级（11.2「不允许动态计算数组索引」）
        assertNull(parseExpression("xs[0+1]"))
        assertNull(parseExpression("""xs["a"]"""))
    }

    // ---- N-4-2：数组/对象字面量（控件 options/marks 数据前提，specs/05 §3.3） ----

    @Test
    fun arrayLiteral() {
        assertEquals(listOf(1.0, 2.0, 3.0), eval("[1, 2, 3]"))
        assertEquals(emptyList<Any?>(), eval("[]"))
        assertEquals(listOf("a", "b"), eval("""["a", "b"]"""))
        assertEquals(listOf(1.0, listOf(2.0, 3.0)), eval("[1, [2, 3]]")) // 嵌套数组
        assertEquals(listOf(true, null, 1.0), eval("[true, null, 1]"))
    }

    @Test
    fun objectLiteral() {
        val m = eval("""{label: "A", value: 1}""")
        assertTrue(m is Map<*, *>)
        assertEquals("A", (m as Map<*, *>)["label"])
        assertEquals(1.0, m["value"])
        assertEquals(emptyMap<String, Any?>(), eval("{}"))
        // 数组内对象（segmented options 典型形态）
        assertEquals(
            listOf(mapOf("l" to "x"), mapOf("l" to "y")),
            eval("""[{l: "x"}, {l: "y"}]"""),
        )
        // 字符串键
        assertEquals("v", (eval("""{"k": "v"}""") as Map<*, *>)["k"])
    }

    @Test
    fun literalMalformedDegrades() {
        assertNull(parseExpression("[1, 2"))     // 未闭合
        assertNull(parseExpression("[1, 2,]"))   // 尾逗号不支持
        assertNull(parseExpression("{a: }"))     // 值缺失
        assertNull(parseExpression("{1: 2}"))    // 数字键（仅标识符/字符串键）
        assertNull(parseExpression("[1 2]"))     // 缺逗号
    }

    @Test
    fun literalIndexNotSupportedV1() {
        // v1 边界（如实登记）：字面量后直接下标（["a","b"][0]）不支持——下标访问仅限标识符路径
        assertNull(parseExpression("""["a","b"][0]"""))
    }

    // ---- AR-12：&&/|| 短路契约（JS 语义——右操作数仅在需要时求值；Astra 独立审查登记） ----

    @Test
    fun logicalShortCircuitContract() {
        // false && missing = false（右操作数不求值——缺失标识符不致 Err）
        assertEquals(false, eval("false && missing"))
        // true || missing = true（右操作数不求值）
        assertEquals(true, eval("true || missing"))
        // false || missing = 仍 Err（右操作数需要——诚实失败，字面量降级）
        assertNotNull(err("false || missing"))
        // 操作数返回语义保留：true && 42 = 42 / false || "x" = "x"
        assertEquals(42.0, eval("true && 42"))
        assertEquals("x", eval("""false || "x""""))
        // 短路链：false && missing || true = true
        assertEquals(true, eval("false && missing || true"))
    }

    // ---- AR-18：对抗性深嵌套 → 降级不崩溃 ----

    @Test
    fun deepNestingDegradesNotCrash() {
        // 200 层嵌套 → 深度上限 → ParseException → null（字面量降级，无 StackOverflow）
        val deep = "(".repeat(200) + "1" + ")".repeat(200)
        assertNull(parseExpression(deep))
        // 上限内（60 层）正常解析；常规表达式不受影响
        assertNotNull(parseExpression("(".repeat(60) + "1" + ")".repeat(60)))
        assertNotNull(parseExpression("(((1)))"))
        // AR-18 加固回归（Astra 交叉审计）：unary 链/扁平链/超长 token 均降级不崩溃
        assertNull(parseExpression("!".repeat(500) + "x")) // unary 自递归深度上限（不经 ternary）
        assertNull(parseExpression((1..2000).joinToString("+"))) // 扁平链 token 上限（3999 token > 1024）
        // AR-18 v2（Astra 裁决）：边界内最长链**真实求值**（非仅 parse 非 null）——100 项扁平链左深 AST ev 递归在界内
        assertEquals(5050.0, eval((1..100).joinToString("+")))
        // 混合嵌套（unary+比较+逻辑+括号）界内真实求值
        assertEquals(true, eval("!false && (1 + 2 > 2 || false)"))
        // 三元嵌套界内真实求值
        assertEquals("y", eval("false ? \"x\" : \"y\""))
    }
}
