package ai.roleplay.domain.prompt

import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.entity.CharacterEntity
import ai.roleplay.data.db.entity.CharacterFieldEntity
import ai.roleplay.data.db.entity.MemoryEntity
import ai.roleplay.data.db.entity.RelationshipEntity
import ai.roleplay.data.db.entity.WorldStateEntity
import ai.roleplay.data.db.entity.WorldbookEntryEntity
import ai.roleplay.domain.provider.ChatMessage
import org.json.JSONArray
import org.json.JSONObject

/**
 * 提示词引擎（任务书第九部分）：模块化组装 + 优先级 + 预算裁剪 + Inspector 审计。
 *
 * 世界书激活：常驻 ∪ 关键词/正则/激活条件命中（扫描最近 history 窗口），支持引用条目（refEntryIds）与递归扫描。
 * 预设模块：支持 position（system_head / system_tail / developer / context / user_prefix / user_suffix / history / suffix）。
 */
object PromptEngine {

    data class Module(
        val type: String,          // system|character|worldbook|worldstate|memory|relationship|scene|knowledge|history|custom
        val title: String,
        val priority: Int,         // 越大越优先保留
        val content: String,
        val tokens: Int = 0,
        val truncated: Boolean = false,
        /** 命中可视化（T-HITVIS）：该模块内具体条目的命中明细。 */
        val details: List<String> = emptyList(),
    )

    /** 预设模块（来自 prompt_presets.modulesJson 的规范形态）。 */
    data class PresetModule(
        val id: String,
        val type: String = "custom",
        val position: String = "system_tail", // system_head|system_tail|developer|context|user_prefix|user_suffix|suffix
        val content: String = "",
        val priority: Int = 60,
        val enabled: Boolean = true,
        val overrideOf: String? = null,
    )

    data class BuildResult(
        val messages: List<ChatMessage>,
        val modules: List<Module>,
        val totalTokens: Int,
        val budgetTokens: Int,
        val truncations: List<String>,
    )

    data class Inputs(
        val systemBase: String,
        val character: CharacterEntity?,
        val characterFields: List<CharacterFieldEntity>,
        val worldEntries: List<WorldbookEntryEntity>,
        val worldStateLines: List<String>,
        val memories: List<MemoryEntity>,
        val relationships: List<RelationshipEntity>,
        val sceneText: String?,
        val knowledgeHits: List<String>,
        val history: List<ChatMessage>,
        val userInstruction: String? = null,
        val presetModules: List<PresetModule> = emptyList(),
        /** W0-04：预算外固定追加内容（如作者注释尾部 system）的 token 数——计入预算与返回 total。 */
        val fixedExtraTokens: Int = 0,
        /** AR-33：只给编排器估算临时资料占用，正文不参与此构建。 */
        val requestExtraTokens: Int = 0,
    )

    /**
     * 判断世界书条目的激活条件（activationConditionsJson）是否全部满足。
     * 支持的条件类型：
     *  - {"type":"always"}
     *  - {"type":"keyword","value":"王都"}
     *  - {"type":"regex","value":"..."}
     *  - {"type":"state","key":"季节","op":"equals|contains|exists","value":"冬"}
     *  - {"type":"minMessages","value":3}
     * 数组内所有条件为 AND；空数组/非法 JSON 视为无条件（true）。
     */
    fun conditionsMet(
        entry: WorldbookEntryEntity,
        text: String,
        states: List<WorldStateEntity>,
        historyCount: Int,
    ): Boolean {
        val raw = entry.activationConditionsJson.trim()
        if (raw.isEmpty() || raw == "[]" || raw == "{}") return true
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return true
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val type = c.optString("type", "")
            val ok = when (type) {
                "always" -> true
                "keyword" -> {
                    val v = c.optString("value")
                    v.isNotBlank() && text.contains(v, ignoreCase = true)
                }
                "regex" -> {
                    val v = c.optString("value")
                    v.isNotBlank() && runCatching { Regex(v).containsMatchIn(text) }.getOrDefault(false)
                }
                "state" -> {
                    val key = c.optString("key")
                    val op = c.optString("op", "equals")
                    val expected = c.optString("value")
                    val state = states.firstOrNull { it.stateKey == key }
                    when {
                        state == null -> op == "not_exists"
                        op == "exists" -> true
                        op == "equals" -> state.valueJson.trim('"') == expected || state.valueJson == expected
                        op == "contains" -> state.valueJson.contains(expected, ignoreCase = true)
                        op == "not_equals" -> state.valueJson.trim('"') != expected
                        op == "not_exists" -> false
                        else -> false
                    }
                }
                "minMessages" -> historyCount >= c.optInt("value", 0)
                else -> true
            }
            if (!ok) return false
        }
        return true
    }

    /**
     * 世界书激活：常驻 ∪ 关键词/正则/激活条件命中（扫描最近 history 窗口），
     * 支持 refEntryIdsJson 引用条目与 recursive 递归扫描（最多 2 层），按优先级与预算截取。
     */
    fun activateEntries(
        entries: List<WorldbookEntryEntity>,
        recentText: String,
        budgetTokens: Int,
        states: List<WorldStateEntity> = emptyList(),
        historyCount: Int = 0,
    ): List<WorldbookEntryEntity> {
        val active = LinkedHashMap<String, WorldbookEntryEntity>()
        val byId = entries.associateBy { it.id }

        fun matches(e: WorldbookEntryEntity, text: String): Boolean {
            if (!e.enabled || active.containsKey(e.id)) return false
            val kw = runCatching {
                JSONArray(e.keywordsJson).let { a -> (0 until a.length()).map { a.getString(it) } }
            }.getOrDefault(emptyList())
            val hit = e.alwaysActive ||
                kw.any { it.isNotBlank() && text.contains(it, ignoreCase = true) } ||
                e.regex?.let { runCatching { Regex(it).containsMatchIn(text) }.getOrDefault(false) } == true
            if (!hit) return false
            return conditionsMet(e, text, states, historyCount)
        }

        fun scan(text: String, depth: Int) {
            if (depth > 2) return
            entries.forEach { e ->
                if (matches(e, text)) {
                    active[e.id] = e
                    // 引用条目：按 id 激活（也需满足自身激活条件）
                    val refs = runCatching {
                        JSONArray(e.refEntryIdsJson).let { a -> (0 until a.length()).map { a.getString(it) } }
                    }.getOrDefault(emptyList())
                    refs.forEach { rid ->
                        val ref = byId[rid]
                        if (ref != null && ref.enabled && !active.containsKey(ref.id) &&
                            conditionsMet(ref, text, states, historyCount)
                        ) {
                            active[ref.id] = ref
                        }
                    }
                    if (e.recursive) scan(e.content, depth + 1)
                }
            }
        }
        scan(recentText, 0)
        // 优先级 + 预算（超出预算则跳过，不截断条目本体）
        val sorted = active.values.sortedByDescending { it.priority }
        var used = 0
        val out = mutableListOf<WorldbookEntryEntity>()
        for (e in sorted) {
            val t = TokenEstimator.estimate(e.content)
            val cap = e.tokenBudget ?: Int.MAX_VALUE
            val cost = t.coerceAtMost(cap)
            if (used + cost > budgetTokens) continue
            used += cost
            out += e
        }
        return out
    }

    fun build(inputs: Inputs, budgetTokens: Int): BuildResult {
        val modules = mutableListOf<Module>()
        fun add(type: String, title: String, priority: Int, content: String, details: List<String> = emptyList()) {
            if (content.isBlank()) return
            modules += Module(type, title, priority, content.trim(), TokenEstimator.estimate(content), details = details)
        }

        add("system", "基础设定", 100, inputs.systemBase)
        // 外部资料不应挤掉 Agent 基础指令。若连新 user 也放不下，调用方会按版本检查拒发。
        val protectedBase = modules.firstOrNull().takeIf { inputs.requestExtraTokens > 0 }

        inputs.character?.let { ch ->
            val sb = StringBuilder("你是「${ch.name}」。")
            inputs.characterFields.filter { it.inPrompt }.sortedBy { it.sortOrder }.forEach { f ->
                val raw = f.valueJson
                val value = when {
                    raw.startsWith("\"") -> raw.removeSurrounding("\"")
                    raw == "null" -> ""
                    raw.startsWith("{") || raw.startsWith("[") -> raw
                    else -> raw
                }
                if (value.isNotBlank() && value != "\"\"") sb.append("\n${f.label}：$value")
            }
            runCatching {
                val rules = JSONArray(ch.behaviorRulesJson)
                val lines = (0 until rules.length()).mapNotNull { i ->
                    val o = rules.optJSONObject(i) ?: return@mapNotNull null
                    if (o.optBoolean("enabled", true)) o.optString("text").ifBlank { null } else null
                }
                if (lines.isNotEmpty()) sb.append("\n行为规则：\n" + lines.joinToString("\n") { "· $it" })
            }
            ch.promptOverride?.let { if (it.isNotBlank()) sb.append("\n\n${it}") }
            add("character", "角色卡：${ch.name}", 90, sb.toString())
        }

        if (inputs.worldEntries.isNotEmpty()) {
            val sb = inputs.worldEntries.joinToString("\n\n") { "【${it.title.ifBlank { it.category }}】${it.content}" }
            // T-HITVIS：命中明细（哪条被注入、为何命中）
            val details = inputs.worldEntries.map { e ->
                "「${e.title.ifBlank { e.category.ifBlank { "条目" } }}」· P${e.priority}" +
                    (if (e.alwaysActive) " · 常驻" else "") +
                    (if (e.enabled) "" else " · 已停用?")
            }
            add("worldbook", "世界书（${inputs.worldEntries.size} 条）", 70, sb, details)
        }
        if (inputs.worldStateLines.isNotEmpty()) {
            add("worldstate", "世界状态", 60, inputs.worldStateLines.joinToString("\n"))
        }
        if (inputs.memories.isNotEmpty()) {
            val sb = inputs.memories
                .sortedWith(compareByDescending<MemoryEntity> { it.pinned }.thenByDescending { it.weight })
                .joinToString("\n") { "[${it.factClass}] ${it.content}" }
            val details = inputs.memories.map { "「${it.content.take(24)}」· ${it.factClass} · w=${it.weight}" + (if (it.pinned) " · 置顶" else "") }
            add("memory", "记忆（${inputs.memories.size} 条）", 50, sb, details)
        }
        if (inputs.relationships.isNotEmpty()) {
            val sb = inputs.relationships.joinToString("\n") { r ->
                "${r.fromId} → ${r.toId}：${r.relType} ${r.dimsJson}"
            }
            add("relationship", "角色关系", 40, sb)
        }
        inputs.sceneText?.let { add("scene", "当前场景", 45, it) }
        if (inputs.knowledgeHits.isNotEmpty()) {
            val details = inputs.knowledgeHits.mapIndexed { i, h -> "命中段落 #${i + 1} · ${h.length} 字" }
            add("knowledge", "知识库命中", 35, inputs.knowledgeHits.joinToString("\n---\n") { it.take(600) }, details)
        }
        inputs.userInstruction?.let { add("custom", "用户附加指令", 80, it) }

        // 预设模块（按 position 分流）：system 类进入 system；user_prefix/user_suffix 应用到最终用户消息
        val enabledPreset = inputs.presetModules.filter { it.enabled && it.content.isNotBlank() }
        val systemPreset = enabledPreset.filter { it.position in setOf("system_head", "system_tail", "developer", "context", "suffix") }
        systemPreset.forEach { pm ->
            val title = when (pm.position) {
                "system_head" -> "预设（头部）"
                "system_tail" -> "预设（尾部）"
                "developer" -> "预设（开发者）"
                "context" -> "预设（上下文）"
                else -> "预设"
            }
            add(pm.type.ifBlank { "custom" }, title + ":" + pm.id, pm.priority, pm.content)
        }
        val userPrefix = enabledPreset.filter { it.position == "user_prefix" }.joinToString("\n") { it.content }
        val userSuffix = enabledPreset.filter { it.position == "user_suffix" }.joinToString("\n") { it.content }
        // W0-04：prefix/suffix 仅当「最后一条历史为 user」才实际拼接——预算计数与实际使用严格一致
        val appendsEdge = inputs.history.lastOrNull()?.role == "user"
        val prefixTokens = if (appendsEdge) TokenEstimator.estimate(userPrefix) + TokenEstimator.estimate(userSuffix) else 0
        // W0-04：预算外固定追加（作者注释等尾部 system）计入预算
        val fixedExtra = inputs.fixedExtraTokens.coerceAtLeast(0) + inputs.requestExtraTokens.coerceAtLeast(0)

        val truncations = mutableListOf<String>()
        // 预算裁剪：系统模块 + 历史消息共享同一预算；先按优先级丢弃/截断模块，再裁剪最旧的历史。
        var history = inputs.history
        var total = modules.sumOf { it.tokens } + history.sumOf { TokenEstimator.estimate(it.content) } + prefixTokens + fixedExtra
        if (total > budgetTokens) {
            modules.sortedBy { it.priority }.forEach { m ->
                if (total <= budgetTokens || m === protectedBase) return@forEach
                val over = total - budgetTokens
                if (m.tokens <= over) {
                    total -= m.tokens
                    modules.remove(m)
                    truncations += "移除模块[${m.title}]（${m.tokens} tok）"
                } else {
                    val keepChars = (m.content.length * (1 - over.toFloat() / m.tokens)).toInt().coerceAtLeast(0)
                    val cut = m.content.take(keepChars)
                    total -= m.tokens - TokenEstimator.estimate(cut)
                    modules[modules.indexOf(m)] = m.copy(content = cut + "…", tokens = TokenEstimator.estimate(cut), truncated = true)
                    truncations += "截断模块[${m.title}]"
                }
            }
        }
        if (total > budgetTokens) {
            val moduleTokens = modules.sumOf { it.tokens }
            // W0-04：历史填充前先预留固定开销（prefix/suffix + 外部追加）
            val remaining = (budgetTokens - moduleTokens - prefixTokens - fixedExtra).coerceAtLeast(0)
            // T-LOCK：锁定（pinned）消息无条件保留，其余从新到旧填充剩余预算。
            val pinnedTokens = history.filter { it.pinned }.sumOf { TokenEstimator.estimate(it.content) }
            val keptIdx = mutableSetOf<Int>()
            var used = pinnedTokens
            for (i in history.indices.reversed()) {
                val m = history[i]
                if (m.pinned) continue
                val t = TokenEstimator.estimate(m.content)
                if (used + t > remaining) break
                keptIdx += i
                used += t
            }
            val dropped = history.indices.count { i -> history[i].pinned == false && i !in keptIdx }
            if (dropped > 0) truncations += "裁剪历史消息 $dropped 条"
            history = history.filterIndexed { i, m -> m.pinned || i in keptIdx }
            total = moduleTokens + used
        }

        val systemText = modules
            .filter { it.type != "history" }
            .sortedByDescending { it.priority }
            .joinToString("\n\n") { it.content }

        val messages = buildList {
            if (systemText.isNotBlank()) add(ChatMessage("system", systemText))
            history.forEachIndexed { idx, msg ->
                if (msg.role == "user" && idx == history.lastIndex) {
                    val prefix = userPrefix.takeIf { it.isNotBlank() }?.let { "$it\n" }.orEmpty()
                    val suffix = userSuffix.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                    add(msg.copy(content = prefix + msg.content + suffix))
                } else {
                    add(msg)
                }
            }
        }
        // W0-04：返回最终序列化消息的真实 total（prefix/suffix 拼接结果 + 固定追加）——Inspector/预算展示以此为准
        val actualTotal = messages.sumOf { TokenEstimator.estimate(it.content) } + fixedExtra
        return BuildResult(messages, modules.sortedByDescending { it.priority }, actualTotal, budgetTokens, truncations)
    }

    /**
     * 解析预设模块 JSON（兼容旧格式：仅有 id/content/enabled；新格式带 type/position/priority/override_of）。
     */
    fun parsePresetModules(modulesJson: String): List<PresetModule> {
        val arr = runCatching { JSONArray(modulesJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<PresetModule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += PresetModule(
                id = o.optString("id", "module_$i"),
                type = o.optString("type", "custom"),
                position = o.optString("position", "system_tail"),
                content = o.optString("content", ""),
                priority = o.optInt("priority", 60),
                enabled = o.optBoolean("enabled", true),
                overrideOf = o.optString("override_of", "").ifEmpty { null },
            )
        }
        return out
    }

    /**
     * 预设继承合并：沿 parentPresetId 链从根到子合并；同 id 或 override_of 指向前置模块 id 时后者覆盖前者，
     * 其余按 id 追加；返回启用的模块列表。
     */
    fun resolvePresetModules(
        presetId: String?,
        presets: List<ai.roleplay.data.db.entity.PromptPresetEntity>,
    ): List<PresetModule> {
        if (presetId == null) return emptyList()
        val byId = presets.associateBy { it.id }
        val chain = mutableListOf<ai.roleplay.data.db.entity.PromptPresetEntity>()
        val seen = mutableSetOf<String>()
        var cur = byId[presetId]
        while (cur != null && seen.add(cur.id)) {
            chain.add(0, cur)
            cur = cur.parentPresetId?.let { byId[it] }
        }
        val merged = LinkedHashMap<String, PresetModule>()
        val replacedIds = mutableSetOf<String>()
        chain.forEach { preset ->
            parsePresetModules(preset.modulesJson).forEach { pm ->
                // 覆盖：override_of 或同 id 替换
                if (pm.overrideOf != null && merged.containsKey(pm.overrideOf)) {
                    val old = merged.remove(pm.overrideOf)!!
                    merged[pm.id] = pm
                    replacedIds += old.id
                } else if (merged.containsKey(pm.id)) {
                    merged[pm.id] = pm
                } else {
                    merged[pm.id] = pm
                }
            }
        }
        return merged.values.filter { it.enabled && it.id !in replacedIds }
    }
}
