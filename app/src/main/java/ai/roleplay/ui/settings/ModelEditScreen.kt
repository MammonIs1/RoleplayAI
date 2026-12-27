package ai.roleplay.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.model.ModelVendor
import ai.roleplay.ui.chat.levelLabel
import ai.roleplay.data.db.entity.ModelConfigEntity
import ai.roleplay.data.provider.ReasoningSpecs
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 模型参数编辑页（docs/providers.md §2 扩展）：
 * 显示名、思考模式与档位（能力覆盖）、采样参数（temperature/top_p/max_tokens/stop/
 * presence_penalty/frequency_penalty/seed）、备用模型（失败切换）。
 * 空参数不发送（buildRequestBody 逐项判断）。
 */
class ModelEditViewModel(
    private val container: AppContainer,
    private val configId: String,
) : ViewModel() {

    private val _config = MutableStateFlow<ModelConfigEntity?>(null)
    val config = _config.asStateFlow()

    private val _allConfigs = MutableStateFlow<List<ModelConfigEntity>>(emptyList())
    val allConfigs = _allConfigs.asStateFlow()

    private val _probing = MutableStateFlow(false)
    val probing = _probing.asStateFlow()

    private val _probeResult = MutableStateFlow<String?>(null)
    val probeResult = _probeResult.asStateFlow()

    init {
        load()
    }

    /** 实测探测：逐档位发最小请求，写入支持的档位（用户触发）。 */
    fun probeLevels() {
        viewModelScope.launch {
            val c = _config.value ?: return@launch
            _probing.value = true
            _probeResult.value = null
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val p = container.providerDao.getProvider(c.providerId) ?: error("供应商不存在")
                    val key = p.apiKeyEnc?.let { container.secretCipher.decrypt(it) } ?: ""
                    val r = ai.roleplay.data.provider.ReasoningProber().probe(p.baseUrl, key, c.model)
                    if (r.status == "auth_error") error("认证失败：${r.detail}")
                    if (r.status == "error") error("探测中断：${r.detail}")
                    val caps = runCatching { JSONObject(c.capabilitiesJson) }.getOrDefault(JSONObject())
                    caps.put("reasoning_param", "reasoning_effort")
                    caps.put("reasoning_levels", org.json.JSONArray(r.supported))
                    if (r.supported.isEmpty()) {
                        caps.put("reasoning_mode", "none")
                    } else if (caps.optString("reasoning_mode", "").isEmpty()) {
                        caps.put("reasoning_mode", "effort")
                    }
                    container.providerDao.upsertModelConfig(c.copy(capabilitiesJson = caps.toString()))
                    r
                }
            }
            outcome.fold(
                onSuccess = { r ->
                    _probeResult.value = if (r.supported.isEmpty()) "未检出支持的档位（已标记为不支持思考）"
                    else "支持：${r.supported.joinToString("/") { levelLabel(it) }}" +
                        (r.detail?.let { " · $it" } ?: "")
                },
                onFailure = { _probeResult.value = "探测失败：${it.message}" },
            )
            _probing.value = false
            load()
        }
    }

    fun load() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _config.value = container.providerDao.getModelConfig(configId)
                _allConfigs.value = container.providerDao.allModelConfigs()
            }
        }
    }

    fun save(
        name: String,
        paramsJson: String,
        capabilitiesJson: String,
        fallbackConfigId: String?,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _config.value?.let { base ->
                    container.providerDao.upsertModelConfig(
                        base.copy(
                            name = name,
                            paramsJson = paramsJson,
                            capabilitiesJson = capabilitiesJson,
                            fallbackConfigId = fallbackConfigId,
                        ),
                    )
                }
                _config.value = container.providerDao.getModelConfig(configId)
            }
            onDone()
        }
    }
}

class ModelEditViewModelFactory(
    private val container: AppContainer,
    private val configId: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        ModelEditViewModel(container, configId) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelEditScreen(container: AppContainer, configId: String, onBack: () -> Unit) {
    val vm: ModelEditViewModel = viewModel(factory = ModelEditViewModelFactory(container, configId))
    val cfg by vm.config.collectAsStateWithLifecycle()
    val allConfigs by vm.allConfigs.collectAsStateWithLifecycle()
    val probing by vm.probing.collectAsStateWithLifecycle()
    val probeResult by vm.probeResult.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        cfg?.let { ModelVendor.displayTitle(it.name.takeIf { n -> n != it.model }, it.model) }
                            ?: "模型参数",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis, // P2-15
                    )
                },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { inner ->
        when (val c = cfg) {
            null -> androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().padding(inner),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            else -> ModelEditForm(
                config = c,
                allConfigs = allConfigs.filter { it.id != c.id },
                probing = probing,
                probeResult = probeResult,
                onProbe = { vm.probeLevels() },
                onSave = { name, params, caps, fallback ->
                    vm.save(name, params, caps, fallback, onDone = onBack)
                },
                modifier = Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
            )
        }
    }
}

@Composable
private fun ModelEditForm(
    config: ModelConfigEntity,
    allConfigs: List<ModelConfigEntity>,
    probing: Boolean,
    probeResult: String?,
    onProbe: () -> Unit,
    onSave: (String, String, String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // ---- 表单状态（首次载入实体后初始化） ----
    var name by remember(config.id) { mutableStateOf(config.name) }
    val params = remember(config.id) {
        runCatching { JSONObject(config.paramsJson) }.getOrDefault(JSONObject())
    }
    val caps = remember(config.id) {
        runCatching { JSONObject(config.capabilitiesJson) }.getOrDefault(JSONObject())
    }

    fun pStr(key: String): String =
        if (params.has(key) && !params.isNull(key)) params.get(key).toString() else ""

    var temperature by remember(config.id) { mutableStateOf(pStr("temperature")) }
    var topP by remember(config.id) { mutableStateOf(pStr("top_p")) }
    var maxTokens by remember(config.id) { mutableStateOf(pStr("max_tokens")) }
    var stop by remember(config.id) { mutableStateOf(pStr("stop")) }
    var presencePenalty by remember(config.id) { mutableStateOf(pStr("presence_penalty")) }
    var frequencyPenalty by remember(config.id) { mutableStateOf(pStr("frequency_penalty")) }
    var seed by remember(config.id) { mutableStateOf(pStr("seed")) }

    // ---- 思考 ----
    val detected = ReasoningSpecs.detect(config.model)
    var reasoningMode by remember(config.id) {
        mutableStateOf(caps.optString("reasoning_mode", "").ifEmpty { null }) // null=自动
    }
    var reasoningLevel by remember(config.id) {
        mutableStateOf(caps.optString("reasoning_level", "").ifEmpty { null })
    }
    // P1-30：档位优先取探测结果（reasoning_levels），其次模型自动检测，最后默认三档。
    val probedLevels = runCatching {
        val a = caps.optJSONArray("reasoning_levels") ?: org.json.JSONArray()
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())
    val effectiveLevels = if (reasoningMode == "effort") {
        probedLevels.ifEmpty { detected.levels.ifEmpty { listOf("low", "medium", "high") } }
    } else emptyList()
    val effectiveSpec = if (reasoningMode == null) {
        detected
    } else {
        ReasoningSpecs.Spec(
            reasoningMode!!,
            caps.optString("reasoning_param", "").ifBlank {
                when (reasoningMode) {
                    "toggle" -> detected.param ?: "thinking"
                    "effort" -> detected.param ?: "reasoning_effort"
                    else -> null
                }
            },
            effectiveLevels,
        )
    }

    // ---- 备用模型 ----
    var useFallback by remember(config.id) { mutableStateOf(config.fallbackConfigId != null) }
    var fallbackId by remember(config.id) { mutableStateOf(config.fallbackConfigId ?: "") }

    Column(
        modifier = modifier.imePadding().verticalScroll(rememberScrollState()), // P1-40：键盘不遮挡表单
        verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
    ) {
        // ---- 基础 ----
        SectionCard("基础") {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("显示名") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "模型 id：${config.model}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- 思考 ----
        SectionCard("思考") {
            Text(
                "自动检测：${specLabel(detected)}（模型 id：${config.model}）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("模式", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                ModeChip("自动", reasoningMode == null) { reasoningMode = null }
                ModeChip("无", reasoningMode == "none") { reasoningMode = "none" }
                ModeChip("恒开", reasoningMode == "always") { reasoningMode = "always" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                ModeChip("开关", reasoningMode == "toggle") { reasoningMode = "toggle" }
                ModeChip("档位", reasoningMode == "effort") { reasoningMode = "effort" }
            }
            when (effectiveSpec.mode) {
                "effort" -> {
                    Text("思考档位", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        LevelChip("默认", reasoningLevel == null) { reasoningLevel = null }
                        LevelChip("关闭", reasoningLevel == "off") { reasoningLevel = "off" }
                        effectiveSpec.levels.forEach { lv ->
                            LevelChip(levelLabel(lv), reasoningLevel == lv) { reasoningLevel = lv }
                        }
                    }
                    val probing_ = probing
                    val probeResult_ = probeResult
                    TextButton(
                        onClick = onProbe,
                        enabled = !probing_,
                    ) { Text(if (probing_) "检测中（每档位 1 个小请求）…" else "实测检测支持档位（发送 ${ai.roleplay.core.model.ModelVendor.REASONING_LEVELS.size} 个小请求）") }
                    probeResult_?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "toggle" -> {
                    Text("思考档位", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        LevelChip("默认", reasoningLevel == null) { reasoningLevel = null }
                        LevelChip("开启", reasoningLevel == "on") { reasoningLevel = "on" }
                        LevelChip("关闭", reasoningLevel == "off") { reasoningLevel = "off" }
                    }
                }
                "always" -> Text(
                    "恒开思考：不发送参数，返回的推理内容将单独渲染。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                "none" -> Text(
                    "不支持思考参数。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ---- 采样参数 ----
        var extraJson by remember(config.id) {
            mutableStateOf(params.optJSONObject("extra")?.toString(2) ?: "")
        }
        var extraError by remember(config.id) { mutableStateOf<String?>(null) }
        SectionCard("采样参数（滑块或精确填空；留空 = 不发送，用供应商默认值）") {
            SliderParam("temperature", temperature, { temperature = it }, 0f..2f)
            SliderParam("top_p", topP, { topP = it }, 0f..1f)
            Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                NumField(maxTokens, { maxTokens = it }, "max_tokens", Modifier.weight(1f))
                NumField(seed, { seed = it }, "seed", Modifier.weight(1f))
            }
            OutlinedTextField(
                value = stop, onValueChange = { stop = it },
                label = { Text("stop（停止序列）") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            SliderParam("presence_penalty", presencePenalty, { presencePenalty = it }, -2f..2f)
            SliderParam("frequency_penalty", frequencyPenalty, { frequencyPenalty = it }, -2f..2f)
            OutlinedTextField(
                value = extraJson,
                onValueChange = { extraJson = it; extraError = null },
                label = { Text("自定义参数 JSON（合并进请求体，如 top_k / repetition_penalty）") },
                placeholder = { Text("""{"top_k":40}")""") },
                minLines = 2,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                isError = extraError != null,
                supportingText = { extraError?.let { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ---- 备用模型 ----
        SectionCard("备用模型（主模型失败时自动切换）") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useFallback, onCheckedChange = { useFallback = it })
                Text("启用备用模型", style = MaterialTheme.typography.bodyMedium)
            }
            if (useFallback) {
                if (allConfigs.isEmpty()) {
                    Text("暂无其他模型配置。", style = MaterialTheme.typography.bodySmall)
                } else {
                    allConfigs.forEach { alt ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            // P3-20：整行可点，不必精确点中单选圆点。
                            modifier = Modifier.fillMaxWidth().clickable { fallbackId = alt.id },
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = fallbackId == alt.id,
                                onClick = { fallbackId = alt.id },
                            )
                            Column {
                                Text(ModelVendor.displayTitle(alt.name.takeIf { n -> n != alt.model }, alt.model), style = MaterialTheme.typography.bodyMedium)
                                Text(alt.model, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // ---- 保存 ----
        var paramError by remember(config.id) { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) } // P1-34：保存中禁用，防双击连退
        androidx.compose.material3.Button(
            onClick = {
                if (saving) return@Button
                val newParams = JSONObject()
                // P1-31：按 range 校验，非法值可见报错，不再静默丢弃。
                val errs = mutableListOf<String>()
                fun putDbl(key: String, raw: String, range: ClosedFloatingPointRange<Float>? = null) {
                    val t = raw.trim(); if (t.isEmpty()) return
                    val d = t.toDoubleOrNull()
                    if (d == null) { errs += "$key 不是有效数字"; return }
                    if (range != null && (d < range.start || d > range.endInclusive)) {
                        errs += "$key 应在 ${range.start}~${range.endInclusive}"; return
                    }
                    newParams.put(key, d)
                }
                fun putInt(key: String, raw: String) {
                    val t = raw.trim(); if (t.isEmpty()) return
                    val v = t.toLongOrNull()
                    if (v == null) { errs += "$key 不是有效整数"; return }
                    newParams.put(key, v)
                }
                putDbl("temperature", temperature, 0f..2f)
                putDbl("top_p", topP, 0f..1f)
                putInt("max_tokens", maxTokens)
                stop.trim().ifBlank { null }?.let { newParams.put("stop", it) }
                putDbl("presence_penalty", presencePenalty, -2f..2f)
                putDbl("frequency_penalty", frequencyPenalty, -2f..2f)
                putInt("seed", seed)
                if (extraJson.isNotBlank()) {
                    val obj = runCatching { JSONObject(extraJson) }.getOrNull()
                    if (obj == null || obj.length() == 0) {
                        extraError = "JSON 格式无效，未保存"
                        return@Button
                    }
                    if (obj.length() > 0) newParams.put("extra", obj)
                }
                if (errs.isNotEmpty()) {
                    paramError = errs.joinToString("；")
                    return@Button
                }
                paramError = null

                val newCaps = JSONObject(caps.toString())
                if (reasoningMode == null) {
                    // P1-30：自动模式只清除模式覆盖，保留探测结果（levels/param）。
                    newCaps.remove("reasoning_mode")
                } else {
                    newCaps.put("reasoning_mode", reasoningMode!!)
                    effectiveSpec.param?.let { newCaps.put("reasoning_param", it) }
                    if (effectiveSpec.levels.isNotEmpty()) {
                        newCaps.put(
                            "reasoning_levels",
                            org.json.JSONArray(effectiveSpec.levels),
                        )
                    }
                }
                reasoningLevel?.let { newCaps.put("reasoning_level", it) }
                    ?: newCaps.remove("reasoning_level")

                saving = true
                onSave(
                    name.trim().ifBlank { config.model },
                    newParams.toString(),
                    newCaps.toString(),
                    if (useFallback) fallbackId.ifBlank { null } else null,
                )
            },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (saving) "保存中…" else "保存") }
        paramError?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(RSpacing.listEnd))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.fillMaxWidth().padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // P3-21：统一 FilterChip，替代 ●/○ TextButton。
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
}

/** 滑块 + 精确填空组合参数行（主流交互）。 */
@Composable
private fun SliderParam(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    range: ClosedFloatingPointRange<Float>,
) {
    val parsedNum = value.toFloatOrNull()
    val parsed = parsedNum ?: range.start
    val outOfRange = parsedNum != null && (parsedNum < range.start || parsedNum > range.endInclusive) // P1-31
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(
                if (value.isBlank()) "默认" else value,
                style = MaterialTheme.typography.labelMedium,
                color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
            )
            TextButton(onClick = { onChange("") }) { Text("默认") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
            androidx.compose.material3.Slider(
                value = parsed.coerceIn(range.start, range.endInclusive),
                onValueChange = { v -> onChange("%.2f".format(v).trimEnd('0').trimEnd('.')) },
                valueRange = range,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' }) },
                modifier = Modifier.widthIn(min = 88.dp, max = 110.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = outOfRange,
                supportingText = {
                    if (outOfRange) Text("应在 ${range.start}~${range.endInclusive}", style = MaterialTheme.typography.labelSmall)
                },
            )
        }
    }
}

@Composable
internal fun LevelChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // P3-21：统一 FilterChip。
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
}

@Composable
private fun NumField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

private fun specLabel(s: ReasoningSpecs.Spec): String = when (s.mode) {
    "none" -> "不支持"
    "always" -> "恒开思考"
    "toggle" -> "开关（${s.param}）"
    "effort" -> "档位（${s.param}）"
    else -> s.mode
}
