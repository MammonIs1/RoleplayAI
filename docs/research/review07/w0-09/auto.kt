import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.data.provider.ProviderRouter
import ai.roleplay.domain.memory.MemoryEngine
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractJsonObject
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractionRequest
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.ui.chat.TurnMessages
import ai.roleplay.ui.chat.TurnSearch
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.UUID

// Automatic scenario follows.
private class Switches(c: JSONObject) {
    var flags = c.getString("auto")
    val memoryAutoExtract get() = 'M' in flags
    val autoUpdateRelationship get() = 'R' in flags
    val autoUpdateWorldState get() = 'S' in flags
    val extractModelConfigId = c.optString("extract").ifBlank { null }
}

private class Receiver(db: Bridge, val settings: Switches, val c: JSONObject) {
    private val wire = db.wire
    private val router = ProviderRouter(ProviderDao_Impl(db), object : ai.roleplay.data.security.SecretCipher {
        override fun encrypt(plain: String) = wire.unsupported("encrypt")
        override fun decrypt(encoded: String) = wire.unsupported("decrypt")
        override fun mask(encodedOrPlain: String, isEncrypted: Boolean) = wire.unsupported("mask")
    })
    fun resolveChain(id: String) = router.resolveChain(id)

    // The only adapter factory. Never calls chain.proceed; no live transport or credentials.
    fun newProvider(r: ProviderRouter.Resolved): OpenAiCompatProvider {
        check(r.apiKey.isEmpty() && r.maxRetries == 0 && r.protocol == "openai_compat")
        val noDns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = wire.unsupported("no DNS")
        }
        val client = okhttp3.OkHttpClient.Builder().dns(noDns).addInterceptor { chain ->
            val request = chain.request()
            val body = okio.Buffer().also { checkNotNull(request.body).writeTo(it) }.readUtf8()
            val flags = settings.flags
            settings.flags = c.getString("onReply")
            wire.call("receive", JSONObject().put("url", request.url.toString()).put("body", JSONObject(body))
                .put("flags", flags).put("onReply", settings.flags))
            if (c.getBoolean("offline")) throw IOException("synthetic interruption")
            val answer = JSONObject().put("content", c.getJSONObject("reply").toString())
            val data = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", answer)))
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("fixture").body(data.toString().toResponseBody()).build()
        }.build()
        return OpenAiCompatProvider(r.baseUrl, "", client, r.headers, r.extraParams, r.maxRetries)
    }
}

private class Auto(val db: Bridge, val c: JSONObject) {
    val characterDao: CharacterDao = CharacterDao_Impl(db)
    val memoryDao: MemoryDao = MemoryDao_Impl(db)
    val relationshipDao: RelationshipDao = RelationshipDao_Impl(db)
    val worldDao: WorldDao = WorldDao_Impl(db)
    val memoryEngine = MemoryEngine(memoryDao)
    val settings = Switches(c)
    val providerRouter = Receiver(db, settings, c)
    val actor get() = c.getString("actor").ifBlank { null }
    val world get() = actor?.let { characterDao.get(it)?.worldId }

@@methods@@

    private fun build(cid: String, user: ChatMessage, rich: Boolean = false) =
        RoleplayPromptBuilder(characterDao, worldDao, memoryDao, relationshipDao,
            KnowledgeDao_Impl(db), PromptDao_Impl(db), personaProvider = { if (rich) "画像钉" else null },
            authorNoteProvider = { if (rich) "作者钉" else null })
            .buildFor(cid, actor, listOf(user), systemBase = "底稿钉").messages

    fun invoke() {
        val user = ChatMessage("user", "问句钉", sourceVersionId = "v")
        val history = if (c.getBoolean("rich")) build("c", user, true) else listOf(user)
        val turn = TurnMessages(history, TurnSearch("v", "临时钉"))
        check(turn.request.any { it.requestOnly && "临时钉" in it.content })
        db.wire.call("arm")
        val result = try {
            val r = run("c", turn.afterReply("答句钉"), actor, if (shouldRun()) world else null, "x")
            JSONObject().put("ran", r.ran).put("M", r.memory?.added ?: 0)
                .put("R", r.relationshipsUpdated).put("S", r.statesUpdated).put("error", r.error ?: JSONObject.NULL)
        } catch (e: IOException) {
            check(!db.wire.broken)
            db.wire.call("attempt", checkNotNull(e.message), JSONObject.NULL)
            return
        }
        check(!db.wire.broken)
        db.wire.call("attempt", JSONObject.NULL, result)
    }

    fun readBack(): JSONObject {
        fun rows(items: List<Any>) = JSONArray(items.map { JSONObject(it) })
        fun ids(w: String?, cid: String?) = JSONArray(relationshipDao.of(w, cid).map { it.id }.sorted())
        fun next(cid: String) = JSONArray(build(cid, ChatMessage("user", "追问钉")).map { listOf(it.role, it.content) })
        val rel = relationshipDao.allRelationships()
        val states = worldDao.allStates()
        val mem = memoryDao.all()
        return JSONObject().put("tables", JSONObject()
            .put("relationships", rows(rel)).put("relationship_history", rows(rel.flatMap { relationshipDao.history(it.id) }))
            .put("world_states", rows(states)).put("world_state_history", rows(states.flatMap { worldDao.historyOf(it.id) }))
            .put("memories", rows(mem)).put("memory_events", rows(mem.flatMap { memoryDao.eventsOf(it.id) })))
            .put("manager", ids(null, null)).put("session", ids(null, "c"))
            .put("world", ids(world, null)).put("union", ids(world, "c"))
            .put("here", next("c")).put("elsewhere", next("d"))
    }
}

class AutoGateTest {
    @Test fun capture() {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { index ->
                val c = cases.getJSONObject(index)
                wire.call("start", c.getString("id"))
                Auto(Bridge(wire), c).invoke()
                wire.call("reopen")
                wire.call("finish", Auto(Bridge(wire), c).readBack())
            }
            wire.call("done")
        }
    }
}
