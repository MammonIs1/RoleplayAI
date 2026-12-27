package ai.roleplay.domain.generation

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A-4：GenerationContext 快照语义——capture 后 store 状态变化不得影响已捕获上下文（W0-01 类型级保证）。 */
class GenerationContextTest {

    private fun store(mode: ConversationMode = ConversationMode.CHAT): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(
            ConversationRow(
                "conv1", "会话", mode, "brA",
                modelConfigId = "mc1", reasoningLevel = "high",
            )
        )
        s.createBranch(BranchRow("brA", "conv1", "主线", null, null, true))
        s.createBranch(BranchRow("brB", "conv1", "分支B", "brA", null, false))
        return s
    }

    @Test
    fun captureFreezesBranchSnapshot() {
        val s = store()
        val ctx = GenerationContext.capture(s, "conv1")!!
        assertEquals("brA", ctx.branchId)
        // 生成中用户切分支——ctx 不得漂移（W0-01 核心语义）
        s.setActiveBranch("conv1", "brB")
        assertEquals("brA", ctx.branchId)
        assertEquals("brA", ctx.conversation.activeBranchId)
    }

    @Test
    fun captureFreezesModelConfigAndReasoning() {
        val s = store()
        val ctx = GenerationContext.capture(s, "conv1")!!
        assertEquals("mc1", ctx.modelConfigId)
        assertEquals("high", ctx.reasoningLevel)
        // 生成中改配置——ctx 绑定不变
        s.setModelConfig("conv1", "mc2")
        assertEquals("mc1", ctx.modelConfigId)
        assertEquals("high", ctx.reasoningLevel)
    }

    @Test
    fun captureNullForUnknownConversation() {
        assertNull(GenerationContext.capture(store(), "nope"))
    }

    @Test
    fun isGroupRoundClassification() {
        assertTrue(GenerationContext.capture(store(ConversationMode.GROUP), "conv1")!!.isGroupRound)
        assertTrue(GenerationContext.capture(store(ConversationMode.ARENA), "conv1")!!.isGroupRound)
        assertFalse(GenerationContext.capture(store(ConversationMode.CHAT), "conv1")!!.isGroupRound)
        assertFalse(GenerationContext.capture(store(ConversationMode.ROLEPLAY), "conv1")!!.isGroupRound)
        assertFalse(GenerationContext.capture(store(ConversationMode.CUSTOM), "conv1")!!.isGroupRound)
    }

    @Test
    fun nullActiveBranchSurfacesAsNullBranchId() {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("convX", "会话", ConversationMode.CHAT, null))
        val ctx = GenerationContext.capture(s, "convX")!!
        assertNull("无活跃分支 → branchId=null（调用方处理）", ctx.branchId)
    }
}