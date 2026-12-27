package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.repo.MessageRow
import ai.roleplay.domain.repo.MessageVersionRow
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 孤儿消息修复工具单测（W0-09 后续；InMemory 双实现之一同时被验证）。 */
class OrphanRepairTest {

    private fun store(active: String? = "brMain"): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("conv1", "会话", ConversationMode.CHAT, active))
        s.createBranch(BranchRow("brMain", "conv1", "主线", null, null, true))
        return s
    }

    /** 健康消息：进分支。 */
    private fun healthy(s: InMemoryMessageStore, id: String, at: Long) {
        s.createMessage(MessageRow(id, "conv1", null, SpeakerType.USER))
        s.createVersion(MessageVersionRow("v-$id", id, "内容-$id", VersionSource.USER_INPUT, null, createdAt = at))
        s.appendToBranch("brMain", id, "v-$id")
    }

    /** 孤儿消息：有版本、无分支行（历史 CASCADE 缺陷形态）。 */
    private fun orphan(s: InMemoryMessageStore, id: String, at: Long) {
        s.createMessage(MessageRow(id, "conv1", null, SpeakerType.AGENT))
        s.createVersion(MessageVersionRow("v-$id", id, "内容-$id", VersionSource.AI_GENERATION, null, createdAt = at))
    }

    @Test
    fun detectOnlyOrphans() {
        val s = store()
        healthy(s, "m0", 10)
        orphan(s, "m1", 20)
        val orphans = s.findOrphanMessages()
        assertEquals(1, orphans.size)
        assertEquals("m1", orphans[0].id)
    }

    @Test
    fun repairReattachesChronologicallyToActiveBranch() {
        val s = store()
        healthy(s, "m0", 10)
        orphan(s, "m1", 100) // 后生成
        orphan(s, "m2", 50)  // 先插入但时间更早
        val uc = InsertDeleteUseCase(s)
        val report = uc.repairOrphanMessages()
        assertEquals(2, report.fixed)
        assertEquals(0, report.skipped)
        assertEquals(2, report.byConversation["conv1"])
        val rows = s.branchMessages("brMain")
        assertEquals("m0", rows[0].messageId)      // 原有消息在前
        assertEquals("m2", rows[1].messageId)      // 时间序：50 先
        assertEquals("m1", rows[2].messageId)      // 100 后
    }

    @Test
    fun fallbackToMainBranchWhenNoActive() {
        val s = store(active = null)
        orphan(s, "m1", 10)
        val report = InsertDeleteUseCase(s).repairOrphanMessages()
        assertEquals(1, report.fixed)
        assertTrue(s.branchMessages("brMain").any { it.messageId == "m1" })
    }

    @Test
    fun skipWhenNoVersion() {
        val s = store()
        s.createMessage(MessageRow("mX", "conv1", null, SpeakerType.AGENT)) // 无版本行
        val report = InsertDeleteUseCase(s).repairOrphanMessages()
        assertEquals(0, report.fixed)
        assertEquals(1, report.skipped)
    }

    @Test
    fun skipWhenConversationGone() {
        val s = store()
        s.createMessage(MessageRow("mGone", "convDeleted", null, SpeakerType.AGENT))
        s.createVersion(MessageVersionRow("vG", "mGone", "x", VersionSource.AI_GENERATION, null, createdAt = 1))
        val report = InsertDeleteUseCase(s).repairOrphanMessages()
        assertEquals(0, report.fixed)
        assertEquals(1, report.skipped)
    }

    @Test
    fun noOrphansNoOp() {
        val s = store()
        healthy(s, "m0", 10)
        healthy(s, "m1", 20)
        val report = InsertDeleteUseCase(s).repairOrphanMessages()
        assertEquals(0, report.fixed)
        assertEquals(0, report.skipped)
        assertTrue(report.byConversation.isEmpty())
    }
}