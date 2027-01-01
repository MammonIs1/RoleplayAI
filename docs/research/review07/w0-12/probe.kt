    // Inserted into StopGapTest only. Keep observer, response script and verdict separate.
    class Watch(val after: Int, val handoff: Boolean) : okhttp3.EventListener.Factory {
        val events = CopyOnWriteArrayList<String>()
        val calls = CopyOnWriteArrayList<Call>()
        private val ended = CompletableDeferred<Thread>()
        private val reading = CompletableDeferred<Unit>()
        private val release = CountDownLatch(1)

        override fun create(call: Call): okhttp3.EventListener {
            val host = when (call.request().url.host) {
                "x.invalid" -> "X"
                "y.invalid" -> "Y"
                else -> error("unexpected host")
            }
            calls.add(call)
            val n = calls.size
            events.add("new:$n:$host")
            return object : okhttp3.EventListener() {
                override fun callStart(call: Call) { events.add("start:$n") }
                override fun callEnd(call: Call) {
                    events.add("end:$n")
                    if (n == after) ended.complete(Thread.currentThread())
                }
                override fun callFailed(call: Call, ioe: java.io.IOException) { events.add("failed:$n") }
            }
        }

        fun hit(call: Call, code: Int) {
            events.add("hit:${calls.indexOfFirst { it === call } + 1}:$code")
        }

        // The first resolution of Y (before X) is NOT the handoff. Hold only the later DAO read.
        fun lookup(id: Any?) {
            if (id != "Y" || !handoff || !ended.isCompleted || reading.isCompleted) return
            events.add("lookup:Y")
            reading.complete(Unit)
            events.add(if (release.await(8, TimeUnit.SECONDS)) "resume:Y" else "expired")
        }

        private fun backingOff(worker: Thread, adapter: String, method: String): Boolean =
            worker.state == Thread.State.TIMED_WAITING && worker.stackTrace.asList().zipWithNext().any { (a,b) ->
                a.className == "java.lang.Thread" && a.methodName.startsWith("sleep") &&
                    b.className == "ai.roleplay.data.provider.$adapter" && b.methodName == method
            }

        private suspend fun sample(adapter: String, method: String): Boolean {
            val worker = ended.await()
            if (handoff) {
                reading.await()
                return calls.size == after
            }
            // No estimate from elapsed time. Require the concrete provider's own backoff frame.
            while (calls.size == after) {
                if (backingOff(worker, adapter, method)) return true
                yield()
            }
            return false
        }

        var bracketed = false
            private set

        suspend fun window(adapter: String, method: String, action: () -> Unit) {
            if (after == 0) return
            try {
                if (withTimeoutOrNull(3000) { sample(adapter, method) } == true) {
                    events.add(if (handoff) "gap:handoff" else "gap:$adapter:$method")
                    action()
                    // Corroboration, not a gate: a repair may wake the worker immediately.
                    bracketed = (handoff || backingOff(ended.await(), adapter, method)) && calls.size == after
                } else events.add("miss")
            } finally { release.countDown() }
        }
    }

    private val dir = java.io.File(@@dir@@)
    private val fresh = "下一问-NEW-73"
    private val oldAnswer = "应答-OLD-73"
    private val newAnswer = "应答-NEW-73"

    private suspend fun Rig.measure(c: JSONObject): JSONObject {
        val i = modes.indexOf(c.getString("protocol"))
        val adapter = listOf("OpenAiCompatProvider", "AnthropicProvider", "GeminiProvider", "CodexResponsesProvider")[i]
        val lane = c.getString("lane")
        val stop = c.getBoolean("stop")
        val tool = lane == "tool"
        val bound = lane == "bound"
        val y = c.getInt("y")
        watch = Watch(c.getInt("after"), c.getBoolean("handoff"))
        val events = watch.events
        add("X", modes[i], fallback = if (y < 0) null else "Y", retries = c.getInt("x"))
        if (y >= 0) add("Y", modes[i], retries = y)
        agent = agent.copy(modelConfigId = "X", toolIdsJson = if (tool) """["web_search"]""" else "[]")
        val answer = if (bound) OK else listOf(O,A,G,C)[i]
        respond = { s, _ ->
            when {
                s.has(fresh) -> 200 to answer.replace("晚八点", newAnswer)
                shots.size == c.getInt("success") -> 200 to answer.replace("晚八点", oldAnswer)
                else -> 503 to "fixture"
            }
        }
        events.add("send")
        sendUserMessage(Q) { events.add("stored") }
        watch.window(adapter, if (bound) "withRetry" else "streamWithControl") {
            events.add(if (isGenerating.value) "busy" else "idle")
            if (stop) {
                events.add("stop")
                stopGeneration()
                events.add("returned")
            } else events.add("continue")
        }
        settle()
        events.add("joined")
        val prior = shots.toList()
        val reply = rows().filter { it.content == oldAnswer }
        val out = JSONObject().put("id", c.getString("id"))
            .put("bracketed", watch.bracketed)
            .put("question", prior.isNotEmpty() && prior.all { it.has(Q) && !it.has(fresh) })
            .put("tools", prior.count { it.has("web_search") })
            .put("same", prior.groupBy { it.host }.values.all { group -> group.map { it.json.toString() }.distinct().size == 1 })
            .put("old", reply.size).put("partial", reply.count { JSONObject(it.metadataJson ?: "{}").optBoolean("partial") })
            .put("stats", stats.size).put("runs", JSONArray(agentRunDao.allRuns().map { it.status }))
            .put("oldStored", rows().count { it.content == Q })
        // A new explicit send on the SAME controller comes only after all previous children joined.
        events.add("explicit")
        sendUserMessage(fresh) { events.add("accepted") }
        settle()
        events.add("done")
        val next = shots.drop(prior.size)
        return out.put("events", JSONArray(events)).put("fresh", next.count { it.has(fresh) })
            .put("carry", next.count { it.has(oldAnswer) }).put("answered", rows().count { it.content == newAnswer })
            .put("toolSteps", agentRunDao.allSteps().count { it.kind == "tool_call" })
    }

    @Test fun capture() {
        val input = JSONArray(dir.resolve("cases.json").readText())
        val results = JSONArray()
        for (k in 0 until input.length()) {
            val c = input.getJSONObject(k)
            val convo = if (c.getString("lane") == "plain") start else start.copy(settingsJson = BIND)
            scenario(convo) { results.put(measure(c)) }
        }
        dir.resolve("events.json").writeText(results.toString())
    }
