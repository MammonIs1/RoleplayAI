package ai.roleplay.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.data.db.entity.ModelConfigEntity
import ai.roleplay.data.db.entity.ProviderEntity
import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.data.provider.ReasoningSpecs
import ai.roleplay.di.AppContainer
import ai.roleplay.core.model.ModelVendor
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class ProviderUi(
    val id: String, val name: String, val baseUrl: String,
    val protocol: String, val hasKey: Boolean, val enabled: Boolean,
    val keyMask: String, val modelCount: Int = 0,
)

data class ModelConfigUi(
    val id: String, val name: String, val model: String, val providerName: String,
    val providerId: String, val sortOrder: Int = 0,
    val spec: ReasoningSpecs.Spec = ReasoningSpecs.NONE,
    val configuredLevel: String? = null,
)

data class ProvidersUiState(
    val providers: List<ProviderUi> = emptyList(),
    val modelConfigs: List<ModelConfigUi> = emptyList(),
    val loading: Boolean = true,
)

/** 模型提供商管理 VM：列表页与详情页共用。Key 经 Keystore 加密存储，界面只显掩码。 */
class ProvidersViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ProvidersUiState())
    val state = _state.asStateFlow()

    private val _testResult = MutableStateFlow<String?>(null)
    val testResult = _testResult.asStateFlow()

    // ---- 动态拉取模型列表（OpenAI 兼容，origin/路径双端点，见 OpenAiCompatProvider） ----
    private val _fetchedModels = MutableStateFlow<List<String>?>(null)
    val fetchedModels = _fetchedModels.asStateFlow()

    private val _loadingModels = MutableStateFlow(false)
    val loadingModels = _loadingModels.asStateFlow()

    private val _fetchError = MutableStateFlow<String?>(null)
    val fetchError = _fetchError.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            runCatching {
            withContext(Dispatchers.IO) {
                val providers = container.providerDao.allProviders().map { p ->
                    ProviderUi(
                        p.id, p.name, p.baseUrl, p.protocol, p.apiKeyEnc != null, p.enabled,
                        p.apiKeyEnc?.let { container.secretCipher.mask(it, true) } ?: "未配置",
                        container.providerDao.modelConfigsOf(p.id).size,
                    )
                }
                val providerNames = container.providerDao.allProviders().associate { it.id to it.name }
                val configs = container.providerDao.allModelConfigs().map { c ->
                    ModelConfigUi(
                        c.id, c.name.ifBlank { c.model }, c.model,
                        providerNames[c.providerId] ?: "?",
                        c.providerId, c.sortOrder,
                        ReasoningSpecs.fromCapabilities(c.capabilitiesJson, c.model),
                        runCatching { JSONObject(c.capabilitiesJson).optString("reasoning_level", "") }
                            .getOrNull()?.ifEmpty { null },
                    )
                }
                _state.update { ProvidersUiState(providers, configs, false) }
            }
            }.onFailure { e -> android.util.Log.e("ProvidersVM", "刷新失败", e) }
        }
    }

    fun saveProvider(
        id: String?, name: String, baseUrl: String, protocol: String,
        keyInput: String?, enabled: Boolean,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val existing = id?.let { container.providerDao.getProvider(it) }
                val apiKeyEnc = when {
                    keyInput.isNullOrBlank() -> existing?.apiKeyEnc
                    else -> container.secretCipher.encrypt(keyInput)
                }
                val __provEntity = ProviderEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        name = name, baseUrl = baseUrl, protocol = protocol,
                        apiKeyEnc = apiKeyEnc, defaultModel = existing?.defaultModel,
                        timeoutMs = existing?.timeoutMs ?: 60000,
                        maxRetries = existing?.maxRetries ?: 2,
                        concurrency = existing?.concurrency ?: 4,
                        // P1-33：编辑保存保留原有 headers/extraParams，不再被默认值重置。
                        headersJson = existing?.headersJson ?: "{}",
                        extraParamsJson = existing?.extraParamsJson ?: "{}",
                        enabled = enabled, createdAt = existing?.createdAt ?: now, updatedAt = now,
                    )
                // CASCADE 安全：编辑已有供应商必须走 UPDATE（REPLACE 会级联删除模型配置）
                if (existing != null) container.providerDao.updateProvider(__provEntity) else container.providerDao.upsertProvider(__provEntity)
            }
            refresh()
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.providerDao.deleteProvider(id) }
            refresh()
        }
    }

    fun saveModelConfig(id: String?, name: String, providerId: String, model: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val existing = id?.let { container.providerDao.getModelConfig(it) }
                container.providerDao.upsertModelConfig(
                    ModelConfigEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        name = name, providerId = providerId, model = model,
                        paramsJson = existing?.paramsJson ?: "{}",
                        capabilitiesJson = existing?.capabilitiesJson ?: "{}",
                        fallbackConfigId = existing?.fallbackConfigId,
                        sortOrder = existing?.sortOrder ?: 0,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    ),
                )
            }
            refresh()
        }
    }

    fun deleteModelConfig(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.providerDao.deleteModelConfig(id) }
            refresh()
        }
    }

    fun testModelConfig(id: String) {
        viewModelScope.launch {
            _testResult.value = "测试中…"
            val r = withContext(Dispatchers.IO) { container.providerRouter.testConnection(id) }
            _testResult.value = if (r.success) {
                "连接成功 · ${r.latencyMs}ms · 返回：${r.snippet}"
            } else {
                "连接失败：${r.error}"
            }
        }
    }

    fun fetchModels(providerId: String) {
        viewModelScope.launch {
            _loadingModels.value = true
            _fetchError.value = null
            _fetchedModels.value = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val p = container.providerDao.getProvider(providerId) ?: error("供应商不存在")
                    val key = p.apiKeyEnc?.let { container.secretCipher.decrypt(it) } ?: ""
                    OpenAiCompatProvider(p.baseUrl, key).listModels()
                }
            }
            result.fold(
                onSuccess = { _fetchedModels.value = it },
                onFailure = { _fetchError.value = it.message ?: it.javaClass.simpleName },
            )
            _loadingModels.value = false
        }
    }

    fun existingModelsOf(providerId: String): Set<String> =
        _state.value.modelConfigs.filter { it.providerId == providerId }.map { it.model }.toSet()

    /**
     * 拉取确认：插入缺失项；checkedFirst=true 时按「已选在前、其余在后」写入 sortOrder（手动模式）。
     */
    fun addFetchedModels(providerId: String, modelIds: List<String>, checkedFirst: Boolean) {
        viewModelScope.launch {
            val finalOrder: List<String>? = withContext(Dispatchers.IO) {
                val existing = container.providerDao.allModelConfigs()
                    .filter { it.providerId == providerId }
                    .map { it.model }.toSet()
                val now = System.currentTimeMillis()
                modelIds.filter { it !in existing }.forEach { m ->
                    container.providerDao.upsertModelConfig(
                        ModelConfigEntity(
                            id = UUID.randomUUID().toString(),
                            name = m, providerId = providerId, model = m,
                            fallbackConfigId = null,
                            createdAt = now,
                        ),
                    )
                }
                if (checkedFirst) {
                    val providerModels = container.providerDao.modelConfigsOf(providerId)
                    val byModel = providerModels.associateBy { it.model }
                    // 已选在前（保持拉取顺序），未选在后（名称序）
                    val checked = modelIds.mapNotNull { byModel[it] }.sortedBy { it.model.lowercase() }
                    val rest = providerModels.filter { it.model !in modelIds.toSet() }
                        .sortedBy { it.model.lowercase() }
                    (checked + rest).map { it.id }
                } else {
                    null
                }
            }
            finalOrder?.let { ids ->
                withContext(Dispatchers.IO) {
                    ids.forEachIndexed { i, id -> container.providerDao.updateSortOrder(id, i + 1) }
                }
                // 校验回读；执行结果反馈到详情页结果卡
                val check = withContext(Dispatchers.IO) { container.providerDao.modelConfigsOf(providerId) }
                    .sortedBy { it.sortOrder }
                val ok = check.map { it.id } == ids
                _testResult.value = if (ok) {
                    "已按「勾选优先」排序 ${ids.size} 个模型（未勾选的已沉底，切到详情页列表可继续拖动微调）"
                } else {
                    "「勾选优先」写入异常，请重试（实际顺序：${check.take(3).map { it.sortOrder }}）"
                }
            }
            refresh()
        }
    }

    /** 全参数保存（模型编辑页）。 */
    fun updateModelFull(
        configId: String,
        name: String,
        paramsJson: String,
        capabilitiesJson: String,
        fallbackConfigId: String?,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val cfg = container.providerDao.getModelConfig(configId) ?: return@withContext
                container.providerDao.upsertModelConfig(
                    cfg.copy(
                        name = name,
                        paramsJson = paramsJson,
                        capabilitiesJson = capabilitiesJson,
                        fallbackConfigId = fallbackConfigId,
                    ),
                )
            }
            refresh()
        }
    }

    /** 拖动排序：按展示顺序写入 sortOrder（>0 = 手动模式），250ms 防抖批量落库保证拖动丝滑。 */
    private var reorderJob: kotlinx.coroutines.Job? = null
    private var pendingOrder: List<String>? = null

    fun reorderModels(orderedIds: List<String>) {
        pendingOrder = orderedIds
        reorderJob?.cancel()
        reorderJob = viewModelScope.launch {
            kotlinx.coroutines.delay(250)
            val ids = pendingOrder ?: return@launch
            withContext(Dispatchers.IO) {
                ids.forEachIndexed { i, id ->
                    container.providerDao.updateSortOrder(id, i + 1)
                }
            }
            refresh()
        }
    }

    /** 恢复厂商自动排序（sortOrder 归零）。 */
    fun resetModelOrder(providerId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.providerDao.modelConfigsOf(providerId).forEach {
                    container.providerDao.updateSortOrder(it.id, 0)
                }
            }
            refresh()
        }
    }

    /** 进入手动模式：以当前厂商分组顺序为基础写入 sortOrder。 */
    fun enableManualOrder(providerId: String) {
        val ordered = vendorGrouped(_state.value.modelConfigs.filter { it.providerId == providerId })
        reorderModels(ordered.map { it.id })
    }

    private fun vendorGrouped(models: List<ModelConfigUi>): List<ModelConfigUi> =
        models
            .groupBy { ModelVendor.of(it.model) }
            .toSortedMap(compareBy<String> { it == "其他" }.thenBy { it.lowercase() })
            .flatMap { (_, list) -> list.sortedBy { it.model.lowercase() } }

    /** 思考档位写入模型配置（capabilitiesJson.reasoning_level）。 */
    fun saveReasoningLevel(configId: String, level: String?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val cfg = container.providerDao.getModelConfig(configId) ?: return@withContext
                val caps = runCatching { JSONObject(cfg.capabilitiesJson) }
                    .getOrDefault(JSONObject())
                if (level == null) caps.remove("reasoning_level") else caps.put("reasoning_level", level)
                container.providerDao.upsertModelConfig(cfg.copy(capabilitiesJson = caps.toString()))
            }
            refresh()
        }
    }

    // ---- 思考档位实测探测（用户可选，逐个或批量） ----

    data class ProbeProgress(
        val total: Int,
        val done: Int,
        val current: String,
        val results: List<Triple<String, List<String>, String>> = emptyList(), // model, levels, status
        val finished: Boolean = false,
    ) {
        internal var _cancelled: java.util.concurrent.atomic.AtomicBoolean? = null
    }

    private val _probeProgress = MutableStateFlow<ProbeProgress?>(null)
    val probeProgress = _probeProgress.asStateFlow()

    private var activeProbeProvider: ai.roleplay.data.provider.OpenAiCompatProvider? = null

    fun cancelProbe() {
        _probeProgress.value?._cancelled?.let { it.set(true) }
        activeProbeProvider?.cancel() // 取消进行中的 HTTP 请求，立即生效
    }

    fun probeReasoningLevels(providerId: String, modelIds: List<String>) {
        if (modelIds.isEmpty()) return
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        _probeProgress.value = ProbeProgress(modelIds.size, 0, "", emptyList()).also { it._cancelled = cancelled }
        viewModelScope.launch {
            val baseUrlKey = withContext(Dispatchers.IO) {
                val p = container.providerDao.getProvider(providerId)
                if (p == null || !p.enabled) null
                else p.baseUrl to (p.apiKeyEnc?.let { container.secretCipher.decrypt(it) } ?: "")
            }
            val results = mutableListOf<Triple<String, List<String>, String>>()
            if (baseUrlKey == null) {
                // P1-29：停用/不存在的供应商给出明确提示，不再 0 结果静默。
                _testResult.value = "供应商已停用或不存在，无法探测"
                _probeProgress.value = ProbeProgress(modelIds.size, 0, "", results, finished = true)
                return@launch
            }
            val (baseUrl, apiKey) = baseUrlKey
            val prober = ai.roleplay.data.provider.ReasoningProber()
            var done = 0
            val isCancelled = { _probeProgress.value?._cancelled?.get() ?: false }
            for (id in modelIds) {
                if (cancelled.get()) break
                val cfg = withContext(Dispatchers.IO) { container.providerDao.getModelConfig(id) }
                if (cfg == null) { done++; continue }
                _probeProgress.value = ProbeProgress(modelIds.size, done, cfg.model, results.toList()).also { it._cancelled = cancelled }
                val probeProvider = ai.roleplay.data.provider.OpenAiCompatProvider(baseUrl, apiKey)
                activeProbeProvider = probeProvider
                val r = withContext(Dispatchers.IO) {
                    prober.probe(baseUrl, apiKey, cfg.model, isCancelled = isCancelled)
                }
                activeProbeProvider = null
                // 写入探测结果：supported 档位 + effort 参数；空 → none
                withContext(Dispatchers.IO) {
                    val caps = runCatching { JSONObject(cfg.capabilitiesJson) }.getOrDefault(JSONObject())
                    caps.put("reasoning_param", "reasoning_effort")
                    caps.put("reasoning_levels", org.json.JSONArray(r.supported))
                    if (r.supported.isEmpty()) {
                        caps.put("reasoning_mode", "none")
                    } else if (caps.optString("reasoning_mode", "").isEmpty()) {
                        caps.put("reasoning_mode", "effort")
                    }
                    container.providerDao.upsertModelConfig(cfg.copy(capabilitiesJson = caps.toString()))
                }
                results += Triple(cfg.model, r.supported, if (r.status == "ok") "ok" else r.status)
                done++
                _probeProgress.value = ProbeProgress(modelIds.size, done, cfg.model, results.toList()).also { it._cancelled = cancelled }
            }
            refresh()
            _probeProgress.value = ProbeProgress(done = done, total = modelIds.size, current = "", results = results.toList(), finished = true).also { it._cancelled = cancelled }
        }
    }
}

class ProvidersViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        ProvidersViewModel(container) as T
}

/** 模型提供商列表页（从设置首页进入；点卡片进入详情页）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ProvidersScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenStats: () -> Unit,
) {
    val vm: ProvidersViewModel = viewModel(factory = ProvidersViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    ai.roleplay.ui.components.RefreshOnResume { vm.refresh() }
    var providerDialog by remember { mutableStateOf<String?>(null) } // null=关, ""=新建, id=编辑

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("模型提供商") },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenStats) {
                        Icon(Icons.Filled.BarChart, contentDescription = "调用统计")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { providerDialog = "" },
                containerColor = MaterialTheme.colorScheme.primary, // P2-1：跟随主题强调色
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "添加供应商")
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            if (state.providers.isEmpty() && !state.loading) {
                item {
                    Text(
                        "暂无供应商。添加一个 OpenAI 兼容供应商（DeepSeek/Kimi/OpenRouter/NVIDIA 等），进入详情页拉取模型列表。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.providers, key = { it.id }) { p ->
                Card(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    // P0-7：长按进编辑态（此前 providerDialog 编辑态从未被触发，对话框内删除按钮恒不可达）。
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        onClick = { onOpenDetail(p.id) },
                        onLongClick = { providerDialog = p.id },
                    ),
                ) {
                    Column(Modifier.padding(RSpacing.x4)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(
                                if (p.enabled) "已启用" else "已停用",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (p.enabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(RSpacing.x1))
                        Text(
                            p.baseUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis, // P2-15
                        )
                        Text(
                            "模型 ${p.modelCount} · Key ${if (p.hasKey) p.keyMask else "未配置"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(RSpacing.listEnd)) }
        }
    }

    if (providerDialog != null) {
        val editing = providerDialog?.let { id -> state.providers.firstOrNull { it.id == id } }
        ProviderDialog(
            editing = editing,
            onDismiss = { providerDialog = null },
            onSave = { id, name, baseUrl, protocol, key, enabled ->
                vm.saveProvider(id, name, baseUrl, protocol, key, enabled)
                providerDialog = null
            },
            onDelete = { id ->
                vm.deleteProvider(id)
                providerDialog = null
            },
        )
    }
}

/** 供应商协议选项（与 ProviderRouter.newProvider 的 protocol 分支一致）。 */
internal val ProtocolOptions = listOf(
    "openai_compat" to "OpenAI 兼容",
    "codex" to "Codex (Responses)",
    "gemini" to "Gemini",
    "anthropic" to "Anthropic",
)

/** 按协议给出 Base URL 填写提示。 */
internal fun baseUrlLabel(protocol: String): String = when (protocol) {
    "codex" -> "API Base URL（Codex/Responses，填到 /v1，如 https://host/v1）"
    "gemini" -> "API Base URL（Gemini）"
    "anthropic" -> "API Base URL（Anthropic）"
    else -> "API Base URL（OpenAI 兼容）"
}

/** 协议选择器（新建/编辑供应商对话框共用）。 */
@Composable
internal fun ProtocolSelector(selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
        Text(
            "协议",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            ProtocolOptions.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label, style = MaterialTheme.typography.bodySmall) },
                )
            }
        }
    }
}

@Composable
private fun ProviderDialog(
    editing: ProviderUi?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, String?, Boolean) -> Unit,
    onDelete: (String) -> Unit,
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var baseUrl by remember { mutableStateOf(editing?.baseUrl ?: "https://api.deepseek.com/v1") }
    var key by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(editing?.enabled ?: true) }
    var protocol by remember { mutableStateOf(editing?.protocol?.ifBlank { "openai_compat" } ?: "openai_compat") }
    var confirmDel by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "添加供应商" else "编辑供应商") },
        text = {
            // P1-26：小屏/键盘下可滚动。
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("名称") }, singleLine = true,
                )
                ProtocolSelector(protocol) { protocol = it }
                OutlinedTextField(
                    value = baseUrl, onValueChange = { baseUrl = it },
                    label = { Text(baseUrlLabel(protocol)) }, singleLine = true,
                )
                OutlinedTextField(
                    value = key, onValueChange = { key = it },
                    label = {
                        Text(if (editing?.hasKey == true) "API Key（留空保留原值，加密存储）" else "API Key（加密存储）")
                    },
                    singleLine = true,
                    // P1-32：密码掩码 + 密码键盘 + 一键清除。
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        if (key.isNotEmpty()) {
                            IconButton(onClick = { key = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "清除")
                            }
                        }
                    },
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Text("启用", style = MaterialTheme.typography.bodyMedium)
                }
                if (editing != null) {
                    TextButton(onClick = { confirmDel = true }) {
                        Text("删除该供应商", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(editing?.id, name.trim(), baseUrl.trim(), protocol, key.ifBlank { null }, enabled) },
                enabled = name.isNotBlank() && baseUrl.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    if (confirmDel && editing != null) {
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除供应商",
            description = "将删除「${editing.name}」及其全部模型配置与 API Key，已保存的对话不受影响。",
            onConfirm = { onDelete(editing.id) },
            onDismiss = { confirmDel = false },
        )
    }
}
