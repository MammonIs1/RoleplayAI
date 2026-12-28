# A3 · 规范盘点：PART 7–13 逐组件对账（图表/图片视频/交互/表达式/数据绑定/引用/特殊组件）

> v1.0 ｜ 2026-12-29 ｜ dsh-3「天鉴」（任务 tp3tmo · room/eyhgq）
> 对象：`docs/specs/01-chatgpt-native-output-v1.0.md`（1841 行）PART 7（L874）/ 8（L1082）/ 9（L1164）/ 10（L1380）/ 11（L1445）/ 12（L1509）/ 13（L1599）。
> 性质：**纯文本研究**。全程未涉及任何图片/手机操控/截图（NIM 代理 503 约束）。只新增本文档，未改任何代码。
> 架构基线（难度评估的参照系）：
> - **mikepenz 渲染**：`com.mikepenz:multiplatform-markdown-renderer-m3:0.27.0`（GFM/流式友好/AST 组件级自定义）+ 代码高亮（app/build.gradle.kts L49-51）。
> - **自研渲染管线**：FoldParser 围栏分流（```chart→Kind 'C'、```file→'D'，其余→'F'）→ FoldableMarkdown → ChartBlock / Cards / MarkdownTable；RichMarkdown 接 mikepenz。
> - **Compose 自绘图表**：ChartBlock.kt 为纯 Canvas 实现（CartesianChart 折线/柱状 + PieChart 饼/环 + 主题色板 chartPalette()），**非第三方图表库**。
> - **组件注册表**：domain/rendering/ComponentRegistry.kt 已登记 PART 4（文本）/5（布局，含 carousel/popover/pressable/reveal/form）/6（表格四件套）共 30+ 标签的 Schema 白名单；**PART 8/9/12/13 组件均未注册**。
> - **N-0 扫描层已完成**（MASTER_TASKS §C，ba76b42，362 测全绿）：JsxScanner 产出 Text/Element/ElementClose/Expression 扁平 token 流，属性三形态（静态 / `{表达式}` / 裸属性），未闭合一律降级字面量（流式安全），`<escape>` 保留组件；ComponentTreeBuilder 已有 `ContentNode.Expr` 节点但**无求值**。
> - **W2 工具体系**：四家供应商工具协议全通（299 测），工具状态行已在 ChatScreen/AgentsScreen 展示；**目前工具结果只到「状态行+文本」，无数据绑定登记表**。
> - **波次定义**（MASTER_TASKS.md L209-213）：N-2 = chart 协议对齐（行式 chartType/xKey/data→列式映射 + scatter/band/横条/compact，v2/M）；N-3 = 图片组（carousel/bento）+ 引用组件（Cite/FileNavList/Link 对齐 FileBlock/LinkPreviewCard，v2/M）；N-4 = 表达式子集（自研词法+求值，**不引 QuickJS**——native-render 报告结论）+ 交互控件状态接线（v3/M/L）。降级决策行：Carousel/Popover/Reveal 无锚定库→后置；WritingBlock/Entity 依赖工具层→v3 后。
> 难度记号：**S**（≤1 人日级）/ **M**（数人日，有现成挂点）/ **L**（新子系统或强外部依赖）。

---

## 0. 对账索引（验收用：按 PART 标题逐条可对账）

| 规范小节 | 本文档小节 | 规范小节 | 本文档小节 |
|---|---|---|---|
| 7.1 Chart 基本定义 | §1.1 | 10.1 表达式 | §4.1 |
| 7.2 折线图 | §1.2 | 10.2 条件渲染 | §4.2 |
| 7.3 柱状图 | §1.3 | 10.3 循环 | §4.3 |
| 7.4 饼图 | §1.4 | 10.4 局部函数 | §4.4 |
| 7.5 散点图 | §1.5 | 10.5 受限运行环境 | §4.5 |
| 7.6 图表可选属性 | §1.6 | 11.1 基本原则 | §5.1 |
| 7.7 图表生成决策 | §1.7 | 11.2 绑定路径 | §5.2 |
| 7.8 扩展图表的边界 | §1.8 | 11.3 商品数据 | §5.3 |
| 8.1 AsyncImage | §2.1 | 11.4 商家数据 | §5.4 |
| 8.2 AsyncImageGroup | §2.2 | 11.5 新闻数据 | §5.5 |
| 8.3 AsyncVideo | §2.3 | 11.6 重要规则 | §5.6 |
| 9.1 状态管理 | §3.1 | 12.1 Cite | §6.1 |
| 9.2 Button | §3.2 | 12.2 CodeCite | §6.2 |
| 9.3 Input | §3.3 | 12.3 FileCite | §6.3 |
| 9.4 Textarea | §3.4 | 12.4 FileNavList | §6.4 |
| 9.5 Checkbox | §3.5 | 12.5 Entity | §6.5 |
| 9.6 RadioGroup | §3.6 | 12.6 FollowUp | §6.6 |
| 9.7 Select | §3.7 | 12.7 Link | §6.7 |
| 9.8 SegmentedControl | §3.8 | 13.1 CodeBlock | §7.1 |
| 9.9 Slider | §3.9 | 13.2 WritingBlock | §7.2 |
| 9.10 DatePicker | §3.10 | | |
| 9.11 Form | §3.11 | | |
| 9.12 交互原则 | §3.12 | | |

---

## 1. PART 7：图表组件（L874-1080）→ 归属 **N-2**

### 1.0 总述

- **规范语法**：Chart 是数据驱动的原生组件，属性仅 `content` + `id`；**content 必须传 JavaScript 对象（不是 JSON 字符串）**。图表必须按真实数据生成，不得用图片或代码块代替（7.1）。
- **我方现状**：无 `<chart>` JSX 标签，走 **```chart 围栏**：FoldParser 识别 lang=chart → Kind 'C' → `parseChartSpec(raw)`（ChartBlock.kt L63）→ ChartBlock Composable。JSON 非法时**降级为代码块**（FoldParser L77 注释：渲染侧验证）。
- **核心协议差**（N-2 的存在理由）：
  - 规范 = **行式**：`{chartType, xKey, series:[{dataKey,label}], data:[{xKey 值, dataKey 值…}, …]}`——data 是对象行数组，series 用 dataKey 引用行内字段。
  - 现有 = **列式**：`{type, title, categories:[…], series:[{name, values:[…]}]}`（parseChartSpec L77-92）。
  - 对齐 = 写一个 **行式→列式映射器**：xKey→categories、按 series[].dataKey 从 data[] 各字段抽取 values、label→name。映射层纯函数，可单测锚定规范原文样例（7.2-7.5 的四段 JSON 直接当测试夹具）。
- **子组件约束**：chart 是叶子组件，无子组件。
- **数据协议**：见 §1.2-1.5 各图型；可选字段见 §1.6。
- **交互要求**：规范未要求图表交互（无 onClick/onChange）；静态渲染即可。
- **可复用现有资产**：
  - `ChartBlock.kt`：CartesianChart（折线/柱状，L153）、PieChart+PieLegend（饼/环，L233/L283）、chartPalette() 主题色板（L95）、normType() 中英别名归一（L69）、niceCeil/formatNum 轴刻度（L305/L319）。
  - FoldParser 'C' 围栏通道 + ChartFoldTest（流式/降级测试范式可直接扩展）。
  - 已支持类型：line / bar / pie / **donut**（注意：规范 7.8 说环形图不算「自动支持」，但我方已实现并注册于 normType——属超出规范基线的资产，保留即可）。
- **缺口**：scatter、band（lowerKey/upperKey 区间）、layout="vertical" 横条、valueFormat=compact、xAxisLabel/axisLabel/valueSuffix/yAxisMin/yAxisMax/xAxisScale 透传、行式协议映射。

### 1.1 7.1 Chart 基本定义

| 项 | 内容 |
|---|---|
| 语法 | `<chart content={…JS 对象…} id="…"/>`；我方等价物：```chart 围栏 + JSON |
| 属性表 | `content`（必填，JS 对象）、`id` |
| 子组件约束 | 无（叶子） |
| 数据协议 | 见 7.2-7.6；**必须真实数据**，禁止图片/代码块代替 |
| 交互要求 | 无 |
| 实现难度 | 协议映射层 **M**（=N-2 主体）；`content` 为 JS 对象一事在围栏通道里天然满足（围栏体即对象字面量） |
| 归属波次 | **N-2** |
| 可复用资产 | parseChartSpec 的容错提取（首 `{` 尾 `}` 截取）、ChartFoldTest |

### 1.2 7.2 折线图（line）

- **数据结构**：`{chartType:"line", xKey:"month", series:[{dataKey:"gpt",label:"GPT"},{dataKey:"gemini",label:"Gemini"}], data:[{month:"1月",gpt:100,gemini:80},…]}`。
- **使用条件**（模型侧规则，渲染器只需正确渲染）：时间趋势/多模型比较/指标变化/连续数值变化。
- **实现难度**：映射后复用现有 CartesianChart(isLine=true)，**S**（映射器建成后）。
- **归属**：N-2。**可复用**：CartesianChart 折线分支已存在且经测试间样本验证。

### 1.3 7.3 柱状图（bar）

- **数据结构**：`{chartType:"bar", xKey:"model", series:[{dataKey:"usage",label:"Token 消耗"}], data:[{model:"GPT",usage:1200},…]}`。
- **扩展**：`layout="vertical"` → 纵向布局 = **横向条形图**（条形横躺）。
- **使用条件**：排名/分类比较/多指标对比/统计结果。
- **实现难度**：映射 **S**；横条（layout=vertical）需 CartesianChart 增加转置绘制分支或双轴交换，**M**（N-2 明确列入「横条」）。
- **归属**：N-2。**可复用**：CartesianChart 柱状分支。

### 1.4 7.4 饼图（pie）

- **数据结构**：`{chartType:"pie", nameKey:"provider", valueKey:"usage", series:[{dataKey:"usage"}], data:[{provider:"NVIDIA",usage:40},…]}`。注意饼图用 **nameKey/valueKey** 而非 xKey。
- **使用条件**：分类占比/市场份额/服务商分布/资源分配。
- **实现难度**：映射 **S**。
- **归属**：N-2。**可复用**：PieChart + PieLegend（含 donut 变体）。

### 1.5 7.5 散点图（scatter）

- **数据结构**：`{chartType:"scatter", xKey:"latency", series:[{dataKey:"quality",label:"性能"}], data:[{latency:100,quality:95},…]}`。
- **使用条件**：两个连续变量的关系/分布/相关性探索。
- **实现难度**：**M**——Canvas 需新增散点绘制（点标记+双轴），现有 CartesianChart 只有线/柱分支。N-2 明确列入 scatter。
- **归属**：N-2。**可复用**：轴刻度（niceCeil）、色板、图例骨架。

### 1.6 7.6 图表可选属性

- **顶层扩展字段**：`xAxisLabel`、`axisLabel`、`valueSuffix`、`yAxisMin`、`yAxisMax`、`xAxisScale`、`layout`。
- **series 级扩展**：`dataKey`、`label`、`valueFormat`（可用 `compact`，如 1.2万/1.2K 缩写）、`valuePrefix`、`band`（区间范围，配 `lowerKey`/`upperKey`，如临床参考范围/上下界）、以及通用的 dataKey/label。
- **实现难度**：
  - 轴标签/后缀/前缀/y 轴范围：属性透传 + 绘制参数，**S-M**。
  - `valueFormat=compact`：格式化函数，**S**。
  - `band`（lowerKey/upperKey 区间带）：折线图上绘制上下界填充带，**M**（N-2 明确列入 band）。
- **归属**：N-2。**可复用**：formatNum 已是格式化挂点，扩展即可。

### 1.7 7.7 图表生成决策（模型侧规则，非渲染器任务）

- 数据目的→类型对照：时间趋势→折线；分类排名→柱状；占比→饼；两变量关系→散点；多指标→多系列；明确数值变化→折线或柱状。
- 禁令：不为视觉丰富选错型；不同量纲不同轴；不丢弃负数/零值/缺失值；不虚构数据。
- **对渲染器的含义**：渲染器必须正确渲染**负数、零值、缺失值**（现有 CartesianChart 对负值的基线处理需在 N-2 测试中显式覆盖）；「不虚构数据」是模型侧约束，渲染器不校验真伪。
- **实现难度**：负值/零值渲染健壮性检查 **S**（并入 N-2 测试）。
- **归属**：N-2（测试面）。

### 1.8 7.8 扩展图表的边界

- 雷达/热力/环形/面积/桑基**不得自动视为已支持**；只有目标应用明确实现并注册了才可调。
- **我方现状对照**：donut 已实现（超集，保留）；雷达/热力/面积/桑基未实现——**模型侧若输出这些类型，渲染器应走既有降级路径**（normType 未识别 → 现状是落入 else 分支按 type 字符串渲染；建议 N-2 顺手加「未识别类型→降级代码块/提示」的显式分支，**S**）。
- **归属**：N-2（降级分支）。

---

## 2. PART 8：图片与视频（L1082-1161）→ 归属 **N-3**（图片组）；单图基础渲染可提前

### 2.1 8.1 AsyncImage

| 项 | 内容 |
|---|---|
| 语法 | `<async-image src=… \| query=… \| ref=… alt=… …/>`（JSX 标签形态；规范未给围栏形态） |
| 属性表（19 项，规范原文全列） | `alt`、`aspectRatio`、`fallback`、`fit`、`frame`、`group`、`height`、`id`、`maxHeight`、`maxWidth`、`minHeight`、`minWidth`、`mode`、`query`、`query_metadata`、`radius`、`ref`、`src`、`width` |
| 图片来源（3 类） | ① 已获得的图片引用（ref）② 图片搜索查询（query）③ 已授权数据绑定中的 HTTP(S) URL（src） |
| 硬约束 | query **不得填 URL**；src 必须来自已授权数据绑定；**不得自行拼接/修改 src**；src 与 query/ref **互斥**；ref 与 query_metadata 不得混用；本地商家图必须带商家查询元数据或商家引用；必须有适当 alt |
| 子组件约束 | 叶子；`group` 属性暗示可被 AsyncImageGroup 编组 |
| 数据协议 | ref→引用登记表（PART 12 同源的引用体系）；query→工具层图片搜索；src→PART 11 数据绑定 |
| 交互要求 | fallback（加载失败占位）；fit/frame/mode 为呈现参数；无主动交互 |
| 实现难度 | **M**：① 项目当前**无图片加载库**（build.gradle 无 Coil；TableImageRenderer 只是「表格→Bitmap 导出」，不是网络图加载）——需引入 Coil 或等价物，属新依赖决策；② query 图片搜索依赖 W2 工具层新增图片搜索服务（现状 web_search 只产文本结果）；③ ref/src 依赖引用登记与数据绑定表（尚不存在，见 §5）。纯 src 静态渲染本身 **S** |
| 归属波次 | **N-3**（图片组+引用）；建议拆两步：N-3a 静态 src/alt/fallback 渲染（含 Coil 引入决策）→ N-3b query/ref 接工具与绑定层 |
| 可复用资产 | 注册表 Schema 白名单机制（新标签登记即校验）；JsxTagClassifier 注入判定（注册表外标签已自动降级文本——安全网已在）；Cards.kt 的图标/占位风格 |

### 2.2 8.2 AsyncImageGroup

| 项 | 内容 |
|---|---|
| 语法 | `<async-image-group layout="carousel\|bento-four\|bento-six" …>` 包裹多个图 |
| 属性表（11 项） | `aspectRatio`、`fallback`、`id`、`layout`、`mode`、`numPerQuery`、`query`、`ref`、`refs`、`size`（+ 隐含子图） |
| layout 枚举 | `carousel`（轮播）/ `bento-four`（四宫格）/ `bento-six`（六宫格）；应按图片数量与内容关系选布局（模型侧规则） |
| 子组件约束 | 子项为 AsyncImage 组；`refs` 复数引用 |
| 数据协议 | 同 AsyncImage 三来源；`numPerQuery` 控制每查询取图数 |
| 交互要求 | carousel 需横滑翻页；bento 为静态网格 |
| 实现难度 | **M-L**：① carousel 布局——注册表已有 `carousel`/`carousel-item`/`carousel-media-item`（PART 5.13，含 activeIndex/onChange/snap/showArrows/visibleItems 完整 Schema）可**直接复用为图片组容器**，但降级决策行明写「Carousel 无锚定库→后置」，即静态登记了、交互锚定未做；② bento-four/six = 固定网格，可复用 `grid`/`grid-item` 或 TableLayoutEngine 思路，**S-M**；③ 图片加载同 §2.1 的 Coil 缺口 |
| 归属波次 | **N-3**（任务定义即「图片组（carousel/bento）」） |
| 可复用资产 | carousel/carousel-item/carousel-media-item 注册项与 Schema；grid/grid-item；降级决策行的「后置」结论（carousel 交互部分可只读渲染首图+指示点，交互留锚定库就绪后） |

### 2.3 8.3 AsyncVideo

| 项 | 内容 |
|---|---|
| 语法 | `<async-video ref="…"/>` |
| 属性表 | 仅 `id`、`ref` |
| 子组件约束 | 叶子 |
| 数据协议 | **必须有效视频引用**；不得虚构引用；不得把静态图包装成播放器 |
| 交互要求 | 播放/暂停由宿主播放器承担（规范未列控件属性） |
| 实现难度 | **M**：播放本身要 ExoPlayer/Media3 依赖决策；但 RoleplayAI 场景视频生成罕见——**建议低优先**，先做「ref 未登记→降级文本」的诚实占位 |
| 归属波次 | N-3 边缘（引用体系同源），实际可排 v3 后 |
| 可复用资产 | 引用登记机制（与 Cite/FileCite 共用，见 §6） |

---

## 3. PART 9：交互组件（L1164-1377）→ 归属 **N-4**（交互控件状态接线）

### 3.0 总述

- 本 PART 是九个控件 + Form + 状态管理 + 八条交互原则，是 PART 7-13 中**体量最大**的一块。
- 我方现状：注册表仅登记了 `form`（通用属性，5.1 提及）与带 onClick 的 `pressable`/`popover-trigger`/`carousel`（onChange）——**九个控件本体全部未实现**；无消息级状态容器（grep 全仓无 useState/DIL/数据绑定基础设施）。
- 规范的状态语法 `{@body const [value, setValue] = DIL.useState(0)}` 是 ChatGPT 宿主专有封装；我方等价物 = **消息作用域状态容器**（每条消息一个 StateScope，键由组件 id/seed 派生），与 N-5「组件身份/状态持久（seed+key）」是同一件事的两面——N-4 接线前应确认 N-5 的身份派生可用。
- **子组件约束**：RadioGroup → radio（唯一明确的父子约束，见 §3.6）；其余控件为叶子。Form 承载控件子树。
- **数据协议**：受控组件 = `value` + `onChange` 成对绑定（9.12 第 2 条）；Checkbox 用 `checked` + `onChange`（第 3 条）。
- **交互要求**（9.12 八条，全文见 §3.12）：控件必须实际工作、受控绑定、联动更新、禁装饰性控件、不声明不存在的回调、不假装成功、外部行为走已授权接口。
- **总体实现难度**：**L**（N-4 标记 M/L 的主因）——每控件是「Compose M3 组件 + Schema 校验 + 状态接线 + 流式下身份稳定」四件套；但 Material3 已内置 Slider/SegmentedButton/DatePicker/Checkbox/RadioButtons 等，控件本体成本低，**成本集中在状态接线与流式稳定**。
- **可复用资产（全局）**：ComponentRegistry Schema 白名单；JsxScanner 属性三形态解析；N-5 身份/状态持久设计；pressable 的 onClick 已有先例；mikepenz AST 自定义节点机制可承载控件占位。

### 3.1 9.1 状态管理

- **语法**：`{@body const [value, setValue] = DIL.useState(0)}`。
- **规则**：Hooks 必须顶层无条件声明；禁止条件分支/循环/回调内调用；调用顺序稳定；状态改变触发关联 UI 更新。
- **实现难度**：状态容器本身 **M**；「顺序稳定」在 Compose 里天然由重组模型保证，但**流式重扫**场景下要求身份派生稳定（同一 seed+key → 同一 StateScope 槽位），依赖 N-5。
- **归属**：N-4（与 N-5 身份层耦合）。
- **可复用**：JsxScanner 的 Expression token（`{@body …}` 会先被扫描器切出）；N-0 的「未闭合降级字面量」保证流式中途不崩。

### 3.2 9.2 Button

- **属性表（12 项）**：`block`、`color`、`disabled`、`id`、`label`、`loading`、`onClick`、`pill`、`size`、`submit`、`uniform`、`variant`。
- **约束**：按钮必须具备实际行为（9.2 末句）——onClick 未定义或空回调时应降级为禁用态而非假按钮（呼应 9.12 第 5/7 条）。
- **实现难度**：**S-M**（M3 Button 现成；loading/submit 态接线）。
- **归属**：N-4。**可复用**：pressable 的 onClick 通路、badge 的 pill/size/variant 样式词表（注册表 badge 项已含同名属性，样式映射可共享）。

### 3.3 9.3 Input

- **属性表（17 项）**：`autoSelect`、`defaultValue`、`disabled`、`fontSize`、`id`、`inputType`、`invalid`、`mask`、`name`、`onChange`、`pill`、`placeholder`、`required`、`size`、`value`、`variant`（+ 隐含 label 协作）。
- **实现难度**：**M**（受控 TextField + inputType 枚举映射 + mask 格式化；invalid/required 视觉态）。
- **归属**：N-4。

### 3.4 9.4 Textarea

- **属性表（16 项）**：`autoResize`、`autoSelect`、`defaultValue`、`disabled`、`id`、`invalid`、`maxRows`、`name`、`onChange`、`placeholder`、`required`、`rows`、`size`、`value`、`variant`（+ label）。
- **实现难度**：**S-M**（BasicTextField + autoResize 用 Compose 现成 height 约束）。
- **归属**：N-4。

### 3.5 9.5 Checkbox

- **属性表（11 项）**：`checked`、`defaultChecked`、`disabled`、`id`、`label`、`lineThrough`、`name`、`onChange`、`required`、`shape`、`value`。
- **实现难度**：**S**（M3 Checkbox；lineThrough 联动 label 样式）。
- **归属**：N-4。

### 3.6 9.6 RadioGroup

- **属性表（10 项）**：`defaultValue`、`direction`、`disabled`、`id`、`label`、`name`、`onChange`、`required`、`value`。
- **子组件**：`radio`；radio 属性仅 `disabled`、`id`、`required`、`value` 四项。
- **子组件约束**：radio 必须是 RadioGroup 直接子级（参照 stack-item 的 allowedParent 强制先例，注册表已支持 allowedParent 机制）。
- **实现难度**：**S-M**（M3 无原生 RadioGroup 容器，需自组选择状态；父子校验走 allowedParent）。
- **归属**：N-4。

### 3.7 9.7 Select

- **属性表（17 项）**：`align`、`block`、`clearable`、`defaultValue`、`disabled`、`icon`、`id`、`name`、`onChange`、`options`、`pill`、`placeholder`、`required`、`side`、`size`、`value`、`variant`。
- **实现难度**：**M**（下拉面板 + options 数据协议 + clearable/side/align 弹层参数；可借 popover 注册项的 align/side/showCloseButton 词表）。
- **归属**：N-4。

### 3.8 9.8 SegmentedControl

- **属性表（10 项）**：`defaultValue`、`disabled`、`id`、`label`、`onChange`、`options`、`pill`、`size`、`value`、`variant`。
- **实现难度**：**S-M**（M3 SegmentedButton 直接对应）。
- **归属**：N-4。

### 3.9 9.9 Slider

- **属性表（13 项）**：`defaultValue`、`disabled`、`id`、`marks`、`max`、`min`、`name`、`onChange`、`required`、`sliderStyle`、`step`、`value`。
- **实现难度**：**S-M**（M3 Slider + marks 刻度标签）。
- **归属**：N-4。

### 3.10 9.10 DatePicker

- **属性表（16 项）**：`align`、`block`、`clearable`、`defaultValue`、`disabled`、`id`、`max`、`min`、`onChange`、`pill`、`placeholder`、`required`、`side`、`size`、`value`、`variant`。
- **实现难度**：**M**（M3 DatePicker/DatePickerDialog 现成，但 min/max 区间与弹出锚定参数需适配；与 Select 共享弹层词表）。
- **归属**：N-4。

### 3.11 9.11 Form

- **语法**：继承通用布局属性（注册表 `form` 已按 5.1 登记为通用属性形态）；额外属性：`aspectRatio`、`maxSize`、`minSize`、`onSubmit`、`size`。
- **子组件约束**：承载 PART 9 控件子树；submit 类 Button（9.2 `submit` 属性）触发 onSubmit。
- **实现难度**：**S**（容器本身）；onSubmit 收集子控件值走状态容器，并入 N-4 接线。
- **归属**：N-4。**可复用**：注册表 form 项已存在。

### 3.12 9.12 交互原则（八条，渲染器验收标准）

1. 控件必须实际工作。
2. 受控组件必须绑定 value 和 onChange。
3. Checkbox 使用 checked 和 onChange。
4. 控件改变后，所有相关展示内容必须同步更新（→ 依赖 PART 10 表达式/绑定求值，N-4 内两块必须联动交付）。
5. 禁止装饰性控件。
6. 不要声明不存在的回调（→ Schema 校验层可静态拦截未知回调名）。
7. 不要假装操作已经成功。
8. 需要外部服务的行为必须通过已授权接口完成（→ 接 W2 工具体系，控件 onClick 触发工具调用的通路是 v3+ 议题）。

- **实现难度**：原则 1-4/6 是 N-4 的验收测试面（**M**，测试工程）；原则 8 超出渲染器范围。
- **归属**：N-4。

---

## 4. PART 10：JavaScript 表达式与动态内容（L1380-1442）→ 归属 **N-4**（表达式子集）

### 4.0 总述

- 决策前提（native-render 报告结论，MASTER_TASKS 已固化）：**自研词法+求值，不引 QuickJS**。求值面刻意收窄为「表达式子集」而非完整 JS。
- 我方现状：JsxScanner 已能把 `{…}` 切为 Expression token（含 `/*` 注释判定 isComment），ComponentTreeBuilder 已生成 `ContentNode.Expr` 节点——**扫描与树挂点已就绪，缺词法→AST→求值三段**。
- **子组件约束**：`{#each}` 的循环体子组件在列表项有稳定身份时**必须提供稳定 key**（10.3；注册表 carousel-item 已有 key 属性先例）。
- **数据协议**：表达式只能引用运行时允许的能力（状态、绑定引用）；受限清单见 §4.5。
- **交互要求**：状态改变 → 表达式重求值 → 关联 UI 更新（与 §3.12 第 4 条闭环）。

### 4.1 10.1 表达式

- **语法**：`{2 + 3}`、`{value}`、`{condition ? "正常" : "异常"}`。
- **实现难度**：**M**——自研词法（数字/字符串/标识符/运算符/括号）+ 求值（算术、比较、逻辑、三元、标识符解析到状态/绑定作用域）。词法部分与 JsxScanner 的花括号配对/字符串感知逻辑同源，可抽公共层。
- **归属**：N-4。**可复用**：JsxScanner 字符串感知配对经验、N-0 测试的「规范原文锚点」范式。

### 4.2 10.2 条件渲染

- **语法**：`{#if isLoading} … {:else} … {/if}`；支持 `{:else if status === "error"}` 多分支。
- **实现难度**：**M**——`{#if}/{:else if}/{:else}/{/if}` 是**块级指令**，跨越多个子节点，需要在 ComponentTreeBuilder 之上做块配对（扫描器是扁平 token 流，块指令靠关键字识别 + 栈配对；未闭合时按 N-0 原则降级字面量，流式安全）。求值复用 §4.1。
- **归属**：N-4。

### 4.3 10.3 循环

- **语法**：`{#each items as item, i} <box key={item.id}> {i + 1}. {item.name} </box> {/each}`。
- **约束**：列表项有稳定身份时必须给稳定 key（渲染器侧：key 用于跨流式重扫的状态/节点复用，与 N-5 身份派生对接）。
- **实现难度**：**M**——块配对同 §4.2；迭代求值（数组/可迭代 → 子树克隆 + 作用域注入 item/i）；key 缺失时的降级策略（按索引兜底 + 警告日志）。
- **归属**：N-4。**可复用**：N-5 的 seed+key 身份设计。

### 4.4 10.4 局部函数

- **语法**：可在允许的声明区域定义纯函数。
- **实现难度**：**L 风险点**——完整函数定义（参数/返回/闭包）会把求值器推向小型 JS 引擎。建议 N-4 **首版不支持**，遇到函数定义降级字面量并记录（规范原文只说「可以」，属可选能力；与 7.8「未注册即不支持」同一降级哲学）。若后续要做，限定「无副作用纯表达式函数」白名单。
- **归属**：N-4（可裁剪项，建议明确写入 N-4 范围说明）。

### 4.5 10.5 受限运行环境（安全红线）

- **禁止清单**：浏览器 API、网络访问、本地存储、定时器、Worker、动态 import、eval、Function、globalThis、未授权系统访问；模型不得通过生成代码绕过运行时安全限制。
- **实现难度**：**S**（求值器天然白名单：作用域里只注入状态/绑定/纯运算符，未注入即不可用——「默认拒绝」比「黑名单拦截」更稳）；需一条测试：注入 attempt（如 `{fetch("…")}`）→ 求值失败降级字面量。
- **归属**：N-4（验收测试面）。**可复用**：N-0「未闭合一律降级字面量」的容错范式。

---

## 5. PART 11：数据绑定协议（L1445-1506）→ 归属 **N-4**（路径引用）；数据源侧依赖 W2 工具层

### 5.1 11.1 基本原则

- **语法**：`{turn0business0.name}`——引用名形如 `turn{N}{entity}{idx}`，由工具调用轮次派生。
- **规则**：只使用已声明的数据引用；不得访问未声明引用；不得猜测字段；不得构造不存在的引用。
- **实现难度**：语法识别 **S**（并入 §4.1 标识符解析）；**声明表**（哪些引用存在）目前全仓无基础设施（grep turn0/dataBinding 零命中）——需新增「工具轮次 → 绑定登记表」，**M**。
- **归属**：N-4（求值侧）+ 工具层前置（登记侧）。
- **可复用**：W2 工具循环已有轮次/调用记录（299 测覆盖），登记表可挂在其结果落库处。

### 5.2 11.2 绑定路径

- **允许**：`reference.field`、`reference.field.subfield`、`reference.array[0]`。
- **不允许**：动态拼接字段名、动态计算数组索引、未声明字段、把不存在绑定当真实数据。
- **实现难度**：**S**——路径解析器（点分 + 常量下标），解析失败 → 降级字面量/占位符（呼应「不假装成功」）。
- **归属**：N-4。

### 5.3 11.3 商品数据

- **必须绑定字段**：`title`、`displayed_price`、`merchant`、`product_page.uri`。
- **含义**：电商实体卡的字段契约——渲染商品卡时这四字段缺一不可，缺失即降级。
- **实现难度**：**S**（字段校验规则）；但商品卡本体（带价格/商家/跳转的卡片组件）规范未在 PART 7-13 单列，属 PART 5 卡片 + 绑定的组合应用。
- **归属**：N-4（绑定）+ 电商场景本身超出 RoleplayAI 当前范围，**建议仅实现契约校验，卡片延后**。

### 5.4 11.4 商家数据

- **必须绑定字段**：`name`、`address`。
- **附加规则**：评分对象只能传给对应评分组件，**不得擅自拆解未知结构**（黑盒透传原则）。
- **实现难度**：**S**（同 §5.3 契约校验）。
- **归属**：同 §5.3。

### 5.5 11.5 新闻数据

- **新闻引用应绑定**：`title`、`url.uri`。
- **实现难度**：**S**；与 PART 12 Cite/Link 的新闻来源场景直接衔接。
- **归属**：N-4（绑定契约）+ N-3（Cite/Link 呈现）。

### 5.6 11.6 重要规则（硬编码禁令）

- 只要工具已声明数据绑定，所有相关显示字段**必须使用绑定**，不得复制成硬编码字面值。
- **对渲染器的含义**：这是模型侧生成约束；渲染器侧的对应动作 = 绑定引用解析失败时**显式降级可见**（占位符/警告），而不是静默显示旧值或空——与 9.12 第 7 条「不假装成功」同构。
- **实现难度**：**S**（降级策略，并入 §5.2 路径解析）。
- **归属**：N-4。

---

## 6. PART 12：引用与实体组件（L1509-1597）→ 归属 **N-3**（引用组件）；Entity/FollowUp 依降级决策后置

### 6.0 总述

- 七个组件全部围绕「**真实引用**」：Cite/CodeCite/FileCite 三引用 + FileNavList 导航列表 + Entity 实体 + FollowUp 追问建议 + Link 结构化链接。
- 共同硬约束：必须引用真实存在的来源，**不能编造引用 ID**（12.1）/真实文件引用（12.3）/有效视频引用（8.3 同源）。
- 我方现状：引用登记表不存在（同 §5.1）；但**呈现端有两件现成资产**：`FileBlock`（```file 围栏 → 文件卡片，parseFileSpec + 图标映射 fileIconFor）与 `LinkPreviewCard`（URL → 预览卡）——N-3 的任务定义就是「Cite/FileNavList/Link **对齐** FileBlock/LinkPreviewCard」，即把 JSX 引用组件渲染成与既有围栏卡片同风格的卡片。
- **子组件约束**：全部叶子。**数据协议**：ref/refs（单/复引用）、citation_id、params。**交互**：点击导航/展开。

### 6.1 12.1 Cite

- **属性表**：`id`、`params`、`ref`、`refs`。
- **约束**：来源引用；必须真实存在；不得编造引用 ID。
- **实现难度**：**S-M**——渲染为行内/块级引用徽标（可复用 badge 的词表 color/pill/size），点击行为在登记表就绪前降级为不可点。
- **归属**：**N-3**。
- **可复用**：badge 样式词表；FileBlock 卡片风格。

### 6.2 12.2 CodeCite

- **属性表**：`citation_id`、`id`、`line_range_end`、`line_range_start`、`tool`。
- **用途**：代码执行/代码来源定位（带行号区间）。
- **实现难度**：**S**（引用徽标 + 行号区间文案；tool 字段关联 W2 工具调用记录——工具状态行已有展示通路）。
- **归属**：N-3。

### 6.3 12.3 FileCite

- **属性表**：`id`、`line_range_end`、`line_range_start`、`ref`。
- **约束**：必须真实文件引用。
- **实现难度**：**S**——与 FileBlock 同族：文件卡片 + 行号区间。
- **归属**：**N-3**（任务定义点名 FileNavList，FileCite 同源顺带）。
- **可复用**：`parseFileSpec`/`FileBlock`/`fileIconFor`（Cards.kt L93-159）几乎可直接复用。

### 6.4 12.4 FileNavList

- **属性表**：`id`、`items`。
- **用途**：文件导航列表。
- **实现难度**：**S-M**——列表容器 + items 逐项文件卡；可复用 `list`/`list-item` 注册项的视觉词表（marker/connector）。
- **归属**：**N-3**（任务定义点名）。

### 6.5 12.5 Entity

- **属性表**：`address`、`category`、`disambig`、`id`、`location`、`query`、`ref`、`value`。
- **约束**：表示实体；**品牌实体必须提供非空 disambig**（行业/产品类型说明）。
- **实现难度**：**M**——实体 chip/卡片；query/location 暗示地图或搜索联动（超出当前范围）。
- **归属**：**降级决策行已明写「Entity 依赖工具层→v3 后」**——本文档确认该结论并给出理由：实体消歧需要工具层实体库支撑，渲染器单方做只能做静态 chip。
- **可复用**：badge chip 词表。

### 6.6 12.6 FollowUp

- **属性表**：`id`、`query`、`source`、`value`。
- **用途**：建议后续问题（点击回填输入框的追问 chips）。
- **实现难度**：**S-M**——chip 行 + 点击回填（Compose 侧是输入框 state 注入，非渲染器难题；但「点击后发生什么」要产品决策：回填输入框 vs 直接发送）。
- **归属**：N-3 边缘 / 产品决策项；降级决策未点名，建议排 N-3 之后小批次。

### 6.7 12.7 Link

- **属性表**：`id`、`ref`、`title`、`url`。
- **用途**：结构化链接。
- **实现难度**：**S**——url 直链或 ref 登记链接。
- **归属**：**N-3**（任务定义点名）。
- **可复用**：`LinkPreviewCard`（Cards.kt L53）——对齐工作 = 让 JSX `<link>` 渲染出与其一致/互补的样式。

---

## 7. PART 13：特殊内容组件（L1599-1642）

### 7.1 13.1 CodeBlock

- **属性表**：`editable`、`id`、`interactive`、`language`、`model_previewable`。
- **子组件约束**：子内容为**原始代码文本**（非 Markdown）。
- **实现难度**：
  - 基础 CodeBlock（language 高亮 + 代码文本）：**已被现有管线覆盖**——mikepenz 代码高亮 + 代码围栏渲染已实现（T-RENDER 一期），JSX `<code-block language=…>` 只需映射到同一高亮组件，**S**。
  - `editable`/`interactive`（可编辑/可执行代码块）：接 N-4 状态接线与 W2 工具执行，**M**，v3 后。
  - `model_previewable`：模型可预览标记，语义属工具层，渲染器可先忽略，**S**。
- **归属**：基础形态无需新波次（已覆盖）；editable/interactive → **N-4 之后的扩展**。
- **可复用**：mikepenz code 高亮、FoldParser 'F' 通道、JsxScanner 对代码内容不做转义处理的既有行为。

### 7.2 13.2 WritingBlock

- **属性表（12 项）**：`bcc`、`cc`、`email_action`、`email_provider`、`id`、`options`、`recipient`、`reference_message_id`、`subject`、`title`、`variant`。
- **适用**：用户明确要求生成**可复制、编辑或发送**的独立写作内容——邮件/消息/社交媒体内容/备忘录/其他独立写作材料。
- **禁令**：不得把普通解释、技术分析、代码讨论、普通聊天错误包装成 WritingBlock（模型侧规则；渲染器侧对应 = 无 email_action 等动作字段时只读渲染）。
- **实现难度**：**M**——卡片本体（标题/收件人/主题/正文 + 复制按钮）不难（**S-M**）；但 `email_action`/`email_provider` 要接系统邮件 Intent 或 W2 工具，属工具层联动。
- **归属**：**降级决策行已明写「WritingBlock 依赖工具层→v3 后」**——确认并细化：v3 前可先做**只读卡**（title/subject/recipient/正文 + 复制），动作字段留桩。
- **可复用**：card 注册项、Cards.kt 卡片风格、剪贴板能力（Compose LocalClipboard）。

---

## 8. 汇总：组件 → 波次 → 难度 → 可复用资产

| 组件/能力 | 规范位置 | 波次 | 难度 | 关键可复用资产 / 缺口 |
|---|---|---|---|---|
| chart 行式协议映射 | 7.1-7.6 | **N-2** | M | parseChartSpec/ChartFoldTest 范式；缺口=行式→列式映射器 |
| scatter 散点 | 7.5 | **N-2** | M | CartesianChart 轴/色板；缺口=散点绘制 |
| 横条 layout=vertical | 7.3 | **N-2** | M | CartesianChart；缺口=转置分支 |
| band 区间带 + compact 格式化 + 轴扩展字段 | 7.6 | **N-2** | S-M | formatNum 挂点 |
| 未识别图表类型降级 | 7.8 | **N-2** | S | normType else 分支加显式降级 |
| AsyncImage 静态渲染 | 8.1 | **N-3**（拆 a/b 步） | M | 缺口=**图片加载库（无 Coil）** |
| AsyncImage query/ref/src | 8.1 | N-3b | M | 依赖 W2 图片搜索 + 引用登记 + 数据绑定 |
| AsyncImageGroup carousel | 8.2 | **N-3** | M-L | carousel 三注册项已登记；降级决策「锚定后置」 |
| AsyncImageGroup bento | 8.2 | **N-3** | S-M | grid/grid-item |
| AsyncVideo | 8.3 | N-3 边缘（低优先） | M | 缺口=播放器依赖；先做诚实占位 |
| 状态容器（DIL.useState 等价） | 9.1 | **N-4** | M | 与 N-5 身份派生耦合 |
| Button/Input/Textarea/Checkbox | 9.2-9.5 | **N-4** | S-M | M3 控件现成；badge 样式词表 |
| RadioGroup+radio / Select / SegmentedControl | 9.6-9.8 | **N-4** | S-M / M / S-M | allowedParent 机制（radio）；popover 词表（Select）；M3 SegmentedButton |
| Slider / DatePicker | 9.9-9.10 | **N-4** | S-M / M | M3 现成 |
| Form | 9.11 | **N-4** | S | 注册表 form 项已在 |
| 交互原则验收（8 条） | 9.12 | **N-4** | M（测试） | Schema 层可拦未知回调 |
| 表达式词法+求值（{}/{三元}） | 10.1 | **N-4** | M | JsxScanner Expression token、ContentNode.Expr |
| {#if}/{#each} 块指令 | 10.2-10.3 | **N-4** | M | 扁平 token 流 + 栈配对；key→N-5 |
| 局部函数 | 10.4 | N-4（**建议裁剪**） | L 风险 | 首版降级字面量 |
| 受限运行时 | 10.5 | **N-4** | S | 白名单求值天然满足 |
| 绑定路径解析 | 11.1-11.2/11.6 | **N-4** | S | 失败显式降级 |
| 绑定登记表（turn0… 声明表） | 11.1 | N-4 + 工具层 | M | W2 工具轮次记录可挂 |
| 商品/商家/新闻字段契约 | 11.3-11.5 | N-4（契约）；卡片延后 | S | — |
| Cite / CodeCite / FileCite | 12.1-12.3 | **N-3** | S-M | badge 词表；parseFileSpec/FileBlock/fileIconFor |
| FileNavList / Link | 12.4/12.7 | **N-3** | S-M | list 词表；LinkPreviewCard |
| Entity | 12.5 | **v3 后**（降级决策已定） | M | 依赖工具层实体库 |
| FollowUp | 12.6 | N-3 后小批（产品决策） | S-M | chip + 输入框回填 |
| CodeBlock 基础 | 13.1 | 已覆盖 | S | mikepenz 代码高亮 |
| CodeBlock editable/interactive | 13.1 | N-4 后扩展 | M | 接 W2 执行 |
| WritingBlock 只读卡 | 13.2 | **v3 前可先做只读** | S-M | card/Cards.kt/剪贴板 |
| WritingBlock 动作（email_action） | 13.2 | **v3 后**（降级决策已定） | M | 依赖工具层/系统 Intent |

### 三条横向结论

1. **N-2 是纯渲染内政**：chart 对齐的全部工作（映射器、scatter、横条、band、compact、降级分支）都落在自研 ChartBlock + FoldParser 通道内，不依赖工具层/新依赖，是 PART 7-13 中**确定性最高**的一波，且 MASTER_TASKS 已把范围写死（=R-10 部分）。
2. **N-3 的真正瓶颈是「引用登记表」而非 UI**：Cite/FileCite/Link/FileNavList 的卡片呈现都有现成对齐物（FileBlock/LinkPreviewCard/badge/list），但「ref 是否真实存在」的校验需要 §5.1 的登记表——登记表同时又是 N-4 数据绑定（turn0…）的地基，**建议 N-3 与 N-4 之间把登记表作为共享前置件立项**。图片侧另有一个独立决策点：是否引入 Coil（全仓当前无网络图加载能力）。
3. **N-4 成本结构 = 求值器（M）+ 控件四件套（每控件 S-M × 9）+ 状态接线（M，耦合 N-5）**；「不引 QuickJS」决策使表达式子集成为自研件，10.4 局部函数是唯一 L 风险点，建议首版明确裁剪。交互原则 9.12 的八条应直接转成 N-4 验收测试清单（尤其第 2/3/4/6/7 条可静态或单测断言）。

---

*本文档为 tp3tmo 交付物；对账时按 §0 索引逐小节核对规范原文（L874-1642）即可。未改动任何代码与其他文件。*