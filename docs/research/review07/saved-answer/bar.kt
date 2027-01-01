// Non-visual projection. Derive the row again after every settled step, never keep a stale callback.
private data class Bar(val text: String, val onDismiss: () -> Unit, val onRetry: (() -> Unit)?)
private fun bar(vm: Chat): Bar? {
    val error = vm.error.value
    return @@bar@@
}

private fun detail(vm: Chat): JSONObject {
    val action = bar(vm)
    val modelOptions = vm.modelOptions.value
    val currentModelId = vm.currentModelId.value
    val lastStatsLine = vm.lastStatsLine.value
    val reasoningLevel = vm.reasoningLevel.value
    @@model@@
    val label = @@label@@
    return JSONObject().put("error", action?.text ?: "").put("retry", action?.onRetry != null)
        .put("dismiss", action != null).put("label", label).put("option", currentModelLabel)
        .put("last", lastStatsLine ?: "").put("sum", vm.contextStatsLine.value ?: "")
        .put("messages", vm.window.value.messages.map {
            JSONObject().put("mid", it.messageId).put("vid", it.versionId).put("partial", it.partial)
                .put("stats", it.statsLine ?: "").put("user", it.isUser).put("count", it.versionCount)
        })
}

// Actions
                "main" -> {
                    check(x.vm.branches.value.single { it.isMain }.id == main)
                    switch(x, main)
                    check(x.vm.window.value.messages.isEmpty())
                }
                "dismiss", "again" -> {
                    check(!x.vm.isGenerating.value && x.page.lifecycle.currentState == Lifecycle.State.RESUMED)
                    val row = checkNotNull(bar(x.vm)) { "$key: absent error row" }
                    if (step == "dismiss") row.onDismiss() else checkNotNull(row.onRetry) { "$key: no retry" }()
                    x.vm.settle()
                }
                "move", "disable" -> {
                    // A separate editor, with the conversation owner explicitly retained.
                    x.page.hide()
                    val p = Page(Providers(app)).apply { show() }
                    val a = p.vm.state.value.providers.single { it.name == "甲站" }
                    val url = if (step == "move") "https://moved.invalid" else a.baseUrl
                    p.vm.saveProvider(a.id, a.name, url, a.protocol, null, step != "disable")
                    p.vm.settle()
                    p.destroy()
                    x.page.show()
                }
