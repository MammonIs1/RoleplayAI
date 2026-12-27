# RoleplayAI 全维度 UX 调研报告（整合版）

> 2026-12-27 00:00 整合。
> **方法说明（如实）**：原计划 11 个维度全部由子代理并行调研。实际遭遇三次失败：v1 作业随运行时重载丢失（0 结果）；v2 在 modelscope 上 11 并发撞配额 429（3/11 返回）；v3 在 NIM kimi-k3.1-pro 上 7 个代理全部返回空（0/7，疑结构化输出/夜间服务问题）。
> **最终构成**：4 个维度来自子代理（消息生命周期 / 动效手感 / 性能稳定 / 消息展示，明细见 `docs/RESEARCH_PART1.md`）；7 个维度由 lead 直接完成（输入发送 / 流式反馈 / 会话管理 / 上下文透明 / RP体验 / 空态引导 / 视觉美化）。所有代码结论均经本地代码核实。
> 已修项不再重复报告（见 docs/UI_FIX_PLAN.md 的 [x] 与本轮 P0 快修）。

---

# Part A · 子代理维度摘要（4 个，明细见 RESEARCH_PART1.md）

| 维度 | 最关键发现（Top 3） |
|---|---|
| 消息生命周期 | ① 编辑并重发对 AI 消息语义错误（**本轮已修**：按 isUser 分流）② 插入消息死 bug（**本轮已修**：it2=it2）③ 重新生成走阻塞 generate（无流式/落库/stats/换模型）；继续生成缺失；删除撤销脆弱（切分支后撤销错位） |
| 动效手感 | ① 流式→完成交接 key 替换致气泡闪跳 ② 流式跟随 scrollToItem 硬跳抖动 ③ 全库零进入动画；reduce-motion 注释失实；RMotion 令牌大半死令牌 |
| 性能稳定 | ① 刷新/上下文构建 N+1（千条会话 3000+ SQL）② 流式 Markdown O(n²) 全量重解析 ③ 图片无降采样（12MP≈48MB/张，OOM）；OkHttp 每轮新建无连接复用；无崩溃兜底 |
| 消息展示 | ① 无常驻动作行（全藏长按菜单）② 用户消息完全不可选中复制 ③ 流式气泡身份跳变（"智能体"→角色名）；旁白/系统消息无视觉区分；无消息分组；avatarUri 存而未用 |

---

# Part B · lead 调研维度（7 个）

## 维度 5：消息输入与发送体验

### 现状
- 输入框：OutlinedTextField maxLines=4、rememberSaveable 草稿（P1-13）、回车=发送（KeyboardActions，P1-13）。无字数/token 提示、无多行高度自适应上限提示。
- 发送/停止：44dp FilledIconButton，发送禁用态=空白输入；停止=error 色。无按压触觉（除 CopyButton）。
- 状态条：输入框上方一行"模型 · 思考档位 · 上轮统计"（labelSmall，Ellipsis）。信息密度低，不可点。
- **缺失**：附件（图片/文件）、语音输入/转文字、表情选择器、提示词库/快捷指令、@角色提及、发送中编辑已发送消息、输入框内模型切换。
- 代码：ChatScreen.kt 输入区（~750-790）、sendUserMessage。

### 对标
- ChatGPT：输入栏集成附件（图片/文件）、语音听写、模型快切；输入框随内容增高。
- Gemini：附件（图片/文档）、Gems 快捷调用。
- SillyTavern/rikkahub：RP 向输入区带"继续/发送"双模式、提示词快捷插入。

### gaps
1. **P2/M 无附件能力**：RP 场景常需发图/设定文件。建议：输入栏加回形针图标 → 图片选择器（复用 KnowledgeScreen 的 OpenDocument）→ 以 base64/文件卡片入消息；协议层各 provider 的 image 支持度不一，先做 OpenAI 兼容图片消息。
2. **P2/M 无提示词库/快捷指令**：长按输入框或"+"号弹出常用指令模板（"继续"/"描写场景"/"重置设定"），点击插入输入框。RP 用户高频。
3. **P2/S 状态条不可点**：改为可点 chip → 直达模型弹层/参数设置（现需找右上角）。
4. **P3/S 发送/停止按钮无触觉反馈**：performHapticFeedback（与动效维度 quick win 合并）。
5. **P3/M 无语音输入**：系统语音识别（RecognizerIntent）转文字填入输入框；非核心，远期。
6. **P3/S 无字数提示**：输入框 supportingText 显示字符数（超长时 warning 色）。

### quick_wins
- 状态条改可点 chip 直达模型弹层（S）
- 发送/停止加触觉（S）
- "+"号快捷指令菜单（先做 3 个固定模板：继续/描写场景/重置）（M）

---

## 维度 6：流式生成过程与反馈

### 现状
- TTFT 反馈：isGenerating 即显"生成中…"气泡（P1-2）。无打字光标/三点动画（静态文本）。
- 思考块：ReasoningBlock 可折叠，流式期间默认展开（partial+空内容时），完成后跳变问题仍在（P2-26 延后：无按 messageId 记忆展开偏好）。
- 停止：停止按钮→cancel→P0-8 部分落库（本轮系列已修）。停止后无"已中断"视觉标记（agent-2 发现：partial 消息与完整回复不可分辨）。
- 错误：错误行可关闭+重试（本轮已加）；空回显式报错（本轮已加）。
- 群聊：_speakingAgent"某某正在发言…"占位（P1-10）；但多轮之间无轮次进度（第几轮/共几轮）。
- 流式→完成交接：key="streaming" → 真实 key，整棵子树重建闪跳（agent-10 P1）。
- 流式跟随：每 token scrollToItem 硬跳（agent-10 P1）。
- 代码：ChatScreen.kt autoGenerate（216-400）、runAgentRound、streaming item（~748）。

### 对标
- ChatGPT：思考块流式展开+完成后可折叠、停止保留内容、生成中顶栏状态。
- Gemini：thinking chip 动态指示、思考块高度动画。
- Claude：thinking 摘要流式+折叠记忆。

### gaps
1. **P1/M 流式→完成交接闪跳**：streaming 项改用稳定 key（flushPartial 首建后回填 draftMessageId），完成后原地升级不重建（与 agent-10 gap1 同项，合并修）。
2. **P1/S 流式跟随硬跳**：animateScrollToItem + "最后一项可见才跟随"（agent-10 gap2，合并修）。
3. **P1/S partial 消息无「已中断」标记**：msg.partial 且非流式时气泡尾加"⚠ 已中断"error 色标签 + 行内"重新生成/继续"（agent-2 gap4，合并修）。
4. **P2/M 思考块完成跳变 + 无展开记忆**：按 messageId 记展开偏好（VM 级 map），流式期间自动展开、完成后尊重用户上次选择。
5. **P2/S 「生成中…」静态文本**：改三点循环动画（AlphaAnimatable，reduce-motion 时静止）。
6. **P2/M 群聊轮次进度**：runAgentRound 已知 planned.turns，显示"第 N/M 轮 · 某某发言中"。
7. **P3/M 无生成速率实时显示**：statsLine 仅完成后；流式期可选显示 tok/s（低频需求，远期）。

### quick_wins
- 三点循环动画替代静态"生成中…"（S）
- partial 消息「已中断」标签（S）
- 思考块展开偏好记忆（S-M）

---

## 维度 7：会话与模式管理

### 现状（已核实）
- 会话列表：重命名（长按）、归档、级联删除（本轮 P2-12 已加）、新建对话框（标题/模式/角色/策略）。**无搜索、无置顶、无排序选项、无批量操作**（grep 证实）。
- **会话内模式切换缺失**：mode 仅创建时设定（createConversationFull），ChatScreen 只读 conv.mode，无 setMode UI/store 方法（grep 证实）。普通聊天想转角色扮演只能新建。
- 会话内模型/档位/温度：模型弹层齐全（P1 系列已完善）。
- 新对话流程：会话页 FAB → 对话框选模式/角色；角色需先去角色页创建（跨页摩擦，有空态提示引导）。
- 会话统计：loadStatsLine 显示本会话轮数/token（仅文本行）。
- 代码：ChatsScreen.kt、ChatScreen.kt 模型弹层、ConversationRow.mode。

### 对标
- ChatGPT 侧栏：搜索、置顶、归档、文件夹、重命名、删除。
- Gemini：会话搜索、置顶、自动标题（已有 titleAuto）。
- rikkahub：会话内直达模型/参数设置、会话标签。

### gaps
1. **P1/M 无会话搜索**：标题搜索（Room LIKE 查询，DAO 加 searchConversations）；列表顶部搜索框或 FAB 旁图标。
2. **P1/M 会话内无模式切换**：ConversationRow.mode 改起来需要连带处理 characterIds（转 RP 需选角色）；建议模型弹层旁加"模式"入口 → 对话框（模式+角色选择）→ messageStore.setMode（新接口，事务内校验角色绑定）。
3. **P2/S 无置顶**：conversations 加 pinned 列（migration）+ 置顶区 + 排序（置顶>更新时间）。
4. **P2/M 无批量操作**：长按多选 → 批量归档/删除（复用级联删除）。
5. **P3/S 会话卡片信息薄**：加最近一条消息预览（lastMessage 查询）+ 消息数。
6. **P3/M 无会话标签/文件夹**：远期（ChatGPT 式），RP 场景角色即天然标签——可做"按角色筛选会话"。

### quick_wins
- 会话搜索（DAO LIKE + 搜索框）（M）
- 会话卡片加最近消息预览（M）
- 置顶（S-M，含 migration）

---

## 维度 8：上下文与高级功能透明度

### 现状
- 上下文面板：条数/token 估算/逐条预览（position/role/tokens/前 80 字），只读。
- Prompt Inspector：模块 token 列表+截断明细（P1-9 已显示）+最终发送节选（takeLast 6×200 字）+构建时间。
- **世界书命中无可视化**：哪条 entry 被注入、为何命中（关键词/正则/常驻）——完全不可见。ContextBuilder/PromptEngine 内部决策是黑盒。
- **记忆/知识库注入命中无展示**：哪些 memory/knowledge 段落进了本轮 prompt，不可见。
- token 预算：recordBuild 存 budgetTokens/totalTokens，Inspector 有总数，但无"预算条"直观展示、无各模块占比图。
- 上下文手动编辑：无（不能删/重排单条上下文）。
- 前缀缓存：无（rikkahub 卖点；对 xingchiapi 等缓存计费供应商可省钱）。
- 代码：domain/context/ContextBuilder.kt、domain/prompt/（PromptEngine/RoleplayPromptBuilder）、ChatScreen showContext/showInspector。

### 对标
- SillyTavern：context inspector（逐条可删/可编辑）、世界书命中高亮（哪条触发、优先级）、token 预算条。
- rikkahub：前缀缓存命中显示、token 预算 UI、记忆注入可视化。

### gaps
1. **P1/L 世界书命中可视化**：PromptEngine 注入时记录命中详情（entryId/触发关键词/优先级）到 prompt_builds（已有 modulesJson 可扩字段）；Inspector 加"世界书命中"区：每条命中 entry 的标题+触发词+注入 token。RP 用户核心诉求（"为什么角色突然知道这个"）。
2. **P2/M 记忆/知识库注入命中展示**：同上机制，Inspector 加"记忆命中/知识命中"区（factClass/权重/命中段落预览）。
3. **P2/M 无 token 预算条**：Inspector 顶部加预算条（totalTokens/budgetTokens 比例，超支红色），各模块色块占比。
4. **P2/L 上下文手动编辑**：上下文面板逐条加"排除本轮"开关（branch_messages 加 excluded 列或会话级排除表）；ContextBuilder 读取时过滤。高风险高自由，谨慎做（建议先只读+导出）。
5. **P3/L 前缀缓存利用**：stable prompt 前缀（system+角色卡+世界书常驻）排序固定化，配合供应商缓存计费；需要协议层支持（OpenAI prompt_cache_key / Anthropic cache_control），分供应商实现。
6. **P3/S Inspector 入口可发现性**：溢出菜单里"Prompt Inspector"对普通用户费解——改名"生成诊断"或收入"高级"分组（与空态维度合并）。

### quick_wins
- Inspector 加 token 预算条（M）
- 世界书命中记录（先记录后展示，分两步）（L 的第一半）
- Inspector 改名"生成诊断"（S）

---

## 维度 9：角色扮演专属体验

### 现状（已核实）
- 角色卡：字段设计器（类型/注入/可见/AI 可改）、行为规则、专属模型、世界绑定、专属提示词。**无 avatar 展示**（avatarUri 存而未用，agent-2 证实）、**无开场白字段**（grep 证实）。
- **无用户 persona（用户画像）**：grep 证实。用户身份（姓名/设定）无处声明，AI 只能从对话猜。
- **无作者注释/防 OOC 机制**：grep 证实。长对话后角色偏离设定无手段纠正（SillyTavern 有 author's note 每 N 条插入）。
- 群聊：Orchestrator（fixed/round_robin/random/director）+ 发言占位（P1-10）；但编排决策不可见（为什么选它发言）、**重生成不做发言者可见性过滤**（agent-4 审计 13）。
- 世界书：条目/状态/场景/事件管理齐全（P0-6 已加删除确认）；状态"范围"死控件（P2-23 延后）。
- 记忆：事实分类/权重/置顶/搜索（P2-8 已完善）；**PostTurnUpdater 死代码**（agent-11 证实：自动记忆提取从未接线）——记忆全靠手动。
- 关系：维度滑条编辑+历史；卡片 UUID 已改角色名（P2-9）。
- 消息锁定：缺失（agent-4 gap7，关键剧情会被 token 预算裁掉）。
- 代码：characters/、world/、memory/、agents/、domain/orchestrator/、domain/memory/。

### 对标
- SillyTavern：persona（用户画像）、lorebook 命中、author's note（防 OOC，可设插入间隔）、消息标记（bookmark 优先保留）、群聊可见性历史。
- character.ai：开场白（greeting）、建议回复、记忆锚定。
- rikkahub：RP 模式、角色卡完整兼容。

### gaps
1. **P1/M 无用户 persona**：设置加"用户画像"页（姓名/性别/身份/与角色关系，自由文本+结构化字段）；RoleplayPromptBuilder 注入为 system 段（"用户是…"）。RP 基础能力。
2. **P1/M 无开场白**：角色卡加 greeting 字段（编辑器+实体+migration）；新会话选角色后自动插入开场白为用户可见的 AI 首条消息（或建议按钮"让 TA 开场"）。character.ai/SillyTavern 标配。
3. **P1/M 消息锁定**（agent-4 gap7 同项）：关键剧情锚定，裁剪最高保留优先级。
4. **P2/M 无作者注释/防 OOC**：世界书加 category="author_note" 或独立机制：每 N 条消息插入一次系统级提醒（"保持角色设定，不要替用户行动"）；角色卡行为规则已有但注入位置/频率不可控。
5. **P2/M 群聊编排不透明**：发言者选择日志（director 的决策理由/round_robin 的轮次）显示在"某某正在发言"占位或 Inspector；重生成按目标 speakerId 过滤可见历史（修审计 13）。
6. **P2/M PostTurnUpdater 未接线**：自动记忆提取（对话→事实沉淀）是死代码——要么接线（带用户确认的候选队列），要么删除（避免误导）。建议接线为"记忆候选"：生成后提取候选事实，记忆页显示待确认列表。
7. **P2/S 角色头像展示**（agent-2 gap6 同项）：avatarUri → 气泡头像+角色页头像。
8. **P3/S 世界状态"范围"死控件**（P2-23 延后）：补"全局/角色/会话"选项或移除。

### quick_wins
- 角色头像展示（avatarUri 已有数据）（M）
- 作者注释（世界书加一个特殊 category，注入逻辑复用）（M）
- 记忆候选接线 PostTurnUpdater（先只做"提取+待确认列表"）（M）

---

## 维度 10：空状态、新手引导与功能发现

### 现状
- 空态：会话页 EmptyState（图标+文案+新建按钮）、角色/世界/知识库/记忆空态（P2 系列已补文案引导）。**样版不统一**（P3-5 延后：4 种样式）。聊天空态仅文案，无建议提示词。
- 首次引导：无 onboarding。新用户路径：设置→模型提供商→添加供应商（需知道 baseUrl/Key 从哪来）→详情页拉模型→回会话页新建。对小白断裂（"API Key 是什么"无解释）。
- 功能发现：Inspector/上下文面板藏溢出菜单（P1-3 已收）；版本/分支藏长按菜单；普通用户难以发现高级能力。
- 错误引导：错误行有"重试/复制/关闭"（本轮已加）；但错误文案（如"模型未返回内容（协议事件名不匹配…）"）对普通用户太技术化。
- 加载态：全居中 spinner，无骨架屏（agent-10）。
- 代码：各 Screen 空态、SettingsHome.kt、引导路径。

### 对标
- ChatGPT/Gemini：空态建议卡（可点提示词）、首次引导卡片、错误的人话文案+行动按钮。
- rikkahub：首次引导配置供应商（带示例 baseUrl）。

### gaps
1. **P1/M 聊天空态无建议提示词**：按模式给 2-3 个可点 chip（普通："解释一个概念/写邮件/翻译"；RP："（需先选角色）去角色页创建"/"用现有角色开始"；群聊："邀请角色加入"）。点击填入输入框或直接发送。
2. **P1/M 无首次引导**：首次启动（DB 无供应商时）会话页空态直接引导："第 1 步 添加供应商（附主流 baseUrl 示例下拉）→ 第 2 步 拉取模型 → 第 3 步 开始对话"。步骤卡+跳转按钮。
3. **P2/M 错误文案技术化**：ErrorClassifier 输出分两层——用户层（"连接失败了，检查网络或稍后重试"+重试按钮）+ 技术层（保留在"复制"内容里）。"协议事件名不匹配"这类只进复制内容。
4. **P2/S 空态样版不统一**（P3-5 延后）：抽统一 EmptyState 组件（图标+标题+描述+CTA），全站替换。
5. **P2/M 骨架屏**（agent-10 gap7 同项）：替换聊天/会话列表 spinner。
6. **P3/S 高级功能命名**：Inspector→"生成诊断"、上下文面板→"上下文"（已有）、分支→"剧情分支"；溢出菜单加分组标题。

### quick_wins
- 统一 EmptyState 组件（M，一次替换全站）
- 错误文案分层（S-M，ErrorClassifier 改造）
- 聊天空态建议 chip（RP 模式先做"去创建角色"引导）（M）

---

## 维度 11：视觉设计系统与美化（用户重点："太丑太简陋"）

### 现状
- 令牌体系：RColors（深浅画布/表面/文字层级/发丝线/强调色/语义色+onLight 变体+speakerPalette）、RSpacing（4dp 网格）、RRadii（button/card/sheet/input）、RMotion（fast/normal/slow/easing，**大半死令牌**，agent-10）。
- **漂移严重**（P2-6/P3-11 延后）：~80 处魔法数字绕过令牌；design-system.md 与代码全面漂移；气泡圆角 20/6dp 硬编码、底部留白 72/88dp 混用、Markdown 标题字阶硬编码（22/19/17/15/14sp）。
- 配色：强调色已全局生效（P2-1）+ onAccentFor 对比度（P2-2）+ FilterChip 主题化（P2-7）+ 浅色语义色（P2-4）。**基础已打好**。
- 组件精致度问题（抽查结论）：
  - 卡片：全站统一"surface 底+1dp outline 边框"——**扁平、无层次**，无 tonal elevation 变化，密集列表里像表格。
  - 气泡：基础款（agent-2：无分组/无头像/无尾部造型/用户 AI 仅靠底色区分）。
  - 按钮：高度已统一 48dp（P3-4）；但图标风格混杂——**长按菜单用 emoji（✏️🗑🌿）+文字，其余用 Material 图标**，视觉语言割裂。
  - Sheet：无拖拽把手（drag handle）视觉，ModalBottomSheet 默认有但内容顶部无 affordance。
  - 菜单项：TextButton+emoji，非标准 MenuItem 样式。
- 深色模式：画布/表面令牌齐全，气泡投影已关（P3-13）；但深色下卡片边框 10% 发丝线在低端屏可能不可见。
- 品牌层：启动图标=纯色底+无图形（ic_launcher_background=#E05D4B）；无 splash 图形；无空态插画（agent-10：加载全 spinner）；无应用内品牌时刻。
- 参考应用视觉语言：ChatGPT=中性灰+单一强调色+大量留白（克制）；Gemini=蓝紫渐变点缀+圆润；Claude=暖米色纸感+衬线标题（温度感）；lobe-chat=精致卡片+微妙阴影+图标统一。

### 美化专项清单（可直接执行）

#### 11.1 令牌补齐（S-M）
- [ ] 阴影/海拔令牌：RShadow（none/low/card/fab）——深色模式统一 none（P3-13 规则令牌化）
- [ ] 动效令牌消费：所有 tween 传 RMotion.easing；新增 RDuration 别名（fast/normal/slow 已有）；reduce-motion 降级路径（agent-10 gap5）
- [ ] 魔法数字清理（P2-6）：气泡圆角→RRadii.bubble（新增 20/6 双值）、底部留白→RSpacing 统一（88=FAB 区）、MD 标题字阶→RTypography 扩展（h1-h6 映射）
- [ ] 图标语言统一：**废弃菜单 emoji**，改 Material 图标（Edit/Delete/PublicBranch/History/Add…）+文字

#### 11.2 组件升级（M）
- [ ] 卡片系统：三级层次——L1 页面底（canvas）/L2 内容卡（surface+发丝线，现状）/L3 强调卡（surfaceVariant 或 accent 16% 底）；圆角统一 RRadii.card；L3 用于"当前数据/测试结果"等需要突出的卡
- [ ] 气泡系统：分组间距（同组 8dp/跨组 20dp，agent-2）、头像位（28dp 圆，avatarUri 优先/色点回退）、旁白/系统消息专属样式（居中窄条/斜体/左边线）、用户气泡可选渐变（accent→accentDim）
- [ ] 菜单系统：ModalBottomSheet 加顶部拖拽把手+标题行；菜单项改标准样式（图标+文字+右箭头可选），危险项 error 色已有
- [ ] 按钮系统：FilledIconButton 已有；TextButton 菜单行改 MenuItem 风格（全宽+图标+48dp 高）
- [ ] Chip 系统：FilterChip 已主题化；补 selected 态图标（✓）增强可感知性

#### 11.3 页面级美化（M-L）
- [ ] **聊天页**（核心）：气泡分组+头像+日期分隔（agent-2）→ 顶栏模型 chip 精致化（图标+名字+▾）→ 输入栏卡片化（当前 Surface 顶圆角已有，加聚焦态边框动画）→ 空态建议卡 → 骨架屏
- [ ] 设置首页：分组卡（当前 EntryRow 平铺）改"分组标题+卡片列表"，图标 tint 统一 accent；版本/关于信息 footer
- [ ] 统计页：图表精修（P3-1 排序/裁切、P3-2 维度标识、P3-3 千分位/时长换算）+ 概览卡用 L3 强调卡
- [ ] 角色/世界页：卡片加头像/图标首字母色块（当前纯文字卡片很素）
- [ ] 供应商页：协议 chip 已主题化；Key 掩码显示精致化（等宽字体）

#### 11.4 品牌层（M）
- [ ] 启动图标：纯色底→图形化（对话气泡+星光/面具意象，RP 属性）；自适应图标（foreground/background 分层）
- [ ] Splash：品牌色背景+图形居中（API 31+ 原生 splash screen API，配合 P3-17 防白闪）
- [ ] 空态插画：统一线性插画风格（图标放大+accent 点缀），配合统一 EmptyState 组件
- [ ] 应用内品牌时刻：关于页/启动页一句话品牌语（可选）

#### 11.5 深色模式质检（S）
- [ ] 真机深色截图核查：发丝线边框可见性（低端屏）、accent 在深底的对比度（8 色逐一）、图片/代码块边界
- [ ] 深色下阴影全关已做（P3-13）；补：深色下输入框聚焦态、Sheet 遮罩透明度核查

### gaps（汇总）
1. **P1/L 视觉打磨专项**（上述 11.1-11.5 全清单）：用户核心诉求"太丑太简陋"。建议分三阶段：阶段 1=令牌补齐+图标统一+卡片三级（S-M，观感提升最大）；阶段 2=聊天气泡系统+页面级（M）；阶段 3=品牌层+深色质检（M）。
2. **P2/M 菜单 emoji 图标割裂**：11.1 最后一项，单独做也值（S）。
3. **P2/M 设计文档漂移**（P3-11 延后）：以代码为准回写 design-system.md，随阶段 1 一起做（令牌定稿后写）。
4. **P3/M 无插画/品牌图形**：11.4。

### quick_wins
- 菜单 emoji→Material 图标（S，一次 sed 级替换）
- 卡片 L3 强调卡应用到"当前数据/测试结果"（S）
- 所有 tween 补 RMotion.easing（S，4 行）
- 设置首页图标 tint 统一 accent（S）

---

# Part C · 整合优先级路线图

## 已完成（本轮系列，构建+90/90 单测）
P0 全收口（导入确认/删除确认/供应商删除入口/流式持久化）→ P1 全 41 项 → P2 高价值 17 项 → P3 快赢 17 项 → 聊天交互批次（编辑重发/错误重试/回到底部/防空回）→ P0 快修 5 处（插入死 bug/AI 编辑语义/删除确认/警示语/VM 防御）。

## 批次 1 · 正确性与稳定性（P0/P1 bug 簇，建议先做）
| 项 | 来源维度 | 工作量 |
|---|---|---|
| 流式→完成交接稳定 key + 平滑跟随 | 动效/流式 | M |
| 图片降采样/Coil（OOM） | 性能 | S-M |
| OkHttp 连接复用（TTFT） | 性能 | S |
| 刷新/上下文 N+1 查询（JOIN 投影） | 性能 | M |
| 全局崩溃兜底 + VM 错误态 | 性能 | M |
| 用户消息可选中复制 | 消息展示 | S |
| 流式气泡身份（_streamingSpeaker） | 消息展示 | S |
| partial「已中断」标记 | 消息展示/流式 | S |
| 删除撤销记分支（切分支不错位） | 消息生命周期 | S |
| 重新生成流式化+落库+stats | 消息生命周期 | M |

## 批次 2 · RP 核心能力（用户价值最高）
| 项 | 来源维度 | 工作量 |
|---|---|---|
| 继续生成 | 消息生命周期 | M |
| 消息锁定（关键剧情锚定） | 消息生命周期/RP | M |
| 用户 persona | RP | M |
| 角色开场白 | RP | M |
| 世界书命中可视化（记录→展示两步） | 上下文 | L |
| 会话搜索 | 会话管理 | M |
| 会话内模式切换 | 会话管理 | M |
| 作者注释/防 OOC | RP | M |
| 记忆候选接线（PostTurnUpdater） | RP | M |
| 常驻消息动作行 | 消息展示 | M |

## 批次 3 · 视觉打磨专项（"太丑太简陋"正面回答）
按 11.1→11.2→11.3→11.4→11.5 三阶段执行（令牌+图标统一→气泡/卡片系统→页面级→品牌层→深色质检）。阶段 1 性价比最高，建议先做。

## 批次 4 · 体验补全与打磨
首次引导、空态建议卡、骨架屏、统一 EmptyState、动效全套（进入动画/触觉/reduce-motion/底栏过渡）、日期分隔、消息分组、置顶、批量操作、错误文案分层、统计精修、Inspector 预算条、记忆/知识命中展示、提示词库、附件。

## 执行建议
1. 批次 1 与批次 2 可交叉（都是代码层，每批构建+单测+真机验证）。
2. 批次 3 阶段 1 可插入任何间隙（改动小、观感收益大）。
3. 每批次结束出 APK 卡片交付（用户约定）。
4. 视觉类验证：adb screencap + VL 子代理（当前无 VL 模型，待 modelscope 恢复 Qwen-VL 或用户截图反馈）。