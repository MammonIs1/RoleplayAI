// Provide a deterministic sequence of page lifetimes and taps, not Compose dispatch timing.
private suspend fun switchAndRead(app: App, c: JSONObject): String {
    val wire = app.wire
    suspend fun open(): Page<Modules> {
        wire.call("reconnect")
        return Page(Modules(app)).apply { show() }
    }
    val items = c.getJSONArray("items")
    if (c.getBoolean("old")) {
        val parent = c.optJSONArray("parent")
        if (parent != null) app.promptDao.upsertPreset(PromptPresetEntity("root", "时刻", null, 3,
            parent.toString(), createdAt = 1, updatedAt = 2))
        val kind = c.getString("kind")
        val gen = kind == "generation"
        app.promptDao.upsertPreset(PromptPresetEntity("edge", "全局模块", parent?.let { "root" }, 7,
            items.toString(), kind, if (gen) """{"temperature":0.5}""" else "{}",
            if (gen) "mn" else null, createdAt = 11, updatedAt = 12))
    } else {
        val draft = open()
        val vm = draft.vm
        for (i in 0 until items.length()) {
            val spec = items.getJSONObject(i)
            val text = spec.getString("content")
            check(text.isNotBlank() && '\n' !in text)
            vm.addModule(text)
            vm.settle()
            if (!spec.getBoolean("enabled")) {
                vm.toggleModule(vm.state.value.globalModules[i].id)
                vm.settle()
            }
        }
        draft.destroy()
    }
    val page = open()
    val vm = page.vm
    val key = vm.state.value.presets.single { it.name == "全局模块" }.id
    fun mark(stage: String, model: Modules) {
        val s = model.state.value
        check(!s.loading && app.failures.isEmpty())
        wire.call("frame", "settings:$stage", JSONObject().put("key", key)
            .put("rows", s.globalModules.map { listOf(it.id, it.content, it.enabled) })
            .put("version", s.presets.single { it.id == key }.version))
    }
    mark("open", vm)
    repeat(c.getInt("switches")) { i ->
        val m = vm.state.value.globalModules.single { it.content == "One line only." }
        check(m.enabled == (i == 0))
        vm.toggleModule(m.id)
        vm.settle()
        mark("tap$i", vm)
    }
    page.destroy()
    val again = open()
    mark("again", again.vm)
    again.destroy()
    return key
}
