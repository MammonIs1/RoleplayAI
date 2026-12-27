package ai.roleplay.domain.orchestrator

import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.entity.AgentEntity
import org.json.JSONObject

/**
 * 多智能体编排器（任务书第十部分）。
 *
 * 策略：
 *  - fixed        固定顺序（按 createdAt）
 *  - round_robin  轮流（按 roundIndex 轮转）
 *  - random       随机
 *  - director     导演（LLM 从候选中选人）
 *  - event        事件触发（按 Agent 的 schedulingJson.triggerKeywords 匹配历史文本；无命中回退固定）
 *  - condition    条件触发（triggerKeywords / minMessages / everyNRounds 任一满足）
 *  - parallel     并行意图（返回所有候选；⚠️ W0-11 现状：调用方仍串行执行——真并发留 W2 Agent Runtime，勿当已实现）
 *  - autonomous   自主（优先由导演/Agent 自选，回退轮流）
 *
 * 护栏：每轮最大调用数（maxPerRound）、同 Agent 连续发言上限（maxConsecutive，配合 lastSpeakerId 使用）。
 * 上下文隔离：visibilityJson {"seeAll":bool,"seeRoles":["character",...]}。
 */
object Orchestrator {

    data class AgentTurn(val agent: AgentEntity, val prompt: String)

    data class RoundResult(
        val turns: List<AgentTurn>,
        val logs: List<String>,
        /** true 表示 parallel 策略选中全部候选。⚠️ W0-11：当前消费方（runAgentRound）串行执行各 turn，
         *  此标志为 W2 真并发的预留契约——在 W2 落地前不得声称并行已实现。 */
        val parallel: Boolean = false,
    )

    fun planOrder(
        agents: List<AgentEntity>,
        policy: String,          // fixed|round_robin|random|director|event|condition|parallel|autonomous
        directorPick: (List<AgentEntity>, String) -> AgentEntity?,
        historyText: String,
        roundIndex: Int,
        maxPerRound: Int,
        lastSpeakerId: String? = null,
        consecutiveCount: Int = 0,
        maxConsecutive: Int = 2,
    ): RoundResult {
        val logs = mutableListOf<String>()
        if (agents.isEmpty()) return RoundResult(emptyList(), listOf("没有可用角色"))
        var parallel = false
        var ordered: List<AgentEntity> = when (policy) {
            "round_robin" -> agents.sortedBy { it.name }.let { l ->
                l.drop(roundIndex % l.size) + l.take(roundIndex % l.size)
            }
            "random" -> agents.shuffled()
            "director" -> {
                val picked = directorPick(agents, historyText)
                logs += "导演选定：${picked?.name ?: "（未选出）"}"
                listOfNotNull(picked)
            }
            "autonomous" -> {
                val picked = runCatching { directorPick(agents, historyText) }.getOrNull()
                if (picked != null) {
                    logs += "自主发言选定：${picked.name}"
                    listOf(picked)
                } else {
                    logs += "自主策略回退为轮流"
                    agents.sortedBy { it.name }.let { l -> l.drop(roundIndex % l.size) + l.take(roundIndex % l.size) }
                }
            }
            "event" -> {
                val matched = agents.filter { eventTriggered(it, historyText, roundIndex) }
                if (matched.isEmpty()) {
                    logs += "事件未触发，回退固定顺序"
                    agents.sortedBy { it.createdAt }
                } else matched.sortedBy { it.createdAt }
            }
            "condition" -> {
                val matched = agents.filter { conditionMet(it, historyText, roundIndex) }
                if (matched.isEmpty()) {
                    logs += "条件未满足，本轮无发言者"
                    emptyList()
                } else matched.sortedBy { it.createdAt }
            }
            "parallel" -> {
                parallel = true
                agents.sortedBy { it.createdAt }
            }
            else -> agents.sortedBy { it.createdAt } // fixed
        }.take(maxPerRound)

        // 连续发言护栏：若候选全部会连续超过上限，则逐步放开避免完全卡死
        if (maxConsecutive > 0 && !lastSpeakerId.isNullOrBlank() && consecutiveCount >= maxConsecutive) {
            val filtered = ordered.filter { it.id != lastSpeakerId }
            if (filtered.isEmpty() && ordered.isNotEmpty()) {
                logs += "连续发言上限达到，但仅有同一 Agent，放行一次"
            } else if (filtered.isNotEmpty()) {
                logs += "跳过连续发言的 Agent：$lastSpeakerId"
                ordered = filtered
            }
        }
        ordered.forEach { logs += "本轮发言：${it.name}（${it.role}）" + if (parallel) " [并行]" else "" }
        return RoundResult(ordered.map { AgentTurn(it, "") }, logs, parallel)
    }

    /** event 策略：schedulingJson.triggerKeywords 命中历史文本（未配置视为不触发）。 */
    fun eventTriggered(agent: AgentEntity, historyText: String, roundIndex: Int): Boolean {
        val obj = runCatching { JSONObject(agent.schedulingJson ?: "") }.getOrNull() ?: return false
        val kws = obj.optJSONArray("triggerKeywords")?.let { a ->
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        } ?: emptyList()
        if (kws.isEmpty()) return false
        return kws.any { historyText.contains(it, ignoreCase = true) }
    }

    /** condition 策略：triggerKeywords 命中 / minMessages 达到 / everyNRounds 命中，任一满足。 */
    fun conditionMet(agent: AgentEntity, historyText: String, roundIndex: Int): Boolean {
        val obj = runCatching { JSONObject(agent.schedulingJson ?: "") }.getOrNull() ?: return true
        val hasAny = obj.has("triggerKeywords") || obj.has("minMessages") || obj.has("everyNRounds")
        if (!hasAny) return true
        val kws = obj.optJSONArray("triggerKeywords")?.let { a ->
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        } ?: emptyList()
        val kwHit = kws.any { historyText.contains(it, ignoreCase = true) }
        val minMessages = obj.optInt("minMessages", 0)
        val messagesHit = minMessages > 0 && historyText.count { it == '\n' } + 1 >= minMessages
        val every = obj.optInt("everyNRounds", 0)
        val everyHit = every > 0 && roundIndex % every == 0
        return kwHit || messagesHit || everyHit
    }

    /** 该 Agent 可见的历史（角色隔离）。 */
    fun visibleHistory(
        agent: AgentEntity,
        history: List<ai.roleplay.domain.provider.ChatMessage>,
    ): List<ai.roleplay.domain.provider.ChatMessage> {
        val vis = runCatching { JSONObject(agent.visibilityJson) }.getOrDefault(JSONObject())
        if (vis.optBoolean("seeAll", true)) return history
        val roles = vis.optJSONArray("seeRoles")?.let { a -> (0 until a.length()).map { a.getString(it) } }
            ?: return history
        return history.filter { m -> m.role in roles || m.speakerId == agent.characterId }
    }

    /** Agent 的系统提示词组装（角色卡可见字段 + 行为规则 + 自身 prompt + 记忆/关系注入由调用方拼接）。 */
    fun agentSystemPrompt(
        agent: AgentEntity,
        characterPrompt: String?,
        memoryLines: List<String>,
        relationshipLines: List<String>,
    ): String {
        val sb = StringBuilder()
        sb.append("你是「${agent.name}」（${agent.role}）。")
        characterPrompt?.let { sb.append("\n\n").append(it) }
        if (agent.prompt.isNotBlank()) sb.append("\n\n").append(agent.prompt)
        if (memoryLines.isNotEmpty()) sb.append("\n\n你的记忆：\n").append(memoryLines.joinToString("\n"))
        if (relationshipLines.isNotEmpty()) sb.append("\n\n当前关系：\n").append(relationshipLines.joinToString("\n"))
        return sb.toString()
    }

    fun estimateTokens(text: String): Int = TokenEstimator.estimate(text)
}
