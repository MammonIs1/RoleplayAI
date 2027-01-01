import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.concurrent.CountDownLatch

// Experiment
private class Sink : AbstractApplier<Unit>(Unit) {
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun onClear() = Unit
}

private typealias Raw = Map<String, List<Any?>>
private fun Raw.cell() = values.single().single() as MutableState<*>

// Real Compose slot and saveable registry, no Android View hierarchy or parcel transport.
private class Sheet(val vm: Chat, val engine: Recomposer, val holder: SaveableStateHolder?, val onReceipt: (String) -> Unit) {
    private var mounted: Composition? = null
    private var registry: SaveableStateRegistry? = null
    var kept: Raw? = null
    private var reused: Boolean? = null
    lateinit var text: () -> String
    lateinit var type: (String) -> Unit
    lateinit var form: (Map<String, Any?>) -> Unit
    lateinit var click: () -> Unit
    fun mount(saved: Raw? = null, key: String = "page-1") {
        check(mounted == null && vm.mode.value == ConversationMode.CHAT && vm.agentBinding.value == null)
        val reg = SaveableStateRegistry(saved) { it is MutableState<*> && it.value is String }
        registry = reg
        val c = Composition(Sink(), engine)
        mounted = c
        c.setContent {
            val body: @Composable () -> Unit = {
                val conversationId = vm.conversationId
                val mode = vm.mode.value
                val searchContext = vm.searchContext.value
                @@blocked@@
@@compose@@
                text = { input }
                type = @@edit@@
                form = fillFormDraft
                click = {
                    val savingAgent = vm.savingAgent.value
                    check(!vm.isGenerating.value && vm.mode.value == ConversationMode.CHAT)
                    check(@@enabled@@)
                    sendInput()
                }
            }
            if (holder != null) {
                check(saved == null)
                holder.SaveableStateProvider(key, body)
            } else CompositionLocalProvider(LocalSaveableStateRegistry provides reg, content = body)
        }
        reused = saved?.let { reg.performSave().cell() === it.cell() }
    }
    fun detach(save: Boolean): Raw? {
        val raw = if (save) checkNotNull(registry).performSave() else null
        if (raw != null) check(raw.cell().value == text())
        checkNotNull(mounted).dispose()
        mounted = null
        registry = null
        return raw
    }
    fun stash() { kept = detach(true) }
    fun recover() { mount(checkNotNull(kept)); kept = null }
    fun read() = JSONObject()
        .put("text", if (mounted != null) text() else JSONObject.NULL)
        .put("saved", kept?.cell()?.value ?: JSONObject.NULL)
        .put("reused", reused ?: JSONObject.NULL)
        .put("branch", vm.window.value.branchId)
        .put("model", vm.currentModelId.value)
        .put("rows", vm.window.value.messages.map { it.content })
        .put("busy", vm.isGenerating.value)
        .put("error", vm.error.value ?: "")
        .put("pending", vm.searchContext.value?.text ?: "")
}

private class Owner(val page: Page<Chat>, val sheet: Sheet) {
    val vm get() = page.vm
    fun destroy(save: Boolean = false): Raw? {
        val state = sheet.detach(save)
        page.destroy()
        return state
    }
}

private suspend fun Chat.waitExcept(held: Job?) = withTimeout(12000) {
    while (true) {
        val jobs = viewModelScope.coroutineContext.job.children.filter { it !== held }.toList()
        if (jobs.isEmpty()) break
        jobs.joinAll()
    }
}

private suspend fun trial(wire: Wire, c: JSONObject) = coroutineScope {
    val key = c.getString("id")
    var app = App(wire)
    val engine = Recomposer(coroutineContext)
    val shell = Composition(Sink(), engine)
    lateinit var holder: SaveableStateHolder
    if (key.startsWith("holder-")) shell.setContent { holder = rememberSaveableStateHolder() }
    val question = "现在能上船吗？"
    val firstSheet = "西岸潮表·甲"
    val listing = Page(Listing(app))
    listing.attach(listing.vm::refresh)
    listing.show()
    listing.vm.createConversationFull("往返", ConversationMode.CHAT, emptyList(), "fixed")
    listing.vm.settle()
    val id = listing.vm.rows().single().id
    listing.destroy()
    configure(app, "pair")
    val main = checkNotNull(app.messageStore.getConversation(id)!!.activeBranchId)
    fun bank(line: String): String {
        app.branches.switchTo(id, main)
        val branch = app.branches.forkFrom(id, null, "夜航").id
        if (key != "write-fault") app.insertDelete.appendMessage(id, line, SpeakerType.USER, branchId = branch)
        return branch
    }
    val west = bank("西岸末班。")
    val east = bank("东岸首班。")
    app.branches.switchTo(id, west)
    lateinit var x: Owner
    var y: Owner? = null
    var held: Job? = null
    val end = CompletableDeferred<Unit>()
    val resume = CountDownLatch(1)
    var worker: Deferred<Unit>? = null
    var initial: PendingSearch? = null
    fun frame(stage: String) {
        check(!wire.broken && app.failures.isEmpty()) { "$key:$stage ${app.failures}" }
        for (owner in listOfNotNull(x, y)) {
            check(!owner.vm.loading.value && owner.vm.loadError.value == null)
            check(owner.vm.branches.value.filter { !it.isMain }.map { it.name } == listOf("夜航", "夜航"))
        }
        wire.call("frame", stage, JSONObject().put("west", west).put("east", east)
            .put("x", x.sheet.read()).put("y", y?.sheet?.read() ?: JSONObject.NULL)
            .put("cache", x.vm.getDraft()).put("original", initial === x.vm.searchContext.value))
    }
    suspend fun enter(who: String, saved: Raw? = null): Owner {
        val page = Page(Chat(app, id)).apply { show() }
        val shelf = if (key.startsWith("holder-") && who == "x") holder else null
        val sheet = Sheet(page.vm, engine, shelf) { frame("$who-$it") }
        sheet.mount(saved)
        return Owner(page, sheet)
    }
    suspend fun setModel(owner: Owner, provider: String) {
        owner.vm.setModelConfig(owner.vm.modelOptions.value.single { it.providerName == provider }.id)
        owner.vm.waitExcept(held)
    }
    suspend fun switch(owner: Owner, branch: String) {
        owner.vm.switchBranch(branch)
        owner.vm.waitExcept(held)
        check(owner.vm.window.value.branchId == branch)
    }
    x = enter("x")
    setModel(x, "甲站")
    x.sheet.type(question)
    x.vm.stageSearch(firstSheet)
    initial = checkNotNull(x.vm.searchContext.value)
    frame("typed")
    val steps = c.getJSONArray("steps")
    try {
        repeat(steps.length()) { i ->
            val step = steps.getString(i)
            val db = app.database
            when (step) {
                "open" -> { check(y == null); y = enter("y") }
                "west" -> switch(x, west)
                "east" -> switch(x, east)
                "y-east" -> switch(y!!, east)
                "model" -> setModel(x, "乙站")
                "model-a" -> setModel(x, "甲站")
                "y-model" -> setModel(y!!, "乙站")
                "revise" -> x.sheet.type("我要改签。")
                "first" -> x.sheet.type(question)
                "form" -> x.sheet.form(mapOf("人数" to "两位"))
                "y-edit" -> y!!.sheet.type("给我留票。")
                "stage" -> x.vm.stageSearch("东岸新表·乙")
                "y-stage" -> y!!.vm.stageSearch("候船室表·丙")
                "restage" -> x.vm.stageSearch(firstSheet)
                "clear" -> {
                    check(!x.vm.isGenerating.value)
                    x.vm.clearSearch(checkNotNull(x.vm.searchContext.value))
                }
                "accept" -> {
                    check(held == null && db.waiting == null)
                    db.hold = true
                    x.sheet.click()
                    check(x.vm.isGenerating.value && db.waiting != null)
                    held = x.vm.viewModelScope.coroutineContext.job.children.single()
                }
                "commit" -> {
                    val task = checkNotNull(db.waiting)
                    db.waiting = null
                    db.hold = false
                    db.afterEnd = {
                        end.complete(Unit)
                        check(resume.await(20, TimeUnit.SECONDS))
                    }
                    worker = async(Dispatchers.IO) { task.run() }
                    withTimeout(12000) { end.await() }
                    check(x.vm.isGenerating.value)
                }
                "stop" -> x.vm.stopGeneration()
                "release" -> {
                    resume.countDown()
                    checkNotNull(worker).await()
                    x.vm.settle()
                    held = null
                }
                "retry-write" -> { wire.call("reconnect"); x.sheet.click(); x.vm.settle() }
                "send" -> { x.sheet.click(); x.vm.settle() }
                "y-send" -> { y!!.sheet.click(); y!!.vm.settle() }
                "y-reopen", "y-restore" -> { val saved = y!!.destroy(step == "y-restore"); y = enter("y", saved) }
                "stash" -> x.sheet.stash()
                "recover" -> x.sheet.recover()
                "park" -> { checkNotNull(x.sheet.holder); x.sheet.detach(false) }
                "resume" -> x.sheet.mount()
                "rekey" -> x.sheet.mount(key = "page-2")
                "remount" -> { x.sheet.detach(false); x.sheet.mount() }
                "fresh", "fresh-map", "reopen", "reopen-map" -> {
                    check(y == null && held == null)
                    val saved = x.destroy(step.endsWith("-map"))
                    if (step.startsWith("fresh")) {
                        wire.call("reconnect")
                        app = App(wire)
                    }
                    x = enter("x", saved)
                }
                else -> error(step)
            }
            frame(step)
        }
        check(held == null && !x.vm.isGenerating.value && !wire.broken)
        x.destroy()
        y?.destroy()
    } finally {
        resume.countDown()
        shell.dispose()
        engine.cancel()
    }
}
