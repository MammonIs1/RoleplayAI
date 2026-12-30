package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressionBudgetTest {
    private fun scope(value: Any?) = object : ExprEvalScope {
        override fun has(name: String) = name == "v"
        override fun get(name: String) = value
    }

    private fun run(raw: String, env: ExprEvalScope = EmptyExprScope) =
        evaluateExpression(requireNotNull(parseExpression(raw)), env)

    private fun value(raw: String, env: ExprEvalScope = EmptyExprScope) = (run(raw, env) as EvalOutcome.Ok).value
    private fun error(raw: String, env: ExprEvalScope = EmptyExprScope) = (run(raw, env) as EvalOutcome.Err).reason

    @Test fun rawLimitCountsPaddingBeforeTrimmingAndUtf16BeforeUnescaping() {
        val padded = " ".repeat(8191) + "7"
        val quoted = "'" + "🍏".repeat(4095) + "'"
        assertEquals(7.0, value(padded))
        assertEquals(8190, (value(quoted) as String).length)
        assertNull(parseExpression(" $padded"))
        assertNull(parseExpression("$quoted "))
        assertNull(parseExpression("0".repeat(129)))
        assertEquals(0.0, value("0".repeat(128)))
    }

    @Test fun fullTokenBoundaryActuallyEvaluatesAndPreservesLeftAssociation() {
        val chain = List(512) { "1" }.joinToString("+")
        assertEquals(512.0, value(chain))
        assertEquals(510.0, value("-$chain  ")) // 恰好 1024 个词元
        assertNull(parseExpression("--$chain"))
        assertNull(parseExpression("$chain+1"))
        assertEquals(5.0, value("20/2*3%11-2-1"))
        assertEquals("334", value("1+2+'3'+4"))
        assertEquals(3.0, value("(".repeat(60) + "1+2" + ")".repeat(60)))
    }

    @Test fun flatLogicSkipsExactlyTheUnneededOperands() {
        val trap = object : ExprEvalScope {
            override fun has(name: String): Boolean = throw AssertionError("不应访问 $name")
            override fun get(name: String): Any = throw AssertionError("不应读取 $name")
        }
        assertEquals("done", value("false" + " && v".repeat(500) + " || 1 && 'done' || v", trap))
        assertEquals(42.0, value("true || v && 42", trap)) // && 与 || 同优先级，沿用本地文法
        assertEquals(true, value("true ? true : v", trap))
        assertEquals("ok", value("false && v || 'ok'", scope("x".repeat(65537))))
    }

    @Test fun structuralDepthChecksEvenUnselectedBranchesAndMixedPrecedence() {
        var raw = "1"
        repeat(31) { raw = "1+1*($raw)" }
        assertEquals(32.0, value(raw)) // 63 层：不是括号重入数
        assertEquals(-32.0, value("-($raw)")) // 64 层
        assertEquals(33.0, value("1+($raw*1)")) // 尾部乘法并入同级链，只增加一层
        assertNull(parseExpression("1+1*($raw)")) // 65 层
        assertNull(parseExpression("true ? 1 : -($raw)"))
    }

    @Test fun manualAstIsBoundedAtEvaluationToo() {
        var node: ExprNode = ExprNode.NumberLit(0.0)
        repeat(5000) { node = ExprNode.Binary("+", node, ExprNode.NumberLit(1.0)) }
        assertTrue(evaluateExpression(node, EmptyExprScope) is EvalOutcome.Err)
        val huge = object : AbstractList<ExprNode>() {
            override val size = Int.MAX_VALUE
            override fun get(index: Int): ExprNode = throw AssertionError("未预留不得取项")
        }
        assertTrue(evaluateExpression(ExprNode.ArrayLit(huge), EmptyExprScope) is EvalOutcome.Err)
    }

    @Test fun literalEntriesAreReservedAcrossObjectsAndNestedArrays() {
        fun entries(n: Int) = List(n) { "0" }.joinToString(",")
        assertEquals(320, (value("[${entries(320)}]") as List<*>).size)
        assertNull(parseExpression("[${entries(321)}]"))
        assertNotNull(parseExpression("{a:[${entries(318)}],b:0}"))
        assertNull(parseExpression("{a:[${entries(319)}],b:0}"))
    }

    @Test fun pathsHaveBothSegmentAndIndexLimits() {
        var nested: Any = 42
        repeat(16) { nested = listOf(mapOf("x" to nested)) }
        val path = "v" + "[0].x".repeat(16)
        assertEquals(42, value(path, scope(nested)))
        assertNull(parseExpression("$path.x"))
        assertNull(parseExpression("v[4096]"))
        assertNull(parseExpression("v[" + "0".repeat(11) + "]"))
        assertEquals(4095, value("v[4095]", scope(List(4096) { it })))
    }

    @Test fun nonRandomAccessPathPaysBeforeWalkingTheList() {
        var reads = 0
        val xs = object : AbstractList<Int>() {
            override val size = 4096
            override fun get(index: Int) = ++reads
        }
        assertTrue(error("v[4095]+v[4095]+v[4095]", scope(xs)).contains("步骤"))
        assertEquals(2, reads)
    }

    @Test fun stopAtFuelBoundaryAndNeverReadNextBinding() {
        val env = object : ExprEvalScope {
            override fun has(name: String): Boolean = throw AssertionError("用完后不能查询")
            override fun get(name: String): Any = throw AssertionError("用完后不能读取")
        }
        val expressions = ExpressionSession()
        val atom = ExprNode.BoolLit(true)
        repeat(10_000) { assertEquals(EvalOutcome.Ok(true), expressions.evaluate(atom, env)) }
        val limited = try {
            expressions.evaluate(ExprNode.Ident("v"), env)
            false
        } catch (_: JsxLimit) { true }
        assertTrue(limited)
        assertEquals(EvalOutcome.Ok(true), ExpressionSession().evaluate(atom, env))
    }

    @Test fun hugeAndRepeatedStringsAreRejectedBeforeConcatenatingOrComparing() {
        val payload = "x".repeat(32768)
        assertEquals(65536, (value("v+v", scope(payload)) as String).length)
        assertTrue(error("v+v", scope(payload + "x")).contains("拼接"))
        // 最终仅 49,152 单元，累计复制超过 65,536，不能只查最后结果。
        assertTrue(error("v+v+v", scope("y".repeat(16384))).contains("拼接"))
        assertTrue(error("v=='ok'", scope("x".repeat(65537))).contains("文字"))
    }

    @Test fun collectionsNeverStringifyEvenInArithmeticAndDiagnostics() {
        val trap = object : AbstractList<Any>() {
            override val size = Int.MAX_VALUE
            override fun get(index: Int): Any = throw AssertionError("不可迭代")
            override fun toString(): String = throw AssertionError("不可字符串化")
        }
        for (raw in listOf("''+v", "v+''", "-v", "v*2", "1<v")) {
            assertTrue(error(raw, scope(trap)).isNotEmpty())
        }
        assertNull(fmt(trap))
        assertEquals("Ok(…)", run("v", scope(trap)).toString())
    }

    @Test fun diagnosticsContainNeitherValuesNorIdentifierText() {
        for (reason in listOf(
            error("v-0", scope("privateText")), error("v<2", scope("privateText")),
            error("privateText"), error("v.privateText", scope(emptyMap<String, String>())),
            (BlockDirective.resolveIf(listOf(RenderPart.Branch("privateText", null, emptyList())), EmptyExprScope)
                as BlockDirective.IfResolution.Degrade).reason,
        )) assertFalse(reason.contains("privateText"))
    }

    @Test fun jsonNumbersUseTheSameTruthAndOrderingAsLiteralsAndNeverDisplayInfinity() {
        assertEquals("fallback", value("v || 'fallback'", scope(0)))
        assertEquals(true, value("v < 2", scope(1)))
        assertTrue(error("v * 2", scope(Double.MAX_VALUE)).contains("非有限"))
        assertTrue(error("v", scope(Double.NaN)).contains("非有限"))
        assertNull(fmt(Double.POSITIVE_INFINITY))
    }
}
