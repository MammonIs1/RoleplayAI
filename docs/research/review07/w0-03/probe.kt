@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "UNUSED_PARAMETER")
package ai.roleplay.ui.chat

@@imports@@
import ai.roleplay.core.model.*
import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.provider.*
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.agent.*
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.memory.MemoryEngine
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractJsonObject
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractionRequest
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.repo.*
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.usecase.*
import kotlinx.coroutines.flow.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList

@@bridge@@

private object Log {
    fun i(tag: String, text: String) = Unit
    fun w(tag: String, text: String) = Unit
}

private class Rig(val viewModelScope: CoroutineScope, val db: Bridge, val c: JSONObject) {
    private val wire = db.wire
    val conversationId = "c"
    val container get() = this
    val settings get() = this
    val appSettings get() = this
    val postTurnUpdater get() = this
    val providerRouter get() = this
    val database get() = this
    val chatHistory get() = this
    val turns = ChatTurnGate()
    private val _regeneratingId = MutableStateFlow<String?>(null)
    private val _characterNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _runningAgents = MutableStateFlow(false)
    private val _speakingAgent = MutableStateFlow<String?>(null)
    private val _toolStatus = MutableStateFlow<String?>(null)
    private val searchSlot = SearchSlot()
    var canRetryGeneration = true
    fun <T> runInTransaction(callback: Callable<T>) = callback.call()
    suspend fun <T> withTransaction(block: suspend () -> T) = block()
    fun refresh() = Unit
    fun refreshCitations() = Unit
    suspend fun runAgentRound(conv: ConversationRow): Unit = wire.unsupported("group")
    val diagKeepFullPrompts = false
    val memoryAutoExtract = false
    @Volatile var autoUpdateRelationship = c.getBoolean("maintain")
    val autoUpdateWorldState = false
    val extractModelConfigId = c.getString("extract").ifBlank { null }
    private val lane = c.getString("lane")
    private val actor = lane == "role"
    private val binding = lane in listOf("bound", "stale")
    private val conversation = ConversationRow("c", if (c.getBoolean("title")) "新对话" else "排期",
        if (actor) ConversationMode.ROLEPLAY else ConversationMode.CHAT, "b", modelConfigId = "x",
        characterIdsJson = if (actor) "[\"A\"]" else "[]",
        settingsJson = if (binding) "{\"agentId\":\"a\"}" else "{}")
    val messageStore = InMemoryMessageStore().apply {
        createConversation(conversation)
        createBranch(BranchRow("b", "c", "主", null, null, true))
    }
    val contextBuilder = ContextBuilder(messageStore)
    val insertDelete = InsertDeleteUseCase(messageStore)
    val agentRunDao = FakeAgentRunDao()
    val citationRegistry = CitationRegistry(FakeRegistryDao(messageStore, agentRunDao))
    val searchToolRegistry = SearchToolRegistry(emptyList(), webFetcher = { wire.unsupported("fetch") })
    val statsDao: StatsDao = StatsDao_Impl(db)
    val agentDao: AgentDao = AgentDao_Impl(db)
    val providerDao: ProviderDao = ProviderDao_Impl(db)
    val characterDao: CharacterDao = CharacterDao_Impl(db)
    val memoryDao: MemoryDao = MemoryDao_Impl(db)
    val relationshipDao: RelationshipDao = RelationshipDao_Impl(db)
    val worldDao: WorldDao = WorldDao_Impl(db)
    val knowledgeDao: KnowledgeDao = KnowledgeDao_Impl(db)
    val promptDao: PromptDao = PromptDao_Impl(db)
    val memoryEngine = MemoryEngine(memoryDao)
    @Volatile private var profile = true
    val roleplayPromptBuilder = RoleplayPromptBuilder(characterDao, worldDao, memoryDao, relationshipDao,
        knowledgeDao, promptDao, personaProvider = { if (profile) "画像钉" else null },
        authorNoteProvider = { if (profile) "作者钉" else null })
    private val router = ProviderRouter(providerDao, object : SecretCipher {
        override fun encrypt(plain: String) = wire.unsupported("encrypt")
        override fun decrypt(encoded: String) = wire.unsupported("decrypt")
        override fun mask(encodedOrPlain: String, isEncrypted: Boolean) = wire.unsupported("mask")
    })
    fun resolve(id: String) = router.resolve(id)
    fun resolveChain(id: String, maxHops: Int = 4) = router.resolveChain(id, maxHops)

    private val events = CopyOnWriteArrayList<List<Any>>()
    private val calls = CopyOnWriteArrayList<Call>()
    private fun event(vararg parts: Any) { events.add(parts.toList()) }

    // Cut points apply to this synthetic workspace only. No polling or sleep-based inference.
    private fun cut(point: String) {
        if (point != c.getString("when")) return
        val change = c.getString("change")
        fun site(id: String, enabled: Boolean, move: Boolean = false) {
            val old = checkNotNull(providerDao.getProvider(id))
            providerDao.updateProvider(old.copy(enabled = enabled, updatedAt = 9,
                baseUrl = if (move) "https://w.invalid" else old.baseUrl))
        }
        if (change in listOf("materials", "doc")) {
            knowledgeDao.upsert(knowledgeDao.all().single().copy(enabled = false))
        }
        if (change in listOf("materials", "memory")) {
            memoryDao.update(checkNotNull(memoryDao.get("m")).copy(factClass = "expired", updatedAt = 9))
        }
        if (change == "revise") {
            val old = checkNotNull(memoryDao.get("m"))
            memoryDao.update(old.copy(content = "重订钉", updatedAt = 9))
            memoryDao.insertEvent(MemoryEventEntity(id = "e", memoryId = old.id, action = "update",
                beforeJson = old.content, afterJson = "重订钉", source = "manual_edit", createdAt = 9))
        }
        if (change in listOf("materials", "prefs")) profile = false
        if (change in listOf("materials", "module")) {
            val preset = checkNotNull(promptDao.getPreset("g"))
            val modules = JSONArray(preset.modulesJson)
            modules.getJSONObject(0).put("enabled", false)
            promptDao.upsertPreset(preset.copy(version = 2, modulesJson = modules.toString(), updatedAt = 9))
        }
        when (change) {
            "primary" -> site("x", false)
            "backup" -> site("y", false)
            "swap" -> { site("x", false); site("y", true) }
            "move" -> site("x", true, true)
            "moveBackup" -> site("y", true, true)
            "extract" -> site("z", false)
            "off" -> autoUpdateRelationship = false
            "on" -> autoUpdateRelationship = true
        }
        event("committed", point, change, state(db))
    }

    private fun state(b: Bridge): JSONObject {
        val sites = JSONObject()
        for (s in ProviderDao_Impl(b).allProviders()) sites.put(s.id, listOf(s.enabled, s.baseUrl))
        return JSONObject().put("sites", sites).put("maintain", autoUpdateRelationship).put("prefs", profile)
            .put("doc", KnowledgeDao_Impl(b).allEnabled().isNotEmpty())
            .put("memory", MemoryDao_Impl(b).get("m")!!.factClass != "expired")
            .put("revision", if (MemoryDao_Impl(b).get("m")!!.content == "重订钉") 2 else 1)
            .put("module", JSONArray(PromptDao_Impl(b).getPreset("g")!!.modulesJson).getJSONObject(0).getBoolean("enabled"))
    }

    private fun afterBuild(messages: List<ChatMessage>) {
        event("built", messages.map { listOf(it.role, it.content) })
        cut("built")
    }

    private val listener = okhttp3.EventListener.Factory { call ->
        synchronized(calls) {
            calls.add(call)
            event("new", calls.size, call.request().url.host)
        }
        okhttp3.EventListener.NONE
    }

    private val attempts = mutableMapOf<String, Int>()
    @Synchronized private fun receive(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val n = calls.indexOfFirst { it === chain.call() } + 1
        val payload = JSONObject(okio.Buffer().also { checkNotNull(request.body).writeTo(it) }.readUtf8())
        val purpose = when {
            payload.optInt("max_tokens") == 32 -> "title"
            payload.optInt("max_tokens") == 700 -> "post"
            else -> "main"
        }
        val index = attempts.getOrDefault(purpose, 0)
        attempts[purpose] = index + 1
        event("hit", n, purpose, request.url.toString(), payload)
        if (index == 0) cut(purpose)
        val status = if (index == 0) c.getInt(purpose + "Status") else 200
        val content = when (purpose) {
            "post" -> "{\"relationships\":[]}"
            "title" -> "标题钉"
            else -> "答句钉"
        }
        val text = if (status != 200) "{}" else if (payload.optBoolean("stream")) {
            "data: {\"choices\":[{\"delta\":{\"content\":\"$content\"}}]}\n\ndata: [DONE]\n\n"
        } else {
            val msg = JSONObject().put("content", content)
            JSONObject().put("choices", JSONArray().put(JSONObject().put("message", msg))).toString()
        }
        event("reply", n, status)
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
            .message("fixture").body(text.toResponseBody()).build()
    }

    fun newProvider(r: ProviderRouter.Resolved): ModelProvider {
        if (r.apiKey.isNotEmpty() || r.protocol != "openai_compat" || !r.baseUrl.endsWith(".invalid")) {
            wire.unsupported("unexpected provider")
        }
        val noDns = object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = wire.unsupported("no DNS")
        }
        val client = OkHttpClient.Builder().dns(noDns).eventListenerFactory(listener)
            .addInterceptor { receive(it) }.build()
        return OpenAiCompatProvider(r.baseUrl, "", client, r.headers, r.extraParams, r.maxRetries)
    }

@@post@@
@@chat@@

    suspend fun exercise(): JSONObject {
        val initial = state(db)
        repeat(c.getInt("padding")) { i ->
            insertDelete.appendMessage("c", "前句$i", if (i % 2 == 0) SpeakerType.USER else SpeakerType.AGENT, branchId = "b")
        }
        if (c.getBoolean("search")) searchSlot.stage("临时钉")
        cut("before")
        event("send")
        sendUserMessage(c.getString("question")) { event("stored") }
        while (true) {
            val jobs = viewModelScope.coroutineContext.job.children.toList()
            if (jobs.isEmpty()) break
            jobs.joinAll()
        }
        check(!wire.broken && agentRunDao.allRuns().isEmpty())
        wire.call("reopen")
        val next = Bridge(wire)
        val stats = StatsDao_Impl(next).all().map { listOf(it.providerId, it.modelConfigId, it.errorCategory == null) }
        return JSONObject().put("events", JSONArray(events)).put("entry", initial).put("exit", state(next))
            .put("error", error.value ?: JSONObject.NULL).put("stats", stats)
            .put("history", messageStore.branchMessagesWithContent("b").map { it.content })
    }
}

class ScopeGateTest {
    @Test fun capture() = runBlocking {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { i ->
                val c = cases.getJSONObject(i)
                wire.call("start", c.getString("id"))
                val result = withTimeout(20_000) { coroutineScope { Rig(this, Bridge(wire), c).exercise() } }
                wire.call("finish", result)
            }
            wire.call("done")
        }
        Unit
    }
}
