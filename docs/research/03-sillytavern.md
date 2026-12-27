# SillyTavern 深度研究报告 —— 角色扮演 AI 聊天功能标杆分析

> 研究时间：2026-12-27｜研究者：r-st（子代理）
> **证据等级说明**：
> - 【源码】= 直接读取 SillyTavern release 分支 v1.20.1 源码（raw.githubusercontent.com 可通；api.github.com 403 限流，未用）
> - 【知识】= 基于既有知识，未在本次源码中直接核对
> 本次共抓取并 grep 了 20+ 个源码文件（script.js 520KB、world-info.js 279KB、openai.js 349KB、index.html 746KB、group-chats.js 93KB、bookmarks.js、chats.js 前后端、characters.js 后端、textgen-settings.js、PromptManager.js、itemized-prompts.js、constants.js、personas.js、power-user.js、tokenizers.js、preset-manager.js、RossAscends-mods.js、slash-commands.js 等）。

---

## 0. 总览

SillyTavern（ST）是 Node 服务端 + jQuery 前端单体，**所有状态以聊天文件（JSONL）为中心**：一条聊天 = 一个 .jsonl 文件，第 1 行是 header（chat_metadata），之后每行一条消息。分支/检查点靠**整文件复制**，消息多版本靠**消息内联数组（swipes）**。它没有数据库、没有版本链，但用最简单的结构撑起了极高的交互完成度，且整个社区生态（角色卡 PNG、世界书 JSON、正则脚本、预设）都围绕这套格式。

---

## 1. 消息管理【源码】

### 1.1 消息对象结构（public/script.js）
```
{
  name, is_user, is_system, send_date,
  mes,                              // 当前正文（= swipes[swipe_id]）
  swipe_id, swipes: [], swipe_info: [],
  gen_started, gen_finished, title,
  force_avatar,                     // 锁定头像
  extra: {
    api, model,                     // 生成来源
    reasoning, reasoning_duration, reasoning_signature,  // 思考块
    token_count, bias, isSmallSys,  // token 计数 / 消息偏置 / 小系统消息
    inline_image, media_index,      // 媒体
    gen_id,                         // 群聊批次 id（重生成定位）
    branches: [],                   // 指向分支聊天文件名
    bookmark_link,                  // 指向检查点聊天文件名
  }
}
```

### 1.2 swipes（替代回复/多版本）
- **只对 AI 消息建立**：`ensureSwipes()` 明确排除 `is_user` 与 `isSmallSys`（script.js:7060 附近）。
- `swipes[]` 是文本数组，`swipe_id` 是激活指针；`swipe_info[i] = {send_date, gen_started, gen_finished, extra}`，**每个 swipe 携带独立元数据**（model、reasoning、token_count 等），token_count/reasoning 在保存 swipe 元数据时被单独摘出（script.js:7049-7060）。
- 左右箭头切换；移动端 `swiped-left/right` 手势（RossAscends-mods.js:910+，lib/swiped-events.js）；滑到最右再滑 = overswipe 生成新 swipe，行为可配（constants.js OVERSWIPE_BEHAVIOR: none/loop/pristine_greeting）。
- 编辑当前 swipe 直接写回 `swipes[swipe_id]`（syncSwipeToMes），**编辑不产生新版本、无编辑历史**（编辑历史需扩展实现，核心没有）。

### 1.3 继续/重新生成/替代
- 生成类型共 6 种（constants.js GENERATION_TYPE_TRIGGERS）：`normal / continue / impersonate / swipe / regenerate / quiet`。
- **continue**：`Generate('continue')`；Chat Completion 用可配置 nudge，默认 `[Continue your last message without repeating its original content.]`（openai.js:112）；Text Completion 直接以原消息为前缀续写；最后一条是用户消息也能续写（getStoppingStrings 分支，script.js:3170）。流式期间原地更新该消息。
- **impersonation（角色代写）**：可配置提示词，默认 `[Write your next reply from the point of view of {{user}}, using the chat history so far as a guideline for the writing style of {{user}}. Don't write as {{char}} or system. Don't describe actions of {{char}}.]`（openai.js:106）。**结果流入输入框草稿，不直接发送**（script.js:3764 onStartStreaming 只清空/填充 textarea），用户可改后手动发。

### 1.4 检查点（Checkpoints）与分支（Branch）——重点
两者都在 bookmarks.js，机制同源：
- **检查点**（`createNewBookmark`）：把 `chat[0..mesId]` structuredClone 复制成一个**新聊天文件**；原消息 `extra.bookmark_link = 新文件名`，消息旁显示旗子图标；新文件 `chat_metadata.main_chat = 父聊天名` + `integrity: uuidv4()`。点旗子跳入检查点聊天，`/checkpoint-exit` 返回。斜杠命令全套：`/checkpoint-create|-go|-exit|-parent|-get|-list`。
- **分支**（`createBranch(mesId, {swipeId})`）：同样整文件复制（命名 `<聊天> - Branch #N`），但**立即跳入新聊天**，并把新文件名 push 进原消息 `extra.branches[]`。**可以指定从某个 swipe 分叉**（先 syncSwipeToMes 把该 swipe 固化为 mes 再快照）。
- 官方扩展 **Timelines** 读取 `extra.branches` 把整棵分支树画成时间线图【知识：扩展机制，源码注释 "Export is used by Timelines extension. Do not remove."（bookmarks.js:197）证实接口存在】。
- **删除不可撤销**：无软删；检查点是唯一的"后悔药"。

### 1.5 移动/删除/批量
- 消息移动：**仅相邻交换**（mes_edit_down/up 按钮 → `messageEditMove(sourceId, targetId)` 校验 `|差|===1`，script.js:8749）；无任意拖拽重排。
- 删除：单条删除 + 删除最后一条；**无内置批量消息操作**。范围操作靠斜杠命令（/cut、/hide、/unhide 支持范围参数）【源码核对 /hide /unhide（slash-commands.js:1838/1861）；/cut 为知识级】。
- 角色列表有 bulk-edit（bulk-edit.js），那是批量删角色，不是消息。

### 1.6 单消息 include/exclude（隐藏）
- 眼睛按钮 `.mes_hide`（index.html:7529 "Exclude message from prompts"）→ `hideChatMessageRange(start, end, unhide)` 把 `message.is_system = true`（scripts/chats.js:2272+），支持**范围隐藏**；构建 prompt 时跳过 is_system 消息。
- `IGNORE_SYMBOL`（constants.js）：临时排除消息但保留在 chat 数组里，专门用于**不扰动世界书计时效果**的排除。
- 用户消息还有 `extra.bias`（Message Bias）：往该消息前注入固定短语（如 "(OOC: ...)"）。

---

## 2. 上下文控制【源码】

### 2.1 拼接顺序
- **Text Completion**：Story String 模板（可自定义字段与顺序，power_user.context）拼装 `description / personality / persona / scenario / system / wiBefore / wiAfter / mesExamples / 前后锚点`（script.js:4907-4935）。Story string 整体可放顶部或作为 IN_CHAT 深度注入（story_string_position + story_string_depth/role）。
- **Chat Completion**：PromptManager 管理有序步骤表（PromptManager.js）：内置标识符 `main / nsfw / jailbreak / enhanceDefinitions` + 来源块 `charDescription / charPersonality / scenario / personaDescription / worldInfoBefore / worldInfoAfter` + chatHistory；每步可开关、可拖拽排序；**每个角色可有自己的 promptOrder**（character_id 维度）或全局策略。
- **深度注入统一机制**：`setExtensionPrompt(id, text, IN_CHAT, depth, role)` —— 角色卡 depth_prompt、作者注（position/depth/role）、/inject、世界书深度条目、story string 全走这一条路。
- **WI outlets**（position=7 + outletName）：条目注入到命名槽位，由任何占位该槽的模板消费（world-info position 枚举 0-7，script.js:4880）。

### 2.2 Token 计数与预算
- 计数走后端 tokenizer 端点（/api/tokenizers/{gpt2|openai|llama|mistral|yaRN…}/encode，tokenizers.js:68+）；消息级显示需开 `message_token_count_enabled`（存 extra.token_count）；UI 明示"估算"。
- 预算：`openai_max_context`（总上下文）× `amount_gen`（响应预留）；世界书预算默认 **上下文的 25%**（world_info_budget=25，可加绝对上限 budget_cap，条目可 ignoreBudget）。
- PromptManager 有 token 阈值告警：warning 1500 / danger 500（PromptManager.js:335-336）。

### 2.3 Prompt Itemization（提示词检查器）
- 生成时把每块 prompt 内容 + token 数记为 itemizedPrompts（openai.js itemizePrompt）；**按 chatId 存 IndexedDB**（localforage 库 `SillyTavern_Prompts`，itemized-prompts.js:16），与聊天文件分离。
- 点消息 → "View prompt" 弹窗：完整 raw prompt 树 + 每块 token 数 + 差异对比 + 文本替换预览。
- `Generate(..., dryRun)`（script.js:4472）：只组装不发送，供检查。

---

## 3. 世界书 / Lorebook【源码】(world-info.js)

### 3.1 条目字段全集（newWorldInfoEntryDefinition，共 39 项，world-info.js:4348+）
| 字段 | 说明 |
|---|---|
| key[] / keysecondary[] | 主/副关键词；selectiveLogic 决定副词逻辑（AND_ANY 默认 / NOT_ALL / NOT_ANY / AND_ALL） |
| comment / content | 标题（可选 memo）/ 注入文本 |
| constant | 常驻（不靠关键词，总是激活） |
| vectorized | 向量检索（Smart Context）激活 |
| selective | 副词逻辑开关 |
| order / position / depth / role | 插入优先级 / 位置（0↑Char 1↓Char 2↑AN 3↓AN 4@Depth 5↑EM 6↓EM 7Outlet）/ 深度 / 角色(system/user/assistant) |
| probability + useProbability | 激活概率 %（掷骰） |
| group + groupOverride + groupWeight + useGroupScoring | 同名组互斥按权重选一 |
| recursive 双向控制 | excludeRecursion（自己不被别的条目扫出）/ preventRecursion（自己扫出的不再引发递归）/ delayUntilRecursion（第 N 轮递归才激活） |
| scanDepth / caseSensitive / matchWholeWords | 条目级覆盖全局扫描参数 |
| match{Persona,CharacterDescription,CharacterPersonality,CharacterDepthPrompt,Scenario,CreatorNotes} | **6 类卡片文本也可作为扫描源**触发条目 |
| sticky / cooldown / delay | 计时效果：命中后驻留 N 条 / 冷却 N 条 / 延迟 N 条 |
| triggers[] | 按生成类型触发（normal/continue/impersonate/swipe/regenerate/quiet） |
| automationId | 激活时触发扩展脚本 |
| ignoreBudget / disable | 逃逸预算 / 停用 |
| characterFilter | 只对指定角色生效 |

### 3.2 运行时机制
- 扫描：最近 N 条消息（scan_depth 全局默认+条目覆盖）拼成扫描文本；递归最多 `world_info_max_recursion_steps`。
- 预算：默认上下文 25%（world_info_budget），可设绝对 cap；min_activations 强制至少激活 N 个（可限定搜索深度）。
- 计时状态（sticky/cooldown 进度）存在 **chat_metadata.timed**，跨重开保留。
- 挂载层级：全局 WI + 聊天绑定 WI + 角色卡内嵌 character_book，多本同时生效；世界书文件格式 `{entries: {uid: {...}}}`。

---

## 4. 角色卡【源码】(src/endpoints/characters.js)

### 4.1 字段全集（V2 `chara_card_v2` / V3 `chara_card_v3`，characters.js:604-640）
- 基础：`name / description / personality / scenario / first_mes / mes_example`
- V2 扩展：`creator_notes / system_prompt / post_history_instructions / tags / creator / character_version / alternate_greetings[]`
- `character_book`：内嵌世界书（含 entries 全字段，characterFilter 映射）
- extensions：`talkativeness(默认0.5) / fav / world(绑定世界书名) / depth_prompt{prompt, depth(默认4), role(默认system)}`
- V3：`group_only_greetings[]`（群聊专用开场白）【源码确认导入侧存在字段处理】
- 载体：PNG 隐写 chunk + 裸 JSON。

### 4.2 关键交互
- alternate_greetings 每条可上移/删除（script.js:10153），开场时左右滑切换选择。
- **聊天级覆盖**：`chat_metadata.scenario / mes_example / system_prompt / persona` 可在不改角色卡的情况下覆盖对应字段（含"消息示例"的会话内改写）。
- post_history_instructions（越狱/POMPT 尾注）作为独立步骤参与 Chat Completion 顺序表（jailbreak）。

---

## 5. 群聊与多角色【源码】(group-chats.js)

- **发言顺序策略** `activation_strategy`：`NATURAL(0) / LIST(1) / MANUAL(2) / POOLED(3)`。
  - NATURAL = **提及检测 + talkativeness 掷骰**：输入或最后一条消息里出现成员名 → 激活；其余成员按 `talkativeness`（0~1，默认 0.5）与随机数比较决定是否插话；默认禁止上一位发言者连说（allow_self_responses 可放开）。
- **自动导演（auto mode）**：定时器每 `auto_mode_delay` 秒（默认 5）触发 `groupChatAutoModeWorker → generateGroupWrapper(true,'auto')`，由 AI 决定谁接话；每角色注入 nudge `[Write the next reply only as {{char}}.]`（openai.js:116 group_nudge_prompt）。
- **generation_mode**：`SWAP(0 顶替回复) / APPEND(1 以新角色身份加入聊天) / APPEND_DISABLED(2)`。
- **群隐藏背景**：成员可 mute（disabled_members）+ `hideMutedSprites` 隐藏立绘；**单条群消息可眼睛隐藏（is_system）从 prompt 剔除**——群聊里"隐藏背景设定消息"靠这个。
- 群数据：groups.json（成员、策略、允许自答、自动模式延迟）；群聊天文件与单人聊天同构（chats.js 后端 groupChats 目录）。

---

## 6. 生成控制【源码】

- **Text Completion 采样器全集**（textgen-settings.js，OOBA 默认顺序 21 项）：rep_pen、presence/frequency penalty、DRY（乘数/基准/允许长度/惩罚区间——反重复采样器）、temp、dynatemp（动态温度）、quadratic、top_n_sigma、top_k、top_p、typical_p、epsilon/eta_cutoff、tfs、top_a、min_p、adaptive_p、mirostat、xtc、encoder_rep、no_repeat_ngram、smoothing_factor/curve；**采样器顺序可调**（每 API 有默认序）；CFG（guidance scale + negative prompt + 负提示拼接方式/深度）。
- **Chat Completion**：temperature / top_p / freq+presence penalty / max_context / max_tokens / assistant_prefill / send_if_empty / squash_system_messages / names_behavior / wrap_in_quotes / 各类专用 prompt（continue nudge、impersonation、group nudge、new chat、new group chat、new example）。
- **bias_presets**：按消息名（用户/某角色）注入短语偏置。
- **dry run**：`Generate(type, opts, dryRun)` 只组装 prompt 不发送（script.js:4472 注释原文 "Whether to actually generate a message or just assemble the prompt"）。
- 中断/停止、流式重绘、reasoning（思考块）流式续写（reasoning.js PromptReasoning，continue 可从 reasoning 前缀续）。
- 预设体系（preset-manager.js）：**按 API 分文件存整套参数预设**，社区预设可导入；含 instruct 模板与 reasoning 模板。

---

## 7. 数据模型：版本与分支是怎么存的（重点对比）

### 7.1 聊天文件结构【源码】
```
<聊天名>.jsonl（每行一个 JSON）
第 1 行 header: { chat_metadata: {...}, user_name, character_name }
第 2..n 行:     消息对象（见 1.1）
chat_metadata 常见键: note_prompt/note_interval/note_position/note_depth/note_role（作者注）、
  persona、scenario、mes_example、system_prompt（会话级覆盖）、timed（WI 计时状态）、
  script_injects、attachments、tainted、integrity、main_chat（检查点父聊天）、chat_id_hash、cfg_negative_*
```
- 保存：整文件重写 POST /api/chats/save；大聊天可压缩（compressRequest）。
- 消息 id = **数组下标**，无全局 id。

### 7.2 版本（多版本回复）怎么存
- **swipes = 消息内联数组**：`swipes[i]` 即第 i 个版本全文，`swipe_id` 是激活指针，`swipe_info[i]` 存该版本元数据（send_date/model/reasoning/token_count）。
- 只覆盖 AI 消息；用户消息无多版本；编辑一律原地覆写，**无编辑历史、无版本链**。

### 7.3 分支/检查点怎么存
- **整文件复制**：新 .jsonl 包含 `chat[0..fork点]` 的克隆；父子关系存两处：子文件 `chat_metadata.main_chat = 父聊天名`；父文件对应消息 `extra.branches[] / extra.bookmark_link = 子文件名`。
- 复制后两份完全独立：父聊天后续修改不回流，子聊天也不回写；**无共享消息、无位置锁定、无软删**。
- Timelines 扩展扫全部消息的 `extra.branches` 拼出树状图。

### 7.4 与我们模型（message_versions + branch_messages）的对比
| 维度 | ST | 我们（schema.sql v1） |
|---|---|---|
| 版本存储 | 消息内联 swipes[] 数组，无 id | message_versions 独立表 + parent_version_id 链 |
| 版本元数据 | swipe_info[i].extra（model/reasoning/token） | params_json / metadata_json / model_config_id ✅等价 |
| 激活指针 | swipe_id（存在消息里，全聊天唯一激活） | branch_messages.version_id pin（**分支级**，同消息可在不同分支 pin 不同版本 ✅更强） |
| 用户消息多版本 | ❌ 无 | ✅ 天然支持（source=user_edit） |
| 编辑历史 | ❌ 无（原地覆写） | ✅ 版本链保留 |
| 分支 | 整文件复制，空间 O(前缀×分支数)，无共享 | branches+branch_messages 投影，O(增量)，可撤销 ✅更强 |
| 软删/撤销 | ❌ 真删（检查点是唯一后悔药） | deleted 标记 ✅更强 |
| 消息身份稳定性 | 下标随增删漂移，外部引用脆弱 | 稳定 UUID ✅更强 |
| 格式生态 | JSONL 人可读、全社区工具兼容 | 需自建导入导出映射 ⚠️ |
| swipe 交互语义 | 版本=swipe，左右滑即切换， overswipe 生成新版本 | 有版本但**缺这层交互壳** ⚠️ |
| 并列版本语义 | swipes 天然并列 | parent_version_id 是线性链，**并列版本（swipe 组）需约定** ⚠️ |

**结论**：数据模型上我们全面优于 ST（版本链/分支隔离/软删/稳定 id）；真正该从 ST 拿的是 **交互语义与格式兼容**：swipe 手势壳、检查点入口 UX、Timelines 式分支树、以及 ST 生态格式（角色卡/世界书）的导入映射。

---

## 8. 能力对照表（ST 能力 | 我们的现状 | 借鉴方式 | 数据支撑需求）

| # | ST 能力 | 我们的现状 | 借鉴方式 | 数据支撑需求 |
|---|---|---|---|---|
| 1 | swipe 左右滑切替代回复 + overswipe 新建 | message_versions 已有，无 swipe 交互壳 | 把版本切换包装成"左右滑 + 计数 3/7"组件；滑到末尾再滑 = 生成新版本；版本元数据展示（模型/token） | **需给 message_versions 增加并列组语义**（见 §9-G1）；UI 级手势 |
| 2 | continue 续写（nudge 可配置，用户消息也可续） | 未实现 | 生成入口加"继续"；预置可编辑 nudge 文案 | 无 schema 变更；生成任务类型加 continue |
| 3 | impersonation 代写（结果进草稿框） | 未实现 | "以我身份写"按钮；结果填输入框不直发 | 无 schema 变更 |
| 4 | 单消息隐藏/恢复（眼睛，范围隐藏） | 无（上下文按 agent visibility 过滤，但无消息级开关） | 消息长按菜单加"在上下文中隐藏/恢复" | **branch_messages 加 hidden 标志**（或 message_flags），ContextBuilder 过滤（§9-G2） |
| 5 | 检查点/分支 + 旗子入口 + 分支树图 | branches 模型已有，UI 仅"从此处继续" | 分支入口做成消息菜单"从此分叉/打检查点"；分支列表页 + 树状可视化（对齐 Timelines） | 无 schema 变更（fork_message_id 已表达）；可选 branches 加 label 字段 |
| 6 | 世界书核心（关键词+副词逻辑+常驻+优先级+递归+深度注入+25%预算+概率） | worldbook_entries 有 keywords/regex/优先级/常驻/递归/预算；**激活条件 JSON 未实现**（STATUS 自认） | 先落"关键词/正则+常驻+order+预算"闭环；副词逻辑、递归控制、深度注入二期 | **补字段**（§9-G3）；激活运行时状态表（§9-G4） |
| 7 | WI 计时效果 sticky/cooldown/delay | 无 | 高级项二期 | 条目加 3 字段 + 会话级计数状态（§9-G4） |
| 8 | 角色卡 V2/V3 导入（alternate_greetings/depth_prompt/character_book/group_only_greetings） | 自研 field_key 动态字段，无 ST 映射 | 写导入映射器：ST 卡 → characters + character_fields + worldbook_entries | **字段映射约定**（§9-G5）；character_book → 建 world + 关联 |
| 9 | 聊天级覆盖（scenario/mes_example/system_prompt/persona） | 无 | 会话设置里加"覆盖角色卡字段" | **conversations 或会话元数据加覆盖字段**（§9-G6） |
| 10 | 群聊发言策略（提及+talkativeness/顺序/手动/自动导演 nudge） | Orchestrator 有固定/轮流/随机/导演选人 | 每角色加 talkativeness 权重（0~1）进随机策略；导演模式提示词模板化 | agents.scheduling_json 可承载，无硬 schema 变更 |
| 11 | 群消息隐藏（隐藏背景设定消息） | 无 | 同 #4 | 同 #4 |
| 12 | Prompt Itemization 查看器（每块内容+token+diff） | prompt_builds 审计表已有（含 budget/truncations，**比 ST 强**） | 补"查看本次构建"UI：树状展示 + 每模块 token | 无 schema 变更（prompt_builds.final_messages_json 已够） |
| 13 | 消息级 token 计数徽标 | 无（估算仅启发式已知问题） | 气泡角标显示估算 token | 无 schema 变更（可存 metadata_json） |
| 14 | 采样器全集（21 项+DRY+CFG+顺序） | model_configs.params_json 自由 JSON，UI 仅温度/思考档 | 高级面板分期：一期 temp/top_p/max_tokens/penalties；二期 DRY/xtc/cfg | 无 schema 变更（params_json） |
| 15 | 预设体系（按 API 整套参数预设 + 社区导入） | prompt_presets（模块）+ gen_params 散置 | 参数预设对象化：可保存/切换/导入 JSON | 建议 params 预设表或 prompt_presets 扩展 |
| 16 | 作者注 + /inject 深度注入（会话级动态注入） | 无会话级注入存储 | "会话便签"（位置/深度/角色可调） | **会话级注入表**（§9-G7） |
| 17 | 检查点即"后悔药"（删除不可逆） | 软删+撤销 ✅更强 | 无需借鉴；文档里明确优势 | — |
| 18 | 斜杠命令体系（/cut /hide /genraw /impersonate…） | 无 | 低优先；移动端用菜单手势替代 | — |
| 19 | 深度注入统一机制（setExtensionPrompt IN_CHAT depth+role） | RoleplayPromptBuilder 模块化组装，无深度注入概念 | PromptEngine 模块支持"注入深度"属性 | 模块结构加 depth/role 字段 |
| 20 | JSONL 格式生态（卡片/世界书/正则社区资产） | 自研 schema | 导入/导出双向映射器（角色卡 PNG/JSON、世界书 JSON） | §9-G5 映射约定 |

---

## 9. 我们的数据模型缺口清单（按优先级）

- **G1（高）swipe 并列版本语义**：message_versions.parent_version_id 目前是线性链。ST 的 swipe = 同一基线的并列版本 + 激活指针。建议约定：**同一 message 的多个版本 parent_version_id 指向同一基线版本 = 一个 swipe 组**（树形即可表达，无需新列）；激活已由 branch_messages.version_id 承担。需在导入/生成逻辑里落实"新 swipe 的 parent = 当前激活版本的 parent"。
- **G2（高）消息级 include/exclude**：branch_messages 缺 hidden（或 flags）列；ContextBuilder 按 branch 过滤。注意 ST 用 IGNORE_SYMBOL 保住 WI 计时的教训：**隐藏要区分"从上下文剔除"与"从存在中剔除"**。
- **G3（高）世界书字段缺口**：selectiveLogic（副词逻辑）、position/depth/role（注入位置）、probability、group/groupWeight 互斥、ignoreBudget、条目级 scanDepth/caseSensitive、vectorized、triggers。现 schema 有 keywords/regex/always_active/priority/recursive/token_budget，够一期；上述进二期。
- **G4（中）世界书运行时状态**：sticky/cooldown 计数是**会话级**状态（ST 存 chat_metadata.timed）。我们建议新增 conversation 级 WI 激活状态表（entry_id、activated_at 消息定位、剩余计数），或复用 world_states(scope=conversation:<id>)。
- **G5（中）ST 生态字段映射**：characters/character_fields 需要约定 field_key 映射：description/personality/scenario/first_mes/mes_example/creator_notes/system_prompt/post_history_instructions/alternate_greetings（建议一字段存 JSON 数组）/depth_prompt（prompt+depth+role）/talkativeness/group_only_greetings；character_book → 自动建 world + characters.world_id 关联。
- **G6（中）会话级覆盖**：conversations 需要能覆盖角色卡 scenario/示例/system_prompt/persona 的位置（新增 conversation_overrides 或复用 metadata_json 类列）。
- **G7（低）会话级动态注入**：作者注/自定义注入（文本+position+depth+role）需要存储位；可并入 prompt_presets 模块 + conversations 的动态模块表。
- **G8（低）消息附件约定**：消息内嵌文件/图片的 metadata_json 结构约定（ST 是 extra.type=file + extra.files[]）。

---

## 10. 移动端取舍建议

- **直接借鉴（低成本高收益）**：#1 swipe 手势壳、#2 continue、#3 代写、#4 消息隐藏、#5 分支入口+树图、#12/#13 Inspector 与 token 徽标（数据已有）。
- **需重设计**：ST 的整文件复制分支在移动端（存储+不可撤销）不如我们现有模型——把"检查点"降级为 branches 的 UI 入口；世界书 39 字段移动端默认折叠，只暴露关键词/内容/常驻/优先级。
- **仅高级用户面板**：PromptManager 拖拽排序、21 项采样器、正则扩展、斜杠命令、DRY/xtc/cfg。
- **不必抄（我们已更强）**：版本链、分支隔离、软删撤销、prompt_builds 审计（ST 的 itemized 存 IndexedDB 且无预算/截断记录）。
- **移动端特别注意**：ST 的移动适配靠 swiped-events 手势（左右滑=swipe）+ isMobile 分支（itemized-prompts.js 引 isMobile 调整弹窗）；我们的 Compose 可原生手势优先，swipe 计数器要做成常显角标（ST 在移动端隐藏箭头只留手势与计数）。

---

## 附：本次核对的关键源码位置

| 主题 | 文件:位置 |
|---|---|
| swipes 数据结构与元数据 | public/script.js:7010-7130（swipe_info 构造）、ensureSwipes:7106 |
| continue / impersonate 类型 | script.js:3764-3800、4602；openai.js:106/112（两条默认提示词） |
| 检查点/分支 | public/scripts/bookmarks.js:183-341（getBranchChatSnapshot/createBranch/createNewBookmark） |
| 消息隐藏 | public/scripts/chats.js:2272-2310（hideChatMessageRange→is_system） |
| 消息移动 | script.js:8749（messageEditMove 相邻交换） |
| 世界书字段全集 | public/scripts/world-info.js:4348-4386（newWorldInfoEntryDefinition） |
| 世界书位置枚举 | world-info.js:865-875（position 0-7 含 outlet） |
| 预算/递归参数 | world-info.js:80-92 |
| PromptManager 顺序表 | public/scripts/PromptManager.js:295-345 |
| Itemized Prompts 存储 | public/scripts/itemized-prompts.js:16-50（IndexedDB per chatId） |
| 生成参数/采样器 | public/scripts/textgen-settings.js:60-180 |
| 群聊策略 | public/scripts/group-chats.js:129-137（策略枚举）、activateNaturalOrder:1370+、autoModeWorker:1496 |
| 角色卡字段 | src/endpoints/characters.js:595-640（V2 字段 set 清单） |
| 聊天文件保存 | script.js:7636-7700（saveChat header+JSONL）；src/endpoints/chats.js（jsonl 校验/备份） |
| 生成类型/dryRun | script.js:4472（Generate 签名）；constants.js:63-70（六种触发） |
