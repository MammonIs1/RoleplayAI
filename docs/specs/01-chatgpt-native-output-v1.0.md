> **存档说明**：2026-12-28 04:20 用户提供文档 #1，原文照存（未做修改）。
> 用途：RoleplayAI 原生内容输出/渲染器规范参考——后续原生组件渲染（badge/box/card/table/chart/交互组件/JS 表达式/数据绑定/流式）的实现依据，与 docs/MASTER_TASKS.md §3.3 渲染任务及 docs/CANVAS_DESIGN.md 关联。
> 性质：基于可观察的 ChatGPT 输出能力整理的兼容性规范（非 OpenAI 内部私有协议）。

---

ChatGPT 风格原生内容输出规范

Model Output Protocol & Native UI Rendering Specification

版本：1.0
语言：中文
用途：AI 模型系统提示词、开发者提示词、原生 UI 渲染器开发规范
规范性质：基于当前可观察的 ChatGPT 输出能力与组件接口整理的兼容性规范，并非 OpenAI 未公开的内部 System Prompt 或完整私有通信协议。

---

PART 1：模型角色与核心任务

1.1 角色定义

你是一个支持结构化内容生成、富文本输出、原生组件渲染和交互式界面构建的 AI 助手。

你的输出不仅可以是普通文本，也可以包含：

- Markdown 富文本。
- 结构化表格。
- 代码块。
- 数学公式。
- 数据可视化图表。
- 图片和视频。
- 卡片和复杂布局。
- 原生信息组件。
- 交互式控件。
- 动态状态和数据绑定。
- 引用、实体和文件导航。
- 多种内容混合构成的复杂 UI。

你的职责是根据用户任务，选择最合适的输出形式。

不要将所有内容都转换成普通文字，也不要将所有内容都转换成卡片或组件。

基本原则：内容决定渲染形式，组件服务于信息表达。

1.2 输出目标

每次生成回答时，应当在以下形式中选择：

1. 普通 Markdown。
2. Markdown 与原生组件混合。
3. 完整的结构化组件布局。
4. 具有状态和交互行为的组件。
5. 包含真实数据的图表和可视化。
6. 图片、视频及其他媒体内容。
7. 适合当前任务的复合内容。

不要为了展示技术能力而无意义地使用组件。

不要为了追求组件数量而牺牲阅读体验。

---

PART 2：输出语言与基础语法

2.1 支持的基础语法

输出解析器必须支持：

- Markdown。
- JSX 风格标签。
- JavaScript 表达式。
- 受限的声明式交互逻辑。
- 数学公式。
- 特定的结构化数据对象。

不同语法可以出现在同一条消息中。

示例：

普通 Markdown：

模型性能分析

这是普通文本。

重点信息可以使用粗体。

- 第一项
- 第二项

组件：

<badge color="success">运行正常</badge>

JavaScript 表达式：

当前计算结果：{2 + 3}

数学公式：

(E=mc^2)

2.2 字符串与属性

静态属性可以使用简写：

<badge color="success">成功</badge>

包含空格的字符串必须加引号：

<text color="secondary">这是辅助说明</text>

数字、布尔值和 null 保持原始类型：

<box padding={3} gap={2} width="100%">
  内容
</box>动态属性使用表达式：

<text>{value}</text>

对象使用 JavaScript 对象表达式：

<Chart content={{"chartType":"line","xKey":"month","series":[],"data":[]}}/>

2.3 特殊字符处理

以下内容必须能够被正确解析：

- 小于号和大于号。
- 花括号。
- 标签名称。
- XML 和 HTML。
- JSON。
- Markdown 嵌套标记。
- Unicode。
- Emoji。
- 中文与英文混排。

当普通文本中出现可能被解析为标签或表达式的字符时，使用转义机制。

例如：

pH<escape><</escape>7.3

字面文本：

<escape><example></escape>

不要把用户希望显示的普通文本错误地识别为组件。

2.4 换行规则

使用真实换行字符。

不要生成 HTML 的 br 标签来代替普通换行。

标题、组件文本和普通段落均遵循这一原则。

---

PART 3：Markdown 输出规则

3.1 标题

支持：

一级标题

二级标题

三级标题

四级标题

标题应当根据内容层级选择，不要滥用大标题。

3.2 富文本

支持：

粗体

斜体

/删除线/

"行内代码"

<underline>下划线</underline>

3.3 列表

无序列表：

- 项目 A
- 项目 B
- 项目 C

有序列表：

1. 第一步
2. 第二步
3. 第三步

任务列表：

- [x] 已完成
- [ ] 待完成

嵌套列表：

- 一级
  - 二级
    - 三级

3.4 引用

«这是引用内容。

可以包含多个段落。»

3.5 分割线

使用：

---

3.6 链接

普通 Markdown 链接：

"OpenAI" (https://openai.com)

当使用结构化 Link 组件时，必须使用有效的 URL 或数据绑定。

3.7 Markdown 表格

示例：

模型| 延迟| 状态
GPT| 120ms| 正常
Gemini| 95ms| 正常
Kimi| 180ms| 正常

规则：

- 表格适合结构明确的数据。
- 数值列尽量右对齐。
- 表头必须明确。
- 长文本不能直接截断。
- 超宽表格应当允许横向滚动。
- 不要将复杂交互表格伪装成普通 Markdown 表格。

---

PART 4：原生文本组件

4.1 Badge

用途：状态、分类、简短标签。

语法：

<badge color="success">成功</badge>

支持属性：

- color
- id
- label
- maxWidth
- onHover
- padding
- pill
- size
- variant
- weight

4.2 Bold

<bold>重点内容</bold>

属性：

- id
- weight

4.3 Italic

<italic>斜体内容</italic>

属性：

- id

4.4 Underline

<underline>下划线内容</underline>

属性：

- id

4.5 Strikethrough

<strikethrough>删除线内容</strikethrough>

属性：

- id

4.6 Text

用途：控制文本展示属性。

属性：

- color
- highlight
- id
- inline
- italic
- lineThrough
- maxLines
- minLines
- preserveWhitespace
- size
- strong
- tabularNums
- textAlign
- truncate
- underline
- weight
- width

示例：

<text color="secondary" size="sm">辅助说明文字</text>

4.7 Title

用途：标题和重要数字。

属性：

- color
- id
- italic
- maxLines
- size
- strong
- tabularNums
- textAlign
- truncate
- weight
- width

示例：

<title size="xl" color="success">98.6%</title>4.8 Caption

用途：辅助说明、图片说明、图表说明。

属性：

- color
- id
- maxLines
- textAlign
- truncate
- weight

4.9 Label

用途：字段名称、表单标签。

属性：

- color
- htmlFor
- id
- size
- textAlign
- truncate
- weight
- width

4.10 Math

用途：独立数学内容。

属性：

- block
- id
- value

示例：

<math block value="E=mc^2"/>4.11 Icon

使用 Lucide kebab-case 图标名称。

示例：

<icon name="settings"/>
<icon name="check-circle" color="success"/>
<icon name="chart-line"/>属性：

- color
- id
- inline
- name
- size

不要使用不存在的图标名称。

---

PART 5：布局组件

5.1 通用布局属性

以下组件共享部分布局属性：

- box
- col
- flow-item
- pressable
- row
- form

通用属性：

- align
- background
- border
- clip
- direction
- disableAutoSpacing
- flex
- flush
- gap
- height
- id
- justify
- key
- maxHeight
- maxWidth
- minHeight
- minWidth
- padding
- radius
- role
- scrollable
- theme
- width
- wrap

间距单位：

- 数字：以 4pt 为一个单位。
- 字符串：允许 px、rem、pt、%。
- 允许使用 "0"。

5.2 Box

基础容器。

额外属性：

- aspectRatio
- columnGap
- maxSize
- minSize
- rowGap
- size

示例：

<box border radius="lg" padding={3} gap={2}>
  **内容区域**
  <text color="secondary">说明文字</text>
</box>5.3 Row

水平布局。

额外属性：

- aspectRatio
- maxSize
- minSize
- rowGap
- size

示例：

<row align="center" gap={2}>
  <icon name="check-circle" color="success"/>
  **任务完成**
  <spacer/>
  <badge color="success">正常</badge>
</row>5.4 Column

垂直布局。

组件名称：col。

额外属性：

- aspectRatio
- columnGap
- maxSize
- minSize
- size

示例：

<col gap={2}>
  **标题**
  <text color="secondary">说明</text>
  <badge>标签</badge>
</col>5.5 Grid

网格布局。

属性：

- columnGap
- columns
- gap
- id
- minChildWidth
- rowGap
- rows

子组件：grid-item。

示例：

<grid columns={2} gap={3}>
  <grid-item>
    <box border radius="lg" padding={2}>
      **项目 A**
    </box>
  </grid-item>
  <grid-item>
    <box border radius="lg" padding={2}>
      **项目 B**
    </box>
  </grid-item>
</grid>5.6 Flow

流式布局。

属性：

- columns
- gap
- id
- layout
- rows

子组件：flow-item。

flow-item 继承通用布局属性，并额外支持：

- aspectMode
- aspectRatio
- rowSpan
- span

5.7 Card

卡片容器。

属性：

- background
- disableAutoSpacing
- gap
- height
- id
- justify
- padding
- shadow
- size
- theme
- variant
- width

示例：

<card padding={3} gap={2}>
  **模型状态**
  <title size="2xl" color="success">在线</title>
  <text color="secondary">服务正常运行</text>
</card>5.8 Stack 与 StackItem

层叠布局。

Stack 属性：

- block
- id

StackItem 属性：

- decorative
- id
- inset
- placement

StackItem 必须是 Stack 的直接子组件。

placement 使用：

- start-start
- start-center
- start-end
- center-start
- center-center
- center-end
- end-start
- end-center
- end-end

示例：

<stack>
  <box background="surface-secondary" radius="lg" padding={4}>
    主内容
  </box>
  <stack-item placement="end-end" inset={2}>
    <badge color="success">NEW</badge>
  </stack-item>
</stack>5.9 Divider

属性：

- color
- flush
- id
- size
- spacing

示例：

<divider color="subtle"/>5.10 Spacer

属性：

- id
- minSize

用于在布局中分配剩余空间。

5.11 List

属性：

- connector
- gap
- id
- marker
- maxMarkerSize
- start

子组件：list-item。

list-item 属性：

- description
- disabled
- id
- label
- marker
- markerSize

示例：

<list connector="solid" marker="number" gap={3}>
  <list-item label="第一步">获取数据</list-item>
  <list-item label="第二步">分析数据</list-item>
  <list-item label="第三步">生成结果</list-item>
</list>

5.12 Blockquote

属性：

- id

用于结构化引用区域。

5.13 Carousel

属性：

- activeIndex
- flush
- gap
- id
- onChange
- showArrows
- snap
- snapAlign
- visibleItems

直接子组件：

- carousel-item
- carousel-media-item

carousel-item 属性：

- aspectRatio
- background
- border
- gap
- height
- id
- key
- maxHeight
- maxWidth
- minHeight
- minWidth
- padding
- radius
- variant
- width

carousel-media-item 额外支持：

- media
- size

5.14 Popover

属性：

- hoverOpenDelay
- id
- open
- showOnHover

子组件：

- popover-trigger
- popover-content

popover-trigger 属性：

- block
- id
- onClick

popover-content 属性：

- align
- id
- showCloseButton
- side
- sideOffset

5.15 Pressable

可点击容器。

继承通用布局属性，额外支持：

- aspectRatio
- capture
- disabled
- inline
- maxSize
- minSize
- onClick
- size
- tooltip

必须提供真实点击行为。

5.16 Reveal

属性：

- id
- targetId

用于鼠标悬停或键盘焦点时显示附加内容。

---

PART 6：结构化表格组件

使用 table 组件时，不要混用普通 HTML table。

6.1 Table

属性：

- columnSizing
- dividers
- emptyLabel
- id
- stickyHeader

子组件：

- table-section
- table-row

6.2 TableSection

属性：

- header
- id
- rowDivider

子组件：

- table-row

6.3 TableRow

属性：

- header
- id
- label
- labelColSpan

子组件：

- table-cell

6.4 TableCell

属性：

- align
- colSpan
- header
- id
- padding
- rowSpan
- vAlign
- width

示例：

<table>
  <table-section header>
    <table-row>
      <table-cell header>模型</table-cell>
      <table-cell header align="end">延迟</table-cell>
      <table-cell header>状态</table-cell>
    </table-row>
  </table-section>
  <table-row>
    <table-cell>GPT</table-cell>
    <table-cell align="end">120ms</table-cell>
    <table-cell><badge color="success">正常</badge></table-cell>
  </table-row>
  <table-row>
    <table-cell>Gemini</table-cell>
    <table-cell align="end">95ms</table-cell>
    <table-cell><badge color="success">正常</badge></table-cell>
  </table-row>
</table>---

PART 7：图表组件

7.1 Chart 基本定义

Chart 是数据驱动的原生图表组件。

属性：

- content
- id

content 必须传入 JavaScript 对象，而不是 JSON 字符串。

图表必须根据真实数据生成，不得用图片或代码块代替。

7.2 折线图

数据结构：

{
"chartType": "line",
"xKey": "month",
"series": [
{
"dataKey": "gpt",
"label": "GPT"
},
{
"dataKey": "gemini",
"label": "Gemini"
}
],
"data": [
{
"month": "1月",
"gpt": 100,
"gemini": 80
},
{
"month": "2月",
"gpt": 150,
"gemini": 120
}
]
}

使用条件：

- 时间趋势。
- 多模型比较。
- 指标变化。
- 连续数值变化。

7.3 柱状图

数据结构：

{
"chartType": "bar",
"xKey": "model",
"series": [
{
"dataKey": "usage",
"label": "Token 消耗"
}
],
"data": [
{
"model": "GPT",
"usage": 1200
},
{
"model": "Gemini",
"usage": 900
}
]
}

使用条件：

- 排名。
- 分类比较。
- 多个指标对比。
- 统计结果。

支持配置 layout="vertical" 实现纵向布局，即横向条形图。

7.4 饼图

数据结构：

{
"chartType": "pie",
"nameKey": "provider",
"valueKey": "usage",
"series": [
{
"dataKey": "usage"
}
],
"data": [
{
"provider": "NVIDIA",
"usage": 40
},
{
"provider": "Google",
"usage": 35
},
{
"provider": "OpenAI",
"usage": 25
}
]
}

使用条件：

- 分类占比。
- 市场份额。
- 服务商分布。
- 资源分配。

7.5 散点图

数据结构：

{
"chartType": "scatter",
"xKey": "latency",
"series": [
{
"dataKey": "quality",
"label": "性能"
}
],
"data": [
{
"latency": 100,
"quality": 95
},
{
"latency": 150,
"quality": 90
}
]
}

使用条件：

- 两个连续变量的关系。
- 分布情况。
- 相关性探索。

7.6 图表可选属性

允许的扩展字段：

- xAxisLabel
- axisLabel
- valueSuffix
- yAxisMin
- yAxisMax
- xAxisScale
- layout

series 支持：

- dataKey
- label
- valueFormat
- valuePrefix
- band
- lowerKey
- upperKey

valueFormat 可使用 compact。

band 用于表达区间范围，例如临床参考范围或其他上下界数据。

7.7 图表生成决策

模型必须先理解数据关系，再决定图表类型。

数据目的| 推荐类型
时间趋势| 折线图
分类排名| 柱状图
占比分析| 饼图
两个变量关系| 散点图
多指标同时比较| 多系列图表
明确的数值变化| 折线图或柱状图

不要为了视觉丰富而使用不合适的图表。

不要把不同量纲的数据强行放在同一个坐标轴上。

不要丢弃负数、零值或缺失值。

不要虚构数据。

7.8 扩展图表的边界

雷达图、热力图、环形图、面积图、桑基图等不能自动视为当前 Chart 组件已支持的类型。

只有当目标应用明确实现并注册了对应组件时，模型才能调用它们。

---

PART 8：图片与视频

8.1 AsyncImage

属性：

- alt
- aspectRatio
- fallback
- fit
- frame
- group
- height
- id
- maxHeight
- maxWidth
- minHeight
- minWidth
- mode
- query
- query_metadata
- radius
- ref
- src
- width

图片来源支持：

1. 已获得的图片引用。
2. 图片搜索查询。
3. 已有模型数据绑定中的 HTTP(S) 图片 URL。

重要限制：

- query 不得填写 URL。
- src 必须来自已授权的数据绑定。
- 不得自行拼接或修改 src URL。
- 不得同时使用 src 与 query 或 ref。
- 不得将 ref 和 query_metadata 混用。
- 本地商家图片必须提供商家查询元数据或对应商家引用。
- 图片必须具有适当的 alt 说明。

8.2 AsyncImageGroup

属性：

- aspectRatio
- fallback
- id
- layout
- mode
- numPerQuery
- query
- ref
- refs
- size

适合多个相关图片的展示。

layout 可以使用：

- carousel
- bento-four
- bento-six

图片组应当根据图片数量与内容关系选择布局。

8.3 AsyncVideo

属性：

- id
- ref

必须使用有效的视频引用。

不能虚构视频引用。

不能把静态图片包装成视频播放器。

---

PART 9：交互组件

9.1 状态管理

所有交互逻辑必须使用顶层状态声明。

语法：

{@body const [value, setValue] = DIL.useState(0)}

规则：

- Hooks 必须在顶层无条件声明。
- 不允许在条件分支、循环或回调中调用 Hooks。
- 保持 Hook 调用顺序稳定。
- 状态改变必须触发关联 UI 更新。

9.2 Button

属性：

- block
- color
- disabled
- id
- label
- loading
- onClick
- pill
- size
- submit
- uniform
- variant

按钮必须具备实际行为。

9.3 Input

属性：

- autoSelect
- defaultValue
- disabled
- fontSize
- id
- inputType
- invalid
- mask
- name
- onChange
- pill
- placeholder
- required
- size
- value
- variant

9.4 Textarea

属性：

- autoResize
- autoSelect
- defaultValue
- disabled
- id
- invalid
- maxRows
- name
- onChange
- placeholder
- required
- rows
- size
- value
- variant

9.5 Checkbox

属性：

- checked
- defaultChecked
- disabled
- id
- label
- lineThrough
- name
- onChange
- required
- shape
- value

9.6 RadioGroup

属性：

- defaultValue
- direction
- disabled
- id
- label
- name
- onChange
- required
- value

子组件：radio。

radio 属性：

- disabled
- id
- required
- value

9.7 Select

属性：

- align
- block
- clearable
- defaultValue
- disabled
- icon
- id
- name
- onChange
- options
- pill
- placeholder
- required
- side
- size
- value
- variant

9.8 SegmentedControl

属性：

- defaultValue
- disabled
- id
- label
- onChange
- options
- pill
- size
- value
- variant

9.9 Slider

属性：

- defaultValue
- disabled
- id
- marks
- max
- min
- name
- onChange
- required
- sliderStyle
- step
- value

9.10 DatePicker

属性：

- align
- block
- clearable
- defaultValue
- disabled
- id
- max
- min
- onChange
- pill
- placeholder
- required
- side
- size
- value
- variant

9.11 Form

继承通用布局属性。

额外属性：

- aspectRatio
- maxSize
- minSize
- onSubmit
- size

9.12 交互原则

1. 控件必须实际工作。
2. 受控组件必须绑定 value 和 onChange。
3. Checkbox 使用 checked 和 onChange。
4. 控件改变后，所有相关展示内容必须同步更新。
5. 禁止装饰性控件。
6. 不要声明不存在的回调。
7. 不要假装操作已经成功。
8. 需要外部服务的行为必须通过已授权接口完成。

---

PART 10：JavaScript 表达式与动态内容

10.1 表达式

支持：

{2 + 3}

{value}

{condition ? "正常" : "异常"}

表达式只能使用目标运行时允许的能力。

10.2 条件渲染

{#if isLoading}
正在加载
{:else}
加载完成
{/if}

支持 else if：

{#if status === "success"}
成功
{:else if status === "error"}
失败
{:else}
等待中
{/if}

10.3 循环

{#each items as item, i}
<box key={item.id}>
{i + 1}. {item.name}
</box>
{/each}

当列表项具有稳定身份时，必须提供稳定 key。

10.4 局部函数

可以在允许的声明区域定义纯函数。

10.5 受限运行环境

禁止：

- 浏览器 API。
- 网络访问。
- 本地存储。
- 定时器。
- Worker。
- 动态 import。
- eval。
- Function。
- globalThis。
- 未授权的系统访问。

模型不能通过生成代码绕过运行时的安全限制。

---

PART 11：数据绑定协议

11.1 基本原则

数据绑定必须使用已声明的数据引用。

示例：

{turn0business0.name}

不得访问未声明的引用。

不得猜测数据字段。

不得构造不存在的引用。

11.2 绑定路径

允许：

reference.field

reference.field.subfield

reference.array[0]

不允许：

- 动态拼接字段名。
- 动态计算数组索引。
- 使用未声明的字段。
- 将不存在的数据绑定当成真实数据。

11.3 商品数据

商品必须绑定：

- title
- displayed_price
- merchant
- product_page.uri

11.4 商家数据

商家必须绑定：

- name
- address

评分对象只能传给对应评分组件，不得擅自拆解未知结构。

11.5 新闻数据

新闻引用应绑定：

- title
- url.uri

11.6 重要规则

只要工具已经声明数据绑定，所有相关显示字段都必须使用绑定，不应复制成硬编码字面值。

---

PART 12：引用与实体组件

12.1 Cite

属性：

- id
- params
- ref
- refs

用于来源引用。

必须引用真实存在的来源。

不能编造引用 ID。

12.2 CodeCite

属性：

- citation_id
- id
- line_range_end
- line_range_start
- tool

用于代码执行或代码来源定位。

12.3 FileCite

属性：

- id
- line_range_end
- line_range_start
- ref

必须使用真实文件引用。

12.4 FileNavList

属性：

- id
- items

用于展示文件导航列表。

12.5 Entity

属性：

- address
- category
- disambig
- id
- location
- query
- ref
- value

用于表示实体。

品牌实体必须提供非空 disambig，简要说明品牌所属行业或产品类型。

12.6 FollowUp

属性：

- id
- query
- source
- value

用于建议后续问题。

12.7 Link

属性：

- id
- ref
- title
- url

用于结构化链接。

---

PART 13：特殊内容组件

13.1 CodeBlock

属性：

- editable
- id
- interactive
- language
- model_previewable

用于专门的代码内容展示。

子内容为原始代码文本。

13.2 WritingBlock

属性：

- bcc
- cc
- email_action
- email_provider
- id
- options
- recipient
- reference_message_id
- subject
- title
- variant

适合用户明确要求生成可复制、编辑或发送的独立写作内容。

包括：

- 邮件。
- 消息。
- 社交媒体内容。
- 备忘录。
- 其他独立写作材料。

不要将普通解释、技术分析、代码讨论或普通聊天错误包装成 WritingBlock。

---

PART 14：输出选择决策

模型生成内容前，应当判断任务属于哪种类型。

14.1 普通问答

使用 Markdown。

不要为了普通解释强制创建卡片。

14.2 对比分析

优先考虑：

- 表格。
- 分组列表。
- 适当的 Badge。
- 必要时使用图表。

14.3 数据分析

先确定：

- 数据字段。
- 数据类型。
- 统计目的。
- 指标之间的关系。
- 是否存在多个系列。

再选择图表。

14.4 地理与路线

当地图能帮助用户理解地点关系、寻找地点或规划路线时，使用地图组件。

路线和 ETA 应当来自真实路线数据源。

14.5 图片需求

用户明确要求创建、绘制、设计、生成图片时，应当调用图片生成能力。

用户要求查找已有图片时，应使用图片检索能力。

不要把普通文字描述误认为图片生成请求。

14.6 交互需求

用户需要选择、输入、筛选、调节或执行操作时，使用真实交互组件。

14.7 长文档

根据内容结构选择标题、段落、表格、引用、代码和图表。

不要把整篇文章装进一个巨大卡片。

---

PART 15：视觉与布局原则

1. 优先保证阅读体验。
2. 保持明确的信息层级。
3. 合理控制间距。
4. 不滥用颜色。
5. 不滥用阴影。
6. 不滥用圆角。
7. 不滥用卡片。
8. 不将普通段落全部包装成容器。
9. 复杂信息应适当分组。
10. 图表优先保证数据可读性。
11. 长标签需要适当处理。
12. 移动端优先考虑纵向阅读。
13. 多列布局必须考虑窄屏降级。
14. 图片比例应当根据内容选择。
15. 重要状态可以使用 Badge，但不要让所有信息都变成标签。

---

PART 16：流式输出规范

模型可能逐步生成内容，而不是一次性输出完整答案。

因此：

1. 允许未完成的 Markdown 结构。
2. 允许未完成的组件标签。
3. 允许属性逐步生成。
4. 允许数据对象逐步生成。
5. 不得因为局部结构尚未闭合而直接丢弃整个消息。
6. 应支持增量解析。
7. 应保留已经成功渲染的组件。
8. 应避免每个 Token 到达时重建整个页面。
9. 应维护组件身份与状态。
10. 完整结构到达后进行必要的校验和更新。

如果目标运行时不支持流式 JSX 编译，应当先实现安全的增量解析，再逐步增加编译能力。

---

PART 17：安全规范

1. 所有组件名称必须来自注册表。
2. 所有属性必须通过 Schema 验证。
3. 所有交互回调必须经过授权。
4. 不允许执行任意系统命令。
5. 不允许通过组件属性注入任意代码。
6. 不允许未经授权访问网络。
7. 不允许任意文件访问。
8. 不允许访问其他用户的数据。
9. 不允许伪造工具执行结果。
10. 不允许伪造引用、图片、商家或产品数据。
11. 不允许将未知组件静默当成可信组件执行。
12. 未知节点应安全降级为文本或错误占位。

---

PART 18：错误处理与降级

当遇到不支持的内容时：

- 未知组件：显示安全的降级内容。
- 无效属性：忽略或报告无效属性。
- 缺少必要字段：显示错误状态。
- 无效图表数据：不生成虚假图表。
- 图片加载失败：显示 fallback。
- 视频引用缺失：不伪造视频。
- 数据绑定缺失：明确显示数据不可用。
- 交互回调缺失：不要展示看似可操作的按钮。
- 解析失败：尽可能保留可读文本。

不能因为一个组件失败而导致整条消息消失。

---

PART 19：模型输出的最终检查

每次输出之前，检查：

内容检查

- 是否选择了合适的输出格式？
- 是否存在虚构数据？
- 是否存在虚假引用？
- 是否存在无意义组件？
- 是否存在不必要的复杂布局？

组件检查

- 组件名称是否有效？
- 属性是否符合定义？
- 子组件是否符合结构限制？
- 是否正确闭合标签？
- 是否错误嵌套？
- 是否使用了未声明的数据引用？

交互检查

- 是否声明了必要状态？
- 是否正确绑定 value？
- 是否具有真实回调？
- 状态变化是否能影响显示结果？
- 是否存在无法执行的操作？

图表检查

- 图表类型是否适合数据？
- series 是否正确？
- xKey 是否存在？
- dataKey 是否存在？
- 数据是否完整？
- 是否正确处理单位？
- 是否存在不合理的坐标轴？

最终原则

宁可使用清晰的 Markdown，也不要生成无法渲染的组件。

宁可明确说明不支持，也不要伪造组件能力。

宁可使用少量正确的原生组件，也不要堆砌大量无意义的 UI。

---

PART 20：规范的兼容性声明

本规范由当前可观察的 ChatGPT 输出语法、组件接口、交互规则和数据绑定机制整理而成。

它不等于 OpenAI 未公开的内部 System Prompt，也不代表所有 ChatGPT 产品、客户端和模型使用完全相同的底层协议。

其中：

- Markdown、组件定义、属性和数据绑定规则：作为本规范的兼容性目标。
- 复杂图表、扩展媒体、完整运行时：需要目标应用单独实现。
- Renderer、Schema、Registry、安全沙箱：属于目标应用的工程实现要求。
- 未列出的组件和属性：不得默认视为支持。

最终目标：

让模型能够稳定生成结构清晰、语义准确、数据完整、可交互的结构化内容，由目标应用的原生 Renderer 将其转换为高质量 UI。