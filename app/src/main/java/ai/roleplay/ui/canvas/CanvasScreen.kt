package ai.roleplay.ui.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.components.rendering.FoldableMarkdown
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 画布（Artifacts）v0.1（T1 骨架，设计见 docs/CANVAS_DESIGN.md）。
 * 全屏路由承载单条消息内容：读当前活跃版本 → 完整渲染（滚动）。
 * 后续：T2 RenderMode（不折叠/全宽）、T3 分块懒加载+工具栏、T6 版本切换。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasScreen(container: AppContainer, convId: String, messageId: String, onBack: () -> Unit) {
    var version by remember(convId, messageId) { mutableStateOf<ai.roleplay.domain.repo.MessageVersionRow?>(null) }
    var loaded by remember(convId, messageId) { mutableStateOf(false) }

    LaunchedEffect(convId, messageId) {
        version = withContext(Dispatchers.IO) {
            runCatching {
                val conv = container.messageStore.getConversation(convId)
                val branchId = conv?.activeBranchId
                val row = branchId?.let { bid ->
                    container.messageStore.branchMessages(bid).firstOrNull { it.messageId == messageId }
                }
                val versions = container.messageStore.versionsOf(messageId)
                // 当前活跃版本优先；否则最新一版
                row?.versionId?.let { vid -> versions.firstOrNull { it.id == vid } }
                    ?: versions.maxByOrNull { it.createdAt }
            }.getOrNull()
        }
        loaded = true
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("画布", style = MaterialTheme.typography.titleMedium) },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner)
                .padding(horizontal = RSpacing.screenH)
                .verticalScroll(rememberScrollState()),
        ) {
            val current = version
            val c = current?.content
            when {
                !loaded -> Box(Modifier.fillMaxSize().padding(top = 96.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                c.isNullOrBlank() -> Text(
                    "（消息暂无内容）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 96.dp),
                )
                else -> FoldableMarkdown(c, seed = "canvas:$convId:$messageId:${current.id}")
            }
        }
    }
}
