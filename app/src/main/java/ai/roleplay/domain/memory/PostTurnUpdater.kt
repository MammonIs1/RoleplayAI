package ai.roleplay.domain.memory

import ai.roleplay.data.db.dao.CharacterDao
import ai.roleplay.data.db.dao.MemoryDao
import ai.roleplay.data.db.dao.RelationshipDao
import ai.roleplay.data.db.dao.WorldDao
import ai.roleplay.data.db.entity.RelationshipEntity
import ai.roleplay.data.db.entity.RelationshipHistoryEntity
import ai.roleplay.data.db.entity.WorldStateEntity
import ai.roleplay.data.db.entity.WorldStateHistoryEntity
import ai.roleplay.data.settings.AppSettings
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.data.provider.ProviderRouter
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 回合后的规则授权更新：一次独立模型调用，统一提取
 *  - 记忆候选（MemoryEngine 落库 + 冲突审计）
 *  - 关系变化（写 relationships + relationship_history 证据链）
 *  - 世界状态变化（写 world_states + world_state_history）
 *
 * 仅在 AppSettings 中对应开关开启时运行；由用户显式授权（设置页开关）。
 * 失败静默（不打断聊天），返回 Result 供日志/统计。
 */
class PostTurnUpdater(
    private val providerRouter: ai.roleplay.data.provider.ProviderRouter,
    private val memoryEngine: MemoryEngine,
    private val memoryDao: MemoryDao,
    private val relationshipDao: RelationshipDao,
    private val worldDao: WorldDao,
    private val characterDao: CharacterDao,
    private val settings: AppSettings,
) {

    data class Result(
        val ran: Boolean,
        val memory: MemoryEngine.CommitSummary? = null,
        val relationshipsUpdated: Int = 0,
        val statesUpdated: Int = 0,
        val error: String? = null,
    )

    fun shouldRun(): Boolean =
        settings.memoryAutoExtract || settings.autoUpdateRelationship || settings.autoUpdateWorldState

    fun run(
        conversationId: String,
        history: List<ChatMessage>,
        characterId: String?,
        worldId: String?,
        modelConfigId: String?,
        extractModelId: String? = settings.extractModelConfigId,
    ): Result {
        if (!shouldRun()) return Result(false)
        val configId = extractModelId ?: modelConfigId ?: return Result(false, error = "未配置提取模型")
        val resolved = providerRouter.resolveChain(configId).firstOrNull()?.resolved
            ?: return Result(false, error = "提取模型不可用")
        val provider = providerRouter.newProvider(resolved)
        val wantMemories = settings.memoryAutoExtract
        val wantRel = settings.autoUpdateRelationship
        val wantStates = settings.autoUpdateWorldState && worldId != null
        val existingMemories = memoryDao.forConversation(conversationId)
            .filter { it.factClass != "expired" }
            .take(30)
            .joinToString("\n") { "- [${it.factClass}] ${it.content}" }
            .ifBlank { "（无）" }
        val stateLines = worldId?.let { worldDao.statesOf(it) }
            ?.joinToString("\n") { "${it.stateKey} = ${it.valueJson}" }
            ?.ifBlank { null } ?: "（无）"
        val charName = characterId?.let { characterDao.get(it)?.name } ?: "角色"

        val system = buildString {
            append("你是角色扮演对话的幕后记录员。根据最近对话提取需要长期保存的变化，只输出一个 JSON 对象，不要解释。\n")
            append("JSON 结构：{\"memories\":[{\"subject\":\"主体\",\"predicate\":\"谓词\",\"content\":\"内容\",\"factClass\":\"confirmed|subjective|inferred\"}],")
            append("\"relationships\":[{\"from\":\"角色名或用户\",\"to\":\"角色名或用户\",\"relType\":\"关系类型\",\"stage\":\"阶段\",\"dims\":{\"intimacy\":0-100,\"trust\":0-100,\"favor\":0-100,\"hostility\":0-100,\"dependency\":0-100},\"evidence\":\"对话依据\"}],")
            append("\"states\":[{\"key\":\"状态键\",\"value\":\"值\",\"reason\":\"依据\"}]}\n")
            append("规则：只提取稳定事实与显著变化；证据不足不要输出；没有变化对应数组给空数组。")
            if (!wantMemories) append("\n本次不要提取 memories（给空数组）。")
            if (!wantRel) append("\n本次不要提取 relationships（给空数组）。")
            if (!wantStates) append("\n本次不要提取 states（给空数组）。")
        }
        val context = "角色：$charName\n\n已知记忆：\n$existingMemories\n\n已知世界状态：\n$stateLines"
        val raw = try {
            provider.generate(extractionRequest(resolved.model, system, context, history))
        } catch (e: Exception) {
            return Result(true, error = e.message ?: e.javaClass.simpleName)
        }
        val obj = extractJsonObject(raw)
        var memSummary: MemoryEngine.CommitSummary? = null
        var relCount = 0
        var stateCount = 0
        if (wantMemories) {
            val candidates = obj?.optJSONArray("memories")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val content = o.optString("content").trim()
                    if (content.isBlank()) return@mapNotNull null
                    MemoryEngine.Candidate(
                        subject = o.optString("subject").ifBlank { "未知" },
                        predicate = o.optString("predicate").ifBlank { null },
                        content = content,
                        factClass = o.optString("factClass", "confirmed")
                            .takeIf { it in setOf("confirmed", "subjective", "inferred", "unconfirmed") } ?: "confirmed",
                    )
                }
            } ?: memoryEngine.parseCandidates(raw) // 模型没输出 JSON 时回退行格式
            memSummary = memoryEngine.commitExtracted(conversationId, characterId, candidates, source = "rule:auto_extract")
        }
        if (wantRel) {
            relCount = applyRelationships(conversationId, worldId, characterId, obj?.optJSONArray("relationships"))
        }
        if (wantStates && worldId != null) {
            stateCount = applyStates(conversationId, worldId, obj?.optJSONArray("states"))
        }
        return Result(true, memSummary, relCount, stateCount)
    }

    private fun applyRelationships(
        conversationId: String,
        worldId: String?,
        characterId: String?,
        arr: JSONArray?,
    ): Int {
        arr ?: return 0
        val nameToId = characterDao.all().associate { it.name to it.id }
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val fromRaw = o.optString("from").trim()
            val toRaw = o.optString("to").trim()
            if (fromRaw.isBlank() || toRaw.isBlank()) continue
            val fromId = resolveActor(fromRaw, nameToId, characterId)
            val toId = resolveActor(toRaw, nameToId, characterId)
            val relType = o.optString("relType", "stranger").ifBlank { "stranger" }
            val stage = o.optString("stage", "")
            val evidence = o.optString("evidence", "").take(200)
            val dimsIn = o.optJSONObject("dims")
            val dims = JSONObject()
            if (dimsIn != null) {
                listOf("intimacy", "trust", "favor", "hostility", "dependency").forEach { k ->
                    if (dimsIn.has(k)) dims.put(k, dimsIn.optInt(k, 0).coerceIn(0, 100))
                }
            }
            val now = System.currentTimeMillis()
            val existing = relationshipDao.allRelationships().firstOrNull {
                it.conversationId == conversationId && it.fromId == fromId && it.toId == toId
            }
            if (existing == null) {
                val id = UUID.randomUUID().toString()
                relationshipDao.upsert(
                    RelationshipEntity(
                        id = id, worldId = worldId, conversationId = conversationId,
                        fromId = fromId, toId = toId, relType = relType,
                        dimsJson = dims.toString(), stage = stage, updatedAt = now,
                    ),
                )
                relationshipDao.insertHistory(
                    RelationshipHistoryEntity(
                        id = UUID.randomUUID().toString(), relationshipId = id, dim = "auto_update",
                        oldValue = null, newValue = dims.toString(), evidence = evidence.ifBlank { "AI 提取" },
                        createdAt = now,
                    ),
                )
                count++
            } else {
                val oldDims = runCatching { JSONObject(existing.dimsJson) }.getOrDefault(JSONObject())
                dims.keys().asSequence().forEach { k -> oldDims.put(k, dims.optInt(k)) }
                if (oldDims.toString() != existing.dimsJson || relType != existing.relType || stage != existing.stage) {
                    relationshipDao.upsert(
                        existing.copy(
                            relType = relType, stage = stage.ifBlank { existing.stage },
                            dimsJson = oldDims.toString(), updatedAt = now,
                        ),
                    )
                    relationshipDao.insertHistory(
                        RelationshipHistoryEntity(
                            id = UUID.randomUUID().toString(), relationshipId = existing.id, dim = "auto_update",
                            oldValue = existing.dimsJson, newValue = oldDims.toString(),
                            evidence = evidence.ifBlank { "AI 提取" }, createdAt = now,
                        ),
                    )
                    count++
                }
            }
        }
        return count
    }

    private fun resolveActor(raw: String, nameToId: Map<String, String>, characterId: String?): String {
        if (raw == "用户" || raw.equals("user", ignoreCase = true) || raw == "我" || raw == "玩家") return "user"
        nameToId[raw]?.let { return it }
        if (raw == characterId) return raw
        return raw.take(64)
    }

    private fun applyStates(conversationId: String, worldId: String, arr: JSONArray?): Int {
        arr ?: return 0
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key").trim()
            val value = o.optString("value").trim()
            if (key.isBlank() || value.isBlank()) continue
            val reason = o.optString("reason", "").take(200)
            val now = System.currentTimeMillis()
            val valueJson = runCatching { JSONObject.quote(value) }.getOrDefault("\"$value\"")
            val existing = worldDao.statesOf(worldId).firstOrNull {
                it.stateKey == key && (it.scope == "conversation:$conversationId" || it.scope == "global")
            }
            if (existing == null) {
                val id = UUID.randomUUID().toString()
                worldDao.upsertState(
                    WorldStateEntity(
                        id = id, worldId = worldId, scope = "conversation:$conversationId",
                        stateKey = key, valueJson = valueJson, source = "ai_extract", updatedAt = now,
                    ),
                )
                worldDao.insertStateHistory(
                    WorldStateHistoryEntity(
                        id = UUID.randomUUID().toString(), stateId = id, oldJson = null,
                        newJson = valueJson, source = "ai_extract:${reason.ifBlank { "提取" }}", createdAt = now,
                    ),
                )
                count++
            } else if (existing.valueJson != valueJson) {
                worldDao.insertStateHistory(
                    WorldStateHistoryEntity(
                        id = UUID.randomUUID().toString(), stateId = existing.id,
                        oldJson = existing.valueJson, newJson = valueJson,
                        source = "ai_extract:${reason.ifBlank { "提取" }}", createdAt = now,
                    ),
                )
                worldDao.upsertState(existing.copy(valueJson = valueJson, source = "ai_extract", updatedAt = now))
                count++
            }
        }
        return count
    }

    companion object {
        /** 上游传原始历史和最终回答；若误传临时请求，宁漏该条也不把外部资料旁发给提取模型。 */
        internal fun extractionRequest(model: String, system: String, context: String, history: List<ChatMessage>): ChatRequest {
            val transcript = history.asReversed().asSequence().filterNot { it.requestOnly }.take(10).toList()
                .asReversed().joinToString("\n") { "${it.role}: ${it.content}" }
            return ChatRequest(
                listOf(ChatMessage("system", system), ChatMessage("user", "$context\n\n最近对话：\n$transcript")),
                modelConfigId = model,
                params = mapOf("max_tokens" to 700L, "temperature" to 0.1),
            )
        }

        /** 从模型输出中提取第一个平衡的 JSON 对象（容忍 markdown 代码块与前后说明文字）。 */
        fun extractJsonObject(raw: String): JSONObject? {
            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").trim()
            val start = cleaned.indexOf('{')
            if (start < 0) return null
            var depth = 0
            var inStr = false
            var esc = false
            for (i in start until cleaned.length) {
                val c = cleaned[i]
                if (inStr) {
                    if (esc) esc = false
                    else if (c == '\\') esc = true
                    else if (c == '"') inStr = false
                } else when (c) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return runCatching { JSONObject(cleaned.substring(start, i + 1)) }.getOrNull()
                        }
                    }
                }
            }
            return null
        }
    }
}
