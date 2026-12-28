package ai.roleplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.data.db.entity.ToolServiceEntity
import ai.roleplay.di.AppContainer
import ai.roleplay.domain.tools.SearchExecutor
import ai.roleplay.domain.tools.startToolRun
import ai.roleplay.domain.tools.SearchOutcome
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

/** 工具服务管理 VM（一期：搜索服务）。 */
class ToolServicesViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val services: List<ToolServiceEntity> = emptyList(),
        val loading: Boolean = true,
        val busy: Boolean = false,
        val message: String? = null,
        val defaultSearchServiceId: String? = null, // W2：默认搜索服务（既有字段接线）
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _state.update { it.copy(services = container.toolDao.byKind("search"), defaultSearchServiceId = container.toolDao.getDefaults()?.defaultSearchServiceId, loading = false) }
            }
        }
    }

    /** W2：设默认搜索服务（app_defaults.defaultSearchServiceId——首次接线）。 */
    fun setDefault(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val cur = container.toolDao.getDefaults()
                    ?: ai.roleplay.data.db.entity.AppDefaultsEntity(id = "default", updatedAt = System.currentTimeMillis())
                container.toolDao.upsertDefaults(cur.copy(defaultSearchServiceId = id, updatedAt = System.currentTimeMillis()))
            }
            refresh()
        }
    }

    fun save(service: ToolServiceEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.toolDao.upsert(service) }
            refresh()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.toolDao.delete(id) }
            refresh()
        }
    }

    /** 测试连接：用样例查询真实调用一次。 */
    fun test(id: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val svc = withContext(Dispatchers.IO) { container.toolDao.getService(id) }
            if (svc == null) {
                _state.update { it.copy(busy = false) }
                onResult("连接失败：服务不存在")
                return@launch
            }
            // W0-10：tool_run 生命周期记录（此前零写入）
            val handle = container.toolDao.startToolRun(null, null, svc.id, "search", svc.name, "{\"query\":\"测试测试\"}")
            handle.running()
            val outcome = try {
                withContext(Dispatchers.IO) {
                    val key = svc.apiKeyEnc?.let { runCatching { container.secretCipher.decrypt(it) }.getOrNull() }
                    SearchExecutor().execute(svc, key, "测试测试")
                }
            } catch (ce: kotlin.coroutines.cancellation.CancellationException) {
                handle.cancelled(); throw ce
            }
            when (outcome) {
                is SearchOutcome.Success -> handle.success(
                    org.json.JSONObject().put("count", outcome.results.size).put("durationMs", outcome.durationMs).toString(),
                )
                is SearchOutcome.Failure -> handle.failure(outcome.message)
            }
            _state.update { it.copy(busy = false) }
            onResult(
                when (outcome) {
                    is SearchOutcome.Success -> "连接成功 · ${outcome.durationMs}ms · ${outcome.results.size} 条结果" +
                        (outcome.results.firstOrNull()?.let { "\n示例：${it.title}" } ?: "")
                    is SearchOutcome.Failure -> "连接失败：${outcome.message}"
                }
            )
        }
    }
}

class ToolServicesViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = ToolServicesViewModel(container) as T
}

/** 设置 → 工具服务（一期：联网搜索）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolServicesScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: ToolServicesViewModel = viewModel(factory = ToolServicesViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ToolServiceEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<ToolServiceEntity?>(null) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("工具服务") },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = null; showEditor = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "添加服务") }
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            item {
                Text(
                    "联网搜索服务：配置后在聊天输入栏点 🔍 即可把搜索结果注入下一条消息。支持任意兼容「查询模板 + 响应解析」的搜索 API。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!state.loading && state.services.isEmpty()) {
                item {
                    Text("暂无搜索服务。点右下角 + 添加（如 Serper/Tavily/Brave 或自建代理）。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(state.services.size) { i ->
                val s = state.services[i]
                Card(
                    shape = RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(Modifier.padding(RSpacing.x4)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                s.name + if (s.id == state.defaultSearchServiceId) " · 默认" else "",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (s.enabled) "启用" else "停用",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (s.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(s.baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Row(Modifier.padding(top = RSpacing.x1)) {
                            TextButton(onClick = { editing = s; showEditor = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.width(16.dp))
                                Text(" 编辑", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { testResult = null; vm.test(s.id) { testResult = it } }, enabled = !state.busy) {
                                Text(if (state.busy) "测试中…" else "测试连接", style = MaterialTheme.typography.labelSmall)
                            }
                            if (s.id != state.defaultSearchServiceId) {
                                TextButton(onClick = { vm.setDefault(s.id) }, enabled = s.enabled) {
                                    Text(" 设为默认", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = { deleteFor = s }) {
                                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.width(16.dp))
                                Text(" 删除", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    testResult?.let { msg ->
        AlertDialog(
            onDismissRequest = { testResult = null },
            title = { Text("测试结果") },
            text = { Text(msg, style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { testResult = null }) { Text("关闭") } },
        )
    }
    deleteFor?.let { s ->
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除搜索服务",
            description = "「${s.name}」将被删除。",
            onConfirm = { vm.delete(s.id); deleteFor = null },
            onDismiss = { deleteFor = null },
        )
    }
    if (showEditor) {
        ServiceEditorDialog(
            initial = editing,
            onDismiss = { showEditor = false; editing = null },
            onSave = { s, newKey ->
                val encrypted = if (newKey != null && newKey.isNotBlank()) {
                    s.copy(apiKeyEnc = container.secretCipher.encrypt(newKey))
                } else s
                vm.save(encrypted); showEditor = false; editing = null
            },
        )
    }
}

@Composable
private fun ServiceEditorDialog(
    initial: ToolServiceEntity?,
    onDismiss: () -> Unit,
    onSave: (ToolServiceEntity, String?) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "https://") }
    var authMode by remember { mutableStateOf(initial?.authMode ?: "header_bearer") }
    var hasKey by remember { mutableStateOf(initial?.apiKeyEnc != null) }
    var keyInput by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(runCatching { JSONObject(initial?.requestTemplateJson ?: "{}") }.getOrDefault(JSONObject()).optString("method", "GET")) }
    var path by remember { mutableStateOf(runCatching { JSONObject(initial?.requestTemplateJson ?: "{}") }.getOrDefault(JSONObject()).optString("path", "/search")) }
    var queryTemplate by remember { mutableStateOf(runCatching { JSONObject(initial?.requestTemplateJson ?: "{}") }.getOrDefault(JSONObject()).optString("queryTemplate", "?q={query}&key={key}")) }
    var bodyTemplate by remember { mutableStateOf(runCatching { JSONObject(initial?.requestTemplateJson ?: "{}") }.getOrDefault(JSONObject()).optString("bodyTemplate", "")) }
    var resultsPath by remember { mutableStateOf(runCatching { JSONObject(initial?.responseParseJson ?: "{}") }.getOrDefault(JSONObject()).optString("resultsPath", "$.results")) }
    var titlePath by remember { mutableStateOf(runCatching { JSONObject(initial?.responseParseJson ?: "{}") }.getOrDefault(JSONObject()).optString("titlePath", "title")) }
    var urlPath by remember { mutableStateOf(runCatching { JSONObject(initial?.responseParseJson ?: "{}") }.getOrDefault(JSONObject()).optString("urlPath", "url")) }
    var snippetPath by remember { mutableStateOf(runCatching { JSONObject(initial?.responseParseJson ?: "{}") }.getOrDefault(JSONObject()).optString("snippetPath", "snippet")) }
    var maxResults by remember { mutableStateOf((initial?.maxResults ?: 5).toString()) }
    var enabled by remember { mutableStateOf(initial?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加搜索服务" else "编辑搜索服务") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RSpacing.x2),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL（仅 https）") }, singleLine = true)
                Text("认证方式", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    listOf("header_bearer" to "Bearer", "header_x_key" to "X-Key", "query_param" to "Query", "none" to "无").forEach { (v, l) ->
                        FilterChip(selected = authMode == v, onClick = { authMode = v }, label = { Text(l, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                OutlinedTextField(
                    value = keyInput, onValueChange = { keyInput = it },
                    label = { Text(if (hasKey) "API Key（留空保留原值）" else "API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Text("请求模板", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                    FilterChip(selected = method == "GET", onClick = { method = "GET" }, label = { Text("GET", style = MaterialTheme.typography.labelSmall) })
                    FilterChip(selected = method == "POST", onClick = { method = "POST" }, label = { Text("POST", style = MaterialTheme.typography.labelSmall) })
                }
                OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text("路径（如 /search）") }, singleLine = true)
                OutlinedTextField(value = queryTemplate, onValueChange = { queryTemplate = it }, label = { Text("查询模板（{query}/{key} 占位）") }, singleLine = true)
                if (method == "POST") {
                    OutlinedTextField(value = bodyTemplate, onValueChange = { bodyTemplate = it }, label = { Text("请求体模板（JSON，可用 {query}）") }, minLines = 2)
                }
                Text("响应解析（JsonPath 简写）", style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(value = resultsPath, onValueChange = { resultsPath = it }, label = { Text("结果数组路径（如 $.results 或 $.web.results）") }, singleLine = true)
                OutlinedTextField(value = titlePath, onValueChange = { titlePath = it }, label = { Text("条目标题路径") }, singleLine = true)
                OutlinedTextField(value = urlPath, onValueChange = { urlPath = it }, label = { Text("条目链接路径") }, singleLine = true)
                OutlinedTextField(value = snippetPath, onValueChange = { snippetPath = it }, label = { Text("条目摘要路径") }, singleLine = true)
                OutlinedTextField(
                    value = maxResults, onValueChange = { maxResults = it.filter { c -> c.isDigit() } },
                    label = { Text("最大结果数") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Text("启用", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val requestTmpl = JSONObject()
                        .put("method", method).put("path", path.trim())
                        .put("queryTemplate", queryTemplate.trim())
                        .apply { if (bodyTemplate.isNotBlank()) put("bodyTemplate", bodyTemplate.trim()) }
                        .toString()
                    val parseTmpl = JSONObject()
                        .put("resultsPath", resultsPath.trim()).put("titlePath", titlePath.trim())
                        .put("urlPath", urlPath.trim()).put("snippetPath", snippetPath.trim())
                        .toString()
                    onSave(
                        ToolServiceEntity(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            kind = "search",
                            name = name.trim().ifBlank { "搜索服务" },
                            baseUrl = baseUrl.trim(),
                            apiKeyEnc = initial?.apiKeyEnc, // 新 Key 由调用方加密后覆盖
                            authMode = authMode,
                            requestTemplateJson = requestTmpl,
                            responseParseJson = parseTmpl,
                            maxResults = maxResults.toIntOrNull() ?: 5,
                            timeoutMs = initial?.timeoutMs ?: 15000,
                            enabled = enabled,
                            sortOrder = initial?.sortOrder ?: 0,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis(),
                        ),
                        keyInput.ifBlank { null },
                    )
                },
                enabled = name.isNotBlank() && baseUrl.startsWith("https://"),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}