package ai.roleplay.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * 通用删除确认对话框（P0-6：子实体删除必须有确认，防单击误删）。
 * pendingDelete 模式：各屏幕持 `Triple<标题, 描述, 动作>?` 状态，删除按钮只置状态，确认后执行。
 */
@Composable
fun ConfirmDeleteDialog(
    title: String,
    description: String,
    confirmLabel: String = "删除",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Text(description, style = MaterialTheme.typography.bodySmall)
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}