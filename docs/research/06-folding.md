# 层级内容导航与折叠系统设计（06，主代理自研——r-fold2 上下文溢出未完成，本报告为实施依据）

> 2026-12-27。依据：05-rendering 三层架构 + 01-audit 现状 + 总任务书第十部分。
> 前提：T-RENDER 一期已接入 mikepenz 渲染器（AST 节点级组件注册），折叠系统建在其语义层之上。

## 1. 数据结构

### 1.1 节点模型（语义层）
```kotlin
/** 层级内容节点：从 Markdown AST / 结构化文本生成的树。 */
data class ContentNode(
    val id: String,              // 稳定 ID：msgVersionId + 结构路径（见 1.2）
    val kind: NodeKind,          // SECTION/LIST/CODE/JSON/TABLE/QUOTE/TOOLSTEP/GROUP/TEXT
    val title: String,           // 摘要标题（章节标题/「代码块 kotlin」/「JSON 12 字段」）
    val rawText: String,         // 该节点覆盖的原始文本（含后代，复制语义的基础）
    val childRange: IntRange,    // 在父文本中的 [start,end) 偏移（子树复制用）
    val lineCount: Int,
    val itemCount: Int,          // 列表项/字段数/表格行数
    val children: List<ContentNode>,
    val collapsedByDefault: Boolean,
)
enum class NodeKind { SECTION, LIST, CODE, JSON, XML, YAML, TABLE, QUOTE, TOOLSTEP, GROUP, TEXT }
```

### 1.2 稳定 ID（铁律：不用数组下标）
`id = "$versionId/${path.joinToString("/")}"`，path 为语义段：
- 章节：`h2:归墟城` （标题文本 hash 前 8 位，重名加序号）
- 列表：`ul[0]`（同级同类型内序号——同版本内稳定即可）
- 代码/JSON：`code[0]:kotlin`
版本变更（编辑/重生成）→ versionId 变 → 状态自然隔离，不串扰。

### 1.3 生成来源
- Markdown：mikepenz AST → 遍历顶层块（Heading 以下为 SECTION，FENCE 为 CODE，TABLE 为 TABLE…），嵌套列表递归。
- JSON/XML/YAML：识别围栏语言或 `{`/`[` 开头段落 → 自研轻量解析器按括号深度切节点（字段=子节点）。
- 多角色发言组/工具步骤：metadataJson 驱动（GROUP/TOOLSTEP 节点包裹对应消息区间）。

## 2. 折叠状态管理
```kotlin
class FoldingStateStore {
    // key = node.id；值 = 用户显式操作（null=跟随 collapsedByDefault）
    private val overrides = mutableStateMapOf<String, Boolean?>()
    fun isExpanded(node: ContentNode): Boolean = overrides[node.id] ?: !node.collapsedByDefault
    fun toggle(node: ContentNode) { overrides[node.id] = !(overrides[node.id] ?: !node.collactedByDefault) }
    fun expandAncestors(path: List<String>) { /* 搜索命中用 */ }
}
```
- **内存态为主**（ViewModel 级，随会话存活）；持久化（DataStore per messageId）列二期。
- 外层折叠**不销毁**内层状态：折叠只控制渲染可见性，子树 state 保留在 store；展开即恢复。
- 重组控制：每个 FoldingNode 只订阅自己的 expanded 布尔（derivedStateOf），不炸全消息。

## 3. 复制语义（三级，从 rawText 直取，与可见性无关）
```kotlin
object NodeCopy {
    fun copyCurrent(n: ContentNode) = n.rawText                       // 当前层原始内容
    fun copySubtree(n: ContentNode) = n.rawText                        // rawText 已含后代 → 同一实现
    fun copyMessage(msg: ChatUiMessage) = msg.content                  // 整条
}
```
入口：节点标题行 ⋯ 菜单（复制本层/复制子树/折叠/展开）；消息级在动作行。

## 4. 搜索定位
- 解析时建倒排索引：`Map<token, List<nodeId>>`（节点 rawText 分词，中文按 2-gram）。
- 搜索 UI（消息内查找条）：输入 → 命中列表（节点标题+片段）→ 点击 → `expandAncestors(path)` + 滚动到节点（LaunchedEffect + scrollToNode）。
- 命中隐藏内容：索引覆盖全部 rawText，与折叠态无关。

## 5. 自动折叠判定（绝不强折短消息）
| 内容 | 规则 |
|---|---|
| 代码块 | 行数 > 40 自动折叠（显示前 12 行+「展开全部 N 行」） |
| JSON/XML/YAML | 字段数 > 20 或行数 > 40 |
| 章节 SECTION | 后代行数 > 60 且非消息唯一块 |
| 表格 | 行数 > 15 |
| 列表 | 项数 > 20 |
| 其余 | 永不自动折叠；短消息（总行数 ≤ 30）整条禁用折叠 UI |

## 6. Compose 实现
```
FoldingRoot(nodes, store)            // 消息内容区
 └─ FoldingNode(node, depth)         // 递归；title 行（▸/▾ + 标题 + 行数/项数徽标 + ⋯菜单）
     ├─ 折叠态：仅标题行（+摘要行：首行内容 80 字灰字）
     └─ 展开态：children 递归 / 原文渲染（CODE/JSON 走高亮渲染器）
```
- 与 LazyColumn：消息级虚拟化不变；节点级**延迟解析**——折叠的 CODE/JSON 子树不构建高亮 AnnotatedString（展开才解析，remember 缓存）。
- 展开全部/折叠全部：store 批量 override 当前版本全部节点。
- 滚动位置：折叠/展开前后记录 firstVisibleNodeOffset，恢复（snapshotFlow）。

## 7. 性能
- 解析在 Dispatchers.Default（produceState），UI 线程零解析。
- 大子树（万行 JSON）：节点化后每个折叠节点只渲染标题行；展开的 JSON 按字段分节点虚拟渲染（>200 字段分页「加载更多字段」）。
- 子树缓存：解析结果 remember(versionId)；折叠不释放（state 保留），但高亮/排版产物在折叠时丢弃（重组便宜）。
- 错误隔离：单节点解析失败 → 渲染 UnknownNode（原文+错误徽标），不崩整条消息。

## 8. 验收测试（单测可测）
1. 节点树构建：混合 Markdown（章节+嵌套列表+代码+表格）→ 断言节点数/类型/ID 稳定性（同输入两次解析 ID 一致）。
2. 复制语义：三级复制输出与 rawText 一致，折叠态不影响。
3. 状态隔离：versionId 变更 → overrides 不生效于新树；同树 toggle 往返一致。
4. 搜索：中文 2-gram 索引命中折叠节点 → expandAncestors 后全路径 expanded=true。
5. 自动折叠规则表逐条断言（40 行代码折叠/39 行不折叠等边界）。

## 9. 实施切分
- F1（本期）：节点模型+解析器（Markdown→树）+FoldingNode 渲染+三级复制+自动折叠规则——替换 RichMarkdown 的顶层渲染路径（保留库渲染为非折叠块内部实现）。
- F2：搜索定位条+索引。
- F3：JSON/XML 结构化节点+大子树虚拟化。
- F4：状态持久化+GROUP/TOOLSTEP 语义节点（依赖工具生态）。