# 09 · 渲染链路缺陷定位（FoldParser → FoldableMarkdown → RichMarkdown）

范围：只读 4 文件（FoldParser.kt / FoldableMarkdown.kt / RichMarkdown.kt / FoldParserTest.kt）。
结论先行：**标准表格路径（S1–S5、S7–S13）在现有代码下是通的**；用户「表格渲染失败」最可能来自
①长章节吞表（S6）②表格识别过严（无前导 `|`/分隔行不紧跟）③全角 `｜` 不归一。
另注：FoldableMarkdown 用 `"\n\n"` 重拼 TEXT 段（FoldableMarkdown.kt:59）**反而救回了**无空行相邻的表格（S2/S3/S10），是承重逻辑，勿删。

## 关键机制（判定依据）

- 表格识别（FoldParser.kt:84）：当前行 `trimStart().startsWith("|")` **且** 下一行整体匹配 `^\s*\|?[\s:\-|]+\|?\s*$`。
- 表格吞行（FoldParser.kt:87）：一旦识别，贪心吃掉**所有连续以 `|` 开头**的行。
- 章节吞块（FoldParser.kt:75-79）：标题块只遇「同级/更高级标题」才停，**中间的表格/围栏/列表全被吞进 SECTION**。
- 折叠判定：TABLE 行数 `>15` 才 autoCollapse（FoldParser.kt:127-128）；SECTION 正文 `>60` 行必折叠（FoldParser.kt:138-139）。
- 非折叠块（含 ≤15 行表格、≤20 项列表、短围栏）全部进 textRun，用 `"\n\n"` 拼接后交 RichMarkdown（FoldableMarkdown.kt:59,64）。

## 15 样本逐条

| # | 切块结果 | 渲染预期 | 判定 |
|---|---|---|---|
| S1 标准三行表(前后空行) | TEXT(空)/TABLE(3行)/TEXT(空) | 不折叠，textRun 重拼→RichMarkdown 正常出表 | OK |
| S2 表格紧跟段落无空行 | TEXT/TABLE/TEXT | 重拼插入空行，表格反而被「救活」 | OK（依赖 :59 拼接） |
| S3 表格后紧跟列表无空行 | LIST/TABLE | 两块各自识别，重拼正常 | OK |
| S4 对齐语法 `\|:---\|---:\|` | TABLE | 分隔行命中正则，正常 | OK |
| S5 无分隔行两行 `\|` | 两段都进 TEXT | 降级为纯文本（与测试 tableWithoutSeparatorIsText 一致） | OK(按设计) |
| S6 表格在 >60 行章节内 | 整段被 SECTION 吞，表格无独立块 | autoCollapse=true→表格被折进卡片，默认不可见 | **缺陷 P0** FoldParser.kt:75-79 |
| S7 两表隔一行文字 | TABLE/TEXT/TABLE | 文字行切断贪心，两表各自渲染 | OK |
| S8 单元格含转义竖线 `a \| b` | TABLE，rawText 原样保留 | 交 GFM 渲染转义竖线 | OK(依赖 mikepenz GFM) |
| S9 全角 `｜` 无分隔行 | 全进 TEXT（`｜`≠ASCII `\|`） | 显示为字面文本，不成表 | **缺陷 P2** FoldParser.kt:84 |
| S10 列表(3项)后紧跟表 | LIST/TABLE | 列表项不以 `\|` 开头，不吞表；正常 | OK |
| S11 表格为第一块 | TABLE 起于首行 | 正常 | OK |
| S12 表格为末块无尾换行 | TABLE，`i+1<size` 守卫不误伤 | 正常 | OK |
| S13 ````markdown 包 ```inner``` | 单 FENCE(lang=markdown) | :64 用 `>=` 比较反引号数，嵌套正确，渲染为代码块 | OK |
| S14 未闭合围栏 | FENCE 吃到 EOF | intellij-markdown 按 CommonMark 把未闭合围栏当代码到文末 | OK(P2 可加提示) |
| S15 行内码 `` `a``b` `` | TEXT | 单反引号码跨度规则由解析器处理，渲染为行内码 | OK |

## 修复优先级

1. **P0 · 长章节吞表**（FoldParser.kt:75-79）：章节收集循环无嵌套块边界，>60 行章节里的表格被整体折进卡片、默认不可见——最贴合「表格渲染失败」反馈。修法：收集 SECTION 时遇表格/围栏/列表边界即停，或把嵌套表格拆成独立 Segment 单独渲染。
2. **P1 · 表格识别过严**（FoldParser.kt:84）：要求前导 `|` 且分隔行必须紧跟下一行；无前导 `|` 的合法 GFM 表、或分隔行前有空行时会降级为 TEXT（仍能渲染但永不进卡片/不自动折叠）。修法：允许前导 `|` 可选、在后续 1–2 行内找分隔行。
3. **P1 · 贪心吞 `|` 行**（FoldParser.kt:87）：识别后吃掉所有连续 `|` 行，会把表格后紧跟的 `|` 开头文本或相邻块并入，产生坏表。修法：要求至少「表头+分隔行」两行成立才成块，遇非 `|` 行即停。
4. **P2 · 分隔行正则过松**（FoldParser.kt:84）：`[\s:\-|]+` 会把纯空白/纯竖线行误判为分隔行，产生 0 行假 TABLE。修法：收紧为至少含一个 `-` 的规范分隔行，如 `^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$`。
5. **P2 · 全角 `｜` 不归一**（FoldParser.kt:84）：S9 显示为字面文本。修法：解析前把 `｜`/全角空格归一为 ASCII（若产品要支持全角表格）。
6. **P2 · 未闭合围栏无提示**（S14）：可在 FENCE 块标记「未闭合」并在卡片标题提示，避免用户以为内容被截断。

## 边界声明

- S8/S13/S14/S15 的最终呈现依赖 mikepenz 0.27.0 / intellij-markdown 的 GFM 与 CommonMark 行为，超出这 4 个文件可验证范围；若 S1 级标准表也失败，根因在 RichMarkdown 之下的库层，而非本链路切块。
- 本会话未改任何项目文件，仅新增本报告。