package ai.roleplay.ui.chats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.di.AppContainer
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.ui.theme.RColors
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

data class ChatsUiState(
    val conversations: List<ConversationRow> = emptyList(),
    val loading: Boolean = true,
)

/** 会话列表：真实 Room 数据（无示例数据）。空状态提供可用的「新建会话」。 */
class ChatsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ChatsUiState())
    val state = _state.asStateFlow()

    private val _characters = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val characters = _characters.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                container.messageStore.allConversations() // 全量保留；归档/活跃由 UI 按 showArchived 过滤
            }.sortedWith(
                // P1-6：置顶区在前，组内按 updatedAt 降序（A1-P1-6 钉顶区语义）
                compareByDescending<ai.roleplay.domain.repo.ConversationRow> { convFlag(it, "pinned") }
                    .thenByDescending { it.updatedAt }
            )
            _state.update { it.copy(conversations = list, loading = false) }
            // P2-10：刷新时同步角色列表（导入新角色后新建会话立即可见）。
            withContext(Dispatchers.IO) {
                _characters.value = container.characterDao.all().map { it.id to it.name }
            }
        }
    }

    /** 新建会话 + 根分支（真实写入，杀进程后保留）。 */
    fun createConversation(title: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val convId = UUID.randomUUID().toString()
                val branchId = UUID.randomUUID().toString()
                container.messageStore.createConversation(
                    ConversationRow(convId, convTitle(title, "新对话"), ConversationMode.CHAT, branchId)
                )
                container.messageStore.createBranch(
                    BranchRow(branchId, convId, "主线", null, null, isMain = true)
                )
            }
            refresh()
        }
    }

    fun createConversationFull(
        title: String, mode: ConversationMode,
        characterIds: List<String>, policy: String,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val convId = UUID.randomUUID().toString()
                val branchId = UUID.randomUUID().toString()
                container.messageStore.createConversation(
                    ConversationRow(
                        convId, convTitle(title, "新对话"), mode, branchId,
                        characterIdsJson = JSONArray().apply { characterIds.forEach { put(it) } }.toString(),
                        orchestratorPolicy = policy,
                    )
                )
                container.messageStore.createBranch(
                    BranchRow(branchId, convId, "主线", null, null, isMain = true)
                )
                // 批次2 T-GREET：角色扮演/自定义模式自动插入角色开场白为首条 AI 消息
                if ((mode == ConversationMode.ROLEPLAY || mode == ConversationMode.CUSTOM) && characterIds.isNotEmpty()) {
                    val ch = container.characterDao.get(characterIds.first())
                    val greet = ch?.greeting?.trim().orEmpty()
                    if (greet.isNotEmpty()) {
                        container.insertDelete.insertAgentMessage(convId, 1, greet, speakerId = ch?.id)
                    }
                }
            }
            refresh()
        }
    }

    fun renameConversation(convId: String, title: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.messageStore.renameConversation(convId, title.trim())
            }
            refresh()
        }
    }

    // P2-12：归档 / 取消归档。
    /** P1-6：置顶/取消置顶（settingsJson.pinned；置顶会话列表钉顶）。 */
    fun setPinned(convId: String, pinned: Boolean) {
        viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setConversationFlag(convId, "pinned", pinned) }; refresh() }
    }

    /** P1-6：锁定/解锁（settingsJson.locked；锁定时聊天内隐藏消息编辑/删除）。 */
    fun setLocked(convId: String, locked: Boolean) {
        viewModelScope.launch { withContext(Dispatchers.IO) { container.messageStore.setConversationFlag(convId, "locked", locked) }; refresh() }
    }

    /** P2：单会话分享导出——构建 Markdown（纯构建；SAF 写入由 UI 层 launcher 完成）。 */
    fun buildConversationMarkdown(convId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val md = withContext(Dispatchers.IO) {
                runCatching {
                    val conv = container.messageStore.getConversation(convId) ?: return@runCatching null
                    val bid = conv.activeBranchId ?: return@runCatching null
                    val rows = container.messageStore.branchMessagesWithContent(bid)
                    val chars = container.characterDao.all().associate { it.id to it.name }
                    val agents = container.agentDao.all().associate { it.id to it.name }
                    ai.roleplay.domain.export.ConversationExporter.buildMarkdown(
                        title = convTitle(conv.title, "未命名会话"),
                        rows = rows,
                        nameResolver = { sid -> sid?.let { chars[it] ?: agents[it] } },
                    )
                }.getOrNull()
            }
            if (md != null) onReady(md)
        }
    }

    fun setArchived(convId: String, archived: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.messageStore.setArchived(convId, archived) }
            refresh()
        }
    }

    // P2-12：级联删除会话（UI 侧有确认框）。
    fun deleteConversation(convId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.messageStore.deleteConversationCascade(convId) }
            refresh()
        }
    }
}

class ChatsViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        ChatsViewModel(container) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(container: AppContainer, onOpen: (String) -> Unit) {
    val vm: ChatsViewModel = viewModel(factory = ChatsViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    ai.roleplay.ui.components.RefreshOnResume { vm.refresh() }
    var showCreate by remember { mutableStateOf(false) }
    var renameFor by remember { mutableStateOf<ConversationRow?>(null) }
    var menuFor by remember { mutableStateOf<ConversationRow?>(null) } // P2-12：长按菜单
    var deleteFor by remember { mutableStateOf<ConversationRow?>(null) }
    // 复查 P1 修复：归档视图开关（否则「取消归档」不可达，归档成单向陷阱）。
    var showArchived by remember { mutableStateOf(false) }
    // P2：单会话分享导出（SAF Markdown；VM 纯构建，UI 写入）
    var exportFor by remember { mutableStateOf<ai.roleplay.domain.repo.ConversationRow?>(null) }
    val exportContext = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val conv = exportFor
        exportFor = null
        if (uri != null && conv != null) {
            vm.buildConversationMarkdown(conv.id) { md ->
                runCatching { exportContext.contentResolver.openOutputStream(uri)?.use { it.write(md.toByteArray()) } }
            }
        }
    }
    // 批次2：会话搜索（标题内存过滤，会话量级无需 DAO LIKE）。
    var query by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            // 根 Scaffold 已消费状态栏 inset；置 0 避免双重内边距
            TopAppBar(
                title = { Text(if (showArchived) "会话 · 已归档" else "会话") },
                windowInsets = WindowInsets(0),
                actions = {
                    IconButton(onClick = {
                        searchActive = !searchActive
                        if (!searchActive) query = ""
                    }) {
                        Icon(
                            if (searchActive) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = if (searchActive) "关闭搜索" else "搜索会话",
                        )
                    }
                    IconButton(onClick = { showArchived = !showArchived }) {
                        Icon(
                            if (showArchived) Icons.Filled.Forum else Icons.Filled.Archive,
                            contentDescription = if (showArchived) "返回活跃会话" else "查看已归档",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                // P2-1：跟随主题强调色（含用户自选）。
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "新建会话")
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.conversations.isEmpty() -> ai.roleplay.ui.components.EmptyState(
                    icon = Icons.Filled.ChatBubbleOutline,
                    title = "还没有会话",
                    description = "新建一个会话开始对话。所有数据保存在本机。",
                    actionLabel = "新建会话",
                    onAction = { showCreate = true },
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = RSpacing.screenH, end = RSpacing.screenH, top = RSpacing.x2, bottom = RSpacing.fabEnd
                    ),
                    verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
                ) {
                    if (searchActive) {
                        item(key = "search") {
                            OutlinedTextField(
                                value = query, onValueChange = { query = it },
                                placeholder = { Text("搜索会话标题…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    val q = query.trim()
                    val visible = state.conversations.filter {
                        it.archived == showArchived && (q.isBlank() || it.title.contains(q, ignoreCase = true))
                    }
                    if (visible.isEmpty() && (showArchived || q.isNotBlank())) {
                        item {
                            Text(
                                when {
                                    q.isNotBlank() -> "没有标题包含「$q」的会话。"
                                    else -> "没有已归档的会话。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(visible, key = { it.id }) { conv ->
                        ConversationCard(
                            conv,
                            onClick = { onOpen(conv.id) },
                            onLongPress = { menuFor = conv }, // P2-12：长按出菜单（重命名/归档/删除）
                        )
                    }
                }
            }
        }
    }

    renameFor?.let { conv ->
        RenameDialog(
            initial = conv.title,
            onDismiss = { renameFor = null },
            onConfirm = { vm.renameConversation(conv.id, it); renameFor = null },
        )
    }

    // P2-12：会话操作菜单。
    menuFor?.let { conv ->
        ModalBottomSheet(onDismissRequest = { menuFor = null }) {
            Column(Modifier.padding(bottom = RSpacing.x6)) {
                Text(
                    convTitle(conv.title, "未命名会话"),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = RSpacing.screenH, vertical = RSpacing.x2),
                )
                MenuAction(Icons.Filled.Edit, "重命名", { menuFor = null; renameFor = conv })
                MenuAction(Icons.Filled.Archive, if (conv.archived) "取消归档" else "归档", { menuFor = null; vm.setArchived(conv.id, !conv.archived) })
                MenuAction(Icons.Filled.PushPin, if (convFlag(conv, "pinned")) "取消置顶" else "置顶", { menuFor = null; vm.setPinned(conv.id, !convFlag(conv, "pinned")) })
                MenuAction(Icons.Filled.Lock, if (convFlag(conv, "locked")) "解锁会话" else "锁定会话", { menuFor = null; vm.setLocked(conv.id, !convFlag(conv, "locked")) })
                MenuAction(Icons.Filled.Share, "分享导出", {
                    menuFor = null
                    exportFor = conv
                    val safe = conv.title.ifBlank { "会话" }.replace(' ', '_').take(40)
                    exportLauncher.launch("$safe.md")
                })
                MenuAction(Icons.Filled.Delete, "删除", { menuFor = null; deleteFor = conv }, danger = true)
            }
        }
    }
    deleteFor?.let { conv ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除会话",
            description = "会话「${convTitle(conv.title, "未命名会话")}」的消息、版本、分支与统计将被一并删除，不可恢复。",
            onConfirm = { vm.deleteConversation(conv.id); deleteFor = null },
            onDismiss = { deleteFor = null },
        )
    }

    if (showCreate) {
        val characters by vm.characters.collectAsStateWithLifecycle()
        CreateConversationDialog(
            onDismiss = { showCreate = false },
            characters = characters,
            onCreate = { title, mode, characterIds, policy ->
                vm.createConversationFull(title, mode, characterIds, policy)
                showCreate = false
            },
        )
    }
}

/** P1-6：解析会话级设置标志（settingsJson 键，坏 JSON 回落 false）。 */
private fun convFlag(c: ai.roleplay.domain.repo.ConversationRow, key: String): Boolean =
    runCatching { org.json.JSONObject(c.settingsJson).optBoolean(key, false) }.getOrDefault(false)

// 批次3阶段1：菜单项改标准样式（Material 图标 + 文字），废弃 emoji。
@Composable
private fun MenuAction(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit, danger: Boolean = false) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(RSpacing.x3))
            Text(
                text,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}


@Composable
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun ConversationCard(conv: ConversationRow, onClick: () -> Unit, onLongPress: () -> Unit) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        // 视觉审查重设计（baseline-main.png）：首字母头像 + 标题/元信息双行 + 压缩内距 → 密度对齐 M3 ListItem
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = RSpacing.x3, vertical = RSpacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val title0 = convTitle(conv.title, "未命名会话")
            Box(
                Modifier.size(38.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title0.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(RSpacing.x3))
            Column(Modifier.weight(1f)) {
                Text(
                    title0,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    modeLabel(conv.mode) + (if (conv.updatedAt > 0) " · " + ai.roleplay.ui.chat.relativeTime(conv.updatedAt) else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(RSpacing.x2))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun modeLabel(mode: ConversationMode): String = when (mode) {
    ConversationMode.CHAT -> "普通聊天"
    ConversationMode.ROLEPLAY -> "角色扮演"
    ConversationMode.GROUP -> "多角色群聊"
    ConversationMode.ARENA -> "对抗模式"
    ConversationMode.CUSTOM -> "自定义"
}

@Composable
private fun CreateConversationDialog(
    onDismiss: () -> Unit,
    characters: List<Pair<String, String>>,
    onCreate: (String, ConversationMode, List<String>, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(ConversationMode.CHAT) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var policy by remember { mutableStateOf("fixed") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建会话（标题可留空，AI 自动生成）", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("会话名（留空 = AI 自动生成）") }, singleLine = true,
                )
                Text("模式", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    listOf(
                        ConversationMode.CHAT to "普通",
                        ConversationMode.ROLEPLAY to "角色扮演",
                        ConversationMode.GROUP to "群聊",
                        ConversationMode.ARENA to "对抗",
                    ).forEach { (m, label) ->
                        FilterChip(selected = mode == m, onClick = { mode = m },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                if (mode != ConversationMode.CHAT) {
                    Text("参与者（已选 ${selected.size}）", style = MaterialTheme.typography.labelMedium)
                    if (characters.isEmpty()) {
                        Text("还没有角色，先到「角色」页创建。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column {
                        characters.forEach { (id, name) ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()) {
                                Checkbox(checked = id in selected, onCheckedChange = { c ->
                                    selected = if (c) selected + id else selected - id
                                })
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (mode == ConversationMode.GROUP || mode == ConversationMode.ARENA) {
                        Text("发言策略", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                            listOf("fixed" to "固定", "round_robin" to "轮流", "random" to "随机", "director" to "导演").forEach { (p, label) ->
                                FilterChip(selected = policy == p, onClick = { policy = p },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(title.trim(), mode, selected.toList(), policy) },
                enabled = mode == ConversationMode.CHAT || selected.isNotEmpty(),
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun RenameDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名会话（之后标题不再自动更新）", style = MaterialTheme.typography.titleSmall) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 数据修复：历史遗留/导入产物中的 "null" 字符串标题视为空（视觉子代理基线审查发现的真实 bug）。 */
private fun convTitle(raw: String?, fallback: String): String {
    val t = raw?.trim().orEmpty()
    return if (t.isEmpty() || t.equals("null", ignoreCase = true)) fallback else t
}
