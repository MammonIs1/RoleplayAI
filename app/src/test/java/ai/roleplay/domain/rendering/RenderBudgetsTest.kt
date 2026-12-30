package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AR-15 渲染负载预算测试（纯部分：EachBudget 累积消费 + 构建器节点/深度测量）。
 * Compose 接线（NativeJsxBlock/renderParts 预算降级提示）无 JVM 测试——真机验证列设备清单。
 */
class RenderBudgetsTest {

    @Test
    fun eachBudgetConsumeWithinAndOver() {
        val b = EachBudget(10)
        assertTrue(b.tryConsume(6))
        assertEquals(6, b.used)
        assertTrue(b.tryConsume(4)) // 恰好满
        assertEquals(10, b.used)
        assertFalse(b.tryConsume(1)) // 超限拒绝
        assertEquals(10, b.used)     // 超限不累加
        assertFalse(b.tryConsume(-1)) // 负数拒绝
    }

    @Test
    fun eachBudgetCumulativeAcrossNesting() {
        // 累积预算覆盖嵌套乘积：外层 60 + 内层各 20×2 = 100 → 第三层超限
        val b = EachBudget(100)
        assertTrue(b.tryConsume(60))
        assertTrue(b.tryConsume(20))
        assertTrue(b.tryConsume(20))
        assertEquals(100, b.used)
        assertFalse(b.tryConsume(1)) // 累积满
    }

    @Test
    fun builderMeasuresNodeCountAndDepth() {
        val source = "<card><row><text>a</text></row><badge>x</badge></card>"
        val result = ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
        assertTrue("nodeCount 应被测量（=${result.nodeCount}）", result.nodeCount > 0)
        assertEquals("深度=3（card>row>text）", 3, result.maxDepth)
    }

    @Test
    fun builderDepthFlatVsNested() {
        val flat = ComponentTreeBuilder.build(
            "<card>a</card><card>b</card>",
            JsxScanner.scan("<card>a</card><card>b</card>", ComponentRegistry.classifier()),
        )
        assertEquals("扁平多根深度=1", 1, flat.maxDepth)
        val nested = ComponentTreeBuilder.build(
            "<card><card><card><card>x</card></card></card></card>",
            JsxScanner.scan("<card><card><card><card>x</card></card></card></card>", ComponentRegistry.classifier()),
        )
        assertEquals("嵌套深度=4", 4, nested.maxDepth)
        assertTrue("嵌套节点数应大于扁平", nested.nodeCount > flat.nodeCount)
    }

    @Test
    fun budgetDefaultsAreConservative() {
        assertTrue(RenderBudgets.maxSourceChars >= 1024)
        assertTrue(RenderBudgets.maxNodes in 100..100_000)
        assertTrue(RenderBudgets.maxDepth in 4..256)
        assertTrue(RenderBudgets.maxEachItems in 10..10_000)
        assertTrue(RenderBudgets.maxEachTotal in 100..100_000)
    }
}