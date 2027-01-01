import ai.roleplay.domain.memory.MemoryEngine
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractJsonObject
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractionRequest
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.flow.first
import okio.buffer
// Section
    val memoryDao = database.memoryDao()
    val relationshipDao = database.relationshipDao()
    val worldDao = database.worldDao()
    val roleplayPromptBuilder = RoleplayPromptBuilder(characterDao, worldDao, memoryDao, relationshipDao,
        database.knowledgeDao(), database.promptDao())
    val settings get() = this
    val postTurnUpdater get() = this
    val memoryEngine = MemoryEngine(memoryDao)
    var memoryAutoExtract = false
    val autoUpdateRelationship = false
    val autoUpdateWorldState = false
    var extractModelConfigId: String? = null
@@update@@
    // Stop the synthetic source after the first complete SSE frame. The app still owns the periodic flush.
    val streamGate = CountDownLatch(1)
    val intercept = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    var holdRequest = false
    val flushed = CompletableDeferred<String>()
    val empty = CompletableDeferred<Unit>()
    val allow = CountDownLatch(1)
    var pause = false
    fun afterEmpty(id: String) {
        if (pause && id == "N" && empty.complete(Unit)) check(allow.await(12, TimeUnit.SECONDS))
    }
    private fun response(r: JSONObject): ResponseBody {
        if (r.has("text")) return r.getString("text").toResponseBody()
        if (holdRequest) {
            intercept.complete(Unit)
            check(release.await(12, TimeUnit.SECONDS))
        }
        val left = r.getString("first")
        val right = r.getString("last")
        if (!r.getBoolean("held")) return (left + right).toResponseBody()
        val data = okio.Buffer().writeUtf8(left)
        val source = object : okio.ForwardingSource(data) {
            var released = false
            override fun read(sink: okio.Buffer, byteCount: Long): Long {
                if (data.exhausted() && !released) {
                    check(streamGate.await(12, TimeUnit.SECONDS))
                    if (r.getBoolean("cut")) throw IOException("fixture cut")
                    data.writeUtf8(right)
                    released = true
                }
                return super.read(sink, byteCount)
            }
        }.buffer()
        return object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
            override fun source() = source
        }
    }
// Section
@@mode@@
private fun bubble(msg: ChatUiMessage, image: String?): JSONObject {
    @@name@@
    return JSONObject().put("id", msg.speakerId.orEmpty()).put("type", msg.speakerType.name)
        .put("name", name).put("image", image.orEmpty()).put("fallback", @@fallback@@)
        .put("text", msg.content).put("partial", msg.partial).put("version", msg.versionId)
}

private fun portrait(vm: Chat): JSONObject {
    val characterAvatars = vm.characterAvatars.value
    val streamingSpeakerId = vm.streamingSpeakerId.value
    val streamingContent = vm.streamingContent.value
    val streamingSpeaker = vm.streamingSpeaker.value
    val streamingReasoning = vm.streamingReasoning.value
    val isGenerating = vm.isGenerating.value
    val regeneratingId = vm.regeneratingId.value
    @@visible@@
    val line = if (streamingVisible) bubble(@@stream@@, @@image@@) else null
    val rows = vm.window.value.messages.map { msg -> bubble(msg, msg.speakerId?.let { characterAvatars[it] }) }
    check(!vm.loading.value && vm.loadError.value == null && vm.agentBinding.value == null)
    val chips = if (rows.isEmpty() && !isGenerating && vm.modelOptions.value.isNotEmpty() &&
        vm.currentModelId.value != null && vm.characterIds.value.isEmpty()) vm.recentCharacters.value else emptyList()
    return JSONObject().put("chips", chips.map { listOf(it.first, "和 ${it.second} 开始") })
        .put("mode", vm.mode.value.name).put("cast", vm.characterIds.value).put("model", vm.currentModelId.value.orEmpty())
        .put("stream", line ?: JSONObject.NULL).put("streamKey", streamingSpeakerId.orEmpty()).put("rows", rows)
        .put("error", vm.error.value.orEmpty())
}

private suspend fun trial(wire: Wire, c: JSONObject) {
    val entry = c.getString("entry")
    val change = c.getString("change")
    val picks = c.getString("picks")
    val race = entry in listOf("double", "twice", "late", "between")
    val app = App(wire)
    configure(app, "add")
    val providers = Page(Providers(app)).apply { show() }
    providers.vm.saveProvider(null, "乙站", "https://b.invalid", "openai_compat", null, true)
    providers.vm.settle()
    val b = app.providerDao.allProviders().single { it.name == "乙站" }.id
    providers.vm.saveModelConfig(null, "乙读", b, "b")
    providers.vm.settle()
    providers.destroy()
    val second = app.providerDao.modelConfigsOf(b).single().id
    app.memoryAutoExtract = c.getBoolean("extract")
    app.extractModelConfigId = second
    for ((idx, id) in listOf("N", "S", "C").withIndex()) {
        val name = if (id == "C") "雪照" else "阿芜"
        val avatar = if (id == "C") "fixture:light" else null
        val greeting = if (id != "C") "只见信封。" else if (change == "silent") null else "我来掌灯。"
        app.characterDao.upsert(CharacterEntity(id, name, avatar, null, second, null, "暗记$id", greeting,
            genParamsJson = """{"temperature":0.${idx + 2}}""", updatedAt = idx + 1L))
        val job = listOf("北渡旅客", "南市渡工", "守灯人")[idx]
        app.characterDao.upsertField(CharacterFieldEntity("f$id", id, "part", "身份", "text", JSONObject.quote(job)))
    }
    if (change == "sameKey") app.agentDao.upsert(AgentEntity("C", "值班员", null, "custom", modelConfigId = null))
    val home = Page(Listing(app)).apply { attach(vm::refresh); show() }
    val choices = home.vm.characters.value
    var selected = setOf<String>()
    var mode = ConversationMode.CHAT
    if (entry in listOf("new", "hidden", "hiddenRP", "cancel")) {
        mode = ConversationMode.ROLEPLAY
        for (letter in picks) {
            val id = choices.single { it.first == letter.uppercase() }.first
            val c = id !in selected
            check(c == letter.isUpperCase())
            @@selected@@
        }
        if (entry.startsWith("hidden")) mode = ConversationMode.CHAT
    }
    val allowed = @@canCreate@@
    check(allowed)
    wire.call("frame", "dialog", JSONObject().put("choices", choices.map { listOf(it.first, it.second) })
        .put("mode", mode.name).put("selected", selected.toList()).put("visible", mode != ConversationMode.CHAT))
    if (entry == "cancel") { home.destroy(); return }
    home.vm.createConversationFull("夜航", mode, selected.toList(), "fixed")
    home.vm.settle()
    val conv = home.vm.rows().single()
    home.hide()
    val current = Page(Chat(app, conv.id)).apply { show() }
    val vm = current.vm
    fun frame(stage: String) {
        // The bridge marks itself broken *during* each call too. Inspect it only under its own monitor.
        synchronized(wire) { check(!wire.broken) { "${c.getString("id")} / $stage: driver" } }
        check(app.failures.isEmpty()) { app.failures.toString() }
        wire.call("frame", stage, portrait(vm))
    }
    frame("entry")
    vm.setModelConfig(vm.modelOptions.value.single { it.providerName == "甲站" }.id)
    vm.settle()
    frame("model")
    fun pick(key: String) {
        val chips = portrait(vm).getJSONArray("chips")
        check((0 until chips.length()).any { chips.getJSONArray(it).getString(0) == key })
        vm.bindCharacter(key)
    }
    var skip = setOf<Job>()
    suspend fun others() = withTimeout(10000) {
        while (true) {
            val jobs = vm.viewModelScope.coroutineContext.job.children.filter { it !in skip }.toList()
            if (jobs.isEmpty()) break
            jobs.joinAll()
        }
    }
    try {
        if (entry == "pick" || race) {
            app.pause = race
            pick(picks)
            if (race) {
                withTimeout(8000) { app.empty.await() }
                skip = vm.viewModelScope.coroutineContext.job.children.toSet()
                check(skip.size == 1)
                frame("readEmpty")
                if (entry == "double" || entry == "twice") {
                    pick(if (entry == "double") "C" else "N")
                    others()
                    frame("second")
                    app.allow.countDown()
                    skip = emptySet()
                }
            }
            others()
        }
        frame("chosen")
        val switch = if (entry == "hiddenRP") "ROLEPLAY" else c.getString("switch")
        if (switch.isNotEmpty()) { vm.setMode(ConversationMode.valueOf(switch)); vm.settle() }
        if (change == "missing") wire.call("removeCard")
        if (change == "rename") app.characterDao.update(app.characterDao.get("C")!!.copy(name = "青禾"))
        frame("ready")
        val draft = Draft(vm)
        draft.type("下一班船呢？")
        check(draft.enabled)
        app.holdRequest = entry == "between"
        draft.sendInput()
        if (entry == "between") {
            withTimeout(9000) { app.intercept.await() }
            val active = vm.viewModelScope.coroutineContext.job.children.toSet()
            app.allow.countDown()
            skip.single().join()
            // The binding launches its own refresh; joining the binding alone does not join that read.
            vm.viewModelScope.coroutineContext.job.children.filter { it !in active }.toList().joinAll()
            skip = emptySet()
            frame("inserted")
            app.release.countDown()
        }
        if (c.getBoolean("hold")) {
            withTimeout(9000) { vm.streamingContent.first { it == "天亮" }; app.flushed.await() }
            frame("half")
            if (c.getString("answer") == "stop") vm.stopGeneration()
            app.streamGate.countDown()
        }
        others()
        if (entry == "late") {
            frame("answeredFirst")
            app.allow.countDown()
            vm.settle()
            val fault = app.failures.single()
            check(fault is IOException && fault.message == "UNIQUE constraint failed: branch_messages.branchId, branch_messages.position")
            wire.call("frame", "caught", JSONObject().put("reason", fault.message))
            app.failures.clear()
        }
        frame("answered")
    } finally { app.allow.countDown(); app.streamGate.countDown(); app.release.countDown() }
    current.destroy()
    home.destroy()
    wire.call("reconnect")
    val cold = App(wire)
    val list = Page(Listing(cold)).apply { show() }
    val row = list.vm.rows().single()
    check(row.id == conv.id)
    val title0 = convTitle(row.title, "未命名会话")
    wire.call("frame", "list", JSONObject().put("title", title0).put("letter", title0.take(1))
        .put("label", modeLabel(row.mode)).put("cast", JSONArray(row.characterIdsJson)))
    val again = Page(Chat(cold, row.id)).apply { show() }
    wire.call("frame", "again", portrait(again.vm))
    check(!wire.broken && cold.failures.isEmpty())
    again.destroy(); list.destroy()
}
