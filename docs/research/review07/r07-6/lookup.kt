import ai.roleplay.ui.chat.*
import ai.roleplay.ui.chat.ChatViewModel.VersionUi
import ai.roleplay.ui.chats.ChatsUiState
import ai.roleplay.core.model.VersionSource
import java.util.concurrent.CountDownLatch

// Scenario
private class Hold {
    val ready = CountDownLatch(1)
    val permit = CountDownLatch(1)
    fun pause() {
        ready.countDown()
        check(permit.await(15, TimeUnit.SECONDS))
    }
}

private class Rig(db: Bridge, val conversationId: String) {
    val messageStore = RoomMessageStore(db.messageDao(), db, db.statsDao(), db.promptDao()) { 0L }
    private val container get() = this
    private val _characterNames = MutableStateFlow(emptyMap<String, String>())
    val chatHistory = ChatHistory(conversationId, messageStore, db.registryDao(), ::mapRow)
    val _loadError = MutableStateFlow<String?>(null)
    lateinit var viewModelScope: CoroutineScope
@@query@@
@@history@@
@@versions@@

    fun titles(query: String, showArchived: Boolean): JSONArray {
        val state = ChatsUiState(conversations = messageStore.allConversations())
@@titles@@
        return JSONArray(visible.map { it.title })
    }

    suspend fun previews(): JSONArray {
        val result = JSONArray()
        for (msg in chatHistory.window.value.messages.filter { it.versionCount > 1 }) {
            coroutineScope {
                viewModelScope = this
                loadVersions(msg.messageId, msg.versionId) { vs ->
                    for (v in vs) result.put(JSONArray(listOf(v.id, v.current, v.label, v.time,
                        @@preview@@, v.content)))
                }
            }
        }
        return result
    }
}

// Dispatch only named effect bodies, not Compose. Observe the scroll request, not pixels.
private class Screen(val vm: Rig) {
    private val window get() = vm.chatHistory.window.value
    private val messages get() = window.messages
    private val hasOlder get() = window.floor > 0
    private val loading = false
    private val isGenerating = false
    private val searchHits get() = vm.searchHits.value
    var searchCursor = 0
    var searchActive = true
    var searchQuery = ""
    var pendingJumpId: String? = null
    var followBottom = true
    var highlightedMsgId: String? = null
    private lateinit var scrollScope: CoroutineScope
    private val listState = this
    var scroll: Int? = null
    private fun scrollToItem(index: Int) { scroll = index }

@@jump@@
    fun close() { @@close@@ }
    fun advance() { @@advance@@ }
    suspend fun drive(block: () -> Unit) = coroutineScope {
        vm.viewModelScope = this
        scrollScope = this
        block()
    }
    fun lookup(text: String) {
        searchQuery = text
        vm.searchInConversation(searchQuery)
        searchCursor = 0
    }
    fun snapshot(stage: String): JSONObject {
        val daySeparated = run {
@@days@@
        }
        val ordered = daySeparated.map { if (it is String) it else (it as ChatUiMessage).id }
        val m = messages.singleOrNull { it.id == highlightedMsgId }
        val label = @@count@@
        return JSONObject().put("stage", stage).put("text", searchQuery).put("open", searchActive)
            .put("counter", label).put("size", messages.size).put("floor", window.floor)
            .put("branch", window.branchId).put("duplicates", ordered.size - ordered.toSet().size)
            .put("pending", pendingJumpId).put("error", vm._loadError.value)
            .put("hit", searchHits.getOrNull(searchCursor)?.snippet)
            .put("highlight", m?.id).put("body", m?.content).put("scroll", scroll)
            .put("at", scroll?.let { ordered.getOrNull(it - if (hasOlder) 1 else 0) })
    }
}

class FindTextTest {
    @Test fun capture() = runBlocking {
        val cases = JSONArray(File(root, "cases.json").readText())
        Wire().use { wire ->
            repeat(cases.length()) { i ->
                val c = cases.getJSONObject(i)
                val q = c.getString("q")
                val action = c.getString("maneuver")
                wire.call("start", c.getString("id"))
                val db = Bridge(wire)
                val vm = Rig(db, "a") // already open; no result, version or position supplied
                vm.chatHistory.reload()
                val screen = Screen(vm)
                val frames = JSONArray()
                fun record(tag: String) { frames.put(screen.snapshot(tag)) }
                val result = JSONObject().put("titles", vm.titles(q, false)).put("archived", vm.titles(q, true))
                    .put("previews", vm.previews()).put("frames", frames)
                if (c.has("change") || action == "overtake" || action == "close") {
                    val hold = Hold()
                    db.hold = hold
                    coroutineScope {
                        vm.viewModelScope = this
                        screen.lookup(q)
                        try {
                            withContext(Dispatchers.IO) { check(hold.ready.await(15, TimeUnit.SECONDS)) }
                            if (c.has("change")) {
                                wire.call("change")
                                vm.chatHistory.reload()
                            } else if (action == "close") screen.drive { screen.close() }
                            else {
                                screen.drive { screen.lookup(c.getString("later")) }
                                screen.drive { screen.hitEffect() }
                            }
                            record("held")
                        } finally { hold.permit.countDown() }
                    }
                } else screen.drive { screen.lookup(q) }
                record("published")
                screen.drive { screen.hitEffect() }
                screen.drive { screen.pageEffect() }
                record("after")
                when (action) {
                    "cycle" -> {
                        val seen = mutableSetOf<String>()
                        repeat(vm.searchHits.value.size) {
                            seen.add(vm.searchHits.value[screen.searchCursor].messageId)
                            screen.advance()
                        }
                        result.put("distinct", seen.size)
                        record("wrapped")
                    }
                    "gaps" -> {
                        screen.drive { screen.lookup(c.getString("later")) }
                        screen.drive { screen.hitEffect() }
                        record("new")
                        screen.drive { screen.close() }
                        record("closed")
                        screen.drive { vm.loadOlderHistory() }
                        screen.drive { screen.pageEffect() }
                        record("manual")
                    }
                }
                check(!wire.broken && db.hold == null)
                wire.call("reopen")
                wire.call("finish", result)
            }
            wire.call("done")
        }
        Unit
    }
}
