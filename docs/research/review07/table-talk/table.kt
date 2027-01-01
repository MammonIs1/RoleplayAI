import ai.roleplay.domain.agent.*
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolResult
// Section
    val agentRunDao = database.agentRunDao()
    val citationRegistry = CitationRegistry(database.registryDao())
    val searchToolRegistry = SearchToolRegistry(emptyList(), webFetcher = { wire.unsupported("fetch") })
    val roleplayPromptBuilder = RoleplayPromptBuilder(characterDao, database.worldDao(), database.memoryDao(),
        database.relationshipDao(), database.knowledgeDao(), database.promptDao())
    var speaking: () -> String = { error("no chat") }
// Section
private fun scene(vm: Chat): JSONObject {
    check(!vm.loading.value && vm.loadError.value == null && !vm.isGenerating.value && vm.agentBinding.value == null)
    val rows = vm.window.value.messages.map { msg ->
        @@name@@
        JSONObject().put("name", name).put("id", msg.speakerId.orEmpty()).put("type", msg.speakerType.name)
            .put("image", msg.speakerId?.let { vm.characterAvatars.value[it] }.orEmpty())
            .put("text", msg.content).put("version", msg.versionId).put("partial", msg.partial)
    }
    return JSONObject().put("mode", vm.mode.value.name).put("cast", vm.characterIds.value).put("rows", rows)
        .put("error", vm.error.value.orEmpty()).put("retry", vm.error.value != null && vm.canRetryGeneration)
        .put("stats", vm.contextStatsLine.value.orEmpty()).put("model", vm.currentModelId.value.orEmpty())
}

private suspend fun trial(wire: Wire, c: JSONObject) {
    val app = App(wire)
    val miss = c.getString("miss")
    val change = c.getString("change")
    val mode = ConversationMode.valueOf(c.getString("mode"))
    val policy = c.getString("policy")
    val cast = c.getString("cast")
    // Explicit ordering: a table-first director uses n, not the deliberately chosen d.
    for ((i, ch) in "nsldxy".withIndex()) {
        val id = ch.toString()
        app.providerDao.upsertProvider(ProviderEntity("p$id", "站$id", "https://$id.invalid", "openai_compat",
            null, null, maxRetries = 0, createdAt = i + 1L))
        app.providerDao.upsertModelConfig(ModelConfigEntity("m$id", "本机$id", "p$id", id,
            fallbackConfigId = null, createdAt = i + 1L))
    }
    for ((i, ch) in "NSL".withIndex()) {
        val id = ch.toString()
        val title = if (id == "L") "雪照" else "阿芜"
        val model = if (miss == id) "missing" else "m${id.lowercase()}"
        app.characterDao.upsert(CharacterEntity(id, title, if (id == "L") "fixture:lamp" else null,
            null, model, null, "暗记$id", "上船吧。", genParamsJson = """{"temperature":0.${i+2}}""", updatedAt = i + 1L))
        val part = listOf("北渡旅客", "南市渡工", "守灯人")[i]
        app.characterDao.upsertField(CharacterFieldEntity("f$id", id, "part", "身份", "text", JSONObject.quote(part)))
    }
    fun link(who: String, model: String, name: String, order: Long) {
        val scope = when (val value = c.getString("scope")) {
            "character", "user" -> """{"seeAll":false,"seeRoles":["$value"]}"""
            "unspecified" -> """{"seeAll":false}"""
            else -> "{}"
        }
        val config = if (miss == "helper" && model == "x") "missing" else "m$model"
        app.agentDao.upsert(AgentEntity("a$model", name, who, "judge", "批注$model", config,
            visibilityJson = scope, createdAt = order))
    }
    when (val which = c.getString("link")) {
        "N", "S" -> link(which, "x", "引航员", 10)
        "shadow" -> link("N", "x", "雪照", 10)
        "two", "reverse" -> {
            link("S", "y", "水手", 20)
            link("S", "x", "引航员", if (which == "two") 10 else 30)
        }
    }
    val home = Page(Listing(app)).apply { attach(vm::refresh); show() }
    val choices = home.vm.characters.value
    var selected = setOf<String>()
    for (key in cast) {
        val id = choices.single { it.first == key.toString() }.first
        val c = true
        @@selected@@
    }
    check(@@canCreate@@)
    wire.call("frame", "dialog", JSONObject().put("choices", choices.map { listOf(it.first, it.second) })
        .put("selected", selected.toList()).put("mode", mode.name).put("policy", policy))
    home.vm.createConversationFull("夜航", mode, selected.toList(), policy)
    home.vm.settle()
    val id = home.vm.rows().single().id
    home.destroy()
    if (c.getBoolean("suffix")) {
        app.database.promptDao().upsertPreset(PromptPresetEntity("edge", "船期", null,
            modulesJson = """[{"id":"tide","position":"user_suffix","content":"只报潮时。"}]"""))
        wire.call("preset")
    }
    var current = Page(Chat(app, id)).apply { show() }
    app.speaking = { current.vm.speakingAgent.value.orEmpty() }
    fun frame(stage: String) {
        synchronized(wire) { check(!wire.broken) { c.getString("id") } }
        check(app.failures.isEmpty()) { app.failures.toString() }
        wire.call("frame", stage, scene(current.vm))
    }
    suspend fun reopen() {
        current.destroy()
        wire.call("reconnect")
        current = Page(Chat(app, id)).apply { show() }
    }
    val model = c.getString("model")
    if (model.isNotEmpty()) {
        current.vm.setModelConfig(current.vm.modelOptions.value.single { it.id == "m$model" }.id)
        current.vm.settle()
    }
    frame("entry")
    val draft = Draft(current.vm)
    draft.type("下一班船呢？")
    check(draft.enabled)
    draft.sendInput()
    current.vm.settle()
    frame("first")
    when (change) {
        "rename" -> app.characterDao.update(app.characterDao.get("L")!!.copy(name = "青禾"))
        "relink" -> link("S", "x", "引航员", 10)
    }
    when (c.getString("follow")) {
        "retry" -> {
            check(scene(current.vm).getBoolean("retry")) { c.getString("id") }
            current.vm.retryLastGeneration()
        }
        "public" -> {
            reopen()
            frame("returned")
            current.vm.runAgentRoundPublic()
        }
    }
    current.vm.settle()
    frame("settled")
    reopen()
    frame("again")
    current.destroy()
}
