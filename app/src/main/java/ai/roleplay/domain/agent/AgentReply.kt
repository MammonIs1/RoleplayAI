package ai.roleplay.domain.agent

import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.provider.ModelProvider
import ai.roleplay.domain.provider.Usage
import ai.roleplay.domain.repo.BranchMessageFullRow
import ai.roleplay.domain.runtime.RunStateMachine
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** 发言开始时冻结。编排用 agentId；群聊的消息归属是角色而非该 Agent。 */
internal data class AgentReplyTarget(
    val conversationId: String,
    val branchId: String,
    val agentId: String,
    val model: String,
    val characterId: String? = null,
) {
    /** 由调用方放进同一个本地事务；空预算卡不伪造正文。 */
    fun append(messages: InsertDeleteUseCase, reply: AgentReply): String {
        require(reply.hasCard)
        return messages.appendMessage(
            conversationId, reply.content,
            if (characterId == null) SpeakerType.AGENT else SpeakerType.CHARACTER,
            speakerId = characterId ?: agentId, source = VersionSource.AI_GENERATION,
            branchId = branchId, modelConfigId = model,
            versionMetadata = { mid, vid ->
                val receipt = if (reply.status == RunStatus.SUCCESS && reply.runId != null) {
                    BindingReceipt(conversationId, mid, vid, agentId, characterId, reply.runId, reply.loops, reply.bindingSteps)
                } else null
                receipt?.encode() ?: reply.metadataJson()
            },
        ).first
    }
}

/** 持久化投影不接受 reasoning、工具结果、参数或原始异常。 */
internal data class AgentReply(
    val content: String,
    val usage: Usage?,
    val status: RunStatus = RunStatus.SUCCESS,
    val runId: String? = null,
    val loops: Int = 0,
    val bindingSteps: List<BindingStep> = emptyList(),
) {
    val hasCard get() = content.isNotBlank() || status == RunStatus.TIMEOUT

    fun metadataJson(): String {
        if (runId == null) return "{}"
        return JSONObject().apply {
            put("runId", runId)
            put("agentStatus", RunStateMachine.toDb(status))
            put("toolLoops", loops)
            if (status != RunStatus.SUCCESS) put("partial", true)
        }.toString()
    }

    companion object {
        fun from(result: LoopResult): AgentReply {
            require(result.status == RunStatus.SUCCESS || result.status == RunStatus.TIMEOUT || result.status == RunStatus.CANCELLED)
            return AgentReply(result.finalContent.ifBlank { "" }, result.usage, result.status, result.runId, result.loops, result.bindingSteps)
        }
    }
}

/** 仅识别本契约；历史普通 partial 和用户输入保持原语义。 */
internal fun incompleteAgentStatus(meta: JSONObject?): RunStatus? {
    if (meta?.optBoolean("partial") != true) return null
    return when (meta.optString("agentStatus")) {
        "timeout" -> RunStatus.TIMEOUT
        "cancelled" -> RunStatus.CANCELLED
        else -> null
    }
}

internal fun BranchMessageFullRow.isAgentDraft(): Boolean {
    if (speakerType != SpeakerType.AGENT.name && speakerType != SpeakerType.CHARACTER.name) return false
    val json = metadataJson ?: return false
    if (!json.contains("agentStatus")) return false
    return incompleteAgentStatus(runCatching { JSONObject(json) }.getOrNull()) != null
}

/**
 * 单 Agent、群聊共用。整个函数在调用方的同一个 IO 块里执行，commit 是同步本地操作：
 * 1. 编排器取消时交回本次正文，并仍然抛出取消；纯生成没有增量，不能猜测草稿。
 * 2. 正常返回的终态直接提交，不跨调度器、不在提交后补写 partial。即使写入失败也不重试。
 * 3. 写后再检查活性，防止停止时多启动一个角色。不要把 commit 放进捕获网络异常的 try。
 */
internal suspend fun runAgentReply(
    target: AgentReplyTarget,
    request: ChatRequest,
    provider: ModelProvider,
    loop: AgentLoopOrchestrator?,
    maxLoops: Int = 8,
    onToolEvent: (String?) -> Unit = {},
    onFailure: (Exception) -> Unit = {},
    commit: (AgentReply) -> Unit,
): AgentReply {
    currentCoroutineContext().ensureActive()
    var interrupted: AgentReply? = null
    val reply = try {
        if (loop != null) {
            val result = loop.runTurn(
                target.conversationId, target.agentId, request, provider, maxLoops,
                onInterrupted = { interrupted = AgentReply.from(it) }, onToolEvent = onToolEvent,
            )
            when (result.status) {
                RunStatus.SUCCESS, RunStatus.TIMEOUT -> AgentReply.from(result)
                else -> error(result.error ?: "智能体运行结束：${result.status}")
            }
        } else {
            val result = provider.generateWithUsage(request)
            currentCoroutineContext().ensureActive()
            AgentReply(result.content, result.usage)
        }
    } catch (e: Exception) {
        interrupted?.takeIf { it.hasCard }?.let(commit)
        if (e is CancellationException) throw e
        currentCoroutineContext().ensureActive()
        onFailure(e)
        throw e
    }
    if (reply.hasCard) commit(reply)
    currentCoroutineContext().ensureActive()
    return reply
}
