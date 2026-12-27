# 消息渲染统一架构研究（05）

> 2026-12-27 ｜ 只读研究，未改动任何项目文件 ｜ 状态：初稿
> 范围：Android Kotlin+Compose（minSdk 26 / Material 3）聊天应用的消息渲染统一架构。
> 现有实现：`app/src/main/java/ai/roleplay/ui/components/markdown/MarkdownText.kt`（528 行手写轻量 Markdown 渲染器）。
> 证据说明见文末第 8 节：本次 api.github.com 未认证配额耗尽（重置于 06:32），主通道为 raw.githubusercontent.com 抓取源码/README、Maven Central 查询 API、JitPack 构建 API；无法核实处均标注证据等级。

---

## 0. 结论速览

1. **主推方案：mikepenz/multiplatform-markdown-renderer（`-android` + `-m3` 模块）作为语义层底座**——Apache-2.0、活跃（★1.2k、2026-12 仍在提交、69 commits/月、0.43.0）、基于 JetBrains `org.jetbrains:markdown` 解析、内建 GFM（表格/任务列表/删除线/autolink/GitHub alerts）、`rememberStreamingMarkdownState()` 增量流式（只重解析不稳定尾部）、代码高亮走可选 `-code` 模块（dev.snipme:highlights，纯 Kotlin）、图片走 Coil2/Coil3 transformer。与本项目 Material 3 + Compose 技术栈零阻抗（兼容兜底：v0.27.0 = Kotlin 2.0.21，已核实可直接消费）。
2. **功能最强但门槛更高：re-ovo/bettertext**——MIT、活跃（0.1.7+）、专为 LLM 聊天回复设计：KaTeX 0.19.1 Kotlin 移植（行内公式可换行）、highlight.js 11.11.1 Kotlin 移植（30 语言）、自研流式增量解析（`MarkdownStreamParser`：未闭合 `**`/`$\frac{`/半截表格在流式期间闭合或隐藏）、自研 StaticLayout 文本层（绕过 Compose 两个已知缺陷）。**风险**：新项目 ★6 单人维护；**构建工具链为 Kotlin 2.4.21 + Compose BOM 2026.11.01 + AGP 9.4.1**，本项目当前 Kotlin 2.0.20 + BOM 2024.09.03 + compileSdk 34 无法消费（Kotlin 元数据版本超上限），需先完成工具链升级（受 aarch64 aapt2 只支持 android-34 资源表限制，见 `app/build.gradle.kts` 注释）→ 列为二期目标，引入时建议 vendor 化。
3. **解析器只引不换品牌：`org.jetbrains:markdown`（0.7.x，KMP，Apache-2.0）** 是两条路线共同的底座，可独立用于自研渲染层。
4. **高亮：`dev.snipme:highlights` 1.2.0**（KMP 纯 Kotlin，17 语言，支持增量重算与缓存）优于 tree-sitter JNI（重、要带各语言 so/grammar）与停更的 Prism4j（io.noties 2.0.0，2019-06 后无更新）。JSON/XML/YAML 不在 Highlights 清单内，走结构化折叠组件（自研）而非词法高亮。
5. **架构核心决策：三层分离**——原始数据层（API 原始响应/流式事件/工具调用/附件引用，落 `message_versions.metadataJson` + 原始响应独立存储）→ 语义层（`sealed interface ContentBlock` + `MessagePart`，未知块 `Unknown` 降级为原文）→ 表现层（按 block 类型分发到 composable）。流式经 `StreamingContentAssembler` 产出「稳定头 + 不稳定尾」。
6. Mermaid 移动端结论：**原生渲染不可行**（无 Kotlin 渲染器，mermaid.js 依赖完整 DOM/SVG）；默认降级为「图表代码块」，可选后置按需 WebView 方案。
7. LaTeX 移动端结论：短期降级展示原文；中期首选 bettertext `:latex`（KaTeX 移植，行内可换行，唯一达到 Web 端体验的方案）；备选 `ru.noties:jlatexmath-android` 0.2.0（2020-04 后停更，位图渲染、行内公式不能随文本换行）。

---

## 1. 背景与现状

### 1.1 数据与流式链路（现状）

- 消息内容唯一来源是 `message_versions.content`（纯文本字符串）+ `contentType: String = "text"` + `metadataJson: String = "{}"`（`MessageEntities.kt:65-76`）。**没有结构化内容模型**，也没有工具调用/附件的持久化结构（metadataJson 目前为空约定）。
- 流式接口是纯字符串增量：`ModelProvider.stream(request, onChunk: (content, reasoning) -> Unit)`（`ModelProvider.kt:49`），适配器差异封装在实现内（OpenAiCompat / Gemini / Anthropic / Codex Responses）。**没有结构化流事件**（无 tool_call delta、无 block 级事件）。
- UI 侧 `ChatScreen.kt:1197`：用户消息纯 `Text`，AI 消息整体 `MarkdownText(msg.content)`；`msg.partial` 标记生成中。

### 1.2 现有 MarkdownText.kt 能力与问题

能力（`Md` object）：
- 行级块解析：标题 h1-h6、段落、引用（不嵌套）、单层列表（保留缩进模拟嵌套）、围栏代码（支持多层嵌套围栏）、表格（P1-23 容错：缺首尾竖线/单横线分隔）、分隔线、独立图片行、**未闭合围栏容错（吃到结尾）**。
- 行内扫描器：`**粗体** *斜体* ~~删除~~ ==高亮== \`行内码\` [链接](url)`，失败字符回退原文。
- 渲染：代码块头部+复制按钮+限高滚动；表格横向滚动+`drawWithContent` 行线；图片三源加载（http/base64/本地）+降采样+点击查看。

问题：
1. **解析正确性**：行级正则不支持嵌套引用、嵌套列表内代码块、列表项内多行内容、HTML、脚注、任务列表、行内图片、`*强调*`跨行等 GFM 常见形态；行内扫描器无优先级与转义处理（`\*` 不转义、`**a*b**` 误判）。
2. **流式性能**：`remember(content) { Md.parse(content) }`（`MarkdownText.kt:246`）——每 token 全量重解析全文；长回复后期 O(n²)。
3. **数据模型**：`Block.kind: String` 弱类型 + `lines: List<String>`（未解析的原始行），语义信息丢失（表格对齐、语言、任务勾选等无处安放）。
4. **图片加载**：手写 `HttpURLConnection`（无缓存、无取消、阻塞 IO 协程）、base64 大图占内存。
5. **无高亮/数学/折叠/工具卡** 等聊天场景刚需。

### 1.3 硬约束

- `app/build.gradle.kts`：compileSdk 34（**aarch64 环境的 aapt2 只能解析 android-34 及更早框架资源表**，升 35 需 qemu x86_64 方案）、Kotlin 2.0.20、Compose BOM 2024.09.03、AGP 8.x、KSP、无图片库无 Markdown 库。
- Kotlin 2.0.20 编译器只能读取 ≤2.1 元数据 → **任何以 Kotlin ≥2.2 编译的库都无法直接依赖**，引入第三方库必须先核对其 Kotlin 版本（这是 bettertext 一票否决、mikepenz/highlights 需要版本核实的根本原因）。
- 手机 App、气泡宽度 ~340dp、LazyColumn 会话列表。

---

## 2. 开源方案评估

### 2.1 评估总表

| 候选 | 许可证 | 维护 | 流式 | 代码高亮 | 数学 | 自定义能力 | 体积/依赖 | 采用建议 |
|---|---|---|---|---|---|---|---|---|
| **re-ovo/bettertext** (0.1.7) | MIT | 活跃但**新而小**（★6，master 最后提交 2026-11；JitPack 0.1.0→0.1.7 全部构建成功）——单人项目单点风险 | ★★★ 自研增量解析器，未闭合语法闭合/隐藏 | ★★★ highlight.js 11.11.1 Kotlin 移植，30 语言 | ★★★ KaTeX 0.19.1 Kotlin 移植，行内可换行，mhchem | 组件注册制（code/table/image/details/math 全部由宿主注册）；不绑 Material3 | minSdk 24；依赖 JetBrains markdown(rikkahub fork)+Jsoup+Compose | **二期首选**（需先升 Kotlin≥2.4/Compose BOM 2026.x/compileSdk≥36，与 aarch64 限制冲突）；引入方式建议 vendor 化或持续盯上游（star 少）；LaTeX 模块单独值得移植参考 |
| **mikepenz/multiplatform-markdown-renderer** (0.43.0) | Apache-2.0 | **活跃**（★1169，pushed 2026-12-26，69 commits/月） | ★★☆ `rememberStreamingMarkdownState()`：append-only，只重解析不稳定尾（`stableAst`/`unstableAstTail` 快照）；未闭合语法处理弱于 bettertext | ★★☆ 可选 `-code` 模块接 dev.snipme:highlights | ✗ 无 | ★★★ `MarkdownComponents` 每个 AST 节点可替换；`markdownColor()/markdownTypography()`；coil2/coil3 图片 transformer；extended-spans | 依赖 `org.jetbrains:markdown` 0.7.18；分模块（core/-m2/-m3/-code/-coil2/-coil3） | **一期主推**：`-android`+`-m3`；最新版工具链新（main 用 compose-ui 1.13.x，Kotlin 版本未知），**兼容兜底已核实：v0.27.0 tag = Kotlin 2.0.21 + AGP 8.7.2**（tag toml 一手证据），本项目 Kotlin 2.0.20 可直接消费；引入时从 0.27.x 起步，试升最新 |
| **JetBrains/markdown** (`org.jetbrains:markdown` 0.7.18) | Apache-2.0 | **活跃**（★976，master 最后提交「last wednesday」） | 解析器无流式概念，但 AST 可自行做稳定前缀缓存 | ✗ | ✗ | 解析器本身（GFM flavour：表格/删除线/autolink；**不支持脚注**） | 纯 Kotlin，零依赖 | **解析器层直接引入**（自研路线或 mikepenz 路线皆用它） |
| **SnipMeDev/Highlights** (`dev.snipme:highlights` 1.2.0) | Apache-2.0 | 活跃（★197，最后提交 2026-11） | 支持增量：实例缓存分析结果，代码小改重算快 | 本体 | ✗ | 主题/粗体/异步模式；输出 highlight 列表→AnnotatedString 自由映射 | 纯 Kotlin | **高亮直接引入**（17 语言：C/C++/Dart/Java/Kotlin/Rust/C#/JS/TS/Go/Python/Ruby/Shell/Swift/PHP/Perl/CoffeeScript；无 JSON/XML/SQL） |
| **halilozercan/compose-richtext** | Apache-2.0 | 停滞（★989，最后提交 2026-06；README 自述 "very experimental, roadmap is unclear"） | ✗ | 有模块但实验性 | 有模块但实验性 | 中 | 多模块 | 不建议主用；可当实现参考 |
| **jeziellago/compose-markdown** (0.3.7) | Apache-2.0 | 缓慢（★880，最后提交 2026-10；JitPack 最后稳定 0.3.x） | ✗（content 变更整体重渲染 TextView） | 依赖底层 Markwon | 依赖底层 | 弱（API 是 Markwon 子集） | 包装 Markwon → `AndroidView` 互操作 | 不建议（View 互操作浪费 Compose 能力，流式最差） |
| **noties/Markwon** (4.6.2) | Apache-2.0 | **确认停更**（★3.4k，master 最后提交 2021-03，0 commits/月；全家族构件 2021-02 后无新版） | ✗ | 插件（Prism4j） | 插件（jlatexmath-android） | 强（Span 级插件体系） | View 体系 Spannable | 不建议新项目引入；其插件生态清单是需求清单的好参考 |
| **commonmark/commonmark-java** | BSD-2-Clause | 活跃 | 解析器 | ✗ | ✗ | 强（AST+扩展点） | 零依赖 | 解析器备选（JVM 心智；与 mikepenz 二选一，KMP 一致性选 org.jetbrains:markdown） |
| **itsaky/android-tree-sitter** | Apache-2.0（README 佐证，Maven Central `com.itsaky.androidide.treesitter`） | 活跃（AndroidIDE 在用） | n/a | ★★★ 真解析树（增量、容错） | ✗ | 每语言一个 grammar 构件 + JNI | 各语言 so/natives，APK 增量大 | **不建议**为聊天高亮引入（收益低成本高）；仅当未来做代码编辑器 |
| **Prism4j** (`io.noties:prism4j` 2.0.0 / `app.nekogram.prism4j` 2.1.x) | Apache-2.0 | 停更（2019-06；nekogram fork 2023-01） | ✗ | 词法级（Prism 移植） | ✗ | 中 | 小 | 不建议（被 Highlights 全面替代） |
| **ru.noties:jlatexmath-android** (0.2.0) | Apache-2.0/GPL?（上游 JLaTeXMath 为 GPL-2+Classpath 例外，需核） | 停更（2020-04） | ✗ | n/a | ★★ 位图渲染，行内不可换行 | 中 | 上游 GPL 传染性需法务核 | 备选（唯一不依赖工具链升级的数学方案） |
| **"Marko"** | — | — | — | — | — | — | — | **决定性未定位**：GitHub 仓库搜索 `marko markdown compose` total=0（API 一手）；Maven Central 无 `a:marko`/`a:marko-android`。疑似误记（Markwon？markor？）。若有线索请补链接，本次不评估 |
| **"Android-Markdown-Renderer"** | — | — | — | — | — | — | — | GitHub 搜索该关键词 29 条：最强匹配即 **mikepenz/multiplatform-markdown-renderer**（★1169）；其余如 Yazan98/Markdown-Compose（★11）、valentineRutto/StreamMarkdownComposeLibrary（★6）、Merpyzf/ComposeStreamingMarkdown（★0）、JackCaow/android-smooth-markdown（★0）均为实验性小项目；另有老牌 Uncodin/bypass（★1525，已停更的 View 体系渲染器）。**无名为 "Android-Markdown-Renderer" 的显著项目**，不阻塞结论 |
| **"compose-eval 系"** | — | — | — | — | — | — | — | **未定位到**名为 compose-eval 的渲染库；按「Compose 生态系」解读，已由 compose-richtext / compose-markdown / mikepenz 覆盖 |

### 2.2 关键差异补充（源码/文档佐证）

**mikepenz 流式机制**（README, Streaming 节）：`rememberStreamingMarkdownState()` append-only，每次 `append` 只重解析文档不稳定尾部；`StreamingMarkdownState.snapshot` 是 `StateFlow<Snapshot>`，含 `stableAst` 与 `unstableAstTail`——**这个稳定/不稳定二分正是本项目语义层流式装配需要的形状**，即使不引库，也按此设计自研装配器。

**bettertext 流式机制**（AGENTS.md, Architecture of `:markdown`）：`MarkdownStreamParser` 把顶层块切 chunk（不跨未闭合 HTML 元素），下次调用只从「变更点前两个 chunk」起重解析；测试保证任意前缀解析结果与全量解析一致；`StreamingEnd.kt` 从解析树出发闭合/隐藏未完成语法（`**bold`、`$\frac{`、`[text](https://exa`、缺分隔行的表头），代码块内容不受影响。**这是公开可见的最完整流式 Markdown 处理实现，可直接作为装配器行为规范抄写**（其 `:markdown` 自 RikkaHub `ui/markdown` 移植而来，解析链路是 markdown→HTML(JetBrains fork)→Jsoup DOM→`MarkdownNode` 树，过 HTML 让手写 HTML 与 Markdown 互相嵌套）。

**bettertext 文本层**（AGENTS.md）：自研 StaticLayout 布局 + 自选区容器，因为 Compose 两个未解 issue（lineHeight 统一导致行内高内容重叠 issuetracker 427657659；SelectionRegistrar 内部 API issuetracker 233102278）。若采用 mikepenz 路线，这两个 issue 同样是「行内公式/行内组件」的天花板——**语义层设计时要为行内块预留独立行降级**。

**mikepenz 依赖栈**（gradle/libs.versions.toml, main 分支）：`org.jetbrains:markdown:0.7.18`、`dev.snipme:highlights:1.2.0`、coil3 3.6.3 / coil2 2.7.0。均为小依赖，无传递巨物。**工具链兼容性（一手证据）**：`v0.27.0` tag 的 toml 声明 `kotlin = "2.0.21"`、`agp = "8.7.2"`——与本项目 Kotlin 2.0.20 兼容（2.0.20 可读 ≤2.1 元数据）；main 分支 toml 已无 kotlin 声明、依赖 compose-ui 1.13.1（2026 工具链），最新版引入前必须先 `gradle dependencies` 实测元数据兼容性，失败则锁 0.27.x-0.30.x 区间。

---

## 3. 统一渲染架构设计

### 3.1 三层总览

```
┌─ 原始数据层 (data + domain) ─────────────────────────────┐
│ RawResponse 存档（API 原始 JSON/SSE 事件，独立表或文件）        │
│ StreamEvent 回放序列（text delta / tool_call delta / done）  │
│ message_versions.metadataJson = 结构化引用（不含大 payload）   │
└──────────────┬───────────────────────────────────────┘
               │ StreamingContentAssembler / ContentAssembler（回放同一条路径）
┌──────────────▼───────────────────────────────────────┐
│ 语义层 (core.content，纯 Kotlin，可 JVM 单测)               │
│ List<MessagePart> → TextPart(TextBlock 列表) / ToolCallPart │
│   / AttachmentPart / ReasoningPart                         │
│ TextBlock = sealed ContentBlock；未知 → Unknown(raw) 降级    │
└──────────────┬───────────────────────────────────────┘
               │ State<List<RenderItem>>（key = block id + 内容哈希）
┌──────────────▼───────────────────────────────────────┐
│ 表现层 (ui.components.content)                             │
│ MessageContent(parts) 按类型分发 composable；                │
│ 主题 token（markdownColor/CodeStyle/TableStyle）CompositionLocal │
└──────────────────────────────────────────────────────┘
```

要点：
- **原始数据层永远可回放**：语义层崩溃/升级后，历史消息仍能从原文+事件重新装配。`metadataJson` 只放引用与小结构（工具调用参数摘要、附件 id），大 payload（原图、原始响应）放独立存储。
- **语义层是唯一契约**：表现层禁止再碰字符串；解析器换库（mikepenz 的 AST ↔ 自研 ↔ bettertext）只改 `MarkdownToBlocks` 映射器。
- **流式与静态共用同一条装配路径**：`append(delta)` 与「整段文本一次性装配」只是调用方式不同，消除流式/历史渲染两套逻辑的偏差（bettertext 的前缀一致性测试思想：任意前缀装配结果 == 全量解析）。

### 3.2 语义层 Kotlin 数据结构草案

```kotlin
// ===== ai.roleplay.core.content/ContentModel.kt（纯 Kotlin，无 Compose/Android 依赖）=====

/** 消息部件：一段消息 = 部件序列（文本 + 工具调用 + 附件 + 推理交错）。 */
sealed interface MessagePart {
    data class Text(val blocks: List<ContentBlock>) : MessagePart
    data class Reasoning(val text: String, val streaming: Boolean = false) : MessagePart
    data class ToolCall(
        val callId: String,
        val name: String,
        /** 原始参数 JSON 串；表现层负责格式化预览，不在此解析。 */
        val argsJson: String,
        val resultSummary: String? = null,
        val resultJson: String? = null,
        val status: ToolStatus = ToolStatus.RUNNING,
        val startedAtMs: Long = 0, val endedAtMs: Long? = null,
        val errorText: String? = null,
    ) : MessagePart
    data class Attachment(val ref: AttachmentRef) : MessagePart
    /** 未知部件：老版本数据 / 未来新增类型 / 损坏数据。 */
    data class Unknown(val rawKind: String, val rawJson: String) : MessagePart
}

enum class ToolStatus { RUNNING, SUCCESS, ERROR, CANCELLED }

sealed interface ContentBlock {
    data class Paragraph(val spans: List<Inline>) : ContentBlock
    data class Heading(val level: Int, val spans: List<Inline>) : ContentBlock
    data class Quote(val blocks: List<ContentBlock>) : ContentBlock          // 支持嵌套
    data class ListBlock(
        val ordered: Boolean, val start: Int = 1,
        val items: List<ListItem>,
    ) : ContentBlock
    data class ListItem(
        val checked: Boolean? = null,        // GFM 任务列表；null=普通项
        val blocks: List<ContentBlock>,      // 支持项内多块（代码块/嵌套列表）
    ) : ContentBlock
    data class CodeBlock(
        val language: String?,
        val code: String,
        /** 高亮由表现层惰性计算，语义层不持有（避免解析缓存绑死高亮库）。 */
        val streaming: Boolean = false,      // 流式中未闭合围栏
    ) : ContentBlock
    data class Table(
        val header: List<TableCell>,
        val rows: List<List<TableCell>>,
        val align: List<TableAlign> = emptyList(),
    ) : ContentBlock
    data class Math(val latex: String, val display: Boolean) : ContentBlock  // $..$ / $$..$$ / \(..\) / \[..\]
    data class Image(val source: String, val alt: String) : ContentBlock     // http/data/file
    data class CodeFenceAliasPlaceholder // 占位提醒：结构化数据单独建模，不塞 CodeBlock
    data class Structured(                                  // JSON/XML/YAML 折叠树
        val kind: StructKind, val root: StructNode, val raw: String,
    ) : ContentBlock
    data class Mermaid(val source: String, val state: MermaidState = MermaidState.FALLBACK) : ContentBlock
    data class Footnotes(val defs: List<FootnoteDef>, val body: List<ContentBlock>) : ContentBlock // P2
    data object HorizontalRule : ContentBlock
    data class Details(val summary: String?, val blocks: List<ContentBlock>) : ContentBlock
    /** 未知块降级：原文原样展示 + 可展开诊断。 */
    data class Unknown(val raw: String, val hint: String? = null) : ContentBlock
}

sealed interface Inline {
    data class Text(val text: String) : Inline
    data class Emphasis(val strong: Boolean, val children: List<Inline>) : Inline
    data class Strike(val children: List<Inline>) : Inline
    data class Highlight(val children: List<Inline>) : Inline              // ==..==
    data class Code(val text: String) : Inline
    data class Link(val url: String, val title: String?, val children: List<Inline>) : Inline
    data class Math(val latex: String) : Inline
    data class Image(val source: String, val alt: String) : Inline         // 行内图（降级为独立块也允许）
    data class FootnoteRef(val id: String) : Inline
    data class Autolink(val url: String) : Inline
}

enum class TableAlign { LEFT, CENTER, RIGHT }
enum class StructKind { JSON, XML, YAML }

data class TableCell(val spans: List<Inline>)
data class FootnoteDef(val id: String, val blocks: List<ContentBlock>)
```

```kotlin
// ===== ai.roleplay.core.stream/StreamingContentAssembler.kt（行为规范）=====
class StreamingContentAssembler(
    private val parser: MarkdownToBlocks,   // 解析器适配点：org.jetbrains:markdown / mikepenz AST / 现有 Md.parse
) {
    private val stable = mutableListOf<ContentBlock>()
    private var tail = StringBuilder()      // 不稳定尾原文
    private var openFence: String? = null   // 跨 append 记录未闭合围栏

    /** 每 chunk 调用；返回新的 (稳定块, 尾块)。调用方拿 State 驱动重组。 */
    fun append(delta: String): StreamSnapshot {
        tail.append(delta)
        // 规则 1：存在未闭合围栏 → 围栏整体留在尾区，稳定区不动（zero 成本）
        // 规则 2：找最后一个「块边界 + N 块保留带」：bettertext 经验 = 保留最后 2 个 chunk
        //   涉及的块不晋升；普通段落以空行边界晋升，晋升块幂等（前缀一致性）
        // 规则 3：尾区重解析每帧最多 1 次（conflate），token 级 delta 只拼串
        TODO()
    }
    fun finalizeAll(): List<ContentBlock>   // 结束时闭合/隐藏未完成语法（StreamingEnd 行为）
    val snapshot: StateFlow<StreamSnapshot> // stableBlocks + tailBlocks，供 UI observe
}
```

### 3.3 表现层设计

- 入口 `MessageContent(parts: List<MessagePart>, modifier)`：按 `MessagePart` 类型分发；`Text` 部件在气泡内 `Column`（沿用现状），每个 `ContentBlock` 一个 `key(blockId)` 的 composable。
- **重组控制**：`stable` 区块以「块 id + 内容哈希」为 remember 键，流式期间完全跳过重组；只有尾区（≤3 块）每帧更新。列表项内部再以行内 span 结果缓存（`remember(text, style)`）。
- 主题 token 走 `CompositionLocal`（`LocalMarkdownColors`/`LocalCodeStyle`），对齐现有 `RColors/RSpacing`（`ui/theme/DesignTokens.kt`）。
- 链接点击、选择、复制：沿用/迁移现有 `LinkableText`、`SelectionContainer` 方案；mikepenz 也有内建实现，二选一。
- 长文档：块列表先走普通 `Column`（气泡内嵌套滚动反模式），超阈值（如 >64 块）时提示展开为整屏阅读页（后置需求，不在本期）。

### 3.4 包结构建议（尊重现有目录，渐进迁移）

```
ai.roleplay.core.content/          # 新：语义模型（纯 Kotlin）
    ContentModel.kt
    StructTree.kt                  # JSON/XML/YAML 轻量树
ai.roleplay.core.stream/           # 新：流式装配器（纯 Kotlin，可单测）
    StreamingContentAssembler.kt
ai.roleplay.domain.render/         # 新：装配门面 + 解析器适配
    MarkdownToBlocks.kt            # org.jetbrains:markdown AST → ContentBlock（或封装 mikepenz）
    ContentAssembler.kt            # 原文/回放 → List<MessagePart>
ai.roleplay.ui.components.markdown/  # 现目录：保留入口 MarkdownText() 兼容，内部逐步薄化为
    MarkdownText.kt                  #   MessageContent(parts) 的文本部件委托
    blocks/                          #   按 block 类型拆分的 composable
ai.roleplay.ui.components.content/   # 新：跨类型部件
    ToolCallCard.kt  FileCard.kt  StructuredTree.kt  MermaidFallback.kt
```

- `message_versions.contentType` 扩展值约定：`text`（默认，按 Markdown 处理）→ 后续可加 `parted`（`metadataJson` 里含 `parts:[...]` 结构化布局），**过渡期由 ContentAssembler 从纯文本 + metadataJson 合成 `List<MessagePart>`**，DB schema 零变更（不变量「内容单一来源」不破坏，语义层只是 content 的确定性视图）。

---

## 4. 内容类型覆盖目录

| 类型 | 现状 | 实现路线 | 依赖 | 工作量 | 优先级 |
|---|---|---|---|---|---|
| Markdown/GFM 核心 | 自研行级解析（缺嵌套/HTML/任务/脚注/转义） | 方案 A：引 mikepenz（`-android`+`-m3`），样式经 `markdownColor()/markdownTypography()` 对齐 RColors；方案 B：自研渲染层 + `org.jetbrains:markdown` 解析（映射器 ~300 行）。先核库 Kotlin 版本决定 A/B | org.jetbrains:markdown（两者共用） | A: 1-2d 集成 + 2d 样式回归；B: 4-6d | P0 |
| 代码块高亮 | 无（等宽纯色） | 首选 `dev.snipme:highlights`（纯 Kotlin，17 语言，增量缓存；核 Kotlin 版本，必要时锁 1.0.x）；备选轻量关键字着色（正则 tokenizer，1 语言组 0.5d，覆盖差）；tree-sitter 不采纳 | dev.snipme:highlights | 2-3d（含主题映射 Atom One Dark/Light ↔ RColors） | P0 |
| 表格（对齐/斑马纹/CSV 复制） | 基础表格（无对齐/斑马纹） | `Table` 语义块已含 `align`；表头列对齐 `Alignment` 映射、奇偶行 `surfaceVariant` 0.4 alpha、头部栏加 CSV 复制按钮（`rows.joinToString(",")` 转义） | 无 | 1.5d | P1 |
| LaTeX | 无 | 短期：`Math` 块降级渲染（灰底等宽原文 + 「公式」徽标，点击可复制）；中期（工具链升级后）：bettertext `:latex`（KaTeX 移植，行内换行、Canvas 渲染、KaTeX 字体 OFL 打包）；备选 jlatexmath-android 0.2.0（停更+GPL 上游需核+行内不可换行） | 中期 bettertext | 降级 0.5d；jlatexmath 2-3d；bettertext 1-2d（前置工具链 2-5d） | P2 |
| JSON/XML/YAML 折叠 | 无 | `Structured` 块：检测围栏语言 json/xml/yaml → 轻量树解析（JSON 用 kotlinx.serialization 流式或手写递归下降 ~150 行；XML 用 XmlPullParser；YAML 仅键值缩进近似）；折叠树 composable（缩进线+展开箭头+复制节点路径）；解析失败降级 `Unknown`/代码块 | 无 | 2-3d | P1 |
| 任务列表 | 无 | GFM `- [ ]`/`- [x]`：`ListItem.checked`；渲染 `Checkbox(disabled)` 或语义图标；AI 输出中不回写（只读展示） | 无 | 0.5-1d | P1 |
| 脚注 | 无（解析器不支持） | `org.jetbrains:markdown` 无脚注扩展 → 自研预处理：收集 `[^id]` 定义/引用，`Footnotes` 块尾部渲染 + 引用角标点击滚动；P2 低频 | 无 | 2d | P2 |
| Mermaid | 无 | **结论：移动端原生渲染不可行**（无 Kotlin 渲染器；mermaid.js 需 DOM/SVG 完整环境；无成熟 WebView-free 方案）。降级：`Mermaid(state=FALLBACK)` 渲染为「流程图代码块」+语言徽标；可选后期：按需懒加载 WebView（本地 assets mermaid.min.js ~2.8MB，首图延迟注入，超时 3s 降级原文） | 无（WebView 可选） | 降级 0.5d；WebView 方案 2-3d | P2 |
| 图片（懒加载/缩放/Coil） | 手写 HttpURLConnection+降采样 | 引 Coil 2.7.0（Kotlin 1.9 构建零风险；Coil3 3.7.0 需核元数据）：内存+磁盘缓存、请求取消、data:/file:/http 统一；保留降采样策略参数（目标 1020×2048）；缩放：块级点击进查看页（fullscreen + 双指缩放 `transformable`），气泡内不做捏合；base64 MIME 换行容错保留 | coil-compose 2.7.0 | 1-2d | P0 |
| 文件卡片 | 无 | `AttachmentPart` → 卡片 composable（类型图标+文件名+大小+来源标签+操作行：打开/复制路径/保存到下载）；依赖附件引用结构（进 R3 数据层工作） | 无 | 1-2d | P1 |
| 工具调用状态卡 | 无 | `ToolCallPart` → 状态机卡：RUNNING=spinner+函数名+参数摘要折叠；SUCCESS=绿点+耗时+结果摘要（JSON 树复用）；ERROR=红条+错误文本；CANCELLED=灰条；长按复制原始 args/result | 无 | 2-3d | P1 |

---

## 5. 流式渲染策略（专项）

### 5.1 不完整语法处理（按优先级）

| 场景 | 策略 | 依据 |
|---|---|---|
| 未闭合围栏代码块 | 围栏行起整体留在尾区，稳定区冻结；UI 尾部显示代码块（现有行为保留）+「生成中」态；结束仍未闭合→闭合渲染 | 现有 `MarkdownText.kt:105-111` 容错 + bettertext StreamingEnd 思想 |
| 未闭合 `**`/`*`/`~~`/`==`/`` ` `` | 尾区行内解析按「未闭合→按字面输出」处理（不闪烁原文又不错误加粗）；结束仍开放→保持字面 | bettertext StreamingEnd（闭合或隐藏）|
| 半截表格（只有表头/无分隔行） | 表头行先按普通段落展示，分隔行到达后升级为表格（避免半截表格渲染闪烁）；已有分隔行+部分数据行→正常渲染已到达行 | bettertext：表头无分隔行在流式期隐藏 |
| 未闭合链接 `[text](url` | 链接不生效，按字面显示；url 完整后立即生效 | bettertext StreamingEnd |
| 行内/块级公式 `$\frac{` | 公式体未闭合→灰底原文显示；闭合后渲染（若已接 LaTeX 渲染器） | bettertext StreamingEnd |
| 未闭合引用/列表 | 保持已到达行渲染，新行并入 | 前缀一致性 |

### 5.2 增量解析

- **稳定/不稳定二分**（两条路线都验证过的形状）：
  - mikepenz：`stableAst` + `unstableAstTail`，append-only，每次只重解析尾部；
  - bettertext：顶层块切 chunk，重解析起点 = 变更点前 2 个 chunk，且有「任意前缀解析 == 全量解析」的等价性测试。
- 本项目装配器规范：`append(delta)` → ① 尾区拼串；② 从尾区找块边界，冻结线以前晋升稳定区（幂等）；③ 尾区（含冻结带 ≤2 块）整体重解析；④ 未闭合围栏/表格/公式期间冻结线不动（零成本）。`finalizeAll()` 做最终闭合与一次全量校验。
- **每 token 重组范围控制**：token 只拼串不触发解析（`conflate`/帧级合并，~16ms 一帧）；解析只在帧节拍上跑；稳定区 `remember(block, hash)` 跳过重组；预计长回复（10k+ tokens）从 O(n²) 降到 O(n)。

### 5.3 推理内容（reasoning）

`onChunk(content, reasoning)` 双通道不变；`ReasoningPart` 折叠卡（现有 `ReasoningBlock` 行为保留）流式期间显示尾部若干行，与正文部件互不干扰。

---

## 6. 现有 MarkdownText.kt 保留价值与替换清单

### 6.1 保留（迁移到新架构）

| 资产 | 位置 | 去向 |
|---|---|---|
| 未闭合围栏容错（流式吃到结尾） | `Md.parse` L105-111 | 装配器规则 5.1-1（升级为冻结带机制） |
| 表格 `drawWithContent` 行线（修复 HorizontalDivider 在横向滚动塌缩 0 宽） | `TableBlock` L406-419 | `blocks/TableBlock` 原样迁移 |
| 图片降采样 `decodeSampled`（1020×2048 目标）与 base64 MIME 容错、失败文案不泄 base64 | L445-527 | Coil 接管加载后，MIME 容错与文案逻辑保留进 `blocks/ImageBlock` |
| 空代码块不渲染、复制反馈 1500ms 重置 | `CodeBlock` L346-349 | `blocks/CodeBlock` 迁移 |
| `LinkableText`（pointerInput+offset 命中+ACTION_VIEW）与 SelectionContainer 分块包裹 | L322-340 | 表现层文本基元（或被所选库内建实现替代，评估后二选一） |
| 浅色/深色 token 分支（luminance 判断链接色） | L239 | 主题 token 层（`LocalMarkdownColors`） |

### 6.2 替换

| 现状 | 问题 | 替换 |
|---|---|---|
| `Md.parse` 行级解析器 | 正确性缺陷（嵌套/HTML/任务/转义/脚注） | `org.jetbrains:markdown` AST → `ContentBlock` 映射器（`MarkdownToBlocks`） |
| `Md.inline` 手写扫描器 | 无优先级/转义，跨行不支持 | 解析器内联节点映射为 `Inline`（保留 `Md.inline` 为解析器不可用时的降级路径） |
| `Md.Block(kind:String)` | 弱类型、语义丢失 | `sealed ContentBlock` |
| `remember(content) { Md.parse(content) }` | 每 token 全量重解析 | `StreamingContentAssembler` 稳定/尾区二分 |
| `ImageBlock` 手写 HTTP | 无缓存/取消/连接池 | Coil |
| 每块固定 `Spacer(4.dp)` | 间距无语义 | 主题 token 间距（heading 前后差异化） |
| `MarkdownText()` 直接吃 `msg.content` 字符串 | 无消息部件概念 | `MessageContent(parts)`；`MarkdownText()` 保留为兼容入口（内部委托） |

---

## 7. 实施路线

- **R1 架构落地（3-4 人日）**：`core.content` 模型 + `MarkdownToBlocks`（org.jetbrains:markdown）+ `StreamingContentAssembler`（含前缀一致性 JVM 单测）+ `MarkdownText()` 薄化为委托。验收：现有全部消息渲染不回归（对照测试集：嵌套列表/表格/代码/引用用例），长回复流式 CPU 下降可测。
- **R2 高频内容（3-5 人日）**：Coil 图片、Highlights 代码高亮、表格增强（对齐/斑马纹/CSV）、任务列表。
- **R3 消息结构层（3-4 人日）**：metadataJson 约定 v1（工具调用/附件引用）、`ToolCallCard`/`FileCard`、ContentAssembler 回放路径。
- **R4 重内容与升级（2-6 人日，视工具链）**：LaTeX（降级→bettertext latex，前置 Kotlin/Compose/compileSdk 升级与 qemu aapt2 方案验证）、JSON/XML/YAML 折叠、Mermaid 降级、脚注。
- **工具链升级前置研究**（阻塞 bettertext 引入与 Compose 升级）：aarch64 aapt2 对 android-35 资源表支持情况、qemu x86_64 aapt2 可用性（build.gradle.kts 注释已给方向）。

---

## 8. 证据清单与证据等级

| # | 证据 | 等级 |
|---|---|---|
| E1 | bettertext README/AGENTS.md/build 文件（raw.githubusercontent.com，main 分支：README.md、AGENTS.md、settings.gradle.kts、libs.versions.toml、各模块 build.gradle.kts、LICENSE=MIT） | 高（一手） |
| E2 | bettertext JitPack 构建列表 v0.1.0→0.1.7 全 ok（jitpack.io/api/builds/com.github.re-ovo/bettertext） | 高 |
| E3 | mikepenz multiplatform-markdown-renderer README（main）：0.43.0、Apache-2.0、Streaming/`-code`/coil 章节；gradle/libs.versions.toml（main）：markdown 0.7.18、highlights 1.2.0、coil 3.6.3/2.7.0；**v0.27.0 tag toml：kotlin 2.0.21 + agp 8.7.2**（兼容性一手证据） | 高（一手） |
| E4 | Highlights README（master）：1.2.0、17 语言清单、增量缓存特性；JetBrains/markdown README（master）：org.jetbrains:markdown、GFMFlavourDescriptor、KMP | 高（一手） |
| E5 | Maven Central 查询：io.noties.markwon 4.6.2 全家族 2021-02；io.noties:prism4j 2.0.0 2019-06（nekogram fork 2.1.1 2023-01）；ru.noties:jlatexmath-android 0.2.0 2020-04；org.jetbrains:markdown 0.7.3 2024-05（索引滞后，toml 显示 0.7.18）；com.mikepenz 索引显示 0.27.0-rc02 2024-10（滞后，README 为 0.43.0） | 高（一手） |
| E6 | compose-richtext README：自述 experimental/roadmap 不明；compose-markdown README：TextView 包装、JitPack 0.3.x | 高（一手） |
| E7 | **06:32 限流窗口恢复后已补查**（api.github.com 一手）：bettertext ★6/pushed 2026-11-23/MIT/未归档；mikepenz ★1169/pushed 2026-12-26/Apache-2.0；Highlights ★197/pushed 2026-11-03；JetBrains markdown ★976/pushed 2026-12-23（其余仓库该窗口二次限流未返回，由 E7b 覆盖）。**搜索证据**：`marko markdown compose` total=0；`android-markdown-renderer` 最强匹配即 mikepenz，余为 ★0-11 实验项目 | 高（一手） |
| E7b | shields.io 代理徽章（其服务器查 GitHub API，SVG 内嵌文本）：mikepenz 69 commits/月；Markwon ★3.4k/master 最后提交 2021-03/0 commits/月；compose-richtext ★989/2026-06；compose-markdown ★880/2026-10 | 中-高（第三方代理转发的一手数据） |
| E8 | Mermaid/Shiki-wasm 移动端可行性、Kotlin 元数据兼容规则（编译器读 ≤+1 次版本号元数据）、Compose lineHeight/SelectionRegistrar 两 issue 影响 | 知识推断（工程常识，未逐条实测） |
| E9 | 本项目文件：MarkdownText.kt 全文、ModelProvider.kt、MessageEntities.kt、ChatScreen.kt L1180-1215、app/build.gradle.kts | 高（一手） |
