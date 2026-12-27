package ai.roleplay.domain.prompt

import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.domain.provider.ChatMessage
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-LOCK：锁定消息在预算裁剪中的最高保留语义。 */
class PromptEngineLockTest {

    private fun build(history: List<ChatMessage>, budget: Int) = PromptEngine.build(
        PromptEngine.Inputs(
            systemBase = "基",
            character = null,
            characterFields = emptyList(),
            worldEntries = emptyList(),
            worldStateLines = emptyList(),
            memories = emptyList(),
            relationships = emptyList(),
            sceneText = null,
            knowledgeHits = emptyList(),
            history = history,
        ),
        budgetTokens = budget,
    )

    @Test
    fun pinnedOldMessageSurvivesTrimming() {
        val pinnedContent = "关键剧情".repeat(30)
        val fillerContent = "填充内容".repeat(300)
        val pinnedOld = ChatMessage("user", pinnedContent, pinned = true)
        val filler = ChatMessage("assistant", fillerContent)
        val recent = ChatMessage("user", "最近一条")
        // 预算：系统 + pinned + recent + 1/4 填充量 → 填充必被裁，pinned/recent 必存活
        val budget = TokenEstimator.estimate("基") + TokenEstimator.estimate(pinnedContent) +
            TokenEstimator.estimate("最近一条") + TokenEstimator.estimate(fillerContent) / 4
        val result = build(listOf(pinnedOld, filler, recent), budget)
        assertTrue("锁定的旧消息必须存活", result.messages.any { it.pinned })
        assertTrue("最近消息应保留", result.messages.any { it.content == "最近一条" })
        assertTrue("超预算填充应被裁剪", result.messages.none { it.content == fillerContent })
    }

    @Test
    fun unpinnedOldMessagesTrimmedFirst() {
        val oldContent = "旧内容".repeat(200)
        val recent = ChatMessage("user", "最近")
        val budget = TokenEstimator.estimate("基") + TokenEstimator.estimate("最近") +
            TokenEstimator.estimate(oldContent) / 4
        val result = build(listOf(ChatMessage("user", oldContent), recent), budget)
        assertTrue("未锁定旧消息应被裁剪", result.messages.none { it.content == oldContent })
        assertTrue(result.messages.any { it.content == "最近" })
    }

    @Test
    fun pinnedFlagPreservedThroughBuild() {
        val result = build(listOf(ChatMessage("user", "hi", pinned = true)), budget = 1000)
        assertTrue("pinned 标记应贯穿构建结果", result.messages.any { it.role == "user" && it.pinned })
    }
}