@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "UNUSED_PARAMETER")
package ai.roleplay.ui.data

import ai.roleplay.data.db.dao.*
import ai.roleplay.data.db.entity.*
import android.database.Cursor
import androidx.room.*
import androidx.sqlite.db.SupportSQLiteStatement
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

private val root = File(@@root@@)

// A single synchronous pipe to a private, file-backed SQLite connection. A broken
// observer must not look like an expected refusal in the VM's runCatching.
private class Wire : AutoCloseable {
    private val process = ProcessBuilder(@@python@@, "-I", "-u", "store.py")
        .directory(root).redirectError(File(root, "store.err")).start()
    private val input = process.inputStream.bufferedReader(Charsets.UTF_8)
    private val output = process.outputStream.bufferedWriter(Charsets.UTF_8)
    var broken = false
    fun unsupported(reason: String): Nothing {
        broken = true
        error("observer: $reason")
    }
    fun call(op: String, vararg args: Any): JSONObject {
        check(!broken)
        broken = true
        val request = JSONArray().put(op)
        args.forEach { request.put(it) }
        output.write(request.toString() + "\n")
        output.flush()
        val result = JSONObject(input.readLine() ?: error(File(root, "store.err").readText()))
        broken = false
        if (result.has("abort")) throw IOException(result.getString("abort"))
        return result
    }
    override fun close() {
        output.close()
        if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly()
        check(process.exitValue() == 0) { File(root, "store.err").readText() }
        input.close()
    }
}

// Generated adapters perform createQuery(), bind(), insert() and transaction calls.
// Only the driver and nested transaction semantics are substituted here.
private class Statement(val wire: Wire, val sql: String) : SupportSQLiteStatement {
    private val args = mutableMapOf<Int, Any>()
    override fun bindNull(index: Int) { args[index] = JSONObject.NULL }
    override fun bindLong(index: Int, value: Long) { args[index] = value }
    override fun bindDouble(index: Int, value: Double) { args[index] = value }
    override fun bindString(index: Int, value: String) { args[index] = value }
    override fun clearBindings() { args.clear() }
    override fun close() = clearBindings()
    fun parameters(): JSONArray {
        val params = JSONArray()
        for (i in 1..sql.count { it == '?' }) params.put(args[i] ?: wire.unsupported("unbound parameter"))
        clearBindings()
        return params
    }
    override fun executeInsert() = wire.call("insert", sql, parameters()).getLong("rowid")
    override fun executeUpdateDelete() = wire.call("update", sql, parameters()).getInt("changed")
    override fun bindBlob(index: Int, value: ByteArray) = wire.unsupported("blob")
    override fun execute() = wire.unsupported("execute")
    override fun simpleQueryForLong(): Long = wire.unsupported("query")
    override fun simpleQueryForString(): String? = wire.unsupported("query")
}

private class Bridge(val wire: Wire) : RoomDatabase() {
    override fun createInvalidationTracker() = InvalidationTracker(this, "messages")
    override fun createOpenHelper(config: DatabaseConfiguration): Nothing = wire.unsupported("Android database")
    override fun clearAllTables() = wire.unsupported("clear")
    override fun query(query: androidx.sqlite.db.SupportSQLiteQuery, signal: android.os.CancellationSignal?): Cursor {
        val bindings = Statement(wire, query.sql)
        query.bindTo(bindings)
        val data = wire.call("select", query.sql, bindings.parameters())
        val columns = data.getJSONArray("columns").let { cols -> List(cols.length(), cols::getString) }
        val rows = data.getJSONArray("rows")
        var pos = -1
        return java.lang.reflect.Proxy.newProxyInstance(Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java)) { _, method, args ->
            fun index() = args[0] as Int
            fun row() = rows.getJSONArray(pos)
            when (method.name) {
                "close" -> null
                "getCount" -> rows.length()
                "getColumnIndex" -> columns.indexOf(args[0] as String)
                "moveToNext" -> ++pos < rows.length()
                "moveToFirst" -> { pos = 0; rows.length() > 0 }
                "isNull" -> row().isNull(index())
                "getInt" -> row().getInt(index())
                "getLong" -> row().getLong(index())
                "getDouble" -> row().getDouble(index())
                "getString" -> if (row().isNull(index())) null else row().getString(index())
                else -> wire.unsupported(method.name)
            }
        } as Cursor
    }
    override val transactionExecutor: Executor = Executor { it.run() }
    override fun assertNotMainThread() = Unit
    override fun assertNotSuspendingTransaction() = Unit
    override fun compileStatement(sql: String) = Statement(wire, sql)
    override fun beginTransaction() { wire.call("begin") }
    override fun setTransactionSuccessful() { wire.call("success") }
    override fun endTransaction() { wire.call("end") }
    private val messages by lazy { MessageDao_Impl(this) }
    fun messageDao(): MessageDao = messages
}

// Restore scenario follows.
private class Uri

private class Container(private val wire: Wire) {
    val database = Bridge(wire)
    val characterDao: CharacterDao by lazy { CharacterDao_Impl(database) }
    val context get() = this
    val contentResolver get() = this
    val providerDao: ProviderDao get() = wire.unsupported("providers")
    val statsDao: StatsDao get() = wire.unsupported("stats")
    val worldDao: WorldDao get() = wire.unsupported("worlds")
    val promptDao: PromptDao get() = wire.unsupported("prompts")
    val knowledgeDao: KnowledgeDao get() = wire.unsupported("knowledge")
    val memoryDao: MemoryDao get() = wire.unsupported("memories")
    val relationshipDao: RelationshipDao get() = wire.unsupported("relationships")
    val agentDao: AgentDao get() = wire.unsupported("agents")
    val agentRunDao: AgentRunDao get() = wire.unsupported("runs")
    val registryDao: RegistryDao get() = wire.unsupported("registry")
    val toolDao: ToolDao get() = wire.unsupported("tools")
    val selected = Uri()
    fun openInputStream(uri: Uri): InputStream? {
        if (uri !== selected) wire.unsupported("changed URI")
        val source = wire.call("open")
        if (source.isNull("text")) return null
        val bytes = source.getString("text").toByteArray()
        val cut = source.getBoolean("cut")
        return object : ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (cut && pos >= 35) throw IOException("interrupted")
                return super.read(b, off, if (cut) minOf(35 - pos, len) else len)
            }
            override fun close() { super.close(); wire.call("close", pos) }
        }
    }
}

private class Rig(val container: Container) {
    lateinit var viewModelScope: CoroutineScope
    fun refreshCounts() = Unit
@@methods@@
    fun snapshot(): JSONObject {
        val s = state.value
        return JSONObject().put("busy", s.busy).put("message", s.message ?: JSONObject.NULL)
            .put("preview", s.importPreview?.let { p ->
                check(p.uri === container.selected)
                JSONObject(p).apply { remove("uri") }
            } ?: JSONObject.NULL)
    }
}

class RestoreGateTest {
    @Test fun capture() = runBlocking {
        Wire().use { wire ->
            val cases = JSONArray(File(root, "cases.json").readText())
            repeat(cases.length()) { index ->
                val c = cases.getJSONObject(index)
                wire.call("start", c.getString("id"))
                val vm = Rig(Container(wire))
                suspend fun act(op: String, action: () -> Unit) {
                    coroutineScope { vm.viewModelScope = this; action() }
                    check(!wire.broken)
                    wire.call(op, vm.snapshot())
                }
                act("preview") { vm.previewImport(vm.container.selected) }
                if (c.getBoolean("cancel")) act("cancel") { vm.cancelImport() }
                act("confirm") { vm.confirmImport() }
                if (c.getBoolean("repeat")) act("repeat") { vm.confirmImport() }
                wire.call("reopen")
                val db = Container(wire)
                val readback = JSONObject()
                for (id in listOf("a", "b", "keep")) {
                    val history = db.database.messageDao().branchMessagesFull(id)
                    val fields = db.characterDao.fieldsOf(id)
                    readback.put(id, JSONObject()
                        .put("history", JSONArray(history.map { listOf(it.messageId, it.versionId, it.content, it.locked) }))
                        .put("fields", JSONArray(fields.sortedBy { it.id }.map { listOf(it.id, it.valueJson) })))
                }
                wire.call("finish", readback)
            }
            wire.call("done")
        }
        Unit
    }
}
