package ai.roleplay.ui.world

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import ai.roleplay.data.db.entity.EventEntity
import ai.roleplay.data.db.entity.SceneEntity
import ai.roleplay.data.db.entity.WorldbookEntryEntity
import ai.roleplay.data.db.entity.WorldEntity
import ai.roleplay.data.db.entity.WorldStateEntity
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class WorldDetail(
    val world: WorldEntity,
    val entries: List<WorldbookEntryEntity>,
    val states: List<WorldStateEntity>,
    val scenes: List<SceneEntity>,
    val events: List<EventEntity>,
)

class WorldsViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val worlds: List<WorldEntity> = emptyList(),
        val detail: WorldDetail? = null,
        val loading: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            runCatching {
            val worlds = withContext(Dispatchers.IO) { container.worldDao.allWorlds() }
            _state.update { it.copy(worlds = worlds, loading = false) }
            }.onFailure { e -> android.util.Log.e("WorldsVM", "刷新失败", e) }
        }
    }

    fun openWorld(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dao = container.worldDao
                val w = dao.getWorld(id) ?: return@withContext
                _state.update {
                    it.copy(
                        detail = WorldDetail(
                            w, dao.allEntries(id), dao.statesOf(id),
                            dao.scenesOf(id, null), dao.eventsOf(id, null),
                        ),
                    )
                }
            }
        }
    }

    fun closeDetail() { _state.update { it.copy(detail = null) } }

    fun saveWorld(id: String?, name: String, summary: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val old = id?.let { container.worldDao.getWorld(it) }
                val __worldEntity = WorldEntity(
                    id = id ?: UUID.randomUUID().toString(),
                    name = name, summary = summary,
                    fieldsJson = old?.fieldsJson ?: "{}",
                    timeSystemJson = old?.timeSystemJson ?: "{}",
                    createdAt = old?.createdAt ?: now, updatedAt = now,
                )
                // CASCADE 安全：编辑已有世界必须走 UPDATE（REPLACE 会级联删除世界书条目/世界状态）
                if (old != null) container.worldDao.updateWorld(__worldEntity) else container.worldDao.upsertWorld(__worldEntity)
            }
            refresh()
        }
    }

    fun deleteWorld(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.worldDao.deleteWorld(id) }
            refresh()
        }
    }

    fun saveEntry(worldId: String, id: String?, title: String, category: String, content: String,
                  keywords: List<String>, regex: String?, priority: Int, alwaysActive: Boolean,
                  recursive: Boolean, tokenBudget: Int?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = id?.let { container.worldDao.getEntry(it) }
                val now = System.currentTimeMillis()
                container.worldDao.upsertEntry(
                    WorldbookEntryEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        worldId = worldId,
                        category = category, title = title, content = content,
                        keywordsJson = JSONArray().apply { keywords.forEach { put(it) } }.toString(),
                        regex = regex?.ifBlank { null },
                        priority = priority, alwaysActive = alwaysActive,
                        tokenBudget = tokenBudget, recursive = recursive,
                        weight = old?.weight ?: 1.0, enabled = old?.enabled ?: true,
                        createdAt = old?.createdAt ?: now, updatedAt = now,
                    ),
                )
            }
            openWorld(worldId)
        }
    }

    fun deleteEntry(worldId: String, id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.worldDao.deleteEntry(id) }
            openWorld(worldId)
        }
    }

    fun toggleEntry(worldId: String, entry: WorldbookEntryEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.worldDao.upsertEntry(entry.copy(enabled = !entry.enabled))
            }
            openWorld(worldId)
        }
    }

    fun saveState(worldId: String, id: String?, key: String, value: String, scope: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val old = id?.let { sid -> container.worldDao.statesOf(worldId).firstOrNull { it.id == sid } }
                val id2 = id ?: UUID.randomUUID().toString()
                if (old != null) {
                    container.worldDao.insertStateHistory(
                        ai.roleplay.data.db.entity.WorldStateHistoryEntity(
                            id = UUID.randomUUID().toString(), stateId = old.id,
                            oldJson = old.valueJson, newJson = value,
                            source = "manual", createdAt = now,
                        ),
                    )
                }
                val __stateEntity = WorldStateEntity(
                    id = id2, worldId = worldId, scope = scope, stateKey = key,
                    valueJson = value, source = old?.source ?: "manual", updatedAt = now,
                )
                // CASCADE 安全：编辑已有状态必须走 UPDATE（REPLACE 会级联删除状态历史）
                if (old != null) container.worldDao.updateState(__stateEntity) else container.worldDao.upsertState(__stateEntity)
            }
            openWorld(worldId)
        }
    }

    fun deleteState(worldId: String, id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.worldDao.deleteState(id) }
            openWorld(worldId)
        }
    }

    fun deleteScene(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.worldDao.deleteScene(id) }
            _state.value.detail?.let { openWorld(it.world.id) }
        }
    }

    fun deleteEvent(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.worldDao.deleteEvent(id) }
            _state.value.detail?.let { openWorld(it.world.id) }
        }
    }

    fun saveScene(worldId: String, id: String?, name: String, content: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = id?.let { sid -> container.worldDao.scenesOf(worldId, null).firstOrNull { it.id == sid } }
                val now = System.currentTimeMillis()
                container.worldDao.upsertScene(
                    SceneEntity(
                        id = id ?: UUID.randomUUID().toString(), worldId = worldId,
                        conversationId = old?.conversationId, name = name, content = content,
                        status = old?.status ?: "active",
                        createdAt = old?.createdAt ?: now, updatedAt = now,
                    ),
                )
            }
            openWorld(worldId)
        }
    }

    fun saveEvent(worldId: String, id: String?, title: String, content: String, status: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = id?.let { eid -> container.worldDao.eventsOf(worldId, null).firstOrNull { it.id == eid } }
                val now = System.currentTimeMillis()
                container.worldDao.upsertEvent(
                    EventEntity(
                        id = id ?: UUID.randomUUID().toString(), worldId = worldId,
                        conversationId = old?.conversationId, title = title, content = content,
                        status = status, participantsJson = old?.participantsJson ?: "[]",
                        createdAt = old?.createdAt ?: now, updatedAt = now,
                    ),
                )
            }
            openWorld(worldId)
        }
    }
}

class WorldsViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = WorldsViewModel(container) as T
}

/** 世界库（底栏「世界」页）+ 详情（世界书/状态/场景/事件 Tabs）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WorldsScreen(container: AppContainer) {
    val vm: WorldsViewModel = viewModel(factory = WorldsViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var editFor by remember { mutableStateOf<String?>(null) }
    var deleteFor by remember { mutableStateOf<String?>(null) }

    state.detail?.let { d ->
        WorldDetailScreen(vm, d, onBack = { vm.closeDetail() })
        return
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = { TopAppBar(title = { Text("世界库") }, windowInsets = WindowInsets(0)) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                containerColor = MaterialTheme.colorScheme.primary, // P2-1：跟随主题强调色
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Public, contentDescription = "新建世界") }
        },
    ) { inner ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.worlds.isEmpty() -> ai.roleplay.ui.components.EmptyState(
                icon = Icons.Filled.Public,
                title = "还没有世界",
                description = "创建世界观并配置世界书，角色扮演时自动注入。",
                modifier = Modifier.fillMaxSize().padding(inner),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
                verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
            ) {
                items(state.worlds, key = { it.id }) { w ->
                    Card(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { vm.openWorld(w.id) },
                                onLongClick = { deleteFor = w.id },
                            ),
                    ) {
                        Column(Modifier.padding(RSpacing.x4)) {
                            Text(w.name, style = MaterialTheme.typography.titleMedium)
                            if (w.summary.isNotBlank()) {
                                Text(w.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(RSpacing.fabEnd)) }
            }
        }
    }

    if (showCreate || editFor != null) {
        WorldEditDialog(vm, editFor, onDismiss = { showCreate = false; editFor = null })
    }
    deleteFor?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("删除世界") },
            text = { Text("世界书、状态将一并删除。") },
            confirmButton = { TextButton(onClick = { vm.deleteWorld(id); deleteFor = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorldDetailScreen(vm: WorldsViewModel, d: WorldDetail, onBack: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    // P1-36：详情非路由，系统返回键先关详情而不是跳过整个标签页。
    BackHandler { onBack() }
    val tabs = listOf("世界书", "状态", "场景", "事件")
    var editWorld by remember { mutableStateOf(false) }
    var entryEditor by remember { mutableStateOf<WorldbookEntryEntity?>(null) }
    var newEntry by remember { mutableStateOf(false) }
    var stateEditor by remember { mutableStateOf<WorldStateEntity?>(null) }
    var newState by remember { mutableStateOf(false) }
    var sceneEditor by remember { mutableStateOf<SceneEntity?>(null) }
    var eventEditor by remember { mutableStateOf<EventEntity?>(null) }
    // P0-6：子实体删除确认（标题, 描述, 动作）。
    var pendingDelete by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text(d.world.name) },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                actions = {
                    IconButton(onClick = { editWorld = true }) { Icon(Icons.Filled.Edit, contentDescription = "编辑世界") }
                },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(RSpacing.screenH),
                verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
            ) {
                when (tab) {
                    0 -> {
                        item {
                            TextButton(onClick = { newEntry = true }) { Text("＋ 添加世界书条目（${d.entries.size} 条，${d.entries.count { it.alwaysActive }} 常驻）") }
                        }
                        items(d.entries, key = { it.id }) { e ->
                            Card(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Column(Modifier.padding(RSpacing.x3)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            e.title.ifBlank { e.category.ifBlank { "条目" } },
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            if (e.enabled) "启用" else "停用",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (e.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        IconButton(onClick = { vm.toggleEntry(d.world.id, e) }) {
                                            Icon(Icons.Filled.Visibility, contentDescription = "启用/停用", modifier = Modifier.height(16.dp))
                                        }
                                        IconButton(onClick = { entryEditor = e }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(16.dp))
                                        }
                                        IconButton(onClick = {
                                            pendingDelete = Triple(
                                                "删除世界书条目",
                                                "「${e.title.ifBlank { e.category.ifBlank { "条目" } }}」将被删除，不可恢复。",
                                                { vm.deleteEntry(d.world.id, e.id) },
                                            )
                                        }, modifier = Modifier.height(28.dp)) {
                                            Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(16.dp))
                                        }
                                    }
                                    val kws = runCatching {
                                        val a = JSONArray(e.keywordsJson)
                                        (0 until a.length()).map { a.getString(it) }
                                    }.getOrDefault(emptyList())
                                    Text(
                                        "P${e.priority}" + (if (e.alwaysActive) " · 常驻" else "") +
                                            (if (kws.isNotEmpty()) " · 关键词: ${kws.joinToString("/")}" else "") +
                                            (e.regex?.let { " · 正则" } ?: "") +
                                            (if (e.recursive) " · 递归" else "") +
                                            (e.tokenBudget?.let { " · 预算${it}tok" } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(e.content, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    1 -> {
                        item { TextButton(onClick = { newState = true }) { Text("＋ 添加状态（改动自动记历史）") } }
                        items(d.states, key = { it.id }) { st ->
                            Card(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Row(Modifier.padding(RSpacing.x3), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${st.stateKey} = ${st.valueJson}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${st.scope} · 来源 ${st.source}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { stateEditor = st }) { Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(18.dp)) }
                                    IconButton(onClick = {
                                        pendingDelete = Triple(
                                            "删除状态",
                                            "「${st.stateKey}」及其变更历史将被删除，不可恢复。",
                                            { vm.deleteState(d.world.id, st.id) },
                                        )
                                    }) { Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(18.dp)) }
                                }
                            }
                        }
                    }
                    2 -> {
                        item { TextButton(onClick = { sceneEditor = SceneEntity(id = "", worldId = d.world.id, name = "", content = "") }) { Text("＋ 添加场景") } }
                        items(d.scenes, key = { it.id }) { sc ->
                            Card(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Row(Modifier.padding(RSpacing.x3), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(sc.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(sc.content, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { sceneEditor = sc }) { Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(18.dp)) }
                                    IconButton(onClick = {
                                        pendingDelete = Triple(
                                            "删除场景",
                                            "「${sc.name}」将被删除，不可恢复。",
                                            { vm.deleteScene(sc.id) },
                                        )
                                    }) { Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(18.dp)) }
                                }
                            }
                        }
                    }
                    3 -> {
                        item { TextButton(onClick = { eventEditor = EventEntity(id = "", worldId = d.world.id, title = "", content = "") }) { Text("＋ 添加事件") } }
                        items(d.events, key = { it.id }) { ev ->
                            Card(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Row(Modifier.padding(RSpacing.x3), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${ev.title}（${eventStatusLabel(ev.status)}）", style = MaterialTheme.typography.bodyMedium)
                                        Text(ev.content, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { eventEditor = ev }) { Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(18.dp)) }
                                    IconButton(onClick = {
                                        pendingDelete = Triple(
                                            "删除事件",
                                            "「${ev.title}」将被删除，不可恢复。",
                                            { vm.deleteEvent(ev.id) },
                                        )
                                    }) { Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(18.dp)) }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(RSpacing.listEnd)) }
            }
        }
    }

    if (editWorld) {
        WorldEditDialog(vm, d.world.id, onDismiss = { editWorld = false })
    }
    if (newEntry || entryEditor != null) {
        EntryEditorDialog(
            entry = entryEditor,
            onDismiss = { newEntry = false; entryEditor = null },
            onSave = { title, category, content, kws, regex, priority, always, recursive, budget ->
                vm.saveEntry(d.world.id, entryEditor?.id, title, category, content, kws, regex, priority, always, recursive, budget)
                newEntry = false; entryEditor = null
            },
        )
    }
    if (newState || stateEditor != null) {
        StateEditorDialog(
            state = stateEditor,
            onDismiss = { newState = false; stateEditor = null },
            onSave = { key, value, scope ->
                vm.saveState(d.world.id, stateEditor?.id, key, value, scope)
                newState = false; stateEditor = null
            },
        )
    }
    sceneEditor?.let { sc ->
        TextDialog(
            "场景", "名称", sc.name, "内容", sc.content,
            onDismiss = { sceneEditor = null },
            onConfirm = { n, c, _ ->
                vm.saveScene(d.world.id, sc.id.ifBlank { null }, n, c); sceneEditor = null
            },
        )
    }
    eventEditor?.let { ev ->
        TextDialog(
            "事件", "标题", ev.title, "内容", ev.content,
            status = ev.status,
            onDismiss = { eventEditor = null },
            onConfirm = { n, c, status ->
                vm.saveEvent(d.world.id, ev.id.ifBlank { null }, n, c, status); eventEditor = null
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
private fun TextDialog(
    title: String, label1: String, initial1: String,
    label2: String, initial2: String,
    status: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
) {
    var t1 by remember { mutableStateOf(initial1) }
    var t2 by remember { mutableStateOf(initial2) }
    var st by remember { mutableStateOf(status ?: "ongoing") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = t1, onValueChange = { t1 = it }, label = { Text(label1) }, singleLine = true)
                OutlinedTextField(value = t2, onValueChange = { t2 = it }, label = { Text(label2) }, minLines = 2)
                if (status != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                        listOf("pending", "ongoing", "done").forEach { s ->
                            FilterChip(selected = st == s, onClick = { st = s }, label = { Text(eventStatusLabel(s), style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(t1.trim(), t2.trim(), st) }, enabled = t1.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun WorldEditDialog(vm: WorldsViewModel, editingId: String?, onDismiss: () -> Unit) {
    val existing = editingId?.let { vm.state.value.worlds.firstOrNull { w -> w.id == it } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var summary by remember { mutableStateOf(existing?.summary ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "新建世界" else "编辑世界", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("世界名") }, singleLine = true)
                OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("简介") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveWorld(editingId, name.trim().ifBlank { "未命名世界" }, summary.trim()); onDismiss() }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun EntryEditorDialog(
    entry: WorldbookEntryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, List<String>, String?, Int, Boolean, Boolean, Int?) -> Unit,
) {
    var title by remember { mutableStateOf(entry?.title ?: "") }
    var category by remember { mutableStateOf(entry?.category ?: "") }
    var content by remember { mutableStateOf(entry?.content ?: "") }
    var keywords by remember {
        mutableStateOf(
            runCatching {
                val a = JSONArray(entry?.keywordsJson ?: "[]")
                (0 until a.length()).joinToString(",") { a.getString(it) }
            }.getOrDefault(""),
        )
    }
    var regex by remember { mutableStateOf(entry?.regex ?: "") }
    var priority by remember { mutableStateOf((entry?.priority ?: 0).toString()) }
    var always by remember { mutableStateOf(entry?.alwaysActive ?: false) }
    var recursive by remember { mutableStateOf(entry?.recursive ?: false) }
    var budget by remember { mutableStateOf(entry?.tokenBudget?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("世界书条目", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("标题") }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("分类") }, singleLine = true)
                OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("内容（注入提示词）") }, minLines = 3)
                OutlinedTextField(
                    value = keywords, onValueChange = { keywords = it },
                    label = { Text("关键词（逗号分隔，命中即激活）") }, singleLine = true,
                )
                OutlinedTextField(
                    value = regex, onValueChange = { regex = it },
                    label = { Text("正则（可选）") }, singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                    OutlinedTextField(
                        value = priority, onValueChange = { priority = it.filter { ch -> ch.isDigit() } },
                        label = { Text("优先级") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = budget, onValueChange = { budget = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Token预算") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = always, onCheckedChange = { always = it }); Text("常驻", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(RSpacing.x2))
                    Checkbox(checked = recursive, onCheckedChange = { recursive = it }); Text("递归扫描", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        title.trim(), category.trim(), content.trim(),
                        keywords.split(',', '，').map { it.trim() }.filter { it.isNotBlank() },
                        regex.trim(), priority.toIntOrNull() ?: 0, always, recursive,
                        budget.toIntOrNull(),
                    )
                },
                enabled = content.isNotBlank(),
            ) { Text("保存条目") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun StateEditorDialog(
    state: WorldStateEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var key by remember { mutableStateOf(state?.stateKey ?: "") }
    var value by remember { mutableStateOf(ai.roleplay.ui.characters.parseJsonScalar(state?.valueJson)) }
    var scope by remember { mutableStateOf(state?.scope ?: "global") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("世界状态", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("状态键（如：当前地点/天气）") }, singleLine = true)
                OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("值") }, minLines = 2)
                Text("范围", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    FilterChip(selected = scope == "global", onClick = { scope = "global" }, label = { Text("全局", style = MaterialTheme.typography.labelSmall) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key.trim(), JSONObject.quote(value.trim()), scope) }, enabled = key.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** P3-6：事件/场景状态中文映射。 */
internal fun eventStatusLabel(s: String): String = when (s) {
    "pending" -> "待发生"
    "ongoing" -> "进行中"
    "done" -> "已完成"
    "active" -> "生效中"
    else -> s
}
