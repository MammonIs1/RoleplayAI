package ai.roleplay.ui.chat

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.data.db.entity.AgentEntity
import ai.roleplay.domain.generation.GenerationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 只解析捕获的会话行。群聊走角色编排；失效的 CHAT 绑定回退普通生成，不跨模式查 Agent。 */
internal sealed interface GenerationRoute {
    data object Group : GenerationRoute
    data object Plain : GenerationRoute
    data class Bound(val agent: AgentEntity) : GenerationRoute
}

internal fun boundAgentId(settings: String): String? =
    runCatching { JSONObject(settings).opt("agentId") as? String }.getOrNull()?.takeIf { it.isNotBlank() }

internal fun routeGeneration(ctx: GenerationContext, lookup: (String) -> AgentEntity?): GenerationRoute {
    if (ctx.isGroupRound) return GenerationRoute.Group
    if (ctx.conversation.mode != ConversationMode.CHAT) return GenerationRoute.Plain
    val agent = boundAgentId(ctx.conversation.settingsJson)?.let(lookup)
    return if (agent == null) GenerationRoute.Plain else GenerationRoute.Bound(agent)
}

/** 自动标题会额外发送消息摘要。智能体覆盖了会话模型时，不得把正文旁发到另一配置。 */
internal fun GenerationRoute.allowsTitle(ctx: GenerationContext): Boolean =
    ctx.modelConfigId != null && (this !is GenerationRoute.Bound || agent.modelConfigId == null || agent.modelConfigId == ctx.modelConfigId)

internal class LocalSendFailure(
    cause: Exception? = null,
    message: String = "消息未保存，请检查内容后重新发送。",
) : Exception(message, cause)

/** 只保护本地事务及其回执。停止不能撤销已接受的发送，也不能在回执后继续启动网络。 */
internal suspend fun <T> acceptLocalSend(onStored: () -> Unit, write: suspend () -> T): T {
    val result = withContext(NonCancellable) {
        val saved = try {
            write()
        } catch (e: LocalSendFailure) {
            throw e
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            throw LocalSendFailure(e)
        }
        onStored()
        saved
    }
    currentCoroutineContext().ensureActive()
    return result
}

/**
 * 一个聊天 VM 一把门，所有入口和回调限主线程。UNDISPATCHED 在调用返回前占位，
 * 不排队重放用户动作；拒绝时不得清空草稿。取消后等在途 IO、子任务和清理退出再放行。
 * 绑定变更也从此门进入，避免点选后未落库就被下一次发送超车。
 */
internal class ChatTurnGate {
    private var owner: Job? = null
    var cancelCall: (() -> Unit)? = null

    fun tryLaunch(
        scope: CoroutineScope,
        onFailure: (Exception) -> Unit,
        onFinish: () -> Unit,
        block: suspend CoroutineScope.() -> Unit,
    ): Boolean {
        if (owner != null || !scope.isActive) return false
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val turn = coroutineContext.job
            owner = turn
            try {
                coroutineScope(block)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                // 取消阻塞 HTTP 可能抛 IOException；仅用户确实停止时抑制，不按英文文本吞错。
                if (isActive) onFailure(e)
            } finally {
                if (owner === turn) {
                    cancelCall = null
                    try { onFinish() } finally { owner = null }
                }
            }
        }
        return true
    }

    fun stop() {
        val turn = owner ?: return
        val cancel = cancelCall
        cancelCall = null
        turn.cancel()
        // cancel() 可以同步触发 finally；不能在其后重新读取可能已切换的句柄。
        runCatching { cancel?.invoke() }
    }
}
