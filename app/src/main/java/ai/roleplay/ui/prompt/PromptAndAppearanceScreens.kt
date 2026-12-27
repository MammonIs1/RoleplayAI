package ai.roleplay.ui.prompt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.ui.components.rendering.TableStyleController
import ai.roleplay.data.db.entity.PromptPresetEntity
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RColors
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import ai.roleplay.ui.theme.ThemeController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PromptModuleUi(val id: String, val content: String, val enabled: Boolean)

data class PromptUiState(
    val presets: List<PromptPresetEntity> = emptyList(),
    val globalModules: List<PromptModuleUi> = emptyList(),
    val loading: Boolean = true,
)

/** 提示词模块管理（全局模块注入到所有角色扮演/群聊请求）+ 外观设置。 */
class PromptViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(PromptUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val presets = container.promptDao.allPresets()
                val global = presets.firstOrNull { it.name == "全局模块" }
                val modules = global?.let { p ->
                    runCatching {
                        val a = JSONArray(p.modulesJson)
                        (0 until a.length()).mapNotNull { i ->
                            val o = a.optJSONObject(i) ?: return@mapNotNull null
                            PromptModuleUi(o.optString("id"), o.optString("content"), o.optBoolean("enabled", true))
                        }
                    }.getOrDefault(emptyList())
                } ?: emptyList()
                _state.update { PromptUiState(presets, modules, false) }
            }
        }
    }

    fun addModule(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { persist(state.value.globalModules + PromptModuleUi(UUID.randomUUID().toString(), content.trim(), true)) }
            load()
        }
    }

    fun toggleModule(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                persist(state.value.globalModules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
            }
            load()
        }
    }

    fun deleteModule(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { persist(state.value.globalModules.filter { it.id != id }) }
            load()
        }
    }

    private suspend fun persist(modules: List<PromptModuleUi>) {
        val arr = JSONArray().apply {
            modules.forEach { m -> put(JSONObject().put("id", m.id).put("content", m.content).put("enabled", m.enabled)) }
        }
        val existing = container.promptDao.allPresets().firstOrNull { it.name == "全局模块" }
        container.promptDao.upsertPreset(
            PromptPresetEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = "全局模块",
                parentPresetId = null, version = (existing?.version ?: 0) + 1,
                modulesJson = arr.toString(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }
}

class PromptViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = PromptViewModel(container) as T
}

/** 设置 → 提示词与外观。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptAndAppearanceScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: PromptViewModel = viewModel(factory = PromptViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var newModule by remember { mutableStateOf("") }
    val context = LocalContext.current
    var accentIdx by remember { mutableStateOf(ThemeController.ACCENTS.indexOfFirst { it.second == ThemeController.accentColor }) }
    var mode by remember { mutableStateOf(ThemeController.mode) }
    var foldLines by remember { mutableStateOf(container.appSettings.foldCodeLines) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("提示词与外观") },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(RSpacing.screenH),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            // ---- 外观 ----
            Card(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    Text("外观", style = MaterialTheme.typography.titleSmall)
                    Text("强调色", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                        ThemeController.ACCENTS.forEachIndexed { i, (name, color) ->
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (accentIdx == i) 3.dp else 1.dp,
                                        color = if (accentIdx == i) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                        shape = androidx.compose.foundation.shape.CircleShape,
                                    )
                                    .clickable {
                                        accentIdx = i
                                        ThemeController.setAccent(context, i)
                                    },
                            )
                        }
                    }
                    Text("深浅模式", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        ThemeController.MODES.forEach { (key, label) -> // P3-14：键持久化、标签展示
                            FilterChip(
                                selected = mode == key,
                                onClick = { mode = key; ThemeController.setMode(context, key) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    // T-FOLDSYS：自动折叠阈值（行数）；手动折叠=代码卡「折叠」按钮
                    Text("代码块自动折叠", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            foldLines = (foldLines - 5).coerceAtLeast(5)
                            container.appSettings.foldCodeLines = foldLines
                            ai.roleplay.ui.components.rendering.FoldParser.codeMaxLines = foldLines
                        }) { Text("−5") }
                        Text(
                            "$foldLines 行",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        TextButton(onClick = {
                            foldLines = (foldLines + 5).coerceAtMost(400)
                            container.appSettings.foldCodeLines = foldLines
                            ai.roleplay.ui.components.rendering.FoldParser.codeMaxLines = foldLines
                        }) { Text("+5") }
                    }
                    Text(
                        "超过阈值的代码块自动折叠；任意代码块可点卡内「折叠」手动收起",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 表格默认模板（用户要求：设置可调；AI 内容指定样式时优先内容——内联颜色指令/HTML 白名单）
                    Text("表格默认模板", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("内外边框", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = TableStyleController.style.borders,
                            onCheckedChange = { v -> TableStyleController.set(context) { it.copy(borders = v) } },
                        )
                    }
                    Text("边框颜色", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("浅灰", "标准", "强调色").forEachIndexed { i, name ->
                            FilterChip(
                                selected = TableStyleController.style.borderTone == i,
                                onClick = { TableStyleController.set(context) { it.copy(borderTone = i) } },
                                label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    Text("字号", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("小", "标准", "大").forEachIndexed { i, name ->
                            FilterChip(
                                selected = TableStyleController.style.fontSize == i,
                                onClick = { TableStyleController.set(context) { it.copy(fontSize = i) } },
                                label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    Text("表头样式", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("浅灰底", "强调浅底", "无底色").forEachIndexed { i, name ->
                            FilterChip(
                                selected = TableStyleController.style.headerStyle == i,
                                onClick = { TableStyleController.set(context) { it.copy(headerStyle = i) } },
                                label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    // 排版规范：水平/垂直对齐默认值（GFM 显式对齐与数字列右对齐优先于此处默认）
                    Text("水平对齐（默认）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("左", "中", "右", "正文两端").forEachIndexed { i, name ->
                            FilterChip(
                                selected = TableStyleController.style.hAlign == i,
                                onClick = { TableStyleController.set(context) { it.copy(hAlign = i) } },
                                label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    Text(
                        "「正文两端」按排版规范：仅多行正文段落两端对齐、末行靠左；表头/数字/短标签永不拉伸",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("垂直对齐", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("顶", "中", "底").forEachIndexed { i, name ->
                            FilterChip(
                                selected = TableStyleController.style.vAlign == i,
                                onClick = { TableStyleController.set(context) { it.copy(vAlign = i) } },
                            label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }

            // ---- 全局提示词模块 ----
            Card(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    Text("全局提示词模块", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "启用的模块会注入所有角色扮演/群聊请求的 system 顶部（Inspector 可审计）。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.globalModules.isEmpty()) {
                        Text("暂无模块。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    state.globalModules.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = m.enabled, onCheckedChange = { vm.toggleModule(m.id) })
                            Text(m.content, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { vm.deleteModule(m.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                    var text by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it },
                            label = { Text("新模块内容") }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.addModule(text); text = "" }, enabled = text.isNotBlank()) { Text("添加") }
                    }
                }
            }
            // ---- 作者注释（OOC 防偏离，批次2）----
            Card(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                var noteDraft by remember { mutableStateOf<String?>(null) }
                var noteSaved by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    noteDraft = withContext(Dispatchers.IO) { container.appSettings.authorNote }
                }
                Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    Text("作者注释（防 OOC）", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "注入每次角色扮演请求的尾部系统指令（如「保持林霜的外冷内热，不要替用户行动」）。留空 = 禁用。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = noteDraft ?: "",
                        onValueChange = { noteDraft = it; noteSaved = false },
                        label = { Text("注释内容") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                val text = noteDraft.orEmpty()
                                kotlinx.coroutines.MainScope().launch {
                                    withContext(Dispatchers.IO) { container.appSettings.authorNote = text }
                                    noteSaved = true
                                }
                            },
                            enabled = noteDraft != null,
                        ) { Text("保存") }
                        if (noteSaved) {
                            Spacer(Modifier.width(RSpacing.x2))
                            Text("已保存，下次生成生效", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(RSpacing.listEnd))
        }
    }
}
