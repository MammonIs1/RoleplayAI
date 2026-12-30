package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * AR-27b 会话级 Agent 绑定测试（specs/07 §3.2）：settingsJson.agentId 往返/解绑/容错。
 * InMemory 镜像 Room 语义（Room SQL 真机验证列设备清单——同 flag 先例）。
 */
class AgentBindingTest {

    private fun store(): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("conv1", "测试会话", ConversationMode.CHAT, "brA"))
        return s
    }

    @Test
    fun agentBindingRoundTrip() {
        val s = store()
        assertNull("初始未绑定", s.getConversationAgentId("conv1"))
        s.setConversationAgentId("conv1", "agent-1")
        assertEquals("agent-1", s.getConversationAgentId("conv1"))
        s.setConversationAgentId("conv1", "agent-2")
        assertEquals("覆盖写", "agent-2", s.getConversationAgentId("conv1"))
        s.setConversationAgentId("conv1", null)
        assertNull("解绑", s.getConversationAgentId("conv1"))
    }

    @Test
    fun agentBindingDoesNotClobberOtherSettings() {
        val s = store()
        s.setConversationFlag("conv1", "pinned", true)
        s.setConversationAgentId("conv1", "agent-1")
        assertEquals("pinned 键保留", true, s.getConversationFlag("conv1", "pinned"))
        assertEquals("agent-1", s.getConversationAgentId("conv1"))
        s.setConversationAgentId("conv1", null)
        assertEquals("解绑后 pinned 仍在", true, s.getConversationFlag("conv1", "pinned"))
    }

    @Test
    fun agentBindingMalformedJsonResilient() {
        val s = store()
        // 手工注入畸形 settingsJson——读取不崩溃（诚实 null）
        s.createConversation(ConversationRow("conv2", "畸形", ConversationMode.CHAT, "brB", settingsJson = "{not-json"))
        assertNull(s.getConversationAgentId("conv2"))
        s.setConversationAgentId("conv2", "agent-x") // 写入自愈（空对象重建）
        assertEquals("agent-x", s.getConversationAgentId("conv2"))
    }
}