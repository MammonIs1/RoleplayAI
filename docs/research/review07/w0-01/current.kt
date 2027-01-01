import ai.roleplay.core.model.SpeakerType
import ai.roleplay.data.db.AppDatabase
import ai.roleplay.data.db.RoomMessageStore
import ai.roleplay.domain.usecase.BranchUseCase
import ai.roleplay.domain.usecase.EditMessageUseCase
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import ai.roleplay.ui.chat.relativeTime
import ai.roleplay.ui.chat.speakerLabel

// DAO overrides for Bridge
    override fun statsDao() = StatsDao_Impl(this)
    override fun promptDao() = PromptDao_Impl(this)
    override fun characterDao() = CharacterDao_Impl(this)
    override fun agentDao() = AgentDao_Impl(this)
    override fun providerDao() = wire.unsupported("providers")
    override fun worldDao() = wire.unsupported("worlds")
    override fun memoryDao() = wire.unsupported("memories")
    override fun relationshipDao() = wire.unsupported("relationships")
    override fun knowledgeDao() = wire.unsupported("knowledge")
    override fun toolDao() = wire.unsupported("tools")
    override fun agentRunDao() = wire.unsupported("runs")
    override fun registryDao() = wire.unsupported("registry")

// Session
private class Rig(db: Bridge) {
    val messageStore = RoomMessageStore(db.messageDao(), db, db.statsDao(), db.promptDao()) { 4000L }
    val agentDao = db.agentDao()
    val characterDao = db.characterDao()
    val branches = BranchUseCase(messageStore) { "fork" }
    val editMessage = EditMessageUseCase(messageStore) { "e" }
    val insertDelete = InsertDeleteUseCase(messageStore)
    private val conversationId = "a"
    private val container get() = this
    private val _characterNames = MutableStateFlow(emptyMap<String, String>())
    lateinit var viewModelScope: CoroutineScope
@@export@@

    suspend fun read(): JSONObject {
        val answer = JSONObject()
        val active = messageStore.getConversation("a")!!.activeBranchId!!
        answer.put("active", active)
        for (branch in messageStore.branchesOf("a")) {
            val line = messageStore.branchMessagesWithContent(branch.id).single { it.messageId == "a" }
            val version = messageStore.getVersion(line.versionId)!!
            answer.put(branch.id, JSONArray(listOf(line.versionId, version.parentVersionId,
                version.source.name, line.content, line.versionCount)))
        }
        coroutineScope {
            viewModelScope = this
            buildExportText { answer.put("chat", it) }
        }
        coroutineScope {
            viewModelScope = this
            buildConversationMarkdown("a") { answer.put("list", it) }
        }
        check(answer.has("chat") && answer.has("list"))
        return answer
    }
}

class ParagraphTest {
    @Test fun capture() = runBlocking {
        val cases = JSONArray(File(root, "cases.json").readText())
        Wire().use { wire ->
            repeat(cases.length()) { index ->
                val c = cases.getJSONObject(index)
                wire.call("start", c.getString("id"))
                val vm = Rig(Bridge(wire))
                val before = vm.read()
                val actions = c.getJSONArray("action")
                wire.call("arm")
                repeat(actions.length()) { i ->
                    when (val op = actions.getString(i)) {
                        "same" -> vm.insertDelete.switchVersion("a", "a", "v2")
                        "other" -> vm.insertDelete.switchVersion("a", "a", "v3")
                        "extend" -> vm.messageStore.updateVersionContent("v1", c.getString("extended"), "{}")
                        "fork" -> vm.branches.forkFrom("a", "a", "检查点")
                        "edit" -> vm.editMessage.saveEdit("a", "a", c.getString("save"))
                        "return" -> vm.branches.switchTo("a", "a")
                        "edited" -> vm.insertDelete.switchVersion("a", "a", "e")
                        else -> wire.unsupported(op)
                    }
                }
                wire.call("reopen")
                val result = Rig(Bridge(wire)).read()
                check(!wire.broken)
                wire.call("finish", JSONObject().put("before", before).put("after", result))
            }
            wire.call("done")
        }
        Unit
    }
}
