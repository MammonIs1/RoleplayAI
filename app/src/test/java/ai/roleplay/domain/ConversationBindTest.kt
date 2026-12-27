package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import org.junit.Assert.assertEquals
import org.junit.Test

/** A1-P1-5：会话绑角（setCharacterIds）——空态 chips 的数据层。 */
class ConversationBindTest {

    private fun store(): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("c1x", "会话", ConversationMode.CHAT, "br1"))
        s.createBranch(BranchRow("br1", "c1x", "主线", null, null, true))
        return s
    }

    @Test
    fun bindWritesJsonArray() {
        val s = store()
        s.setCharacterIds("c1x", listOf("ch1", "ch2"))
        assertEquals("""["ch1","ch2"]""", s.getConversation("c1x")!!.characterIdsJson)
    }

    @Test
    fun rebindOverwrites() {
        val s = store()
        s.setCharacterIds("c1x", listOf("ch1"))
        s.setCharacterIds("c1x", listOf("ch2"))
        assertEquals("""["ch2"]""", s.getConversation("c1x")!!.characterIdsJson)
    }

    @Test
    fun unbindWithEmptyList() {
        val s = store()
        s.setCharacterIds("c1x", listOf("ch1"))
        s.setCharacterIds("c1x", emptyList())
        assertEquals("[]", s.getConversation("c1x")!!.characterIdsJson)
    }

    @Test
    fun unknownConversationSafe() {
        val s = store()
        s.setCharacterIds("nope", listOf("ch1")) // 不崩即通过
    }
}