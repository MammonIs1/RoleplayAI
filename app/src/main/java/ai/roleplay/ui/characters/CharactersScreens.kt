package ai.roleplay.ui.characters

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.model.ModelVendor
import ai.roleplay.data.db.entity.CharacterEntity
import ai.roleplay.data.db.entity.CharacterFieldEntity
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

/** 新建角色时暂存、随角色一起落库的字段草稿。 */
data class DraftField(val key: String, val label: String, val type: String, val value: String)

data class CharacterUi(
    val entity: CharacterEntity,
    val modelName: String,
    val worldName: String,
    val fieldCount: Int,
)

data class CharactersUiState(
    val characters: List<CharacterUi> = emptyList(),
    val modelOptions: List<Pair<String, String>> = emptyList(), // id -> label
    val worlds: List<Pair<String, String>> = emptyList(),
    val loading: Boolean = true,
)

class CharactersViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(CharactersUiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            runCatching {
            withContext(Dispatchers.IO) {
                val dao = container.characterDao
                val models = container.providerDao.allModelConfigs()
                val worlds = container.worldDao.allWorlds()
                val list = dao.all().map { c ->
                    CharacterUi(
                        c,
                        models.firstOrNull { it.id == c.modelConfigId }?.let { ModelVendor.pretty(it.model) } ?: "默认模型",
                        worlds.firstOrNull { it.id == c.worldId }?.name ?: "未绑定世界",
                        container.characterDao.fieldsOf(c.id).size,
                    )
                }
                _state.update {
                    CharactersUiState(
                        characters = list,
                        modelOptions = models.map { it.id to ModelVendor.pretty(it.model) },
                        worlds = worlds.map { it.id to it.name },
                        loading = false,
                    )
                }
            }
            }.onFailure { e -> android.util.Log.e("CharactersVM", "刷新失败", e) }
        }
    }

    fun saveCharacter(
        id: String?, name: String, worldId: String?, modelConfigId: String?,
        promptOverride: String, rules: List<String>,
        newFields: List<DraftField> = emptyList(),
        greeting: String? = null,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val old = id?.let { container.characterDao.get(it) }
                val cid = id ?: UUID.randomUUID().toString()
                val __charEntity = CharacterEntity(
                        id = cid,
                        name = name, avatarUri = old?.avatarUri,
                        worldId = worldId, modelConfigId = modelConfigId,
                        promptPresetId = old?.promptPresetId,
                        promptOverride = promptOverride.ifBlank { null },
                        greeting = greeting?.ifBlank { null } ?: old?.greeting,
                        behaviorRulesJson = JSONArray().apply {
                            rules.filter { it.isNotBlank() }.forEach { put(JSONObject().put("text", it).put("enabled", true)) }
                        }.toString(),
                        visibilityJson = old?.visibilityJson ?: "{}",
                        genParamsJson = old?.genParamsJson ?: "{}",
                        createdAt = old?.createdAt ?: now, updatedAt = now,
                    )
                // CASCADE 安全：编辑已有角色必须走 UPDATE（REPLACE 会级联删除 character_fields）
                if (old != null) container.characterDao.update(__charEntity) else container.characterDao.upsert(__charEntity)
                // 新建角色时字段随主体一起落库（此前实现会静默丢弃草稿字段）
                var order = container.characterDao.fieldsOf(cid).size
                newFields.forEach { f ->
                    val valueJson = when (f.type) {
                        "number" -> (f.value.toDoubleOrNull() ?: 0.0).toString()
                        "bool" -> (f.value == "true").toString()
                        "list", "json" -> f.value
                        else -> JSONObject.quote(f.value) // P2-17：安全转义
                    }
                    container.characterDao.upsertField(
                        CharacterFieldEntity(
                            id = UUID.randomUUID().toString(),
                            characterId = cid,
                            fieldKey = f.key.ifBlank { "field_${System.currentTimeMillis()}_$order" },
                            label = f.label.ifBlank { f.key },
                            fieldType = f.type,
                            valueJson = valueJson,
                            sortOrder = order++,
                            inPrompt = true, visibleToOthers = true, aiEditable = false,
                        ),
                    )
                }
            }
            refresh()
        }
    }

    /** 批次2 T-AVATAR：保存角色头像（图片已复制到应用私有目录，这里只更新实体）。 */
    fun saveAvatar(id: String, avatarPath: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val old = container.characterDao.get(id) ?: return@withContext
                container.characterDao.upsert(old.copy(avatarUri = avatarPath, updatedAt = System.currentTimeMillis()))
            }
            refresh()
        }
    }

    fun deleteCharacter(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.characterDao.delete(id) }
            refresh()
        }
    }

    fun fieldsOf(characterId: String): List<CharacterFieldEntity> =
        container.characterDao.fieldsOf(characterId)

    fun saveField(characterId: String, id: String?, key: String, label: String, type: String, value: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val existing = id?.let { container.characterDao.fieldsOf(characterId).firstOrNull { f -> f.id == id } }
                val valueJson = when (type) {
                    "number" -> (value.toDoubleOrNull() ?: 0.0).toString()
                    "bool" -> (value == "true").toString()
                    "list", "json" -> value
                    else -> JSONObject.quote(value) // P2-17：安全转义
                }
                container.characterDao.upsertField(
                    CharacterFieldEntity(
                        id = id ?: UUID.randomUUID().toString(),
                        characterId = characterId,
                        fieldKey = key.ifBlank { "field_${System.currentTimeMillis()}" },
                        label = label.ifBlank { key },
                        fieldType = type,
                        valueJson = valueJson,
                        sortOrder = existing?.sortOrder ?: container.characterDao.fieldsOf(characterId).size,
                        inPrompt = existing?.inPrompt ?: true,
                        visibleToOthers = existing?.visibleToOthers ?: true,
                        aiEditable = existing?.aiEditable ?: false,
                    ),
                )
            }
            refresh()
        }
    }

    fun deleteField(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.characterDao.deleteField(id) }
            refresh()
        }
    }

    fun toggleFieldFlag(field: CharacterFieldEntity, flag: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.characterDao.upsertField(
                    when (flag) {
                        "inPrompt" -> field.copy(inPrompt = !field.inPrompt)
                        "visible" -> field.copy(visibleToOthers = !field.visibleToOthers)
                        else -> field.copy(aiEditable = !field.aiEditable)
                    }
                )
            }
            refresh()
        }
    }
}

class CharactersViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = CharactersViewModel(container) as T
}

/** 角色库（底栏「角色」页）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CharactersScreen(container: AppContainer) {
    val vm: CharactersViewModel = viewModel(factory = CharactersViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var editFor by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = { TopAppBar(title = { Text("角色库") }, windowInsets = WindowInsets(0)) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                containerColor = MaterialTheme.colorScheme.primary, // P2-1：跟随主题强调色
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.PersonAdd, contentDescription = "新建角色") }
        },
    ) { inner ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.characters.isEmpty() -> ai.roleplay.ui.components.EmptyState(
                icon = Icons.Filled.Person,
                title = "还没有角色",
                description = "创建角色卡后，可在角色扮演/群聊/对抗中使用。",
                modifier = Modifier.fillMaxSize().padding(inner),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
                verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
            ) {
                items(state.characters, key = { it.entity.id }) { c ->
                    Card(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { editFor = c.entity.id },
                                onLongClick = { deleteFor = c.entity.id },
                            ),
                    ) {
                        Column(Modifier.padding(RSpacing.x4)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 批次2 T-AVATAR：角色卡列表头像。
                                ai.roleplay.ui.components.AvatarImage(
                                    c.entity.avatarUri, c.entity.name, ai.roleplay.ui.theme.RLayout.avatar40,
                                    fallbackColor = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(RSpacing.x3))
                                Text(c.entity.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(
                                    "${c.fieldCount} 字段",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                IconButton(onClick = { editFor = c.entity.id }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.height(20.dp))
                                }
                                IconButton(onClick = { deleteFor = c.entity.id }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(20.dp))
                                }
                            }
                            Text(
                                "模型 ${c.modelName} · 世界 ${c.worldName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(RSpacing.fabEnd)) }
            }
        }
    }

    if (showCreate || editFor != null) {
        CharacterEditDialog(
            container = container,
            vm = vm,
            editingId = editFor,
            onDismiss = { showCreate = false; editFor = null },
        )
    }
    deleteFor?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("删除角色") },
            text = { Text("删除后其字段一并删除，已创建的对话不受影响。") },
            confirmButton = {
                TextButton(onClick = { vm.deleteCharacter(id); deleteFor = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("取消") } },
        )
    }
}

/** 角色编辑器：基础 + 字段设计器（类型/参与提示词/对角色可见/AI可编辑）+ 行为规则 + 专属模型。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CharacterEditDialog(
    container: AppContainer,
    vm: CharactersViewModel,
    editingId: String?,
    onDismiss: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    // 修复闪退：编辑实体从 VM state 读（refresh 已在 IO 线程加载），不在 Composable 主线程直接查库。
    val existing = state.characters.firstOrNull { it.entity.id == editingId }?.entity
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var worldId by remember { mutableStateOf(existing?.worldId) }
    var modelId by remember { mutableStateOf(existing?.modelConfigId) }
    var promptOverride by remember { mutableStateOf(existing?.promptOverride ?: "") }
    var greeting by remember { mutableStateOf(existing?.greeting ?: "") } // 批次2 T-GREET
    var rules by remember {
        mutableStateOf(
            runCatching {
                val a = JSONArray(existing?.behaviorRulesJson ?: "[]")
                (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optString("text")?.ifBlank { null } }
            }.getOrDefault(emptyList()),
        )
    }
    // 修复闪退：字段列表异步加载（IO 线程），不在 Composable 主线程直接查库。
    var fields by remember(editingId) { mutableStateOf<List<CharacterFieldEntity>>(emptyList()) }
    LaunchedEffect(editingId) {
        val eid = editingId
        if (eid != null) {
            fields = withContext(Dispatchers.IO) { container.characterDao.fieldsOf(eid) }
        }
    }
    var showFieldEditor by remember { mutableStateOf<Int?>(null) } // null=关, -1=新建, else=fields 索引
    var pendingFields by remember(editingId) { mutableStateOf<List<DraftField>>(emptyList()) }
    var newRule by remember { mutableStateOf("") }
    // P0-6：已落库字段的删除确认（草稿字段仅内存操作，无需确认）。
    var pendingFieldDelete by remember { mutableStateOf<CharacterFieldEntity?>(null) }

    // 批次2 T-AVATAR：头像选择（复制到应用私有目录后持久 uri）。
    val context = LocalContext.current
    var avatarPath by remember { mutableStateOf(existing?.avatarUri) }
    val avatarScope = rememberCoroutineScope()
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && editingId != null) {
            avatarScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = java.io.File(context.filesDir, "avatars").apply { mkdirs() }
                        val out = java.io.File(dir, "${editingId}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            out.outputStream().use { input.copyTo(it) }
                        } ?: error("无法读取图片")
                        out.absolutePath
                    }.getOrNull()
                }
                if (saved != null) { avatarPath = saved; vm.saveAvatar(editingId, saved) }
            }
        }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = RSpacing.x6).padding(horizontal = RSpacing.screenH).verticalScroll(rememberScrollState())) {
            Text("角色编辑器", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(RSpacing.x2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ai.roleplay.ui.components.AvatarImage(avatarPath, name.ifBlank { "角" }, ai.roleplay.ui.theme.RLayout.avatar56)
                Spacer(Modifier.width(RSpacing.x3))
                OutlinedButton(onClick = { avatarPicker.launch(arrayOf("image/*")) }) {
                    Text(if (avatarPath == null) "选择头像" else "更换头像")
                }
                if (avatarPath != null) {
                    TextButton(onClick = { avatarPath = null; editingId?.let { vm.saveAvatar(it, "") } }) { Text("移除") }
                }
            }
            Spacer(Modifier.height(RSpacing.x2))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("角色名") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RSpacing.x2))

            // ---- 字段设计器 ----
            Text("字段（参与提示词的会注入上下文）", style = MaterialTheme.typography.labelMedium)
            // P2-22：明确即时落库语义，避免「改了字段没保存角色」的困惑
            Text("字段增删改立即生效；其余内容需点底部「保存角色」。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            fields.forEachIndexed { idx, f ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("${f.label}（${f.fieldKey}）", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${f.fieldType} · " + listOfNotNull(
                                if (f.inPrompt) "注入" else null,
                                if (f.visibleToOthers) "他人可见" else null,
                                if (f.aiEditable) "AI可改" else null,
                            ).joinToString(" · ").ifBlank { "不参与" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { vm.toggleFieldFlag(f, "inPrompt") }) {
                        Text(if (f.inPrompt) "注入✓" else "注入", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { vm.toggleFieldFlag(f, "ai") }) {
                        Text(if (f.aiEditable) "AI改✓" else "AI改", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { pendingFieldDelete = f }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除字段", modifier = Modifier.height(18.dp))
                    }
                }
            }
            pendingFields.forEachIndexed { i, f ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("${f.label}（${f.key}）· 待保存", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.type} · ${f.value}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { pendingFields = pendingFields.filterIndexed { j, _ -> j != i } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除字段", modifier = Modifier.height(18.dp))
                    }
                }
            }
            TextButton(onClick = { showFieldEditor = -1 }) { Text("＋ 添加字段") }
            showFieldEditor?.let { idx ->
                FieldEditorDialog(
                    field = fields.getOrNull(idx),
                    onDismiss = { showFieldEditor = null },
                    onSave = { key, label, type, value ->
                        if (editingId != null) {
                            vm.saveField(editingId, fields.getOrNull(idx)?.id, key, label, type, value)
                        } else {
                            pendingFields = pendingFields + DraftField(key, label, type, value)
                        }
                        showFieldEditor = null
                    },
                )
            }

            Spacer(Modifier.height(RSpacing.x2))
            Text("行为规则", style = MaterialTheme.typography.labelMedium)
            rules.forEachIndexed { i, r ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("· $r", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { rules = rules.filterIndexed { j, _ -> j != i } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除规则", modifier = Modifier.height(18.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newRule, onValueChange = { newRule = it },
                    label = { Text("新增规则（如：不得替用户行动）") },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                TextButton(
                    onClick = { if (newRule.isNotBlank()) { rules = rules + newRule.trim(); newRule = "" } },
                ) { Text("添加") }
            }

            Spacer(Modifier.height(RSpacing.x2))
            Text("专属模型", style = MaterialTheme.typography.labelMedium)
            // P2-21：横滑展示全部选项，第 4 个起也能选、已选项也可见。
            Row(
                horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = modelId == null,
                    onClick = { modelId = null },
                    label = { Text("默认", style = MaterialTheme.typography.labelSmall) },
                )
                state.modelOptions.forEach { (id, label) ->
                    FilterChip(
                        selected = modelId == id,
                        onClick = { modelId = id },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Text("绑定世界", style = MaterialTheme.typography.labelMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = worldId == null,
                    onClick = { worldId = null },
                    label = { Text("无", style = MaterialTheme.typography.labelSmall) },
                )
                state.worlds.forEach { (id, label) ->
                    FilterChip(
                        selected = worldId == id,
                        onClick = { worldId = id },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Spacer(Modifier.height(RSpacing.x2))
            OutlinedTextField(
                value = promptOverride, onValueChange = { promptOverride = it },
                label = { Text("角色专属提示词（覆盖式，可空）") },
                minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RSpacing.x2))
            OutlinedTextField(
                value = greeting, onValueChange = { greeting = it },
                label = { Text("开场白（新建会话时自动作为首条消息，可空）") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RSpacing.x3))
            Button(
                onClick = {
                    vm.saveCharacter(editingId, name.trim().ifBlank { "未命名角色" }, worldId, modelId, promptOverride, rules, pendingFields, greeting = greeting)
                    onDismiss()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存角色") }
            Spacer(Modifier.height(RSpacing.x4))
        }
    }
    pendingFieldDelete?.let { f ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除字段",
            description = "字段「${f.label}」将被删除，不可恢复。",
            onConfirm = { vm.deleteField(f.id); pendingFieldDelete = null },
            onDismiss = { pendingFieldDelete = null },
        )
    }
}

@Composable
private fun FieldEditorDialog(
    field: CharacterFieldEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    var key by remember { mutableStateOf(field?.fieldKey ?: "") }
    var label by remember { mutableStateOf(field?.label ?: "") }
    var type by remember { mutableStateOf(field?.fieldType ?: "text") }
    var value by remember {
        mutableStateOf(
            parseJsonScalar(field?.valueJson),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("字段设计器", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("字段键（英文）") }, singleLine = true)
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("显示名（如：性格）") }, singleLine = true)
                Text("类型", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    listOf("text", "number", "bool", "list").forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                OutlinedTextField(
                    value = value, onValueChange = { value = it },
                    label = { Text("值") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key.trim(), label.trim(), type, value) }, enabled = key.isNotBlank()) { Text("保存字段") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** P2-17：JSON 标量安全回读（兼容历史 removeSurrounding 存的未转义值）。 */
internal fun parseJsonScalar(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return runCatching { org.json.JSONTokener(raw).nextValue()?.toString() ?: "" }.getOrDefault(raw.removeSurrounding("\""))
}
