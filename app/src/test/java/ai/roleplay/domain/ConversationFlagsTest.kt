package ai.roleplay.domain

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1-6：会话级设置标志（settingsJson 合并写）——pinned/locked 等。 */
class ConversationFlagsTest {

    private fun store(): InMemoryMessageStore {
        val s = InMemoryMessageStore()
        s.createConversation(
            ConversationRow("c1", "会话", ConversationMode.CHAT, "br1", settingsJson = """{"existing":true}""")
        )
        s.createBranch(BranchRow("br1", "c1", "主线", null, null, true))
        return s
    }

    @Test
    fun defaultFalse() {
        val s = store()
        assertFalse(s.getConversationFlag("c1", "pinned"))
        assertFalse(s.getConversationFlag("c1", "locked"))
    }

    @Test
    fun setGetRoundTripAndMergePreservesOtherKeys() {
        val s = store()
        s.setConversationFlag("c1", "pinned", true)
        assertTrue(s.getConversationFlag("c1", "pinned"))
        assertFalse(s.getConversationFlag("c1", "locked"))
        // 合并写：其他键保留
        val json = org.json.JSONObject(s.getConversation("c1")!!.settingsJson)
        assertTrue(json.optBoolean("existing", false))
        assertTrue(json.optBoolean("pinned", false))
    }

    @Test
    fun overwriteAndUnset() {
        val s = store()
        s.setConversationFlag("c1", "pinned", true)
        s.setConversationFlag("c1", "pinned", false)
        assertFalse(s.getConversationFlag("c1", "pinned"))
    }

    @Test
    fun unknownConversationSafe() {
        val s = store()
        assertFalse(s.getConversationFlag("nope", "pinned"))
        s.setConversationFlag("nope", "pinned", true) // 不崩即通过
    }

    @Test
    fun invalidJsonFallsBackAndRebuilds() {
        val s = InMemoryMessageStore()
        s.createConversation(ConversationRow("c2", "坏 JSON", ConversationMode.CHAT, "br2", settingsJson = "not-json"))
        s.createBranch(BranchRow("br2", "c2", "主线", null, null, true))
        assertFalse(s.getConversationFlag("c2", "pinned")) // 坏 JSON → false
        s.setConversationFlag("c2", "pinned", true)        // 从空对象重建
        assertTrue(s.getConversationFlag("c2", "pinned"))
    }
}