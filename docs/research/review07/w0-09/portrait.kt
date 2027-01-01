// Appended to the Wire / Statement / Bridge section of probe.kt. No Android resolver.
private class Album(wire: Wire) {
    val characterDao: CharacterDao = CharacterDao_Impl(Bridge(wire))
}

private class PortraitVM(val container: Album) {
    lateinit var viewModelScope: CoroutineScope
    var refreshed = 0
    fun refresh() { refreshed++ }
    private val System = object { fun currentTimeMillis() = 90L }
    private val UUID = object { fun randomUUID() = "p" } // new character only, no draft fields
@@methods@@
}

private class Source(val filesDir: File, val step: String) {
    val contentResolver get() = this
    val report = JSONObject().put("step", step)
    lateinit var stop: () -> Unit

    // Small synthetic inputs only. Include unreferenced files; do not infer them from the DB.
    fun disk() = JSONObject().also { out ->
        filesDir.walkTopDown().filter { it.isFile }.forEach {
            check(it.length() < 2048)
            out.put(it.relativeTo(filesDir).path, java.util.Base64.getEncoder().encodeToString(it.readBytes()))
        }
    }

    fun openInputStream(uri: String): InputStream? {
        check(uri == step && !report.has("open"))
        report.put("open", true)
        if (step == "unavailable") return null
        val source = File(filesDir.parentFile, if (step == "cut-again") "C.png" else "B.png")
        return object : java.io.FilterInputStream(source.inputStream()) {
            var count = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (count == 24) {
                    // copyTo has returned from the first write; this is the second read.
                    report.put("mid", disk())
                    when (step) {
                        "cut", "cut-again" -> { report.put("fault", true); throw IOException("cut") }
                        "short" -> { report.put("short", true); return -1 }
                        "cancel-io" -> { report.put("stop", true); stop() }
                    }
                }
                val n = super.read(b, off, if (count == 0) minOf(len, 24) else len)
                if (n > 0) count += n
                if (n == -1) report.put("eof", true)
                return n
            }
            override fun close() {
                super.close()
                report.put("closedAt", count).put("closedDisk", disk())
            }
        }
    }
}

class PortraitGateTest {
    @Test fun capture() = runBlocking {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { index ->
                val c = cases.getJSONObject(index)
                wire.call("start", c.getString("id"))
                val editingId = if (c.getBoolean("create")) null else "p"
                val vm = PortraitVM(Album(wire))
                val existing = editingId?.let { vm.container.characterDao.get(it) }
                check((editingId == null) == (existing == null))
                var avatarPath = existing?.avatarUri
                val rules: List<String> = @@rules@@
                val name = "渡工"
                val greeting = if (c.getBoolean("clear")) "" else existing?.greeting ?: ""
                val modelId = existing?.modelConfigId
                val worldId = existing?.worldId
                val promptOverride = existing?.promptOverride ?: ""
                val pendingFields = emptyList<DraftField>()
                val steps = c.getJSONArray("action")
                wire.call("arm")
                repeat(steps.length()) { n ->
                    val step = steps.getString(n)
                    val context = Source(File(root, "trial-$index/files"), step)
                    var error: Any = JSONObject.NULL
                    val onDismiss = { context.report.put("dismiss", true); Unit }
                    try {
                        coroutineScope {
                            vm.viewModelScope = this
                            when (step) {
                                "remove" -> { @@remove@@ }
                                "save" -> {
@@save@@
                                }
                                else -> {
                                    val uri = step.takeUnless { it == "cancel-picker" }
                                    try {
                                        coroutineScope {
                                            val avatarScope = this
                                            context.stop = { avatarScope.cancel() }
@@pick@@
                                        }
                                    } catch (e: CancellationException) {
                                        ensureActive()
                                        check(context.report.getBoolean("stop"))
                                        context.report.put("cancelled", true)
                                    }
                                }
                            }
                        }
                    } catch (e: IOException) {
                        check(e.message == "save fault")
                        error = checkNotNull(e.message)
                    }
                    check(!wire.broken)
                    wire.call("attempt", error, context.report.put("disk", context.disk())
                        .put("path", avatarPath ?: JSONObject.NULL).put("refresh", vm.refreshed))
                }
                wire.call("reopen")
                val dao = Album(wire).characterDao
                wire.call("finish", JSONObject()
                    .put("characters", JSONArray(dao.all().map { JSONObject(it) }))
                    .put("character_fields", JSONArray(dao.allFields().map { JSONObject(it) })))
            }
            wire.call("done")
        }
        Unit
    }
}
