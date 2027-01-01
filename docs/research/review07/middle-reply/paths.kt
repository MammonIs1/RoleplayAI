// Inserted into the disposable observer, not the application. Only settled projections.
private class Data(private val container: App) : ViewModel(container.scope()) {
@@data@@
}

private fun response(reply: JSONObject): ResponseBody {
    val text = reply.getString("text")
    if (!reply.optBoolean("cut")) return text.toResponseBody()
    val stream = object : okio.ForwardingSource(okio.Buffer().writeUtf8(text)) {
        override fun read(sink: okio.Buffer, byteCount: Long): Long {
            val n = super.read(sink, byteCount)
            if (n < 0) throw IOException("fixture cut")
            return n
        }
    }.buffer()
    return object : ResponseBody() {
        override fun contentType(): MediaType? = null
        override fun contentLength() = -1L
        override fun source() = stream
    }
}

private data class Buttons(val next: (() -> Unit)?, val menu: (() -> Unit)?, val redo: (() -> Unit)?,
                           val interrupted: Boolean) {
    fun names() = listOfNotNull(next?.let { "next" }, menu?.let { "menu" }, redo?.let { "redo" },
        if (interrupted) "interrupted" else null)
}

private fun buttons(vm: Chat, msg: ChatUiMessage): Buttons {
    val regeneratingId = vm.regeneratingId.value
    @@regen@@
    check(!regen && regeneratingId == null)
    val regenerating = regen
    val @@visible@@
    val @@continue@@
    val @@regenerate@@
    val menu: (() -> Unit)? = @@menu@@
    val interrupted = @@partial@@
    val visible = showActions && !msg.isUser
    return Buttons(if (visible) onContinue else null, menu,
        if (visible || interrupted) onRegenerate else null, interrupted)
}

private fun count(vm: Data): Int {
    val state = vm.state.value
    checkNotNull(state.counts)
    @@count@@
    return orphanCount
}

// Section
    // Construct history with the real store; 'x' is a soft-deleted row, never a gap.
    val target = app.insertDelete.appendMessage(id, "沿着西堤走，", SpeakerType.AGENT,
        source = VersionSource.AI_GENERATION, branchId = west, modelConfigId = "a").first
    val tail = c.getString("tail")
    val reverse = c.optBoolean("reverse")
    for (i in if (reverse) tail.indices.reversed() else tail.indices) {
        val mid = if (i == 0 && reverse) app.insertDelete.insertUserMessage(id, 3, "还能改期吗？", branchId = west).first
            else if (i == 0) app.insertDelete.appendMessage(id, "还能改期吗？", SpeakerType.USER, branchId = west).first
            else app.insertDelete.appendMessage(id, "改到明天。", SpeakerType.AGENT,
                source = VersionSource.AI_GENERATION, branchId = west, modelConfigId = "a").first
        if (i == 0) app.messageStore.toggleLocked(west, mid)
        if (tail[i] == 'x') app.insertDelete.deleteInBranch(west, mid)
    }
    x.vm.refresh()
    x.vm.settle()
    val original = x.vm.window.value.messages.single { it.messageId == target }.versionId
    var dialog: Page<Data>? = null
    fun one(part: Boolean) = x.vm.window.value.messages.single {
        it.content.startsWith("西灯") && it.partial == part
    }
    frame("ready")
// Section
                "continue", "menu", "regen", "more-half", "more-full", "redo-half" -> {
                    check(!x.vm.isGenerating.value && x.page.lifecycle.currentState == Lifecycle.State.RESUMED)
                    val m = when (step) {
                        "more-half", "redo-half" -> one(true)
                        "more-full" -> one(false)
                        else -> x.vm.window.value.messages.single { it.messageId == target }
                    }
                    val choices = buttons(x.vm, m)
                    val action = when (step) {
                        "menu" -> choices.menu
                        "regen", "redo-half" -> choices.redo
                        else -> choices.next
                    }
                    checkNotNull(action) { "$key: $step unavailable" }()
                    x.vm.settle()
                }
                "restore" -> {
                    val m = x.vm.window.value.messages.single { it.messageId == target }
                    check(m.versionCount == 2 && m.versionId != original)
                    x.vm.switchVersion(target, original)
                    x.vm.settle()
                }
                "discard" -> {
                    val b = x.vm.branches.value.single { it.id == west }
                    check(!b.isMain && !b.active && !discarded)
                    x.vm.deleteBranch(b.id) // affirmative response to the separate delete prompt
                    x.vm.settle()
                    check(x.vm.branches.value.none { it.id == west })
                    discarded = true
                }
                "drop-half", "drop-full", "drop-question" -> {
                    check(!x.vm.convLocked.value)
                    val m = if (step == "drop-question") x.vm.window.value.messages.single { it.content == "还能改期吗？" }
                            else one(step == "drop-half")
                    x.vm.deleteMessage(m.messageId) // explicit confirmed deletion
                    x.vm.settle()
                }
                "undo" -> { checkNotNull(x.vm.lastDeleted.value); x.vm.undoDelete(); x.vm.settle() }
                "repair", "cancel", "inspect", "preview", "confirm" -> {
                    val retained = step in setOf("preview", "confirm")
                    if (retained) x.page.hide() else x.destroy()
                    val p = if (step == "confirm") checkNotNull(dialog) else {
                        check(dialog == null)
                        Page(Data(app)).apply { attach(vm::refreshCounts) }
                    }
                    p.show()
                    val vm = p.vm
                    val n = count(vm)
                    report = JSONObject().put("shown", n).put("button", n > 0).put("refreshes", p.refreshes)
                    if (step != "inspect") check(n > 0)
                    if (step == "repair" || step == "confirm") {
                        var repairReport: InsertDeleteUseCase.RepairReport? = null
                        @@confirm@@
                        vm.settle()
                        val r = checkNotNull(repairReport)
                        report.put("fixed", r.fixed).put("skipped", r.skipped).put("after", count(vm))
                            .put("here", r.byConversation[id] ?: 0)
                    }
                    if (step == "preview") {
                        // Forced two-owner interleaving; resume-count also dispatches a new ON_RESUME.
                        dialog = p
                        if (key == "resume-count") p.hide()
                    } else { p.destroy(); dialog = null }
                    if (retained) x.page.show() else x = enter("x")
                }
