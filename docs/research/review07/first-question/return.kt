import ai.roleplay.core.model.*
import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.AppDatabase
import ai.roleplay.data.db.RoomMessageStore
import ai.roleplay.data.provider.*
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import ai.roleplay.ui.chats.ChatsUiState
import ai.roleplay.ui.settings.*
import androidx.lifecycle.*
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody

// Scenario
private object Log { fun i(tag: String, message: String) = Unit }

private class App(val wire: Wire) {
    val database = Bridge(wire)
    val statsDao = database.statsDao()
    val toolDao = database.toolDao()
    val agentDao = database.agentDao()
    val characterDao = database.characterDao()
    val registryDao = database.registryDao()
    val providerDao = database.providerDao()
    val messageStore = RoomMessageStore(database.messageDao(), database, statsDao, database.promptDao())
    val contextBuilder = ContextBuilder(messageStore)
    val insertDelete = InsertDeleteUseCase(messageStore)
    val roleplayPromptBuilder: RoleplayPromptBuilder get() = wire.unsupported("roleplay")
    val appSettings get() = this
    val diagKeepFullPrompts = false
    @@cache@@
    val secretCipher = object : SecretCipher {
        override fun encrypt(plain: String) = wire.unsupported("encrypt")
        override fun decrypt(encoded: String) = wire.unsupported("decrypt")
        override fun mask(encodedOrPlain: String, isEncrypted: Boolean) = wire.unsupported("mask")
    }
    val providerRouter get() = this
    private val router = ProviderRouter(providerDao, secretCipher)
    fun resolve(id: String) = router.resolve(id)
    fun resolveChain(id: String, maxHops: Int) = router.resolveChain(id, maxHops)
    fun newProvider(r: ProviderRouter.Resolved): ModelProvider {
        check(r.apiKey.isEmpty() && r.protocol == "openai_compat" && r.baseUrl == "https://${r.model}.invalid")
        val client = OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = wire.unsupported("DNS")
        }).addInterceptor { chain ->
            val request = chain.request()
            val body = JSONObject(okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            val reply = wire.call("receive", request.url.host, body).getString("text")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("fixture").body(reply.toResponseBody()).build()
        }.build()
        return OpenAiCompatProvider(r.baseUrl, "", client, r.headers, r.extraParams, r.maxRetries)
    }
    val failures = mutableListOf<Throwable>()
    fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate +
        CoroutineExceptionHandler { _, e -> failures.add(e) })
}

private class Listing(private val container: App) : ViewModel(container.scope()) {
@@list@@
    fun rows(showArchived: Boolean = false, query: String = ""): List<ConversationRow> {
        val state = state.value
        check(!state.loading)
@@visible@@
        return visible
    }
}
@@flag@@
@@convtitle@@

private class Providers(private val container: App) : ViewModel(container.scope()) {
@@providers@@
}

private class Editor(private val container: App, val configId: String) : ViewModel(container.scope()) {
@@edit@@
}

private class Chat(private val container: App, val conversationId: String) : ViewModel(container.scope()) {
@@chat@@
}

private class Draft(val vm: Chat) {
    var input = vm.getDraft()
    val searchBlocked = false
    val savingAgent get() = vm.savingAgent.value
    val enabled get() = @@enabled@@
    fun type(it: String) { input = it; vm.saveDraft(it) }
@@send@@
    fun observe(): JSONObject {
        check(!vm.loading.value && vm.loadError.value == null && vm.mode.value == ConversationMode.CHAT)
        check(!vm.isGenerating.value && !savingAgent && vm.agentBinding.value == null)
        val modelOptions = vm.modelOptions.value
        val currentModelId = vm.currentModelId.value
        val messages = vm.window.value.messages
        val isGenerating = vm.isGenerating.value
        val empty = @@empty@@
@@label@@
        check(vm.getDraft() == input)
        return JSONObject().put("input", input).put("enabled", enabled).put("title", vm.title.value)
            .put("options", modelOptions.map { it.title }.sorted()).put("label", currentModelLabel)
            .put("toProviders", empty && modelOptions.isEmpty()).put("selected", currentModelId ?: "")
            .put("rows", messages.map { it.content }).put("main", vm.branches.value.any { it.isMain && it.active })
            .put("error", vm.error.value ?: "").put("retry", vm.error.value != null && vm.canRetryGeneration)
    }
}

private suspend fun ViewModel.settle() = withTimeout(12000) {
    while (true) {
        val jobs = viewModelScope.coroutineContext.job.children.toList()
        if (jobs.isEmpty()) break
        jobs.joinAll()
    }
}

// Owner and event order are supplied, not a claim about what Navigation Compose actually keeps.
private class Page<V : ViewModel>(val vm: V) : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this)
    private val store = ViewModelStore()
    var resumes = 0
    var refreshes = 0
    var dispose: (() -> Unit)? = null
    init {
        val provider = ViewModelProvider.create(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
        })
        check(provider[vm.javaClass] === vm)
        lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ })
        lifecycle.currentState = Lifecycle.State.CREATED
    }
    fun attach(block: () -> Unit) {
        check(dispose == null)
        val owner = this
        val currentBlock = { refreshes++; block() }
@@observer@@
        dispose = { owner.lifecycle.removeObserver(observer) }
    }
    fun detach() { dispose?.invoke(); dispose = null }
    suspend fun show() { lifecycle.currentState = Lifecycle.State.RESUMED; vm.settle() }
    fun hide() { lifecycle.currentState = Lifecycle.State.CREATED }
    fun destroy() {
        detach()
        lifecycle.currentState = Lifecycle.State.DESTROYED
        val job = vm.viewModelScope.coroutineContext.job
        store.clear()
        check(job.isCancelled)
    }
}

private suspend fun configure(app: App, action: String) {
    val home = Page(Providers(app))
    home.attach(home.vm::refresh)
    home.show()
    if (action != "cancel") {
        suspend fun add(model: String): String? {
            val name = if (model == "a") "甲站" else "乙站"
            home.vm.saveProvider(null, name, "https://$model.invalid", "openai_compat", null, true)
            home.vm.settle()
            val id = home.vm.state.value.providers.single { it.name == name }.id
            if (action == "provider") return null
            home.hide()
            val detail = Page(Providers(app))
            detail.attach(detail.vm::refresh)
            detail.show()
            detail.vm.saveModelConfig(null, if (model == "a") "初校" else "复校", id, model)
            detail.vm.settle()
            val mid = app.providerDao.modelConfigsOf(id).single().id
            if (model == "a" && action in listOf("off", "backup")) {
                detail.vm.saveProvider(id, name, "https://a.invalid", "openai_compat", null, false)
                detail.vm.settle()
            }
            detail.destroy()
            home.show()
            return mid
        }
        val backup = if (action == "backup") add("b") else null
        val first = add("a")
        if (backup != null) edit(app, checkNotNull(first), "初校", backup)
    }
    home.destroy()
}

private suspend fun edit(app: App, id: String, name: String, fallback: String? = null) {
    val editor = Page(Editor(app, id))
    editor.show()
    var saved = false
    editor.vm.save(name, "{}", "{}", fallback) { saved = true }
    editor.vm.settle()
    check(saved)
    editor.destroy()
}

private suspend fun trial(wire: Wire, c: JSONObject) {
    val key = c.getString("id")
    val first = c.getString("first")
    var app = App(wire)
    suspend fun list() = Page(Listing(app)).apply { attach(vm::refresh); show() }
    var listing = list()
    var chat: Page<Chat>? = null
    var draft: Draft? = null
    val archived = key == "archived"
    val query = if (key == "filter") "票价" else ""
    fun frame(stage: String) {
        check(!wire.broken && app.failures.isEmpty()) { app.failures.toString() }
        wire.call("frame", stage, JSONObject().put("list", listing.vm.rows(archived, query).map { it.title })
            .put("listResumes", listing.resumes).put("refreshes", listing.refreshes)
            .put("chatResumes", chat?.resumes ?: 0).put("chat", draft?.observe() ?: JSONObject.NULL))
    }
    if (key != "cancel-create") repeat(if (key == "twins") 2 else 1) {
        listing.vm.createConversationFull(c.getString("title"), ConversationMode.CHAT, emptyList(), "fixed")
        listing.vm.settle()
    }
    if (key == "branch-fault") {
        check(app.failures.single().message == "fixture fault")
        app.failures.clear()
        frame("failed")
        listing.destroy()
        wire.call("reconnect")
        listing = list()
    }
    frame("created")
    if (key in listOf("archived", "filter", "twins", "cancel-create")) {
        listing.destroy()
        return
    }
    val id = listing.vm.rows(archived, query).single().id
    suspend fun enter() {
        check(listing.vm.rows().single().id == id)
        listing.hide()
        chat = Page(Chat(app, id)).apply { show() }
        draft = Draft(chat!!.vm)
    }
    suspend fun leave() {
        chat!!.destroy()
        chat = null
        draft = null
        listing.show()
    }
    enter()
    draft!!.type(first)
    frame("typed")
    val steps = c.getJSONArray("steps")
    repeat(steps.length()) { i ->
        val action = steps.getString(i)
        when (action) {
            "send" -> {
                val input = draft!!
                check(input.enabled)
                input.sendInput()
                input.vm.settle()
            }
            "stop" -> {
                val db = app.database
                val input = draft!!
                check(input.enabled)
                db.hold = true
                input.sendInput()
                val pending = checkNotNull(db.waiting)
                check(input.vm.isGenerating.value && input.input == first)
                input.vm.stopGeneration()
                db.waiting = null
                db.hold = false
                pending.run()
                input.vm.settle()
            }
            "unselect" -> {
                val vm = chat!!.vm
                check(vm.modelOptions.value.isEmpty() && vm.currentModelId.value == null)
                vm.setModelConfig(null)
                vm.settle()
            }
            "select" -> {
                val vm = chat!!.vm
                val opt = vm.modelOptions.value.single { it.providerName == "甲站" }
                vm.setModelConfig(opt.id)
                vm.settle()
            }
            "rename" -> {
                val page = chat!!
                page.hide()
                edit(app, page.vm.currentModelId.value!!, "终校")
                frame("edited")
                page.show()
            }
            "cancel", "provider", "add", "off", "backup" -> {
                check(draft!!.observe().getBoolean("toProviders"))
                chat!!.hide()
                configure(app, action)
                frame("away")
                chat!!.show()
            }
            "via-settings" -> {
                check(!draft!!.observe().getBoolean("toProviders"))
                leave()
                listing.hide()
                configure(app, "add")
                listing.show()
            }
            "reopen", "cold" -> {
                if (chat != null) leave()
                if (action == "cold") {
                    listing.destroy()
                    wire.call("reconnect")
                    app = App(wire)
                    listing = list()
                }
                enter()
            }
            "close" -> { check(chat!!.vm.error.value != null); chat!!.vm.clearError() }
            "other" -> draft!!.type(c.getString("other"))
            "first" -> draft!!.type(first)
            "retry" -> {
                check(draft!!.observe().getBoolean("retry"))
                chat!!.vm.retryLastGeneration()
                chat!!.vm.settle()
            }
            "back", "remount" -> {
                if (action == "remount") {
                    listing.detach()
                    listing.attach(listing.vm::refresh)
                }
                leave()
            }
            else -> error(action)
        }
        frame(action)
    }
    chat?.destroy()
    listing.destroy()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FirstTest {
    @Test fun capture() {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            Dispatchers.setMain(main)
            try {
                runBlocking(main) {
                    val cases = JSONArray(File(root, "cases.json").readText())
                    Wire().use { wire ->
                        repeat(cases.length()) { i ->
                            val c = cases.getJSONObject(i)
                            wire.call("start", c.getString("id"))
                            trial(wire, c)
                            wire.call("reopen")
                            wire.call("finish", JSONObject())
                        }
                        wire.call("done")
                    }
                }
            } finally { Dispatchers.resetMain() }
        }
    }
}
