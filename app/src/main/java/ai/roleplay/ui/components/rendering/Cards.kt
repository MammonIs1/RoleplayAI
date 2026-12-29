package ai.roleplay.ui.components.rendering

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/**
 * 渲染卡片（用户需求 2026-12-27：链接预览、交付文件等）。
 * 链接预览卡：独立 URL 行 → 域名卡片（点按开浏览器；标题/描述元数据抓取为 v2 任务）。
 * 交付文件卡：```file 围栏 JSON → 文件卡（类型图标/名称/元信息/可选打开）。
 */

/** 链接预览卡。 */
@Composable
fun LinkPreviewCard(url: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val domain = remember(url) {
        runCatching { Uri.parse(url).host ?: url }.getOrDefault(url)
            .removePrefix("www.")
    }
    Surface(
        modifier
            .fillMaxWidth()
            .border(1.dp, scheme.outline, RoundedCornerShape(10.dp))
            .clickable {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            },
        shape = RoundedCornerShape(10.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.3f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Link, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(domain, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(url, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.Launch, contentDescription = "打开", tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

data class FileSpec(
    val name: String,
    val type: String?,
    val size: String?,
    val desc: String?,
    val uri: String?,
)

fun parseFileSpec(raw: String): FileSpec? = runCatching {
    // 同 parseChartSpec：rawText 含围栏行，先提取 JSON 主体
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val o = JSONObject(raw.substring(start, end + 1))
    val name = o.optString("name").ifBlank { return@runCatching null }
    FileSpec(
        name = name,
        type = o.optString("type").ifBlank { null },
        size = o.optString("size").ifBlank { null },
        desc = o.optString("desc").ifBlank { null },
        uri = o.optString("uri").ifBlank { null },
    )
}.getOrNull()

/** 交付文件卡（```file 围栏）；JSON 非法降级代码块展示。 */
@Composable
fun FileBlock(raw: String, modifier: Modifier = Modifier) {
    val spec = remember(raw) { parseFileSpec(raw) }
    if (spec == null) {
        RichMarkdown(
            if (!raw.contains("```")) "```json\n$raw\n```" else raw,
            modifier,
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(
        modifier.border(1.dp, scheme.outline, RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.3f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(scheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(fileIconFor(spec), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(spec.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(spec.type?.uppercase(), spec.size, spec.desc).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (spec.uri != null) {
                IconButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.uri))) }
                }) {
                    Icon(Icons.Filled.Launch, contentDescription = "打开文件", tint = scheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** 文件类型图标映射——N-3c 起 internal 共享给 filecite/filenavlist 引用卡（与 FileBlock 同风格）。 */
internal fun fileIconFor(spec: FileSpec): ImageVector {
    val ext = spec.name.substringAfterLast('.', "").lowercase()
    val t = spec.type?.lowercase().orEmpty()
    return when {
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "svg") || t.contains("image") -> Icons.Filled.Image
        ext in setOf("mp3", "wav", "ogg", "m4a", "flac") || t.contains("audio") -> Icons.Filled.AudioFile
        ext in setOf("mp4", "mkv", "mov", "webm", "avi") || t.contains("video") -> Icons.Filled.VideoFile
        ext == "zip" || ext == "rar" || ext == "7z" || t.contains("zip") || t.contains("archive") -> Icons.Filled.FolderZip
        ext in setOf("json", "xml", "yaml", "yml", "csv") || t.contains("data") -> Icons.Filled.DataObject
        ext == "apk" || t.contains("apk") || t.contains("android") -> Icons.Filled.Android
        ext in setOf("md", "txt", "doc", "docx", "pdf") || t.contains("doc") -> Icons.Filled.Description
        else -> Icons.Filled.InsertDriveFile
    }
}