package ai.roleplay.ui.data

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import ai.roleplay.data.db.entity.*
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.components.CopyableInfoRow
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据备份 / 恢复（schemaVersion 3——AR-9 生命周期契约：v10/v13/v14 新表纳入）。
 *
 * 范围：消息系统 + 角色/世界/世界书/状态/记忆/关系/场景/事件/Agent/Prompt 预设/知识库/
 * Prompt 审计/生成统计 + 供应商与模型配置（**不含 API Key**，导入时保留本机已有密钥）
 * + **citations/bindings/agent_runs/run_steps/tool_runs**（AR-9：消息正文已持久化 [ref:…] 文本，
 * 登记与运行快照不备份则换机恢复后引用全失=诚实错误态误报）。
 * 导入在单一 Room 事务中完成，失败整体回滚。
 */
class DataViewModel(private val container: AppContainer) : ViewModel() {

    data class Counts(
        val conversations: Int, val messages: Int, val versions: Int,
        val characters: Int, val worlds: Int, val memories: Int,
        val agents: Int, val knowledge: Int, val stats: Int,
        val orphans: Int = 0, // 孤儿消息数（数据修复卡）
    )

    data class UiState(
        val busy: Boolean = false,
        val message: String? = null,
        val counts: Counts? = null,
        val importPreview: ImportPreview? = null,
    )

    /** 导入前预览：只读解析备份头部信息，供确认对话框展示（P0-5）。
     *  AR-9 修复（GPT-6.3 Astra⑤）：五表计数入预览（原仅在导入后汇总——用户确认前不可见）。 */
    data class ImportPreview(
        val uri: Uri,
        val exportedAt: Long,
        val schemaVersion: Int,
        val conversations: Int, val messages: Int, val versions: Int,
        val characters: Int, val worlds: Int, val memories: Int,
        val agents: Int, val knowledge: Int,
        val providers: Int, val modelConfigs: Int,
        val citations: Int = 0, val bindings: Int = 0,
        val agentRuns: Int = 0, val runSteps: Int = 0, val toolRuns: Int = 0,
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init { refreshCounts() }

    fun refreshCounts() {
        viewModelScope.launch {
            runCatching {
            withContext(Dispatchers.IO) {
                val m = container.database.messageDao()
                val counts = Counts(
                    // P2-13：大表计数改 COUNT(*)，不再全表载入。
                    conversations = m.conversationCount(),
                    messages = m.messageCount(),
                    versions = m.versionCount(),
                    characters = container.characterDao.all().size,
                    worlds = container.worldDao.allWorlds().size,
                    memories = container.memoryDao.all().size,
                    agents = container.agentDao.all().size,
                    knowledge = container.knowledgeDao.all().size,
                    stats = container.statsDao.all().size,
                    orphans = container.messageStore.findOrphanMessages().size,
                )
                _state.value = _state.value.copy(counts = counts)
            }
            }.onFailure { e -> android.util.Log.e("DataVM", "计数刷新失败", e) }
        }
    }

    /** 孤儿消息修复执行（确认框在 UI 层；修复后刷新计数）。 */
    fun repairOrphans(onDone: (ai.roleplay.domain.usecase.InsertDeleteUseCase.RepairReport) -> Unit) {
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) { container.insertDelete.repairOrphanMessages() }
            refreshCounts()
            onDone(report)
        }
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val root = buildBackupJson()
                    val out = container.context.contentResolver.openOutputStream(uri)
                        ?: error("无法打开导出目标")
                    out.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
                    root
                }
            }
            result.fold(
                onSuccess = { root ->
                    val name = uri.lastPathSegment ?: "备份文件"
                    _state.value = _state.value.copy(
                        busy = false,
                        message = "导出成功：$name（${root.optJSONArray("conversations")?.length() ?: 0} 会话 / " +
                            "${root.optJSONArray("messageVersions")?.length() ?: 0} 版本 / " +
                            "${root.optJSONArray("characters")?.length() ?: 0} 角色 / " +
                            "${root.optJSONArray("worlds")?.length() ?: 0} 世界）",
                    )
                },
                onFailure = { _state.value = _state.value.copy(busy = false, message = "导出失败：${it.message}") },
            )
        }
    }

    /** 选定备份文件后先解析预览（不写库），用户确认后才真正导入（P0-5）。 */
    fun previewImport(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = container.context.contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("无法读取所选文件")
                    val root = JSONObject(text)
                    require(root.optInt("schemaVersion", -1) >= 1) { "不是有效的 RoleplayAI 备份" }
                    require(root.has("conversations") && root.has("messages")) { "备份缺少会话/消息数据" }
                    fun n(key: String): Int = root.optJSONArray(key)?.length() ?: 0
                    ImportPreview(
                        uri = uri,
                        exportedAt = root.optLong("exportedAt", 0L),
                        schemaVersion = root.optInt("schemaVersion", -1),
                        conversations = n("conversations"), messages = n("messages"), versions = n("messageVersions"),
                        characters = n("characters"), worlds = n("worlds"), memories = n("memories"),
                        agents = n("agents"), knowledge = n("knowledgeFiles"),
                        providers = n("providers"), modelConfigs = n("modelConfigs"),
                        // AR-9 修复：五表计数入预览
                        citations = n("citations"), bindings = n("bindings"),
                        agentRuns = n("agentRuns"), runSteps = n("runSteps"), toolRuns = n("toolRuns"),
                    )
                }
            }
            result.fold(
                onSuccess = { _state.value = _state.value.copy(busy = false, importPreview = it) },
                onFailure = { _state.value = _state.value.copy(busy = false, message = "导入失败：${it.message}") },
            )
        }
    }

    fun confirmImport() {
        val preview = _state.value.importPreview ?: return
        _state.value = _state.value.copy(importPreview = null)
        importFrom(preview.uri)
    }

    fun cancelImport() { _state.value = _state.value.copy(importPreview = null) }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = container.context.contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("无法读取所选文件")
                    val root = JSONObject(text)
                    require(root.optInt("schemaVersion", -1) >= 1) { "不是有效的 RoleplayAI 备份" }
                    require(root.has("conversations") && root.has("messages")) { "备份缺少会话/消息数据" }
                    importRoot(root)
                }
            }
            result.fold(
                onSuccess = { summary ->
                    _state.value = _state.value.copy(busy = false, message = "导入成功：$summary")
                    refreshCounts()
                },
                onFailure = { _state.value = _state.value.copy(busy = false, message = "导入失败：${it.message}") },
            )
        }
    }

    // ---------- 导出 ----------

    private fun buildBackupJson(): JSONObject {
        val msgDao = container.database.messageDao()
        val root = JSONObject()
        root.put("schemaVersion", 3)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("app", "RoleplayAI")

        fun <T> arr(list: List<T>, map: (T) -> JSONObject): JSONArray =
            JSONArray().apply { list.forEach { put(map(it)) } }

        root.put("conversations", arr(msgDao.allConversations()) { e ->
            JSONObject().put("id", e.id).put("title", e.title).put("mode", e.mode)
                .put("activeBranchId", e.activeBranchId ?: JSONObject.NULL)
                .put("modelConfigId", e.modelConfigId ?: JSONObject.NULL)
                .put("reasoningLevel", e.reasoningLevel ?: JSONObject.NULL)
                .put("temperature", e.temperature ?: JSONObject.NULL)
                .put("titleAuto", e.titleAuto)
                .put("characterIdsJson", e.characterIdsJson)
                .put("orchestratorPolicy", e.orchestratorPolicy)
                .put("promptPresetId", e.promptPresetId ?: JSONObject.NULL)
                .put("archived", e.archived)
                .put("settingsJson", e.settingsJson)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("messages", arr(msgDao.allMessages()) { e ->
            JSONObject().put("id", e.id).put("conversationId", e.conversationId)
                .put("speakerId", e.speakerId ?: JSONObject.NULL)
                .put("speakerType", e.speakerType).put("createdAt", e.createdAt)
        })
        root.put("messageVersions", arr(msgDao.allVersions()) { e ->
            JSONObject().put("id", e.id).put("messageId", e.messageId)
                .put("content", e.content).put("contentType", e.contentType)
                .put("metadataJson", e.metadataJson).put("source", e.source)
                .put("parentVersionId", e.parentVersionId ?: JSONObject.NULL)
                .put("modelConfigId", e.modelConfigId ?: JSONObject.NULL)
                .put("paramsJson", e.paramsJson ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        root.put("branches", arr(msgDao.allBranches()) { e ->
            JSONObject().put("id", e.id).put("conversationId", e.conversationId)
                .put("name", e.name)
                .put("parentBranchId", e.parentBranchId ?: JSONObject.NULL)
                .put("forkMessageId", e.forkMessageId ?: JSONObject.NULL)
                .put("forkPosition", e.forkPosition ?: JSONObject.NULL)
                .put("isMain", e.isMain).put("createdAt", e.createdAt)
        })
        root.put("branchMessages", arr(msgDao.allBranchMessages()) { e ->
            JSONObject().put("branchId", e.branchId).put("position", e.position)
                .put("messageId", e.messageId).put("versionId", e.versionId)
                .put("deleted", e.deleted)
                .put("insertedAt", e.insertedAt ?: JSONObject.NULL)
        })

        // 供应商：不导出 apiKeyEnc，仅导出 hasKey 供参考
        root.put("providers", arr(container.providerDao.allProviders()) { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("baseUrl", e.baseUrl)
                .put("protocol", e.protocol).put("hasKey", e.apiKeyEnc != null)
                .put("defaultModel", e.defaultModel ?: JSONObject.NULL)
                .put("timeoutMs", e.timeoutMs).put("maxRetries", e.maxRetries)
                .put("concurrency", e.concurrency).put("headersJson", e.headersJson)
                .put("extraParamsJson", e.extraParamsJson).put("enabled", e.enabled)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("modelConfigs", arr(container.providerDao.allModelConfigs()) { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("providerId", e.providerId)
                .put("model", e.model).put("paramsJson", e.paramsJson)
                .put("capabilitiesJson", e.capabilitiesJson)
                .put("fallbackConfigId", e.fallbackConfigId ?: JSONObject.NULL)
                .put("sortOrder", e.sortOrder).put("createdAt", e.createdAt)
        })
        root.put("generationStats", arr(container.statsDao.all()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("messageId", e.messageId ?: JSONObject.NULL)
                .put("providerId", e.providerId).put("providerName", e.providerName)
                .put("vendor", e.vendor).put("model", e.model)
                .put("modelConfigId", e.modelConfigId ?: JSONObject.NULL)
                .put("reasoningLevel", e.reasoningLevel)
                .put("promptTokens", e.promptTokens ?: JSONObject.NULL)
                .put("completionTokens", e.completionTokens ?: JSONObject.NULL)
                .put("reasoningTokens", e.reasoningTokens ?: JSONObject.NULL)
                .put("totalTokens", e.totalTokens ?: JSONObject.NULL)
                .put("durationMs", e.durationMs)
                .put("firstTokenMs", e.firstTokenMs ?: JSONObject.NULL)
                .put("tokensPerSec", e.tokensPerSec ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
                .put("errorCategory", e.errorCategory ?: JSONObject.NULL)
                .put("errorMessage", e.errorMessage ?: JSONObject.NULL)
        })

        // 角色
        root.put("characters", arr(container.characterDao.all()) { e ->
            JSONObject().put("id", e.id).put("name", e.name)
                .put("avatarUri", e.avatarUri ?: JSONObject.NULL)
                .put("worldId", e.worldId ?: JSONObject.NULL)
                .put("modelConfigId", e.modelConfigId ?: JSONObject.NULL)
                .put("promptPresetId", e.promptPresetId ?: JSONObject.NULL)
                .put("promptOverride", e.promptOverride ?: JSONObject.NULL)
                .put("behaviorRulesJson", e.behaviorRulesJson)
                .put("visibilityJson", e.visibilityJson)
                .put("genParamsJson", e.genParamsJson)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("characterFields", arr(container.characterDao.allFields()) { e ->
            JSONObject().put("id", e.id).put("characterId", e.characterId)
                .put("fieldKey", e.fieldKey).put("label", e.label)
                .put("fieldType", e.fieldType).put("valueJson", e.valueJson)
                .put("sortOrder", e.sortOrder).put("inPrompt", e.inPrompt)
                .put("visibleToOthers", e.visibleToOthers).put("aiEditable", e.aiEditable)
        })
        // 世界
        root.put("worlds", arr(container.worldDao.allWorlds()) { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("summary", e.summary)
                .put("fieldsJson", e.fieldsJson).put("timeSystemJson", e.timeSystemJson)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("worldbookEntries", arr(container.worldDao.allEntriesAll()) { e ->
            JSONObject().put("id", e.id).put("worldId", e.worldId)
                .put("category", e.category).put("title", e.title).put("content", e.content)
                .put("keywordsJson", e.keywordsJson).put("regex", e.regex ?: JSONObject.NULL)
                .put("priority", e.priority).put("alwaysActive", e.alwaysActive)
                .put("activationConditionsJson", e.activationConditionsJson)
                .put("tokenBudget", e.tokenBudget ?: JSONObject.NULL)
                .put("weight", e.weight).put("enabled", e.enabled)
                .put("recursive", e.recursive).put("refEntryIdsJson", e.refEntryIdsJson)
                .put("sortOrder", e.sortOrder)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("worldStates", arr(container.worldDao.allStates()) { e ->
            JSONObject().put("id", e.id).put("worldId", e.worldId).put("scope", e.scope)
                .put("stateKey", e.stateKey).put("valueJson", e.valueJson)
                .put("valueType", e.valueType).put("source", e.source).put("updatedAt", e.updatedAt)
        })
        root.put("worldStateHistory", arr(container.worldDao.allStateHistory()) { e ->
            JSONObject().put("id", e.id).put("stateId", e.stateId)
                .put("oldJson", e.oldJson ?: JSONObject.NULL).put("newJson", e.newJson)
                .put("source", e.source)
                .put("sourceMessageId", e.sourceMessageId ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        // 记忆 / 关系
        root.put("memories", arr(container.memoryDao.all()) { e ->
            JSONObject().put("id", e.id).put("scope", e.scope)
                .put("ownerId", e.ownerId ?: JSONObject.NULL)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("worldId", e.worldId ?: JSONObject.NULL)
                .put("factClass", e.factClass).put("content", e.content)
                .put("weight", e.weight).put("pinned", e.pinned).put("source", e.source)
                .put("subject", e.subject ?: JSONObject.NULL)
                .put("predicate", e.predicate ?: JSONObject.NULL)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
                .put("expiresAt", e.expiresAt ?: JSONObject.NULL)
        })
        root.put("memoryEvents", arr(container.memoryDao.allEvents()) { e ->
            JSONObject().put("id", e.id).put("memoryId", e.memoryId)
                .put("action", e.action)
                .put("beforeJson", e.beforeJson ?: JSONObject.NULL)
                .put("afterJson", e.afterJson ?: JSONObject.NULL)
                .put("source", e.source).put("createdAt", e.createdAt)
        })
        root.put("relationships", arr(container.relationshipDao.allRelationships()) { e ->
            JSONObject().put("id", e.id)
                .put("worldId", e.worldId ?: JSONObject.NULL)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("fromId", e.fromId).put("toId", e.toId)
                .put("relType", e.relType).put("dimsJson", e.dimsJson)
                .put("stage", e.stage).put("updatedAt", e.updatedAt)
        })
        root.put("relationshipHistory", arr(container.relationshipDao.allHistory()) { e ->
            JSONObject().put("id", e.id).put("relationshipId", e.relationshipId)
                .put("dim", e.dim)
                .put("oldValue", e.oldValue ?: JSONObject.NULL)
                .put("newValue", e.newValue)
                .put("evidence", e.evidence ?: JSONObject.NULL)
                .put("sourceMessageId", e.sourceMessageId ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        // 场景 / 事件 / Agent / Preset / 知识库 / 审计
        root.put("scenes", arr(container.worldDao.allScenes()) { e ->
            JSONObject().put("id", e.id)
                .put("worldId", e.worldId ?: JSONObject.NULL)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("name", e.name).put("content", e.content)
                .put("timeRef", e.timeRef ?: JSONObject.NULL)
                .put("status", e.status)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("events", arr(container.worldDao.allEvents()) { e ->
            JSONObject().put("id", e.id)
                .put("worldId", e.worldId ?: JSONObject.NULL)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("title", e.title).put("content", e.content)
                .put("timeRef", e.timeRef ?: JSONObject.NULL)
                .put("status", e.status)
                .put("participantsJson", e.participantsJson)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("agents", arr(container.agentDao.all()) { e ->
            JSONObject().put("id", e.id).put("name", e.name)
                .put("characterId", e.characterId ?: JSONObject.NULL)
                .put("role", e.role).put("prompt", e.prompt)
                .put("modelConfigId", e.modelConfigId ?: JSONObject.NULL)
                .put("memoryScopeJson", e.memoryScopeJson)
                .put("visibilityJson", e.visibilityJson)
                .put("toolIdsJson", e.toolIdsJson)
                .put("behaviorRulesJson", e.behaviorRulesJson)
                .put("genParamsJson", e.genParamsJson)
                .put("schedulingJson", e.schedulingJson ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        root.put("promptPresets", arr(container.promptDao.allPresets()) { e ->
            JSONObject().put("id", e.id).put("name", e.name)
                .put("parentPresetId", e.parentPresetId ?: JSONObject.NULL)
                .put("version", e.version).put("modulesJson", e.modulesJson)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        root.put("knowledgeFiles", arr(container.knowledgeDao.all()) { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("content", e.content)
                .put("enabled", e.enabled).put("createdAt", e.createdAt)
        })
        // T-TOOLS：工具服务（不含 API Key，与 providers 同口径）
        root.put("toolServices", arr(container.toolDao.all()) { e ->
            JSONObject().put("id", e.id).put("kind", e.kind).put("name", e.name)
                .put("baseUrl", e.baseUrl).put("hasKey", e.apiKeyEnc != null)
                .put("authMode", e.authMode)
                .put("requestTemplateJson", e.requestTemplateJson)
                .put("responseParseJson", e.responseParseJson)
                .put("maxResults", e.maxResults).put("timeoutMs", e.timeoutMs)
                .put("enabled", e.enabled).put("sortOrder", e.sortOrder)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        })
        // 应用默认值
        container.toolDao.getDefaults()?.let { d ->
            root.put("appDefaults", JSONObject()
                .put("generationParamsJson", d.generationParamsJson)
                .put("defaultSearchServiceId", d.defaultSearchServiceId ?: JSONObject.NULL)
                .put("toolPolicyJson", d.toolPolicyJson))
        }
        root.put("promptBuilds", arr(container.promptDao.allBuilds()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("agentId", e.agentId ?: JSONObject.NULL)
                .put("builtAt", e.builtAt).put("totalTokens", e.totalTokens)
                .put("budgetTokens", e.budgetTokens).put("modulesJson", e.modulesJson)
                .put("truncationsJson", e.truncationsJson)
                .put("finalMessagesJson", e.finalMessagesJson)
        })
        // AR-9 生命周期契约：v10/v13/v14 新表全量导出（消息正文已持久化 [ref:…]，登记/运行快照不备份=换机恢复后引用全失）
        root.put("citations", arr(container.registryDao.allCitations()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("runId", e.runId ?: JSONObject.NULL).put("stepId", e.stepId ?: JSONObject.NULL) // AR-9 修复（GPT-6.3 Astra⑤）：可空关联 NULL 保留键（裸 put null=移除键→导入 getString 必取→整单回滚）
                .put("kind", e.kind).put("name", e.name)
                .put("uri", e.uri ?: JSONObject.NULL).put("mimeType", e.mimeType ?: JSONObject.NULL)
                .put("sizeBytes", e.sizeBytes ?: JSONObject.NULL)
                .put("metadataJson", e.metadataJson ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        root.put("bindings", arr(container.registryDao.allBindings()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("runId", e.runId ?: JSONObject.NULL).put("stepId", e.stepId ?: JSONObject.NULL) // AR-9 修复：同上
                .put("refName", e.refName).put("toolKind", e.toolKind)
                .put("payloadJson", e.payloadJson).put("createdAt", e.createdAt)
        })
        root.put("agentRuns", arr(container.agentRunDao.allRuns()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("agentId", e.agentId ?: JSONObject.NULL)
                .put("status", e.status).put("inputJson", e.inputJson)
                .put("resultJson", e.resultJson ?: JSONObject.NULL).put("error", e.error ?: JSONObject.NULL)
                .put("loopCount", e.loopCount).put("maxLoops", e.maxLoops)
                .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
                .put("finishedAt", e.finishedAt ?: JSONObject.NULL)
        })
        root.put("runSteps", arr(container.agentRunDao.allSteps()) { e ->
            JSONObject().put("id", e.id).put("runId", e.runId).put("kind", e.kind)
                .put("status", e.status).put("inputJson", e.inputJson)
                .put("outputJson", e.outputJson ?: JSONObject.NULL).put("error", e.error ?: JSONObject.NULL)
                .put("startedAt", e.startedAt ?: JSONObject.NULL).put("finishedAt", e.finishedAt ?: JSONObject.NULL)
                .put("createdAt", e.createdAt)
        })
        root.put("toolRuns", arr(container.toolDao.allRuns()) { e ->
            JSONObject().put("id", e.id)
                .put("conversationId", e.conversationId ?: JSONObject.NULL)
                .put("messageId", e.messageId ?: JSONObject.NULL)
                .put("serviceId", e.serviceId ?: JSONObject.NULL)
                .put("kind", e.kind).put("toolName", e.toolName)
                .put("argsJson", e.argsJson).put("status", e.status)
                .put("resultJson", e.resultJson ?: JSONObject.NULL).put("error", e.error ?: JSONObject.NULL)
                .put("durationMs", e.durationMs).put("createdAt", e.createdAt)
                .put("finishedAt", e.finishedAt ?: JSONObject.NULL)
                .put("runId", e.runId ?: JSONObject.NULL).put("stepId", e.stepId ?: JSONObject.NULL)
        })
        return root
    }

    // ---------- 导入 ----------

    private suspend fun importRoot(root: JSONObject): String {
        fun texts(key: String): List<JSONObject> = root.optJSONArray(key)?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }
        } ?: emptyList()
        fun s(o: JSONObject, k: String): String? = if (!o.has(k) || o.isNull(k)) null else o.optString(k)
        fun i(o: JSONObject, k: String): Int? = if (!o.has(k) || o.isNull(k)) null else o.optInt(k)
        fun l(o: JSONObject, k: String): Long? = if (!o.has(k) || o.isNull(k)) null else o.optLong(k)
        fun d(o: JSONObject, k: String): Double? = if (!o.has(k) || o.isNull(k)) null else o.optDouble(k)

        val counts = mutableListOf<String>()
        var providers = 0; var modelConfigs = 0; var characters = 0; var worlds = 0
        var memories = 0; var agents = 0; var knowledge = 0; var convs = 0; var msgs = 0; var vers = 0

        container.database.withTransaction {
            // 1) 供应商/模型配置（保留本机已有 API Key）
            texts("providers").forEach {
                val id = it.getString("id")
                val existing = container.providerDao.getProvider(id)
                container.providerDao.upsertProvider(ProviderEntity(
                    id = id, name = it.getString("name"), baseUrl = it.getString("baseUrl"),
                    protocol = it.optString("protocol", "openai_compat"),
                    apiKeyEnc = existing?.apiKeyEnc,
                    defaultModel = s(it, "defaultModel"),
                    timeoutMs = it.optLong("timeoutMs", 60000L),
                    maxRetries = it.optInt("maxRetries", 2),
                    concurrency = it.optInt("concurrency", 4),
                    headersJson = it.optString("headersJson", "{}"),
                    extraParamsJson = it.optString("extraParamsJson", "{}"),
                    enabled = it.optBoolean("enabled", true),
                    createdAt = it.optLong("createdAt", 0L),
                    updatedAt = it.optLong("updatedAt", 0L),
                ))
                providers++
            }
            texts("modelConfigs").forEach {
                container.providerDao.upsertModelConfig(ModelConfigEntity(
                    id = it.getString("id"), name = it.getString("name"),
                    providerId = it.getString("providerId"), model = it.getString("model"),
                    paramsJson = it.optString("paramsJson", "{}"),
                    capabilitiesJson = it.optString("capabilitiesJson", "{}"),
                    fallbackConfigId = s(it, "fallbackConfigId"),
                    sortOrder = it.optInt("sortOrder", 0),
                    createdAt = it.optLong("createdAt", 0L),
                ))
                modelConfigs++
            }
            // 2) 会话/消息/版本/分支/历史
            val convsParsed = texts("conversations").map {
                ConversationEntity(
                    it.getString("id"), it.getString("title"), it.getString("mode"),
                    s(it, "activeBranchId"), s(it, "modelConfigId"), s(it, "reasoningLevel"),
                    d(it, "temperature"), it.optBoolean("titleAuto", false),
                    it.optString("characterIdsJson", "[]"),
                    it.optString("orchestratorPolicy", "fixed"),
                    s(it, "promptPresetId"),
                    it.optBoolean("archived", false),
                    it.optString("settingsJson", "{}"),
                    it.optLong("createdAt", 0L), it.optLong("updatedAt", 0L),
                )
            }
            val msgsParsed = texts("messages").map {
                MessageEntity(
                    it.getString("id"), it.getString("conversationId"),
                    s(it, "speakerId"), it.getString("speakerType"),
                    it.optLong("createdAt", 0L),
                )
            }
            val versParsed = texts("messageVersions").map {
                MessageVersionEntity(
                    it.getString("id"), it.getString("messageId"), it.getString("content"),
                    it.optString("contentType", "text"), it.optString("metadataJson", "{}"),
                    it.getString("source"), s(it, "parentVersionId"), s(it, "modelConfigId"),
                    s(it, "paramsJson"), it.optLong("createdAt", 0L),
                )
            }
            val branchesParsed = texts("branches").map {
                BranchEntity(
                    it.getString("id"), it.getString("conversationId"), it.getString("name"),
                    s(it, "parentBranchId"), s(it, "forkMessageId"), i(it, "forkPosition"),
                    it.optBoolean("isMain", false), it.optLong("createdAt", 0L),
                )
            }
            val bmsParsed = texts("branchMessages").map {
                BranchMessageEntity(
                    it.getString("branchId"), it.getInt("position"), it.getString("messageId"),
                    it.getString("versionId"), it.optBoolean("deleted", false), l(it, "insertedAt"),
                )
            }
            val dao = container.database.messageDao()
            convsParsed.forEach { dao.upsertConversation(it) }
            msgsParsed.forEach { dao.upsertMessage(it) }
            versParsed.forEach { dao.upsertVersion(it) }
            branchesParsed.forEach { dao.upsertBranch(it) }
            bmsParsed.forEach { dao.insertBranchMessage(it) }
            convs = convsParsed.size; msgs = msgsParsed.size; vers = versParsed.size

            // 3) 角色
            val chParsed = texts("characters").map {
                CharacterEntity(
                    id = it.getString("id"), name = it.getString("name"),
                    avatarUri = s(it, "avatarUri"), worldId = s(it, "worldId"),
                    modelConfigId = s(it, "modelConfigId"), promptPresetId = s(it, "promptPresetId"),
                    promptOverride = s(it, "promptOverride"),
                    behaviorRulesJson = it.optString("behaviorRulesJson", "[]"),
                    visibilityJson = it.optString("visibilityJson", "{}"),
                    genParamsJson = it.optString("genParamsJson", "{}"),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                )
            }
            val fieldsParsed = texts("characterFields").map {
                CharacterFieldEntity(
                    id = it.getString("id"), characterId = it.getString("characterId"),
                    fieldKey = it.getString("fieldKey"), label = it.getString("label"),
                    fieldType = it.optString("fieldType", "text"),
                    valueJson = it.optString("valueJson", "\"\""),
                    sortOrder = it.optInt("sortOrder", 0),
                    inPrompt = it.optBoolean("inPrompt", true),
                    visibleToOthers = it.optBoolean("visibleToOthers", true),
                    aiEditable = it.optBoolean("aiEditable", false),
                )
            }
            chParsed.forEach { container.characterDao.upsert(it) }
            fieldsParsed.forEach { container.characterDao.upsertField(it) }
            characters = chParsed.size

            // 4) 世界/世界书/状态/历史
            val wParsed = texts("worlds").map {
                WorldEntity(
                    it.getString("id"), it.getString("name"), it.optString("summary", ""),
                    it.optString("fieldsJson", "{}"), it.optString("timeSystemJson", "{}"),
                    it.optLong("createdAt", 0L), it.optLong("updatedAt", 0L),
                )
            }
            val entriesParsed = texts("worldbookEntries").map {
                WorldbookEntryEntity(
                    id = it.getString("id"), worldId = it.getString("worldId"),
                    category = it.optString("category", ""), title = it.optString("title", ""),
                    content = it.getString("content"),
                    keywordsJson = it.optString("keywordsJson", "[]"),
                    regex = s(it, "regex"), priority = it.optInt("priority", 0),
                    alwaysActive = it.optBoolean("alwaysActive", false),
                    activationConditionsJson = it.optString("activationConditionsJson", "[]"),
                    tokenBudget = i(it, "tokenBudget"), weight = it.optDouble("weight", 1.0),
                    enabled = it.optBoolean("enabled", true),
                    recursive = it.optBoolean("recursive", false),
                    refEntryIdsJson = it.optString("refEntryIdsJson", "[]"),
                    sortOrder = it.optInt("sortOrder", 0),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                )
            }
            val statesParsed = texts("worldStates").map {
                WorldStateEntity(
                    id = it.getString("id"), worldId = it.getString("worldId"),
                    scope = it.optString("scope", "global"), stateKey = it.getString("stateKey"),
                    valueJson = it.getString("valueJson"),
                    valueType = it.optString("valueType", "string"),
                    source = it.optString("source", "manual"),
                    updatedAt = it.optLong("updatedAt", 0L),
                )
            }
            val stateHistParsed = texts("worldStateHistory").map {
                WorldStateHistoryEntity(
                    id = it.getString("id"), stateId = it.getString("stateId"),
                    oldJson = s(it, "oldJson"), newJson = it.getString("newJson"),
                    source = it.getString("source"), sourceMessageId = s(it, "sourceMessageId"),
                    createdAt = it.optLong("createdAt", 0L),
                )
            }
            wParsed.forEach { container.worldDao.upsertWorld(it) }
            entriesParsed.forEach { container.worldDao.upsertEntry(it) }
            statesParsed.forEach { container.worldDao.upsertState(it) }
            stateHistParsed.forEach { container.worldDao.insertStateHistory(it) }
            worlds = wParsed.size

            // 5) 记忆/事件
            val memParsed = texts("memories").map {
                MemoryEntity(
                    id = it.getString("id"), scope = it.getString("scope"),
                    ownerId = s(it, "ownerId"), conversationId = s(it, "conversationId"),
                    worldId = s(it, "worldId"),
                    factClass = it.optString("factClass", "confirmed"),
                    content = it.getString("content"), weight = it.optDouble("weight", 1.0),
                    pinned = it.optBoolean("pinned", false), source = it.getString("source"),
                    subject = s(it, "subject"), predicate = s(it, "predicate"),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                    expiresAt = l(it, "expiresAt"),
                )
            }
            val memEvParsed = texts("memoryEvents").map {
                MemoryEventEntity(
                    id = it.getString("id"), memoryId = it.getString("memoryId"),
                    action = it.getString("action"), beforeJson = s(it, "beforeJson"),
                    afterJson = s(it, "afterJson"), source = it.getString("source"),
                    createdAt = it.optLong("createdAt", 0L),
                )
            }
            memParsed.forEach { container.memoryDao.upsert(it) }
            memEvParsed.forEach { container.memoryDao.insertEvent(it) }
            memories = memParsed.size

            // 6) 关系/历史
            val relParsed = texts("relationships").map {
                RelationshipEntity(
                    id = it.getString("id"), worldId = s(it, "worldId"),
                    conversationId = s(it, "conversationId"),
                    fromId = it.getString("fromId"), toId = it.getString("toId"),
                    relType = it.optString("relType", "stranger"),
                    dimsJson = it.optString("dimsJson", "{}"),
                    stage = it.optString("stage", ""), updatedAt = it.optLong("updatedAt", 0L),
                )
            }
            val relHistParsed = texts("relationshipHistory").map {
                RelationshipHistoryEntity(
                    id = it.getString("id"), relationshipId = it.getString("relationshipId"),
                    dim = it.getString("dim"), oldValue = s(it, "oldValue"),
                    newValue = it.getString("newValue"), evidence = s(it, "evidence"),
                    sourceMessageId = s(it, "sourceMessageId"),
                    createdAt = it.optLong("createdAt", 0L),
                )
            }
            relParsed.forEach { container.relationshipDao.upsert(it) }
            relHistParsed.forEach { container.relationshipDao.insertHistory(it) }

            // 7) 场景/事件
            texts("scenes").forEach {
                container.worldDao.upsertScene(SceneEntity(
                    id = it.getString("id"), worldId = s(it, "worldId"),
                    conversationId = s(it, "conversationId"), name = it.getString("name"),
                    content = it.optString("content", ""), timeRef = s(it, "timeRef"),
                    status = it.optString("status", "active"),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                ))
            }
            texts("events").forEach {
                container.worldDao.upsertEvent(EventEntity(
                    id = it.getString("id"), worldId = s(it, "worldId"),
                    conversationId = s(it, "conversationId"), title = it.getString("title"),
                    content = it.optString("content", ""), timeRef = s(it, "timeRef"),
                    status = it.optString("status", "pending"),
                    participantsJson = it.optString("participantsJson", "[]"),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                ))
            }

            // 8) Agent / Preset / 知识库 / 审计 / 统计
            val agentsParsed = texts("agents").map {
                AgentEntity(
                    id = it.getString("id"), name = it.getString("name"),
                    characterId = s(it, "characterId"), role = it.getString("role"),
                    prompt = it.optString("prompt", ""), modelConfigId = s(it, "modelConfigId"),
                    memoryScopeJson = it.optString("memoryScopeJson", "{}"),
                    visibilityJson = it.optString("visibilityJson", "{}"),
                    toolIdsJson = it.optString("toolIdsJson", "[]"),
                    behaviorRulesJson = it.optString("behaviorRulesJson", "[]"),
                    genParamsJson = it.optString("genParamsJson", "{}"),
                    schedulingJson = s(it, "schedulingJson"),
                    createdAt = it.optLong("createdAt", 0L),
                )
            }
            agentsParsed.forEach { container.agentDao.upsert(it) }
            agents = agentsParsed.size

            texts("promptPresets").forEach {
                container.promptDao.upsertPreset(PromptPresetEntity(
                    id = it.getString("id"), name = it.getString("name"),
                    parentPresetId = s(it, "parentPresetId"), version = it.optInt("version", 1),
                    modulesJson = it.optString("modulesJson", "[]"),
                    createdAt = it.optLong("createdAt", 0L), updatedAt = it.optLong("updatedAt", 0L),
                ))
            }
            val knowledgeParsed = texts("knowledgeFiles").map {
                KnowledgeFileEntity(
                    id = it.getString("id"), name = it.getString("name"),
                    content = it.getString("content"), enabled = it.optBoolean("enabled", true),
                    createdAt = it.optLong("createdAt", 0L),
                )
            }
            knowledgeParsed.forEach { container.knowledgeDao.upsert(it) }
            knowledge = knowledgeParsed.size

            texts("promptBuilds").forEach {
                container.promptDao.insertBuild(PromptBuildEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    agentId = s(it, "agentId"), builtAt = it.optLong("builtAt", 0L),
                    totalTokens = it.optInt("totalTokens", 0), budgetTokens = it.optInt("budgetTokens", 0),
                    modulesJson = it.optString("modulesJson", "[]"),
                    truncationsJson = it.optString("truncationsJson", "[]"),
                    finalMessagesJson = it.optString("finalMessagesJson", "[]"),
                ))
            }
            // T-TOOLS：工具服务导入（保留本机已有 Key）
            texts("toolServices").forEach {
                val id = it.getString("id")
                val existing = container.toolDao.getService(id)
                container.toolDao.upsert(ToolServiceEntity(
                    id = id, kind = it.optString("kind", "search"), name = it.getString("name"),
                    baseUrl = it.optString("baseUrl"),
                    apiKeyEnc = existing?.apiKeyEnc,
                    authMode = it.optString("authMode", "header_bearer"),
                    requestTemplateJson = it.optString("requestTemplateJson", "{}"),
                    responseParseJson = it.optString("responseParseJson", "{}"),
                    maxResults = it.optInt("maxResults", 5),
                    timeoutMs = it.optLong("timeoutMs", 15000),
                    enabled = it.optBoolean("enabled", true),
                    sortOrder = it.optInt("sortOrder", 0),
                    createdAt = it.optLong("createdAt", 0),
                    updatedAt = it.optLong("updatedAt", 0),
                ))
            }
            root.optJSONObject("appDefaults")?.let { d ->
                container.toolDao.upsertDefaults(AppDefaultsEntity(
                    id = "default",
                    generationParamsJson = d.optString("generationParamsJson", "{}"),
                    defaultSearchServiceId = s(d, "defaultSearchServiceId"),
                    toolPolicyJson = d.optString("toolPolicyJson", "{}"),
                    updatedAt = System.currentTimeMillis(),
                ))
            }
            texts("generationStats").forEach {
                container.statsDao.insert(GenerationStatsEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    messageId = s(it, "messageId"), providerId = it.getString("providerId"),
                    providerName = it.getString("providerName"), vendor = it.getString("vendor"),
                    model = it.getString("model"), modelConfigId = s(it, "modelConfigId"),
                    reasoningLevel = it.optString("reasoningLevel", "default"),
                    promptTokens = i(it, "promptTokens"), completionTokens = i(it, "completionTokens"),
                    reasoningTokens = i(it, "reasoningTokens"), totalTokens = i(it, "totalTokens"),
                    durationMs = it.optLong("durationMs", 0L), firstTokenMs = l(it, "firstTokenMs"),
                    tokensPerSec = d(it, "tokensPerSec"), createdAt = it.optLong("createdAt", 0L),
                    errorCategory = s(it, "errorCategory"), errorMessage = s(it, "errorMessage"),
                ))
            }
            // AR-9 生命周期契约：新表导入（REPLACE upsert 与导出表一致；无 FK 顺序依赖）
            texts("citations").forEach {
                container.registryDao.upsertCitation(CitationEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    runId = s(it, "runId"), stepId = s(it, "stepId"), // AR-9 修复：空安全（导出侧已 NULL 保留键）
                    kind = it.optString("kind", "url"), name = it.getString("name"),
                    uri = s(it, "uri"), mimeType = s(it, "mimeType"),
                    sizeBytes = l(it, "sizeBytes"), metadataJson = s(it, "metadataJson"),
                    createdAt = it.optLong("createdAt", 0L),
                ))
            }
            texts("bindings").forEach {
                container.registryDao.upsertBinding(BindingEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    runId = s(it, "runId"), stepId = s(it, "stepId"), // AR-9 修复：同上
                    refName = it.getString("refName"), toolKind = it.optString("toolKind", "tool"),
                    payloadJson = it.optString("payloadJson", "[]"),
                    createdAt = it.optLong("createdAt", 0L),
                ))
            }
            texts("agentRuns").forEach {
                container.agentRunDao.upsert(AgentRunEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    agentId = s(it, "agentId"), status = it.optString("status", "pending"),
                    inputJson = it.optString("inputJson", "{}"), resultJson = s(it, "resultJson"),
                    error = s(it, "error"), loopCount = it.optInt("loopCount", 0),
                    maxLoops = it.optInt("maxLoops", 8), createdAt = it.optLong("createdAt", 0L),
                    updatedAt = it.optLong("updatedAt", 0L), finishedAt = l(it, "finishedAt"),
                ))
            }
            texts("runSteps").forEach {
                container.agentRunDao.upsertStep(RunStepEntity(
                    id = it.getString("id"), runId = it.getString("runId"),
                    kind = it.optString("kind", "custom"), status = it.optString("status", "pending"),
                    inputJson = it.optString("inputJson", "{}"), outputJson = s(it, "outputJson"),
                    error = s(it, "error"), startedAt = l(it, "startedAt"),
                    finishedAt = l(it, "finishedAt"), createdAt = it.optLong("createdAt", 0L),
                ))
            }
            texts("toolRuns").forEach {
                container.toolDao.upsert(ToolRunEntity(
                    id = it.getString("id"), conversationId = s(it, "conversationId"),
                    messageId = s(it, "messageId"), serviceId = s(it, "serviceId"),
                    kind = it.optString("kind", "search"), toolName = it.optString("toolName", ""),
                    argsJson = it.optString("argsJson", "{}"), status = it.optString("status", "pending"),
                    resultJson = s(it, "resultJson"), error = s(it, "error"),
                    durationMs = it.optLong("durationMs", 0L), createdAt = it.optLong("createdAt", 0L),
                    finishedAt = l(it, "finishedAt"), runId = s(it, "runId"), stepId = s(it, "stepId"),
                ))
            }
        }
        counts += "$convs 会话 / $msgs 消息 / $vers 版本"
        if (characters > 0) counts += "$characters 角色"
        if (worlds > 0) counts += "$worlds 世界"
        if (memories > 0) counts += "$memories 记忆"
        if (agents > 0) counts += "$agents 智能体"
        if (knowledge > 0) counts += "$knowledge 知识库"
        if (providers > 0) counts += "$providers 供应商（密钥保留本机原有）"
        val toolCount = root.optJSONArray("toolServices")?.length() ?: 0
        if (toolCount > 0) counts += "$toolCount 工具服务（密钥保留本机原有）"
        // AR-9：新表计数（生命周期契约）
        val regCount = (root.optJSONArray("citations")?.length() ?: 0) + (root.optJSONArray("bindings")?.length() ?: 0)
        if (regCount > 0) counts += "$regCount 引用/绑定登记"
        val runCount = (root.optJSONArray("agentRuns")?.length() ?: 0) + (root.optJSONArray("runSteps")?.length() ?: 0) + (root.optJSONArray("toolRuns")?.length() ?: 0)
        if (runCount > 0) counts += "$runCount 运行/步骤/工具记录"
        if (modelConfigs > 0) counts += "$modelConfigs 模型配置"
        return counts.joinToString(" / ")
    }
}

class DataViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = DataViewModel(container) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataManageScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: DataViewModel = viewModel(factory = DataViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    ai.roleplay.ui.components.RefreshOnResume { vm.refreshCounts() }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { vm.exportTo(it) } }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.previewImport(it) } }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("数据管理") },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { inner ->
        Column(
            // P2-13：可滚动，小屏不再裁切底部内容。
            Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            if (state.busy) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(RSpacing.x2))
                    Text("处理中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // W0-05b：提示词审计正文保留策略（隐私）
            var diagFull by remember { mutableStateOf(container.appSettings.diagKeepFullPrompts) }
            Card(
                shape = RoundedCornerShape(RRadii.card),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    Modifier.padding(horizontal = RSpacing.x4, vertical = RSpacing.x2),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("诊断完整正文", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "开启后提示词审计保存完整请求正文（隐私敏感）；默认关闭只存摘要元数据",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = diagFull, onCheckedChange = { diagFull = it; container.appSettings.diagKeepFullPrompts = it })
                }
            }
            // 孤儿消息修复（W0-09 后续：历史 CASCADE 缺陷遗留数据；根因已修，此处修复存量）
            val orphanCount = state.counts?.orphans ?: 0
            var showRepairConfirm by remember { mutableStateOf(false) }
            var repairReport by remember { mutableStateOf<ai.roleplay.domain.usecase.InsertDeleteUseCase.RepairReport?>(null) }
            Card(
                shape = RoundedCornerShape(RRadii.card),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    Modifier.padding(horizontal = RSpacing.x4, vertical = RSpacing.x2),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("孤儿消息修复", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (orphanCount > 0) "检测到 $orphanCount 条孤儿消息（有内容但未挂接任何分支——历史缺陷遗留数据，已修复）"
                            else "无孤儿消息，数据结构健康",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (orphanCount > 0) {
                        Button(onClick = { showRepairConfirm = true }) { Text("修复") }
                    }
                }
            }
            if (showRepairConfirm) {
                AlertDialog(
                    onDismissRequest = { showRepairConfirm = false },
                    title = { Text("修复孤儿消息？", style = MaterialTheme.typography.titleSmall) },
                    text = {
                        Text("将把 $orphanCount 条孤儿消息按生成时间顺序接回各自会话的当前分支末尾。\n\n修复可逆：如需撤销，在聊天中删除被修复的消息即可（软删，可恢复）。", style = MaterialTheme.typography.bodyMedium)
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showRepairConfirm = false
                            vm.repairOrphans { r -> repairReport = r }
                        }) { Text("修复") }
                    },
                    dismissButton = { TextButton(onClick = { showRepairConfirm = false }) { Text("取消") } },
                )
            }
            repairReport?.let { r ->
                AlertDialog(
                    onDismissRequest = { repairReport = null },
                    title = { Text("修复完成", style = MaterialTheme.typography.titleSmall) },
                    text = { Text("已接回 ${r.fixed} 条消息（跳过 ${r.skipped} 条）。请到对应会话末尾查看。", style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = { TextButton(onClick = { repairReport = null }) { Text("好") } },
                )
            }
            state.counts?.let { c ->
                // 批次3阶段1：L3 强调卡（强调色浅底，突出「当前数据」）。
                Card(
                    shape = RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(Modifier.padding(RSpacing.x4)) {
                        Text("当前数据", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${c.conversations} 个会话 · ${c.messages} 条消息 · ${c.versions} 个版本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${c.characters} 角色 · ${c.worlds} 世界 · ${c.memories} 记忆 · ${c.agents} 智能体 · ${c.knowledge} 知识库 · ${c.stats} 条统计",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    exportLauncher.launch("roleplayai-backup-$stamp.json")
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Text("  导出完整备份 JSON")
            }
            OutlinedButton(
                onClick = { importPicker.launch(arrayOf("application/json")) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Upload, contentDescription = null)
                Text("  从 JSON 恢复（合并写入，同 id 覆盖）")
            }
            Text(
                "备份包含：会话、消息、全部版本、分支、角色、世界书、记忆、关系、Agent、Prompt 预设、知识库、统计与供应商/模型配置。不包含 API Key；导入时保留本机已有密钥。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.message?.let { msg ->
                Card(
                    shape = RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    CopyableInfoRow(msg, Modifier.padding(RSpacing.x4))
                }
            }
            Spacer(Modifier.height(RSpacing.listEnd))
        }
    }

    // P0-5：导入确认框——展示备份时间与条数，明确覆盖合并语义。
    state.importPreview?.let { p ->
        val exportedAtText = if (p.exportedAt > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(p.exportedAt))
        } else "未知"
        AlertDialog(
            onDismissRequest = { vm.cancelImport() },
            title = { Text("确认导入备份？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    Text(
                        "备份导出时间：$exportedAtText（schema v${p.schemaVersion}）",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "包含：${p.conversations} 会话 / ${p.messages} 消息 / ${p.versions} 版本 · " +
                            "${p.characters} 角色 / ${p.worlds} 世界 / ${p.memories} 记忆 · " +
                            "${p.agents} 智能体 / ${p.knowledge} 知识库 · " +
                            "${p.providers} 供应商 / ${p.modelConfigs} 模型配置",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // AR-9 修复：五表计数预览可见
                    val regPreview = p.citations + p.bindings
                    val runPreview = p.agentRuns + p.runSteps + p.toolRuns
                    if (regPreview > 0 || runPreview > 0) {
                        Text(
                            buildString {
                                if (regPreview > 0) append("引用/绑定登记 $regPreview 条")
                                if (runPreview > 0) { if (regPreview > 0) append(" · "); append("运行/步骤/工具记录 $runPreview 条") }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "导入为合并写入：同 id 的数据将被备份覆盖，本机独有数据保留；API Key 不覆盖（保留本机已存密钥）。此操作不可撤销。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmImport() }) { Text("导入", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { vm.cancelImport() }) { Text("取消") } },
        )
    }
}
