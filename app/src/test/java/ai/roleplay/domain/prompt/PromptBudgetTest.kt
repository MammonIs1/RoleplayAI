package ai.roleplay.domain.prompt

import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.domain.provider.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W0-04 预算完整性测试：prefix/suffix/作者注释（fixedExtra）计入预算，total=最终消息真实估算。 */
class PromptBudgetTest {

    private fun inputs(
        history: List<ChatMessage> = emptyList(),
        presets: List<PromptEngine.PresetModule> = emptyList(),
        fixedExtra: Int = 0,
    ) = PromptEngine.Inputs(
        systemBase = "", character = null, characterFields = emptyList(),
        worldEntries = emptyList(), worldStateLines = emptyList(),
        memories = emptyList(), relationships = emptyList(),
        sceneText = null, knowledgeHits = emptyList(),
        history = history, presetModules = presets, fixedExtraTokens = fixedExtra,
    )

    @Test
    fun fixedExtraCountedInTotal() {
        val r = PromptEngine.build(inputs(fixedExtra = 100), budgetTokens = 1000)
        assertTrue("fixedExtra 应计入 total：${r.totalTokens}", r.totalTokens >= 100)
    }

    @Test
    fun prefixCountedWhenLastIsUser() {
        val prefix = "P".repeat(400)
        val r = PromptEngine.build(
            inputs(
                history = listOf(ChatMessage("user", "你好")),
                presets = listOf(PromptEngine.PresetModule(id = "p1", position = "user_prefix", content = prefix)),
            ),
            budgetTokens = 10000,
        )
        assertTrue("prefix 应计入 total", r.totalTokens >= TokenEstimator.estimate(prefix))
        assertTrue("最终消息确实拼接了 prefix", r.messages.last().content.startsWith(prefix))
    }

    @Test
    fun prefixNotCountedWhenNotAppended() {
        val r = PromptEngine.build(
            inputs(
                history = listOf(ChatMessage("assistant", "你好")),
                presets = listOf(PromptEngine.PresetModule(id = "p1", position = "user_prefix", content = "P".repeat(400))),
            ),
            budgetTokens = 10000,
        )
        // 最后一条非 user → prefix 不拼接 → 不计入（计数与实际使用一致）
        assertEquals(TokenEstimator.estimate("你好"), r.totalTokens)
    }

    @Test
    fun actualTotalMatchesFinalMessages() {
        val hist = (1..30).map { ChatMessage(if (it % 2 == 1) "user" else "assistant", "内容条目$it ".repeat(30)) }
        val r = PromptEngine.build(inputs(history = hist), budgetTokens = 400)
        assertEquals("total 应等于最终消息真实估算", r.messages.sumOf { TokenEstimator.estimate(it.content) }, r.totalTokens)
        assertTrue("预算受限应触发裁剪", r.totalTokens <= 400 || r.truncations.isNotEmpty())
    }

    @Test
    fun bigPrefixTrimsHistoryButKeepsFixed() {
        val prefix = "P".repeat(600)
        val hist = (1..19).map { ChatMessage(if (it % 2 == 1) "user" else "assistant", "内容$it ".repeat(40)) } // 以 user 结尾（prefix 拼接前提）
        val r = PromptEngine.build(
            inputs(
                history = hist,
                presets = listOf(PromptEngine.PresetModule(id = "p", position = "user_prefix", content = prefix)),
            ),
            budgetTokens = 500,
        )
        val pt = TokenEstimator.estimate(prefix)
        assertTrue("固定内容（prefix）应保留", r.messages.last().content.contains(prefix.take(50)))
        assertTrue("total ${r.totalTokens} 应 ≤ 预算+固定开销+容差", r.totalTokens <= 500 + pt + 20)
    }
}
