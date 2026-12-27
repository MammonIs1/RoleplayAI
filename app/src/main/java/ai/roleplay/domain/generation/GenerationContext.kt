package ai.roleplay.domain.generation

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.MessageStore

/**
 * A-4：生成上下文快照——生成启动时不可变绑定会话行/分支/模型配置/推理等级。
 *
 * 本生成任务的全部落库与关键读取走此上下文，杜绝中途漂移
 * （W0-01 模式的类型化统一；W2 Agent Runtime 按轮复用——每个 agent turn 一个 GenerationContext）。
 *
 * 不可变性由 ConversationRow 快照保证：data class 在 capture 时冻结，
 * 之后 store 状态怎么变（切分支/改配置）都不影响已捕获的 ctx。
 */
data class GenerationContext(val conversation: ConversationRow) {

    /** 生成启动时分支快照（W0-01）：本任务全部落库走此分支。null=异常态（无活跃分支，调用方处理）。 */
    val branchId: String? = conversation.activeBranchId

    /** 生成启动时模型配置。null=未配置（调用方处理）。 */
    val modelConfigId: String? = conversation.modelConfigId

    /** 生成启动时推理等级（会话级覆盖；null=走模型能力推导）。 */
    val reasoningLevel: String? = conversation.reasoningLevel

    /** 群聊/竞技场轮次（走 runAgentRound 路径）。 */
    val isGroupRound: Boolean
        get() = conversation.mode == ConversationMode.GROUP || conversation.mode == ConversationMode.ARENA

    companion object {
        /** 从 store 捕获；会话不存在返回 null（调用方处理）。 */
        fun capture(store: MessageStore, conversationId: String): GenerationContext? {
            val conv = store.getConversation(conversationId) ?: return null
            return GenerationContext(conv)
        }
    }
}