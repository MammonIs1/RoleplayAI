package ai.roleplay.ui.chat

import ai.roleplay.core.model.SpeakerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MessageScopeCacheTest {
    private fun message(id: String, version: String = "v1") = ChatUiMessage(
        id = "$id@$version", content = "<input/>", isUser = false, speakerType = SpeakerType.AGENT,
        messageId = id, versionId = version,
    )

    @Test fun onlyCleanScopesAreEvictedInAccessOrder() {
        val cache = MessageScopeCache(3)
        val edited = cache.scopeFor(message("a"), false)!!
        edited.set("input", "draft")
        val b = cache.scopeFor(message("b"), false)
        cache.scopeFor(message("c"), false)
        assertSame(b, cache.scopeFor(message("b"), false))
        cache.scopeFor(message("d"), false)
        assertEquals(setOf("a", "b", "d"), cache.messageIds())
        assertEquals("draft", cache.scopeFor(message("a"), false)!!.peek("input"))
    }

    @Test fun atCapacityKeepDraftsAndFailClosedUntilReleased() {
        val cache = MessageScopeCache(1)
        val original = cache.scopeFor(message("a"), false)!!
        original.set("x", "keep me")
        assertNull(cache.scopeFor(message("a", "v2"), false))
        assertSame(original, cache.scopeFor(message("a"), false))
        cache.discardDetached(cache.messageIds(), emptySet(), null)
        assertEquals(setOf<String>(), cache.messageIds())
        assertEquals(emptySet<String>(), cache.scopeFor(message("b"), false)!!.writtenKeys())
    }

    @Test fun delayedPruneProtectsOtherBranchesUndoAndNewMessages() {
        val cache = MessageScopeCache()
        val first = cache.scopeFor(message("gone"), false)
        val second = cache.scopeFor(message("gone", "v2"), false)
        assertNotSame(first, second)
        val shared = cache.scopeFor(message("shared"), false)
        val undoable = cache.scopeFor(message("undo"), false)
        val candidates = cache.messageIds()
        cache.scopeFor(message("new"), false)
        cache.discardDetached(candidates, setOf("shared"), "undo")
        assertEquals(setOf("shared", "undo", "new"), cache.messageIds())
        assertSame(shared, cache.scopeFor(message("shared"), false))
        assertSame(undoable, cache.scopeFor(message("undo"), false))
        assertNotSame(first, cache.scopeFor(message("gone"), false))
        assertNotSame(second, cache.scopeFor(message("gone", "v2"), false))
    }

    @Test fun regeneratedClosedBlocksCannotUsePreviousVersionState() {
        val cache = MessageScopeCache()
        val msg = message("a")
        val scope = cache.scopeFor(msg, false)
        assertNull(cache.scopeFor(msg, true))
        assertNull(cache.scopeFor(message("u").copy(isUser = true), false))
        assertNull(cache.scopeFor(message("p").copy(content = "普通消息"), false))
        assertEquals(setOf("a"), cache.messageIds())
        assertSame(scope, cache.scopeFor(msg, false))
    }
}
