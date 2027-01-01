@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "UNUSED_PARAMETER")
package ai.roleplay.ui.chat

@@imports@@
import ai.roleplay.data.db.AppDatabase
import ai.roleplay.data.db.RoomMessageStore
import ai.roleplay.data.provider.*
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.agent.*
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody

// Gradle only builds the observer and reports its runtime. It is never interrupted.
class RoundTest {
    @Test fun capture() {
        val cp = System.getProperty("java.class.path")
        val launch = JSONObject().put("cp", cp).put("java", System.getProperty("java.home") + "/bin/java")
        File(@@root@@, "events.json").writeText(launch.toString())
    }
}

private class Wire {
    var broken = false
    fun unsupported(reason: String): Nothing { broken = true; error(reason) }
    @Synchronized fun call(op: String, vararg args: Any): JSONObject {
        check(!broken)
        broken = true
        val row = JSONArray().put(op)
        args.forEach { row.put(it) }
        println(row.toString())
        System.out.flush()
        val result = JSONObject(readln())
        broken = false
        if (result.has("abort")) throw IOException(result.getString("abort"))
        return result
    }
}

@@bridge@@

private object Log {
    fun w(tag: String, text: String) { error(text) }
}

private fun Bridge.messages() = RoomMessageStore(messageDao(), this, statsDao(), promptDao())

private class Bound(val database: Bridge) {
    val wire = database.wire
    private val container get() = this
    val providerRouter get() = this
    val appSettings get() = this
    val chatHistory get() = this
    val diagKeepFullPrompts = false
    val conversationId = "c"
    val turns = ChatTurnGate()
    private val _runningAgents = MutableStateFlow(false)
    private val _speakingAgent = MutableStateFlow<String?>(null)
    private val _toolStatus = MutableStateFlow<String?>(null)
    private val _error = MutableStateFlow<String?>(null)
    var canRetryGeneration = true
    fun refresh() = Unit
    fun refreshCitations() = Unit
    val store = database.messages()
    val contextBuilder = ContextBuilder(store)
    val insertDelete = InsertDeleteUseCase(store)
    val agentRunDao = database.agentRunDao()
    val statsDao = database.statsDao()
    val providerDao = database.providerDao()
    val citationRegistry = CitationRegistry(database.registryDao())
    val searchToolRegistry = SearchToolRegistry(emptyList(), webFetcher = { wire.unsupported("fetch") })
    val roleplayPromptBuilder = RoleplayPromptBuilder(database.characterDao(), database.worldDao(),
        database.memoryDao(), database.relationshipDao(), database.knowledgeDao(), database.promptDao())
    private val router = ProviderRouter(providerDao, object : SecretCipher {
        override fun encrypt(plain: String) = wire.unsupported("encrypt")
        override fun decrypt(encoded: String) = wire.unsupported("decrypt")
        override fun mask(encodedOrPlain: String, isEncrypted: Boolean) = wire.unsupported("mask")
    })
    fun resolve(id: String) = router.resolve(id)

    fun newProvider(r: ProviderRouter.Resolved): ModelProvider {
        check(r.apiKey.isEmpty() && r.baseUrl == "https://x.invalid" && r.protocol == "openai_compat")
        val client = OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = wire.unsupported("no DNS")
        }).addInterceptor { chain ->
            val request = chain.request()
            val body = JSONObject(okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            val text = wire.call("receive", body).getString("text")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("fixture").body(text.toResponseBody()).build()
        }.build()
        return OpenAiCompatProvider(r.baseUrl, "", client, r.headers, r.extraParams, r.maxRetries)
    }

@@methods@@

    suspend fun send() {
        val ctx = GenerationContext.capture(store, conversationId)!!
        val agent = database.agentDao().get("a")!!
        check(JSONObject(ctx.conversation.settingsJson).getString("agentId") == agent.id)
        val status = try {
            runSingleAgentRound(ctx.conversation, agent, ctx, null)
            "returned"
        } catch (e: LocalSendFailure) {
            check(!canRetryGeneration && !_error.value.isNullOrBlank())
            "not saved; retry disabled"
        }
        wire.call("endRound", status, _error.value ?: "")
    }
}

// Reading has no provider, no new prompt, no send or resume action.
private fun Bridge.inspect(): JSONObject {
    val dao = agentRunDao()
    val use = AgentRunUseCase(dao)
    val interrupted = use.findInterruptedRuns("c").map { it.id }
    val records = dao.forConversation("c").map { r ->
        val steps = dao.stepsOf(r.id).map { listOf(it.id, it.kind, it.status, it.outputJson) }
        listOf(r.id, r.status, r.loopCount, r.id in interrupted, use.resumePoint(r.id)?.id, steps)
    }
    val messages = messages().branchMessagesWithContent("c").map { m ->
        val receipt = BindingReceipt.decode(m.metadataJson.orEmpty())
        if (receipt != null) check(receipt.messageId == m.messageId && receipt.versionId == m.versionId &&
            receipt.agentId == m.speakerId && receipt.conversationId == "c" && receipt.steps.isEmpty())
        listOf(m.messageId, m.versionId, m.speakerType, m.content, receipt?.runId)
    }
    return JSONObject().put("records", records).put("messages", messages)
        .put("stats", statsDao().forConversation("c").map { it.messageId })
}

object RoundProcess {
    @JvmStatic fun main(args: Array<String>) {
        val wire = Wire()
        for (id in args.drop(1)) {
            val db = Bridge(wire)
            wire.call("openCase", id)
            when (args[0]) {
                "send" -> runBlocking { Bound(db).send() }
                "startup" -> db.agentRunDao().failStaleRuns(before = System.currentTimeMillis())
                "read" -> wire.call("seen", db.inspect())
                else -> error("unexpected phase")
            }
            wire.call("closed")
        }
    }
}
