package ai.roleplay.ui.components.rendering

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** 只把当前页交给 Text；不再走 Markdown、组件、链接或表单。既限长也限行数。 */
internal class SourcePages(private val source: String, checkpoint: () -> Unit = {}) {
    private val starts = buildList {
        add(0)
        var lines = 0
        for (i in 1 until source.length) {
            if (i % 512 == 0) checkpoint()
            val previous = source[i - 1]
            if (previous == '\n') lines++
            if (lines < 12 && i - last() < 512) continue
            if ((previous.isHighSurrogate() && source[i].isLowSurrogate()) ||
                (previous == '\r' && source[i] == '\n')) continue
            add(i)
            lines = 0
        }
    }
    val count get() = starts.size
    // 避免将任意大的字符串交给 Android Binder。所有页均可逐页复制。
    val wholeForCopy get() = source.takeIf { it.length <= 128 * 1024 }
    operator fun get(index: Int): String = source.substring(starts[index], starts.getOrNull(index + 1) ?: source.length)
}

@Composable
internal fun ComponentSource(source: String, reason: String) {
    val pages = remember(source) { SourcePages(source) }
    ComponentSource(pages, "未渲染组件：$reason")
}

@Composable
internal fun ComponentSource(pages: SourcePages, notice: String) {
    var page by remember(pages) { mutableStateOf(0) }
    var feedback by remember(pages, page) { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    fun copy(text: String, success: String) {
        feedback = try {
            clipboard.setText(AnnotatedString(text))
            success
        } catch (_: Exception) {
            "复制失败，请重试或逐页复制。"
        }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(notice, style = MaterialTheme.typography.bodySmall)
            Text(pages[page], style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            if (pages.count > 1) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(onClick = { if (page > 0) page-- }, enabled = page > 0) { Text("上一页") }
                    Text("${page + 1} / ${pages.count}")
                    TextButton(onClick = { if (page + 1 < pages.count) page++ }, enabled = page + 1 < pages.count) { Text("下一页") }
                }
            }
            Row {
                pages.wholeForCopy?.let { whole ->
                    TextButton(onClick = { copy(whole, "已复制全部原文") }) { Text("复制全部原文") }
                }
                if (pages.count > 1) {
                    TextButton(onClick = { copy(pages[page], "已复制本页") }) { Text("复制本页") }
                }
            }
            if (pages.wholeForCopy == null) Text("原文较长，请逐页复制。", style = MaterialTheme.typography.bodySmall)
            if (feedback.isNotEmpty()) Text(feedback, style = MaterialTheme.typography.bodySmall)
        }
    }
}
