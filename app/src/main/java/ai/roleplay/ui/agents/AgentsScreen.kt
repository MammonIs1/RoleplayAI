package ai.roleplay.ui.agents

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

data class AgentUi(
    val id: String, val name: String, val role: String,
    val prompt: String, val modelName: String, val modelConfigId: String?,
    val toolIdsJson: String = "[]", // W2 ⑤：配置的工具 ID（如 ["web_search"]）
)

class AgentsViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val agents: List<AgentUi> = emptyList(),
        val modelOptions: List<Pair<String, String>> = emptyList(),
        val loading: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val models = container.providerDao.allModelConfigs().associate { it.id to it.model }
                val list = container.agentDao.all().map {
                    AgentUi(it.id, it.name, it.role, it.prompt, models[it.modelConfigId] ?: "默认模型", it.modelConfigId, it.toolIdsJson)
                }
                _state.update { UiState(list, models.map { (mid, m) -> mid to m }, false) }
            }
        }
    }

    fun save(id: String?, name: String, role: String, prompt: String, modelConfigId: String?, webSearch: Boolean = false) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = id?.let { container.agentDao.get(it) }
                container.agentDao.upsert(
                    ai.roleplay.data.db.entity.AgentEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        name = name, characterId = old?.characterId, role = role,
                        prompt = prompt, modelConfigId = modelConfigId,
                        memoryScopeJson = old?.memoryScopeJson ?: "{}",
                        visibilityJson = old?.visibilityJson ?: "{}",
                        toolIdsJson = if (webSearch) """["web_search"]""" else "[]", // W2 ⑤：v1 单工具开关（其他 toolIds 预留扩展轮）
                        behaviorRulesJson = old?.behaviorRulesJson ?: "[]",
                        genParamsJson = old?.genParamsJson ?: "{}",
                        schedulingJson = old?.schedulingJson,
                        createdAt = old?.createdAt ?: System.currentTimeMillis(),
                    ),
                )
            }
            refresh()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.agentDao.delete(id) }
            refresh()
        }
    }
}

class AgentsViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AgentsViewModel(container) as T
}

private val ROLE_LABELS = listOf(
    "character" to "角色", "narrator" to "旁白", "judge" to "裁判",
    "director" to "导演", "simulator" to "世界模拟", "custom" to "自定义",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: AgentsViewModel = viewModel(factory = AgentsViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var editFor by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("智能体管理") },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                containerColor = MaterialTheme.colorScheme.primary, // P2-1：跟随主题强调色
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "新建智能体") }
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            if (state.agents.isEmpty() && !state.loading) {
                item {
                    Text(
                        "暂无智能体。旁白/裁判/导演/世界模拟器在群聊与对抗模式中担任非玩家角色。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.agents, key = { it.id }) { a ->
                Card(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(Modifier.padding(RSpacing.x4), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                ROLE_LABELS.firstOrNull { it.first == a.role }?.second ?: a.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                a.prompt.ifBlank { "（无提示词）" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis, // P2-15
                            )
                        }
                        IconButton(onClick = { editFor = a.id }) { Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(18.dp)) }
                        IconButton(onClick = { deleteFor = a.id }) { Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(18.dp)) }
                    }
                }
            }
            item { Spacer(Modifier.height(RSpacing.fabEnd)) }
        }
    }

    if (showCreate || editFor != null) {
        // 修复闪退：编辑数据与模型选项一律从 VM state 读（refresh 已在 IO 线程加载），
        // 不再在 Composable 里直接调 Room（主线程查库会抛 IllegalStateException）。
        val editing = state.agents.firstOrNull { it.id == editFor }
        AgentEditDialog(
            editing = editing,
            modelOptions = state.modelOptions,
            onDismiss = { showCreate = false; editFor = null },
            onSave = { id, name, role, prompt, modelId, webSearch ->
                vm.save(id, name, role, prompt, modelId, webSearch)
                showCreate = false; editFor = null
            },
        )
    }
    deleteFor?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("删除智能体") },
            confirmButton = { TextButton(onClick = { vm.delete(id); deleteFor = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun AgentEditDialog(
    editing: AgentUi?,
    modelOptions: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, String?, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var role by remember { mutableStateOf(editing?.role ?: "narrator") }
    var prompt by remember { mutableStateOf(editing?.prompt ?: "") }
    var modelId by remember { mutableStateOf(editing?.modelConfigId) }
    var webSearch by remember { mutableStateOf(editing?.toolIdsJson?.contains("web_search") == true) } // W2 ⑤

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "新建智能体" else "编辑智能体", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                Text("角色类型", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    ROLE_LABELS.take(3).forEach { (r, label) ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    ROLE_LABELS.drop(3).forEach { (r, label) ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Text("专属模型", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    FilterChip(selected = modelId == null, onClick = { modelId = null }, label = { Text("默认", style = MaterialTheme.typography.labelSmall) })
                    modelOptions.take(3).forEach { (id, label) ->
                        FilterChip(selected = modelId == id, onClick = { modelId = id }, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                Text("工具", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    FilterChip(selected = webSearch, onClick = { webSearch = !webSearch }, label = { Text("联网搜索", style = MaterialTheme.typography.labelSmall) })
                }
                if (webSearch) {
                    Text("启用后该智能体回合可调用 web_search（需已配置搜索服务：设置 → 工具服务）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    label = { Text("提示词（角色设定/职责说明）") },
                    minLines = 3, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(editing?.id, name.trim().ifBlank { "未命名智能体" }, role, prompt.trim(), modelId, webSearch) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}