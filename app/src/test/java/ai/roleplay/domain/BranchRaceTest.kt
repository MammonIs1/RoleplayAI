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

    @Test
    fun withoutBranchIdStillUsesActiveBranch() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        // 旧行为：不传 branchId → 写当前活跃分支（向后兼容）
        val (mid, _) = uc.appendMessage("conv1", "普通追加", SpeakerType.USER)
        assertTrue(s.branchMessages("brA").any { it.messageId == mid })
    }
}