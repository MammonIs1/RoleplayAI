package ai.roleplay.ui.components.markdown

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.roleplay.ui.theme.RColors
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.Base64

/**
 * 轻量 Markdown 渲染器（任务书 15.1 / 用户新增需求）：
 * 多级标题、段落、引用、有序/无序列表、**粗体** *斜体* ~~删除~~ `行内码` ==高亮==、
 * [链接](url)、围栏代码块（支持多层嵌套围栏）、表格、图片（本地/URL/base64）、文件卡片。
 */
object Md {
    data class InlinePart(val text: String, val style: SpanStyle, val link: String? = null, val image: String? = null)
    data class Block(
        val kind: String,              // h1..h6|p|quote|ul|ol|code|table|hr|image
        val level: Int = 0,
        val lines: List<String> = emptyList(),
        val language: String? = null,
        val rows: List<List<String>> = emptyList(),
        val imageUrl: String? = null,
    )

    private val fenceRegex = Regex("^(`{3,}|~{3,})\\s*(\\S*)\\s*$")
    // P1-4：正则提常量，避免每次 parse 重建。
    private val headingRegex = Regex("^#{1,6}\\s+")
    internal val ulItemRegex = Regex("^\\s*([-*+]|\\d+[.)])\\s+")
    private val hrRegex = Regex("^(-{3,}|\\*{3,})\\s*$")
    private val imgRegex = Regex("^!\\[.*]\\((.*)\\)\\s*$")
    private val tableSepRegex = Regex("^:?-+:?$") // P1-23：单横线分隔符也识别

    /** 行级解析（支持嵌套围栏：闭合栅栏长度 ≥ 开栅栏长度）。 */
    fun parse(src: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val lines = src.replace("\r\n", "\n").split('\n')
        var i = 0
        var para = mutableListOf<String>()
        fun flushPara() {
            if (para.isNotEmpty()) {
                blocks += Block("p", lines = para.toList())
                para = mutableListOf()
            }
        }
        while (i < lines.size) {
            val line = lines[i]
            val fence = fenceRegex.find(line)
            when {
                fence != null -> {
                    flushPara()
                    val fenceLen = fence.groupValues[1].length
                    val lang = fence.groupValues[2].ifBlank { null }
                    val body = mutableListOf<String>()
                    i++
                    while (i < lines.size) {
                        val close = fenceRegex.find(lines[i])
                        if (close != null && close.groupValues[1].length >= fenceLen) break
                        body += lines[i]
                        i++
                    }
                    blocks += Block("code", lines = body, language = lang)
                    i++
                }
                line.startsWith("```") -> { // 容错：未闭合代码块吃到结尾
                    flushPara()
                    val body = mutableListOf<String>()
                    i++
                    while (i < lines.size) { body += lines[i]; i++ }
                    blocks += Block("code", lines = body)
                }
                headingRegex.containsMatchIn(line) -> {
                    flushPara()
                    val level = line.takeWhile { it == '#' }.length
                    blocks += Block("h$level", lines = listOf(line.dropWhile { it == '#' }.trim()))
                    i++
                }
                line.startsWith("> ") || line == ">" -> {
                    flushPara()
                    val body = mutableListOf<String>()
                    while (i < lines.size && (lines[i].startsWith("> ") || lines[i] == ">")) {
                        body += lines[i].removePrefix("> ")
                        i++
                    }
                    blocks += Block("quote", lines = body)
                }
                ulItemRegex.containsMatchIn(line) -> {
                    flushPara()
                    val body = mutableListOf<String>()
                    while (i < lines.size && ulItemRegex.containsMatchIn(lines[i])) {
                        // P1-21：保留原始缩进，渲染时按缩进级别画嵌套列表。
                        body += lines[i]
                        i++
                    }
                    blocks += Block("ul", lines = body)
                }
                // P1-23：缺首/尾竖线也识别；分隔符单横线可识别；列数归一。
                line.trim().startsWith("|") -> {
                    flushPara()
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val cells = lines[i].trim().trim('|').split('|').map { it.trim() }
                        val isSep = cells.isNotEmpty() && cells.all { tableSepRegex.matches(it) }
                        if (!isSep) rows += cells
                        i++
                    }
                    val width = rows.maxOfOrNull { it.size } ?: 0
                    blocks += Block("table", rows = rows.map { it + List(width - it.size) { "" } })
                }
                hrRegex.matches(line) -> { flushPara(); blocks += Block("hr"); i++ }
                imgRegex.matches(line.trim()) -> {
                    flushPara()
                    blocks += Block("image", imageUrl = imgRegex.find(line.trim())!!.groupValues[1])
                    i++
                }
                line.isBlank() -> { flushPara(); i++ }
                else -> { para += line; i++ }
            }
        }
        flushPara()
        return blocks
    }

    /** 行内解析（段列表方式，避免局部函数捕获接收者问题）。 */
    fun inline(text: String, base: SpanStyle, linkColor: Color, highlightBg: Color, codeBg: Color, codeFg: Color): AnnotatedString {
        data class Seg(val text: String, val style: SpanStyle, val link: String? = null)
        val segs = mutableListOf<Seg>()
        fun push(t: String, st: SpanStyle, link: String? = null) {
            if (t.isNotEmpty()) segs += Seg(t, st, link)
        }
        var i = 0
        val n = text.length
        val buf = StringBuilder()
        val plainStyle = base
        fun flushBuf() { if (buf.isNotEmpty()) { push(buf.toString(), plainStyle); buf.clear() } }
        while (i < n) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > 0) { flushBuf(); push(text.substring(i + 2, end), base.copy(fontWeight = FontWeight.Bold)); i = end + 2 }
                    else { buf.append(text[i]); i++ }
                }
                text[i] == '*' -> { // P1-17：单星号斜体 *text*
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1 && text.substring(i + 1, end).isNotBlank() && !text.substring(i + 1, end).contains('*')) {
                        flushBuf(); push(text.substring(i + 1, end), base.copy(fontStyle = FontStyle.Italic)); i = end + 1
                    } else { buf.append(text[i]); i++ }
                }
                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end > 0) { flushBuf(); push(text.substring(i + 2, end), base.copy(textDecoration = TextDecoration.LineThrough)); i = end + 2 }
                    else { buf.append(text[i]); i++ }
                }
                text.startsWith("==", i) -> {
                    val end = text.indexOf("==", i + 2)
                    if (end > 0) { flushBuf(); push(text.substring(i + 2, end), base.copy(background = highlightBg)); i = end + 2 }
                    else { buf.append(text[i]); i++ }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i) { flushBuf(); push(text.substring(i + 1, end), base.copy(background = codeBg, color = codeFg, fontFamily = FontFamily.Monospace)); i = end + 1 }
                    else { buf.append(text[i]); i++ }
                }
                text.startsWith("[", i) -> {
                    val close = text.indexOf("]", i)
                    if (close > 0 && text.startsWith("(", close + 1)) {
                        val endP = text.indexOf(')', close + 2)
                        if (endP > 0) {
                            flushBuf()
                            push(text.substring(i + 1, close), base.copy(color = linkColor, textDecoration = TextDecoration.Underline), text.substring(close + 2, endP))
                            i = endP + 1
                        } else { buf.append(text[i]); i++ }
                    } else { buf.append(text[i]); i++ }
                }
                else -> { buf.append(text[i]); i++ }
            }
        }
        flushBuf()
        return buildAnnotatedString {
            segs.forEach { s ->
                val start = length
                append(s.text)
                addStyle(s.style, start, length)
                s.link?.let { addStringAnnotation("link", it, start, length) }
            }
        }
    }

}

/** 消息正文 Markdown 渲染入口。 */
@Composable
fun MarkdownText(content: String, modifier: Modifier = Modifier) {
    val base = SpanStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 15.sp,
    )
    // P2-4：浅色画布用更深链接蓝；P2-1：高亮底色跟随主题强调色。
    val linkColor = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) RColors.infoOnLight else RColors.info
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val codeFg = MaterialTheme.colorScheme.onSurface
    val context = LocalContext.current

    // P1-4：按 content 缓存解析结果，流式期间避免无变化的块反复重解析。
    val blocks = remember(content) { Md.parse(content) }

    Column(modifier) {
        blocks.forEach { block ->
            when (block.kind) {
                "code" -> CodeBlock(block)
                "table" -> TableBlock(block)
                "image" -> ImageBlock(block.imageUrl ?: return@forEach)
                "quote" -> Row {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight() // P3-26：替代 intrinsicSize 双重测量
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    )
                    // P1-18：引用可选中；P1-16：链接可点击。
                    SelectionContainer {
                        LinkableText(
                            remember(block.lines.joinToString("\n"), base, linkColor, highlightBg, codeBg, codeFg) {
                                Md.inline(block.lines.joinToString("\n"), base, linkColor, highlightBg, codeBg, codeFg)
                            },
                            Modifier.padding(start = RSpacing.x2),
                        )
                    }
                }
                "hr" -> HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                "ul" -> Column {
                    block.lines.forEach { item ->
                        // P1-21：缩进两格算一级，嵌套列表逐级缩进。
                        val level = item.takeWhile { it == ' ' }.length / 2
                        Row(Modifier.padding(start = (level * 12).dp)) {
                            Text(
                                if (Regex("^\\d+[.)]").containsMatchIn(item)) item.takeWhile { it != '.' && it != ')' } + "."
                                else "•",
                                // P3-27：bullet 字号与正文（15sp）统一。
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = RSpacing.x2),
                            )
                            // P1-18：列表项可选中；P1-16：链接可点击。
                            SelectionContainer {
                                LinkableText(
                                    remember(item, base, linkColor, highlightBg, codeBg, codeFg) {
                                        Md.inline(item.replace(Md.ulItemRegex, ""), base, linkColor, highlightBg, codeBg, codeFg)
                                    },
                                )
                            }
                        }
                    }
                }
                else -> {
                    val style = when (block.kind) {
                        "h1" -> base.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        "h2" -> base.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        "h3" -> base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        "h4" -> base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        "h5", "h6" -> base.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> base
                    }
                    val text = block.lines.joinToString("\n")
                    SelectionContainer {
                        LinkableText(
                            remember(text, style, linkColor, highlightBg, codeBg, codeFg) {
                                Md.inline(text, style, linkColor, highlightBg, codeBg, codeFg)
                            },
                            Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** P1-16：文本中 "link" annotation 可点按，系统方式打开 URL。 */
@Composable
private fun LinkableText(annotated: AnnotatedString, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = annotated,
        onTextLayout = { layout = it },
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures { offset ->
                val result = layout ?: return@detectTapGestures
                val pos = result.getOffsetForPosition(offset)
                annotated.getStringAnnotations("link", 0, annotated.length)
                    .firstOrNull { pos in it.start until it.end }
                    ?.item
                    ?.let { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
            }
        },
    )
}

@Composable
private fun CodeBlock(block: Md.Block) {
    val clipboard = LocalClipboardManager.current
    // P1-22：空代码块（如流式结尾未闭合围栏）不渲染，避免空头部。
    if (block.lines.isEmpty()) return
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) { kotlinx.coroutines.delay(1500); copied = false }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(RSpacing.x2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                block.language ?: "text",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (copied) "已复制 ✓" else "复制", // P1-22：复制反馈
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable {
                        clipboard.setText(AnnotatedString(block.lines.joinToString("\n")))
                        copied = true
                    }
                    .padding(horizontal = RSpacing.x2),
            )
        }
        SelectionContainer {
            Text(
                block.lines.joinToString("\n"),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp) // P1-22：超长代码块限高内部滚动
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun TableBlock(block: Md.Block) {
    val outline = MaterialTheme.colorScheme.outline
    val linkColor = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) RColors.infoOnLight else RColors.info
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, outline, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState()),
    ) {
        block.rows.forEachIndexed { r, cells ->
            Row(
                // P1-15：HorizontalDivider 在横向滚动里塌缩 0 宽；改用 drawWithContent 按行内容宽度画底边线。
                Modifier.drawWithContent {
                    drawContent()
                    if (r < block.rows.size - 1) {
                        drawLine(
                            outline,
                            Offset(0f, size.height - 0.5.dp.toPx()),
                            Offset(size.width, size.height - 0.5.dp.toPx()),
                            1.dp.toPx(),
                        )
                    }
                },
            ) {
                cells.forEach { cell ->
                    // P1-18：单元格可选中（长按起选，普通拖动仍走横向滚动）。
                    SelectionContainer {
                        Text(
                            Md.inline(cell, SpanStyle(fontSize = 13.sp), linkColor, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier
                                .padding(RSpacing.x2)
                                .widthIn(min = 80.dp),
                            fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

/** 图片块：本地文件 / base64 / http；点按用系统查看器打开本地文件。 */
@Composable
private fun ImageBlock(url: String) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            // 批次1：降采样解码（12MP 全分辨率≈48MB/张，大图会话 OOM 主因）。
            runCatching<android.graphics.Bitmap?> {
                val bytes: ByteArray? = when {
                    // 复查 P3：MIME 解码器容忍换行（模型输出的 data URI 偶有换行包裹）。
                    url.startsWith("data:image") -> Base64.getMimeDecoder().decode(url.substringAfter("base64,"))
                    url.startsWith("http") -> {
                        val conn = URL(url).openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 8000; conn.readTimeout = 15000
                        conn.inputStream.use { it.readBytes() }
                    }
                    else -> File(url.removePrefix("file://")).readBytes()
                }
                decodeSampled(bytes)
            }.getOrNull()?.let { bitmap = it } ?: run { failed = true }
        }
    }

    val bmp = bitmap
    when {
        bmp != null -> {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
            ) {
                Image(
                    bmp.asImageBitmap(),
                    contentDescription = "图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp) // P1-19：竖图限高，不撑爆气泡
                        .clickable {
                            // P1-20：网络图打开浏览器；本地文件走 FileProvider 系统查看器。
                            if (url.startsWith("http")) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            } else {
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
            }
        }
        failed -> Text(
            // P1-19：失败文案不打印 base64 原文。
            if (url.startsWith("data:")) "图片加载失败：base64 数据无法解码" else "图片加载失败：${url.take(80)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
        else -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
    }
}

/** 批次1：按目标宽/高降采样解码（气泡 ~340dp≈1020px 宽、2048px 高；复查 P3：纵图也约束）。 */
internal fun decodeSampled(bytes: ByteArray?): android.graphics.Bitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    var sample = 1
    while (w / (sample * 2) >= 1020 || h / (sample * 2) >= 2048) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}
