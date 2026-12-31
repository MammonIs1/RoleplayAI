package ai.roleplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.chat.formatFormSummary
import ai.roleplay.ui.components.rendering.FoldableMarkdown
import ai.roleplay.ui.components.rendering.LocalSaver
import ai.roleplay.ui.components.rendering.MessageScope
import ai.roleplay.ui.components.rendering.PngResult
import ai.roleplay.ui.components.rendering.backgroundPng
import ai.roleplay.ui.components.rendering.foregroundExport
import ai.roleplay.ui.components.rendering.pngGate
import ai.roleplay.ui.components.rendering.withOwnedImage
import ai.roleplay.ui.theme.RRadii
import ai.roleplay.ui.theme.RSpacing

/**
 * 渲染测试间：全场景内容渲染画廊（T-RENDER/T-FOLDSYS 验收工具）。
 * 每个样本一张卡：标题 + 渲染结果（FoldableMarkdown 全链路 = 用户实际所见）。
 * 音频/视频为形态示意卡（当前无播放器，展示目标形态与降级文案）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenderTestScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var capturing by remember { mutableStateOf(false) }
    var captureMsg by remember { mutableStateOf<String?>(null) }
    // 仅本页固定表单样本授权交互，按卡隔离并跨列表回收保留；不绑定聊天、存储、网络或自动发送。
    val sampleScope = remember { MessageScope() }
    var sampleDraft by remember { mutableStateOf<String?>(null) }
    val selectScope = remember { MessageScope() }
    var selectDraft by remember { mutableStateOf<String?>(null) }
    val dateScope = remember { MessageScope() }
    var dateDraft by remember { mutableStateOf<String?>(null) }
    val tripScope = remember { MessageScope() }
    var tripDraft by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(captureMsg) {
        if (captureMsg != null) { kotlinx.coroutines.delay(5000); captureMsg = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("渲染测试间") },
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    // 自动完整截图：逐项滚动 + 窗口绘制捕获，存 下载/RoleplayAI-render（免权限）
                    IconButton(
                        onClick = {
                            if (!capturing) {
                                capturing = true
                                captureMsg = "自动截图进行中…请保持应用在前台"
                                scope.launch {
                                    try {
                                        captureMsg = lifecycle.foregroundExport { captureGallery(context, listState) }
                                    } catch (cancelled: CancellationException) {
                                        captureMsg = null
                                        throw cancelled
                                    } catch (_: Exception) {
                                        captureMsg = "截图中断，请检查保存目录"
                                    } finally {
                                        capturing = false
                                    }
                                }
                            }
                        },
                        enabled = !capturing,
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = "自动完整截图")
                    }
                },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            LazyColumn(
                Modifier.fillMaxSize().padding(RSpacing.screenH),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
            ) {
                items(RenderSamples.samples.size) { i ->
                    val (title, content) = RenderSamples.samples[i]
                    SampleCard(title, content, "rt$i")
                }
                item {
                    SampleCard("组件 · 单选与本地草稿", "", "radio") {
                        Text("只在测试间预览，不写入对话，也不会发送。", style = MaterialTheme.typography.bodySmall)
                        FoldableMarkdown(RenderSamples.radioForm, seed = "render-test:radio", messageScope = sampleScope,
                            onFormSubmit = { sampleDraft = formatFormSummary(it) })
                        Text(sampleDraft?.let { "上次填入的测试草稿：\n$it" } ?: "测试草稿为空。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    SampleCard("组件 · 分段与下拉联动", "", "select") {
                        Text("切换路线后重新选择站点。草稿只在本卡预览，不会发送。", style = MaterialTheme.typography.bodySmall)
                        FoldableMarkdown(RenderSamples.selectForm, seed = "render-test:select", messageScope = selectScope,
                            onFormSubmit = { selectDraft = formatFormSummary(it) })
                        Text(selectDraft?.let { "上次填入的测试草稿：\n$it" } ?: "测试草稿为空。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    SampleCard("组件 · 闰日与日期范围", "", "date") {
                        Text("选择日期后点确定，或取消保留原日期。草稿只在本卡预览，不会发送。", style = MaterialTheme.typography.bodySmall)
                        FoldableMarkdown(RenderSamples.dateForm, seed = "render-test:date", messageScope = dateScope,
                            onFormSubmit = { dateDraft = formatFormSummary(it) })
                        Text(dateDraft?.let { "上次填入的测试草稿：\n$it" } ?: "测试草稿为空。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    SampleCard("组件 · 本地行程表单", "", "trip") {
                        Text("填入名称并勾选确认。只预览本卡草稿，不写入对话，不会发送。", style = MaterialTheme.typography.bodySmall)
                        FoldableMarkdown(RenderSamples.tripForm, seed = "render-test:trip", messageScope = tripScope,
                            onFormSubmit = { tripDraft = formatFormSummary(it) })
                        Text(tripDraft?.let { "上次填入的测试草稿：\n$it" } ?: "测试草稿为空。",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item { SampleCard("音频消息（形态示意）", "", "audio-mock", extra = { AudioMockCard() }) }
                item { SampleCard("视频消息（形态示意）", "", "video-mock", extra = { VideoMockCard() }) }
                item { Spacer(Modifier.height(72.dp)) }
            }
            // 截图进度横幅
            if (capturing || captureMsg != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = RSpacing.x2),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    tonalElevation = 6.dp,
                ) {
                    Row(
                        Modifier.padding(horizontal = RSpacing.x4, vertical = RSpacing.x2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (capturing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.inverseOnSurface)
                            Spacer(Modifier.width(RSpacing.x2))
                        }
                        Text(
                            captureMsg ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    }
                }
            }
        }
    }
}

/** 找到 Activity 上下文（decorView 捕获需要窗口）。 */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx: android.content.Context = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return this as? android.app.Activity
}

/**
 * 自动完整截图：逐项滚动到顶 → 等待组合稳定 → decorView 绘制到 Bitmap → 存 PNG。
 * 免 MediaProjection/免权限/免前台服务；应用保持前台即可。
 */
private suspend fun captureGallery(context: android.content.Context, listState: androidx.compose.foundation.lazy.LazyListState): String {
    val activity = context.findActivity() ?: error("未找到 Activity 窗口")
    val decor = activity.window.decorView
    val total = listState.layoutInfo.totalItemsCount
    var saved = 0
    for (i in 0 until total) {
        withContext(Dispatchers.Main) { listState.scrollToItem(i) }
        delay(420) // 等组合/图片解码稳定
        val result = pngGate.run {
            // 只有窗口绘制必须留在主线程，Bitmap 不经可取消的 withContext 传出。
            withContext(Dispatchers.Main) {
                val w = decor.width
                val h = decor.height
                if (w <= 0 || h <= 0) return@withContext PngResult.Failed
                val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                withOwnedImage(bitmap, android.graphics.Bitmap::recycle) { bmp ->
                    decor.draw(android.graphics.Canvas(bmp))
                    val name = String.format(java.util.Locale.US, "render-%02d.png", i)
                    backgroundPng { check -> LocalSaver.savePng(context, name, bmp, check, gallery = true) }
                }
            }
        }
        if (result !is PngResult.Saved) {
            val cause = if (result == PngResult.Busy) "正在保存其他图片" else "截图保存失败"
            return "$cause，已保存 $saved/$total 张"
        }
        saved++
    }
    withContext(Dispatchers.Main) { listState.scrollToItem(0) }
    val dir = if (android.os.Build.VERSION.SDK_INT >= 29) "下载/RoleplayAI-render" else "应用私有图片目录/render-capture"
    return if (saved == 0) "未找到可截图的内容" else "已保存 $saved 张截图 → $dir"
}

@Composable
private fun SampleCard(
    title: String,
    content: String,
    seed: String,
    extra: (@Composable () -> Unit)? = null,
) {
    Card(
        shape = RoundedCornerShape(RRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(RSpacing.x4)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(RSpacing.x2))
            if (content.isNotEmpty()) {
                FoldableMarkdown(content, seed = "render-test:$seed")
            }
            extra?.invoke()
        }
    }
}

@Composable
private fun AudioMockCard() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Audiotrack, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(RSpacing.x3))
        Column(Modifier.weight(1f)) {
            Text("语音消息 · 0:42", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.width(RSpacing.x2))
        Icon(Icons.Filled.PlayArrow, contentDescription = "播放", tint = MaterialTheme.colorScheme.primary)
    }
    Text(
        "当前版本未接入 TTS/播放器——此处为形态示意（正式实现将支持播放/暂停/倍速/转写）。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun VideoMockCard() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(RSpacing.x2))
            Text("视频消息 · 1:23 · 1080p", style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "当前版本未接入视频播放器——此处为形态示意（正式实现将支持封面/时间戳/全屏）。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** 样本集：覆盖表格/代码/结构化数据/富文本/链接/特殊内容/混排。 */
object RenderSamples {
    internal const val tripForm = "<form><input id='trip' placeholder='行程名称' value='' defaultValue='旧名称' required/>" +
        "<textarea id='notes' placeholder='备注（选填）'/><text>人数</text><slider id='people' min='1' max='6' step='1' value='2'/>" +
        "<checkbox id='ok' label='我已确认行程' checked='false' defaultChecked required/>" +
        "<button submit/><button submit loading/><button label='在线预订'/></form>\n" +
        "<text>{trip ? trip : '待命名'} · {people} 人 · {ok ? '已确认' : '待确认'}</text>"

    internal const val dateForm = "<form><date-picker id='day' block required clearable placeholder='请选择出发日' " +
        "min='2028-02-28' max='2028-03-01' defaultValue='2028-02-29'/><button submit/></form>\n" +
        "<text>出发日：{day ? day : '未选择'}</text>"

    internal const val selectForm = "<form><segmented-control id='route' label='路线' options={['山线','海线']} defaultValue='山线'/>" +
        "<select id='pick' name='站点' block required clearable placeholder='请选择站点' defaultValue='松林' " +
        "options={route == '山线' ? ['松林','石桥'] : ['海湾','灯塔']}/><button submit/></form>\n" +
        "<text>当前路线：{route}</text>"

    internal const val radioForm = "<form><radio-group id='period' label='出发时间' direction='horizontal' defaultValue='清晨' required>" +
        "<radio value='清晨'/><radio value='午后'/><radio disabled value='深夜'/></radio-group><button submit/></form>\n" +
        "<text>当前选择：{period}</text>"

    val samples: List<Pair<String, String>> = buildList {
        add("表格 · 基础" to """
| 角色 | 阵营 | 好感度 |
|---|---|---|
| 林霜 | 守序 | 82 |
| 陆吾 | 中立 | 45 |
| 白泽 | 守序 | 91 |
""".trimIndent())

        add("表格 · 对齐语法" to """
| 左对齐 | 居中 | 右对齐 |
|:-----|:----:|-----:|
| a | b | c |
| 长文本单元格内容会正常换行显示 | x | 12345 |
""".trimIndent())

        add("表格 · 宽表（7 列）" to """
| 模型 | 供应商 | 协议 | 思考 | 温度 | Token/s | 状态 |
|---|---|---|---|---|---|---|
| gpt-6.3-astra | xingchiapi | codex | 高 | 0.7 | 45 | 启用 |
| deepseek-chat | deepseek | openai | 低 | 1.0 | 60 | 启用 |
| qwen3-max | dashscope | openai | — | 0.8 | 55 | 停用 |
""".trimIndent())

        add("表格 · 空单元格与转义" to """
| A | B | C |
|---|---|---|
|  | 空 | 值 |
| 含竖线 | a \| b | 正常 |
""".trimIndent())

        add("表格 · 无分隔行（降级演示）" to """
| 这 | 种 | 表格 |
缺少分隔行 | GFM | 不识别 |
""".trimIndent())

        add("表格 · 紧跟段落无空行" to """
前置段落文字
| 列一 | 列二 |
|---|---|
| 1 | 2 |
后续段落
""".trimIndent())

        add("表格 · 原文回退与未闭合标记" to buildString {
            appendLine("| 标记 | 数据 |")
            appendLine("|---|---:|")
            appendLine("| 未闭合 * | [1,2] |")
            appendLine()
            appendLine("|列".repeat(16) + "|")
            appendLine("|---".repeat(16) + "|")
            repeat(32) { appendLine("| 第 ${it + 1} 行 |") }
            appendLine()
            appendLine("下表应正常显示。")
            appendLine("甲 | 乙")
            appendLine("--- | ---")
            append("A \\| B | **完成**")
        })

        add("表格 · 导出换行与对齐" to """
| 显式左对齐 | 正文 | 数量 |
|:---|---|---|
| 123 | 这里是正文两端对齐的示例，组合字符 é、🧑🏽‍💻 和 Token/s 都应该完整显示。 | 123 |
| 短标签 | Long  words stay together unless the word is abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ. | 5 |
""".trimIndent())

        add("代码 · 多语言" to """
```kotlin
fun greet(name: String): String {
    require(name.isNotBlank()) { "名字不能为空" }
    return "你好，${'$'}name"
}
```

```python
def fib(n: int) -> int:
    a, b = 0, 1
    for _ in range(n):
        a, b = b, a + b
    return a
```

```bash
#!/bin/bash
for f in *.log; do echo "== ${'$'}f"; done
```
""".trimIndent())

        add("代码 · 嵌套围栏（```` 包 ```）" to """
````markdown
# 外层是 markdown
```inner
内层代码块应原样显示
```
````
""".trimIndent())

        add("代码 · 超长 60 行（触发自动折叠）" to (1..60).joinToString("\n") { "val line$it = compute($it) // 第 $it 行" }.let { "```kotlin\n$it\n```" })

        add("代码 · 空代码块" to "```text\n```")

        add("结构化数据 · JSON 30 字段（触发折叠）" to "```json\n{\n" + (1..30).joinToString(",\n") { """  "configField$it": {"enabled": true, "weight": $it}""" } + "\n}\n```")

        add("结构化数据 · XML" to """
```xml
<worldbook>
  <entry id="1" priority="10">
    <key>归墟城</key>
    <content>深海之下的古城，压强是地表的三倍。</content>
  </entry>
</worldbook>
```
""".trimIndent())

        add("结构化数据 · YAML" to """
```yaml
character:
  name: 林霜
  traits:
    - 外冷内热
    - 剑痴
  relationship:
    intimacy: 82
    trust: 65
```
""".trimIndent())

        add("富文本 · 标题与段落层级" to """
# 一级标题
## 二级标题
### 三级标题
#### 四级标题

这是正文段落，包含 **粗体**、*斜体*、***粗斜体***、~~删除线~~、==高亮标记== 与 `行内代码`。

正文第二行继续，测试段落内换行与长文本自动折行行为是否正常，这里再补充一些文字让段落足够长以触发多行渲染。
""".trimIndent())

        add("富文本 · 多级引用" to """
> 一级引用：深海之城从未见过阳光。
>
>> 二级引用：但发光的水母照亮了街道。
>
>> 三级引用：也照亮了人们脸上的悲伤与释然。
""".trimIndent())

        add("富文本 · 任务列表" to """
- [x] 完成世界书迁移
- [x] 接入新渲染器
- [ ] 折叠系统搜索定位
- [ ] 音频播放器
""".trimIndent())

        add("列表 · 三级嵌套混排" to """
1. 第一层有序
   - 第二层无序
     - 第三层无序
     - 另一条第三层
   - 回到第二层
2. 第二项
   1. 有序子项一
   2. 有序子项二
3. 第三项
""".trimIndent())

        add("链接 · 行内/自动/引用式" to """
行内链接：[官方文档](https://example.com/docs)
自动链接：https://auto.link.example.com
引用链接：[引用定义][ref1]

[ref1]: https://example.com/ref "可选标题"
""".trimIndent())

        add("图片 · 网络图与失败降级" to """
![网络示例图](https://invalid.example.invalid/no-such-image.png)

上面是必然失败的图片（演示失败文案不打印 base64/长 URL）。
""".trimIndent())

        add("特殊 · 脚注与 HTML 片段" to """
这里有个脚注[^1]，还有一段 HTML：

<kbd>Ctrl</kbd> + <kbd>S</kbd> 保存。

[^1]: 脚注内容（当前渲染器不支持脚注，应原样显示而非崩溃）。
""".trimIndent())

        add("特殊 · Mermaid（降级为代码块）" to """
```mermaid
graph TD
    A[用户消息] --> B{模式?}
    B -->|普通| C[直接生成]
    B -->|角色扮演| D[角色卡+世界书注入]
    D --> C
```
""".trimIndent())

        add("特殊 · LaTeX 与数学符号（降级演示）" to """
行内公式 ${'$'}E = mc^2${'$'} 与独立公式：

$$\sum_{i=1}^{n} x_i^2$$

当前版本降级显示原文；二期评估 KaTeX 移植。化学式：H₂O、CO₂。
""".trimIndent())

        add("特殊 · Emoji 与全角字符" to """
情感表达：🎭🌊⚔️🏮✨

全角竖线｜不会误判为表格：这一行含有｜字符但没有分隔行。

数学符号：±×÷≠≈∞ 与数学字母：𝑓(𝑥) = 𝑥²。
""".trimIndent())

        add("混排 · 长消息综合（折叠+滚动+性能）" to buildString {
            appendLine("# 归墟城纪事")
            appendLine()
            appendLine("林霜合上卷宗，窗外是永夜的海。她想起师父说过的话——")
            appendLine()
            appendLine("> 城在下沉，但灯还亮着。")
            appendLine()
            appendLine("## 值班表")
            appendLine()
            appendLine("| 班次 | 负责人 | 状态 |")
            appendLine("|---|---|---|")
            appendLine("| 子时 | 林霜 | 在岗 |")
            appendLine("| 丑时 | 陆吾 | 换击中 |")
            appendLine("| 寅时 | 白泽 | 待命 |")
            appendLine()
            appendLine("## 探测记录（长代码块，应自动折叠）")
            appendLine()
            appendLine("```kotlin")
            repeat(45) { appendLine("sonar.ping(depth = ${it * 3}m, echo = ${it % 7}) // 记录 $it") }
            appendLine("```")
            appendLine()
            appendLine("## 待办")
            appendLine()
            appendLine("- [x] 修复声呐阵列")
            appendLine("- [ ] 联系陆吾")
            appendLine("- [ ] 给白泽带灯")
            appendLine()
            appendLine("任务完成后，她把卷宗放回架子，吹熄了灯。")
        })

        // ---- 图表与卡片（2026-12-27 用户需求：折线/柱状/扇形 + 链接预览/交付文件）----
        add("图表 · 折线图" to """
```chart
{"type":"line","title":"月度活跃趋势","categories":["1月","2月","3月","4月","5月","6月"],"series":[{"name":"新增用户","values":[120,200,150,280,240,320]},{"name":"回访用户","values":[80,90,110,140,130,180]}]}
```
""")

        add("图表 · 柱状图" to """
```chart
{"type":"bar","title":"各模型调用分布","categories":["gpt-6.3","deepseek","qwen3-max"],"series":[{"name":"本周","values":[420,310,180]},{"name":"上周","values":[380,290,220]}]}
```
""")

        add("图表 · 饼图" to """
```chart
{"type":"pie","title":"流量来源","categories":["搜索","社交","直接","引荐"],"series":[{"name":"份额","values":[45,25,20,10]}]}
```
""")

        add("图表 · 环形图" to """
```chart
{"type":"donut","title":"Token 消耗构成","categories":["上下文","正文","推理","工具结果"],"series":[{"name":"Tokens","values":[5200,3100,1800,900]}]}
```
""")

        add("卡片 · 链接预览" to """
官方文档已更新：
https://developer.android.com/jetpack/compose
也可以看看 Material Design 3 规范：https://m3.material.io
""")

        add("卡片 · 交付文件" to """
打包好的安装包可以直接安装：
```file
{"name":"RoleplayAI-debug-20261227.apk","type":"apk","size":"20.3 MB","desc":"Android 调试包（aarch64）"}
```
备份文件同目录：
```file
{"name":"roleplay-backup-20261227.json","type":"json","size":"1.2 MB","desc":"全量数据备份（不含 API 密钥）"}
```
""")

        add("组件 · 超深时只显示原文" to buildString {
            appendLine("<card>")
            repeat(16) { appendLine("{#if true}<col>") }
            appendLine("<input id=\"demo\"/>")
            repeat(16) { appendLine("</col>{/if}") }
            appendLine("</card>")
            append("<badge>后续组件正常显示</badge>")
        })
        add("组件 · 跨容器循环与整块回退" to buildString {
            appendLine("<list marker=\"number\">{#each ['甲','乙'] as x, i}<list-item><badge>{i+1} · {x}</badge></list-item>{/each}</list>")
            append("<form><input name=\"demo\"/><card>{#each [1,2,3,4,5,6,7,8,9,10] as a}<row>")
            append("{#each [1,2,3,4,5,6,7,8,9,10] as b}")
            repeat(10) { append("<divider/>") }
            appendLine("{/each}</row>{/each}</card><button submit/></form>")
            append("<badge>后续组件正常显示</badge>")
        })
        add("组件 · 表达式预算与短路" to buildString {
            appendLine("<badge>{${(1..100).joinToString("+")}} · {true || missing ? '正常' : '异常'}</badge>")
            append("<form><input name=\"demo\"/><text>{'甲'")
            repeat(361) { append("+1") } // 最终不足 400 字，累计中间拼接先达到保护限额
            appendLine("}</text><button submit/></form>")
            append("<badge>后续组件正常显示</badge>")
        })
    }
}
