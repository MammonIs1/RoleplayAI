package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W0-01 分支竞态回归测试（审计 E-09）：
 * 生成任务必须以启动时快照的 branchId 落库——生成期间用户切换活跃分支，
 * 写入不得漂移到新分支。不传 branchId 的旧调用保持读活跃分支（向后兼容）。
 */
class BranchRaceTest {

    private fun store(): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("conv1", "测试会话", ConversationMode.CHAT, "brA"))
        s.createBranch(BranchRow("brA", "conv1", "主线", null, null, true))
        s.createBranch(BranchRow("brB", "conv1", "分支B", "brA", null, false))
        return s
    }

    @Test
    fun appendMessageWithSnapshotBranchIgnoresActiveSwitch() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        // 模拟生成期间用户切换活跃分支到 B
        s.setActiveBranch("conv1", "brB")
        // 生成任务用启动时快照 branchId=brA 写入
        val (mid, _) = uc.appendMessage(
            "conv1", "AI 回复", SpeakerType.AGENT,
            source = VersionSource.AI_GENERATION, branchId = "brA",
        )
        assertTrue("应写入快照分支 A", s.branchMessages("brA").any { it.messageId == mid })
        assertFalse("不得漂移到活跃分支 B", s.branchMessages("brB").any { it.messageId == mid })
    }

    @Test
    fun insertAgentMessageWithSnapshotBranch() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        s.setActiveBranch("conv1", "brB")
        val (mid, _) = uc.insertAgentMessage("conv1", 1, "继续内容", branchId = "brA")
        assertTrue(s.branchMessages("brA").any { it.messageId == mid })
        assertFalse(s.branchMessages("brB").any { it.messageId == mid })
    }

    @Test
    fun insertUserMessageWithSnapshotBranch() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        s.setActiveBranch("conv1", "brB")
        val (mid, _) = uc.insertUserMessage("conv1", 1, "用户消息", branchId = "brA")
        assertTrue(s.branchMessages("brA").any { it.messageId == mid })
        assertFalse(s.branchMessages("brB").any { it.messageId == mid })
    }

    // ---- W0-01 读侧（GPT-6.3 Astra 03 报告②实测证据）：读写分支统一 ----

    @Test
    fun buildRequestMessagesWithSnapshotBranchReadsSnapshotNotActive() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        uc.appendMessage("conv1", "A支消息", SpeakerType.USER, source = VersionSource.USER_INPUT, branchId = "brA")
        uc.appendMessage("conv1", "B支消息", SpeakerType.USER, source = VersionSource.USER_INPUT, branchId = "brB")
        val cb = ai.roleplay.domain.context.ContextBuilder(s)
        // 模拟生成期间切换活跃分支到 B
        s.setActiveBranch("conv1", "brB")
        // 读侧修复：传冻结快照 branchId=brA → 读 A 内容（与写侧同源，杜绝「读 B 写 A」）
        val readA = cb.buildRequestMessages("conv1", branchId = "brA")
        assertTrue(readA.any { it.content == "A支消息" })
        assertFalse("快照分支读取不得混入活跃分支内容", readA.any { it.content == "B支消息" })
        // 旧语义兼容：不传 branchId → 读当前活跃分支
        val readActive = cb.buildRequestMessages("conv1")
        assertTrue(readActive.any { it.content == "B支消息" })
    }

    @Test
    fun generationContextCaptureAlignsReadAndWriteBranch() {
        // 全链路：capture(A) → 切 B → 读用 ctx.branchId + 写用 ctx.branchId → 全部在 A
        val s = store()
        val uc = InsertDeleteUseCase(s)
        uc.appendMessage("conv1", "前置消息", SpeakerType.USER, source = VersionSource.USER_INPUT, branchId = "brA")
        val ctx = ai.roleplay.domain.generation.GenerationContext.capture(s, "conv1")!!
        org.junit.Assert.assertEquals("brA", ctx.branchId)
        s.setActiveBranch("conv1", "brB") // 生成中切换
        val cb = ai.roleplay.domain.context.ContextBuilder(s)
        val history = cb.buildRequestMessages("conv1", branchId = ctx.branchId)
        assertTrue(history.any { it.content == "前置消息" })
        // 写侧（既有 W0-01）+ 读侧同源
        val (mid, _) = uc.appendMessage("conv1", "AI 回复", SpeakerType.AGENT, source = VersionSource.AI_GENERATION, branchId = ctx.branchId)
        assertTrue(s.branchMessages("brA").any { it.messageId == mid })
        assertFalse(s.branchMessages("brB").any { it.messageId == mid })
    }

    @Test
    fun withoutBranchIdStillUsesActiveBranch() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        // 旧行为：不传 branchId → 写当前活跃分支（向后兼容）
        val (mid, _) = uc.appendMessage("conv1", "普通追加", SpeakerType.USER)
        assertTrue(s.branchMessages("brA").any { it.messageId == mid })
    }
}