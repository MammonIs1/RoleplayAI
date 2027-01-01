// Inserted inside the isolated W0ProbeTest. No expected totals or verdicts here.
private suspend fun Rig.observe(v: JSONObject, index: Int): JSONObject {
    add("X", modes[index])
    respond = { _, _ -> 200 to listOf(O, A, G, C)[index] }
    val labels = mutableMapOf<String, String>()
    val seed = v.getJSONArray("rows")
    for (i in 0 until seed.length()) {
        val line = seed.getJSONArray(i)
        val speaker = when (line.getString(0)) {
            "user" -> SpeakerType.USER
            "assistant" -> SpeakerType.AGENT
            else -> error("bad seed")
        }
        val (mid, vid) = insertDelete.appendMessage("c", line.getString(1), speaker)
        if (line.getBoolean(2)) messageStore.toggleLocked("b", mid)
        labels[vid] = i.toString()
    }
    val before = rows()
    check(before.size == seed.length())
    before.forEachIndexed { i, row ->
        check(labels[row.versionId] == i.toString() && row.locked == seed.getJSONArray(i).getBoolean(2))
    }
    if (v.has("memory")) memories = listOf(MemoryEntity(
        "m", "long", null, "c", null, content = v.getString("memory"), pinned = true, source = "manual"
    ))
    if (v.has("note")) note = v.getString("note")
    if (v.has("edge")) {
        val pair = v.getJSONArray("edge")
        val modules = JSONArray()
        for ((i, pos) in listOf("user_prefix", "user_suffix").withIndex()) {
            modules.put(JSONObject().put("id", pos).put("position", pos).put("content", pair.getString(i)))
        }
        presets = listOf(PromptPresetEntity("p", "校对", null, modulesJson = modules.toString()))
    }
    if (v.optBoolean("search")) stage() // in-memory fixed text, never a search call
    val clicked = before.getOrNull(v.optInt("at", -1))
    var accepted: MessageVersionRow? = null
    val action = v.getString("op")
    when (action) {
        "send" -> sendUserMessage(v.getString("ask")) {
            check(accepted == null)
            val original = version()
            check(original.id !in labels && before.none { it.messageId == original.messageId })
            check(rows().last().speakerType == SpeakerType.USER.name)
            accepted = original
            labels[original.id] = "q"
            when (v.optString("change")) {
                "swap" -> {
                    val twin = original.copy(id = UUID.randomUUID().toString(), parentVersionId = original.id)
                    messageStore.createVersion(twin)
                    messageStore.pinVersion("b", original.messageId, twin.id)
                    labels[twin.id] = "other"
                }
                "rewrite" -> messageStore.updateVersionContent(original.id, "同版已改", "{}")
            }
        }
        "regen" -> regenerateMessage(checkNotNull(clicked).messageId)
        "continue" -> continueGeneration(checkNotNull(clicked).messageId)
        else -> error("bad action")
    }
    settle()
    if (v.has("change")) check(accepted != null) // the controlled interleaving actually ran
    val after = rows()
    val reached = shots.isNotEmpty()
    val unmodified = before.all { old ->
        val row = after.singleOrNull { it.messageId == old.messageId }
        row != null && row.locked == old.locked && messageStore.getVersion(old.versionId)?.content == old.content &&
            (if (reached && action == "regen" && old == clicked)
                messageStore.getVersion(row.versionId)?.parentVersionId == old.versionId
            else row.versionId == old.versionId)
    }
    val addition = if (!reached || action == "regen") 0 else 1
    val kept = accepted?.let { old ->
        // Do not blame the application for the deliberately injected rewrite itself.
        val expected = if (v.optString("change") == "rewrite") "同版已改" else old.content
        old.content == v.getString("ask") && messageStore.getVersion(old.id)?.content == expected &&
            after.any { it.messageId == old.messageId }
    } ?: true
    val out = JSONObject()
    out.put("history", unmodified && kept && after.size == before.size + addition + (if (accepted == null) 0 else 1))
    out.put("stored", accepted != null)
    out.put("error", error.value.orEmpty())
    out.put("records", JSONArray(records.map { listOf(it.totalTokens, it.budgetTokens) }))
    out.put("local", JSONArray(requests.map { request -> request.map { m ->
        listOf(m.role, m.content, m.sourceVersionId?.let { labels[it] ?: "unknown" } ?: "-", m.pinned)
    } }))
    out.put("wire", JSONArray(shots.map { it.json }))
    out.put("idsOnWire", shots.any { shot -> labels.keys.any { shot.has(it) } })
    return out
}

@Test fun capture() {
    val root = java.io.File(@@dir@@)
    val vectors = JSONArray(root.resolve("cases.json").readText())
    val observations = JSONArray()
    for (n in 0 until vectors.length()) {
        val v = vectors.getJSONObject(n)
        val conv = start.copy(
            mode = ConversationMode.ROLEPLAY,
            characterIdsJson = if (v.optBoolean("actor")) "[\"r\"]" else "[]",
            promptPresetId = if (v.has("edge")) "p" else null,
        )
        modes.forEachIndexed { i, protocol -> scenario(conv) {
            val observation = observe(v, i)
            observations.put(observation.put("case", v.getString("case")).put("protocol", protocol))
        } }
    }
    root.resolve("observed.json").writeText(observations.toString())
}
