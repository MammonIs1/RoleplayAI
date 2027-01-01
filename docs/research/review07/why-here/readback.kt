private suspend fun readPanels(vm: Chat): JSONObject {
    vm.loadContextPreview()
    vm.settle()
    vm.loadInspector()
    vm.settle()
    val context = checkNotNull(vm.contextRows.value).map { listOf(it.position, it.role, it.tokens, it.preview) }
    val inspection = vm.inspector.value?.let { b ->
        JSONObject().put("time", b.builtAt).put("tokens", b.totalTokens).put("budget", b.budget)
            .put("modules", b.modules.map { listOf(it.title, it.tokens, it.truncated, it.details) })
            .put("cuts", b.truncations).put("excerpts", b.finalMessages.takeLast(6).map { "[${it.first}] ${it.second.take(200)}" })
    }
    return JSONObject().put("context", context).put("inspection", inspection ?: JSONObject.NULL)
}
// Section
    val world = app.database.worldDao()
    world.upsertWorld(WorldEntity("w", "航务"))
    for ((rank, title, body) in listOf(Triple(20, "旧表", "八点开船。"), Triple(10, "改时", c.getString("tail")))) {
        world.upsertEntry(WorldbookEntryEntity("w$rank", "w", title = title, content = body,
            keywordsJson = """["紫帆"]""", priority = rank, enabled = c.getBoolean("enabled")))
    }
