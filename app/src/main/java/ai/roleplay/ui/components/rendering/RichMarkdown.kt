package ai.roleplay.ui.components.rendering

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.roleplay.ui.theme.RColors
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCode
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.IElementType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import ai.roleplay.ui.components.UriGuard
import java.io.File
import java.net.URL
import java.util.Base64

/**
 * T-RENDER 一期：基于 mikepenz multiplatform-markdown-renderer 的消息渲染入口。
 * GFM 全量（表格/任务列表/删除线/autolink/alerts）、代码高亮（SnipMe Highlights）、
 * 链接原生可点（库内 LocalUriHandler）、图片自定义降采样加载。
 *
 * 自定义组件：代码块（语言标签+复制反馈）、图片（降采样+点按打开+失败反馈）。
 */
@Composable
fun RichMarkdown(content: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val highlights = remember(isDark) { Highlights.Builder().theme(SyntaxThemes.atom(darkMode = isDark)) }
    val body = MaterialTheme.typography.bodyLarge

    Markdown(
        content = content,
        colors = markdownColor(
            text = scheme.onSurface,
            codeText = scheme.onSurface,
            linkText = if (!isDark) RColors.infoOnLight else RColors.info,
            codeBackground = scheme.surfaceVariant,
            dividerColor = scheme.outline,
        ),
        typography = markdownTypography(
            // 与旧渲染器字阶一致（22/19/17/15/14），后续视觉批次再统一进 RTypography。
            h1 = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp),
            h2 = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
            h3 = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
            h4 = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
            h5 = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant),
            h6 = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant),
            text = body.copy(color = scheme.onSurface),
            paragraph = body.copy(color = scheme.onSurface),
            code = TextStyle(fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
            inlineCode = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
            quote = body.copy(color = scheme.onSurfaceVariant),
            ordered = body.copy(color = scheme.onSurface),
            bullet = body.copy(color = scheme.onSurface),
            list = body.copy(color = scheme.onSurface),
            link = body.copy(color = if (!isDark) RColors.infoOnLight else RColors.info, fontWeight = FontWeight.Medium),
        ),
        modifier = modifier,
        components = markdownComponents(
            codeBlock = { model -> CopyableCodeBlock(model, highlights, isFence = false) },
            codeFence = { model -> CopyableCodeBlock(model, highlights, isFence = true) },
            image = { model -> RichImage(model) },
        ),
    )
}

/** 代码块：语言标签 + 复制（1.5s 反馈）+ 语法高亮正文。 */
@Composable
private fun CopyableCodeBlock(model: MarkdownComponentModel, highlights: Highlights.Builder, isFence: Boolean) {
    val language = remember(model.content, model.node) {
        runCatching {
            model.node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)
                ?.getTextInNode(model.content)?.toString()?.ifBlank { null }
        }.getOrNull()
    }
    // P0 修复（真机诊断确认）：model.content 是整篇文档文本（AST 偏移为绝对位置），
    // 直接当代码渲染 = 每张卡渲染整篇文档（围栏暴露/语言内容错配的根因）。
    // 正确做法：取本节点自身文本；围栏块再去掉首尾围栏行。
    val code = remember(model.content, model.node, isFence) {
        runCatching {
            val blockText = model.node.getTextInNode(model.content).toString()
            if (isFence) {
                val ls = blockText.lines()
                if (ls.size >= 2) ls.drop(1).dropLast(1).joinToString("\n") else ""
            } else {
                blockText
            }
        }.getOrDefault("")
    }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val collapseKey = remember(model.content) { "code:" + model.content.hashCode() }
    var collapsed by remember(collapseKey) { mutableStateOf(FoldCollapseCache.folds[collapseKey] ?: false) }
    LaunchedEffect(copied) {
        if (copied) { delay(1500); copied = false }
    }
    // 视觉审查：代码区独立背景色（原与气泡同白底）
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        ) {
            Text(
                language ?: "text",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            // 用户需求：代码块保存为源文件（下载/RoleplayAI，按语言扩展名）
            Text(
                "保存",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        val ext = when (language?.lowercase()) {
                            "kotlin" -> "kt"; "python" -> "py"; "json", "json5", "jsonc" -> "json"
                            "xml" -> "xml"; "yaml", "yml" -> "yaml"; "bash", "sh" -> "sh"
                            "java" -> "java"; "javascript", "js" -> "js"; "typescript", "ts" -> "ts"
                            "sql" -> "sql"; "markdown", "md" -> "md"; "html" -> "html"
                            "css" -> "css"; "c" -> "c"; "cpp", "c++" -> "cpp"; "go" -> "go"
                            "rust", "rs" -> "rs"; else -> "txt"
                        }
                        val path = LocalSaver.saveText(context, "code-${LocalSaver.stamp()}.$ext", "text/plain", code)
                        LocalSaver.toast(context, if (path != null) "代码已保存：$path" else "代码保存失败")
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            // 手动折叠（用户需求）：任意代码块可收起正文；状态存 FoldCollapseCache 跨滚动持久
            Text(
                if (collapsed) "展开" else "折叠",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        collapsed = !collapsed
                        FoldCollapseCache.folds[collapseKey] = collapsed
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(
                if (copied) "已复制 ✓" else "复制",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code)) // 复制本块代码（原误复制整篇文档）
                        copied = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        AnimatedVisibility(visible = !collapsed) {
            MarkdownHighlightedCode(
                code = code,
                language = language,
                highlights = highlights,
                style = TextStyle(fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
            )
        }
    }
}

/** 图片：URL 提取（node）→ 降采样解码（http/data:/本地文件）→ 点按打开/长按保存；加载/失败有反馈。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RichImage(model: MarkdownComponentModel) {
    val context = LocalContext.current
    val url = remember(model.content, model.node) {
        runCatching {
            model.node.findDescendant(MarkdownElementTypes.LINK_DESTINATION)
                ?.getTextInNode(model.content)?.toString()?.ifBlank { null }
        }.getOrNull()
    } ?: return
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            runCatching<android.graphics.Bitmap?> {
                val bytes: ByteArray? = when {
                    url.startsWith("data:image") -> Base64.getMimeDecoder().decode(url.substringAfter("base64,"))
                    url.startsWith("http") -> {
                        // N-3b-2：SSRF 校验收口（specs/04 §3.4——消息内图片既有 http 无防护缺口一并关闭；
                        // 公网放行不受影响；私网/环回/云元数据拦截→failed 态可见反馈）
                        ai.roleplay.domain.tools.validateImageUrl(url)
                        val conn = URL(url).openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 8000; conn.readTimeout = 15000
                        conn.inputStream.use { it.readBytes() }
                    }
                    else -> {
                        // W0-13：file/裸路径仅限应用私有沙箱，其余拦截（落入失败态可见反馈）
                        if (!UriGuard.isReadable(context, url)) error("图片地址在应用沙箱外，已被安全策略拦截")
                        File(url.removePrefix("file://")).readBytes()
                    }
                }
                decodeSampled(bytes)
            }.getOrNull()?.let { bitmap = it } ?: run { failed = true }
        }
    }
    val bmp = bitmap
    when {
        bmp != null -> Image(
            bmp.asImageBitmap(),
            contentDescription = "图片",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .clip(RoundedCornerShape(12.dp))
                // 用户需求：长按图片保存到本地（下载/RoleplayAI）；点按仍为打开
                .combinedClickable(onLongClick = {
                    bmp?.let {
                        val path = LocalSaver.savePng(context, "image-${LocalSaver.stamp()}.png", it)
                        LocalSaver.toast(context, if (path != null) "图片已保存：$path" else "图片保存失败")
                    }
                }) {
                    if (url.startsWith("http")) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    } else if (UriGuard.isReadable(context, url)) {
                        val f = File(url.removePrefix("file://"))
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(
                                        androidx.core.content.FileProvider.getUriForFile(
                                            context, "${context.packageName}.fileprovider", f,
                                        ),
                                        "image/*",
                                    )
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            )
                        }
                    }
                },
        )
        failed -> Text(
            if (url.startsWith("data:")) "图片加载失败：base64 数据无法解码" else "图片加载失败：${url.take(80)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
        else -> Box(
            Modifier.fillMaxWidth().height(120.dp),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
    }
}


/** 库的 findChildOfTypeRecursive 为 internal，自实现等价递归。 */
private fun ASTNode.findDescendant(type: IElementType): ASTNode? {
    if (this.type == type) return this
    for (child in children) {
        val found = child.findDescendant(type)
        if (found != null) return found
    }
    return null
}

/** 批次1：按目标宽/高降采样解码（气泡 ~340dp≈1020px 宽、2048px 高；复查 P3：纵图也约束）。
 *  自已删除的 MarkdownText.kt 迁移（W0-13 死代码清理时发现唯一存活依赖）。 */
/** 降采样解码（>1020×2048 按比例减半采样）——N-3a 起 internal 共享给 async-image 渲染器（RichImage 同管线）。 */
internal fun decodeSampled(bytes: ByteArray?): android.graphics.Bitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    var sample = 1
    while (w / (sample * 2) >= 1020 || h / (sample * 2) >= 2048) sample *= 2
    return android.graphics.BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
    )
}
