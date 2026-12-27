package ai.roleplay.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing

/** 设置首页：入口分组（P0：模型提供商/调用统计；后续阶段追加更多入口）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHome(
    onOpenProviders: () -> Unit, onOpenStats: () -> Unit,
    onOpenData: () -> Unit, onOpenAgents: () -> Unit, onOpenMemory: () -> Unit,
    onOpenPrompt: () -> Unit, onOpenKnowledge: () -> Unit, onOpenPersona: () -> Unit, onOpenRenderTest: () -> Unit, onOpenToolServices: () -> Unit,
) {
    Scaffold(contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0), topBar = { TopAppBar(title = { Text("设置") }, windowInsets = androidx.compose.foundation.layout.WindowInsets(0)) }) { inner -> // P1-37：内层不重复应用 inset
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(RSpacing.screenH)
                .verticalScroll(rememberScrollState()), // P1-38：小屏/大字体下入口可滚动可达
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(RSpacing.x3),
        ) {
            SectionLabel("模型与生成")
            EntryRow(
                icon = { Icon(Icons.Filled.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "模型提供商",
                subtitle = "供应商、模型列表、思考档位与排序",
                onClick = onOpenProviders,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "调用统计",
                subtitle = "按供应商/厂商/模型聚合，含错误统计",
                onClick = onOpenStats,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "智能体",
                subtitle = "旁白 / 裁判 / 导演 / 世界模拟器",
                onClick = onOpenAgents,
            )
            SectionLabel("角色扮演与记忆")
            EntryRow(
                icon = { Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "用户画像",
                subtitle = "声明你的身份，AI 会更懂你",
                onClick = onOpenPersona,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "记忆与关系",
                subtitle = "查看 / 编辑 / 置顶 / 权重 / 冲突审计",
                onClick = onOpenMemory,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "知识库",
                subtitle = "导入 txt/md，角色扮演自动检索注入",
                onClick = onOpenKnowledge,
            )
            SectionLabel("外观与工具")
            EntryRow(
                icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "提示词与外观",
                subtitle = "全局模块 / 强调色 / 深浅模式 / 作者注释",
                onClick = onOpenPrompt,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "工具服务",
                subtitle = "联网搜索等外部服务的配置与测试",
                onClick = onOpenToolServices,
            )
            SectionLabel("数据与高级")
            EntryRow(
                icon = { Icon(Icons.Filled.SaveAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "数据管理",
                subtitle = "备份 / 恢复（JSON，不含 API Key）",
                onClick = onOpenData,
            )
            EntryRow(
                icon = { Icon(Icons.Filled.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "渲染测试间",
                subtitle = "表格/代码/富文本/折叠等全场景渲染验收",
                onClick = onOpenRenderTest,
            )
            Spacer(Modifier.height(RSpacing.listEnd))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = RSpacing.x1, top = RSpacing.x2),
    )
}

@Composable
private fun EntryRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    // 视觉审查修复：tonal 图标容器 + 副标题单行省略 + tonalElevation 微层次
    Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = RSpacing.x4, vertical = RSpacing.x3), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Spacer(Modifier.padding(horizontal = RSpacing.x3))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.NavigateNext,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
