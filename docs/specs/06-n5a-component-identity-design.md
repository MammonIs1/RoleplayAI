# 06 · N-5A 组件身份设计（v3 波）

> v1.0 ｜ 2026-12-29 21:40 ｜ 主代理（lead，N-5A 设计先行）
> 依据：Astra 02 报告 §6（N-5 拆分 A 身份/门控→B 内存状态清理→C 持久化迁移）+ §② AR-8/AR-16/AR-22 裁决 + 05-n4 §3.2（MessageScope 等价承接）+ 当前代码结构（ComponentNode/BlockDirective/MessageScope/controlKey/FoldSegment.id）。
> 原则：**身份先于持久化**（Astra：持久化会固化错误身份）；**流式仅完成块开放交互**（Astra §6⑥）；**诚实降级**（歧义报错，不猜）。

## 1. 目标与范围

**N-5A 交付**（身份批第一子轮，后续身份修复的共同前提）：
1. **稳定块 seed**：替代 `source.hashCode()`（AR-8 碰撞根因）与 FoldSegment idx 漂移（AR-22）——结构派生，流式追加不改既有块身份；
2. **控件身份元组**：`(sessionId, messageId, versionId, blockSeed, nodePath)`——显式 id 加实例命名空间，重复 id 报歧义（不静默取第一个）；
3. **#each 实例身份**：迭代索引穿透渲染路径（ChildScope 携带实例 key，控件键含实例段）；
4. **折叠状态身份**（AR-16 裁决落实）：代码块折叠键=块 seed 派生（跨消息不共享，UX 决策如实登记）；
5. **流式门控**：未完成块（未闭合/流式中）控件禁用态（诚实——状态无稳定身份可挂）。

**明确不做**（如实边界，分期后续）：
- N-5B 内存状态清理（messageScopes 消息删除/切换清理、LRU/容量——Astra §6⑥B）；
- N-5C 持久化迁移（重启按版本恢复——Astra §6⑥C，依赖 N-5A 身份稳定后）；
- 控件提交回路（form submit→回填输入框——最小回路批，依赖 N-5A）；
- 跨消息状态共享（MessageScope v1=消息作用域不变）。

## 2. 现状资产盘点（文件级，2026-12-29）

| 资产 | 位置 | 与 N-5A 的关系 |
|---|---|---|
| ComponentNode | ComponentTree.kt:50-63 | tag/attrs/start/end/children/issues——身份元组的节点侧原料（start/end 是源偏移，流式追加后**前缀稳定**=可派生路径的基础） |
| BlockDirective | BlockDirective.kt:20-44 | IfBlock/EachBlock/Branch——实例身份的载体（EachBlock 渲染需实例索引） |
| controlKey | NativeComponents.kt:207-212 | 现状 `{tag}@{start}:{source.hashCode()}`——AR-8 碰撞根因（同段同 start 同 hash/段文本变化改键） |
| MessageScope | MessageScope.kt | mutableStateMapOf 容器——键=controlKey（元组化后键空间升级，容器不变） |
| FoldSegment.id | FoldParser.kt:18,201 | `$seed:$idx:$hash`——AR-22 漂移根因（idx 随尾块重分类变） |
| ChatUiMessage | ChatScreen.kt:93-102 | id（含 versionId）/messageId/versionId/versionCount——版本隔离原料（AR-8 版本隔离已修的基础） |
| messageScopeFor | ChatScreen.kt:107-109 | 键=messageId:versionId（AR-8 已修）——元组扩展的挂载点 |
| citationCache | ChatScreen.kt:115-126 | mutableStateOf<Map>（AR-2 v2 已修）——引用状态与身份无关（ref 文本自带 id） |

## 3. 设计

### 3.1 稳定块 seed（替代 source.hashCode）

**问题**：`source.hashCode()` 对段文本任何变化（流式追加/编辑）都改键——AR-8「同一段输入后追加说明即改 hash，草稿态可能重置」（Astra 裁决）；FoldSegment idx 漂移（AR-22）同源。

**方案**：块 seed = **结构派生**（不依赖文本内容）：
```
blockSeed = sessionId + ":" + blockOrdinal + ":" + structureHash
```
- `sessionId`：会话 id（ChatViewModel 构造时已知——会话内唯一）；
- `blockOrdinal`：消息内块序号（第几个 JSX 块——FoldParser 分段时已知，**不随尾块重分类变**：序号按块起始位置排序，重分类只影响序号之后的块，不影响既有块）；
- `structureHash`：块结构哈希 = tag 序列 + 属性名序列（不含属性值/文本内容——结构变化才改 hash，文本追加不改）。

**流式稳定性**：流式追加只增长最后一个块的文本，既有块的结构不变 → 既有块 seed 不变 → 状态不丢（Astra §6⑥「流式仅完成块开放交互，升级沿用同 seed」）。

**实现挂载点**：FoldParser.parse 已按块分段（Segment 列表）——段 id 改用 blockSeed 派生（替代 `$seed:$idx:$hash`）；NativeJsxBlock 接收 blockSeed 参数（FoldableMarkdown 透传）。

### 3.2 控件身份元组

**问题**：AR-8 碰撞三源——①同段同 start 同 tag（多 JSX 块）②#each 同节点多实例 ③重复 id。source.hashCode 只部分缓解①（段文本变化即改键=新碰撞源）。

**方案**：控件身份 = 五元组（Astra §6⑥「身份元组=会话/消息/版本/稳定块 seed/节点局部路径/each 实例 key」）：
```
controlIdentity = (sessionId, messageId, versionId, blockSeed, nodePath)
nodePath = 节点在块内的局部路径（tag 序列 + 同 tag 序号，如 "card>col>checkbox#0"）
eachInstanceKey = #each 实例索引（无 #each 时 = ""）
```
- **显式 id**：`id` 属性存在时仍参与（向后兼容），但加实例命名空间——`id` + nodePath（重复 id 不静默取第一个，报歧义→降级禁用态+日志）；
- **无 id**：nodePath 派生（结构路径唯一——同块内两同 tag 同路径节点不存在，除非 #each 实例，由 eachInstanceKey 区分）；
- **MessageScope 键**：`controlIdentity` 序列化（sessionId 已由 VM 持有，键可简化为 `messageId:versionId:blockSeed:nodePath:eachInstance`——会话内唯一即可）。

**诚实降级**（Astra §6⑥「重复 id 报歧义」）：重复 id/路径歧义 → 控件禁用态 + 日志（不静默取第一个——「不假装成功」纪律）。

### 3.3 #each 实例身份

**问题**：AR-8「#each 同 AST 节点多实例同 key（列表内控件联动失灵）」——EachBlock 渲染时 body 克隆 ×N，所有实例共享同一 controlKey。

**方案**：迭代索引穿透渲染路径：
- `renderParts` 的 EachBlock 分支（NativeComponents.kt:163-176）已用 `ChildScope(scope, itemName, item, indexName, i)` 注入作用域——**扩展 ChildScope 携带实例索引**；
- 控件渲染时从 CompositionLocal 读取当前实例索引（`LocalEachInstance.current`），拼入 controlIdentity 的 eachInstanceKey 段；
- **无 key 的 each**（Astra §6⑥替代方案）：先只读（控件禁用态），完成消息后才可编辑——v1 如实登记（索引身份可用但重排后状态错位是已知边界）。

### 3.4 折叠状态身份（AR-16 落实）

**问题**：AR-16 代码折叠键=块文本 hash——相同内容跨消息共享全局键 + 自身流式增长仍重置键（Astra 裁决：「内容相同共享可接受」是 UX 判断非已验证事实）。

**方案**：折叠键 = 块 seed 派生（`collapse:$blockSeed:$blockOrdinal`）：
- 跨消息不共享（blockSeed 含 sessionId+messageId 语义）；
- 流式增长不改键（结构派生，文本追加不改）；
- **UX 决策如实登记**：相同内容不同消息 = 不同折叠状态（独立折叠——用户可能期望「都折叠」？v1 取独立折叠，真机 UX 验收后调整）。

### 3.5 流式门控

**问题**：Astra §6⑥「流式仅完成块开放交互」——未完成块（未闭合/流式中）控件状态无稳定身份可挂（块还在增长，nodePath 可能变）。

**方案**：
- FoldParser 已区分「完成块」（闭合）与「流式中块」（未闭合，jsxBlockStarts 平衡未满足）——Segment 标记 `complete: Boolean`；
- NativeJsxBlock 接收 `complete` 参数：`complete=false` → 控件一律禁用态（诚实——状态无身份可挂，不假装可交互）；
- 完成后（complete=true）升级渲染，沿用同 seed（状态无缝）。

### 3.6 与现有 AR 修复的关系

| AR | 现状 | N-5A 后 |
|---|---|---|
| AR-8 | source.hashCode（部分缓解） | 元组身份（根治）——source.hashCode 移除 |
| AR-16 | 块文本 hash（跨消息共享+流式重置） | 块 seed 派生（根治） |
| AR-22 | idx 漂移（折叠状态丢失） | blockOrdinal 结构派生（根治） |
| AR-6 | 会话作用域（跨会话修） | 元组含 messageId/versionId（同会话跨 run 歧义仍待 run 上下文限定——N-4-4 前置） |
| 最小提交回路 | 未做 | 身份稳定后做（form submit→回填输入框） |

## 4. 分期与任务拆解（每期独立可验证）

| 期 | 内容 | 量 | 验收标准 |
|---|---|---|---|
| **N-5A-1** | blockSeed 结构派生 + FoldSegment.id 改造 + NativeJsxBlock 透传 | M | 流式追加既有块 seed 不变测试 + 块序号稳定性测试 |
| **N-5A-2** | 控件身份元组 + controlKey 改造（移除 source.hashCode）+ 重复 id 歧义降级 | M | 同段多块/重复 id 碰撞测试 + 歧义降级测试 |
| **N-5A-3** | #each 实例身份（ChildScope 携带索引 + LocalEachInstance） | M | 列表内控件独立状态测试 + 无 key each 只读降级 |
| **N-5A-4** | 折叠状态身份（AR-16）+ 流式门控（complete 标记） | M | 跨消息折叠独立测试 + 流式中控件禁用测试 |

依赖：5A-1 → 5A-2/3/4（seed 是元组与折叠键的基础）。**N-5A 完成 = 身份批前提就绪**（后续 N-5B 清理/N-5C 持久化/最小提交回路）。

## 5. 风险与诚实边界

- blockSeed 结构派生的 structureHash 用 tag+属性名序列——**属性值变化不改键**（checkbox 的 checked 值变化是状态不是结构，正确）；但**属性名序列变化**（模型重写块结构）改键=状态丢（如实登记：结构重写=新控件，状态不继承是合理语义）。
- nodePath 同 tag 序号：同块内两同 tag 节点靠出现序号区分——**模型输出两个同 tag 同位置节点**（罕见畸形）序号仍唯一；#each 实例由 eachInstanceKey 区分。
- 无 key 的 each：索引身份可用但**重排后状态错位**是已知边界（v1 只读降级，Astra 替代方案）。
- 流式门控的 complete 标记依赖 FoldParser 平衡判定——**畸形未闭合块**（模型输出错误）永远 complete=false=控件永久禁用（诚实——不假装可交互；错误块本身降级字面量）。
- 折叠 UX 决策（独立 vs 统一）v1 取独立，真机验收后调整（如实登记，不假装已验证）。

## 6. 决策记录（本设计内裁决，入 DECISIONS 候选）

- **D-N5A-1**：块 seed 结构派生（tag 序列+属性名序列），**不用文本内容 hash**（流式追加/编辑不改既有块身份）。
- **D-N5A-2**：控件身份五元组（会话/消息/版本/块 seed/节点路径+each 实例）——**显式 id 加实例命名空间，重复 id 报歧义降级**（不静默取第一个）。
- **D-N5A-3**：#each 实例身份=迭代索引穿透（ChildScope 携带）；**无 key each v1 只读降级**（重排错位已知边界）。
- **D-N5A-4**：折叠状态独立（块 seed 派生，跨消息不共享）——UX 决策 v1 独立，真机验收后调整。
- **D-N5A-5**：流式门控——**未完成块控件禁用态**（状态无身份可挂，诚实不假装）。
- **D-N5A-6**：N-5 拆分 A 身份→B 清理→C 持久化（Astra §6⑥）——**身份先于持久化**（持久化固化错误身份）。

## 7. AR-26 修订（2026-12-30，N-5A 重开——GPT-6.3 Astra 03④）

> Astra 03 报告④：「N-5A 应重开：id 表达式断链、嵌套实例及折叠键不稳」。本节为 §3.2 控件身份元组的修订落地。

**问题**（N-5A-2 实现回归）：控件状态键移除 id 路径后，`{temp}` 表达式（MessageScope.get 精确匹配）与 `<input id="temp">`（键=blockSeed:tag@start）读写断链——9.12 #4「控件改变→相关展示同步更新」对 id 控件失效。

**Astra 建议**（采纳）：「不建议双写全局裸 id，先建作用域内唯一 alias→canonicalKey 映射，查到重复即禁用」。

**落地**（AR-26，MessageScope + NativeComponents）：
1. **别名映射**（MessageScope.registerAlias）：id → canonicalKey（控件位置键）+ 声明初值；**幂等**（同条目重复注册=无操作，每组合期执行安全）；同 alias 不同 canonicalKey/初值 = **歧义**（诚实：不静默取第一个）。
2. **注册时机**（NativeJsxBlock 渲染前遍历）：块级遍历 RenderPart 结构——#each 外控件 id → canonicalKey（instance=-1，与控件渲染一致）+初值；**#each 内 id 控件 → 歧义禁用**（重复 id 模式；实例级别名隔离待身份层迭代穿透——如实登记）。组合期副作用如实登记（注册先于 renderParts，同期表达式读取一致）。
3. **表达式读取**（get/has 解析）：直接键优先；别名 → canonical 交互值，无交互值时**初值兜底**（9.12 #4 完整闭环：未交互 {temp} 显示 defaultValue）；歧义 → has=false/get=null → Err → 字面量降级。
4. **控件禁用**（isAliasAmbiguous）：歧义 id 控件一律禁用态（不假装可操作——诚实纪律）。
5. **初值派生统一**（controlInitial）：collectFormValues 与别名注册共用（防两处分歧）。

**已知局限**（登记）：①#each 内 id 控件=歧义禁用（实例级别名隔离=N-5 后续）②别名非 state（注册不触发重组——读取在同一组合期，一致性由「注册先于渲染」保证）③嵌套 NativeJsxBlock 的表达式作用域=各自 messageScope（跨块 id 引用不解析——如实）。

**测试**：MessageScopeTest ×5 新增（初值兜底/交互优先/歧义/幂等/直接键兼容）。

## 8. 恢复批实施修订（2026-12-31；覆盖 §3.1、§3.4 和 N-5B 范围）

- `Segment.id` 是复制反馈等内容标识，**不是**交互状态键。`blockSeed` = 版本身份 + 种类 + 归一化文本内的起始行；围栏带语言、不带总行数；JSX 另以真实 token 的开闭标签和全部属性名派生结构摘要。版本和锚点用于隔离，不能仅凭摘要认定同一组件。
- 聊天使用消息/版本，不使用可变 position；画布另含会话和版本。合并 Markdown 的代码块按 AST 绝对偏移回映到原段 + 段内偏移，跨自动折叠阈值仍保留内部键。独立预览无锚点，仅使用局部状态。重生成中不向旧版本写别名、不提供提交器；临时输出不承诺跨最终版本保留状态。
- 交互作用域由 VM 持有，最多 2000 个，只淘汰未写入项；全有交互值则新块只读并说明，不静默丢弃草稿。分支软删除不等于消息消失：撤销期保护，删除生效后按会话批量查询各分支活跃 ID；移除分支和编辑重发后同查。IO 查询失败不清，过时代次结果不清。折叠偏好另限 2000 个非默认项，按显式写入顺序逐个淘汰。
- 仍待设备验证：滚动回收、重复代码、撤销、跨分支、容量提示。§7 的别名是消息级，不能据此宣称跨块及容器内动态别名已正确；AR-26 与 AR-31 继续在任务表跟踪。N-5C 暂缓。

## 9. AR-15a：组件块的静态准入与源码取回

- `FoldParser` 只让行首已知开标签进入组件扫描。每个候选块使用原串上的有限窗口，位置相对块首，保留块内 CRLF。严格栈闭合才允许交互；void、自闭合、引号与表达式中的换行、同一行的多个根均由同一扫描器处理。围栏优先保留其内部样例，不执行。块边界、结构摘要、建树共用同一份 token；别名与支持指令的容器复用静态配对，不在重组中重建静态树。
- 初始上限以 UTF-16 单元计，并非字节或实测帧时：单块 65,536，已知首行超限则跳过扫描。窗口读取燃料 `64 + 16 × 窗口长度`，并以相同公式限制整条消息的窗口读取总数（防畸形属性、未配对括号反复探测）。单块 1,000 节点，含未闭合栈帧；组件和指令合计 32 层，含自闭合、void 叶、未选择分支与未闭合指令。每次分段还限制 128 个组件块、262,144 个组件源码单元和 4,000 个建树成功的节点。额度不跨消息或版本共享。
- 知道结构边界时，只将超节点、超深度的那一块显示为原文。若窗口、扫描燃料或消息总额度耗尽，或已知标签的引号/花括号属性值未闭合，无法确认安全边界，从当前块起保留剩余原文并说明，不从半截标签恢复交互。该路径不注册别名，不求值、不加载图片、不开链接、不提交、不产生正文来源卡。原文按页显示，可复制本页；不超过 131,072 个 UTF-16 单元时另有整段复制，避免向 Android 剪贴板发送任意大的事务。分页不拆代理对或 CRLF。
- 这不是 `#each` 动态展开、表达式求值或所有 Markdown 的完整预算，也不是设备性能背书。AR-15b/c、AR-26 和设备检查仍需独立验收。

## 10. AR-15b：一条消息一次快照展开

- `componentPlans` 对消息中通过静态准入的块先登记模板别名，再由 `derivedStateOf` 读取作用域。按消息顺序、按本次状态调用 `expandJsx`，在本地完成条件选择、循环、内联求值和选项解析。每次重算独立计数；渲染子树没有可突变的额度、循环迭代器或未配对的节点。单块只能得到完整计划或只读原文。列表、徽章、样式文字、按钮、表格、图片组、表单和降级容器使用同一展开树。
- 每次循环最多 100 项，同条消息累计 1,000 项（含嵌套、不同块与空体）；已求值的 List/JSONArray 先验长度、预留总额，才复制元素。条件分支检查与循环合计每消息最多 4,000 次。命中的指令无法确定时保留所在块原文，不显示两支或激活其中控件；未选分支不动态求值。孤立分隔符、无效循环开端等结构异常在生产配对时即降级。内联表达式结果只呈现标量纯文本；出错或集合值回显表达式，避免递归把集合展开为字符串。
- 展开节点每块 1,000、每消息 4,000；含文字节点、表格跨度占位、分段选项和文件导航卡片。文件列表 JSON 另限 128 个开括号（`[`、`{`，引号内也计入）。展开文字每块 65,536、每消息 262,144 UTF-16 单元；计正文、内联结果、叶节点源码、容器属性值、选项和文件名，非实际像素或所有 UI 文案、用户编辑值、引用载荷或媒体字节总量。失败块已耗工作量不退回，避免连续超限重试；独立后块在剩余额度内正常显示。
- `projectForm` 校验保留指令的原始模板，不能以展开后只剩的可见字段骗过 AR-31。条件包围的表单也不回填；嵌套迭代仍仅有最内层索引，循环控件只读。静态表单点击时再次校验，`guardDraft` 复核同消息下当前计划的身份，拒绝因状态变化而失效的旧按钮。本批不解决模板别名对不可见声明的作用域、跨版本撤销或嵌套交互身份（AR-26）。
- 已求值集合的访问限额不等于表达式构造集合、中间字符串、词法或 AST 已受完整限制（AR-15c）。首次解析与快照计算仍可位于 UI 线程；设备重组、帧率、堆峰值与阈值校准见 AR-15d 和 specs/03。以上动态预算与 §9 静态准入分别计量。

## 11. AR-15d1：后台静态分段与过期交互撤销（修订 §10）

- 聊天、画布和渲染测试间共用 `FoldableMarkdown`。`remember` 按版本身份 `seed`、完整内容和可观察的折叠行数创建 `FoldLoad`，每代独占状态槽，不用散列或内容前缀认同一代。换版、流式追加、A→B→A、移出重入都不复用上次页面。不要只改 `produceState` 的 key 而留下旧 value。折叠状态另按原有块锚点恢复。
- 加载期间只用普通 `Text` 预览本次输入，绝不投给 Markdown、图链、来源或组件。超过 2,048 UTF-16 单元只暂示首尾（各至多 1,024，保留新到的尾部，避免切开代理对和 CRLF）；正式显示不按此截断。分段异常时只展示当次原文并支持分页复制，不显示异常文本；取消不是异常回退，也不发布部分结果。
- `LaunchedEffect` 随代取消。全部气泡共享 `Dispatchers.Default` 的两个并行执行位；从分行到 JSX 静态配对、静态降级原文分页和引用标记初筛都不接触 VM、别名、UI 动作或动态作用域。每代只读取一次配置，长循环协作取消，发布前再检查取消；单次字符串/正则操作及有界组件窗口不能保证瞬时抢占。表格分隔行按格检查，避免随列数累积正则栈。
- `key(page)` 隔离就绪子树和来源卡。一个显示计划对应一个 `BlockEvents`，只在 `DisposableEffect` 提交后接受写入，替换或移出时撤销。复选框和分段选项点击还校验同块当前计划，表单由原树再投影和 `guardDraft` 双重检查；连续输入和滑块在当前显示计划的有效期内允许一帧多次变更，不在每个字上强制展开。未闭合、无 scope、循环内和禁用字段仍只读，动态表单仍不回填。
- 边界：这不是整个排版管线后台化。`componentPlans` 仍在组合端登记模板别名、按快照展开；键入后的动态计划、失效期间焦点与 IME、别名声明隔离和设备性能分别留给 AR-15d2、AR-26 和设备检查。普通 Markdown 表格的列宽、补空和渲染量不属于 JSX 额度。上述交互撤销只管本地字段和草稿，不宣称撤销已触发的外部动作。
