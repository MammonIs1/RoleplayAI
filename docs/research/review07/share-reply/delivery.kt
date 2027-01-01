// Spliced into a temporary test only. No Activity, ContentResolver or real destination.
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
// Section
private fun fences(md: String): List<String> {
    val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(md)
    fun visit(n: ASTNode): List<String> = if (n.type == MarkdownElementTypes.CODE_FENCE)
        listOf(md.substring(n.startOffset, n.endOffset)) else n.children.flatMap(::visit)
    return visit(tree)
}

// A comparison, not production behavior: isolate only the troublesome turn in a literal block.
private fun specimen(md: String, body: String): JSONObject {
    check(md.indexOf(body) >= 0 && md.indexOf(body) == md.lastIndexOf(body))
    val longest = Regex("`+").findAll(body).maxOfOrNull { it.value.length } ?: 0
    val delim = "`".repeat(maxOf(3, longest + 1))
    val literal = "$delim" + "text\n" + body + "\n" + delim
    val copy = md.replaceFirst(body, literal)
    return JSONObject().put("fences", fences(md)).put("control", fences(copy)).put("delim", delim)
}

private class Target(private val op: String, private val owner: Thread) {
    val contentResolver get() = this
    val events = mutableListOf<String>()
    val reached = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    val job = CompletableDeferred<Job>()
    private val file = File.createTempFile("copy-", ".fixture", root)
    private var attempted: ByteArray? = null
    private fun log(name: String) { events.add(name + if (Thread.currentThread() === owner) ":main" else ":other") }
    fun openOutputStream(uri: String): java.io.OutputStream? {
        log("open:$uri")
        if (op == "null") return null
        if (op == "deny") throw IOException("fixture refused open")
        if (op == "clear-open") { reached.complete(Unit); check(release.await(10, TimeUnit.SECONDS)) }
        val stream = file.outputStream()
        return object : java.io.OutputStream() {
            override fun write(b: Int) = error("unexpected single byte")
            override fun write(bytes: ByteArray) {
                log("write")
                attempted = bytes.copyOf()
                if (op == "write") {
                    stream.write(bytes, 0, 4)
                    throw IOException("fixture after four bytes")
                }
                stream.write(bytes)
                log("wrote")
            }
            override fun close() {
                log("close")
                stream.close()
                if (op == "close") throw IOException("fixture close")
                if (op == "shortened") java.io.RandomAccessFile(file, "rw").use { it.setLength(4) }
                log("closed")
            }
        }
    }
    fun read(body: String): JSONObject {
        val bytes = file.readBytes()
        val result = JSONObject().put("io", events).put("separate", job.isCompleted)
            .put("hex", okio.Buffer().write(bytes).readByteString().hex())
            .put("attempt", attempted?.decodeToString(throwOnInvalidSequence = true) ?: "")
        if ("船次=7" in body) result.put("gfm", specimen(bytes.decodeToString(throwOnInvalidSequence = true), body))
        return result
    }
}

private class Picker(private val container: App, private val engine: Recomposer, val entry: String) {
    private lateinit var composition: Composition
    private lateinit var click: () -> Unit
    lateinit var result: (String?) -> Unit
    lateinit var name: String
    lateinit var pending: () -> Boolean
    fun register(block: (String?) -> Unit): Picker { result = block; return this }
    fun launch(filename: String) { name = filename }
    @Composable private fun chat(vm: Chat) {
        @@chat-result@@
        pending = { false }
        val title = vm.title.value
        click = {
            var showMore = true
            @@chat-action@@
        }
    }
    @Composable private fun list(vm: Listing, conv: ConversationRow) {
        @@remember@@
        val exportContext = container.context
        @@list-result@@
        pending = { exportFor != null }
        click = {
            var menuFor: ConversationRow? = conv
            @@list-action@@
        }
    }
    fun mount(x: Chat, y: Listing, fresh: Boolean) {
        if (fresh) composition = Composition(Sink(), engine)
        composition.setContent { if (entry == "chat") chat(x) else list(y, y.rows().single()) }
    }
    fun pick() { click() }
    fun unmount() = composition.dispose()
}

private fun seen(vm: Chat, msg: ChatUiMessage): JSONObject {
    val regeneratingId = vm.regeneratingId.value
    val streamingContent = vm.streamingContent.value
    val streamingReasoning = vm.streamingReasoning.value
    @@shown@@
    return JSONObject().put("speech", shown.content).put("source", msg.content).put("part", shown.partial)
        .put("label", shown.speakerName ?: speakerLabel(shown.speakerType)).put("vid", msg.versionId)
}
// Section
    val entry = c.getString("entry")
    val op = c.getString("op")
    val stream = op.startsWith("stream")
    val db = app.messageStore
    val text = c.getString("text")
    val person = CharacterEntity("dock", "林舟", null, null, null, null, null)
    app.characterDao.upsert(person)
    if (op.startsWith("collision")) app.agentDao.upsert(AgentEntity("dock", "值班员", null, "custom", modelConfigId = null))
    val kind = if (stream || op == "collision-agent") SpeakerType.AGENT else SpeakerType.CHARACTER
    val (target, original) = app.insertDelete.appendMessage(id, text, kind, if (stream) null else "dock",
        VersionSource.AI_GENERATION, if (op in setOf("update", "update-after", "partial")) """{"partial":true}""" else "{}",
        branchId = west, modelConfigId = "a")
    app.insertDelete.appendMessage(id, "还能改期吗？", SpeakerType.USER, branchId = west)
    app.insertDelete.appendMessage(id, "改到明天。", SpeakerType.AGENT, branchId = west, source = VersionSource.AI_GENERATION)
    val dest = Target(op, Thread.currentThread())
    app.context = dest
    var x = Page(Chat(app, id)).apply { show() }
    var y = Page(Listing(app)).apply { show() }
    val picker = Picker(app, engine, entry)
    val resume = CountDownLatch(1)
    fun message() = x.vm.window.value.messages.single { it.messageId == target }
    fun frame(stage: String, view: JSONObject) {
        check(!wire.broken) { key }
        wire.call("frame", stage, view.put("west", west).put("east", east).put("target", target).put("original", original)
            .put("pending", picker.pending()).put("file", picker.name))
    }
    fun revise(s: String) { ai.roleplay.domain.usecase.EditMessageUseCase(db).saveEdit(id, target, s) }
    fun extend() { db.updateVersionContent(original, text + "请勿上船。") }
    try {
        val held = if (stream) {
            x.vm.setModelConfig(x.vm.modelOptions.value.single { it.providerName == "甲站" }.id)
            x.vm.settle()
            app.gate = resume
            checkNotNull(buttons(x.vm, message()).redo)()
            withTimeout(8000) { x.vm.streamingContent.first { it == "西灯" } }
            // Both the generation and the existing periodic UI flush can still be alive.
            x.vm.viewModelScope.coroutineContext.job.children.toSet().also { check(it.isNotEmpty()) }
        } else emptySet()
        picker.mount(x.vm, y.vm, true)
        picker.pick()
        // The chat projection is a reference only when the list is the point of entry.
        frame("click", seen(x.vm, message()).put("title", y.vm.rows().single().title))
        when (op) {
            "east", "remount-east" -> app.branches.switchTo(id, east)
            "edit" -> revise("走南堤。")
            "same" -> revise(text)
            "new-title" -> db.renameConversation(id, "渡口更正")
            "rename", "rename-recreate" -> app.characterDao.update(person.copy(name = "周林"))
            "update" -> extend()
            "delete" -> app.insertDelete.deleteInBranch(west, target)
            "discard", "repair" -> {
                revise("走南堤。")
                app.insertDelete.deleteInBranch(west, target)
                app.branches.switchTo(id, east)
                app.branches.delete(id, west)
                if (op == "repair") check(app.insertDelete.repairOrphanMessages().fixed == 4)
            }
            "stream-end", "stream-cut" -> { resume.countDown(); x.vm.settle() }
        }
        if (op == "retain") picker.mount(x.vm, y.vm, false)
        if (op in setOf("remount", "remount-east", "recreate", "rename-recreate")) {
            picker.unmount()
            if (op.endsWith("recreate")) {
                x.destroy(); y.destroy()
                x = Page(Chat(app, id)).apply { show() }
                y = Page(Listing(app)).apply { show() }
            }
            picker.mount(x.vm, y.vm, true)
        }
        frame("return", JSONObject())
        val trace = mutableListOf<String>()
        app.observe = { step ->
            trace.add(step)
            if (step == "conv") when (op) {
                "between-east" -> app.branches.switchTo(id, east)
                "between-edit" -> {
                    db.renameConversation(id, "渡口更正")
                    frame("retitled", JSONObject())
                    revise("走南堤。")
                }
                "read-error" -> throw IOException("injected after conversation")
                "clear-read" -> { dest.reached.complete(Unit); check(dest.release.await(10, TimeUnit.SECONDS)) }
                else -> Unit
            } else if (op == "update-after") extend()
        }
        picker.result(if (op == "cancel") null else "local")
        val clear = op.startsWith("clear-")
        if (clear) {
            withTimeout(8000) { dest.reached.await() }
            if (entry == "chat") x.destroy() else y.destroy()
            dest.release.countDown()
        }
        if (entry == "chat") {
            withTimeout(12000) { x.vm.viewModelScope.coroutineContext.job.children.filterNot { it in held }.toList().joinAll() }
        } else y.vm.settle()
        if (entry == "chat" && op !in setOf("cancel", "clear-read", "read-error")) {
            val writer = withTimeout(8000) { dest.job.await() }
            withTimeout(8000) { writer.join() }
            check(!writer.isCancelled)
        }
        app.observe = {}
        frame("out", dest.read(text).put("trace", trace).put("failures", app.failures.map { it.message }))
        if (op == "stream") { resume.countDown(); x.vm.settle(); frame("arrived", seen(x.vm, message())) }
        picker.unmount()
        if (!(clear && entry == "chat")) x.destroy()
        if (!(clear && entry == "list")) y.destroy()
    } finally {
        resume.countDown(); dest.release.countDown()
        shell.dispose(); engine.cancel()
    }
}
