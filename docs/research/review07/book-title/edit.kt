// Host a single editor dispatch. Local values only; no Compose timing is inferred.
private fun <T> initial(v: T) = v

private class Book(private val container: App) : ViewModel(container.scope()) {
@@methods@@
}

private fun edit(vm: Book, prior: WorldbookEntryEntity?, values: JSONObject, action: String): String {
    val d = checkNotNull(vm.state.value.detail)
    var newEntry = prior == null
    var entryEditor = prior
    var shown = ""
@@init@@
        shown = keywords
        when (action) {
            "create" -> {
                title = values.getString("title")
                content = values.getString("body")
                keywords = values.getString("words")
                priority = values.getInt("rank").toString()
                budget = values.optString("budget", "")
                regex = values.optString("regex", "")
                recursive = values.optBoolean("recursive", false)
                check(priority.all { it.isDigit() } && budget.all { it.isDigit() })
            }
            "rename", "cancel" -> title = values.getString("changeTitle")
            "same" -> Unit
            else -> error(action)
        }
        if (action == "cancel") onDismiss() else {
            check(content.isNotBlank())
@@submit@@
        }
    }
@@callback@@
    check(!newEntry && entryEditor == null)
    return shown
}

private suspend fun roundTrip(app: App, c: JSONObject) {
    val dao = app.worldDao
    val wire = app.wire
    dao.upsertWorld(WorldEntity("w", "航务"))
    suspend fun open(): Page<Book> {
        wire.call("reconnect")
        return Page(Book(app)).apply { show(); vm.openWorld("w"); vm.settle() }
    }
    fun entries(vm: Book) = checkNotNull(vm.state.value.detail).entries
    val items = c.getJSONArray("entries")
    val build = open()
    val ids = mutableListOf<String>()
    for (i in 0 until items.length()) {
        val spec = items.getJSONObject(i)
        val legacy = spec.optJSONObject("legacy")
        if (legacy == null) {
            edit(build.vm, null, spec, "create")
            build.vm.settle()
        } else {
            dao.upsertEntry(WorldbookEntryEntity("e$i", "w", title = spec.getString("title"),
                content = spec.getString("body"), keywordsJson = (legacy.optJSONArray("keys") ?:
                    JSONArray().put(spec.getString("words"))).toString(), priority = spec.getInt("rank"),
                activationConditionsJson = legacy.optJSONArray("conditions")?.toString() ?: "[]",
                refEntryIdsJson = legacy.optJSONArray("refs")?.toString() ?: "[]", weight = 0.7,
                sortOrder = legacy.optInt("order", 0), createdAt = 11L, updatedAt = 12L))
            build.vm.openWorld("w")
            build.vm.settle()
        }
        val fresh = entries(build.vm).single { it.id !in ids }
        ids.add(fresh.id)
        if (spec.optBoolean("off", false)) {
            build.vm.toggleEntry("w", fresh)
            build.vm.settle()
        }
    }
    build.destroy()
    val page = open()
    val vm = page.vm
    val old = entries(vm).single { it.id == ids.first() }
    var shown = ""
    fun mark(stage: String, at: Book) {
        check(app.failures.isEmpty())
        val rows = entries(at)
        wire.call("frame", "book:$stage", JSONObject().put("ids", ids).put("shown", shown)
            .put("order", rows.map { it.id }).put("titles", rows.map { it.title }).put("enabled", rows.map { it.enabled }))
    }
    mark("open", vm)
    when (val action = c.getString("editAction")) {
        "off", "on" -> {
            vm.toggleEntry("w", old)
            vm.settle()
            if (action == "on") vm.toggleEntry("w", entries(vm).single { it.id == old.id })
        }
        else -> shown = edit(vm, old, c, action)
    }
    vm.settle()
    mark("settled", vm)
    page.destroy()
    val reopened = open()
    mark("again", reopened.vm)
    reopened.destroy()
}
