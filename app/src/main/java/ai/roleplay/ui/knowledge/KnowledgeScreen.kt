package ai.roleplay.ui.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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

data class KnowledgeUiState(
    val files: List<Triple<String, String, Boolean>> = emptyList(), // id, name, enabled
    val message: String? = null,
    val loading: Boolean = true,
    val busy: Boolean = false, // P2-14：导入中禁用入口，防连点
)

/** 知识库（任务书 13.2）：txt/md 导入，角色扮演时按关键词命中注入 top 段落。 */
class KnowledgeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(KnowledgeUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            runCatching {
            withContext(Dispatchers.IO) {
                val list = container.knowledgeDao.all().map { Triple(it.id, it.name, it.enabled) }
                _state.update { KnowledgeUiState(files = list, loading = false) }
            }
            }.onFailure { e -> android.util.Log.e("KnowledgeVM", "刷新失败", e) }
        }
    }

    fun importFrom(uri: android.net.Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(message = "导入中…", busy = true)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = container.context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.readText() ?: error("无法读取文件")
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "knowledge.txt"
                    // P2-14：截断有感知，不再静默。
                    val truncated = text.length > 200_000
                    container.knowledgeDao.upsert(
                        ai.roleplay.data.db.entity.KnowledgeFileEntity(
                            id = UUID.randomUUID().toString(),
                            name = name, content = text.take(200_000),
                            enabled = true, createdAt = System.currentTimeMillis(),
                        ),
                    )
                    truncated
                }
            }
            result.fold(
                onSuccess = { truncated ->
                    _state.value = _state.value.copy(
                        message = if (truncated) "导入成功（超过 20 万字符，已截断）" else "导入成功",
                        busy = false,
                    )
                },
                onFailure = { _state.value = _state.value.copy(message = "导入失败：${it.message}", busy = false) },
            )
            load()
        }
    }

    fun toggle(id: String, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.knowledgeDao.all().firstOrNull { it.id == id }?.let {
                    container.knowledgeDao.upsert(it.copy(enabled = enabled))
                }
            }
            load()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.knowledgeDao.delete(id) }
            load()
        }
    }
}

class KnowledgeViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = KnowledgeViewModel(container) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: KnowledgeViewModel = viewModel(factory = KnowledgeViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    // P0-6：知识文件删除确认（标题, 描述, 动作）。
    var pendingDelete by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { vm.importFrom(it) } }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("知识库") },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH)) {
            // P2-14：加载指示 + 导入忙碌态。
            if (state.loading) {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = RSpacing.x6),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
            } else {
                Button(
                    onClick = { picker.launch(arrayOf("text/*", "application/json")) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.busy) "导入中…" else "导入 txt / md 文件") }
            }
            Text(
                "导入的内容按段落切分；角色扮演时与最近对话按关键词匹配，命中最多的段落注入提示词（可开关）。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(RSpacing.x2))
            state.message?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                // P2-14：空态引导。
                if (state.files.isEmpty() && !state.loading) {
                    item {
                        ai.roleplay.ui.components.EmptyState(
                            icon = Icons.Filled.Description,
                            title = "知识库为空",
                            description = "导入 txt/md 文件后，角色扮演时会按关键词自动检索注入相关段落。",
                        )
                    }
                }
                items(state.files, key = { it.first }) { (id, name, enabled) ->
                    Card(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Row(Modifier.padding(RSpacing.x3), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (enabled) "参与检索" else "已停用", style = MaterialTheme.typography.labelSmall,
                                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = enabled, onCheckedChange = { vm.toggle(id, it) })
                            IconButton(onClick = {
                                pendingDelete = Triple(
                                    "删除知识文件",
                                    "「$name」将从知识库删除，不可恢复。",
                                    { vm.delete(id) },
                                )
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.height(18.dp))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(RSpacing.listEnd)) }
            }
        }
    }
    pendingDelete?.let { (title, desc, action) ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = title, description = desc,
            onConfirm = { action(); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
}
