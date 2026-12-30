package ai.roleplay.domain.prompt

import ai.roleplay.data.db.dao.CharacterDao
import ai.roleplay.data.db.dao.KnowledgeDao
import ai.roleplay.data.db.dao.MemoryDao
import ai.roleplay.data.db.dao.PromptDao
import ai.roleplay.data.db.dao.RelationshipDao
import ai.roleplay.data.db.dao.WorldDao
import ai.roleplay.data.db.entity.KnowledgeFileEntity
import ai.roleplay.data.db.entity.PromptBuildEntity
import ai.roleplay.domain.provider.ChatMessage
import org.json.JSONArray
import org.json.JSONObject

/**
 * 角色扮演请求组装器：把角色卡、行为规则、世界书、世界状态、记忆、关系、场景、
 * 知识库与 Prompt 预设模块汇总给 [PromptEngine]，并把本次构建写入 prompt_builds 供 Inspector 审计。
 *
 * 只读业务数据（除 prompt_builds 审计写入外不写任何表）。
 */
class RoleplayPromptBuilder(
    private val characterDao: CharacterDao,
    private val worldDao: WorldDao,
    private val memoryDao: MemoryDao,
    private val relationshipDao: RelationshipDao,
    private val knowledgeDao: KnowledgeDao,
    private val promptDao: PromptDao,
    /** 用户画像提示词提供器（AppSettings 注入）；null 或空串 = 不注入。 */
    private val personaProvider: (() -> String?)? = null,
    /** 作者注释提供器（OOC 防偏离）：非空时注入请求尾部 system 消息。 */
    private val authorNoteProvider: (() -> String?)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /**
     * 组装一次角色扮演请求。
     * @param characterId 主角色；null 时仅基础设定 + 全局模块 + 历史。
     * @param agentId 群聊中该角色的 Agent 标识（单聊传 null）。
     * @param presetId 会话/角色绑定的预设 id；null 时回退到旧的「全局模块」预设。
     * @param memoryScopeJson Agent 的记忆范围配置 JSON（可选）：{"scopes":["long","short"],"ownerOnly":true}。
     */
    fun buildFor(
        conversationId: String,
        characterId: String?,
        history: List<ChatMessage>,
        systemBase: String = DEFAULT_SYSTEM,
        budgetTokens: Int = 3000,
        worldBookBudget: Int = 800,
        knowledgeLimit: Int = 2,
        useGlobalModules: Boolean = true,
        presetId: String? = null,
        memoryScopeJson: String? = null,
        agentId: String? = null, // W0-03： Acting agent（群聊轮次）——记忆隔离与 ownerOnly 过滤主体
        requestExtraTokens: Int = 0, // 仅预留临时请求资料的预算；不让资料触发世界书、知识检索或诊断留存。
    ): PromptEngine.BuildResult {
        val ch = characterId?.let { characterDao.get(it) }
        val fields = characterId?.let { characterDao.fieldsOf(it) } ?: emptyList()
        val recentText = history.takeLast(8).joinToString("\n") { it.content }
        val worldId = ch?.worldId
        val allStates = worldId?.let { worldDao.statesOf(it) } ?: emptyList()
        val activeStates = allStates.filter { s -> s.scope == "global" || s.scope == "conversation:$conversationId" }
        val entries = worldId?.let {
            PromptEngine.activateEntries(
                worldDao.enabledEntries(it), recentText,
                budgetTokens = worldBookBudget,
                states = activeStates,
                historyCount = history.size,
            )
        } ?: emptyList()
        val stateLines = activeStates.map { s -> "${s.stateKey} = ${s.valueJson}" }
        val now = clock()
        // W0-03（E-02 修复）：记忆隔离——ownerOnly 严格态（仅无主+自己）或默认态（无主+角色+自己，隔离其他 agent 记忆）
        val ownerOnly = memoryScopeOwnerOnly(memoryScopeJson)
        val memories = memoryDao.forConversation(conversationId).filter { m ->
            val ownerOk = when {
                ownerOnly && agentId != null -> m.ownerId == null || m.ownerId == agentId
                else -> m.ownerId == null || m.ownerId == characterId || (agentId != null && m.ownerId == agentId)
            }
            val scopeOk = memoryScopeMatches(m.scope, memoryScopeJson)
            ownerOk && scopeOk &&
                m.factClass != "expired" &&
                (m.expiresAt == null || m.expiresAt > now)
        }
        val relationships = relationshipDao.of(worldId, conversationId).filter { r ->
            r.conversationId == null || r.conversationId == conversationId
        }
        val scenes = worldDao.scenesOf(worldId, conversationId).filter { s ->
            s.status == "active" && (s.conversationId == null || s.conversationId == conversationId)
        }
        val sceneText = scenes.firstOrNull()?.let { "当前场景：${it.name}。${it.content}" }

        // 预设：显式 presetId 用新格式预设模块；未指定时回退旧的「全局模块」
        val presets = promptDao.allPresets()
        val presetModules = if (presetId != null && useGlobalModules) {
            PromptEngine.resolvePresetModules(presetId, presets)
        } else emptyList()
        val oldGlobalText = if (presetId == null && useGlobalModules) {
            presets.firstOrNull { it.name == GLOBAL_PRESET_NAME }?.let { legacyModuleContents(it.modulesJson) } ?: ""
        } else ""

        val knowledgeHits = knowledgeHits(conversationId, history, knowledgeLimit)

        // 用户画像注入（批次2）：追加到 system 段。
        val personaText = personaProvider?.invoke()?.takeIf { it.isNotBlank() }
        val effectiveSystemBase =
            if (personaText != null) "$systemBase\n\n【用户画像】$personaText" else systemBase

        // 作者注释（OOC）：注入尾部 system 指令（SillyTavern Author's Note 范式）
        // W0-04：提前取内容并计入预算（此前在预算外追加，Inspector total 低估）
        val note = authorNoteProvider?.invoke()?.trim().orEmpty()
        val noteContent = if (note.isNotEmpty()) "【作者注释（OOC 指令，严禁写入正文或对话内容）】$note" else ""
        val buildResult = PromptEngine.build(
            PromptEngine.Inputs(
                systemBase = effectiveSystemBase,
                character = ch,
                characterFields = fields,
                worldEntries = entries,
                worldStateLines = stateLines,
                memories = memories,
                relationships = relationships,
                sceneText = sceneText,
                knowledgeHits = knowledgeHits,
                history = history,
                userInstruction = oldGlobalText.ifBlank { null },
                presetModules = presetModules,
                fixedExtraTokens = ai.roleplay.core.token.TokenEstimator.estimate(noteContent),
                requestExtraTokens = requestExtraTokens,
            ),
            budgetTokens = budgetTokens,
        )
        return if (noteContent.isNotEmpty()) {
            buildResult.copy(messages = buildResult.messages + ChatMessage("system", noteContent))
        } else buildResult
    }

    /** 记忆范围匹配：memoryScopeJson 为空时全部允许；否则按 scopes（若给出）过滤。ownerOnly 由 memoryScopeOwnerOnly 单独解析（调用方过滤）。 */
    private fun memoryScopeMatches(scope: String, memoryScopeJson: String?): Boolean {
        if (memoryScopeJson.isNullOrBlank()) return true
        val obj = runCatching { JSONObject(memoryScopeJson) }.getOrNull() ?: return true
        val scopes = obj.optJSONArray("scopes")?.let { a -> (0 until a.length()).map { a.optString(it) } }
        if (scopes != null && scopes.isNotEmpty() && scope !in scopes) return false
        return true
    }

    /**
     * W0-03：ownerOnly 语义（主代理裁决，记录在案）——
     * true = agent 只见「无主 + 自己」的记忆（严格隔离，角色记忆也不给）；
     * false/未设 = 默认隔离（无主 + 角色 + 自己；其他 agent 的记忆互不可见）。
     */
    private fun memoryScopeOwnerOnly(memoryScopeJson: String?): Boolean {
        if (memoryScopeJson.isNullOrBlank()) return false
        val obj = runCatching { JSONObject(memoryScopeJson) }.getOrNull() ?: return false
        return obj.optBoolean("ownerOnly", false)
    }

    /** 旧格式全局模块（无 position/type 字段）：只取启用的 content。 */
    private fun legacyModuleContents(modulesJson: String): String =
        PromptEngine.parsePresetModules(modulesJson)
            .filter { it.enabled && it.content.isNotBlank() }
            .joinToString("\n") { it.content }

    /** 当前启用中的「全局模块」预设拼接文本。 */
    fun activeGlobalModules(): String {
        val preset = promptDao.allPresets().firstOrNull { it.name == GLOBAL_PRESET_NAME } ?: return ""
        return legacyModuleContents(preset.modulesJson)
    }

    /** 按最近一轮用户输入的关键词检索知识库段落，返回得分最高的若干段。 */
    fun knowledgeHits(
        conversationId: String,
        history: List<ChatMessage>,
        limit: Int = 2,
    ): List<String> {
        if (limit <= 0) return emptyList()
        val lastUser = history.lastOrNull { it.role == "user" }?.content ?: return emptyList()
        val terms = extractTerms(lastUser)
        if (terms.isEmpty()) return emptyList()
        val files = knowledgeDao.allEnabled()
        return scoreHits(files, terms, limit)
    }

    /** 把一次构建写入 prompt_builds（Prompt Inspector 数据源）。 */
    fun recordBuild(conversationId: String, agentId: String?, built: PromptEngine.BuildResult, keepFullBody: Boolean = false) {
        val modulesJson = JSONArray().apply {
            built.modules.forEach { m ->
                put(
                    JSONObject()
                        .put("type", m.type).put("title", m.title)
                        .put("priority", m.priority).put("tokens", m.tokens)
                        .put("truncated", m.truncated)
                        .put("details", JSONArray(m.details)), // T-HITVIS
                )
            }
        }.toString()
        // W0-05b：默认不存完整请求正文（隐私政策）——存数组包装摘要（Inspector 仍可解析）；
        // 诊断模式（数据管理页开关）才存全文。
        val finalMessagesJson = if (keepFullBody) {
            JSONArray().apply {
                built.messages.forEach { m ->
                    put(JSONObject().put("role", m.role).put("content", m.content))
                }
            }.toString()
        } else {
            val roles = JSONObject()
            built.messages.groupingBy { it.role }.eachCount().forEach { (k, v) -> roles.put(k, v) }
            JSONArray().put(
                JSONObject()
                    .put("redacted", true)
                    .put("count", built.messages.size)
                    .put("roles", roles)
                    .put("totalChars", built.messages.sumOf { it.content.length })
                    .put("note", "完整正文默认不保存（W0-05b 隐私策略）；数据管理页可开启「诊断完整正文」")
            ).toString()
        }
        promptDao.insertBuild(
            PromptBuildEntity(
                id = java.util.UUID.randomUUID().toString(),
                conversationId = conversationId,
                agentId = agentId,
                builtAt = clock(),
                totalTokens = built.totalTokens,
                budgetTokens = built.budgetTokens,
                modulesJson = modulesJson,
                truncationsJson = JSONArray(built.truncations).toString(),
                finalMessagesJson = finalMessagesJson,
            ),
        )
    }

    companion object {
        const val DEFAULT_SYSTEM =
            "你是沉浸式角色扮演引擎。始终以角色身份行动与对话，保持设定一致性，不替用户决定行动。"
        const val GLOBAL_PRESET_NAME = "全局模块"

        /**
         * 从用户输入抽取用于知识库检索的词项：英文单词（2–12 字符）+ 中文整词（≤4 字）+ 中文二元组，
         * 去重后最多返回 max 个。二元组保证长句里也能命中「王都」「魔法」这类关键词。
         */
        fun extractTerms(text: String, max: Int = 24): List<String> {
            val out = LinkedHashSet<String>()
            Regex("[A-Za-z]{2,12}").findAll(text).forEach { out += it.value }
            Regex("[\\u4e00-\\u9fa5]{2,}").findAll(text).forEach { m ->
                val s = m.value
                if (s.length <= 4) out += s
                for (i in 0 until s.length - 1) {
                    if (out.size >= max) return@forEach
                    out += s.substring(i, i + 2)
                }
            }
            return out.take(max)
        }

        /** 段落评分：一段里命中的词项越多得分越高；每段截取 400 字。 */
        fun scoreHits(files: List<KnowledgeFileEntity>, terms: List<String>, limit: Int): List<String> {
            if (terms.isEmpty() || limit <= 0) return emptyList()
            return files.flatMap { f ->
                f.content.split(Regex("\\n\\s*\\n")).mapNotNull { para ->
                    if (para.length < 20) return@mapNotNull null
                    val score = terms.count { para.contains(it, ignoreCase = true) }
                    if (score > 0) score to "[${f.name}] ${para.take(400)}" else null
                }
            }.sortedByDescending { it.first }.take(limit).map { it.second }
        }
    }
}
