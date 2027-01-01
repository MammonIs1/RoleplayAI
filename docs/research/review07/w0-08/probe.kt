@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "UNUSED_PARAMETER", "UNUSED_VARIABLE")
package ai.roleplay.ui.chat

@@imports@@
import ai.roleplay.domain.agent.ContractToolRegistry
import ai.roleplay.domain.runtime.ToolCallRequest
import ai.roleplay.domain.tools.*
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.util.UUID

@@bridge@@
@@executor@@

private const val WORDS = "灯塔 + 周五"
private const val SAMPLE = "测试测试"
private val sites = mapOf("A" to "192.0.2.1", "B" to "192.0.2.2", "C" to "192.0.2.3")

private class Rig(val wire: Wire, val c: JSONObject) {
    val toolDao: ToolDao = ToolDao_Impl(Bridge(wire))
    val container get() = this
    val secretCipher get() = this
    val webFetcher get() = this
    fun decrypt(unused: String): String = wire.unsupported("unexpected credential")
    fun fetch(unused: String): Nothing = wire.unsupported("unexpected reader")
    val offline = LocalExecutor(this)
    lateinit var viewModelScope: CoroutineScope
    lateinit var owner: Job
    lateinit var dismiss: () -> Unit
    var inspect: () -> Unit = {}
    val events = JSONArray()
    val entry = c.getString("entry")
    val mode = c.getString("mode")
    val query = if (entry == "test") SAMPLE else WORDS
    fun note(s: String) { events.put(s) }
    fun insist(ok: Boolean) { if (!ok) wire.unsupported("unexpected fixture boundary") }

    // Test callback and provider composition; the only HTTP client is the local copy above.
    @@vm@@
    @@registry@@

    // Original editor initializers and save body. No secret, no UI or VM scheduling.
    private fun edit(initial: ToolServiceEntity?, action: String) {
        insist(initial?.apiKeyEnc == null)
        @@editor@@
        when (action) {
            "move" -> baseUrl = "https://${sites.getValue("C")}"
            "path" -> path = "/new"
            "off" -> enabled = false
            "rename" -> name = "北站"
            else -> wire.unsupported("unknown edit")
        }
        fun onSave(s: ToolServiceEntity, input: String?) {
            insist(s.apiKeyEnc == null && input == null)
            toolDao.upsert(s)
        }
        @@save@@
    }

    private fun snapshot(s: ToolServiceEntity?): String = when {
        s == null -> "-"
        !s.enabled -> "off"
        s.baseUrl == "https://${sites.getValue("C")}" -> "C"
        JSONObject(s.requestTemplateJson).getString("path") == "/new" -> "B2"
        else -> s.id
    }

    private fun change(point: String) {
        if (point != c.getString("point")) return
        note("change:$point:$mode")
        when (mode) {
            "cancel" -> owner.cancel()
            "tap" -> dismiss()
            "delete" -> wire.call("arm") // second SQLite connection, delete just B
            "switch", "renameSwitch" -> {
                if (mode == "renameSwitch") edit(toolDao.getService("A"), "rename")
                toolDao.upsertDefaults(AppDefaultsEntity(defaultSearchServiceId = "A"))
            }
            "bothOff" -> listOf("A", "B").forEach { edit(toolDao.getService(it), "off") }
            else -> edit(toolDao.getService("B"), mode)
        }
    }

    private var reads = 0
    private fun resolved(s: ToolServiceEntity?) {
        note("resolve:${snapshot(s)}")
        if (++reads == 1) change("available")
    }

    private fun tag(req: Request): String {
        val url = req.url
        insist(req.method == "GET" && req.headers.size == 0 && req.body == null && url.isHttps &&
            url.queryParameterNames == setOf("q") && url.queryParameterValues("q") == listOf(query))
        val id = sites.entries.single { it.value == url.host }.key
        if (id == "B" && url.encodedPath == "/new") return "B2"
        insist(url.encodedPath == "/search")
        return id
    }

    fun built(req: Request) {
        note("build:${tag(req)}")
        change("built")
    }

    // A local sink, not a socket. Side effects happen after the first four bytes, before EOF.
    fun receive(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val id = tag(req)
        note("take:$id")
        val text = when (mode) {
            "fail", "failAll" -> "unavailable"
            "empty" -> """{"results":[]}"""
            "invalid" -> "not-json"
            else -> """{"results":[{"title":"本地$id","url":"https://article.invalid/"}]}"""
        }
        val body = object : ForwardingSource(Buffer().writeUtf8(text)) {
            var first = true
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (chain.call().isCanceled()) throw IOException("cancelled local read")
                val n = super.read(sink, if (first) minOf(4L, byteCount) else byteCount)
                if (first) {
                    insist(n == 4L)
                    first = false
                    note("read:$id")
                    change("read")
                    if (chain.call().isCanceled()) note("callCancelled")
                }
                return n
            }
            override fun close() { super.close(); note("close:$id") }
        }.buffer().asResponseBody()
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("local")
            .code(if (mode == "fail" || mode == "failAll") 503 else 200).body(body).build()
    }

    fun downloadHtml(address: String): String {
        val u = address.toHttpUrl()
        insist(u.isHttps && u.host == "www.bing.com" && u.encodedPath == "/search" &&
            u.queryParameterValues("q") == listOf(WORDS) && u.queryParameterNames == setOf("q", "count"))
        note("builtin:I") // supplier input only, not a Call
        if (mode == "failAll" || mode == "bothOff") throw IOException("no local page")
        return """<h2><a href="https://article.invalid/">本地I</a></h2>"""
    }

    private fun manual(services: List<ToolServiceEntity>) {
        var selectedId = services.firstOrNull()?.id
        if (mode != "first" && services.isNotEmpty()) selectedId = "B"
        note("selected:${selectedId ?: "-"}")
        change("picked")
        val scope = viewModelScope
        val conversationId = "here"
        var running = false
        var error: String? = null
        fun onDismiss() = note("dismissed")
        fun onInjected(text: String) = note("staged:${text.lineSequence().first()}")
        dismiss = @@cancel@@
        inspect = { error?.let { note("notice:$it") } }
        val submit: () -> Unit = Button@{
            @@manual@@
        }
        if (services.isNotEmpty()) submit() else note("disabled")
    }

    suspend fun act() {
        val services = toolDao.byKind("search").filter { it.enabled }
        note("list:" + services.joinToString("") { it.id })
        if (entry != "manual") {
            note(if (entry == "test") "selected:B" else "default:${toolDao.getDefaults()?.defaultSearchServiceId ?: "-"}")
            change("picked")
        }
        try {
            coroutineScope {
                owner = coroutineContext.job
                viewModelScope = this
                when (entry) {
                    "manual" -> manual(services)
                    "test" -> test("B") { note("test:" + it.replace(Regex("[0-9]+ms"), "T")) }
                    "agent" -> {
                        val declared = if (mode == "deny") emptySet() else setOf("web_search")
                        val result = ContractToolRegistry(searchToolRegistry, declared).execute(
                            ToolCallRequest("one", "web_search", JSONObject().put("query", query).toString()))
                        note("answer:${result.isError}:${result.content}")
                    }
                    else -> wire.unsupported("entry")
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            note("cancelled")
        }
        inspect()
        insist(!wire.broken)
    }
}

class LookupGateTest {
    @Test fun capture() = runBlocking {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { i ->
                val c = cases.getJSONObject(i)
                wire.call("start", c.getString("id"))
                val rig = Rig(wire, c)
                rig.act()
                wire.call("reopen")
                val db = ToolDao_Impl(Bridge(wire))
                val runs = db.allRuns().map { listOf(it.serviceId, it.status, it.conversationId) }
                wire.call("finish", JSONObject().put("events", rig.events).put("runs", JSONArray(runs)))
            }
            wire.call("done")
        }
        Unit
    }
}
