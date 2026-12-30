package ai.roleplay.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ai.roleplay.core.model.ConversationMode
import ai.roleplay.ui.theme.RSpacing

/**
 * T-CONFARCH UI：对话设置右侧滑出面板（任务书既定决策：右侧滑入，非底部弹层）。
 *
 * 聚合当前会话的全部高频设置：模式 / 模型 / 思考档位 / 温度 + 快捷入口（模型参数/用户画像）。
 * 透明 Dialog + 全屏 scrim + 右缘 360dp 面板，点击 scrim 或关闭按钮收起。
 */
@Composable
fun ConversationSettingsPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    mode: ConversationMode,
    onSetMode: (ConversationMode) -> Unit,
    modelOptions: List<ModelOption>,
    currentModelId: String?,
    onSetModel: (String?) -> Unit,
    reasoningLevel: String?,
    onSetReasoningLevel: (String?) -> Unit,
    temperature: Double?,
    onSetTemperature: (Double?) -> Unit,
    statsLine: String?,
    onOpenModelEdit: (String) -> Unit,
    onOpenPersona: () -> Unit,
    // AR-27b：会话级 Agent 绑定（specs/07 §3.2；默认值=向后兼容既有调用方）
    agentOptions: List<Pair<String, String>> = emptyList(),
    currentAgentId: String? = null,
    onSetAgent: (String?) -> Unit = {},
    agentChangeEnabled: Boolean = true,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInHorizontally { it },
        exit = fadeOut() + slideOutHorizontally { it },
    ) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = onDismiss,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize()) {
                // scrim
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(ai.roleplay.ui.theme.RMaterial.scrim)
                        .clickable(onClick = onDismiss),
                )
                // 面板
                Surface(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 360.dp)
                        .align(Alignment.CenterEnd),
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                ) {
                    Column(
                        Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(RSpacing.screenH),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("对话设置", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Filled.Close, contentDescription = "关闭")
                            }
                        }
                        statsLine?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(RSpacing.x3))

                        // ---- 会话模式 ----
                        SectionLabel("会话模式")
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
                        ) {
                            listOf(
                                ConversationMode.CHAT to "普通",
                                ConversationMode.ROLEPLAY to "角色扮演",
                                ConversationMode.GROUP to "群聊",
                                ConversationMode.ARENA to "对抗",
                            ).forEach { (m, label) ->
                                FilterChip(
                                    selected = mode == m,
                                    onClick = { onSetMode(m) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        Spacer(Modifier.height(RSpacing.x3))

                        // ---- Agent（AR-27b：会话级绑定，零迁移；未绑定=普通生成；specs/07 §3.2）----
                        SectionLabel("智能体")
                        if (mode != ConversationMode.CHAT) {
                            Text("会话绑定仅在普通聊天模式生效。", style = MaterialTheme.typography.bodySmall)
                        } else if (agentOptions.isEmpty() && currentAgentId == null) {
                            Text(
                                "尚无智能体。到 设置→智能体 添加（可开启联网搜索等工具）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = agentChangeEnabled) { onSetAgent(null) }
                                    .padding(vertical = RSpacing.x2),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (currentAgentId == null) "●" else "○",
                                    color = if (currentAgentId == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(RSpacing.x2))
                                Text("无（普通生成）", style = MaterialTheme.typography.bodyMedium)
                            }
                            agentOptions.forEach { (id, name) ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable(enabled = agentChangeEnabled) { onSetAgent(id) }
                                        .padding(vertical = RSpacing.x2),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (currentAgentId == id) "●" else "○",
                                        color = if (currentAgentId == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(RSpacing.x2))
                                    Text(name, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        Spacer(Modifier.height(RSpacing.x3))

                        // ---- 模型 ----
                        SectionLabel("模型")
                        if (modelOptions.isEmpty()) {
                            Text("尚无模型配置，到 设置→模型提供商 添加。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        modelOptions.forEach { opt ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { onSetModel(opt.id) }
                                    .padding(vertical = RSpacing.x2),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (currentModelId == opt.id) "●" else "○",
                                    color = if (currentModelId == opt.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(RSpacing.x2))
                                Column(Modifier.weight(1f)) {
                                    Text(opt.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                }
                            }
                        }
                        Row {
                            TextButton(onClick = { onSetModel(null) }) { Text("不配置", style = MaterialTheme.typography.labelSmall) }
                            currentModelId?.let { mid ->
                                TextButton(onClick = { onOpenModelEdit(mid) }) { Text("模型参数…", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        Spacer(Modifier.height(RSpacing.x2))

                        // ---- 思考档位 ----
                        SectionLabel("思考档位")
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(RSpacing.x1),
                        ) {
                            listOf<Pair<String?, String>>(
                                null to "模型默认", "off" to "关闭", "low" to "低", "medium" to "中",
                                "high" to "高", "xhigh" to "超高", "max" to "最大",
                            ).forEach { (lv, label) ->
                                FilterChip(
                                    selected = reasoningLevel == lv,
                                    onClick = { onSetReasoningLevel(lv) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        Spacer(Modifier.height(RSpacing.x3))

                        // ---- 温度 ----
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "温度 " + (temperature?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "模型默认"),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (temperature != null) {
                                TextButton(onClick = { onSetTemperature(null) }) { Text("恢复默认", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        val tempDraft = androidx.compose.runtime.remember(temperature) { androidx.compose.runtime.mutableStateOf((temperature ?: 1.0).toFloat()) }
                        Slider(
                            value = tempDraft.value,
                            onValueChange = { tempDraft.value = it },
                            onValueChangeFinished = { onSetTemperature(tempDraft.value.toDouble()) },
                            valueRange = 0f..2f,
                        )
                        Spacer(Modifier.height(RSpacing.x3))

                        // ---- 快捷入口 ----
                        SectionLabel("快捷")
                        TextButton(onClick = onOpenPersona) { Text("用户画像（AI 如何认识你）", style = MaterialTheme.typography.labelMedium) }
                        Spacer(Modifier.height(RSpacing.x4))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = RSpacing.x1),
    )
}
