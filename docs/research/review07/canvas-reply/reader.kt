// For the disposable JVM interpreter only. No Activity, layout, gestures or external links.
import ai.roleplay.domain.repo.MessageStore
import ai.roleplay.domain.repo.BranchMessageRow
import ai.roleplay.domain.rendering.ExpandedNode
import ai.roleplay.domain.rendering.JsxBlock
import ai.roleplay.domain.rendering.JsxPlan
import ai.roleplay.ui.components.rendering.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
// Section
// Stop at the renderer's argument boundary. Run the parser, projections and edit/fill event
// handling for the example form. Intentionally do not create a View or open a URI.
private @@fold@@
    exercise: Boolean = true,
): JSONObject {
    val result = JSONObject().put("seed", seed).put("body", content)
        .put("lookup", citationLookup != null).put("scope", messageScope != null).put("callback", onFormSubmit != null)
    if ("<form>" !in content) return result
    val segments = FoldParser.parse(content, seed)
    val refs = bodyReferences(segments)
    val cards = citationLookup?.let { sourceCards(refs, it) }.orEmpty()
    result.put("refs", refs.ids).put("titles", cards.map { it.title }).put("destinations", cards.mapNotNull { it.url })
    val seg = segments.single { it.jsx is JsxBlock.Parsed }
    val block = seg.jsx as JsxBlock.Parsed
    val page = componentPlanState(segments, messageScope)
    val plan = page.value.plans.getValue(block) as JsxPlan.Ready
    val events = BlockEvents(messageScope, block, page, plan, onFormSubmit, seg.rawText, seg.blockSeed)
    val form = plan.roots.single() as ExpandedNode.Element
    val field = (form.children.first() as ExpandedNode.Element).original
    val fieldKey = controlKey(seg.rawText, seg.blockSeed, emptyList(), field)
    fun value() = messageScope?.current(fieldKey, controlInitial(field)) ?: controlInitial(field)
    events.attach()
    val button = form.children.last() as ExpandedNode.Element
    val enabled = events.offersDraft && events.offersChoice && events.draftProjection(form) is FormProjection.Ready &&
        events.ownsDraftAction(form, button)
    result.put("editable", events.editable).put("draft", enabled).put("before", value())
    if (exercise) {
        // Canvas: a negative control, not a claim that the disabled button is clickable.
        events.edit(fieldKey, if (messageScope == null) "九位" else "两位")
        events.fillDraft(form, button, events.revision)
    }
    result.put("after", value())
    events.dispose()
    return result
}

private @@route@@

private fun choose(x: Owner, msg: ChatUiMessage, menu: Boolean, exercise: Boolean = true): JSONObject {
    val vm = x.vm
    val window = vm.window.value
    val streamingContent = vm.streamingContent.value
    val streamingReasoning = vm.streamingReasoning.value
    val regeneratingId = vm.regeneratingId.value
    val fillFormDraft = x.sheet.form
    @@shown@@
    var route = ""
    fun onOpenCanvas(mid: String) { route = canvas(vm.conversationId, mid) }
    @@icon@@
    val icon = if (showActions && !shown.isUser) onOpenCanvas else null
    val longPress: (() -> Unit)? = @@menu@@ else null
    @@args@@
    val data = JSONObject().put("shown", shown.content).put("source", msg.content)
        .put("icon", icon != null).put("menu", longPress != null).put("partial", shown.partial)
        .put("notice", shown.agentNotice ?: "").put("version", msg.versionId)
    if ("<form>" in shown.content) {
        check(!regen && !msg.isUser)
        data.put("render", FoldableMarkdown(msg.content, "chat:${msg.messageId}:${msg.versionId}",
            citationLookup = citationLookup, messageScope = messageScope, onFormSubmit = onFormSubmit, exercise = exercise))
    }
    if (exercise) (if (menu) longPress else icon)?.invoke()
    return data.put("route", route)
}

// Tap only the three synchronous reads. Delegate to the same generated DAO. The hook is
// used solely for the forced between-reads cases and the failures are explicit injections.
private class ReadTap(private val db: MessageStore, val key: String, val hook: (String) -> Unit) : MessageStore by db {
    val calls = mutableListOf<String>()
    private fun mark(name: String) {
        calls.add(name)
        if (key == "failure-$name" && calls.count { it == name } == 1) throw IOException("injected $name")
    }
    override fun getConversation(id: String): ConversationRow? {
        mark("conv")
        return db.getConversation(id).also { hook("conv") }
    }
    override fun branchMessages(branchId: String, includeDeleted: Boolean): List<BranchMessageRow> {
        mark("rows")
        check(!includeDeleted)
        return db.branchMessages(branchId, includeDeleted).also { hook("rows") }
    }
    override fun versionsOf(messageId: String) = run { mark("versions"); db.versionsOf(messageId) }
}

private class Reader(val messageStore: ReadTap, val engine: Recomposer) {
    private val composition = Composition(Sink(), engine)
    private val complete = CompletableDeferred<Unit>()
    private lateinit var value: () -> JSONObject
    private var received = 0
    @Composable private fun body(convId: String, messageId: String, visit: Int) {
        val container = this
        @@read@@
        received = visit
        value = {
            check(loaded)
            val current = version
            val c = current?.content
            val result = JSONObject().put("id", current?.id ?: "").put("text", c ?: "")
                .put("empty", c.isNullOrBlank()).put("calls", messageStore.calls.toList())
            if (!c.isNullOrBlank()) result.put("render", @@call@@)
            result
        }
    }
    suspend fun inspect(route: String): JSONObject {
        val args = route.split('/')
        check(args.size == 3 && args.first() == "canvas")
        val visit = received + 1
        composition.setContent { body(args[1], args[2], visit) }
        withTimeout(12000) { complete.await() }
        check(received == visit)
        return value()
    }
    fun close() = composition.dispose()
}

// Observe only scroll requests on a settled short window. No layout or measured visibility.
private class ReturnPoint(engine: Recomposer) {
    private val composition = Composition(Sink(), engine)
    private val issued = CompletableDeferred<Int>()
    private val listState = this
    private lateinit var pause: () -> Unit
    private lateinit var following: () -> Boolean
    private lateinit var keys: List<String>
    private fun scrollToItem(i: Int) { check(issued.complete(i)) }
    suspend fun mount(vm: Chat): JSONObject {
        check(!vm.isGenerating.value && vm.window.value.floor == 0 && !vm.loading.value)
        composition.setContent {
            val messages = vm.window.value.messages
            val streamingContent = vm.streamingContent.value
            val streamingReasoning = vm.streamingReasoning.value
            val streamingVisible = false
            val runningAgents = false
            val speaking: String? = null
            @@follow@@
            @@items@@
            @@scroll@@
            pause = { followBottom = false }
            following = { followBottom }
            keys = daySeparated.map { if (it is String) "sep" else (it as ChatUiMessage).content }
        }
        val index = withTimeout(12000) { issued.await() }
        return JSONObject().put("index", index).put("items", keys).put("target", keys[index]).put("following", following())
    }
    fun readOlder() { pause(); check(!following()) }
    fun retained() = following()
    fun close() = composition.dispose()
}
// Section
    app.tie = key == "late-tie"
    val stream = key.startsWith("stream")
    val form = key.startsWith("form")
    val originalText = when {
        form -> "西岸名单 [ref:ferry]\n\n<form><input id='人数' value='一位'/><button submit/></form>"
        key == "blank" -> "  "
        key == "empty" -> ""
        else -> "沿着西堤走，"
    }
    val meta = when (key) {
        "partial", "during-update", "late-update" -> """{"partial":true}"""
        "notice" -> """{"partial":true,"agentStatus":"cancelled"}"""
        else -> "{}"
    }
    if (form && key != "form-no-ref") app.registryDao.upsertCitation(
        CitationEntity("ferry", id, name = "渡口公告", uri = "https://ferry.invalid/tide"))
    val (target, original) = app.insertDelete.appendMessage(id, originalText, SpeakerType.AGENT,
        source = VersionSource.AI_GENERATION, branchId = west, modelConfigId = "a", metadataJson = meta)
    app.insertDelete.appendMessage(id, "还能改期吗？", SpeakerType.USER, branchId = west)
    app.insertDelete.appendMessage(id, "改到明天。", SpeakerType.AGENT, branchId = west)
    fun enter(vm: Chat) = Sheet(vm, engine, holder) { error("unexpected send") }.also { it.mount() }
    suspend fun owner(): Owner {
        val p = Page(Chat(app, id)).apply { show() }
        return Owner(p, enter(p.vm))
    }
    var x = owner()
    val vm = x.vm
    fun message() = vm.window.value.messages.single { it.messageId == target }
    vm.setModelConfig(vm.modelOptions.value.single { it.providerName == "甲站" }.id)
    vm.settle()
    x.sheet.type(question)
    fun report(name: String, data: JSONObject) {
        check(!wire.broken && app.failures.isEmpty()) { "$key: ${app.failures}" }
        wire.call("frame", name, data.put("west", west).put("east", east).put("target", target)
            .put("old", original).put("branch", x.vm.window.value.branchId).put("draftText", x.vm.getDraft()))
    }
    val resume = CountDownLatch(1)
    fun finish() { if (stream) resume.countDown() }
    try {
        val point = ReturnPoint(engine)
        val origin = point.mount(vm)
        point.readOlder()
        if (c.optBoolean("revision") || stream) {
            if (stream) app.gate = resume
            checkNotNull(buttons(vm, message()).redo)()
            if (stream) withTimeout(8000) { vm.streamingContent.first { it == "西灯" } }
            else {
                vm.settle()
                check(message().versionCount == 2 && message().versionId != original)
                if (key != "active") { vm.switchVersion(target, original); vm.settle(); check(message().versionId == original) }
            }
        }
        val selected = if (key == "user") vm.window.value.messages.first() else message()
        val choice = choose(x, selected, stream || key == "menu" || key == "blank")
        report("choice", choice.put("list", origin).put("draft", x.sheet.text()))
        var route = choice.getString("route")
        if (route.isEmpty()) { point.close(); x.destroy(); return@coroutineScope }
        check(route == canvas(id, target))
        if (key == "missing-conversation") route = canvas("absent", target)
        if (key == "missing-message") route = canvas(id, "absent")
        x.page.hide()
        x.sheet.detach(false)
        val db = app.messageStore
        fun latest() = db.versionsOf(target).last().id.also { check(it != original) }
        suspend fun change() {
            if (stream) { finish(); vm.settle(); return }
            if (key.endsWith("-update")) {
                db.updateVersionContent(original, originalText + "请勿上船。")
                return
            }
            val other = Page(Chat(app, id)).apply { show() }
            val actor = other.vm
            check(actor.window.value.messages.any { it.messageId == target && it.versionId == original })
            when (key.substringAfter('-')) {
                "version" -> actor.switchVersion(target, latest())
                "delete" -> { check(!actor.convLocked.value); actor.deleteMessage(target) }
                "east", "tie", "discard" -> {
                    actor.switchBranch(east); actor.settle()
                    check(actor.window.value.messages.none { it.messageId == target })
                    if (key.endsWith("discard")) {
                        check(actor.branches.value.any { it.id == west && !it.active && !it.isMain })
                        actor.deleteBranch(west)
                    }
                }
                else -> error(key)
            }
            actor.settle()
            other.destroy()
        }
        if (key.startsWith("late-") || key == "stream-late") change()
        var fired = false
        val tap = ReadTap(db, key) { step ->
            if (!fired && key.startsWith("between-") && step == if (key.endsWith("east")) "conv" else "rows") {
                fired = true
                when (key) {
                    "between-east" -> app.branches.switchTo(id, east)
                    "between-delete" -> app.insertDelete.deleteInBranch(west, target)
                    "between-version" -> db.pinVersion(west, target, latest())
                }
            }
        }
        val page = Reader(tap, engine)
        report("opened", page.inspect(route))
        if (key.startsWith("during-") || (stream && key != "stream-late")) change()
        check(key.startsWith("between-") == fired)
        report("retained", page.inspect(route).put("follow", point.retained()))
        point.close()
        page.close()
        val reentered = Reader(tap, engine)
        report("remount", reentered.inspect(route))
        reentered.close()
        if (key == "form-new-vm") { x.page.destroy(); x = owner() }
        else { x.sheet.mount(); x.page.show() }
        val again = ReturnPoint(engine)
        val back = again.mount(x.vm)
        val m = x.vm.window.value.messages.single { it.messageId == target }
        val state = JSONObject().put("draft", x.sheet.text()).put("list", back).put("text", m.content)
            .put("id", m.versionId).put("partial", m.partial)
        if (form) state.put("fields", choose(x, m, false, exercise = false).getJSONObject("render"))
        report("back", state)
        again.close()
        if (!form) {
            suspend fun clickAgain(): JSONObject {
                val current = x.vm.window.value.messages.singleOrNull { it.messageId == target }
                    ?: return JSONObject().put("available", false)
                val action = choose(x, current, key == "blank")
                val reader = Reader(ReadTap(db, "normal") {}, engine)
                val result = reader.inspect(action.getString("route"))
                reader.close()
                return action.put("available", true).put("reading", result)
            }
            report("repeat", clickAgain())
            x.destroy()
            x = owner()
            report("fresh", clickAgain())
        }
        x.destroy()
    } finally {
        finish()
        shell.dispose()
        engine.cancel()
    }
}
