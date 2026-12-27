package ai.roleplay.ui.memory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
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
import ai.roleplay.data.db.entity.MemoryEntity
import ai.roleplay.data.db.entity.RelationshipEntity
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

data class MemoryUiState(
    val memories: List<MemoryEntity> = emptyList(),
    val relationships: List<RelationshipEntity> = emptyList(),
    val query: String = "",
    val loading: Boolean = true,
    val totalCount: Int = 0, // P2-8：计数用全量，不随搜索过滤失真
    val characterNames: Map<String, String> = emptyMap(), // P2-9：关系卡片用角色名
)

/** 记忆 + 关系管理（任务书第六/七部分管理端）。 */
class MemoryViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MemoryUiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            runCatching {
            withContext(Dispatchers.IO) {
                val dao = container.memoryDao
                val list = if (_state.value.query.isBlank()) dao.all()
                else dao.search(_state.value.query)
                _state.update {
                    it.copy(
                        memories = list,
                        totalCount = dao.all().size,
                        relationships = container.relationshipDao.of(null, null),
                        characterNames = container.characterDao.all().associate { c -> c.id to c.name },
                        loading = false,
                    )
                }
            }
            }.onFailure { e -> android.util.Log.e("MemoryVM", "刷新失败", e) }
        }
    }

    private var queryJob: kotlinx.coroutines.Job? = null

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        // P2-8：300ms 防抖，避免逐字符全表搜索。
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            refresh()
        }
    }

    fun saveMemory(id: String?, content: String, factClass: String, weight: Double, pinned: Boolean, scope: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val old = id?.let { container.memoryDao.get(it) }
                val __memEntity = MemoryEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        scope = old?.scope ?: scope,
                        ownerId = old?.ownerId, conversationId = old?.conversationId,
                        worldId = old?.worldId,
                        factClass = factClass, content = content,
                        weight = weight, pinned = pinned,
                        source = old?.source ?: "manual",
                        subject = old?.subject, predicate = old?.predicate,
                        createdAt = old?.createdAt ?: now, updatedAt = now,
                        expiresAt = old?.expiresAt,
                    )
                // CASCADE 安全：编辑已有记忆必须走 UPDATE（REPLACE 会级联删除 memory_events）
                if (old != null) container.memoryDao.update(__memEntity) else container.memoryDao.upsert(__memEntity)
                if (old != null && old.content != content) {
                    container.memoryDao.insertEvent(
                        ai.roleplay.data.db.entity.MemoryEventEntity(
                            id = UUID.randomUUID().toString(), memoryId = old.id,
                            action = "update", beforeJson = old.content, afterJson = content,
                            source = "manual_edit", createdAt = now,
                        ),
                    )
                }
            }
            refresh()
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.memoryDao.delete(id) }
            refresh()
        }
    }

    fun togglePin(m: MemoryEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.memoryDao.upsert(m.copy(pinned = !m.pinned)) }
            refresh()
        }
    }

    /** 关系维度保存：dims JSON + 历史（证据=手动调整）。 */
    fun saveRelationship(id: String, relType: String, stage: String,
                         intimacy: Int, trust: Int, favor: Int, hostility: Int, dependency: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = container.relationshipDao.get(id) ?: return@withContext
                val dims = JSONObject()
                    .put("intimacy", intimacy).put("trust", trust).put("favor", favor)
                    .put("hostility", hostility).put("dependency", dependency)
                // CASCADE 安全：编辑已有关系必须走 UPDATE（REPLACE 会级联删除关系历史）
                container.relationshipDao.update(
                    old.copy(relType = relType, stage = stage, dimsJson = dims.toString(),
                        updatedAt = System.currentTimeMillis()),
                )
                container.relationshipDao.insertHistory(
                    ai.roleplay.data.db.entity.RelationshipHistoryEntity(
                        id = UUID.randomUUID().toString(), relationshipId = id,
                        dim = "manual_edit", oldValue = old.dimsJson, newValue = dims.toString(),
                        evidence = "手动调整", createdAt = System.currentTimeMillis(),
                    ),
                )
            }
            refresh()
        }
    }

    fun deleteRelationship(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.relationshipDao.delete(id) }
            refresh()
        }
    }
}

class MemoryViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = MemoryViewModel(container) as T
}

/** 记忆 / 关系管理页（设置入口）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryManageScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: MemoryViewModel = viewModel(factory = MemoryViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var editMem by remember { mutableStateOf<MemoryEntity?>(null) }
    var newMem by remember { mutableStateOf(false) }
    var editRel by remember { mutableStateOf<RelationshipEntity?>(null) }
    // P0-6：记忆/关系删除确认（标题, 描述, 动作）。
    var pendingDelete by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("记忆与关系") },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            // 批次2：自动记忆维护开关（PostTurnUpdater 接线，默认关）
            var autoMem by remember { mutableStateOf(container.appSettings.memoryAutoExtract) }
            var autoRel by remember { mutableStateOf(container.appSettings.autoUpdateRelationship) }
            var autoState by remember { mutableStateOf(container.appSettings.autoUpdateWorldState) }
            Card(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x2),
            ) {
                Column(Modifier.padding(RSpacing.x3), verticalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    Text("自动记忆维护", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = autoMem, onCheckedChange = { autoMem = it; container.appSettings.memoryAutoExtract = it })
                        Text("对话后自动提取事实写入记忆库（消耗少量 token，用会话模型）", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = autoRel, onCheckedChange = { autoRel = it; container.appSettings.autoUpdateRelationship = it })
                        Text("对话后按内容自动调整关系数值", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = autoState, onCheckedChange = { autoState = it; container.appSettings.autoUpdateWorldState = it })
                        Text("对话后自动更新世界状态变量", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
            }
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("记忆 ${state.totalCount}") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("关系 ${state.relationships.size}") })
            }
            if (tab == 0) {
                Row(Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1)) {
                    OutlinedTextField(
                        value = state.query, onValueChange = { vm.setQuery(it) },
                        label = { Text("搜索记忆") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { newMem = true }) { Text("＋ 新增") }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = RSpacing.screenH),
                verticalArrangement = Arrangement.spacedBy(RSpacing.x2),
            ) {
                if (tab == 0) {
                    // P2-8：区分「空」与「搜索无结果」。
                    if (state.memories.isEmpty()) {
                        item {
                            ai.roleplay.ui.components.EmptyState(
                                icon = Icons.Filled.Psychology,
                                title = if (state.query.isBlank()) "还没有记忆" else "没有搜索结果",
                                description = if (state.query.isBlank()) "角色扮演中会自动沉淀，也可点「＋ 新增」手动添加。"
                                else "没有匹配「${state.query}」的记忆。",
                            )
                        }
                    }
                    items(state.memories, key = { it.id }) { m ->
                        Card(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(Modifier.padding(RSpacing.x3)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        (if (m.pinned) "📌 " else "") + "[${factClassLabel(m.factClass)}] ${m.scope}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { vm.togglePin(m) }) {
                                        Icon(Icons.Filled.PushPin, contentDescription = "置顶", modifier = Modifier.height(16.dp))
                                    }
                                    IconButton(onClick = { editMem = m }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(16.dp))
                                    }
                                    IconButton(onClick = {
                                        pendingDelete = Triple(
                                            "删除记忆",
                                            "记忆「${m.content.take(30)}${if (m.content.length > 30) "…" else ""}」将被删除，不可恢复。",
                                            { vm.deleteMemory(m.id) },
                                        )
                                    }, modifier = Modifier.height(26.dp)) {
                                        Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(16.dp))
                                    }
                                }
                                Text(m.content, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "权重 ${m.weight} · 来源 ${m.source}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    if (state.relationships.isEmpty()) {
                        item {
                            ai.roleplay.ui.components.EmptyState(
                                icon = Icons.Filled.Groups,
                                title = "暂无关系记录",
                                description = "角色扮演中会自动生成角色间的关系。",
                            )
                        }
                    }
                    items(state.relationships, key = { it.id }) { r ->
                        val dims = runCatching { JSONObject(r.dimsJson) }.getOrDefault(JSONObject())
                        // P2-9：用角色名映射替代原始 UUID。
                        val fromName = state.characterNames[r.fromId] ?: r.fromId.take(8)
                        val toName = state.characterNames[r.toId] ?: r.toId.take(8)
                        Card(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(Modifier.padding(RSpacing.x3)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "$fromName → $toName · ${r.relType}" + (if (r.stage.isNotBlank()) " · ${r.stage}" else ""),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, // P2-15
                                    )
                                    IconButton(onClick = { editRel = r }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(16.dp))
                                    }
                                    IconButton(onClick = {
                                        pendingDelete = Triple(
                                            "删除关系",
                                            "关系记录「${r.fromId} → ${r.toId}」将被删除，不可恢复。",
                                            { vm.deleteRelationship(r.id) },
                                        )
                                    }, modifier = Modifier.height(26.dp)) {
                                        Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(16.dp))
                                    }
                                }
                                Text(
                                    "亲密 ${dims.optInt("intimacy")} · 信任 ${dims.optInt("trust")} · 好感 ${dims.optInt("favor")} · 敌意 ${dims.optInt("hostility")} · 依赖 ${dims.optInt("dependency")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(RSpacing.listEnd)) }
            }
        }
    }

    if (newMem || editMem != null) {
        MemoryEditDialog(
            memory = editMem,
            onDismiss = { newMem = false; editMem = null },
            onSave = { content, cls, weight, pinned ->
                vm.saveMemory(editMem?.id, content, cls, weight, pinned, "long")
                newMem = false; editMem = null
            },
        )
    }
    editRel?.let { r ->
        RelationshipEditDialog(
            relationship = r,
            onDismiss = { editRel = null },
            onSave = { relType, stage, i, t, f, h, d ->
                vm.saveRelationship(r.id, relType, stage, i, t, f, h, d)
                editRel = null
            },
        )
    }
    pendingDelete?.let { (title, desc, action) ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = title, description = desc,
            onConfirm = { action(); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun MemoryEditDialog(
    memory: MemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Double, Boolean) -> Unit,
) {
    var content by remember { mutableStateOf(memory?.content ?: "") }
    var factClass by remember { mutableStateOf(memory?.factClass ?: "confirmed") }
    var weight by remember { mutableStateOf((memory?.weight ?: 1.0).toString()) }
    var pinned by remember { mutableStateOf(memory?.pinned ?: false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (memory == null) "新增记忆" else "编辑记忆", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("内容") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Text("事实分类", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    listOf("confirmed", "subjective", "inferred", "unconfirmed", "expired").forEach { c ->
                        FilterChip(
                            selected = factClass == c, onClick = { factClass = c },
                            label = { Text(factClassLabel(c), style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("权重", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                    Slider(
                        value = weight.toFloatOrNull() ?: 1f,
                        onValueChange = { weight = "%.1f".format(it) },
                        valueRange = 0f..5f,
                        modifier = Modifier.weight(1f),
                    )
                    Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                    Text("置顶", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(content.trim(), factClass, weight.toDoubleOrNull() ?: 1.0, pinned) }, enabled = content.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun RelationshipEditDialog(
    relationship: RelationshipEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, Int, Int, Int, Int) -> Unit,
) {
    val dims = runCatching { JSONObject(relationship.dimsJson) }.getOrDefault(JSONObject())
    var relType by remember { mutableStateOf(relationship.relType) }
    var stage by remember { mutableStateOf(relationship.stage) }
    var intimacy by remember { mutableStateOf(dims.optInt("intimacy", 50)) }
    var trust by remember { mutableStateOf(dims.optInt("trust", 50)) }
    var favor by remember { mutableStateOf(dims.optInt("favor", 50)) }
    var hostility by remember { mutableStateOf(dims.optInt("hostility", 0)) }
    var dependency by remember { mutableStateOf(dims.optInt("dependency", 0)) }

    @androidx.compose.runtime.Composable
    fun dimSlider(label: String, value: Int, onChange: (Int) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
            Slider(value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = 0f..100f, modifier = Modifier.weight(1f))
            Text("$value", style = MaterialTheme.typography.labelMedium)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("关系调整", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = relType, onValueChange = { relType = it }, label = { Text("关系类型") }, singleLine = true)
                OutlinedTextField(value = stage, onValueChange = { stage = it }, label = { Text("阶段（如：暧昧期）") }, singleLine = true)
                dimSlider("亲密", intimacy) { intimacy = it }
                dimSlider("信任", trust) { trust = it }
                dimSlider("好感", favor) { favor = it }
                dimSlider("敌意", hostility) { hostility = it }
                dimSlider("依赖", dependency) { dependency = it }
                Text(
                    "调整将记入关系历史（来源：手动调整）。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(relType, stage, intimacy, trust, favor, hostility, dependency) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** P3-6：记忆事实分类/关系类型中文映射。 */
internal fun factClassLabel(s: String): String = when (s) {
    "confirmed" -> "确认"
    "subjective" -> "主观"
    "inferred" -> "推断"
    "unconfirmed" -> "未确认"
    "expired" -> "过期"
    else -> s
}

internal fun relTypeLabel(s: String): String = when (s) {
    "stranger" -> "陌生人"
    "acquaintance" -> "熟人"
    "friend" -> "朋友"
    "close" -> "密友"
    "lover" -> "恋人"
    "rival" -> "对手"
    "family" -> "家人"
    else -> s
}
