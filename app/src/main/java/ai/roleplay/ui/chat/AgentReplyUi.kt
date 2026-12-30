package ai.roleplay.ui.chat

import ai.roleplay.core.error.ErrorClassifier
import ai.roleplay.core.model.vendorOf
import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.entity.GenerationStatsEntity
import ai.roleplay.domain.agent.AgentReply
import ai.roleplay.domain.agent.AgentReplyTarget
import ai.roleplay.domain.agent.incompleteAgentStatus
import ai.roleplay.domain.runtime.RunStatus
import org.json.JSONObject
import java.util.UUID

/** 重开时只从版本自身重建提示，不取“最近一次”运行或把元数据原文拼进 UI。 */
internal fun agentNotice(meta: JSONObject?, content: String): String? = when (incompleteAgentStatus(meta)) {
    RunStatus.TIMEOUT -> budgetNotice(meta?.optInt("toolLoops", 0) ?: 0, content)
    RunStatus.CANCELLED -> "生成已停止，已保留部分正文"
    else -> null
}

internal fun budgetNotice(loops: Int, content: String): String {
    val limit = if (loops in 1..64) "（$loops 轮上限）" else ""
    val result = if (content.isBlank()) "没有输出正文" else "仅保留部分正文"
    return "工具循环预算耗尽$limit，$result"
}

/** 与普通生成的估算口径一致；超预算（有/无正文）和已留草稿的停止不伪装为成功。 */
internal fun AgentReplyTarget.stats(
    providerId: String, providerName: String, configId: String, level: String?,
    durationMs: Long, messageId: String?, reply: AgentReply?, failure: Exception?,
): GenerationStatsEntity {
    val usage = reply?.usage
    val completion = usage?.completionTokens ?: reply?.content?.takeIf { it.isNotBlank() }?.let { TokenEstimator.estimate(it) }
    val (category, detail) = when {
        failure != null -> {
            val classified = ErrorClassifier.classify(failure.message, failure.javaClass.simpleName)
            val activeError = if (classified == ErrorClassifier.CANCEL) ErrorClassifier.OTHER else classified
            activeError to (failure.message ?: failure.javaClass.simpleName).take(200)
        }
        reply?.status == RunStatus.TIMEOUT -> "工具预算耗尽" to budgetNotice(reply.loops, reply.content)
        reply?.status == RunStatus.CANCELLED -> ErrorClassifier.STOPPED to "已保留部分正文"
        else -> null to null
    }
    return GenerationStatsEntity(
        id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = messageId,
        providerId = providerId, providerName = providerName, vendor = vendorOf(model), model = model,
        modelConfigId = configId, reasoningLevel = level ?: "default", promptTokens = usage?.promptTokens,
        completionTokens = completion, reasoningTokens = usage?.reasoningTokens,
        totalTokens = usage?.totalTokens ?: completion, durationMs = durationMs, firstTokenMs = null,
        tokensPerSec = if (completion != null && durationMs > 0) completion / (durationMs / 1000.0) else null,
        createdAt = System.currentTimeMillis(), errorCategory = category, errorMessage = detail,
    )
}
