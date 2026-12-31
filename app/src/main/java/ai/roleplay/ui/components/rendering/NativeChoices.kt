package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ChoiceDomain
import ai.roleplay.domain.rendering.ChoiceState
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.domain.rendering.fmt
import ai.roleplay.domain.rendering.isTrueAttr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** 与单选组一致，显示标签不同于实际写入值时两者都可见。 */
private fun Pair<String, Any>.caption(): String {
    val token = checkNotNull(fmt(second))
    return if (first == token) first else "$first（$token）"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OptionField(field: Element, fieldKey: String, events: BlockEvents, revision: Long, enabled: Boolean) {
    val domain = field.choices
    if (domain == null) {
        Text("选项为空或无法解析。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        return
    }
    val state = domain.current(events.scope, fieldKey)
    val current = (state as? ChoiceState.Selected)?.value
    val required = field.original.flag("required")
    val title = staticText(field.attrs["label"]) ?: staticText(field.attrs["name"]) ?: staticText(field.attrs["id"])
    val shape = if (isTrueAttr(field.attrs["pill"])) RoundedCornerShape(50) else RoundedCornerShape(8.dp)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null || required) {
            Text((title ?: "选择") + if (required) "（必选）" else "", style = MaterialTheme.typography.labelLarge)
        }
        if (field.tag == "select") {
            // 换页、换代、重建选项或撤销权限时销毁旧 Popup（含退出动画中的旧回调）。
            key(events, fieldKey, revision, domain, enabled) {
                SelectMenu(field, domain, state, current, shape, enabled) { events.choose(fieldKey, it, revision, domain) }
            }
        } else {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (entry in domain.entries) {
                    val checked = entry.second == current
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        shape = shape,
                        color = if (checked) colors.secondaryContainer else colors.surface,
                        contentColor = when {
                            !enabled -> colors.onSurface.copy(alpha = 0.38f)
                            checked -> colors.onSecondaryContainer
                            else -> colors.onSurface
                        },
                        border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant),
                    ) {
                        Box(Modifier.heightIn(min = 48.dp).selectable(checked, enabled, Role.RadioButton) {
                            if (enabled) events.choose(fieldKey, entry.second, revision, domain)
                        }.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(entry.caption(), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (state == ChoiceState.Invalid) {
            Text("原选择已失效，请重新选择。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SelectMenu(
    field: Element,
    domain: ChoiceDomain,
    state: ChoiceState,
    current: Any?,
    shape: RoundedCornerShape,
    enabled: Boolean,
    onChoose: (Any?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selection = domain.entry(current)
    Box {
        OutlinedButton(
            onClick = { open = true }, enabled = enabled, shape = shape,
            modifier = if (isTrueAttr(field.attrs["block"])) Modifier.fillMaxWidth() else Modifier,
        ) {
            Text(selection?.caption() ?: staticText(field.attrs["placeholder"]) ?: "请选择",
                modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = enabled && open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 320.dp)) {
            for (entry in domain.entries) {
                val checked = entry == selection
                DropdownMenuItem(
                    text = { Text(entry.caption()) },
                    modifier = Modifier.semantics { selected = checked },
                    trailingIcon = if (checked) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                    enabled = enabled,
                    onClick = {
                        if (enabled && open) {
                            open = false
                            onChoose(entry.second)
                        }
                    },
                )
            }
        }
    }
    if (domain.clearable && (selection != null || state == ChoiceState.Invalid)) {
        TextButton(onClick = { open = false; onChoose(null) }, enabled = enabled) { Text("清空选择") }
    }
}
