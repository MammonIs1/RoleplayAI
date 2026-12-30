package ai.roleplay.ui.chat

import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.Popup
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.roundToInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.core.model.vendorOf
import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.entity.GenerationStatsEntity
import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.data.provider.ReasoningSpecs
import ai.roleplay.di.AppContainer
import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.tools.SearchExecutor
import ai.roleplay.domain.tools.startToolRun
import ai.roleplay.domain.tools.SearchOutcome
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import ai.roleplay.domain.repo.BranchMessageRow
import ai.roleplay.ui.theme.RColors
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width

/** A1-P1-1：会话内搜索命中（VM→UI）。 */
data class SearchHit(val messageId: String, val position: Int, val isUser: Boolean, val snippet: String)

data class ChatUiMessage(
    val id: String, val content: String, val isUser: Boolean,
    val speakerType: SpeakerType, val speakerName: String? = null,
    val partial: Boolean = false, val reasoning: String? = null,
    val statsLine: String? = null, val messageId: String = "",
    val position: Int = 0, val versionId: String = "",
    val versionCount: Int = 1, val time: Long = 0,
    val speakerId: String? = null,
    val locked: Boolean = false, // T-LOCK
)
data class ModelOption(val id: String, val title: String, val providerName: String, val spec: ReasoningSpecs.Spec, val configuredLevel: String? = null)

/** 表单批 · 提交值→结构化摘要（回填输入框供用户审阅——纯函数可测；不自动发送）。 */
internal fun formatFormSummary(values: Map<String, Any?>): String {
    if (values.isEmpty()) return "【表单提交】（无字段值）"
    val sb = StringBuilder("【表单提交】")
    values.forEach { (k, v) ->
        sb.append('\n').append("- ").append(k).append(": ").append(
            when (v) {
                null -> "（空）"
                is Boolean -> if (v) "已勾选" else "未勾选"
                is List<*> -> if (v.isEmpty()) "（空列表）" else v.joinToString(", ") { formatFormInline(it) }
                is Map<*, *> -> v.entries.joinToString(", ") { "${it.key}=${it.value}" }
                else -> v.toString()
            }
        )
    }
    return sb.toString()
}

private fun formatFormInline(v: Any?): String = when (v) {
    null -> "（空）"
    is Boolean -> if (v) "是" else "否"
    else -> v.toString()
}

class ChatViewModel(private val container: AppContainer, private val conversationId: String) : ViewModel() {

    private val messageScopes = MessageScopeCache()
    internal fun messageScopeFor(msg: ChatUiMessage, regenerating: Boolean) =
        messageScopes.scopeFor(msg, regenerating)

    // AR-21：删除/撤销会改变引用关系，旧查询结果不可用于清理新的状态。
    private var deletionEpoch = 0L
    private val changingMessageIds = mutableSetOf<String>()
    private fun pruneMessageScopes() {
        val epoch = ++deletionEpoch
        val candidates = messageScopes.messageIds() - changingMessageIds
        if (candidates.isEmpty()) return
        viewModelScope.launch {
            val live = try {
                withContext(Dispatchers.IO) {
                    val dao = container.database.messageDao()
                    candidates.chunked(900).flatMap { dao.referencedMessageIds(conversationId, it) }.toSet()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("ChatVM", "跳过本次交互缓存清理：${e.javaClass.simpleName}")
                return@launch // 查询失败不能当成消息不存在
            }
            if (epoch == deletionEpoch) {
                messageScopes.discardDetached(candidates, live, _lastDeleted.value?.second)
            }
        }
    }

    // AR-2 残余（Astra 02 报告 §② 裁决）：CitationUiState 三态重设计——Loading/Found/Missing/Failed 区分。
    // 原缺口（如实登记）：①加载中 lookup=null→渲染「引用不存在」=假缺失；②查询失败被 runCatching 吞=不可见；
    // ③刷新仅 text 非空轮触发；④分页旧页 ref 不补齐。
    // mutableStateOf 快照状态：组合期读=订阅，IO 整表快照交换写→自动重组（v2 已纠正 StateFlow.value 非快照读）。
    // 上限 CITATION_CACHE_LIMIT=2000（边界如实登记）+ 分页补齐（loadOlderFloorStep 经 CitationRefs.extract 定点补拉）。
    private var citationUiState by mutableStateOf<ai.roleplay.ui.components.rendering.CitationUiState>(
        ai.roleplay.ui.components.rendering.CitationUiState.NotLoaded
    )
        private set
    private suspend fun refreshCitationCache() {
        try {
            val list = withContext(Dispatchers.IO) {
                container.registryDao.citationsOfConversation(conversationId, CITATION_CACHE_LIMIT)
            }
            citationUiState = ai.roleplay.ui.components.rendering.CitationUiState.Loaded(list.associateBy { it.id })
        } catch (ce: CancellationException) {
            throw ce // 取消显式传播（不当查询失败）
        } catch (e: Exception) {
            // 诚实失败态（不再吞没——渲染侧 Failed 分支用户可见）
            citationUiState = ai.roleplay.ui.components.rendering.CitationUiState.LoadFailed(e.message ?: e.javaClass.simpleName)
        }
    }
    /** 分页/首页补齐：内容 ref="…"/[ref:…] 不在缓存 → 定点补拉合并。
     *  GPT-6.3 Astra 03③：①会话限定补拉（与预载口径一致）②补拉失败 per-id Failed（不误报 Missing）
     *  ③查询成功但无登记=诚实 Missing（编造 ref）。 */
    private suspend fun loadMissingCitationRefs(contents: List<String>) {
        val current = citationUiState as? ai.roleplay.ui.components.rendering.CitationUiState.Loaded ?: return
        val missing = ai.roleplay.ui.components.rendering.CitationRefs.extract(contents).filter { it !in current.citations }
        if (missing.isEmpty()) return
        try {
            val fetched = withContext(Dispatchers.IO) { container.registryDao.citationsByIds(missing, conversationId) }
            if (fetched.isNotEmpty()) {
                citationUiState = current.copy(citations = current.citations + fetched.associateBy { it.id })
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            // 补拉失败 → per-id Failed（不阻塞主流程、不误报缺失——Astra 裁决）
            citationUiState = current.copy(failedIds = current.failedIds + missing)
        }
    }
    /** 组合期纯读查询（AR-2：无主线程 DB 访问；快照状态读=Compose 订阅；三态结果）。 */
    fun citationLookup(id: String): ai.roleplay.ui.components.rendering.CitationOutcome =
        ai.roleplay.ui.components.rendering.resolveCitation(citationUiState, id)

    // 表单批：提交回路——form submit → 结构化摘要 → 回填输入框 → 用户明确发送（不自动发送，Astra 裁决）。
    // seq 包装：连续提交相同值时 StateFlow 同值 confla 不发射 → 序号单调递增保证每次提交都触发回填桥。
    private val _formDraftInsert = MutableStateFlow<Pair<Long, String>?>(null)
    val formDraftInsert = _formDraftInsert.asStateFlow()
    private var formInsertSeq = 0L
    fun consumeFormInsert() { _formDraftInsert.value = null } // 应用一次即清（防重组重复回填）
    fun submitFormValues(values: Map<String, Any?>) {
        formInsertSeq++
        _formDraftInsert.value = formInsertSeq to formatFormSummary(values)
    }

    // AR-27b：会话级 Agent 绑定（specs/07 §3.2，settingsJson.agentId 零迁移）——null=未绑定（普通生成）。
    private val _agentBinding = MutableStateFlow<String?>(null)
    val agentBinding = _agentBinding.asStateFlow()
    private val _allAgents = MutableStateFlow<List<ai.roleplay.data.db.entity.AgentEntity>>(emptyList())
    val allAgents = _allAgents.asStateFlow()
    private val turns = ChatTurnGate()
    private val _savingAgent = MutableStateFlow(false)
    val savingAgent = _savingAgent.asStateFlow()
    private var bindingRevision = 0L

    fun setAgentBinding(agentId: String?) {
        turns.tryLaunch(viewModelScope,
            onFailure = { _loadError.value = "未能更新智能体绑定，请重新选择" },
            onFinish = { bindingRevision++; _savingAgent.value = false },
        ) {
            _savingAgent.value = true
            bindingRevision++
            container.database.withTransaction {
                container.messageStore.setConversationAgentId(conversationId, agentId)
                val saved = checkNotNull(container.messageStore.getConversation(conversationId))
                check(boundAgentId(saved.settingsJson) == agentId)
            }
            _agentBinding.value = agentId
        }
    }
    private val _messages = MutableStateFlow<List<ChatUiMessage>>(emptyList())
    val messages = _messages.asStateFlow()
    private val _title = MutableStateFlow("会话"); val title = _title.asStateFlow()
    private val _streamingContent = MutableStateFlow<String?>(null); val streamingContent = _streamingContent.asStateFlow()
    private val _streamingReasoning = MutableStateFlow<String?>(null); val streamingReasoning = _streamingReasoning.asStateFlow()
    // A1-P1-3：推理耗时（A-4：计量移入 StreamSupervisor；此处仅 UI 桥接 Flow）
    private val _reasoningDurationMs = MutableStateFlow<Long?>(null)
    val reasoningDurationMs = _reasoningDurationMs.asStateFlow()
    private val _isGenerating = MutableStateFlow(false); val isGenerating = _isGenerating.asStateFlow()
    private val _error = MutableStateFlow<String?>(null); val error = _error.asStateFlow()
    var canRetryGeneration by mutableStateOf(true)
        private set
    private val _modelOptions = MutableStateFlow<List<ModelOption>>(emptyList()); val modelOptions = _modelOptions.asStateFlow()
    private val _currentModelId = MutableStateFlow<String?>(null); val currentModelId = _currentModelId.asStateFlow()
    private val _convLocked = MutableStateFlow(false); val convLocked = _convLocked.asStateFlow() // P1-6：会话锁定（只读保护）
    private val _recentCharacters = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val recentCharacters = _recentCharacters.asStateFlow() // A1-P1-5：最近角色（≤3，空态 chips）
    private val _reasoningLevel = MutableStateFlow<String?>(null); val reasoningLevel = _reasoningLevel.asStateFlow()
    private val _temperature = MutableStateFlow<Double?>(null); val temperature = _temperature.asStateFlow()
    private val _lastStatsLine = MutableStateFlow<String?>(null); val lastStatsLine = _lastStatsLine.asStateFlow()
    private val _contextStatsLine = MutableStateFlow<String?>(null); val contextStatsLine = _contextStatsLine.asStateFlow()
    private val _characterNames = MutableStateFlow<Map<String, String>>(emptyMap()); val characterNames = _characterNames.asStateFlow()
    private val _mode = MutableStateFlow(ConversationMode.CHAT); val mode = _mode.asStateFlow()
    private val _characterIds = MutableStateFlow<List<String>>(emptyList()); val characterIds = _characterIds.asStateFlow()
    private val _runningAgents = MutableStateFlow(false); val runningAgents = _runningAgents.asStateFlow()
    private val _branches = MutableStateFlow<List<BranchUi>>(emptyList()); val branches = _branches.asStateFlow()
    private val _lastDeleted = MutableStateFlow<Pair<String, String>?>(null); val lastDeleted = _lastDeleted.asStateFlow()
    private val _contextRows = MutableStateFlow<List<ContextRow>?>(null); val contextRows = _contextRows.asStateFlow()
    private val _inspector = MutableStateFlow<InspectorUi?>(null); val inspector = _inspector.asStateFlow()
    private val _loading = MutableStateFlow(true); val loading = _loading.asStateFlow()
    private val _loadError = MutableStateFlow<String?>(null); val loadError = _loadError.asStateFlow()
    fun clearLoadError() { _loadError.value = null }
    private val _speakingAgent = MutableStateFlow<String?>(null); val speakingAgent = _speakingAgent.asStateFlow()
    private val _toolStatus = MutableStateFlow<String?>(null); val toolStatus = _toolStatus.asStateFlow() // W2 ④：工具轮状态（进度条载体）
    // AR-33：搜索只属于下一条新消息，清除和事务回执均按对象身份核对。
    private val searchSlot = SearchSlot()
    internal val searchContext = searchSlot.pending
    private val _searchServices = MutableStateFlow<List<ToolServiceEntity>>(emptyList()); val searchServices = _searchServices.asStateFlow()
    internal fun stageSearch(text: String) = searchSlot.stage(text)
    internal fun clearSearch(expected: PendingSearch) = searchSlot.clear(expected)
    // 批次1：流式气泡说话人身份（消除「智能体」→角色名跳变）。
    private val _streamingSpeaker = MutableStateFlow<String?>(null); val streamingSpeaker = _streamingSpeaker.asStateFlow()
    private val _streamingSpeakerId = MutableStateFlow<String?>(null); val streamingSpeakerId = _streamingSpeakerId.asStateFlow()
    private val _characterAvatars = MutableStateFlow<Map<String, String>>(emptyMap()); val characterAvatars = _characterAvatars.asStateFlow()
    // 就地重新生成：原消息气泡显示「正在重新生成中……」+流式（不再另起气泡）
    private val _regeneratingId = MutableStateFlow<String?>(null)
    val regeneratingId = _regeneratingId.asStateFlow()
    // T-PERF：流式 100ms 节流（长回复避免每 token 全量重解析/重组）
    // A-4 第二步：缓冲/节流/TTFT/推理计时移入 StreamSupervisor（纯可测，W2 按轮复用）；VM 只驱动节奏与状态桥接
    private val streamSup = ai.roleplay.domain.generation.StreamSupervisor(
        onFlush = { c, r ->
            _streamingContent.value = c
            _streamingReasoning.value = r
        },
    )
    private var streamFlushJob: kotlinx.coroutines.Job? = null
    private fun startStreamFlush() {
        streamFlushJob?.cancel()
        streamFlushJob = viewModelScope.launch {
            while (isActive) {
                kotlinx.coroutines.delay(100)
                streamSup.tick()
                _reasoningDurationMs.value = streamSup.reasoningDurationMs // A-4：耗时桥接（tick 节奏同步）
            }
        }
    }
    private fun stopStreamFlush() {
        streamFlushJob?.cancel(); streamFlushJob = null
        val (c, r) = streamSup.drain()
        _streamingContent.value = c
        _streamingReasoning.value = r
    }
    // T-PERF：历史分页状态
    private var historyFloor = 0
    private val _hasOlder = MutableStateFlow(false); val hasOlder = _hasOlder.asStateFlow()

    data class BranchUi(val id: String, val name: String, val isMain: Boolean, val active: Boolean)
    data class ContextRow(val position: Int, val role: String, val tokens: Int, val preview: String)
    data class VersionUi(val id: String, val label: String, val content: String, val current: Boolean, val time: Long = 0)
    data class ModuleUi(val title: String, val tokens: Int, val truncated: Boolean, val details: List<String> = emptyList())
    data class InspectorUi(val builtAt: Long, val totalTokens: Int, val budget: Int, val modules: List<ModuleUi>, val truncations: List<String>, val finalMessages: List<Pair<String, String>>)

    init { refresh() }

    fun refresh() { viewModelScope.launch {
        val readRevision = bindingRevision
        _loadError.value = null
        runCatching {
        withContext(Dispatchers.IO) {
            val conv = container.messageStore.getConversation(conversationId)
            _title.value = conv?.title?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: "未命名会话"
            _currentModelId.value = conv?.modelConfigId
            _reasoningLevel.value = conv?.reasoningLevel
            _temperature.value = conv?.temperature
            _mode.value = conv?.mode ?: ConversationMode.CHAT
            _convLocked.value = container.messageStore.getConversationFlag(conversationId, "locked") // P1-6
            _recentCharacters.value = container.characterDao.all().sortedByDescending { it.updatedAt }.take(3).map { it.id to it.name } // A1-P1-5
            _characterIds.value = runCatching { val a = JSONArray(conv?.characterIdsJson ?: "[]"); (0 until a.length()).map { a.getString(it) } }.getOrDefault(emptyList())
            // 批次1：供应商名一次建映射，替代逐配置 getProvider（N+1 修复）。
            val provNames = container.providerDao.allProviders().associate { it.id to it.name }
            _modelOptions.value = container.providerDao.allModelConfigs().map { cfg ->
                val provName = provNames[cfg.providerId] ?: "?"
                val spec = ReasoningSpecs.fromCapabilities(cfg.capabilitiesJson, cfg.model)
                val cl = runCatching { JSONObject(cfg.capabilitiesJson).optString("reasoning_level", "").ifEmpty { null } }.getOrNull()
                ModelOption(cfg.id, "${ai.roleplay.core.model.ModelVendor.displayTitle(cfg.name.takeIf { it != cfg.model }, cfg.model)} · $provName", provName, spec, cl)
            }
            val branchId = conv?.activeBranchId ?: return@withContext
            _characterNames.value = container.characterDao.all().associate { it.id to it.name }
            _searchServices.value = container.toolDao.byKind("search").filter { it.enabled }
            _characterAvatars.value = container.characterDao.all().filter { !it.avatarUri.isNullOrBlank() }.associate { it.id to it.avatarUri!! }
            val savedAgent = boundAgentId(conv.settingsJson)
            val agentsAll = container.agentDao.all()
            withContext(Dispatchers.Main.immediate) {
                // 旧 refresh 即使在本次选择完成后才返回，也不能覆盖新的绑定标识。
                _allAgents.value = agentsAll
                if (!_savingAgent.value && readRevision == bindingRevision) _agentBinding.value = savedAgent
            }
            // AR-27c：Agent 名称并入说话人名映射（Agent 发言显示名称；与角色名同表查询）
            _characterNames.value = _characterNames.value + agentsAll.associate { it.id to it.name }
            // 批次1：单 JOIN 查询替代逐消息 3 查询 + 版本计数（N+1 修复）。孤儿行保留占位不丢弃。
            // T-PERF：只加载最近一页（UI 渲染窗口）；更早历史点「加载更早」按需载入（模型上下文不受影响）。
            refreshCitationCache() // AR-2+加固：先于 _messages 发布预载（首次组合即读全量；refresh() 每 agent 轮后调用→活登记即见）
            val maxPos = container.messageStore.maxPosition(branchId)
            historyFloor = (maxPos - HISTORY_PAGE).coerceAtLeast(0)
            _hasOlder.value = historyFloor > 0
            _messages.value = container.messageStore.branchMessagesWithContent(branchId, historyFloor).map { row ->
                val speakerType = row.speakerType?.let { runCatching { SpeakerType.valueOf(it) }.getOrNull() } ?: SpeakerType.USER
                val meta = row.metadataJson?.let { mj -> runCatching { JSONObject(mj) }.getOrNull() }
                val reasoning = meta?.optString("reasoning", "")?.ifEmpty { null }
                val statsLine = meta?.optJSONObject("stats")?.let { s -> "${s.optLong("durationMs") / 1000.0}s · ${s.optInt("completionTokens", -1).takeIf { i -> i >= 0 } ?: "?"} tok" }
                ChatUiMessage("${row.messageId}@${row.position}:${row.versionId}", row.content ?: "（原内容缺失）", speakerType == SpeakerType.USER, speakerType,
                    row.speakerId?.let { _characterNames.value[it] }, meta?.optBoolean("partial", false) ?: false, reasoning, statsLine,
                    row.messageId, row.position, row.versionId, row.versionCount, row.createdAt ?: 0, speakerId = row.speakerId, locked = row.locked)
            }
            loadStatsLine()
            // AR-2 修复（GPT-6.3 Astra③）：首次可见页也补齐（不只旧页）——消息内容 ref 定点补拉
            loadMissingCitationRefs(_messages.value.map { it.content })
            val active = conv?.activeBranchId
            _branches.value = container.messageStore.branchesOf(conversationId).map { b -> BranchUi(b.id, b.name.ifBlank { if (b.isMain) "主线" else "分支" }, b.isMain, b.id == active) }
        }
        }.onFailure { e -> android.util.Log.e("ChatVM", "刷新失败", e); _loadError.value = "加载失败：${e.message}" }
        _loading.value = false
    }}

    /** T-PERF：加载更早一页历史（prepend 到列表头部）。 */
    fun loadOlderHistory() { viewModelScope.launch { withContext(Dispatchers.IO) { loadOlderFloorStep() } } }

    /** A1-P1-1：载入一页旧历史（手动加载与搜索命中 reveal 共用）；须在 IO 上下文调用。 */
    private suspend fun loadOlderFloorStep() {
        val conv = container.messageStore.getConversation(conversationId) ?: return
        val branchId = conv.activeBranchId ?: return
        val newFloor = (historyFloor - HISTORY_PAGE).coerceAtLeast(0)
        val older = container.messageStore.branchMessagesWithContent(branchId, newFloor)
            .filter { it.position <= historyFloor }
            .map { row -> mapRow(row) }
        historyFloor = newFloor
        _hasOlder.value = historyFloor > 0
        _messages.value = older + _messages.value
        // AR-2 残余：分页补齐——旧页内容 [ref:…] 不在缓存的定点补拉（Astra：loadOlderHistory 未补齐）
        loadMissingCitationRefs(older.map { it.content })
    }

    private fun mapRow(row: ai.roleplay.domain.repo.BranchMessageFullRow): ChatUiMessage {
        val speakerType = row.speakerType?.let { runCatching { SpeakerType.valueOf(it) }.getOrNull() } ?: SpeakerType.USER
        val meta = row.metadataJson?.let { mj -> runCatching { JSONObject(mj) }.getOrNull() }
        val reasoning = meta?.optString("reasoning", "")?.ifEmpty { null }
        val statsLine = meta?.optJSONObject("stats")?.let { s -> "${s.optLong("durationMs") / 1000.0}s · ${s.optInt("completionTokens", -1).takeIf { i -> i >= 0 } ?: "?"} tok" }
        return ChatUiMessage("${row.messageId}@${row.position}:${row.versionId}", row.content ?: "（原内容缺失）", speakerType == SpeakerType.USER, speakerType,
            _characterNames.value[row.speakerId], meta?.optBoolean("partial", false) ?: false, reasoning, statsLine,
            row.messageId, row.position, row.versionId, row.versionCount, row.createdAt ?: 0, speakerId = row.speakerId, locked = row.locked)
    }

    private fun loadStatsLine() {
        val rows = container.statsDao.forConversation(conversationId)
        // 视觉审查修复：stats 后缀去掉重复的「思考:」（档位已在状态行单独显示，避免截断噪音）
        _lastStatsLine.value = rows.firstOrNull()?.let { "${it.durationMs / 1000.0}s · ${it.totalTokens ?: it.completionTokens ?: "?"} tok" }
        val tokens = rows.sumOf { it.totalTokens?.toLong() ?: 0L }
        _contextStatsLine.value = if (rows.isEmpty()) null else "本会话 ${rows.size} 轮 · $tokens tok"
    }

    private fun launchGeneration(block: suspend CoroutineScope.() -> Unit): Boolean = turns.tryLaunch(
        viewModelScope,
        onFailure = {
            // 写入失败时重试“生成”会向模型发送上一条消息，而不是尚未入库的草稿。
            canRetryGeneration = it !is LocalSendFailure
            _error.value = it.message ?: it.javaClass.simpleName
        },
        onFinish = {
            streamFlushJob?.cancel(); streamFlushJob = null
            _regeneratingId.value = null
            _streamingContent.value = null; _streamingReasoning.value = null
            _streamingSpeaker.value = null; _streamingSpeakerId.value = null
            _isGenerating.value = false
            refresh()
        },
    ) {
        _isGenerating.value = true
        _error.value = null
        canRetryGeneration = true
        block()
    }

    private fun captureGeneration(): GenerationContext {
        val ctx = GenerationContext.capture(container.messageStore, conversationId) ?: error("会话不存在")
        checkNotNull(ctx.branchId) { "会话没有可用分支" }
        return ctx
    }

    fun sendUserMessage(text: String, onStored: () -> Unit) {
        if (text.isBlank()) return
        launchGeneration {
            // 停止生成不撤销已点击的用户发送。仅本地入库和回执不可中断；拒绝/失败均保留草稿。
            val sent = searchSlot.acceptNew(onStored) { pending ->
                container.database.withTransaction {
                    val ctx = captureGeneration()
                    storeNewMessage(ctx, pending) {
                        container.insertDelete.appendMessage(conversationId, text, SpeakerType.USER, branchId = ctx.branchId).second
                    }
                }
            }
            refresh()
            autoGenerate(sent.ctx, titleText = text, search = sent.search)
        }
    }

    /** 自动标题：仅当标题仍为「新对话」且未自动生成过；用户重命名后永不更新。 */
    private fun maybeAutoTitle(firstText: String, ctx: GenerationContext) {
        viewModelScope.launch {
            val conv = ctx.conversation
            if (conv.title != "新对话" || conv.titleAuto) return@launch
            // P2-24：会话未配模型时跳过自动标题，不再静默用兜底模型发请求。
            val configId = conv.modelConfigId ?: return@launch
            runCatching {
                val resolved = withContext(Dispatchers.IO) { container.providerRouter.resolve(configId) } ?: return@launch
                val provider = container.providerRouter.newProvider(resolved)
                val out = withContext(Dispatchers.IO) {
                    provider.generate(
                        ChatRequest(
                            listOf(
                                ChatMessage(
                                    "user",
                                    "为下面的对话起一个不超过12个字的中文标题，只输出标题本身，不要引号和标点结尾：\n用户：${firstText.take(200)}",
                                ),
                            ),
                            modelConfigId = resolved.model,
                            params = mapOf("max_tokens" to 32L, "temperature" to 0.3),
                        ),
                    )
                }
                val title = out.trim()
                    .trim('「', '」', '“', '”', '《', '》', '。', '！', '？')
                    .lineSequence().firstOrNull { it.isNotBlank() }?.take(24)
                if (!title.isNullOrBlank()) {
                    withContext(Dispatchers.IO) { container.messageStore.setAutoTitle(conversationId, title) }
                    refresh()
                }
            }
        }
    }

    private suspend fun CoroutineScope.autoGenerate(ctx: GenerationContext, titleText: String? = null, search: TurnSearch? = null) {
        val conv = ctx.conversation
        val genBranchId = ctx.branchId
        val route = withContext(Dispatchers.IO) { routeGeneration(ctx, container.agentDao::get) }
        if (search != null) route.searchIssue(ctx)?.let {
            _error.value = "搜索资料未发送。$it"
            return
        }
        if (titleText != null && route.allowsTitle(ctx)) maybeAutoTitle(titleText, ctx)
        when (route) {
            GenerationRoute.Group -> return runAgentRound(conv)
            is GenerationRoute.Bound -> return runSingleAgentRound(conv, route.agent, ctx, search)
            GenerationRoute.Plain -> Unit
        }
        val primaryConfigId = ctx.modelConfigId
        if (primaryConfigId == null) { _error.value = "未配置模型：点右上角芯片选择模型后再发送"; return }
        val targets = withContext(Dispatchers.IO) {
            // 即使 maxHops=1，resolveChain 也会跳过停用配置而选到备用模型。
            if (search == null) container.providerRouter.resolveChain(primaryConfigId, maxHops = 4)
            else listOfNotNull(container.providerRouter.resolve(primaryConfigId)?.let {
                ai.roleplay.data.provider.ProviderRouter.Target(primaryConfigId, it)
            })
        }
        if (targets.isEmpty()) { _error.value = "模型配置不可用（供应商已停用或密钥缺失）"; return }

        _streamingContent.value = ""; _streamingReasoning.value = ""; streamSup.start(); _reasoningDurationMs.value = null // A1-P1-3+A-4
        try {
            var history = withContext(Dispatchers.IO) { container.contextBuilder.buildRequestMessages(conversationId, branchId = genBranchId) } // W0-01 读侧：冻结分支快照（读写统一）
            if (conv.mode == ConversationMode.ROLEPLAY || conv.mode == ConversationMode.CUSTOM) {
                val characterId = runCatching {
                    JSONArray(conv.characterIdsJson).let { a -> if (a.length() > 0) a.getString(0) else null }
                }.getOrNull()
                // 复查 P3：冷启动竞态兜底——_characterNames 未加载时直接查 DAO。
                _streamingSpeaker.value = withContext(Dispatchers.IO) {
                    characterId?.let { _characterNames.value[it] ?: container.characterDao.get(it)?.name }
                }
                _streamingSpeakerId.value = characterId
                val built = withContext(Dispatchers.IO) {
                    val b = container.roleplayPromptBuilder.buildFor(
                        conversationId, characterId, history, presetId = conv.promptPresetId,
                        requestExtraTokens = search?.tokens ?: 0,
                    )
                    container.roleplayPromptBuilder.recordBuild(conversationId, null, b, keepFullBody = container.appSettings.diagKeepFullPrompts)
                    b
                }
                history = built.messages
            }
            val messages = TurnMessages(history, search)
            // 诊断日志：记录本次实际发给模型的上下文（排查「编辑后上下文未更新」）。
            runCatching {
                Log.i("CtxDebug", "gen conv=$conversationId branch=${conv.activeBranchId} mode=${conv.mode} histSize=${messages.request.size}")
                messages.request.forEachIndexed { i, m ->
                    // E-05 修复（源码复核）：只记元数据（角色/字数），不落对话正文（隐私）
                    Log.i("CtxDebug", "  [$i] ${m.role}: ${m.content.length} chars")
                }
            }
            var lastError: Exception? = null
            var cancelled = false
            var lastLevel: String? = null
            var lastSpec: ReasoningSpecs.Spec? = null
            for (target in targets) {
                val configId = target.configId
                val resolved = target.resolved
                val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(configId) }
                val spec = ReasoningSpecs.fromCapabilities(cfg?.capabilitiesJson ?: "{}", resolved.model)
                lastSpec = spec
                val level = conv.reasoningLevel ?: runCatching {
                    JSONObject(cfg?.capabilitiesJson ?: "{}").optString("reasoning_level", "").ifEmpty { null }
                }.getOrNull()
                lastLevel = level
                // T-CONFARCH D1：统一参数解析
                val charGenParams: Map<String, Any?> =
                    if (conv.mode == ConversationMode.ROLEPLAY || conv.mode == ConversationMode.CUSTOM) {
                        val characterId = runCatching {
                            JSONArray(conv.characterIdsJson).let { a -> if (a.length() > 0) a.getString(0) else null }
                        }.getOrNull()
                        characterId?.let { withContext(Dispatchers.IO) { container.characterDao.get(it) } }
                            ?.let { ai.roleplay.domain.settings.ParamResolver.fromJson(it.genParamsJson) } ?: emptyMap()
                    } else emptyMap()
                val params = ai.roleplay.domain.settings.ParamResolver.assemble(
                    ai.roleplay.domain.settings.ParamResolver.Inputs(
                        modelParams = resolved.params,
                        reasoningParam = spec.param,
                        reasoningLevel = level,
                        conversationOverrides = ai.roleplay.domain.settings.ParamResolver.conversationTemperature(conv.temperature),
                        characterGenParams = charGenParams,
                    )
                )
                _streamingContent.value = ""; _streamingReasoning.value = ""; streamSup.start(); _reasoningDurationMs.value = null // A1-P1-3+A-4
                val provider = container.providerRouter.newProvider(resolved); turns.cancelCall = provider::cancel
                startStreamFlush() // T-PERF
                val t0 = System.nanoTime() // A-4：firstDelta/TTFT 移入 StreamSupervisor
                // P0-8 流式增量持久化：每 800ms 把部分内容落库（首次创建 partial 消息，之后原地更新版本）。
                // 停止/出错/返回（VM 被清）时已生成内容不丢；返回场景用 NonCancellable 兜底保存。
                var draftMid: String? = null; var draftVid: String? = null
                var persisted = false
                var lastFlushAt = 0L
                suspend fun flushPartial() {
                    val c = _streamingContent.value.orEmpty(); val r = _streamingReasoning.value.orEmpty()
                    if (c.isEmpty() && r.isEmpty()) return
                    lastFlushAt = System.currentTimeMillis()
                    val meta = JSONObject().apply {
                        if (r.isNotEmpty()) put("reasoning", r)
                        put("partial", true)
                    }.toString()
                    withContext(Dispatchers.IO) {
                        val mid = draftMid
                        if (mid == null) {
                            val ids = container.insertDelete.appendMessage(conversationId, c, SpeakerType.AGENT, source = VersionSource.AI_GENERATION, metadataJson = meta, branchId = genBranchId, modelConfigId = resolved.model)
                            draftMid = ids.first; draftVid = ids.second
                        } else {
                            container.messageStore.updateVersionContent(draftVid!!, c, meta)
                        }
                    }
                }
                val flushJob = launch { while (isActive) { delay(800); flushPartial() } }
                try {
                    val result = withContext(Dispatchers.IO) { provider.stream(ChatRequest(messages.request, modelConfigId = resolved.model, params = params)) { c, r ->
                        streamSup.accept(c, r) // T-PERF：100ms 节流刷新（A-4：机制入 StreamSupervisor）
                    }}
                    flushJob.cancelAndJoin()
                    stopStreamFlush() // T-PERF：最终刷新
                    val content = result.content.ifEmpty { _streamingContent.value.orEmpty() }
                    val reasoning = result.reasoning.ifEmpty { _streamingReasoning.value.orEmpty() }
                    // A1-P1-3：仅推理完成（无正文）兜底定格耗时（A-4：计时入 StreamSupervisor）
                    if (reasoning.isNotEmpty() && _reasoningDurationMs.value == null) {
                        streamSup.sealReasoning()
                        _reasoningDurationMs.value = streamSup.reasoningDurationMs
                    }
                    if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                        val durationMs = (System.nanoTime() - t0) / 1_000_000
                        val ttft = streamSup.ttftMs // A-4
                        val completionTokens: Int = result.usage?.completionTokens ?: TokenEstimator.estimate(content + reasoning)
                        val promptTokens: Int? = result.usage?.promptTokens
                            ?: TokenEstimator.estimate(messages.request.joinToString("\n") { it.content })
                        val tps = if (durationMs > 0) completionTokens / (durationMs / 1000.0) else null
                        val meta = JSONObject().apply {
                            if (reasoning.isNotEmpty()) put("reasoning", reasoning)
                            put("stats", JSONObject().apply {
                                put("durationMs", durationMs); ttft?.let { put("ttftMs", it) }
                                put("completionTokens", completionTokens)
                                result.usage?.reasoningTokens?.let { put("reasoningTokens", it) }
                                put("tokensFromApi", result.usage != null); tps?.let { put("tokensPerSec", it) }
                            })
                        }.toString()
                        val ids = withContext(Dispatchers.IO) {
                            val mid = draftMid
                            val saved = if (mid != null) {
                                container.messageStore.updateVersionContent(draftVid!!, content, meta)
                                mid to draftVid!!
                            } else {
                                container.insertDelete.appendMessage(conversationId, content, SpeakerType.AGENT, source = VersionSource.AI_GENERATION, metadataJson = meta, branchId = genBranchId, modelConfigId = resolved.model)
                            }
                            // 即使 IO 返回主线程时才收到停止，也不能再追加/覆写一条 partial。
                            persisted = true
                            saved
                        }
                        withContext(Dispatchers.IO) {
                            container.statsDao.insert(GenerationStatsEntity(
                                id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = ids.first,
                                providerId = resolved.providerId,
                                providerName = container.providerDao.getProvider(resolved.providerId)?.name ?: resolved.providerId,
                                vendor = vendorOf(resolved.model), model = resolved.model, modelConfigId = configId,
                                reasoningLevel = level ?: if (spec.mode == "always") "always" else "default",
                                promptTokens = promptTokens, completionTokens = completionTokens,
                                reasoningTokens = result.usage?.reasoningTokens, totalTokens = result.usage?.totalTokens,
                                durationMs = durationMs, firstTokenMs = ttft, tokensPerSec = tps,
                                createdAt = System.currentTimeMillis(),
                            ))
                        }
                        // 批次2：记忆候选接线（PostTurnUpdater 死代码激活；设置开关控制；后台执行不阻塞 UI）
                        val postCharId = runCatching {
                            JSONArray(conv.characterIdsJson).let { a -> if (a.length() > 0) a.getString(0) else null }
                        }.getOrNull()
                        viewModelScope.launch(Dispatchers.IO) {
                            runCatching {
                                val upd = container.postTurnUpdater
                                if (upd.shouldRun()) {
                                    val charRow = postCharId?.let { container.characterDao.get(it) }
                                    // E-01 修复（源码复核）：分析输入必须含本轮最终回复——旧版只传生成前 history，记忆提取漏掉最新一轮内容
                                    val r = upd.run(
                                        conversationId = conversationId,
                                        history = messages.afterReply(content),
                                        characterId = postCharId,
                                        worldId = charRow?.worldId,
                                        modelConfigId = primaryConfigId,
                                    )
                                    if (r.ran && r.error == null) {
                                        android.util.Log.i("MemoryAuto", "post-turn: mem=${r.memory != null} rel=${r.relationshipsUpdated} state=${r.statesUpdated}")
                                    }
                                    r.error?.let { android.util.Log.w("MemoryAuto", it) }
                                }
                            }
                        }
                    }
                    if (content.isEmpty() && reasoning.isEmpty() && draftMid == null) {
                        // 空回兜底（RikkaHub 式「防空回」）：模型零内容时不再静默吞掉，可见可重试。
                        lastError = IllegalStateException("模型未返回内容（协议事件名不匹配或被内容过滤拦截）")
                    } else {
                        lastError = null
                    }
                    break
                } catch (e: Exception) {
                    if (persisted) throw e
                    val stopped = !isActive || e is CancellationException ||
                        (e.message?.contains("Canceled") == true) ||
                        (e.javaClass.simpleName == "SocketException" && e.message?.contains("Socket closed") == true)
                    val pcSnap = streamSup.snapshot(); val pc = pcSnap.first.ifEmpty { _streamingContent.value.orEmpty() }; val pr = pcSnap.second.ifEmpty { _streamingReasoning.value.orEmpty() }
                    val hasPartial = pc.isNotEmpty() || pr.isNotEmpty()
                    // P0-8：先停掉周期 flush，再持久化部分内容（停止与出错都保存）。
                    // 返回键清 VM 时 coroutine 被取消，用 NonCancellable 保证保存能执行完。
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { flushJob.cancelAndJoin() }
                        if (hasPartial) {
                            val meta = JSONObject().apply {
                                if (pr.isNotEmpty()) put("reasoning", pr)
                                put("partial", true)
                            }.toString()
                            val mid = draftMid
                            if (mid != null) container.messageStore.updateVersionContent(draftVid!!, pc, meta)
                            else container.insertDelete.appendMessage(conversationId, pc, SpeakerType.AGENT, source = VersionSource.AI_GENERATION, metadataJson = meta, branchId = genBranchId, modelConfigId = resolved.model)
                        }
                    }
                    if (stopped) { cancelled = true; break }
                    if (hasPartial) { lastError = e; break }
                    lastError = e
                    // 无部分内容的失败：继续尝试后备链（resolveChain 的下一个目标）。
                }
            }
            val e = lastError
            if (!cancelled && e != null) {
                val primary = targets.first()
                val category = ai.roleplay.core.error.ErrorClassifier.classify(e.message, e.javaClass.simpleName)
                withContext(Dispatchers.IO) {
                    container.statsDao.insert(GenerationStatsEntity(
                        id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = null,
                        providerId = primary.resolved.providerId,
                        providerName = container.providerDao.getProvider(primary.resolved.providerId)?.name ?: primary.resolved.providerId,
                        vendor = vendorOf(primary.resolved.model), model = primary.resolved.model, modelConfigId = primaryConfigId,
                        reasoningLevel = lastLevel ?: "default",
                        promptTokens = null, completionTokens = null, reasoningTokens = null,
                        totalTokens = null, durationMs = 0L, firstTokenMs = null, tokensPerSec = null,
                        createdAt = System.currentTimeMillis(),
                        errorCategory = category, errorMessage = (e.message ?: e.javaClass.simpleName).take(200),
                    ))
                }
                _error.value = e.message ?: e.javaClass.simpleName
            }
        } catch (e: Exception) {
            val stopped = !isActive || e is CancellationException || (e.message?.contains("Canceled") == true)
            if (!stopped) _error.value = e.message ?: e.javaClass.simpleName
        }
    }

    fun stopGeneration() = turns.stop()

    // W0-08 残留修复：VM 清除（离开页面/会话销毁）→ 显式取消在途 HTTP 调用。
    // 阻塞式 SSE 流无法被协程取消打断——无桥接时持续耗配额直至模型完成。
    override fun onCleared() {
        runCatching { stopGeneration() }
        super.onCleared()
    }
    fun clearError() { _error.value = null }

    /** A1-P0-4：草稿按会话保留（AppContainer 级缓存，跨导航/切会话）。 */
    fun getDraft(): String = container.draftCache[conversationId] ?: ""
    fun saveDraft(text: String) {
        if (text.isEmpty()) container.draftCache.remove(conversationId)
        else container.draftCache[conversationId] = text
    }

    /** A1-P1-5：空态 chips 绑角色（不直发）——会话为空且角色有开场白时，补开场白为首条 AI 消息（复刻创建时路径语义）。 */
    fun bindCharacter(characterId: String) { viewModelScope.launch {
        withContext(Dispatchers.IO) {
            val conv = container.messageStore.getConversation(conversationId) ?: return@withContext
            val bid = conv.activeBranchId ?: return@withContext
            container.messageStore.setCharacterIds(conversationId, listOf(characterId))
            if (container.messageStore.branchMessages(bid).isEmpty()) {
                val ch = container.characterDao.get(characterId)
                val greet = ch?.greeting?.trim().orEmpty()
                if (greet.isNotEmpty()) {
                    container.insertDelete.insertAgentMessage(conversationId, 1, greet, speakerId = ch?.id)
                }
            }
        }
        refresh()
    } }

    // ---- A1-P1-1 会话内搜索（DB 级全分支，不限于已加载窗口）----
    private val _searchHits = MutableStateFlow<List<SearchHit>>(emptyList())
    val searchHits = _searchHits.asStateFlow()

    fun searchInConversation(query: String) { viewModelScope.launch {
        val q = query.trim()
        if (q.isEmpty()) { _searchHits.value = emptyList(); return@launch }
        val hits = withContext(Dispatchers.IO) {
            runCatching {
                val conv = container.messageStore.getConversation(conversationId)
                val bid = conv?.activeBranchId
                if (bid == null) emptyList() else container.messageStore.searchMessages(bid, q, 200).map { row ->
                    SearchHit(row.messageId, row.position, row.speakerType == "USER", snippetAround(row.content, q))
                }
            }.getOrDefault(emptyList())
        }
        _searchHits.value = hits
    } }

    private fun snippetAround(content: String, q: String): String {
        val idx = content.indexOf(q, ignoreCase = true)
        if (idx < 0) return content.replace("\n", " ").take(60)
        val start = (idx - 20).coerceAtLeast(0)
        val end = (idx + q.length + 40).coerceAtMost(content.length)
        return (if (start > 0) "…" else "") + content.substring(start, end).replace("\n", " ") + (if (end < content.length) "…" else "")
    }

    /** A1-P1-1：命中未加载时逐页载入旧历史直至覆盖（最多 10 轮防死循环）；跳转由 UI pendingJumpId 机制驱动。 */
    fun revealSearchHit(hit: SearchHit) { viewModelScope.launch {
        withContext(Dispatchers.IO) {
            var rounds = 0
            while (hit.position <= historyFloor && historyFloor > 0 && rounds < 10) {
                loadOlderFloorStep()
                rounds++
            }
        }
    } }
    /** T-LOCK：切换消息锁定（裁剪最高保留）。 */
    fun toggleLock(messageId: String) { viewModelScope.launch { withContext(Dispatchers.IO) {
        val branchId = container.messageStore.getConversation(conversationId)?.activeBranchId ?: return@withContext
        container.messageStore.toggleLocked(branchId, messageId)
    }; refresh() } }
    fun clearLastDeleted(expected: Pair<String, String>) {
        if (_lastDeleted.compareAndSet(expected, null)) pruneMessageScopes()
    }
    fun setModelConfig(configId: String?) { viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setModelConfig(conversationId, configId) }; refresh() } }
    fun setReasoningLevel(level: String?) { viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setReasoningLevel(conversationId, level) }; refresh() } }
    // 批次2：会话模式切换（普通/角色扮演/群聊/对抗）。
    fun setMode(mode: ConversationMode) { viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setMode(conversationId, mode) }; refresh() } }
    fun setTemperatureOverride(value: Double?) { viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setTemperatureOverride(conversationId, value) }; refresh() } }
    fun editMessage(messageId: String, newContent: String) { viewModelScope.launch { withContext(Dispatchers.IO) { container.editMessage.saveEdit(conversationId, messageId, newContent) }; refresh() } }
    /** ChatGPT 式编辑并重发：保存新版本、作废其后全部回复、立即重新生成。
     *  P0 防御：仅用户消息有重发语义（autoGenerate 是追加而非替换）；AI 消息退化为仅保存。 */
    fun editAndResend(messageId: String, newContent: String, onStored: () -> Unit) { launchGeneration {
        val ctx = acceptLocalSend(onStored) {
            container.database.withTransaction {
                val captured = captureGeneration()
                val branchId = checkNotNull(captured.branchId)
                check(container.messageStore.branchMessages(branchId).any { it.messageId == messageId && !it.deleted })
                val isUser = container.messageStore.getMessage(messageId)?.speakerType == SpeakerType.USER
                container.editMessage.saveEdit(conversationId, messageId, newContent)
                if (isUser) container.insertDelete.deleteAfter(conversationId, messageId)
                captured.takeIf { isUser }
            }
        }
        refresh()
        if (ctx != null) {
            pruneMessageScopes()
            autoGenerate(ctx)
        }
    } }
    /** 错误后重试：按当前库状态重新生成。 */
    fun retryLastGeneration() { launchGeneration { autoGenerate(withContext(Dispatchers.IO) { captureGeneration() }) } }

    /** 导出会话为 Markdown（含说话人与时间）。 */
    fun buildExportText(onReady: (String) -> Unit) { viewModelScope.launch {
        val text = withContext(Dispatchers.IO) {
            val conv = container.messageStore.getConversation(conversationId)
            val title = conv?.title?.ifBlank { "未命名会话" } ?: "会话"
            val branchId = conv?.activeBranchId
            val sb = StringBuilder("# $title\n\n")
            if (branchId != null) {
                for (row in container.messageStore.branchMessagesWithContent(branchId)) {
                    val st = row.speakerType?.let { runCatching { SpeakerType.valueOf(it) }.getOrNull() } ?: SpeakerType.USER
                    val speaker = if (st == SpeakerType.USER) "我" else (row.speakerId?.let { _characterNames.value[it] } ?: speakerLabel(st))
                    val time = row.createdAt?.takeIf { it > 0 }?.let { relativeTime(it) }.orEmpty()
                    sb.append("## ").append(speaker)
                    if (time.isNotEmpty()) sb.append(" · ").append(time)
                    sb.append("\n\n").append(row.content ?: "").append("\n\n")
                }
            }
            sb.toString()
        }
        onReady(text)
    } }
    fun regenerateMessage(messageId: String) { launchGeneration {
        // A-4：生成上下文快照（W0-01 类型化统一）——本任务全部落库走 ctx.branchId
        val ctx = withContext(Dispatchers.IO) { captureGeneration() }
        val conv = ctx.conversation
        val genBranchId = ctx.branchId
        val configId = ctx.modelConfigId
        if (configId == null) { _error.value = "未配置模型"; return@launchGeneration }
        val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(configId) }
        val resolved = withContext(Dispatchers.IO) { container.providerRouter.resolve(configId) }
        if (resolved == null) { _error.value = "模型配置不可用"; return@launchGeneration }
        val spec = ReasoningSpecs.fromCapabilities(cfg?.capabilitiesJson ?: "{}", resolved.model)
        val level = conv.reasoningLevel ?: runCatching {
            JSONObject(cfg?.capabilitiesJson ?: "{}").optString("reasoning_level", "").ifEmpty { null }
        }.getOrNull()
        val characterId = runCatching {
            JSONArray(conv.characterIdsJson).let { a -> if (a.length() > 0) a.getString(0) else null }
        }.getOrNull()
        // T-CONFARCH D1：统一参数解析（对话级 temperature 优先于角色 genParams）
        val charGenParams = characterId?.let { withContext(Dispatchers.IO) { container.characterDao.get(it) } }
            ?.let { ai.roleplay.domain.settings.ParamResolver.fromJson(it.genParamsJson) } ?: emptyMap()
        val params = ai.roleplay.domain.settings.ParamResolver.assemble(
            ai.roleplay.domain.settings.ParamResolver.Inputs(
                modelParams = resolved.params,
                reasoningParam = spec.param,
                reasoningLevel = level,
                conversationOverrides = ai.roleplay.domain.settings.ParamResolver.conversationTemperature(conv.temperature),
                characterGenParams = charGenParams,
            )
        )
        _streamingContent.value = ""; _streamingReasoning.value = ""; streamSup.start(); _reasoningDurationMs.value = null // A1-P1-3+A-4
        _streamingSpeaker.value = characterId?.let { cid ->
            withContext(Dispatchers.IO) { _characterNames.value[cid] ?: container.characterDao.get(cid)?.name }
        }
        _streamingSpeakerId.value = characterId
        _regeneratingId.value = messageId // 就地重生成标记
        val t0 = System.nanoTime() // A-4：firstDelta/TTFT 移入 StreamSupervisor
        val provider = container.providerRouter.newProvider(resolved); turns.cancelCall = provider::cancel
        var persisted = false
        startStreamFlush() // T-PERF
        try {
            // 批次1：重新生成流式化——与 autoGenerate 同款反馈/落库保证。
            val prepare: ((List<ChatMessage>) -> List<ChatMessage>)? =
                if (conv.mode == ConversationMode.ROLEPLAY || conv.mode == ConversationMode.CUSTOM) {
                    { history ->
                        val b = container.roleplayPromptBuilder.buildFor(conversationId, characterId, history, presetId = conv.promptPresetId)
                        container.roleplayPromptBuilder.recordBuild(conversationId, null, b, keepFullBody = container.appSettings.diagKeepFullPrompts)
                        b.messages
                    }
                } else null
            val history = withContext(Dispatchers.IO) {
                val h = container.contextBuilder.buildRequestMessages(conversationId, upToMessageId = messageId, branchId = genBranchId) // W0-01 读侧：冻结分支快照
                prepare?.invoke(h) ?: h
            }
            val result = withContext(Dispatchers.IO) {
                provider.stream(ChatRequest(history, modelConfigId = resolved.model, params = params)) { c, r ->
                    streamSup.accept(c, r) // T-PERF：100ms 节流刷新（A-4：机制入 StreamSupervisor）
                }
            }
            stopStreamFlush() // T-PERF：最终刷新
            val content = result.content.ifEmpty { _streamingContent.value.orEmpty() }
            val reasoning = result.reasoning.ifEmpty { _streamingReasoning.value.orEmpty() }
            if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                val durationMs = (System.nanoTime() - t0) / 1_000_000
                val ttft = streamSup.ttftMs // A-4
                val completionTokens: Int = result.usage?.completionTokens ?: TokenEstimator.estimate(content + reasoning)
                val meta = JSONObject().apply {
                    if (reasoning.isNotEmpty()) put("reasoning", reasoning)
                    put("stats", JSONObject().apply {
                        put("durationMs", durationMs); ttft?.let { put("ttftMs", it) }
                        put("completionTokens", completionTokens)
                        result.usage?.reasoningTokens?.let { put("reasoningTokens", it) }
                        put("tokensFromApi", result.usage != null)
                    })
                }.toString()
                withContext(Dispatchers.IO) {
                    container.regenerateUseCase(provider).writeVersion(
                        conversationId, messageId, content, metadataJson = meta, modelConfigId = resolved.model,
                        branchId = genBranchId,
                    )
                    persisted = true
                }
            } else {
                _error.value = "模型未返回内容"
            }
        } catch (e: Exception) {
            if (persisted) throw e
            val stopped = !isActive || e is CancellationException || (e.message?.contains("Canceled") == true) ||
                (e.javaClass.simpleName == "SocketException" && e.message?.contains("Socket closed") == true)
            val pcSnap = streamSup.snapshot(); val pc = pcSnap.first.ifEmpty { _streamingContent.value.orEmpty() }; val pr = pcSnap.second.ifEmpty { _streamingReasoning.value.orEmpty() }
            if (pc.isNotEmpty() || pr.isNotEmpty()) {
                // 批次1：停止/中断把部分内容写为目标消息新版本（NonCancellable：返回键清 VM 也保存）。
                withContext(NonCancellable + Dispatchers.IO) {
                    val meta = JSONObject().apply {
                        if (pr.isNotEmpty()) put("reasoning", pr)
                        put("partial", true)
                    }.toString()
                    runCatching {
                        container.regenerateUseCase(provider).writeVersion(
                            conversationId, messageId, pc, metadataJson = meta, modelConfigId = resolved.model,
                            branchId = genBranchId,
                        )
                    }
                }
            }
            if (!stopped) _error.value = e.message ?: e.javaClass.simpleName
        }
    } }
    /** 批次2「继续生成」：以目标 AI 消息为上下文尾部，流式生成续写并插入其后为新 AI 消息。 */
    fun continueGeneration(messageId: String) { launchGeneration {
        // A-4：生成上下文快照（W0-01 类型化统一）——本任务全部落库走 ctx.branchId
        val ctx = withContext(Dispatchers.IO) { captureGeneration() }
        val conv = ctx.conversation
        val genBranchId = ctx.branchId
        val configId = ctx.modelConfigId
        if (configId == null) { _error.value = "未配置模型：点右上角芯片选择模型后再发送"; return@launchGeneration }
        val resolved = withContext(Dispatchers.IO) { container.providerRouter.resolve(configId) }
        if (resolved == null) { _error.value = "模型配置不可用"; return@launchGeneration }
        val branchId = conv.activeBranchId ?: return@launchGeneration
        val rows = withContext(Dispatchers.IO) { container.messageStore.branchMessagesWithContent(branchId) }
        val idx = rows.indexOfFirst { it.messageId == messageId }
        if (idx < 0) return@launchGeneration
        val target = rows[idx]
        val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(configId) }
        val spec = ReasoningSpecs.fromCapabilities(cfg?.capabilitiesJson ?: "{}", resolved.model)
        val level = conv.reasoningLevel ?: runCatching {
            JSONObject(cfg?.capabilitiesJson ?: "{}").optString("reasoning_level", "").ifEmpty { null }
        }.getOrNull()
        val characterId = runCatching {
            JSONArray(conv.characterIdsJson).let { a -> if (a.length() > 0) a.getString(0) else null }
        }.getOrNull()
        // T-CONFARCH D1：统一参数解析（对话级 temperature 优先于角色 genParams）
        val charGenParams = characterId?.let { withContext(Dispatchers.IO) { container.characterDao.get(it) } }
            ?.let { ai.roleplay.domain.settings.ParamResolver.fromJson(it.genParamsJson) } ?: emptyMap()
        val params = ai.roleplay.domain.settings.ParamResolver.assemble(
            ai.roleplay.domain.settings.ParamResolver.Inputs(
                modelParams = resolved.params,
                reasoningParam = spec.param,
                reasoningLevel = level,
                conversationOverrides = ai.roleplay.domain.settings.ParamResolver.conversationTemperature(conv.temperature),
                characterGenParams = charGenParams,
            )
        )
        // 上下文 = 目标及之前的全部消息（保留各行 role）；末尾追加续写指令。
        val baseHistory = rows.take(idx + 1).map { row ->
            val st = row.speakerType?.let { runCatching { SpeakerType.valueOf(it) }.getOrNull() } ?: SpeakerType.AGENT
            ChatMessage(
                role = if (st == SpeakerType.USER) "user" else if (st == SpeakerType.SYSTEM) "system" else "assistant",
                content = row.content ?: "", speakerId = row.speakerId,
            )
        }
        val prepare: ((List<ChatMessage>) -> List<ChatMessage>)? =
            if (conv.mode == ConversationMode.ROLEPLAY || conv.mode == ConversationMode.CUSTOM) {
                { history ->
                    val b = container.roleplayPromptBuilder.buildFor(conversationId, characterId, history, presetId = conv.promptPresetId)
                    container.roleplayPromptBuilder.recordBuild(conversationId, null, b, keepFullBody = container.appSettings.diagKeepFullPrompts)
                    b.messages
                }
            } else null
        val prepared = (prepare?.invoke(baseHistory) ?: baseHistory) +
            ChatMessage("user", "（接着你上一条消息的末尾继续往下写。不要重复已有内容、不要总结、不要从头开始，直接从续写处输出正文。）")
        _streamingContent.value = ""; _streamingReasoning.value = ""; streamSup.start(); _reasoningDurationMs.value = null // A1-P1-3+A-4
        _streamingSpeakerId.value = target.speakerId
        _streamingSpeaker.value = target.speakerId?.let { sid ->
            withContext(Dispatchers.IO) { _characterNames.value[sid] ?: container.characterDao.get(sid)?.name }
        }
        val t0 = System.nanoTime() // A-4：firstDelta/TTFT 移入 StreamSupervisor
        val provider = container.providerRouter.newProvider(resolved); turns.cancelCall = provider::cancel
        var persisted = false
        startStreamFlush() // T-PERF
        try {
            val result = withContext(Dispatchers.IO) {
                provider.stream(ChatRequest(prepared, modelConfigId = resolved.model, params = params)) { c, r ->
                    streamSup.accept(c, r) // T-PERF：100ms 节流刷新（A-4：机制入 StreamSupervisor）
                }
            }
            stopStreamFlush() // T-PERF：最终刷新
            val content = result.content.ifEmpty { _streamingContent.value.orEmpty() }
            val reasoning = result.reasoning.ifEmpty { _streamingReasoning.value.orEmpty() }
            if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                val durationMs = (System.nanoTime() - t0) / 1_000_000
                val ttft = streamSup.ttftMs // A-4
                val completionTokens: Int = result.usage?.completionTokens ?: TokenEstimator.estimate(content + reasoning)
                val meta = JSONObject().apply {
                    if (reasoning.isNotEmpty()) put("reasoning", reasoning)
                    put("stats", JSONObject().apply {
                        put("durationMs", durationMs); ttft?.let { put("ttftMs", it) }
                        put("completionTokens", completionTokens)
                        result.usage?.reasoningTokens?.let { put("reasoningTokens", it) }
                        put("tokensFromApi", result.usage != null)
                    })
                }.toString()
                withContext(Dispatchers.IO) {
                    container.insertDelete.insertAgentMessage(
                        conversationId, target.position + 1, content,
                        speakerId = target.speakerId, metadataJson = meta,
                        branchId = genBranchId,
                        modelConfigId = resolved.model,
                    )
                    persisted = true
                }
            } else {
                _error.value = "模型未返回内容"
            }
        } catch (e: Exception) {
            if (persisted) throw e
            val stopped = !isActive || e is CancellationException || (e.message?.contains("Canceled") == true) ||
                (e.javaClass.simpleName == "SocketException" && e.message?.contains("Socket closed") == true)
            val pcSnap = streamSup.snapshot(); val pc = pcSnap.first.ifEmpty { _streamingContent.value.orEmpty() }; val pr = pcSnap.second.ifEmpty { _streamingReasoning.value.orEmpty() }
            if (pc.isNotEmpty() || pr.isNotEmpty()) {
                withContext(NonCancellable + Dispatchers.IO) {
                    val meta = JSONObject().apply {
                        if (pr.isNotEmpty()) put("reasoning", pr)
                        put("partial", true)
                    }.toString()
                    runCatching {
                        container.insertDelete.insertAgentMessage(conversationId, target.position + 1, pc, speakerId = target.speakerId, metadataJson = meta, branchId = genBranchId, modelConfigId = resolved.model)
                    }
                }
            }
            if (!stopped) _error.value = e.message ?: e.javaClass.simpleName
        }
    } }
    fun insertUserMessage(afterPosition: Int, text: String) { if (text.isBlank()) return; viewModelScope.launch { withContext(Dispatchers.IO) { container.insertDelete.insertUserMessage(conversationId, afterPosition + 1, text) }; refresh() } }
    fun forkFrom(messageId: String) { viewModelScope.launch { withContext(Dispatchers.IO) { val n = container.messageStore.branchesOf(conversationId).size; container.branches.forkFrom(conversationId, messageId, "分支 $n") }; refresh() } }
    /** 检查点（ST 借鉴）：在指定消息处创建命名分支——分支即检查点，可随时切回。 */
    fun forkAsCheckpoint(messageId: String) { viewModelScope.launch { withContext(Dispatchers.IO) {
        val name = "检查点 " + java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
        container.branches.forkFrom(conversationId, messageId, name)
    }; refresh() } }
    // P1 修复：撤销记录 (分支, 消息)，切分支后撤销不会恢复到错误分支。
    fun deleteMessage(messageId: String) { viewModelScope.launch {
        if (!changingMessageIds.add(messageId)) return@launch
        deletionEpoch++
        val deleted = try {
            withContext(Dispatchers.IO) {
                val branchId = container.messageStore.getConversation(conversationId)?.activeBranchId ?: return@withContext null
                container.insertDelete.deleteInBranch(branchId, messageId)
                branchId to messageId
            }
        } finally {
            changingMessageIds.remove(messageId)
        } ?: return@launch
        val previous = _lastDeleted.value
        _lastDeleted.value = deleted
        if (previous != null) pruneMessageScopes()
        refresh()
    } }
    fun undoDelete() {
        val deleted = _lastDeleted.value ?: return
        if (!changingMessageIds.add(deleted.second)) return
        deletionEpoch++
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { container.insertDelete.undoDeleteInBranch(deleted.first, deleted.second) }
            } finally {
                changingMessageIds.remove(deleted.second)
            }
            _lastDeleted.compareAndSet(deleted, null)
            pruneMessageScopes()
            refresh()
        }
    }
    // 版本箭头：位置追踪（messageId → 当前版本id+页码），供 ‹ 上一页/当前/下一页 › 显示
    data class VersionPos(val versionId: String, val cur: Int, val total: Int)
    private val _versionPos = mutableStateMapOf<String, VersionPos>()
    val versionPos: Map<String, VersionPos> get() = _versionPos

    /** 确保版本页码已缓存（列表组合时调用；versionId 变化后自动重算）。 */
    fun ensureVersionPos(messageId: String, currentVersionId: String) {
        if (_versionPos[messageId]?.versionId == currentVersionId) return
        viewModelScope.launch { withContext(Dispatchers.IO) {
            val versions = container.messageStore.versionsOf(messageId)
            val idx = versions.indexOfFirst { it.id == currentVersionId }
            if (idx >= 0) _versionPos[messageId] = VersionPos(currentVersionId, idx + 1, versions.size)
        } }
    }

    fun switchVersion(messageId: String, versionId: String) { viewModelScope.launch { withContext(Dispatchers.IO) {
        val versions = container.messageStore.versionsOf(messageId)
        container.insertDelete.switchVersion(conversationId, messageId, versionId)
        val idx = versions.indexOfFirst { it.id == versionId }
        if (idx >= 0) _versionPos[messageId] = VersionPos(versionId, idx + 1, versions.size)
    }; refresh() } }

    /** 版本箭头：按相对偏移切换（‹ ›），到端夹住。 */
    fun switchVersionRelative(messageId: String, currentVersionId: String, delta: Int) { viewModelScope.launch { withContext(Dispatchers.IO) {
        val versions = container.messageStore.versionsOf(messageId)
        if (versions.size < 2) return@withContext
        val idx = versions.indexOfFirst { it.id == currentVersionId }
        if (idx < 0) return@withContext
        val newIdx = (idx + delta).coerceIn(0, versions.size - 1)
        container.insertDelete.switchVersion(conversationId, messageId, versions[newIdx].id)
        _versionPos[messageId] = VersionPos(versions[newIdx].id, newIdx + 1, versions.size)
    }; refresh() } }
    fun switchBranch(branchId: String) { viewModelScope.launch { withContext(Dispatchers.IO) { container.branches.switchTo(conversationId, branchId) }; refresh() } }
    fun renameBranch(branchId: String, newName: String) { viewModelScope.launch { withContext(Dispatchers.IO) { container.branches.rename(branchId, newName) }; refresh() } }
    /** P1-8：删除分支（非主线、非活跃；消息与版本保留）。 */
    fun deleteBranch(branchId: String) { viewModelScope.launch {
        withContext(Dispatchers.IO) { runCatching { container.branches.delete(conversationId, branchId) } }
        refresh()
        pruneMessageScopes()
    } }
    fun loadVersions(messageId: String, currentVersionId: String, onLoaded: (List<ChatViewModel.VersionUi>) -> Unit) { viewModelScope.launch { withContext(Dispatchers.IO) {
        onLoaded(container.messageStore.versionsOf(messageId).map { v -> VersionUi(v.id, when (v.source) { VersionSource.USER_INPUT -> "用户输入"; VersionSource.USER_EDIT -> "用户编辑"; VersionSource.AI_GENERATION -> "AI 生成"; else -> "其他" }, v.content, v.id == currentVersionId, v.createdAt) }) } } }
    fun loadContextPreview() { viewModelScope.launch { withContext(Dispatchers.IO) {
        try { _contextRows.value = container.contextBuilder.effectiveHistory(conversationId).map { row -> val v = container.messageStore.getVersion(row.versionId); val m = container.messageStore.getMessage(row.messageId); ContextRow(row.position, speakerLabel(m?.speakerType ?: SpeakerType.USER), TokenEstimator.estimate(v?.content ?: ""), (v?.content ?: "").take(80)) } } catch (_: Exception) { _contextRows.value = emptyList() }
    } } }
    fun loadInspector() { viewModelScope.launch { val b = withContext(Dispatchers.IO) { container.promptDao.latestBuild(conversationId) }
        _inspector.value = b?.let { val mods = runCatching { JSONArray(it.modulesJson) }.getOrDefault(JSONArray()); val finals = runCatching { JSONArray(it.finalMessagesJson) }.getOrDefault(JSONArray())
            InspectorUi(it.builtAt, it.totalTokens, it.budgetTokens, (0 until mods.length()).mapNotNull { i -> mods.optJSONObject(i)?.let { o ->
                val dets = runCatching { val a = o.optJSONArray("details"); (0 until (a?.length() ?: 0)).map { a!!.getString(it) } }.getOrDefault(emptyList())
                ModuleUi(o.optString("title"), o.optInt("tokens"), o.optBoolean("truncated"), dets)
            } }, runCatching { val a = JSONArray(it.truncationsJson); (0 until a.length()).map { a.getString(it) } }.getOrDefault(emptyList()), (0 until finals.length()).mapNotNull { i -> finals.optJSONObject(i)?.let { o -> o.optString("role") to o.optString("content") } }) } } }
    fun runAgentRoundPublic() { launchGeneration {
        val ctx = withContext(Dispatchers.IO) { captureGeneration() }
        if (ctx.isGroupRound) runAgentRound(ctx.conversation)
    } }
    /** 群聊/对抗：编排器规划本轮发言者，逐角色独立上下文 + 专属模型生成。 */
    private suspend fun runAgentRound(conv: ai.roleplay.domain.repo.ConversationRow) {
        _runningAgents.value = true
        try {
            val characterIds = runCatching {
                JSONArray(conv.characterIdsJson).let { a -> (0 until a.length()).map { a.getString(it) } }
            }.getOrDefault(emptyList())
            val characters = characterIds.mapNotNull { withContext(Dispatchers.IO) { container.characterDao.get(it) } }
            if (characters.isEmpty()) {
                _error.value = "会话未绑定角色（新建会话时选择参与者）"
                return
            }
            val storedAgents = withContext(Dispatchers.IO) { container.agentDao.all() }
            val agents = characters.map { ch ->
                storedAgents.firstOrNull { it.characterId == ch.id }
                    ?: ai.roleplay.data.db.entity.AgentEntity(
                        id = "char:${ch.id}", name = ch.name, characterId = ch.id,
                        role = "character", modelConfigId = ch.modelConfigId,
                    )
            }
            val historyText = withContext(Dispatchers.IO) {
                container.contextBuilder.buildRequestMessages(conversationId, branchId = conv.activeBranchId) // W0-01 读侧：conv 冻结快照分支（与写侧同源）
            }.joinToString("\n") { it.content }
            val branchSize = withContext(Dispatchers.IO) {
                conv.activeBranchId?.let { container.messageStore.branchMessages(it).size } ?: 0
            }
            val planned = withContext(Dispatchers.IO) {
                ai.roleplay.domain.orchestrator.Orchestrator.planOrder(
                    agents = agents,
                    policy = conv.orchestratorPolicy,
                    directorPick = { list, text ->
                        val directorConfigId = conv.modelConfigId
                            ?: container.providerDao.allModelConfigs().firstOrNull()?.id
                        val resolved = directorConfigId?.let { container.providerRouter.resolve(it) }
                        if (resolved == null) null else runCatching {
                            val names = list.joinToString("\n") { it.name }
                            val out = container.providerRouter.newProvider(resolved).generate(
                                ChatRequest(
                                    listOf(
                                        ChatMessage("system", "你是导演。根据对话历史，从候选中选出下一个最该发言的角色，只输出名字。"),
                                        ChatMessage("user", "候选：\n$names\n\n历史：\n${text.take(600)}"),
                                    ),
                                    modelConfigId = resolved.model,
                                    params = mapOf("max_tokens" to 16L),
                                ),
                            )
                            list.firstOrNull { out.trim().contains(it.name) }
                        }.getOrNull()
                    },
                    historyText = historyText,
                    roundIndex = branchSize,
                    maxPerRound = if (conv.mode == ConversationMode.ARENA) 2 else 6,
                )
            }
            planned.logs.forEach { Log.i("Orchestrator", it) }
            for (turn in planned.turns) {
                val ch = characters.firstOrNull { c -> agents.any { it.id == turn.agent.id && it.characterId == c.id } } ?: continue
                val configId = turn.agent.modelConfigId ?: ch.modelConfigId ?: conv.modelConfigId
                    ?: withContext(Dispatchers.IO) { container.providerDao.allModelConfigs().firstOrNull { p ->
                        container.providerDao.getProvider(p.providerId)?.enabled == true
                    }?.id }
                    ?: continue
                val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(configId) }
                val resolved = withContext(Dispatchers.IO) { container.providerRouter.resolve(configId) } ?: continue
                val spec = ReasoningSpecs.fromCapabilities(cfg?.capabilitiesJson ?: "{}", resolved.model)
                val level = conv.reasoningLevel ?: runCatching {
                    JSONObject(cfg?.capabilitiesJson ?: "{}").optString("reasoning_level", "").ifEmpty { null }
                }.getOrNull()
                // T-CONFARCH D1：统一参数解析
                val params = ai.roleplay.domain.settings.ParamResolver.assemble(
                    ai.roleplay.domain.settings.ParamResolver.Inputs(
                        modelParams = resolved.params,
                        reasoningParam = spec.param,
                        reasoningLevel = level,
                        conversationOverrides = ai.roleplay.domain.settings.ParamResolver.conversationTemperature(conv.temperature),
                        characterGenParams = ai.roleplay.domain.settings.ParamResolver.fromJson(ch.genParamsJson),
                    )
                )
                val history = withContext(Dispatchers.IO) { container.contextBuilder.buildRequestMessages(conversationId, branchId = conv.activeBranchId) } // W0-01 读侧：conv 冻结快照分支
                val visible = ai.roleplay.domain.orchestrator.Orchestrator.visibleHistory(turn.agent, history)
                val base = "群聊场景中，你只以「${ch.name}」的身份发言，不代言其他角色。回复保持简短自然。" +
                    (if (turn.agent.prompt.isNotBlank()) "\n\n${turn.agent.prompt}" else "")
                val built = withContext(Dispatchers.IO) {
                    val b = container.roleplayPromptBuilder.buildFor(
                        conversationId = conversationId,
                        characterId = ch.id,
                        history = visible,
                        systemBase = base,
                        budgetTokens = 2400,
                        presetId = conv.promptPresetId,
                        memoryScopeJson = turn.agent.memoryScopeJson, // W0-03（E-02）：接线 agent 记忆配置（此前死配置）
                        agentId = turn.agent.id,
                    )
                    container.roleplayPromptBuilder.recordBuild(conversationId, turn.agent.id, b, keepFullBody = container.appSettings.diagKeepFullPrompts)
                    b
                }
                val provider = container.providerRouter.newProvider(resolved)
                turns.cancelCall = provider::cancel
                _speakingAgent.value = ch.name // P1-10：群聊回合进度「某某正在发言」
                val turnT0 = System.nanoTime() // A-2：轮次耗时
                // W2 ⑤：agent 配置 web_search → 编排循环（工具能力）；否则传统单次生成（未配置 agent 零行为变化）
                val agentHasWebSearch = runCatching {
                    val a = JSONArray(turn.agent.toolIdsJson)
                    (0 until a.length()).any { i -> a.getString(i) == "web_search" }
                }.getOrDefault(false)
                val request = ChatRequest(built.messages, modelConfigId = resolved.model, params = params)
                val gen = try {
                    withContext(Dispatchers.IO) {
                        if (agentHasWebSearch && provider.supportsTools) {
                            val orch = ai.roleplay.domain.agent.AgentLoopOrchestrator(
                                runUseCase = ai.roleplay.domain.agent.AgentRunUseCase(container.agentRunDao),
                                toolExecutor = ai.roleplay.domain.agent.ToolExecutor { tc ->
                                    ai.roleplay.domain.runtime.ToolResult(tc.id, "工具未实现", isError = true)
                                },
                                // AR-27a 工具契约（specs/07 §3.1）：只暴露 Agent 声明集内工具（原裸 registry 全量暴露 web_fetch/image_search 超声明）
                                toolRegistry = ai.roleplay.domain.agent.ContractToolRegistry(
                                    container.searchToolRegistry,
                                    ai.roleplay.domain.agent.ContractToolRegistry.declaredFrom(turn.agent.toolIdsJson),
                                ),
                                citationRegistry = container.citationRegistry, // N-3b-1：资源登记钩子
                                redactSnapshots = !runCatching { container.appSettings.diagKeepFullPrompts }.getOrDefault(false), // AR-5：快照减敏随诊断开关
                            )
                            val lr = orch.runTurn(
                                conversationId = conversationId, agentId = turn.agent.id,
                                request = request, provider = provider,
                                onToolEvent = { s -> _toolStatus.value = s },
                            )
                            when (lr.status) {
                                ai.roleplay.domain.runtime.RunStatus.SUCCESS ->
                                    ai.roleplay.domain.provider.GenerateResult(lr.finalContent, lr.usage) // W2 硬化：工具轮 usage 跨调用累计透传（null 时统计回退估算）
                                // AR-13 修复（Astra §6③）：TIMEOUT=预算耗尽≠正常完成——诚实终态（DB 状态本诚实，UI 须区分）
                                ai.roleplay.domain.runtime.RunStatus.TIMEOUT -> {
                                    val budgetMsg = "工具循环预算耗尽（${lr.loops} 轮上限）" +
                                        (lr.finalContent.ifBlank { null }?.let { "，已输出部分内容" } ?: "，无输出")
                                    _error.value = budgetMsg
                                    ai.roleplay.domain.provider.GenerateResult(lr.finalContent, lr.usage)
                                }
                                else -> error(lr.error ?: "Agent 循环结束：${lr.status}")
                            }
                        } else {
                            if (agentHasWebSearch) {
                                // W2：诚实降级提示（该模型协议未接工具循环；轮末自动清理）——杜绝静默降级
                                _toolStatus.value = "该模型暂不支持工具协议，本轮纯生成（未调用 web_search）"
                            }
                            provider.generateWithUsage(request) // A-2：usage 实测（群聊统计修复）
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException || e.message?.contains("Canceled") == true) break
                    val category = ai.roleplay.core.error.ErrorClassifier.classify(e.message, e.javaClass.simpleName)
                    withContext(Dispatchers.IO) {
                        container.statsDao.insert(GenerationStatsEntity(
                            id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = null,
                            providerId = resolved.providerId,
                            providerName = container.providerDao.getProvider(resolved.providerId)?.name ?: resolved.providerId,
                            vendor = vendorOf(resolved.model), model = resolved.model, modelConfigId = configId,
                            reasoningLevel = level ?: "default",
                            promptTokens = null, completionTokens = null, reasoningTokens = null,
                            totalTokens = null, durationMs = 0, firstTokenMs = null, tokensPerSec = null,
                            createdAt = System.currentTimeMillis(),
                            errorCategory = category, errorMessage = (e.message ?: e.javaClass.simpleName).take(200),
                        ))
                    }
                    _error.value = e.message ?: e.javaClass.simpleName
                    break
                }
                val text = gen.content
                val turnUsage = gen.usage
                if (text.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        container.insertDelete.appendMessage(
                            conversationId, text, SpeakerType.CHARACTER,
                            speakerId = ch.id, source = VersionSource.AI_GENERATION,
                            branchId = conv.activeBranchId, // W0-01：轮次任务用会话当前分支（runAgentRound 由 autoGenerate 启动时传入）
                            modelConfigId = resolved.model, // 版本模型归属（与 regenerate/continue 路径对齐）
                        )
                        // A-2：群聊轮次统计记录（usage 实测；缺失回退估算）——此前成功路径零统计
                        val completionTokens = turnUsage?.completionTokens ?: TokenEstimator.estimate(text)
                        val durationMs = (System.nanoTime() - turnT0) / 1_000_000
                        container.statsDao.insert(GenerationStatsEntity(
                            id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = null,
                            providerId = resolved.providerId,
                            providerName = container.providerDao.getProvider(resolved.providerId)?.name ?: resolved.providerId,
                            vendor = vendorOf(resolved.model), model = resolved.model, modelConfigId = configId,
                            reasoningLevel = level ?: "default",
                            promptTokens = turnUsage?.promptTokens, completionTokens = completionTokens,
                            reasoningTokens = turnUsage?.reasoningTokens,
                            totalTokens = turnUsage?.totalTokens ?: completionTokens,
                            durationMs = durationMs, firstTokenMs = null,
                            tokensPerSec = if (durationMs > 0) completionTokens / (durationMs / 1000.0) else null,
                            createdAt = System.currentTimeMillis(), errorCategory = null, errorMessage = null,
                        ))
                    }
                    refresh()
                }
                // AR-2 残余：每轮末刷新引用缓存（不限 text 非空轮——空正文工具轮也可能有登记；Astra：刷新频率）
                refreshCitationCache()
            }
        } finally {
            _speakingAgent.value = null
            _toolStatus.value = null
            _runningAgents.value = false
        }
    }

    /** AR-27c：单 Agent 轮（CHAT+绑定，specs/07 §3.3）——复用 runAgentRound 范式：
     *  v1 非流式（与群聊轮一致；流式改进登记后续）；不注入角色卡（D-AR27-4）；
     *  工具暴露按契约（AR-27a ContractToolRegistry）；W0-01 读写同分支（genBranchId=ctx.branchId）。
     *  发言=SpeakerType.AGENT+speakerId=agent.id（与角色 CHARACTER 区分；名称映射已扩展）。 */
    private suspend fun runSingleAgentRound(
        conv: ai.roleplay.domain.repo.ConversationRow,
        agent: ai.roleplay.data.db.entity.AgentEntity,
        ctx: GenerationContext,
        search: TurnSearch?,
    ) {
        val genBranchId = ctx.branchId
        val configId = agent.modelConfigId ?: conv.modelConfigId
            ?: withContext(Dispatchers.IO) { container.providerDao.allModelConfigs().firstOrNull { p ->
                container.providerDao.getProvider(p.providerId)?.enabled == true
            }?.id }
        if (configId == null) { _error.value = "未配置模型：点右上角芯片选择模型后再发送"; return }
        val resolved = withContext(Dispatchers.IO) { container.providerRouter.resolve(configId) }
        if (resolved == null) { _error.value = "模型配置不可用（供应商已停用或密钥缺失）"; return }
        // 本轮在 launchGeneration 已占位；下面仅管理 Agent 进度展示。
        _runningAgents.value = true
        _speakingAgent.value = agent.name // P1-10 同范式：「某某正在发言」
        try {
            val provider = withContext(Dispatchers.IO) { container.providerRouter.newProvider(resolved) }
            turns.cancelCall = provider::cancel
            val turnT0 = System.nanoTime()
            val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(configId) }
            val spec = ReasoningSpecs.fromCapabilities(cfg?.capabilitiesJson ?: "{}", resolved.model)
            val level = conv.reasoningLevel ?: runCatching {
                JSONObject(cfg?.capabilitiesJson ?: "{}").optString("reasoning_level", "").ifEmpty { null }
            }.getOrNull()
            val params = ai.roleplay.domain.settings.ParamResolver.assemble(
                ai.roleplay.domain.settings.ParamResolver.Inputs(
                    modelParams = resolved.params,
                    reasoningParam = spec.param,
                    reasoningLevel = level,
                    conversationOverrides = ai.roleplay.domain.settings.ParamResolver.conversationTemperature(conv.temperature),
                    characterGenParams = emptyMap(), // v1 单 Agent：无角色 genParams（D-AR27-4）
                )
            )
            val history = withContext(Dispatchers.IO) { container.contextBuilder.buildRequestMessages(conversationId, branchId = genBranchId) } // W0-01 读侧：冻结分支（与写侧同源）
            val built = withContext(Dispatchers.IO) {
                val b = container.roleplayPromptBuilder.buildFor(
                    conversationId = conversationId,
                    characterId = null, // v1 不注入角色卡（D-AR27-4；角色场景=群聊路径）
                    history = history,
                    systemBase = agent.prompt.ifBlank { "你是 AI 助手。请回答用户问题并完成任务。" },
                    budgetTokens = 2400,
                    presetId = conv.promptPresetId,
                    memoryScopeJson = agent.memoryScopeJson, // W0-03：记忆隔离接线
                    agentId = agent.id,
                    requestExtraTokens = search?.tokens ?: 0,
                )
                container.roleplayPromptBuilder.recordBuild(conversationId, agent.id, b, keepFullBody = container.appSettings.diagKeepFullPrompts)
                b
            }
            val request = ChatRequest(TurnMessages(built.messages, search).request, modelConfigId = resolved.model, params = params)
            val declaredTools = ai.roleplay.domain.agent.ContractToolRegistry.declaredFrom(agent.toolIdsJson)
            val gen = try {
                withContext(Dispatchers.IO) {
                    if (declaredTools.isNotEmpty() && provider.supportsTools) {
                        val orch = ai.roleplay.domain.agent.AgentLoopOrchestrator(
                            runUseCase = ai.roleplay.domain.agent.AgentRunUseCase(container.agentRunDao),
                            toolExecutor = ai.roleplay.domain.agent.ToolExecutor { tc ->
                                ai.roleplay.domain.runtime.ToolResult(tc.id, "工具未实现", isError = true)
                            },
                            toolRegistry = ai.roleplay.domain.agent.ContractToolRegistry(container.searchToolRegistry, declaredTools), // AR-27a 契约
                            citationRegistry = container.citationRegistry, // N-3b-1：资源登记钩子
                            redactSnapshots = !runCatching { container.appSettings.diagKeepFullPrompts }.getOrDefault(false), // AR-5
                        )
                        val lr = orch.runTurn(
                            conversationId = conversationId, agentId = agent.id,
                            request = request, provider = provider,
                            onToolEvent = { s -> _toolStatus.value = s },
                        )
                        when (lr.status) {
                            ai.roleplay.domain.runtime.RunStatus.SUCCESS ->
                                ai.roleplay.domain.provider.GenerateResult(lr.finalContent, lr.usage)
                            ai.roleplay.domain.runtime.RunStatus.TIMEOUT -> {
                                // AR-13 同范式：预算耗尽≠正常完成——诚实终态
                                _error.value = "工具循环预算耗尽（${lr.loops} 轮上限）" +
                                    (lr.finalContent.ifBlank { null }?.let { "，已输出部分内容" } ?: "，无输出")
                                ai.roleplay.domain.provider.GenerateResult(lr.finalContent, lr.usage)
                            }
                            else -> error(lr.error ?: "Agent 循环结束：${lr.status}")
                        }
                    } else {
                        if (declaredTools.isNotEmpty()) {
                            _toolStatus.value = "该模型暂不支持工具协议，本轮纯生成（未调用工具）；轮末自动清理"
                        }
                        provider.generateWithUsage(request)
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                kotlin.coroutines.coroutineContext.ensureActive()
                val category = ai.roleplay.core.error.ErrorClassifier.classify(e.message, e.javaClass.simpleName)
                withContext(Dispatchers.IO) {
                    container.statsDao.insert(GenerationStatsEntity(
                        id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = null,
                        providerId = resolved.providerId,
                        providerName = container.providerDao.getProvider(resolved.providerId)?.name ?: resolved.providerId,
                        vendor = vendorOf(resolved.model), model = resolved.model, modelConfigId = configId,
                        reasoningLevel = level ?: "default",
                        promptTokens = null, completionTokens = null, reasoningTokens = null,
                        totalTokens = null, durationMs = 0, firstTokenMs = null, tokensPerSec = null,
                        createdAt = System.currentTimeMillis(),
                        errorCategory = category, errorMessage = (e.message ?: e.javaClass.simpleName).take(200),
                    ))
                }
                _error.value = e.message ?: e.javaClass.simpleName
                return
            }
            val text = gen.content
            val turnUsage = gen.usage
            if (text.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    container.insertDelete.appendMessage(
                        conversationId, text, SpeakerType.AGENT, // AR-27c：Agent 发言（与角色区分）
                        speakerId = agent.id, source = VersionSource.AI_GENERATION,
                        branchId = genBranchId, // W0-01：冻结分支（与读侧同源）
                        modelConfigId = resolved.model,
                    )
                    val completionTokens = turnUsage?.completionTokens ?: TokenEstimator.estimate(text)
                    val durationMs = (System.nanoTime() - turnT0) / 1_000_000
                    container.statsDao.insert(GenerationStatsEntity(
                        id = UUID.randomUUID().toString(), conversationId = conversationId, messageId = null,
                        providerId = resolved.providerId,
                        providerName = container.providerDao.getProvider(resolved.providerId)?.name ?: resolved.providerId,
                        vendor = vendorOf(resolved.model), model = resolved.model, modelConfigId = configId,
                        reasoningLevel = level ?: "default",
                        promptTokens = turnUsage?.promptTokens, completionTokens = completionTokens,
                        reasoningTokens = turnUsage?.reasoningTokens,
                        totalTokens = turnUsage?.totalTokens ?: completionTokens,
                        durationMs = durationMs, firstTokenMs = null,
                        tokensPerSec = if (durationMs > 0) completionTokens / (durationMs / 1000.0) else null,
                        createdAt = System.currentTimeMillis(), errorCategory = null, errorMessage = null,
                    ))
                }
                refresh()
            }
            refreshCitationCache() // AR-2：轮末刷新引用缓存（空正文轮也可能有登记）
        } finally {
            _speakingAgent.value = null
            _toolStatus.value = null
            _runningAgents.value = false
        }
    }

    companion object { const val HISTORY_PAGE = 200

        /** AR-2 残余：引用缓存上限（边界如实登记——超限会话旧引用经分页补齐定点补拉）。 */
        const val CITATION_CACHE_LIMIT = 2000
        internal fun levelLabel(level: String?): String = when (level) { null -> "模型默认"; "off" -> "关闭"; "on" -> "开启"; "low" -> "低"; "medium" -> "中"; "high" -> "高"; "xhigh" -> "超高"; "max" -> "最大"; "always" -> "恒开"; "default" -> "默认"; else -> level } }
}

class ChatViewModelFactory(private val container: AppContainer, private val conversationId: String) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ChatViewModel(container, conversationId) as T
}

internal fun speakerColor(name: String): Color {
    // P3-15：色板取自 RColors.speakerPalette（单一事实来源）。
    val palette = RColors.speakerPalette
    return palette[name.hashCode().let { if (it < 0) -it else it } % palette.size]
}
internal fun relativeTime(ts: Long): String { if (ts <= 0) return ""; val cal = java.util.Calendar.getInstance(); val todayStart = cal.apply { set(java.util.Calendar.HOUR_OF_DAY,0); set(java.util.Calendar.MINUTE,0); set(java.util.Calendar.SECOND,0); set(java.util.Calendar.MILLISECOND,0) }.timeInMillis; return when { ts >= todayStart -> java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(ts)); ts >= todayStart - 86400000L -> "昨天"; else -> java.text.SimpleDateFormat("MM-dd", java.util.Locale.US).format(java.util.Date(ts)) } }
internal fun speakerLabel(t: SpeakerType): String = when (t) { SpeakerType.USER -> "我"; SpeakerType.CHARACTER -> "角色"; SpeakerType.AGENT -> "智能体"; SpeakerType.NARRATOR -> "旁白"; SpeakerType.JUDGE -> "裁判"; SpeakerType.SYSTEM -> "系统"; SpeakerType.TOOL -> "工具" }
internal fun levelLabel(level: String?): String = when (level) { null -> "模型默认"; "off" -> "关闭"; "on" -> "开启"; "low" -> "低"; "medium" -> "中"; "high" -> "高"; "xhigh" -> "超高"; "max" -> "最大"; "always" -> "恒开"; "default" -> "默认"; else -> level }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    container: AppContainer,
    conversationId: String,
    onBack: () -> Unit,
    onOpenModelEdit: (String) -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onOpenCharacters: () -> Unit = {}, // A1-P1-5：空态「新建角色」入口
    onOpenPersona: () -> Unit = {},
    onOpenCanvas: (String) -> Unit = {},
) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModelFactory(container, conversationId))
    val messages by vm.messages.collectAsStateWithLifecycle()
    val regeneratingId by vm.regeneratingId.collectAsStateWithLifecycle()
    val title by vm.title.collectAsStateWithLifecycle()
    val streamingContent by vm.streamingContent.collectAsStateWithLifecycle()
    val streamingReasoning by vm.streamingReasoning.collectAsStateWithLifecycle()
    val reasoningDurMs by vm.reasoningDurationMs.collectAsStateWithLifecycle() // A1-P1-3
    val convLocked by vm.convLocked.collectAsStateWithLifecycle() // P1-6
    val recentCharacters by vm.recentCharacters.collectAsStateWithLifecycle() // A1-P1-5
    val characterIds by vm.characterIds.collectAsStateWithLifecycle() // A1-P1-5 空态 chips 判定
    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val modelOptions by vm.modelOptions.collectAsStateWithLifecycle()
    val currentModelId by vm.currentModelId.collectAsStateWithLifecycle()
    val reasoningLevel by vm.reasoningLevel.collectAsStateWithLifecycle()
    val temperature by vm.temperature.collectAsStateWithLifecycle()
    val lastStatsLine by vm.lastStatsLine.collectAsStateWithLifecycle()
    val contextStatsLine by vm.contextStatsLine.collectAsStateWithLifecycle()
    val branches by vm.branches.collectAsStateWithLifecycle()
    val lastDeleted by vm.lastDeleted.collectAsStateWithLifecycle()
    val contextRows by vm.contextRows.collectAsStateWithLifecycle()
    val inspectorData by vm.inspector.collectAsStateWithLifecycle()
    val runningAgents by vm.runningAgents.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val characterNames by vm.characterNames.collectAsStateWithLifecycle()
    val speaking by vm.speakingAgent.collectAsStateWithLifecycle()
    val toolStatus by vm.toolStatus.collectAsStateWithLifecycle() // W2 ④
    val streamingSpeaker by vm.streamingSpeaker.collectAsStateWithLifecycle()
    val streamingSpeakerId by vm.streamingSpeakerId.collectAsStateWithLifecycle()
    val loadError by vm.loadError.collectAsStateWithLifecycle()
    val hasOlder by vm.hasOlder.collectAsStateWithLifecycle()
    val searchContext by vm.searchContext.collectAsStateWithLifecycle()
    val searchBlocked = searchContext != null && (mode == ConversationMode.GROUP || mode == ConversationMode.ARENA)
    val searchServices by vm.searchServices.collectAsStateWithLifecycle()
    var showSearchDialog by remember { mutableStateOf(false) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            vm.buildExportText { text ->
                kotlinx.coroutines.MainScope().launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            container.context.contentResolver.openOutputStream(uri)?.use {
                                it.write(text.toByteArray(Charsets.UTF_8))
                            }
                        }
                    }
                }
            }
        }
    }
    var viewSearchContext by remember { mutableStateOf(false) }
    val characterAvatars by vm.characterAvatars.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val allAgents by vm.allAgents.collectAsStateWithLifecycle() // AR-27b
    val agentBinding by vm.agentBinding.collectAsStateWithLifecycle()
    val savingAgent by vm.savingAgent.collectAsStateWithLifecycle()
    val activeAgent = if (mode == ConversationMode.CHAT) allAgents.firstOrNull { it.id == agentBinding } else null
    // A1-P0-4：草稿按会话保留（缓存初始化+键入即存）；rememberSaveable 兜底进程死亡
    var input by rememberSaveable { mutableStateOf(vm.getDraft()) }
    fun sendInput() {
        if (searchBlocked) return
        val text = input
        vm.sendUserMessage(text) {
            // 只有本次发送确已入库且草稿未改变才清除，不能删掉等待 IO 期间的新输入。
            if (input == text) {
                input = ""
                vm.saveDraft("")
            }
        }
    }
    // 表单批：form submit → 摘要回填输入框（用户明确发送——不自动发送；应用一次即清防重复回填）。
    // GPT-6.3 Astra④：非空草稿**追加不覆盖**（无撤销保护缺口关闭——用户发送前可改可删）。
    val formInsert by vm.formDraftInsert.collectAsStateWithLifecycle()
    LaunchedEffect(formInsert) {
        formInsert?.let { (_, text) ->
            input = if (input.isBlank()) text else input + "\n\n" + text
            vm.saveDraft(input)
            vm.consumeFormInsert()
        }
    }
    var showModelPicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) } // T-CONFARCH UI：右侧滑出对话设置
    // T-FOLDSYS F2：消息内搜索
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // A1-P1-1：DB 级全分支搜索命中（不再限已加载窗口）
    val searchHits by vm.searchHits.collectAsStateWithLifecycle()
    var pendingJumpId by remember { mutableStateOf<String?>(null) }
    var searchCursor by remember { mutableStateOf(0) }
    var highlightedMsgId by remember { mutableStateOf<String?>(null) }
    // T-UNIMsg：锚定菜单——记录气泡窗口坐标，长按时就近弹出（替代底部 BottomSheet）
    val bubblePos = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    var menuAnchor by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var showBranches by remember { mutableStateOf(false) }
    var showContext by remember { mutableStateOf(false) }
    var showInspector by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<ChatUiMessage?>(null) }
    var editFor by remember { mutableStateOf<ChatUiMessage?>(null) }
    var insertAfter by remember { mutableStateOf<ChatUiMessage?>(null) }
    var versionsFor by remember { mutableStateOf<ChatUiMessage?>(null) }
    var deleteMsgFor by remember { mutableStateOf<ChatUiMessage?>(null) }
    var renameBranchFor by remember { mutableStateOf<ChatViewModel.BranchUi?>(null) }
    var deleteBranchFor by remember { mutableStateOf<ChatViewModel.BranchUi?>(null) }
    val currentOption = modelOptions.firstOrNull { it.id == currentModelId }
    val currentModelLabel = currentOption?.title ?: "未配置模型"
    val clipboard = LocalClipboardManager.current
    // P1-1 自动滚动：新消息/流式更新跟随到底；用户上滑暂停，滑回底部恢复。
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    // T-FOLDSYS F2：搜索匹配与跳转
    // A1-P1-1：键入 300ms 防抖 → DB 全分支搜索
    LaunchedEffect(searchQuery) {
        kotlinx.coroutines.delay(300)
        vm.searchInConversation(searchQuery)
        searchCursor = 0
    }
    // 消息 index → LazyColumn item index（含日期分隔项偏移——修复原 leading+m 未算分隔线的错位隐患）
    fun searchJumpTo(messageId: String) {
        val m = messages.indexOfFirst { it.messageId == messageId }
        if (m < 0) return
        var seps = 0
        for (k in 0..m) {
            val dk = dayKeyOf(messages[k].time)
            val prev = if (k == 0) -2L else dayKeyOf(messages[k - 1].time)
            if (dk != prev) seps++
        }
        val leading = (if (loading) 1 else 0) +
            (if (!loading && messages.isEmpty() && !isGenerating) 1 else 0) +
            (if (hasOlder) 1 else 0)
        followBottom = false
        scrollScope.launch { listState.scrollToItem((leading + m + seps).coerceAtLeast(0)) }
        highlightedMsgId = messages[m].id
    }
    LaunchedEffect(searchCursor, searchHits) {
        val hit = searchHits.getOrNull(searchCursor) ?: return@LaunchedEffect
        followBottom = false
        if (messages.any { it.messageId == hit.messageId }) {
            searchJumpTo(hit.messageId)
        } else {
            // 命中在已加载窗口外 → 先载入旧页，pendingJumpId 驱动到位后跳转
            pendingJumpId = hit.messageId
            vm.revealSearchHit(hit)
        }
    }
    LaunchedEffect(pendingJumpId, messages) {
        val id = pendingJumpId ?: return@LaunchedEffect
        if (messages.any { it.messageId == id }) {
            searchJumpTo(id)
            pendingJumpId = null
        }
    }
    LaunchedEffect(highlightedMsgId) {
        if (highlightedMsgId != null) { kotlinx.coroutines.delay(2000); highlightedMsgId = null }
    }


    val streamingVisible = isGenerating && regeneratingId == null && (streamingContent != null || streamingReasoning != null)
    val itemCount = messages.size + (if (streamingVisible) 1 else 0) + (if (runningAgents && speaking != null) 1 else 0)
    LaunchedEffect(itemCount, streamingContent?.length, streamingReasoning?.length) {
        if (followBottom && itemCount > 0) listState.scrollToItem(itemCount - 1)
    }
    LaunchedEffect(listState) {
        var lastIdx = listState.firstVisibleItemIndex
        snapshotFlow { Triple(listState.isScrollInProgress, listState.canScrollForward, listState.firstVisibleItemIndex) }
            .collect { (scrolling, canForward, idx) ->
                when {
                    !scrolling && !canForward -> followBottom = true
                    scrolling && idx < lastIdx -> followBottom = false
                }
                lastIdx = idx
            }
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent), title = { Row(verticalAlignment = Alignment.CenterVertically) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis); if (convLocked) { Spacer(Modifier.width(6.dp)); Icon(Icons.Filled.Lock, contentDescription = "会话已锁定", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) } } }, // P1-6 顶栏锁标识 windowInsets = WindowInsets(0),
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") } },
            actions = {
                Surface(shape = RoundedCornerShape(14.dp), color = if (currentModelId == null) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, if (currentModelId == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    // P1-3：模型标签限宽 + 省略号，防顶栏溢出。
                    TextButton(onClick = { showSettings = true }, modifier = Modifier.widthIn(max = 110.dp)) { Text(currentModelLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (currentModelId == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary) }
                }
                Spacer(Modifier.width(2.dp))
                if (mode == ConversationMode.GROUP || mode == ConversationMode.ARENA) { IconButton(onClick = { vm.runAgentRoundPublic() }, enabled = !isGenerating && !savingAgent) { Icon(Icons.Filled.Groups, contentDescription = "让角色们发言") } }
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, contentDescription = "对话设置") }
                // P1-3：开发者功能收进溢出菜单。
                var showMore by remember { mutableStateOf(false) }
                IconButton(onClick = { showMore = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "更多") }
                DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                    DropdownMenuItem(text = { Text("分支管理") }, leadingIcon = { Icon(Icons.Filled.AccountTree, contentDescription = null) }, onClick = { showMore = false; showBranches = true })
                    DropdownMenuItem(text = { Text("上下文面板") }, leadingIcon = { Icon(Icons.Filled.DataObject, contentDescription = null) }, onClick = { showMore = false; showContext = true; vm.loadContextPreview() })
                    DropdownMenuItem(text = { Text("Prompt Inspector") }, leadingIcon = { Icon(Icons.Filled.Insights, contentDescription = null) }, onClick = { showMore = false; showInspector = true; vm.loadInspector() })
                    DropdownMenuItem(text = { Text("搜索消息") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, onClick = { showMore = false; searchActive = true })
                    DropdownMenuItem(text = { Text("导出为 Markdown") }, leadingIcon = { Icon(Icons.Filled.SaveAlt, contentDescription = null) }, onClick = {
                        showMore = false
                        val safeName = title.take(20).replace(Regex("""[\\\\/:*?"<>|]"""), "_").ifBlank { "会话导出" }
                        exportLauncher.launch("$safeName.md")
                    })
                }
            })
    }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).imePadding()) {
            // T-FOLDSYS F2：消息内搜索条
            if (searchActive) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
                ) {
                    OutlinedTextField(
                        value = searchQuery, onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索消息…", style = MaterialTheme.typography.labelSmall) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        // A1-P1-1：DB 级命中计数（全分支，含未加载历史）
                        if (searchHits.isEmpty()) "0/0" else "${searchCursor + 1}/${searchHits.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { if (searchHits.isNotEmpty()) searchCursor = (searchCursor - 1 + searchHits.size) % searchHits.size }) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "上一条", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { if (searchHits.isNotEmpty()) searchCursor = (searchCursor + 1) % searchHits.size }) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "下一条", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { searchActive = false; searchQuery = ""; highlightedMsgId = null; vm.searchInConversation("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭搜索", modifier = Modifier.size(18.dp))
                    }
                }
            }
            // 视觉审查修复：跨天插入日期分隔线，时间戳噪音下降
            val daySeparated = remember(messages) {
                val out = mutableListOf<Any>()
                var lastDay = -2L
                messages.forEach { m ->
                    val dk = dayKeyOf(m.time)
                    if (dk != lastDay) { out.add("sep:$dk"); lastDay = dk }
                    out.add(m)
                }
                out
            }
            LazyColumn(modifier = Modifier.weight(1f), state = listState, contentPadding = PaddingValues(horizontal = RSpacing.screenH, vertical = RSpacing.x2), verticalArrangement = Arrangement.spacedBy(RSpacing.x3)) {
                // P1-12：加载指示 + 空态引导。
                if (loading) {
                    item(key = "loading") { Box(Modifier.fillMaxWidth().padding(vertical = RSpacing.x6), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                } else if (messages.isEmpty() && !isGenerating) {
                    item(key = "empty") {
                        // 智能空态：按配置状态分层引导（新手第一步直达供应商配置）
                        if (modelOptions.isEmpty()) {
                            ai.roleplay.ui.components.EmptyState(
                                icon = Icons.Filled.ChatBubbleOutline,
                                title = "还没有消息",
                                description = "第一步：配置模型供应商。添加供应商并拉取模型后，发送第一条消息即可开始。",
                                actionLabel = "去配置供应商",
                                onAction = onOpenProviders,
                            )
                        } else if (currentModelId == null) {
                            ai.roleplay.ui.components.EmptyState(
                                icon = Icons.Filled.ChatBubbleOutline,
                                title = "还没有消息",
                                description = "点右上角芯片选择模型后，发送第一条消息即可开始。",
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                ai.roleplay.ui.components.EmptyState(
                                    icon = Icons.Filled.ChatBubbleOutline,
                                    title = "还没有消息",
                                    description = if (characterIds.isEmpty() && recentCharacters.isNotEmpty())
                                        "发送第一条消息开始对话，或点下方角色直接开局（自动补开场白）。"
                                    else "发送第一条消息，开始这段对话。",
                                )
                                // A1-P1-5【O 实机】：垂直居中角色 chips（≤3）；点击=绑角色+补开场白（预置不直发）
                                if (characterIds.isEmpty() && recentCharacters.isNotEmpty()) {
                                    Spacer(Modifier.height(RSpacing.x2))
                                    recentCharacters.forEach { (cid, cname) ->
                                        OutlinedButton(
                                            onClick = { vm.bindCharacter(cid) },
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.padding(vertical = 3.dp),
                                        ) {
                                            Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("和 $cname 开始", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    OutlinedButton(onClick = onOpenCharacters, shape = RoundedCornerShape(50), modifier = Modifier.padding(vertical = 3.dp)) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("新建角色", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
                val lastAiId = messages.lastOrNull { !it.isUser && !it.partial }?.id
                if (hasOlder) {
                    item(key = "load-older") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            TextButton(onClick = { vm.loadOlderHistory() }) { Text("加载更早的消息", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
                items(daySeparated, key = { if (it is String) it else (it as ChatUiMessage).id }) { item ->
                    if (item is String) { DaySeparator(item.removePrefix("sep:").toLong()); return@items }
                    val msg = item as ChatUiMessage
                    // 版本页码预缓存（多版本消息显示 ‹ 上一页/当前/下一页 ›）
                    if (!msg.isUser && msg.versionCount > 1) {
                        LaunchedEffect(msg.messageId, msg.versionId) { vm.ensureVersionPos(msg.messageId, msg.versionId) }
                    }
                    // 就地重新生成：原消息气泡直接显示「正在重新生成中……」+流式（不另起气泡）
                    val regen = !msg.isUser && msg.messageId == regeneratingId
                    val shown = if (regen) msg.copy(
                        content = streamingContent ?: "",
                        reasoning = streamingReasoning?.ifEmpty { null },
                        partial = true,
                        statsLine = null,
                    ) else msg
                    Bubble(
                        shown,
                        onRegenerate = if (!msg.isUser) ({ vm.regenerateMessage(msg.messageId) }) else null,
                        // 批次2：仅最后一条完整 AI 回复常驻动作行（避免列表密集）；重生成中隐藏。
                        showActions = !msg.isUser && regeneratingId != msg.messageId, // A1-P0-1【O】：动作行每条 AI 消息常驻（ChatGPT 实机核验）
                        onCopy = { clipboard.setText(AnnotatedString(msg.content)) },
                        onContinue = if (!msg.isUser) ({ vm.continueGeneration(msg.messageId) }) else null,
                        onOpenCanvas = if (!msg.isUser) ({ onOpenCanvas(msg.messageId) }) else null,
                        citationLookup = vm::citationLookup, // AR-2 修复：VM 缓存纯读（原主线程 Room 查询+吞异常=引用全误判缺失）
                        messageScope = vm.messageScopeFor(msg, regen),
                        onFormSubmit = if (regen) null else vm::submitFormValues,
                        avatarUri = msg.speakerId?.let { characterAvatars[it] },
                        posRecorder = { id, y, h -> bubblePos[id] = y to h },
                        highlighted = msg.id == highlightedMsgId,
                        regenerating = regen,
                        versionSwitch = if (!regen && !msg.isUser && msg.versionCount > 1) ({ d -> vm.switchVersionRelative(msg.messageId, msg.versionId, d) }) else null,
                        // 页码格式：{上一页}/{当前}/{下一页}（端点省略）
                        versionLabel = if (regen) null else vm.versionPos[msg.messageId]?.let { pos ->
                            versionPageLabel(pos.cur, pos.total)
                        },
                        // 批次：消息进入/重排平滑动画（LazyItemScope.animateItem，滚动不复动画）
                        modifier = Modifier.animateItem(),
                    ) {
                        menuAnchor = bubblePos[msg.id]
                        menuFor = msg
                    }
                }
                // P1-2：TTFT 期间（内容为空字符串）也立即显示「生成中…」气泡。
                if (streamingVisible) {
                    // 批次1：流式气泡带真实说话人身份（消除「智能体」→角色名跳变）。
                    item(key = "streaming") { Bubble(ChatUiMessage("streaming", streamingContent ?: "", false, SpeakerType.AGENT, speakerName = streamingSpeaker, partial = true, reasoning = streamingReasoning?.ifEmpty { null }), reasoningDurationMs = reasoningDurMs, avatarUri = streamingSpeakerId?.let { characterAvatars[it] }, citationLookup = vm::citationLookup) {} }
                }
                // P1-10：群聊/对抗回合进度占位。
                if (runningAgents && speaking != null) {
                    item(key = "speaking") {
                        Row(Modifier.fillMaxWidth().padding(vertical = RSpacing.x1), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(RSpacing.x2))
                            Text("${speaking} 正在发言…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            toolStatus?.let { ts -> // W2 ④：工具轮状态（P1-2 工具状态条载体）
                                Spacer(Modifier.width(RSpacing.x2))
                                Text(ts, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            // P1-14：撤销条 5 秒自动消失。
            LaunchedEffect(lastDeleted) {
                val deleted = lastDeleted ?: return@LaunchedEffect
                delay(5000)
                vm.clearLastDeleted(deleted)
            }
            lastDeleted?.let { Row(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH), verticalAlignment = Alignment.CenterVertically) { Text("已删除 1 条消息", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)); TextButton(onClick = { vm.undoDelete() }) { Text("撤销") } } }
            // ChatGPT 模式：上滑离开底部时显示「回到底部」。
            if (!followBottom && itemCount > 3) {
                // A1-P0-3【O 实机】：ChatGPT 回到底部按钮=输入条上方水平居中（原靠右为无意识默认，现对齐实机证据）
                Row(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH), horizontalArrangement = Arrangement.Center) {
                    FilledTonalIconButton(onClick = {
                        followBottom = true
                        scrollScope.launch { listState.scrollToItem(itemCount - 1) }
                    }) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "回到底部")
                    }
                }
            }
            // P2-16：数据加载失败行（重试=重新加载）。
            loadError?.let { msg ->
                ai.roleplay.ui.components.CopyableErrorRow("数据加载失败：$msg", Modifier.padding(horizontal = RSpacing.screenH), onDismiss = { vm.clearLoadError() }, onRetry = { vm.refresh() })
            }
            // P1-14：错误行可关闭；Gemini 模式：错误可一键重试。
            error?.let { msg -> ai.roleplay.ui.components.CopyableErrorRow(
                if (vm.canRetryGeneration) "生成错误：$msg" else msg,
                Modifier.padding(horizontal = RSpacing.screenH), onDismiss = { vm.clearError() },
                onRetry = if (vm.canRetryGeneration) vm::retryLastGeneration else null,
            ) }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), shadowElevation = 8.dp) { Column {
                val sendLabel = when {
                    savingAgent -> "正在保存智能体设置…"
                    activeAgent != null -> {
                        val id = activeAgent.modelConfigId ?: currentModelId
                        val model = if (id == null) "自动选择模型" else modelOptions.firstOrNull { it.id == id }?.title ?: "模型不可用"
                        "新消息 · ${activeAgent.name} · $model"
                    }
                    mode == ConversationMode.CHAT && agentBinding != null -> "绑定的智能体已不可用 · 普通生成"
                    currentModelId == null -> "未配置模型 · 右上角选择后发送即真实生成"
                    else -> "$currentModelLabel · 思考 ${levelLabel(reasoningLevel)}" + (lastStatsLine?.let { " · $it" } ?: "")
                }
                Text(sendLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(start = RSpacing.screenH, end = RSpacing.screenH, top = RSpacing.x2))
                // T-TOOLS：搜索注入 chip（有注入内容时显示）。
                searchContext?.let { ctx ->
                    Row(
                        Modifier.fillMaxWidth().padding(start = RSpacing.screenH, end = RSpacing.screenH, top = RSpacing.x1),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (searchBlocked) "群聊和对抗不共享搜索结果，请先清除" else "仅随下一条新消息发送，不用于重试或备用模型",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewSearchContext = true }) { Text("查看", style = MaterialTheme.typography.labelSmall) }
                        TextButton(onClick = { vm.clearSearch(ctx) }, enabled = !isGenerating) { Text("清除", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = RSpacing.screenH, end = RSpacing.screenH, top = RSpacing.x1, bottom = RSpacing.x2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    IconButton(onClick = { showSearchDialog = true }) {
                        Icon(Icons.Filled.Search, contentDescription = "联网搜索", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // A1-P0-4【主代理裁决，依据 A1 报告 K-C/D】：Enter=换行（RP 长文创作；误发送耗配额代价高，发送键显著）。原 P1-13 Enter=发送决策被取代，理由记录在案。
                    OutlinedTextField(value = input, onValueChange = { input = it; vm.saveDraft(it) }, modifier = Modifier.weight(1f), placeholder = { Text("输入消息…", color = MaterialTheme.colorScheme.onSurfaceVariant) }, maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.None),
                        keyboardActions = KeyboardActions(onSend = { if (!isGenerating && !savingAgent) sendInput() }),
                        shape = RoundedCornerShape(RRadii.input), colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline, focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), unfocusedContainerColor = MaterialTheme.colorScheme.background, focusedContainerColor = MaterialTheme.colorScheme.background))
                    if (isGenerating) { FilledIconButton(onClick = { vm.stopGeneration() }, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White)) { Icon(Icons.Filled.Stop, contentDescription = "停止") } }
                    else { FilledIconButton(onClick = { sendInput() }, enabled = input.isNotBlank() && !savingAgent && !searchBlocked, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Filled.Send, contentDescription = "发送") } }
                }
            } }
        }
    }

    if (showModelPicker) { val ss = rememberModalBottomSheetState(); val opts = modelOptions; ModalBottomSheet(onDismissRequest = { showModelPicker = false }, sheetState = ss) { Column(Modifier.padding(bottom = RSpacing.x6).verticalScroll(rememberScrollState())) {
        // P1-11：模型弹层加「管理模型」入口（接通 onOpenModelEdit/onOpenProviders 死接线）。
        Row(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH), verticalAlignment = Alignment.CenterVertically) {
            Text("选择模型", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                showModelPicker = false
                val mid = currentModelId ?: opts.firstOrNull()?.id
                if (mid != null) onOpenModelEdit(mid) else onOpenProviders()
            }) { Text("管理模型") }
        }
        currentOption?.let { Text("思考:${levelLabel(it.configuredLevel ?: reasoningLevel)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
        // 批次2：会话模式切换。
        Text("会话模式", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RSpacing.screenH), horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
            listOf(
                ConversationMode.CHAT to "普通",
                ConversationMode.ROLEPLAY to "角色扮演",
                ConversationMode.GROUP to "群聊",
                ConversationMode.ARENA to "对抗",
            ).forEach { (m, label) ->
                FilterChip(
                    selected = mode == m,
                    onClick = { vm.setMode(m) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        Text("本会话思考档位", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RSpacing.screenH), horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
            listOf<Pair<String?, String>>(
                null to "模型默认", "off" to "关闭", "low" to "低", "medium" to "中",
                "high" to "高", "xhigh" to "超高", "max" to "最大",
            ).forEach { (lv, label) ->
                FilterChip(
                    selected = reasoningLevel == lv,
                    onClick = { vm.setReasoningLevel(lv) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "本会话温度 " + (temperature?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "模型默认"),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            if (temperature != null) TextButton(onClick = { vm.setTemperatureOverride(null) }) { Text("恢复默认", style = MaterialTheme.typography.labelSmall) }
        }
        var tempDraft by remember(temperature) { mutableStateOf((temperature ?: 1.0).toFloat()) }
        Slider(
            value = tempDraft,
            onValueChange = { tempDraft = it },
            onValueChangeFinished = { vm.setTemperatureOverride(tempDraft.toDouble()) },
            valueRange = 0f..2f,
            modifier = Modifier.padding(horizontal = RSpacing.screenH),
        )
        Spacer(Modifier.height(RSpacing.x2))
        if (opts.isEmpty()) { Text("尚无模型配置。", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
        LazyColumn(Modifier.fillMaxWidth().height(280.dp)) { opts.groupBy { it.providerName }.forEach { (pn, list) ->
            item(key = "ph-$pn") { Text(pn, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
            items(list, key = { it.id }) { opt -> Row(Modifier.fillMaxWidth().clickable { vm.setModelConfig(opt.id); showModelPicker = false }.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x2), verticalAlignment = Alignment.CenterVertically) {
                Text(if (currentModelId == opt.id) "●" else "○", style = MaterialTheme.typography.titleMedium, color = if (currentModelId == opt.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.padding(horizontal = RSpacing.x2)); Column { Text(opt.title, style = MaterialTheme.typography.bodyMedium); opt.configuredLevel?.let { lv -> Text("思考 ${levelLabel(lv)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            } } } }
        TextButton(onClick = { vm.setModelConfig(null); showModelPicker = false }, modifier = Modifier.padding(horizontal = RSpacing.screenH)) { Text("不配置") }
    } } }

    // T-UNIMsg：锚定上下文菜单——就近弹出，按可用空间决定上/下位置（任务书：禁止一律底部弹层）。
    menuFor?.let { msg ->
        val conf = LocalConfiguration.current
        val density = LocalDensity.current
        val screenHpx = with(density) { conf.screenHeightDp.dp.toPx() }
        val anchor = menuAnchor
        val rowCount = (if (msg.isUser) 5 else 7) + (if (msg.versionCount > 1) 1 else 0)
        val menuHpx = with(density) { (40 + rowCount * 48).dp.toPx() }
        val menuWpx = with(density) { 224.dp.toPx() }
        val yPx = anchor?.first ?: (screenHpx * 0.4f)
        val hPx = anchor?.second ?: 0f
        val gap = with(density) { 6.dp.toPx() }
        val edge = with(density) { 8.dp.toPx() }
        val belowFits = yPx + hPx + gap + menuHpx <= screenHpx
        val offsetY = if (belowFits) yPx + hPx + gap
        else (yPx - menuHpx - gap).coerceAtLeast(edge)
        val offsetX = (with(density) { conf.screenWidthDp.dp.toPx() } - menuWpx - edge).coerceAtLeast(edge)
        Popup(
            offset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
            onDismissRequest = { menuFor = null; menuAnchor = null },
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.width(224.dp)) {
                    // A1-P0-2【O 实机】：菜单首行消息时间戳（ChatGPT 两种面板均带）
                    if (msg.time > 0) {
                        Text(
                            relativeTime(msg.time) + " · " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(msg.time)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    MenuRow(Icons.Filled.ContentCopy, "复制", { clipboard.setText(AnnotatedString(msg.content)); menuFor = null; menuAnchor = null })
                    if (!convLocked) MenuRow(Icons.Filled.Edit, "编辑", { editFor = msg; menuFor = null; menuAnchor = null }) // P1-6：锁定会话只读
                    if (!msg.isUser && !msg.partial) MenuRow(Icons.Filled.Refresh, "重新生成", { vm.regenerateMessage(msg.messageId); menuFor = null; menuAnchor = null })
                    if (!msg.isUser && !msg.partial) MenuRow(Icons.Filled.PlayArrow, "继续", { vm.continueGeneration(msg.messageId); menuFor = null; menuAnchor = null })
                    MenuRow(Icons.Filled.Add, "插入消息", { insertAfter = msg; menuFor = null; menuAnchor = null })
                    MenuRow(Icons.Filled.AccountTree, "创建分支", { vm.forkFrom(msg.messageId); menuFor = null; menuAnchor = null })
                    MenuRow(Icons.Filled.Flag, "设为检查点", { vm.forkAsCheckpoint(msg.messageId); menuFor = null; menuAnchor = null })
                    MenuRow(
                        Icons.Filled.PushPin,
                        if (msg.locked) "取消锁定" else "锁定关键剧情",
                        { vm.toggleLock(msg.messageId); menuFor = null; menuAnchor = null },
                    )
                    if (msg.versionCount > 1) MenuRow(Icons.Filled.History, "版本(${msg.versionCount})", { versionsFor = msg; menuFor = null; menuAnchor = null })
                    if (!msg.isUser) MenuRow(Icons.Filled.OpenInNew, "在画布中打开", { onOpenCanvas(msg.messageId); menuFor = null; menuAnchor = null })
                    if (!convLocked) MenuRow(Icons.Filled.Delete, "删除", { deleteMsgFor = msg; menuFor = null; menuAnchor = null }, danger = true) // P1-6：锁定会话只读
                }
            }
        }
    }

    // P1-7：编辑框限高 + 内部滚动，长消息不再撑满屏。
    // P1-7 + ChatGPT 语义；P0 修复：AI 消息只留「保存」（autoGenerate 是追加语义，对 AI 消息重发会产生连续两条 AI）。
    editFor?.let { msg ->
        var et by remember { mutableStateOf(msg.content) }
        val idx = messages.indexOfFirst { it.id == msg.id }
        val nAfter = if (idx >= 0) (messages.size - 1 - idx).coerceAtLeast(0) else 0
        AlertDialog(
            onDismissRequest = { editFor = null },
            title = { Text("编辑消息", style = MaterialTheme.typography.titleSmall) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    OutlinedTextField(value = et, onValueChange = { et = it }, minLines = 3, maxLines = 12, modifier = Modifier.fillMaxWidth())
                    if (msg.isUser) {
                        Text("「保存并重发」将作废此消息之后的 $nAfter 条消息（包括你的输入）并重新生成。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                if (msg.isUser) {
                    TextButton(onClick = { vm.editAndResend(msg.messageId, et) { if (editFor == msg) editFor = null } }, enabled = et.isNotBlank() && !isGenerating && !savingAgent) { Text("保存并重发") }
                } else {
                    TextButton(onClick = { vm.editMessage(msg.messageId, et); editFor = null }, enabled = et.isNotBlank()) { Text("保存") }
                }
            },
            dismissButton = {
                Row {
                    if (msg.isUser) {
                        TextButton(onClick = { vm.editMessage(msg.messageId, et); editFor = null }, enabled = et.isNotBlank()) { Text("仅保存") }
                    }
                    TextButton(onClick = { editFor = null }) { Text("取消") }
                }
            },
        )
    }
    // P1 修复：消息删除接入确认框（对齐 P0-6「删除必确认」标准）。
    deleteMsgFor?.let { m ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除消息",
            description = "消息将被删除。删除后 5 秒内可通过撤销条恢复。",
            onConfirm = { vm.deleteMessage(m.messageId); deleteMsgFor = null },
            onDismiss = { deleteMsgFor = null },
        )
    }
    // P0 修复：it2 = it2 是笔误（状态永不更新，插入按钮恒禁用）→ it2 = it，插入消息功能复活。
    insertAfter?.let { msg -> var it2 by remember { mutableStateOf("") }; AlertDialog(onDismissRequest = { insertAfter = null }, title = { Text("插入用户消息", style = MaterialTheme.typography.titleSmall) }, text = { OutlinedTextField(value = it2, onValueChange = { it2 = it }, minLines = 2, modifier = Modifier.fillMaxWidth()) }, confirmButton = { TextButton(onClick = { vm.insertUserMessage(msg.position, it2); insertAfter = null }, enabled = it2.isNotBlank()) { Text("插入") } }, dismissButton = { TextButton(onClick = { insertAfter = null }) { Text("取消") } }) }
    // P1-6：版本弹窗加内容预览/时间 + 可滚动。
    versionsFor?.let { msg -> var vs by remember { mutableStateOf<List<ChatViewModel.VersionUi>?>(null) }; LaunchedEffect(Unit) { vm.loadVersions(msg.messageId, msg.versionId) { vs = it } }; AlertDialog(onDismissRequest = { versionsFor = null }, title = { Text("消息版本", style = MaterialTheme.typography.titleSmall) }, text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { (vs ?: emptyList()).forEach { v -> TextButton(onClick = { vm.switchVersion(msg.messageId, v.id); versionsFor = null }, enabled = !v.current, modifier = Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth()) { Text((if (v.current) "● " else "○ ") + v.label + (if (v.time > 0) " · ${relativeTime(v.time)}" else "") + if (v.current) "（当前）" else "", style = MaterialTheme.typography.labelMedium, color = if (v.current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()); Text(v.content.take(40).ifBlank { "（空）" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.fillMaxWidth()) } } } } }, confirmButton = {}, dismissButton = { TextButton(onClick = { versionsFor = null }) { Text("关闭") } }) }

    // T-TOOLS：搜索注入对话框
    if (showSearchDialog) {
        SearchInjectDialog(
            services = searchServices,
            container = container,
            conversationId = conversationId, // AR-28：tool_run 会话归属（原 null=删除会话不覆盖，审计闭环缺口）
            onDismiss = { showSearchDialog = false },
            onInjected = { text ->
                vm.stageSearch(text)
                showSearchDialog = false
            },
        )
    }
    viewSearchContext.let { show ->
        if (show) {
            AlertDialog(
                onDismissRequest = { viewSearchContext = false },
                title = { Text("手动搜索结果") },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        Text("仅用于下一条新消息的生成。消息保存后即移除，停止、失败也不复用。编辑重发、继续、重生成和重试均不携带。")
                        Text(searchContext?.text.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { TextButton(onClick = { viewSearchContext = false }) { Text("关闭") } },
            )
        }
    }

    // T-CONFARCH UI：对话设置右侧滑出面板
    ConversationSettingsPanel(
        visible = showSettings,
        onDismiss = { showSettings = false },
        mode = mode,
        onSetMode = { vm.setMode(it) },
        modelOptions = modelOptions,
        currentModelId = currentModelId,
        onSetModel = { vm.setModelConfig(it) },
        reasoningLevel = reasoningLevel,
        onSetReasoningLevel = { vm.setReasoningLevel(it) },
        temperature = temperature,
        onSetTemperature = { vm.setTemperatureOverride(it) },
        statsLine = lastStatsLine,
        onOpenModelEdit = { id -> showSettings = false; onOpenModelEdit(id) },
        onOpenPersona = { showSettings = false; onOpenPersona() },
        // AR-27b：会话级 Agent 绑定选择器（specs/07 §3.2）
        agentOptions = allAgents.map { it.id to it.name },
        currentAgentId = agentBinding,
        onSetAgent = { vm.setAgentBinding(it) },
        agentChangeEnabled = !isGenerating && !savingAgent,
    )

    // P1-8：分支面板可滚动 + 重命名/删除入口。
    if (showBranches) { ModalBottomSheet(onDismissRequest = { showBranches = false }) { Column(Modifier.padding(bottom = RSpacing.x6).verticalScroll(rememberScrollState())) {
        Text("分支", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH))
        branches.forEach { b -> Row(Modifier.fillMaxWidth().clickable { vm.switchBranch(b.id); showBranches = false }.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x2), verticalAlignment = Alignment.CenterVertically) {
            Text(if (b.active) "●" else "○", style = MaterialTheme.typography.titleMedium, color = if (b.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.padding(horizontal = RSpacing.x2)); Text(b.name + if (b.isMain) " · 主线" else "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { renameBranchFor = b }) { Icon(Icons.Filled.Edit, contentDescription = "重命名分支", modifier = Modifier.height(18.dp)) }
            if (!b.isMain && !b.active) { IconButton(onClick = { deleteBranchFor = b }) { Icon(Icons.Filled.Delete, contentDescription = "删除分支", modifier = Modifier.height(18.dp)) } }
        } }
    } } }

    renameBranchFor?.let { b ->
        var name by remember(b.id) { mutableStateOf(b.name) }
        AlertDialog(
            onDismissRequest = { renameBranchFor = null },
            title = { Text("重命名分支", style = MaterialTheme.typography.titleSmall) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) { vm.renameBranch(b.id, name.trim()); renameBranchFor = null } }, enabled = name.isNotBlank()) { Text("保存") } },
            dismissButton = { TextButton(onClick = { renameBranchFor = null }) { Text("取消") } },
        )
    }
    deleteBranchFor?.let { b ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除分支",
            description = "分支「${b.name}」的消息排列将被删除（消息与版本本身保留，其它分支不受影响）。",
            onConfirm = { vm.deleteBranch(b.id); deleteBranchFor = null },
            onDismiss = { deleteBranchFor = null },
        )
    }

    if (showContext) { ModalBottomSheet(onDismissRequest = { showContext = false }) { Column(Modifier.padding(bottom = RSpacing.x6)) {
        Text("上下文面板（只读）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH))
        Text("共 ${contextRows?.size ?: 0} 条 · ${contextRows?.sumOf { it.tokens } ?: 0} tok（估算）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH))
        contextStatsLine?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
        Spacer(Modifier.height(RSpacing.x2))
        LazyColumn(Modifier.fillMaxWidth().height(400.dp)) { items(contextRows.orEmpty(), key = { it.position }) { r -> Column(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1)) { Text("#${r.position} ${r.role} · ${r.tokens} tok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary); Text(r.preview, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }; HorizontalDivider(color = MaterialTheme.colorScheme.outline) } }
    } } }

    // P1-9：Inspector 可滚动 + 截断明细/构建时间显示。
    if (showInspector) { ModalBottomSheet(onDismissRequest = { showInspector = false }) { Column(Modifier.padding(bottom = RSpacing.x6).verticalScroll(rememberScrollState())) {
        Text("Prompt Inspector", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH))
        val ins = inspectorData
        if (ins == null) { Text("还没有构建记录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
        else { Text("上次构建：${if (ins.builtAt > 0) relativeTime(ins.builtAt) else "未知"} · ${ins.totalTokens}/${ins.budget} tok", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH))
            ins.modules.forEach { m ->
                Text("· ${m.title} — ${m.tokens} tok" + if (m.truncated) "（截断）" else "", style = MaterialTheme.typography.labelSmall, color = if (m.truncated) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH))
                // T-HITVIS：命中明细（世界书哪条/记忆哪条/知识段落）
                m.details.forEach { d ->
                    Text("    ⁍ $d", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = RSpacing.screenH, end = RSpacing.screenH))
                }
            }
            if (ins.truncations.isNotEmpty()) {
                Text("截断明细（${ins.truncations.size}）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1))
                ins.truncations.forEach { t -> Text("· $t", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
            }
            Text("最终发送（节选）", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = RSpacing.screenH))
            ins.finalMessages.takeLast(6).forEach { (role, content) -> Text("[$role] ${content.take(200)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = RSpacing.screenH)) }
        }
    } } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    msg: ChatUiMessage,
    onRegenerate: (() -> Unit)? = null,
    showActions: Boolean = false,
    onCopy: (() -> Unit)? = null,
    onContinue: (() -> Unit)? = null,
    avatarUri: String? = null,
    posRecorder: ((String, Float, Float) -> Unit)? = null,
    highlighted: Boolean = false,
    versionSwitch: ((Int) -> Unit)? = null,
    versionLabel: String? = null,
    regenerating: Boolean = false,
    onOpenCanvas: (() -> Unit)? = null,
    reasoningDurationMs: Long? = null, // A1-P1-3：推理耗时实测（仅本次生成）
    citationLookup: ((String) -> ai.roleplay.ui.components.rendering.CitationOutcome)? = null, // N-3b-2+AR-2 残余：JSX 引用校验三态（主聊天界面注入）
    messageScope: ai.roleplay.ui.components.rendering.MessageScope? = null, // N-4-2：消息作用域状态（控件受控接线）
    onFormSubmit: ((Map<String, Any?>) -> Unit)? = null, // 表单批：提交处理器（null=submit 禁用态）
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit,
) {
    // 批次3阶段1：气泡圆角取令牌。
    val shape = RoundedCornerShape(topStart = RRadii.bubble, topEnd = RRadii.bubble, bottomStart = if (msg.isUser) RRadii.bubble else RRadii.bubbleTail, bottomEnd = if (msg.isUser) RRadii.bubbleTail else RRadii.bubble)
    val dotColor = speakerColor(msg.speakerName ?: msg.speakerType.name)
    val name = msg.speakerName ?: speakerLabel(msg.speakerType)
    Column(Modifier.fillMaxWidth()) {
    Row(
        modifier.fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
            .onGloballyPositioned { coords ->
                posRecorder?.invoke(msg.id, coords.positionInWindow().y, coords.size.height.toFloat())
            }
            .padding(horizontal = 2.dp),
        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 3.dp)) {
                // 批次2 T-AVATAR：8dp 色点升级为 24dp 圆形头像（无图回退强调色+首字）。
                if (!msg.isUser) { ai.roleplay.ui.components.AvatarImage(avatarUri, name, ai.roleplay.ui.theme.RLayout.avatar24, dotColor); Spacer(Modifier.width(6.dp)) }
                Text(if (msg.isUser) relativeTime(msg.time) else name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // T-LOCK：锁定消息头部图钉标识。
                if (!msg.isUser && msg.locked) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.PushPin, contentDescription = "已锁定", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                }
                // P2-3：去掉二次降透明，浅色下时间戳不再几乎不可见。
                if (!msg.isUser) { Spacer(Modifier.width(6.dp)); Text(relativeTime(msg.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            @Composable
            fun MsgContent() {
                Column {
                    if (!msg.reasoning.isNullOrEmpty()) { ReasoningBlock(msg.reasoning, msg.partial && msg.content.isEmpty(), reasoningDurationMs); Spacer(Modifier.height(6.dp)) }
                    // 批次1：用户消息可选中复制（与 AI 侧对齐）。
                    if (msg.content.isNotEmpty()) SelectionContainer {
                        if (msg.isUser) {
                            Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        } else {
                            // 位置会随插入改变；流式临时输出不能与旧版本或另一条流共享折叠状态。
                            val seed = if (regenerating || msg.versionId.isEmpty()) {
                                remember { "stream:${UUID.randomUUID()}" }
                            } else "chat:${msg.messageId}:${msg.versionId}"
                            ai.roleplay.ui.components.rendering.FoldableMarkdown(
                                msg.content, seed, citationLookup = citationLookup,
                                messageScope = messageScope, onFormSubmit = onFormSubmit,
                            )
                        }
                    }
                    if (msg.partial && msg.content.isEmpty() && msg.reasoning.isNullOrEmpty()) { Text(if (regenerating) "正在重新生成中……" else "生成中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    msg.statsLine?.let { Spacer(Modifier.height(4.dp)); Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    // 版本箭头（ChatGPT 式）：多版本 AI 消息快速切换 ‹ n/N ›
                    if (versionSwitch != null && !msg.isUser && msg.versionCount > 1) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "‹",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { versionSwitch(-1) }
                                    .padding(horizontal = 12.dp, vertical = 0.dp),
                            )
                            if (versionLabel != null) {
                                Text(versionLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp))
                            }
                            Text(
                                "›",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { versionSwitch(1) }
                                    .padding(horizontal = 12.dp, vertical = 0.dp),
                            )
                        }
                    }
                    // 批次1：已落库的中断消息显式标记 + 行内重新生成。
                    if (msg.partial && msg.id != "streaming" && !msg.isUser) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("生成已中断", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            if (onRegenerate != null) {
                                TextButton(onClick = onRegenerate) { Text("重新生成", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }
            if (msg.isUser) {
                // 用户消息：保留气泡（P3-13 深色不用投影）。
                val bubbleShadowAlpha = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) 0.1f else 0f
                // 视觉审查点4：用户气泡改 primaryContainer 浅底+onSurface 字+发丝线边
                // （原 coral 实底+深字对比低；对齐 ChatGPT/Gemini 浅底用户气泡范式）
                Box(
                    Modifier.widthIn(max = 300.dp)
                        .shadow(1.dp, shape, ambientColor = Color.Black.copy(alpha = bubbleShadowAlpha), spotColor = Color.Black.copy(alpha = bubbleShadowAlpha))
                        .background(if (highlighted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer, shape)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    MsgContent()
                }
            } else {
                // T-VIS2 去气泡化：AI 消息全宽文档流直排（ChatGPT 范式/任务书既定决策），缩进对齐头像后的名字。
                Box(
                    Modifier.fillMaxWidth()
                        .then(if (highlighted) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), RoundedCornerShape(8.dp)) else Modifier)
                        .padding(start = 30.dp, top = 2.dp, end = 4.dp, bottom = 6.dp)
                ) {
                    MsgContent()
                }
            }
        }
    }
    // 批次2：最后一条 AI 消息常驻动作行（ChatGPT 式：复制/重新生成/继续）。
    if (showActions && !msg.isUser) {
        // A1-P0-1【O 实机】：ChatGPT 动作行=图标化紧凑行（左起、间距~45dp），每条 AI 消息常驻
        Row(Modifier.fillMaxWidth().padding(start = 30.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onCopy != null) ActionIconButton(Icons.Filled.ContentCopy, "复制", onCopy)
            if (onRegenerate != null) ActionIconButton(Icons.Filled.Refresh, "重新生成", onRegenerate)
            if (onContinue != null) ActionIconButton(Icons.Filled.PlayArrow, "继续生成", onContinue)
            if (onOpenCanvas != null) ActionIconButton(Icons.Filled.OpenInNew, "在画布中打开", onOpenCanvas)
        }
    }
    }
}

// 批次2：常驻动作行的紧凑按钮。
@Composable
private fun ActionIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(34.dp)) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun ReasoningBlock(reasoning: String, startExpanded: Boolean, durationMs: Long? = null) {
    // A1-P1-3：推理结束自动折叠（startExpanded true→false 时 remember 重初始化；手动展开态不受扰动）
    var expanded by remember(startExpanded) { mutableStateOf(startExpanded) }
    val secs = durationMs?.let { (it + 999) / 1000 }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(RSpacing.x2)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
            Box(Modifier.width(3.dp).height(14.dp).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(6.dp))
            Text(
                (if (expanded) "▾ " else "▸ ") + "思考过程" + when {
                    secs != null -> " · ${secs}s"      // 耗时仅 VM 实测；历史消息不编造
                    startExpanded -> " · 思考中…"       // 推理流进行中
                    else -> ""
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            // A1-P1-3：展开限高+卡内滚动（与折叠 UX 先例一致），长推理不撑爆列表项
            Text(
                reasoning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = RSpacing.x2, top = RSpacing.x1).heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            )
        }
    }
}

// 批次3阶段1：菜单项改标准样式（Material 图标 + 文字），废弃 emoji。
@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit, danger: Boolean = false) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(RSpacing.x3))
            Text(text, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        }
    }
}

// ================= T-TOOLS：搜索注入对话框 =================

@Composable
private fun SearchInjectDialog(
    services: List<ToolServiceEntity>,
    container: AppContainer,
    conversationId: String?, // AR-28：tool_run 会话归属
    onDismiss: () -> Unit,
    onInjected: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf(services.firstOrNull()?.id) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("联网搜索") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; error = null },
                    label = { Text("搜索内容") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (services.isEmpty()) {
                    Text("暂无可用搜索服务。到 设置 → 工具服务 添加。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (services.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        services.forEach { s ->
                            FilterChip(
                                selected = selectedId == s.id,
                                onClick = { selectedId = s.id },
                                label = { Text(s.name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val s = services.firstOrNull { it.id == selectedId } ?: return@Button
                    val q = query.trim()
                    if (q.isEmpty()) return@Button
                    running = true; error = null
                    scope.launch {
                        val key = withContext(Dispatchers.IO) {
                            s.apiKeyEnc?.let { runCatching { container.secretCipher.decrypt(it) }.getOrNull() }
                        }
                        // W0-10：tool_run 生命周期记录（此前零写入）；AR-28：会话归属+IO 线程安全（startToolRun/handle 已 suspend+IO）
                        val handle = container.toolDao.startToolRun(
                            conversationId = conversationId, messageId = null, serviceId = s.id,
                            kind = "search", toolName = s.name,
                            argsJson = JSONObject().put("query", q).toString(),
                        )
                        handle.running()
                        val outcome = try {
                            SearchExecutor().execute(s, key, q)
                        } catch (ce: CancellationException) {
                            handle.cancelled(); throw ce
                        }
                        if (outcome is SearchOutcome.Success) {
                            handle.success(JSONObject().put("count", outcome.results.size).put("durationMs", outcome.durationMs).toString())
                        } else {
                            handle.failure((outcome as SearchOutcome.Failure).message)
                        }
                        running = false
                        when (outcome) {
                            is SearchOutcome.Success -> {
                                if (outcome.results.isEmpty()) {
                                    error = "没有返回结果"
                                } else {
                                    val text = outcome.results.mapIndexed { i, r ->
                                        "${i + 1}. ${r.title}\n   ${r.url}\n   ${r.snippet}"
                                    }.joinToString("\n")
                                    if (text.length > MAX_SEARCH_CHARS) {
                                        error = "搜索结果超过 $MAX_SEARCH_CHARS 字符，未加入消息。请缩小搜索范围。"
                                    } else onInjected(text)
                                }
                            }
                            is SearchOutcome.Failure -> error = outcome.message
                        }
                    }
                },
                enabled = query.isNotBlank() && services.isNotEmpty() && !running,
            ) { Text(if (running) "搜索中…" else "搜索") }
        },
        dismissButton = { TextButton(onClick = { if (!running) onDismiss() }) { Text("取消") } },
    )
}

/** 视觉审查修复：按天分组的 key（当天 0 点毫秒）。 */
internal fun dayKeyOf(ts: Long): Long {
    if (ts <= 0) return -1
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = ts
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

/** 日期分隔标签：今天/昨天/MM-dd。 */
internal fun dayLabel(ts: Long): String {
    val key = dayKeyOf(ts)
    val today = dayKeyOf(System.currentTimeMillis())
    return when (key) {
        today -> "今天"
        today - 86400000L -> "昨天"
        else -> java.text.SimpleDateFormat("MM-dd", java.util.Locale.US).format(java.util.Date(key))
    }
}

/**
 * 版本页码标签：{上一页}/{当前}/{下一页}（端点省略）。例：1/2 → "1/2"；2/2 → "1/2"；2/3 → "1/2/3"。
 * 纯函数（真机曾暴露 `${'$'}` 转义误用输出字面量 bug——转义模式只适用于原始字符串，勿过度套用）。
 */
internal fun versionPageLabel(cur: Int, total: Int): String = buildString {
    if (cur > 1) append("${cur - 1}/")
    append(cur)
    if (cur < total) append("/${cur + 1}")
}

@Composable
private fun DaySeparator(ts: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = RSpacing.x2), horizontalArrangement = Arrangement.Center) {
        Text(
            dayLabel(ts),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
