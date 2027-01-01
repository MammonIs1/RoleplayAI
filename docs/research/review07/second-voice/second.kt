import ai.roleplay.domain.usecase.RegenerateUseCase
import androidx.compose.runtime.mutableStateMapOf
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.flow.first
import okio.buffer
// Section
    var gate = CountDownLatch(1)
    private fun response(r: JSONObject): ResponseBody {
        if (r.has("text")) return r.getString("text").toResponseBody()
        val data = okio.Buffer().writeUtf8(r.getString("first"))
        val source = object : okio.ForwardingSource(data) {
            var released = false
            override fun read(sink: okio.Buffer, byteCount: Long): Long {
                if (data.exhausted() && !released) {
                    check(gate.await(12, TimeUnit.SECONDS))
                    if (r.getBoolean("cut")) throw IOException("fixture cut")
                    data.writeUtf8(r.getString("last"))
                    released = true
                }
                return super.read(sink, byteCount)
            }
        }.buffer()
        return object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
            override fun source() = source
        }
    }
// Section
private fun midStream(vm: Chat, target: String): JSONObject {
    val characterAvatars = vm.characterAvatars.value
    val streamingSpeakerId = vm.streamingSpeakerId.value
    val streamingSpeaker = vm.streamingSpeaker.value
    val streamingContent = vm.streamingContent.value
    val streamingReasoning = vm.streamingReasoning.value
    val regeneratingId = vm.regeneratingId.value
    val isGenerating = vm.isGenerating.value
    @@visible@@
    fun bubble(msg: ChatUiMessage, image: String?): JSONObject {
        @@name@@
        return JSONObject().put("name", name).put("id", msg.speakerId.orEmpty()).put("type", msg.speakerType.name)
            .put("image", image.orEmpty()).put("text", msg.content).put("partial", msg.partial).put("version", msg.versionId)
    }
    val msg = vm.window.value.messages.single { it.messageId == target }
    @@shown@@
    check(isGenerating)
    return JSONObject().put("fieldId", streamingSpeakerId.orEmpty()).put("fieldName", streamingSpeaker.orEmpty())
        .put("target", bubble(shown, msg.speakerId?.let { characterAvatars[it] }))
        .put("extra", if (streamingVisible) bubble(@@stream@@, @@image@@) else JSONObject.NULL)
}

private fun act(vm: Chat, msg: ChatUiMessage, redo: Boolean) {
    val regeneratingId = vm.regeneratingId.value
    @@regen@@
    val @@actions@@
    val @@redo@@
    val @@more@@
    check(showActions && !msg.isUser && !vm.isGenerating.value)
    checkNotNull(if (redo) onRegenerate else onContinue).invoke()
}
// Section
    val original = current.vm.window.value.messages[2]
    val target = original.messageId
    val result = c.getString("result")
    val steps = c.getJSONArray("steps")
    for (i in 0 until steps.length()) {
        val step = steps.getString(i)
        val vm = current.vm
        val msg = vm.window.value.messages.single { it.messageId == target }
        fun back() {
            check(msg.versionCount == 2 && msg.versionId != original.versionId)
            vm.switchVersion(msg.messageId, original.versionId)
        }
        when (step) {
            "redo", "more", "during" -> {
                app.gate = CountDownLatch(1)
                try {
                    act(vm, msg, step == "redo")
                    if (model.isNotEmpty() && result != "reject") {
                        withTimeout(8000) { vm.streamingContent.first { !it.isNullOrEmpty() } }
                        wire.call("frame", "half-$step", midStream(vm, target))
                        if (step == "during") {
                            val busy = vm.viewModelScope.coroutineContext.job.children.toSet()
                            back()
                            withTimeout(8000) {
                                vm.window.first { window -> window.messages.single { it.messageId == target }.versionId == original.versionId }
                                vm.viewModelScope.coroutineContext.job.children.filter { it !in busy }.toList().joinAll()
                            }
                            wire.call("frame", "changed", midStream(vm, target))
                        }
                        if (result == "stop") vm.stopGeneration()
                    }
                } finally { app.gate.countDown() }
            }
            "back" -> back()
            "public" -> { check(!vm.isGenerating.value && !vm.savingAgent.value); vm.runAgentRoundPublic() }
            "retry" -> { check(scene(vm).getBoolean("retry")) { c.getString("id") }; vm.retryLastGeneration() }
            "open", "cold" -> reopen()
            "ask" -> Draft(vm).apply { type("在哪儿会合？"); check(enabled); sendInput() }
            else -> error(step)
        }
        current.vm.settle()
        current.vm.window.value.messages.filter { !it.isUser && it.versionCount > 1 }.forEach {
            current.vm.ensureVersionPos(it.messageId, it.versionId)
        }
        current.vm.settle()
        frame(step)
    }
    current.destroy()
}
