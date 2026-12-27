package ai.roleplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.model.ModelVendor
import ai.roleplay.data.provider.ReasoningSpecs
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import ai.roleplay.ui.chat.levelLabel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.rememberReorderableLazyColumnState

/**
 * 供应商详情页（独立页面，非弹窗/非卡片展开）：
 * 供应商信息编辑、模型列表（厂商分组 + 丝滑拖动排序 [org.burnoutcrew.reorderable]）、
 * 动态拉取、手动添加、连通性测试、思考档位调整（docs/providers.md §7）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderDetailScreen(
    container: AppContainer,
    providerId: String,
    onBack: () -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val vm: ProvidersViewModel = viewModel(factory = ProvidersViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val testResult by vm.testResult.collectAsStateWithLifecycle()
    val fetchedModels by vm.fetchedModels.collectAsStateWithLifecycle()
    val loadingModels by vm.loadingModels.collectAsStateWithLifecycle()
    val fetchError by vm.fetchError.collectAsStateWithLifecycle()

    val provider = state.providers.firstOrNull { it.id == providerId }
    val models = state.modelConfigs.filter { it.providerId == providerId }
    val manualMode = models.any { it.sortOrder > 0 }
    val probeProgress by vm.probeProgress.collectAsStateWithLifecycle()

    var showEdit by remember { mutableStateOf(false) }
    var showFetch by remember { mutableStateOf(false) }
    var showManualAdd by remember { mutableStateOf(false) }
    var showProbe by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var collapsedVendors by remember { mutableStateOf(setOf<String>()) }
    var pendingDeleteModel by remember { mutableStateOf<String?>(null) } // P1-28：模型删除确认
    // P1-27：测试结果改 Snackbar 呈现（此前渲染在长列表底部，看不到）。
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(testResult) {
        val tr = testResult ?: return@LaunchedEffect
        if (tr != "测试中…") {
            snackbarHostState.showSnackbar(tr, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
    // P1-25：回前台刷新（从模型编辑页返回时数据不陈旧）。
    ai.roleplay.ui.components.RefreshOnResume { vm.refresh() }

    // 手动模式的拖拽状态（须在 Composable 上下文创建，不能放进 LazyColumn 的 LazyListScope）
    val lazyListState = rememberLazyListState()
    val manualOrdered = models.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
    val reorderState = rememberReorderableLazyColumnState(lazyListState) { from, to ->
        val ids = manualOrdered.map { it.id }.toMutableList()
        if (from.index < ids.size && to.index < ids.size) {
            val moved = ids.removeAt(from.index)
            ids.add(to.index, moved)
            vm.reorderModels(ids)
        }
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(provider?.name ?: "供应商", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showFetch = true }) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = "拉取模型列表")
                    }
                    IconButton(onClick = { showManualAdd = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "手动添加模型")
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).padding(RSpacing.screenH),
            state = lazyListState, // P1-24：reorderable 的 lazyListState 必须传给 LazyColumn，否则拖动排序失效
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            // ---- 供应商信息卡 ----
            item {
                Card(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(Modifier.padding(RSpacing.x4)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (provider?.enabled == true) "已启用" else "已停用",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (provider?.enabled == true) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    provider?.baseUrl ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Key ${if (provider?.hasKey == true) provider.keyMask else "未配置"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { showEdit = true }) { Text("编辑") }
                            // P0-7：删除入口（此前 confirmDelete 对话框是死代码，无任何触发点）。
                            TextButton(onClick = { confirmDelete = true }) {
                                Text("删除", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // ---- 模型列表头 ----
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("模型（${models.size}）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (manualMode) {
                        TextButton(onClick = { vm.resetModelOrder(providerId) }) { Text("恢复厂商排序") }
                    } else if (models.size > 1) {
                        TextButton(onClick = { vm.enableManualOrder(providerId) }) { Text("自定义排序") }
                    }
                }
                Text(
                    if (manualMode) "手动模式 · 长按拖柄上下拖动"
                    else "按厂商分组 · 点「自定义排序」后可拖动",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { showProbe = true }) { Text("推理档位检测") }
            }

            if (models.isEmpty()) {
                item {
                    Text(
                        "还没有模型。点右上角云下载图标从供应商拉取，或手动添加。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---- 模型列表：手动模式 = 丝滑拖拽（reorderable 库）；自动模式 = 厂商分组只读 ----
            if (manualMode) {
                items(manualOrdered, key = { it.id }) { m ->
                    ReorderableItem(reorderState, key = m.id) { dragging ->
                        ModelRow(
                            model = m,
                            dragging = dragging,
                            onTap = { onOpenModel(m.id) },
                            onTest = { vm.testModelConfig(m.id) },
                            onDelete = { pendingDeleteModel = m.id }, // P1-28
                            dragHandle = {
                                Icon(
                                    Icons.Filled.DragHandle,
                                    contentDescription = "拖动排序",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // P3-22：触控区扩到 48dp（原 24dp 低于最小交互尺寸）。
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .draggableHandle(dragGestureDetector = DragGestureDetector.LongPress),
                                )
                            },
                        )
                    }
                }
            } else {
                // 自动模式：厂商为可折叠卡片，模型收在卡片内
                val grouped = models
                    .groupBy { ModelVendor.of(it.model) }
                    .toSortedMap(compareBy<String> { it == "其他" }.thenBy { it.lowercase() })
                grouped.forEach { (vendor, list) ->
                    item(key = "card-$vendor") {
                        VendorCard(
                            vendor = vendor,
                            models = list.sortedBy { it.model.lowercase() },
                            collapsed = vendor in collapsedVendors,
                            onToggle = {
                                collapsedVendors = if (vendor in collapsedVendors) {
                                    collapsedVendors - vendor
                                } else {
                                    collapsedVendors + vendor
                                }
                            },
                            onTapModel = { onOpenModel(it) },
                            onTest = { vm.testModelConfig(it) },
                            onDelete = { pendingDeleteModel = it }, // P1-28
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(RSpacing.listEnd)) }
        }
    }

    if (showEdit && provider != null) {
        EditProviderDialog(provider, onDismiss = { showEdit = false }, vm = vm)
    }
    if (showFetch) {
        FetchModelsDialog(
            providerName = provider?.name ?: "",
            models = fetchedModels,
            existing = vm.existingModelsOf(providerId),
            loading = loadingModels,
            error = fetchError,
            onRetry = { vm.fetchModels(providerId) },
            onConfirm = { ids, checkedFirst ->
                vm.addFetchedModels(providerId, ids, checkedFirst)
                showFetch = false
            },
            onDismiss = { showFetch = false },
        )
    }
    if (showManualAdd) {
        ManualAddDialog(providerId, onDismiss = { showManualAdd = false }, onSave = { name, model ->
            vm.saveModelConfig(null, name.ifBlank { model }, providerId, model)
            showManualAdd = false
        })
    }
    if (showProbe) {
        ProbeDialog(
            models = models,
            progress = probeProgress,
            onStart = { ids -> vm.probeReasoningLevels(providerId, ids) },
            onCancel = { vm.cancelProbe() },
            onDismiss = { showProbe = false },
        )
    }
    if (confirmDelete && provider != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除供应商") },
            text = { Text("将删除「${provider.name}」及其全部模型配置，已保存的对话不受影响。") },
            confirmButton = {
                TextButton(onClick = { vm.deleteProvider(provider.id); confirmDelete = false; onBack() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
    // P1-28：删除模型配置确认。
    pendingDeleteModel?.let { mid ->
        val m = state.modelConfigs.firstOrNull { it.id == mid }
        ai.roleplay.ui.components.ConfirmDeleteDialog(
            title = "删除模型配置",
            description = "「${m?.let { ModelVendor.displayTitle(it.name.takeIf { n -> n != it.model }, it.model) } ?: mid}」及其参数/能力设置将被删除，不可恢复。",
            onConfirm = { vm.deleteModelConfig(mid); pendingDeleteModel = null },
            onDismiss = { pendingDeleteModel = null },
        )
    }
}

/** 厂商可折叠卡片：头部厂商名+模型数，模型收在卡片内。 */
@Composable
private fun VendorCard(
    vendor: String,
    models: List<ModelConfigUi>,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onTapModel: (String) -> Unit,
    onTest: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = RSpacing.x4, vertical = RSpacing.x3),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ModelVendor.vendorName(vendor), style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${models.size} 个模型",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (collapsed) "展开 ▾" else "收起 ▴",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!collapsed) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                models.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    ModelRow(
                        model = m,
                        dragging = false,
                        onTap = { onTapModel(m.id) },
                        onTest = { onTest(m.id) },
                        onDelete = { onDelete(m.id) },
                        dragHandle = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelRow(
    model: ModelConfigUi,
    dragging: Boolean,
    onTap: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
    dragHandle: (@Composable () -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceVariant
                else androidx.compose.ui.graphics.Color.Transparent,
            )
            .clickable(onClick = onTap)
            .padding(start = RSpacing.x2, end = RSpacing.x1, top = RSpacing.x1, bottom = RSpacing.x1),
    ) {
        if (dragHandle != null) dragHandle()
        Column(Modifier.weight(1f).padding(horizontal = RSpacing.x2)) {
            Text(
                ModelVendor.displayTitle(model.name.takeIf { it != model.model }, model.model),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis, // P2-15
            )
            Text(
                ModelVendor.cleanId(model.model),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis, // P2-15
            )
        }
        model.configuredLevel?.let { lv ->
            Text(
                levelLabel(lv),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = RSpacing.x1),
            )
        }
        IconButton(onClick = onTest) { Icon(Icons.Filled.Speed, contentDescription = "连通性测试") }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
    }
}

@Composable
private fun EditProviderDialog(provider: ProviderUi, onDismiss: () -> Unit, vm: ProvidersViewModel) {
    var name by remember { mutableStateOf(provider.name) }
    var baseUrl by remember { mutableStateOf(provider.baseUrl) }
    var key by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(provider.enabled) }
    var protocol by remember { mutableStateOf(provider.protocol.ifBlank { "openai_compat" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑供应商") },
        text = {
            // P1-26：小屏/键盘下可滚动；P1-32：Key 掩码 + 一键清除。
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                ProtocolSelector(protocol) { protocol = it }
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text(baseUrlLabel(protocol)) }, singleLine = true)
                OutlinedTextField(
                    value = key, onValueChange = { key = it },
                    label = { Text("API Key（留空保留原值）") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        if (key.isNotEmpty()) {
                            IconButton(onClick = { key = "" }) { Icon(Icons.Filled.Close, contentDescription = "清除") }
                        }
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Text("启用", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    vm.saveProvider(provider.id, name.trim(), baseUrl.trim(), protocol, key.ifBlank { null }, enabled)
                    onDismiss()
                },
                enabled = name.isNotBlank() && baseUrl.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ManualAddDialog(providerId: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {    var model by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动添加模型") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text("模型 id（如 deepseek-chat）") }, singleLine = true,
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("显示名（可选，默认同模型 id）") }, singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), model.trim()) },
                enabled = model.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun FetchModelsDialog(
    providerName: String,
    models: List<String>?,
    existing: Set<String>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onConfirm: (List<String>, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { onRetry() }
    // 已添加的模型预勾选（保持已勾选项）
    val selected = remember { mutableStateOf<Set<String>>(emptySet()) }
    androidx.compose.runtime.LaunchedEffect(models) {
        selected.value = models?.filter { it in existing }?.toSet() ?: emptySet()
    }
    var checkedFirst by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("拉取模型 · $providerName") },
        text = {
            // P1-26：小屏可滚动。
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                when {
                    loading -> Text("正在从供应商拉取模型列表…", style = MaterialTheme.typography.bodyMedium)
                    error != null -> {
                        ai.roleplay.ui.components.CopyableErrorRow("拉取失败：$error")
                        TextButton(onClick = onRetry) { Text("重试") }
                        Text(
                            "若该供应商不支持 /models 端点，请改用右上角「手动添加」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    models != null -> {
                        if (models.isEmpty()) {
                            Text("供应商返回了空列表。", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "共 ${models.size} 个，已选 ${selected.value.size}" +
                                        (if (existing.isNotEmpty()) " · 已有 ${existing.size} 预勾选" else ""),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    selected.value = if (selected.value.size == models.size) emptySet() else models.toSet()
                                }) { Text(if (selected.value.size == models.size) "全不选" else "全选") }
                            }
                            LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                                items(models) { m ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        androidx.compose.material3.Checkbox(
                                            checked = m in selected.value,
                                            onCheckedChange = { checked ->
                                                selected.value = if (checked) selected.value + m else selected.value - m
                                            },
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                ModelVendor.pretty(m),
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis, // P2-15
                                            )
                                            Text(
                                                m,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis, // P2-15
                                            )
                                            if (m in existing) {
                                                Text(
                                                    "已添加",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(RSpacing.x2))
                            Text("保存后顺序", style = MaterialTheme.typography.labelMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.RadioButton(
                                    selected = !checkedFirst,
                                    onClick = { checkedFirst = false },
                                )
                                Text("默认（厂商分组）", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.padding(horizontal = RSpacing.x2))
                                androidx.compose.material3.RadioButton(
                                    selected = checkedFirst,
                                    onClick = { checkedFirst = true },
                                )
                                Text("已选在前", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selected.value.toList(), checkedFirst) },
                // P3-19：勾选项全是已有时禁用保存（避免「零新增」假成功）。
                enabled = !models.isNullOrEmpty() && selected.value.any { it !in existing },
            ) { Text("保存(${selected.value.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 推理档位实测探测：全部模型可见（启发式开关/恒开型默认不勾、可强制），顺序执行并写入结果。 */
@Composable
private fun ProbeDialog(
    models: List<ModelConfigUi>,
    progress: ProvidersViewModel.ProbeProgress?,
    onStart: (List<String>) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 启发式判定为 toggle/always 的默认不勾选，但用户可强制勾选探测
    val heuristicSkip = models.filter { it.spec.mode == "toggle" || it.spec.mode == "always" }.map { it.id }.toSet()
    // P1-29：选中状态跨模型列表刷新保持（探测写入结果后不再重置勾选）。
    val selected = remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(models) {
        if (selected.value == null) selected.value = models.filter { it.id !in heuristicSkip }.map { it.id }.toSet()
    }
    val sel = selected.value.orEmpty()
    val running = progress != null && !progress.finished

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("推理档位检测") },
        text = {
            // P1-26：小屏可滚动。
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                Text(
                    "对每个模型逐档位发送最小请求（max_tokens=1），按错误响应判断支持档位。" +
                        "若供应商静默忽略该参数，会误报全部支持。标「开关/恒开?」的是按模型 id 的启发式预测，" +
                        "默认未勾选，可强制勾选实测。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (running) {
                    val p = progress!!
                    Text("检测中 ${p.done}/${p.total} · ${p.current}", style = MaterialTheme.typography.bodyMedium)
                    p.results.forEach { (model, levels, status) ->
                        Text(
                            "• ${ModelVendor.cleanId(model)}：" + when {
                                status == "skipped" -> "跳过"
                                levels.isEmpty() -> "未检出支持档位"
                                else -> levels.joinToString("/") { levelLabel(it) } +
                                    (if (status != "ok") "（$status）" else "")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onCancel) { Text("停止") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "已选 ${sel.size}/${models.size}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            selected.value = if (sel.size == models.size) emptySet() else models.map { it.id }.toSet()
                        }) { Text(if (sel.size == models.size) "全不选" else "全选") }
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                        items(models, key = { it.id }) { m ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                androidx.compose.material3.Checkbox(
                                    checked = m.id in sel,
                                    onCheckedChange = { c ->
                                        selected.value = if (c) sel + m.id else sel - m.id
                                    },
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        ModelVendor.displayTitle(m.name.takeIf { n -> n != m.model }, m.model),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, // P2-15
                                    )
                                    Text(
                                        ModelVendor.cleanId(m.model) +
                                            if (m.id in heuristicSkip) {
                                                when (m.spec.mode) {
                                                    "toggle" -> " · 开关型?"
                                                    "always" -> " · 恒开型?"
                                                    else -> ""
                                                }
                                            } else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, // P2-15
                                    )
                                }
                            }
                        }
                    }
                    progress?.results?.takeIf { it.isNotEmpty() }?.forEach { (model, levels, status) ->
                        Text(
                            "• ${ModelVendor.cleanId(model)}：" + when {
                                status == "skipped" -> "跳过"
                                levels.isEmpty() -> "未检出支持档位"
                                else -> levels.joinToString("/") { levelLabel(it) }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!running) {
                Button(
                    onClick = { onStart(sel.toList()) },
                    enabled = sel.isNotEmpty(),
                ) { Text("开始检测(${sel.size})") }
            }
        },
        dismissButton = {
            // P1-29：检测中的关闭按钮不再是假按钮——点按停止检测并关闭。
            TextButton(onClick = { if (running) { onCancel(); onDismiss() } else onDismiss() }) {
                Text(if (running) "停止并关闭" else "关闭")
            }
        },
    )
}
