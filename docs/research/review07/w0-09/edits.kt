// Appended to the shared Wire / Statement / Bridge section of probe.kt by check.py.
private class Manual(wire: Wire) {
    val database = Bridge(wire)
    val memoryDao: MemoryDao = MemoryDao_Impl(database)
    val worldDao: WorldDao = WorldDao_Impl(database)
    val characterDao: CharacterDao = CharacterDao_Impl(database)
}

private class Editor(val container: Manual, val pass: Int) {
    lateinit var viewModelScope: CoroutineScope
    var refreshed = 0
    fun refresh() { refreshed++ }
    fun openWorld(worldId: String) { check(worldId == "w"); refreshed++ }

    // Deterministic names/time only inside the extracted methods. No implicit transaction.
    private val System = object { fun currentTimeMillis() = 100L + pass }
    private val UUID = object {
        var sequence = 0
        fun randomUUID() = "fresh-$pass-${++sequence}"
    }

@@methods@@
}

private fun Manual.readBack(): JSONObject {
    val memories = memoryDao.all().sortedBy { it.id }
    val states = listOf("w", "other").flatMap { worldDao.statesOf(it) }.sortedBy { it.id }
    // Read-only projection of the reopened database. No provider or recordBuild().
    val prompt = ai.roleplay.domain.prompt.RoleplayPromptBuilder(characterDao, worldDao, memoryDao,
        RelationshipDao_Impl(database), KnowledgeDao_Impl(database), PromptDao_Impl(database))
        .buildFor("elsewhere", characterDao.get("p")?.id,
            listOf(ai.roleplay.domain.provider.ChatMessage("user", "请继续")),
            systemBase = "合成试材", agentId = "reviewer", memoryScopeJson = "{\"ownerOnly\":true}")
    fun rows(values: List<Any>) = JSONArray(values.map { JSONObject(it) })
    return JSONObject()
        .put("prompt", JSONArray(prompt.messages.map { listOf(it.role, it.content) }))
        .put("memories", rows(memories))
        .put("memory_events", rows(memories.flatMap { memoryDao.eventsOf(it.id) }))
        .put("elsewhere", JSONArray(memoryDao.forConversation("elsewhere").map { it.id }.sorted()))
        .put("world_states", rows(states))
        .put("world_state_history", rows(states.flatMap { worldDao.historyOf(it.id) }))
        .put("character_fields", rows(listOf("p", "other").flatMap { characterDao.fieldsOf(it) }))
}

class EditGateTest {
    @Test fun capture() = runBlocking {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { index ->
                val c = cases.getJSONObject(index)
                wire.call("start", c.getString("id"))
                val a = c.getJSONObject("action")
                val route = a.getString("route")
                val target = if (a.isNull("id")) null else a.getString("id")
                val displayed = Manual(wire)
                val pin = if (route == "pin") displayed.memoryDao.get(checkNotNull(target)) else null
                fun field() = displayed.characterDao.fieldsOf("p").single { it.id == target }
                val original = if (route == "flags") field() else null
                wire.call("arm")
                repeat(if (c.getBoolean("retry") || a.has("next")) 2 else 1) { pass ->
                    val vm = Editor(Manual(wire), pass + 1)
                    var failure: Any = JSONObject.NULL
                    try {
                        coroutineScope {
                            vm.viewModelScope = this
                            when (route) {
                                "pin" -> vm.togglePin(checkNotNull(pin))
                                "memory" -> vm.saveMemory(target, a.getString("text"), a.getString("cls"),
                                    a.getDouble("weight"), a.getBoolean("pinned"), "long")
                                "state" -> vm.saveState("w", target, a.getString("key").trim(),
                                    JSONObject.quote(a.getString("text").trim()), "global")
                                "field" -> vm.saveField("p", target, a.getString("key").trim(),
                                    a.getString("label"), "text", a.getString("text"))
                                "flags" -> vm.toggleFieldFlag(
                                    if (pass > 0 && a.getBoolean("reload")) field() else checkNotNull(original),
                                    a.getString(if (pass > 0) "next" else "flag"))
                                else -> error(route)
                            }
                        }
                    } catch (e: IOException) {
                        // Only the wire's relayed SQLite abort is a valid failure observation.
                        failure = checkNotNull(e.message)
                    }
                    check(!wire.broken)
                    wire.call("attempt", failure, vm.refreshed)
                }
                wire.call("reopen")
                wire.call("finish", Manual(wire).readBack())
            }
            wire.call("done")
        }
        Unit
    }
}
