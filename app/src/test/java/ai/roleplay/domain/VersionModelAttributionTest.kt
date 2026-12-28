package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 版本模型归属测试（真机验证发现的审计缺口）：
 * AI 生成路径（autoGenerate 草稿/完成/异常、继续生成、群聊轮）此前不传 modelConfigId，
 * 版本无模型归属（仅 regenerate 路径有）。修复后全部 AI 生成路径版本携带 resolved.model。
 */
class VersionModelAttributionTest {

    private fun store(): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("conv1", "会话", ConversationMode.CHAT, "brMain"))
        s.createBranch(BranchRow("brMain", "conv1", "主线", null, null, true))
        return s
    }

    @Test
    fun appendMessagePersistsModelAttribution() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        val (mid, _) = uc.appendMessage(
            "conv1", "生成内容", SpeakerType.AGENT,
            source = VersionSource.AI_GENERATION, modelConfigId = "gpt-test",
        )
        val v = s.versionsOf(mid).single()
        assertEquals("gpt-test", v.modelConfigId)
    }

    @Test
    fun appendMessageWithoutModelStaysNull() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        val (mid, _) = uc.appendMessage("conv1", "用户输入", SpeakerType.USER)
        assertNull("用户消息无模型归属", s.versionsOf(mid).single().modelConfigId)
    }

    @Test
    fun insertAgentMessagePersistsModelAttribution() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        val (mid, _) = uc.insertAgentMessage("conv1", 0, "续写内容", modelConfigId = "qwen-test")
        assertEquals("qwen-test", s.versionsOf(mid).single().modelConfigId)
    }

    @Test
    fun insertAgentMessageGreetingStaysNull() {
        val s = store()
        val uc = InsertDeleteUseCase(s)
        val (mid, _) = uc.insertAgentMessage("conv1", 0, "开场白")
        assertNull("静态开场白无模型归属", s.versionsOf(mid).single().modelConfigId)
    }
}