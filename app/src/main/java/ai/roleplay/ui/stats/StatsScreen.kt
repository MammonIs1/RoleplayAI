package ai.roleplay.ui.stats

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.roleplay.core.error.ErrorClassifier
import ai.roleplay.data.db.entity.GenerationStatsEntity
import ai.roleplay.di.AppContainer
import ai.roleplay.core.model.ModelVendor
import ai.roleplay.core.model.vendorOf
import ai.roleplay.ui.chat.levelLabel
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatAgg(
    val key: String,
    val count: Int,
    val totalTokens: Long,
    val totalDurationMs: Long,
    val avgTokensPerSec: Double?,
    val avgFirstTokenMs: Double?,
    val totalReasoningTokens: Long,
)

data class StatsUiState(
    val rows: List<GenerationStatsEntity> = emptyList(),
    val loading: Boolean = true,
)

/** 调用统计：按 供应商 / 厂商 / 模型 / 思考档位 聚合（docs/providers.md §8）。 */
class StatsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(StatsUiState())
    val state = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            runCatching {
            val rows = withContext(Dispatchers.IO) { container.statsDao.all() }
            _state.value = StatsUiState(rows, false)
            }.onFailure { e -> android.util.Log.e("StatsVM", "刷新失败", e) }
        }
    }

    /** 明确停止不计入服务错误。 */
    fun errorRows(): List<GenerationStatsEntity> = _state.value.rows.filter { ErrorClassifier.isFailure(it.errorCategory) }

    /** 错误按维度聚合（keyOf 作用于错误行）。 */
    fun aggregateErrors(keyOf: (GenerationStatsEntity) -> String): List<StatAgg> =
        aggregateErrorsIn(errorRows(), keyOf)

    fun aggregateErrorsIn(rows: List<GenerationStatsEntity>, keyOf: (GenerationStatsEntity) -> String): List<StatAgg> =
        rows
            .groupBy(keyOf)
            .map { (key, list) ->
                StatAgg(
                    key = key,
                    count = list.size,
                    totalTokens = 0,
                    totalDurationMs = list.sumOf { it.durationMs },
                    avgTokensPerSec = null,
                    avgFirstTokenMs = null,
                    totalReasoningTokens = 0,
                )
            }
            .sortedByDescending { it.count }

    /** 错误分类聚合，附最近一条错误信息（支持范围行）。 */
    fun errorCategoryAggIn(rows: List<GenerationStatsEntity>): List<Pair<StatAgg, String?>> =
        rows.groupBy { it.errorCategory ?: "其他" }
            .map { (key, list) ->
                StatAgg(key, list.size, 0, 0, null, null, 0) to
                    list.maxByOrNull { it.createdAt }?.errorMessage
            }
            .sortedByDescending { it.first.count }

    /** 错误分类聚合，附最近一条错误信息。 */
    fun errorCategoryAgg(): List<Pair<StatAgg, String?>> =
        errorRows()
            .groupBy { it.errorCategory ?: "其他" }
            .map { (key, list) ->
                StatAgg(key, list.size, 0, 0, null, null, 0) to
                    list.maxByOrNull { it.createdAt }?.errorMessage
            }
            .sortedByDescending { it.first.count }

    fun aggregate(keyOf: (GenerationStatsEntity) -> String): List<StatAgg> =
        aggregate(_state.value.rows, keyOf)

    fun aggregate(rows: List<GenerationStatsEntity>, keyOf: (GenerationStatsEntity) -> String): List<StatAgg> =
        rows
            .groupBy(keyOf)
            .map { (key, list) ->
                val tokens = list.sumOf { it.totalTokens?.toLong() ?: ((it.promptTokens ?: 0) + (it.completionTokens ?: 0)).toLong() }
                val tps = list.mapNotNull { it.tokensPerSec }
                val ttft = list.mapNotNull { it.firstTokenMs?.toDouble() }
                StatAgg(
                    key = key,
                    count = list.size,
                    totalTokens = tokens,
                    totalDurationMs = list.sumOf { it.durationMs },
                    avgTokensPerSec = tps.takeIf { it.isNotEmpty() }?.average(),
                    avgFirstTokenMs = ttft.takeIf { it.isNotEmpty() }?.average(),
                    totalReasoningTokens = list.sumOf { it.reasoningTokens?.toLong() ?: 0L },
                )
            }
            .sortedByDescending { it.totalTokens }


    companion object {
        fun tokensOf(row: GenerationStatsEntity): Long =
            row.totalTokens?.toLong() ?: ((row.promptTokens ?: 0) + (row.completionTokens ?: 0)).toLong()

        fun rowTokensLabel(row: GenerationStatsEntity): String =
            "${row.totalTokens ?: ((row.promptTokens ?: 0) + (row.completionTokens ?: 0))} tok" +
                (if (row.totalTokens == null) "(估)" else "")

        /** 时间范围起点（毫秒）。period: 全部/今天/本周/本月/今年 */
        fun startMillisOf(period: String): Long {
            if (period == "全部") return 0L
            val cal = java.util.Calendar.getInstance()
            when (period) {
                "今天" -> { cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0) }
                "本周" -> { cal.set(java.util.Calendar.DAY_OF_WEEK, cal.firstDayOfWeek); cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0) }
                "本月" -> { cal.set(java.util.Calendar.DAY_OF_MONTH, 1); cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0) }
                "今年" -> { cal.set(java.util.Calendar.DAY_OF_YEAR, 1); cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0) }
            }
            return cal.timeInMillis
        }

        /** 按“天”聚合 token（折线图数据）。 */
        fun dailyTokens(rows: List<GenerationStatsEntity>): List<Pair<String, Float>> {
            val fmt = java.text.SimpleDateFormat("MM-dd", java.util.Locale.US)
            // P3-1：按「天起点毫秒」数值排序（修复 MM-dd 字符串排序跨年错乱）
            fun dayKey(ts: Long): Long {
                val c = java.util.Calendar.getInstance()
                c.timeInMillis = ts
                c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
                c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
                return c.timeInMillis
            }
            return rows.groupBy { dayKey(it.createdAt) }
                .toSortedMap()
                .map { (day, list) -> fmt.format(java.util.Date(day)) to list.sumOf { tokensOf(it) }.toFloat() }
        }
    }
}

class StatsViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        StatsViewModel(container) as T
}

private val TABS = listOf("总览", "供应商", "厂商", "模型", "思考档位", "错误")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(container: AppContainer, onBack: () -> Unit = {}) {
    val vm: StatsViewModel = viewModel(factory = StatsViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    ai.roleplay.ui.components.RefreshOnResume { vm.refresh() }
    var tab by remember { mutableIntStateOf(0) }
    var period by remember { mutableStateOf("全部") }
    val periods = listOf("全部", "今天", "本周", "本月", "今年")
    val filtered = state.rows.filter { it.createdAt >= StatsViewModel.startMillisOf(period) }
    val daily = StatsViewModel.dailyTokens(filtered)
    val byModel = filtered.groupBy { ModelVendor.pretty(it.model) }
        .map { (k, l) -> k to l.sumOf { StatsViewModel.tokensOf(it) } }
        .sortedByDescending { it.second }
        .take(6)

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), // P1-37：内层 Scaffold 不再重复应用系统栏 inset
        topBar = {
            TopAppBar(
                title = { Text("调用统计") },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        androidx.compose.material3.Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = RSpacing.screenH, vertical = RSpacing.x1),
                horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
            ) {
                periods.forEach { p ->
                    androidx.compose.material3.FilterChip(
                        selected = period == p,
                        onClick = { period = p },
                        label = { Text(p, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
            TabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                }
            }
            when {
                state.loading -> Column(
                    Modifier.fillMaxSize().padding(RSpacing.x6),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { Text("加载中…", style = MaterialTheme.typography.bodyMedium) }

                // P2-11：空态判断用 filtered（而非全量），空区间给出可操作提示。
                filtered.isEmpty() -> ai.roleplay.ui.components.EmptyState(
                    icon = Icons.Filled.BarChart,
                    title = if (state.rows.isEmpty()) "还没有生成记录" else "该时间段暂无数据",
                    description = if (state.rows.isEmpty())
                        "在聊天中配置模型并发送消息后，这里会按供应商/厂商/模型/思考档位统计 token、时长与速率。"
                    else
                        "当前筛选条件下没有记录，试试切换时间段或清除筛选。",
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(RSpacing.screenH),
                    verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
                ) {
                    when (tab) {
                        0 -> {
                            item { OverviewCard(filtered) }
                            if (daily.size >= 2) item { DailyLineChartCard(daily) }
                            if (byModel.isNotEmpty()) item { ModelBarChartCard(byModel) }
                        }
                        1 -> items(vm.aggregate(filtered) { it.providerName }) { AggRow(it) }
                        2 -> items(vm.aggregate(filtered) { vendorOf(it.vendor) }) { AggRow(it) }
                        3 -> items(vm.aggregate(filtered) { ModelVendor.pretty(it.model) }) { AggRow(it) }
                        4 -> items(vm.aggregate(filtered) { levelLabel(it.reasoningLevel) }) { AggRow(it) }
                        5 -> {
                            val errRows = filtered.filter { ErrorClassifier.isFailure(it.errorCategory) }
                            item { ErrorOverviewCard(errRows, filtered.size) }
                            item { DimHeader("按错误类别") }
                            items(vm.errorCategoryAggIn(errRows)) { (agg, latest) ->
                                AggRow(agg, extraLine = latest?.let { "最近：$it" })
                            }
                            item { DimHeader("按供应商") }
                            items(vm.aggregateErrorsIn(errRows) { it.providerName }) { ErrorAggRow(it) }
                            item { DimHeader("按厂商") }
                            items(vm.aggregateErrorsIn(errRows) { ModelVendor.vendorName(it.vendor) }) { ErrorAggRow(it) }
                            item { DimHeader("按模型") }
                            items(vm.aggregateErrorsIn(errRows) { ModelVendor.pretty(it.model) }) { ErrorAggRow(it) }
                        }
                    }
                    item { Spacer(Modifier.height(RSpacing.fabEnd)) }
                }
            }
        }
    }
}

@Composable
private fun OverviewCard(rows: List<GenerationStatsEntity>) {
    val tokens = rows.sumOf { StatsViewModel.tokensOf(it) }
    val duration = rows.sumOf { it.durationMs }
    val tps = rows.mapNotNull { it.tokensPerSec }
    val ttft = rows.mapNotNull { it.firstTokenMs?.toDouble() }
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
            Text("总览", style = MaterialTheme.typography.titleMedium)
            StatLine("生成轮次", "${rows.size}")
            val errors = rows.count { ErrorClassifier.isFailure(it.errorCategory) }
            val stopped = rows.count { it.errorCategory == ErrorClassifier.STOPPED }
            val finished = rows.size - stopped
            StatLine("成功 / 失败 / 已停止", "${finished - errors} / $errors / $stopped")
            if (finished > 0) {
                StatLine("失败率（不含停止）", "${"%.0f".format(errors * 100.0 / finished)}%")
            }
            StatLine("总 Token", "$tokens")
            StatLine("总时长", "${duration / 1000.0}s")
            tps.takeIf { it.isNotEmpty() }?.average()?.let { StatLine("平均速率", "${"%.1f".format(it)} tok/s") }
            ttft.takeIf { it.isNotEmpty() }?.average()?.let { StatLine("平均首字", "${it.toInt()}ms") }
            StatLine("推理 Token", "${rows.sumOf { it.reasoningTokens?.toLong() ?: 0L }}")
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AggRow(agg: StatAgg, extraLine: String? = null) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
            Text(agg.key, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${agg.count} 轮 · ${fmtTokens(agg.totalTokens)} tok · ${fmtDuration(agg.totalDurationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            extraLine?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            agg.avgTokensPerSec?.let {
                Text(
                    "均速 ${"%.1f".format(it)} tok/s" + (agg.avgFirstTokenMs?.let { t -> " · 首字 ${t.toInt()}ms" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (agg.totalReasoningTokens > 0) {
                Text(
                    "推理 ${agg.totalReasoningTokens} tok",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
@Composable
private fun ErrorOverviewCard(errorRows: List<GenerationStatsEntity>, totalRows: Int) {
    val byCategory = errorRows.groupBy { it.errorCategory ?: "其他" }
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4), verticalArrangement = Arrangement.spacedBy(RSpacing.x2)) {
            Text("错误总览", style = MaterialTheme.typography.titleSmall)
            if (errorRows.isEmpty()) {
                Text(
                    "没有错误记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                StatLine("错误次数", "${errorRows.size}")
                StatLine("占全部生成", "${"%.0f".format(errorRows.size * 100.0 / totalRows.coerceAtLeast(1))}%")
                byCategory.forEach { (cat, list) ->
                    StatLine(cat, "${list.size}")
                }
            }
        }
    }
}

@Composable
private fun ErrorAggRow(agg: StatAgg) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.button),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(Modifier.padding(RSpacing.x4), verticalAlignment = Alignment.CenterVertically) {
            Text(agg.key, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${agg.count} 次",
                style = MaterialTheme.typography.labelMedium,
                color = if (agg.count > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 每日 Token 折线图（纯 Canvas，无第三方依赖）。 */
@Composable
private fun DailyLineChartCard(data: List<Pair<String, Float>>) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4)) {
            Text("每日 Token", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(RSpacing.x2))
            val maxV = data.maxOf { it.second }.coerceAtLeast(1f)
            androidx.compose.foundation.Canvas(
                Modifier.fillMaxWidth().height(120.dp),
            ) {
                val w = size.width
                val h = size.height
                val stepX = if (data.size > 1) w / (data.size - 1) else w
                val accent = ai.roleplay.ui.theme.ThemeController.accentColor // P2-1：跟随运行时强调色
                val grid = androidx.compose.ui.graphics.Color.Gray.copy(alpha = 0.2f)
                // 网格
                for (i in 0..3) {
                    val y = h * i / 3
                    drawLine(grid, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(w, y), 1f)
                }
                // 折线
                val path = androidx.compose.ui.graphics.Path()
                data.forEachIndexed { i, (_, v) ->
                    val x = i * stepX
                    val y = h - (v / maxV) * h * 0.9f - h * 0.05f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f))
                data.forEachIndexed { i, (_, v) ->
                    val x = i * stepX
                    val y = h - (v / maxV) * h * 0.9f - h * 0.05f
                    drawCircle(accent, radius = 6f, center = androidx.compose.ui.geometry.Offset(x, y))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(data.first().first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("峰值 ${maxV.toInt()} tok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(data.last().first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 各模型 Token 柱状图（横向条，Top6）。 */
@Composable
private fun ModelBarChartCard(data: List<Pair<String, Long>>) {
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4)) {
            Text("模型 Token（Top ${data.size}）", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(RSpacing.x2))
            val maxV = data.maxOf { it.second }.coerceAtLeast(1L)
            data.forEach { (name, v) ->
                Column(Modifier.fillMaxWidth().padding(vertical = RSpacing.x1)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${v} tok", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        val frac = (v.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)
                        drawRoundRect(
                            color = ai.roleplay.ui.theme.ThemeController.accentColor,
                            size = androidx.compose.ui.geometry.Size(size.width * frac, size.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                        )
                    }
                }
            }
        }
    }
}

/** P3-3：千分位。 */
private fun fmtTokens(n: Long): String = String.format(java.util.Locale.US, "%,d", n)

/** P3-3：时长换算（h/m/s）。 */
private fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    return when {
        s >= 3600 -> "${s / 3600} 时 ${(s % 3600) / 60} 分"
        s >= 60 -> "${s / 60} 分 ${s % 60} 秒"
        else -> "$s 秒"
    }
}

/** P3-2：错误下钻维度小标题。 */
@Composable
private fun DimHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = RSpacing.x2),
    )
}
