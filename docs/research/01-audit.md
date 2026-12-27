# R-AUDIT：项目现状 vs 总任务书差距审计

> 生成：2026-12-27（r-audit 子代理，只读研究 + 本报告写入）。
> 对象：`/root/Qwen4`（RoleplayAI，`ai.roleplay`，Kotlin + Compose + Room v9）。
> 依据：`docs/MASTER_TASKS.md`（总任务表）+ `docs/HANDOFF.md` + 源码逐文件核对（文件:行号均可复查）。
> 严重度：P0=阻塞目标能力落地/数据风险；P1=核心体验差距；P2=重要可分期；P3=打磨项。
> 工作量：S<1天 / M=1–3天 / L>3天（含单测，不含真机验证）。
> 状态标注「待验证」= 未在本轮构建/真机复核，仅代码静态结论。

## 0. 总览结论

底座扎实（五表消息系统/四协议适配器/90 单测/迁移链完整），但总任务书的八大新任务（T-UNIMsg/T-RENDER/T-FOLDSYS/T-CONFARCH/T-TOOLS/T-VIS2/T-PERF/T-A11Y）中，**数据侧几乎全部没有承载结构**：metadataJson 只存了 reasoning/partial/stats 三个键，内容块/工具事件/附件/折叠/上下文排除五类目标能力在数据库层零支撑；工具生态领域层为 0 代码；交互层是 ModalBottomSheet 全家桶；设置层无统一继承解析器且会话级 promptPresetId 是死数据。**T-CONFARCH 的 Room v10 迁移设计是几乎所有后续任务的前置**。

---

## 1. 消息数据模型现状

### 1.1 结构（已存在，质量良好）
- 五表：`conversations` / `messages` / `message_versions` / `branches` / `branch_messages`（`data/db/entity/MessageEntities.kt:9-139`）。
- `MessageVersionEntity`：`content` + `contentType="text"` + `metadataJson="{}"` + `source` + `parentVersionId` + `modelConfigId` + `paramsJson`（MessageEntities.kt:65-76）。
- `BranchMessageEntity`：复合主键 `(branchId, position)`，`(branchId, messageId)` 唯一；`versionId` 指针 + `deleted` 软删（MessageEntities.kt:107-139）。编辑=新版本+`pinVersion`（`dao/MessageDao.kt:179-180`）；删除=软删（MessageDao.kt:182-186）。
- 版本链：`parentVersionId` 列存在，但 UI 只按 `versionsOf` 线性列表展示（MessageDao.kt:132），无树形呈现。

### 1.2 metadataJson 实际内容（写入/读取证据）
- 写入点全部在 `ui/chat/ChatScreen.kt`：
  - 流式 partial：`{reasoning?, partial:true}`（ChatScreen.kt:288-291、370-371、515-516、624-625）。
  - 完成态：`{reasoning?, stats:{durationMs, ttftMs, completionTokens, reasoningTokens, tokensFromApi, tokensPerSec}}`（ChatScreen.kt:319-327、491-495、600-604）。
- 读取点：ChatScreen.kt:145-150（reasoning/statsLine/partial）。导入导出原样搬运（`ui/data/DataManageScreen.kt:246,517`）。
- `paramsJson` 恒为 null（`data/db/RoomMessageStore.kt:146` 写死传 null）；`contentType` 恒为 "text"（RoomMessageStore.kt:145）。

### 1.3 目标能力数据支撑缺口（逐项）
| 目标能力 | 现状 | 证据 | 严重度 |
|---|---|---|---|
| 内容块结构化（块表/块 id/块级操作记录） | 无任何块结构；渲染时从纯文本全量重解析 | MarkdownText.kt:246 | **P0** |
| 工具事件（tool_call/结果/状态） | 无；`SpeakerType.TOOL` 枚举预留但从未写入，ContextBuilder 将其映射为 assistant | `core/model/Enums.kt:3`、`domain/context/ContextBuilder.kt:47-51` | **P0**（T-TOOLS 前置） |
| 附件（图片/文件持久化） | 协议层 `ChatMessage.images` 有（ModelProvider.kt:9），但消息表无附件字段、无发送入口（输入行仅文本框+发送，ChatScreen.kt:975-980） | ModelProvider.kt:4-10 | P1 |
| 折叠状态/节点 id/书签 | 无任何列/表/JSON | 全库 grep 无 collapse/bookmark | **P0**（T-FOLDSYS 前置） |
| 上下文排除（单消息不进上下文） | 无列；上下文只按 position 顺序+软删过滤 | ContextBuilder.kt:29-45 | P1 |
| 消息级统计去重 | stats 同时冗余存 metadataJson 与 generation_stats 表（双写） | ChatScreen.kt:321-327 + 338-345 | P3 |

**改造建议**：T-CONFARCH 数据层先行——v10 新增 `message_blocks`（或 metadataJson 块数组规范，二选一需 DECISIONS.md 决策）+ `message_metadata` 扩展键规范（tools/attachments/contextExcluded/collapsed）；分支折叠状态属 UI 态可存 `conversation_ui_state` 或仅内存。迁移全部走 `ALTER/CREATE IF NOT EXISTS`，见 §7 成本评估。**工作量：数据模型+迁移 M；块抽取管线（T-RENDER 语义层）L。**

---

## 2. 消息渲染现状（MarkdownText.kt，528 行手写解析器）

### 2.1 已支持
- h1–h6 / 段落 / 引用 / 嵌套列表（2 空格一级，MarkdownText.kt:272-295）/ `**粗** *斜* ~~删~~ \`码\` ==高亮==` / 链接可点（LinkableText，323-340）/ 围栏代码块（嵌套围栏闭合判定 90-104，复制+限高 300dp+横竖滚动 342-393）/ 表格（横滑+drawWithContent 行线 396-436）/ 图片（base64/http/file，降采样 1020×2048，516-527，点击系统查看器 480-499）/ hr。

### 2.2 不支持（差距）
| 能力 | 现状证据 | 严重度 |
|---|---|---|
| 代码语法高亮 | 纯 Monospace 单色 Text（MarkdownText.kt:377-391），language 仅作标签显示（359-364） | P1 |
| LaTeX/数学 | 无任何处理，原样输出 | P1（RP 场景中频） |
| 任务列表 `- [ ]` | `ulItemRegex`（:69）不识别 `[ ]`，会当普通列表项渲染方括号原文 | P1 |
| 表格对齐 `:---:` | 分隔符仅用于识别（:72-73,142-148），对齐信息丢弃，单元格统一左对齐 widthIn(80dp)（421-432） | P2 |
| 增量/流式解析 | `remember(content)` 整文重解析（:246），每个 SSE chunk 全量重建块列表 | **P1**（与 T-PERF 联动） |
| 引用内块级内容 | 引用体 join 后仅走 inline（118-126,254-270），引用里的列表/代码块不渲染 | P3 |
| 脚注 / HTML / setext 标题 | 无 | P3 |
| 跨块选择复制 | 选择以块为单位（SelectionContainer 逐块），长回复连续复制断裂 | P2 |

**改造建议**：T-RENDER 按总任务书统一架构（原始数据层→语义层→表现层）重写：块模型直接复用 §1.3 的 message_blocks；代码高亮选轻量 Kotlin 多语言 tokenizer（或 JetBrains MarkDown 渲染方案，归 R-RENDER 决策）；流式走「已稳定块缓存+尾部活动块」增量。**工作量：L（渲染架构）/ 代码高亮 M / 增量流式 M。**

---

## 3. 消息交互现状（ChatScreen.kt，1257 行）

### 3.1 菜单体系 = BottomSheet 全家桶
- 5 个 ModalBottomSheet：模型选择器（986）、消息长按菜单（1053）、分支管理（1115）、上下文面板（1143）、Prompt Inspector（1152）。
- 锚定菜单仅顶栏一个 DropdownMenu（分支/上下文/Inspector，902-906）。
- 消息长按菜单项：复制/编辑/重新生成/继续/插入消息/创建分支/版本(N)/删除（1055-1063）。**无**：引用回复、书签、折叠、朗读、分享、多选、举报。

### 3.2 内容块专属操作
- 代码块仅「复制」（MarkdownText.kt:365-375）；表格无任何操作；图片仅点击打开（MarkdownText.kt:480-499）。无「复制代码+新建会话」「表头点击排序」「图片保存/下载」等。

### 3.3 动作行与版本切换
- 常驻动作行仅最后一条完整 AI 消息：复制/重新生成/继续（926-935、1213-1219）；历史消息无动作行，全靠长按。
- 版本切换：长按→「版本(N)」→ AlertDialog 文本列表（1112）；**无**气泡上的 ‹ › 箭头（ChatGPT 式变体切换缺失）。
- 已知手势冲突：用户消息 SelectionContainer vs 长按菜单（HANDOFF.md:50，待真机验证）。

**改造建议**：T-UNIMsg 锚定上下文菜单替代长按 Sheet；动作注册表（消息级+块级）；气泡版本箭头（versionCount>1 时显示 ‹ n/N ›，数据已齐：`versionCount` 在 JOIN 投影中，MessageDao.kt:165）。**工作量：交互重构 M–L；版本箭头 S（数据现成）。**

---

## 4. 设置体系现状

### 4.1 现有层级
| 层级 | 载体 | 内容 | 证据 |
|---|---|---|---|
| 应用级 | SharedPreferences `AppSettings` | persona、记忆/世界/关系自动更新开关、extractModelConfigId | `data/settings/AppSettings.kt:50-65` |
| 应用级 | 提示词与外观页 | 全局模块（旧版预设）、强调色、深浅模式 | SettingsHome.kt:87-92 |
| 配置级 | `providers` / `model_configs` 表 | baseUrl/协议/headers/extraParams/paramsJson/capabilitiesJson/fallback | ProviderEntities.kt:9-52 |
| 会话级 | `conversations` 列 | modelConfigId/reasoningLevel/temperature/mode/characterIdsJson/orchestratorPolicy/promptPresetId | MessageEntities.kt:10-29 |
| 角色级 | `characters.genParamsJson/modelConfigId/promptPresetId` | 生成参数与模型 | DomainEntities.kt:10-24 |
| Agent 级 | `agents.modelConfigId/toolIdsJson` | 模型与（死）工具 | DomainEntities.kt:232-247 |

会话级 UI 全部塞在「模型选择器」BottomSheet（模型/会话模式/思考档位/温度滑条，ChatScreen.kt:986-1051）。

### 4.2 缺口
1. **无单次请求覆盖**：ChatRequest.params 每次由 VM 现拼（ChatScreen.kt:261-276），无「本次临时用 X 模型/高温」入口。→ P1，S–M。
2. **无统一继承解析器**：覆盖逻辑硬编码散落三处——单聊 `model.paramsJson → 会话 reasoning/temperature → 角色 genParamsJson`（ChatScreen.kt:261-276）；群聊 `agent.modelConfigId ?: character.modelConfigId ?: conv.modelConfigId`（ChatScreen.kt:721）；导演用会话模型（695-699）。同规则三处重复，改一处漏两处。→ P1，M。
3. **会话级 promptPresetId 是死数据**：`buildFor` 的 4 处调用（ChatScreen.kt:234、468、571、746）均未传 `presetId`，走 legacy「全局模块」回退（RoleplayPromptBuilder.kt:83-90）；预设链式继承引擎已实现（PromptEngine.kt:336-350）但聊天主链路够不到。角色 `promptPresetId` 同样无 UI 可设。→ **P1**，接线 S–M（含选择 UI）。
4. **SettingsHome IA 平铺**：8 入口两段（模型与生成/数据，SettingsHome.kt:55-105），无「生成参数默认值」「工具与搜索」「外观」独立分区，无设置搜索。→ P2，M。

---

## 5. 工具生态现状

### 5.1 领域/UI 层：零代码
- 无工具注册表、执行链路、权限、联网搜索、MCP——全库 grep `tool|search|mcp` 仅命中：`agents.toolIdsJson` 死数据（DomainEntities.kt:242，无读取执行）、记忆关键词 search（DomainDaos.kt:63，无关）、会话标题搜索（ChatsScreen.kt:244-250，仅标题）。

### 5.2 协议适配差异（四协议）
| 协议 | tools 请求支持 | 工具结果回传 | function_call 解析 | 证据 |
|---|---|---|---|---|
| codex (Responses) | ✅ `params["tools"]` 透传 | ✅ `params["input_items"]` 透传 | ✅ 非流式解析 | CodexResponsesProvider.kt:131、158、280-297；单测 `toolsPassThrough`/`inputItemsPassthroughForToolResults` |
| openai_compat | ❌ 未映射（仅 `params["extra"]` JSON 可手写进 body，212-214） | ❌ | ❌ | OpenAiCompatProvider.kt:194-231 |
| anthropic | ❌ 未映射（同上 extra 透传 87-88） | ❌ | ❌ | AnthropicProvider.kt:78-88 |
| gemini | ❌ 未映射，且 extra 只并入 `generationConfig`（GeminiProvider.kt:76），**顶层 `tools` 字段无法经 extra 传入** | ❌ | ❌ | GeminiProvider.kt:70-86 |

- 统一接口 `ChatRequest` 无 tools 字段（ModelProvider.kt:13-17）——工具编排落地的第一个改造点。

**改造建议**：T-TOOLS 分期——①ChatRequest 增加 `tools/toolChoice` 抽象 + 四适配器映射（M，gemini 需顶层字段特殊处理）；②领域执行链（配置→发现→权限→执行→结果注入→失败恢复）+ 工具事件消息类型（依赖 §1.3 P0 数据项，L）；③联网搜索内置服务（M）；④MCP 设计文档（S，实现延后）。

---

## 6. 性能现状

### 6.1 已修（批次1，复核确认）
- N+1：单 JOIN 投影含版本计数（MessageDao.kt:161-172）；OkHttp 共享 baseClient 连接复用（OpenAiCompatProvider.kt:315-321，Router.kt:81 newBuilder 派生）；图片降采样（MarkdownText.kt:516-527）。

### 6.2 残留问题（T-PERF 目标差距）
| # | 问题 | 证据 | 严重度 |
|---|---|---|---|
| 1 | **全量刷新模式**：发送/重生成/切版本/切分支/删除后一律 `refresh()` 重载整个分支消息列表 | ChatScreen.kt:123-157、166-173、640-648 | P1 |
| 2 | **无分页**：MessageDao 无 LIMIT 查询（全库仅 StatsDao/DomainDaos 各 1 处 LIMIT）；1000 条消息全量进内存 | MessageDao.kt 全文 | P1 |
| 3 | **无响应式数据**：全部 DAO 为同步 List，无 Flow/LiveData，数据变化靠手动 refresh | DAO grep 证实 | P1（与 #1 同根） |
| 4 | **流式重组范围过大**：每 chunk → `_streamingContent` 整串更新 → 流式气泡整体重组 + `LaunchedEffect(itemCount, content.length)` 每块触发滚动（870-872）+ MarkdownText 全文重解析（§2.2） | ChatScreen.kt:870-872、940 | P1 |
| 5 | **T-FLOW key 闪跳未修**：draft→final 消息 key 从 "streaming" 变为 `mid@pos:vid`（148），条目整体销毁重建（已归入 T-R2） | ChatScreen.kt:148、940 | P1 |
| 6 | **图片无缓存**：HttpURLConnection 直连下载（453-456），无 Coil/内存/磁盘缓存，重进会话重下载；base64 大图每版本全量存 content | MarkdownText.kt:445-462 | P2 |
| 7 | Prompt 组装每轮全量扫 DAO（世界书/记忆/关系），无按会话缓存 | RoleplayPromptBuilder.kt:52-92 | P3 |

**改造建议**：T-PERF 先做渲染窗口+分页（branch_messages 按 position LIMIT/OFFSET 或游标）+ Flow 化消息流；流式合并更新（80–120ms 节流）与增量块解析在 T-RENDER 一起做。**工作量：分页+Flow M；流式节流 S；渲染窗口 L。**

---

## 7. 数据库（v9）与迁移成本

### 7.1 v9 全部 24 表（AppDatabase.kt:47-76）
conversations、messages、message_versions、branches、branch_messages、providers、model_configs、generation_stats、characters、character_fields、worlds、worldbook_entries、world_states、world_state_history、memories、memory_events、relationships、relationship_history、scenes、events、agents、prompt_presets、knowledge_files、prompt_builds。
- 迁移链 1→2→…→8→9 全部注册（AppContainer.kt:24-28）；exportSchema=true，schemas 目录有 1,2,4-9.json（**缺 3.json**，2→3 迁移存在但未导出 schema，Room 校验不受影响，仅归档不全）。
- 文档漂移：`docs/schema.sql` 含 `settings` 表（schema.sql:312）但应用实际用 SharedPreferences（AppSettings.kt:9）且 @Database 无 settings 实体；schema.sql 未含 generation_stats/knowledge_files。建议 T-CONFARCH 时同步修正文档。

### 7.2 新增表/列成本（历史数据保护评估）
| 变更 | 成本 | 风险 |
|---|---|---|
| 新增独立表（如 message_blocks / tools / attachments） | **S**：实体+DAO+`MIGRATE_9_10`（CREATE TABLE IF NOT EXISTS，对照 7→8 全量表迁移范式 AppDatabase.kt:157-186） | 低；无既有数据触碰 |
| message_versions/conversations 加可空列或带 DEFAULT 非空列 | **S**：ALTER TABLE ADD COLUMN（同 8→9 范式，AppDatabase.kt:189-195） | 低；须遵守「defaultValue 只在 @ColumnInfo 声明时写」（AppDatabase.kt:44-45） |
| metadataJson 塞新键（不迁移） | S | 低；但老数据无键需全链路容错（读取已全部 runCatching+opt 兜底，模式可复制 ChatScreen.kt:145-150） |
| 改 branch_messages 复合主键/重建表 | **M**：需 重建表-拷贝-改名 三段式，历史数据风险最高 | 高；尽量回避；其 `(branchId,position)` 全量后移插入（MessageDao.kt:175-176）在大分支上已是 O(n) 写放大，分页设计时注意 |
| v9→v10 流程 | 迁移前导出 schema JSON + DataManageScreen JSON 备份提示 + 全量单测 + 真机抽查（总任务书 §5 红线已要求） | — |

---

## 8. 测试基线

- **90/90 单测通过**（grep `@Test`=90；HANDOFF.md:24 一致）。8 个文件分布：
  CodexResponsesProvider 35 / OpenAiCompat 21 / CodexIdentity 11 / MessageEditSemantics 10 / ModelVendor 6 / RoleplayPromptBuilder 4 / ProviderRouter 2 / ErrorClassifier 1。
- 覆盖强项：协议解析（SSE/请求体/身份头/usage）、编辑-插入-删除-版本语义（t1–t10，MessageEditSemanticsTest.kt:85-264）。
- **零覆盖盲区**：MarkdownText（`Md.parse/inline` 为纯 JVM 函数，低成本可测）、Orchestrator（planOrder 纯函数）、MemoryEngine/PostTurnUpdater、PromptEngine（激活条件/预算裁剪/预设继承合并）、Room 迁移（无 MigrationTestHelper）、全部 UI。androidTest `DeviceSelfTest.kt`（214 行）未纳入常规验证。→ P3，补测各 S。

---

## 9. 差距→任务映射与优先级汇总

| # | 差距 | 严重度 | 对应任务 | 工作量 |
|---|---|---|---|---|
| 1 | 消息数据无内容块/工具事件/附件/折叠/排除承载 | **P0** | T-CONFARCH 数据层（v10）+T-RENDER 语义层 | M+L |
| 2 | 工具生态领域层为 0；ChatRequest 无 tools；三协议未映射（gemini 无法 extra 透传） | **P0** | T-TOOLS | L（分期） |
| 3 | Markdown 无高亮/LaTeX/任务列表/对齐；流式全文重解析 | P1 | T-RENDER | L |
| 4 | 交互=5 个 BottomSheet；无锚定菜单/块级操作/版本箭头 | P1 | T-UNIMsg | M–L |
| 5 | 无单次请求覆盖；继承规则三处硬编码；conv.promptPresetId 死数据（4 处 buildFor 未接线） | P1 | T-CONFARCH | M |
| 6 | 全量 refresh/无分页/无 Flow DAO | P1 | T-PERF | M |
| 7 | 流式重组范围大 + T-FLOW key 闪跳 | P1 | T-RENDER/T-PERF | M |
| 8 | 图片无缓存无懒加载管道 | P2 | T-PERF | S–M |
| 9 | SettingsHome IA 平铺、会话设置藏于模型选择器 | P2 | T-VIS2/T-CONFARCH | M |
| 10 | 表格对齐/跨块复制/引用内块级渲染 | P2 | T-RENDER | M |
| 11 | schema.sql 文档漂移（settings 表）/3.json 缺失 | P3 | 文档修正 | S |
| 12 | Markdown/Orchestrator/PromptEngine/迁移零测试 | P3 | 质量批次 | S×4 |

## 10. 待验证清单（本轮仅静态审计）
- Codex 协议真实工具调用往返（仅单测覆盖，无真机对话验证——HANDOFF.md:65 同源限制）。
- 长按 vs SelectionContainer 手势冲突真机表现（HANDOFF.md:50）。
- P0-4 上下文 bug 真机复现（总任务书 T-P04）。
- 1000 条消息下 LazyColumn 实测帧率（无分页的量化影响）。
