> ⚠️ **本文件已废止（2026-12-28，W0-14 收尾）**：状态记载与源码矛盾（如「世界书激活条件未支持」「并行策略未实现」均已过时/需细分）。
> **单一状态源 = docs/MASTER_TASKS.md §3.8 统一任务总账**；恢复状态 = docs/PROJECT_STATE.md。本文件仅存档保留，不再更新。

# 项目状态跟踪

更新规则：每项功能必须归入 已完成并通过测试 / 已实现未测试 / 部分实现 / 尚未实现 / 受环境限制。
禁止将未测试功能标记为完成。

> **2026-12-23 审计修订**：此前 P1–P4 “代码完成”的声明不准确——页面 CRUD 与领域类存在，但未接入聊天生成。
> 详见 `docs/audit/2026-12-23-project-audit.md`。以下状态以审计与实测为准。

## P0 技术底座

| 项 | 状态 | 说明 |
|---|---|---|
| 环境检查 / 规划书 | 已完成并通过测试 | PLAN.md；SDK/Gradle/网络/真机均验证 |
| APK 设计研究 | 已完成（静态） | 按用户指示仅代码分析，未运行观察；令牌提取见 design-system.md |
| P0-0 构建链验证 | 已完成并通过测试 | APK 构建成功（18s）；安装按用户要求改为手动，APK 在 /sdcard/Download/DSH-Go/roleplayai-p0-0-hello.apk |
| P0-1 骨架+设计系统 | 已完成（构建验证；待真机安装确认） | 设计令牌/主题（深/浅）、底部导航+路由、会话列表（真实 Room 数据+新建/打开）、聊天页基础（用户消息真实持久化、AI 生成诚实提示待配置）、角色/世界/设置诚实占位页；APK 20.9MB 已放 /sdcard/Download/DSH-Go/roleplayai-p0-0-hello.apk |
| P0-2 消息编辑核心+测试 | **已完成（domain 通过测试；Room 层代码生成验证）** | T1–T10 全绿（10/10，见 docs/testing/phaseP0.md）；Room 五表+DAO+RoomMessageStore 通过 KSP 校验，schema v1 导出至 app/schemas/；Room 行为一致性待 P0 验收设备验证 |
| P0-3 模型接入层 | **思考/统计完成，待真机联调** | 思考档位（检测+覆盖+会话开关）、推理/回答双通道渲染、每轮+上下文+四维统计（DB v4 generation_stats）、模型动态拉取（origin/路径双端点）、厂商分组+拖动排序、INTERNET 权限修复；31/31 测试；APK 2bbc4b8c…416 |
| P0-4 普通聊天+设置 | **已完成，ChatScreen.kt 完全重写** | 之前多次补丁导致文件碎片化（编译错误不可修复）；重写为干净的 640 行单文件，集成全部功能（消息/编辑/重新生成/分支/版本/上下文/Inspector/自动标题/统计/模型选择/群聊入口）；38/38 测试全绿；APK b15c655c…25e |
| P0 验收 | **待用户最终测试** | 全部功能已实现，38/38 测试全绿，APK 就绪；等用户安装后测试 |

## P1–P4
| 阶段 | 状态 | 内容 |
|---|---|---|
| P1 角色扮演基础 | **部分完成（已接入聊天）** | 角色卡/字段设计器/行为规则/专属模型与世界、世界书/状态/历史/场景事件均已建；2026-12-23 起角色扮演与重新生成经 RoleplayPromptBuilder→PromptEngine 真正注入（角色卡、行为规则、世界书激活、世界状态、记忆、关系、场景、知识库、全局模块），并写入 prompt_builds；世界书激活条件 JSON 仍未支持 |
| P2 多角色系统 | **部分完成（已接入群聊/对抗）** | 2026-12-23 起 Orchestrator 真正接线：固定/轮流/随机/导演选人、每角色独立模型、角色隔离（visibility）、每轮上限、群聊/对抗进入编排；事件/条件/并行/自主策略仍未实现，Agent 记忆范围 JSON 未用 |
| P3 记忆与世界状态 | **代码完成** | 七类记忆存储+事实分类+权重/置顶+来源追踪+冲突事件审计（MemoryEngine）；关系维度+历史；世界状态+历史；记忆/关系管理页 |
| P4 高级能力 | **部分完成** | 消息多版本/分支/编辑 ✓；Prompt Inspector 现已有真实写入源（角色扮演/群聊/重生成）✓；全局模块注入 ✓；知识库关键词检索注入 top2 ✓；外观自定义 ✓；数据备份升级为全量 schema v2 + SAF 导出 + 单事务导入 ✓；仅 OpenAI 兼容协议；多模态仅渲染；插件接口未做 |
| 消息富渲染 | **完成** | Markdown AST：多级标题/列表/引用/多层嵌套代码块/行内样式/高亮/表格/图片（本地/URL/base64）/复制 |
| 视觉精修 | **持续** | thinking 卡片化+色条、强调色/深浅模式全局生效、统计图表 |

## 已知问题
1. Token 估算为启发式（CJK≈1/字，拉丁≈4 char/token），UI 将标注「估算」。
2. 无模拟器，回归测试以真机 + adb 脚本为主。
3. **aarch64 构建链约束（已实测）**：
   - Google SDK/Maven 的 aapt2 仅 x86_64，本机不可执行 → 用 `android.aapt2FromMavenOverride` 指向 Debian aarch64 aapt2（2.19）。
   - Gradle 官方源下载极慢（~8KB/s）→ 腾讯镜像（4.5MB/s）；wrapper distributionUrl 已指向镜像。
   - proot 内存紧张（swap 已用 13G）→ jvmargs 降至 1536m、关闭 parallel、Kotlin 编译 in-process、daemon 复用（实测构建从停滞 5 分钟+ 降到 33 秒跑完 29 任务）。
   - stripDebugDebugSymbols 对 libandroidx.graphics.path.so 的警告无害（无对应 strip 工具），不影响 APK。
   - **compileSdk 定为 34**（非 35）：Debian aapt2（唯一可执行的 aarch64 版）解析 android-35 框架资源表失败（Entry offset outside boundaries），android-34 解析正常。android.jar 完整性已验证（unzip -t OK）。
   - 升级 35 的备选路径（已验证库存在）：`qemu-x86_64 -L /usr/x86_64-linux-gnu <AGP配套x86_64 aapt2>`，x86_64 glibc 在 /usr/x86_64-linux-gnu/lib 齐全；配 shell wrapper + aapt2FromMavenOverride 使用。

## 用户新增需求（2026-12-23 凌晨，排入计划）
1. **消息富渲染（排 P1 前置，权重高）**：Markdown（多级标题/列表/引用/多层嵌套代码块/行内色块与字体样式）、JSON/txt 代码高亮、表格、图片、音频/视频占位与播放入口、文件卡片/图片卡片（点击调用对应查看器）、多色强调。实现：自研轻量 Markdown AST 渲染器（Compose），代码块等宽+横向滚动+复制，卡片点击 → 对应工具页。
2. **聊天页视觉精修**：thinking 块与回答的区分度（独立卡片样式/左侧色条/标题行）、统计徽标样式、图标整体升级（线条统一、语义明确）。
3. 以上与 P1 并行推进：渲染器属消息基础设施，优先级高于角色卡页面。

## 2026-12-23 22:14 审计后修复（方案 A 第一批）

- **角色扮演链路打通**：新增 `domain/prompt/RoleplayPromptBuilder`；ROLEPLAY/CUSTOM 模式与“重新生成”经 PromptEngine 组装角色卡/行为规则/世界书激活/世界状态/记忆/关系/场景/知识库/全局模块，并写入 `prompt_builds`（Prompt Inspector 有数据）。角色专属 genParams 与会话温度/思考档位进入请求。
- **群聊/对抗**：`runAgentRound` 由占位改为真实编排（Orchestrator 计划顺序 + 每角色独立模型 + visibility 隔离 + 角色记忆过滤 + 每轮护栏 + 停止取消 + 错误统计）。
- **自动标题**：新对话首轮后生成一次（≤12 字），用户重命名后不再自动更新。
- **错误统计/备用模型**：ErrorClassifier 接入聊天失败入库；ProviderRouter.resolveChain 支持 fallbackConfigId 链（最多 4 跳、防环），主模型失败自动切换（已有部分输出时不切换）。
- **数据管理重写**：schemaVersion 2 全量备份（会话/消息/版本/分支/角色/字段/世界/世界书/状态与历史/记忆与事件/关系与历史/场景/事件/Agent/Preset/知识库/Prompt 审计/统计/供应商与模型配置，不含 API Key）；导出改用 SAF CreateDocument；导入单事务、失败回滚、同 id 覆盖、已有 API Key 保留。
- **其他**：修复 RoomMessageStore.allConversations 丢弃 3 个会话字段；聊天页角色名加载顺序修正；Manifest 关闭备份并添加自适应图标；删除死代码 PlaceholderScreens.kt。
- **验证**：`testDebugUnitTest` 44/44 通过（新增 RoleplayPromptBuilderTest 4、ProviderRouterTest 2）；`assembleDebug` 成功；APK 26,109,336 字节，md5 6cd4ff45f84c9490f6321d67895f84c2，已复制到 `/sdcard/Download/DSH-Go/roleplayai-wired-20261223.apk`。
- **未验证**：真机安装/渲染/交互（NOT RUN）；Room 迁移与 DataManage 导入导出未做设备测试；`DeviceSelfTest` 未运行。

## 2026-12-25 真机验证与缺陷修复（进行中）

- 已装包 6cd4ff45… 真机验证 PASS：启动/会话列表/聊天页/模型选择弹层新控件；思考档位=high、温度=0.9693 已确认写入 DB。
- 真机发现并修复：角色编辑器底部弹层不可滚动（保存按钮不可达）；新建角色字段草稿被静默丢弃（现随 saveCharacter 一起落库）；世界书条目编辑框加滚动。
- 新包 26,109,336 字节，md5 b38b415dbf17803a3b19c6e39ebb482b，已放 `/sdcard/Download/DSH-Go/roleplayai-20261225.apk`。
- **安装 BLOCKED**：vivo 超级守护要求 vivo 账号密码验证（AccountVerifyActivity），需用户本人输入或手动安装。
- 文档：`docs/testing/phaseP0.md` 已记录本轮真机验证结果。

## 2026-12-26 Codex 交互式协议（Responses API）适配

- **需求**：接入只开放 `/v1/responses`、校验 Codex 引擎指纹头（originator/User-Agent/x-codex-*/版本）的第三方 API。服务提供方明确允许自行适配独立客户端（用户确认）。纯本地请求适配：不改服务端、不依赖官方 Codex CLI、无代理/额外进程。
- **实现**（最小侵入，新增协议 `codex`，与 openai_compat/gemini/anthropic 并列互不影响）：
  - `data/provider/CodexIdentity.kt`：身份头适配。默认值全部取自 openai/codex 源码（`DEFAULT_ORIGINATOR="codex_cli_rs"`；UA=`{originator}/{版本} ({os} {ver}; {arch}) {终端}`；session-id/thread-id；x-codex-installation-id）。
  - `data/provider/CodexResponsesProvider.kt`：Responses API 协议——`/responses` 端点、`input` 请求体（非 messages）、`max_output_tokens`、SSE 事件流解析（`response.output_text.delta` 等）、流式/多轮、工具调用协议层支持（tools/function_call_output/function_call）、`x-codex-turn-state` 粘性路由令牌回放（动态头，非固定值）、取消、重试。
  - `ProviderRouter`：新增 `codex` 分支（newProvider/listModels）。`ProvidersScreen`：供应商对话框加协议选择器 + Base URL 提示。
  - 未动：DB schema（protocol 为自由字符串，无需迁移）、其他 Provider、Agent 执行逻辑、领域接口。
- **关于"不编造字段"**：`x-codex-turn-state` 经源码确认是**动态**令牌（响应头取、回合内重放），故实现为回放而非硬编码；`x-codex-routing-hint` 等会话级头不内置默认值，走 `headers_json`→`extraHeaders` 按服务方实测配置。交互式 vs `codex exec` 的 HTTP 层确切区分点未在源码完全定位，已在 `docs/providers-codex.md` §4.4 如实标注。
- **验证**：`testDebugUnitTest` **88/88 通过**（新增 CodexIdentityTest 11 + CodexResponsesProviderTest 33，0 失败 0 错误，无回归）。详见 `docs/providers-codex.md` §6 验证状态表。
- **未验证（如实标注）**：服务端真实验证通过、流式聊天/工具调用在真实服务上的表现——本环境无服务凭据，**待用户用真实 Base URL + Key 实测后回填**。按任务书"未经真实 API 验证不得标记为真实可用"。
- **文档**：`docs/providers-codex.md`（用法、请求头依据、extraHeaders 微调、验证状态、已知限制）。
- **构建产物**：`assembleDebug` 成功；APK 26,109,336 字节，md5 `7710ec64fa5a1842a66b0d4525944314`，已放 `/sdcard/Download/DSH-Go/roleplayai-codex-20261226.apk`（真机安装仍受 vivo 账号验证限制，需用户手动装）。

### 2026-12-26 首轮真机反馈与修复（xingchiapi）

- **用户实测**（Base `https://api.xingchiapi.com/v1`，Model `gpt-6.3-astra`）：真实对话报 `HTTP 400 chat_completions_disabled`（"本站已停用 /v1/chat/completions，请改用 /v1/responses"）。
- **诊断**：对话请求走到了 `/chat/completions` → 说明该供应商协议是 `openai_compat` 而非 `codex`。探测确认 xingchiapi 两个端点都存在（无 key 均 401），`chat_completions_disabled` 是带 key 后触发。**根因是 UX 缺口**：协议选择器只在新建对话框，点击已有供应商进的是详情页，而详情页 `EditProviderDialog` 保存时 `provider.protocol` 原值不动——**现有供应商无任何入口可改协议**。
- **修复**：① 抽出可复用 `ProtocolSelector` 组件，加到详情页 `EditProviderDialog`（现有供应商可切换协议）；② 请求体补 `store: false`（官方 `client.rs:1559` Always 携带，允许 extra 覆盖）；③ 确认聊天链路 `modelConfigId = resolved.model`（传的是模型名，model 字段无误）。
- **验证**：`testDebugUnitTest` **90/90 通过**（Codex 测试 46 个）；`assembleDebug` 成功。新 APK md5 `b914bccdeb68668fbca5a02b5bcf743f` → `/sdcard/Download/DSH-Go/roleplayai-codex-20261226b.apk`。
- **待用户验证**：装新 APK → 供应商详情 → 编辑 → 协议选 **Codex (Responses)** → 保存 → 真实对话（流式 → `/v1/responses`）。xingchiapi 上游是否接受当前请求体仍**未经真实 key 验证**；若仍报错，按具体错误码定向修（候选：补 `include`/`tool_choice`/`text` 等官方字段，或连接测试需改流式）。

### 2026-12-26 第二轮：找到真正根因（ChatScreen 绕过协议分流）

- **用户反馈**：明确已选 Codex 协议，但真实对话仍报 `chat_completions_disabled`（请求仍走 `/chat/completions`）。
- **根因（关键疏漏）**：`ChatScreen.kt` 有 **5 处直接 `new OpenAiCompatProvider(resolved.baseUrl, resolved.apiKey)`**（主聊天流式、自动标题、重新生成、导演、Agent 回合），**完全绕过 `ProviderRouter.newProvider()` 的协议分流**；`currentProvider` 类型也写死 `OpenAiCompatProvider`。即：无论供应商协议选什么，聊天永远走 OpenAI 兼容 `/chat/completions`。此前只接了 Router 与设置页，漏改聊天页。这也解释了首轮两个不同报错：连接测试走 Router（codex→`/responses`→upstream_error），真实聊天走硬编码（→`/chat/completions`→disabled）。
- **修复**：ChatScreen 5 处统一改为 `container.providerRouter.newProvider(resolved)`；`currentProvider` 类型改 `ModelProvider?`；补 `ModelProvider` import。副作用（均为正向）：聊天现在也会应用供应商的 headers_json/extraParams/maxRetries/timeoutMs。Orchestrator 无直接构造；ReasoningProber（设置页能力探测）仍直连 OpenAiCompat，属次要路径暂未动。
- **验证**：`testDebugUnitTest` **90/90 通过**；`assembleDebug` 成功。APK md5 `a19c789c692a5d2573d7a0bfe46f5f75` → `/sdcard/Download/DSH-Go/roleplayai-codex-20261226c.apk`。
- **待用户验证**：装 c 版 APK → 真实对话。此时请求应真正走 `/v1/responses`（Codex 适配器，流式）。若 xingchiapi 仍拒绝，报错将来自 `/responses` 路径（更具体），据此对齐官方请求体字段或拿 key 直连定位。

## 决策记录
- 2026-12-23（凌晨）：**事故与纠正** —— `connectedDebugAndroidTest` 默认在测试后自动卸载主应用，导致用户设备上的应用与数据被移除。已纠正：改用手动 `adb install -r` + `am instrument` 流程（装完保留）；测试包加可见图标「RoleplayAI自测」（含运行按钮与卸载说明）。用户数据经 03:18 备份 JSON 可恢复（会话/消息/版本/分支），API Key 需重填。
- 2026-12-22（晚）：设置重构为「首页入口 → 供应商列表页 → 供应商详情页」三级导航；模型列表进详情页（独立页面，非弹窗/非卡片展开）。
- 2026-12-22（晚）：拖动排序改用 sh.calvin.reorderable:reorderable:2.5.1（ReorderableItem + draggableHandle，拖柄立即拖动+位移动画），替换手写位移方案；250ms 防抖批量落库。
- 2026-12-22（晚）：思考档位从聊天选择器移至供应商详情页的模型行（写入 capabilitiesJson.reasoning_level，全会话生效）；聊天选择器换底部弹层，厂商前缀从显示名剥离。
- 2026-12-22（晚）：字阶/颜色精修（标题 SemiBold 层级、正文 15/14/13、统计数字 tnum 等宽、深色画布 #101218 系、强调色 #E05D4B）。
- 2026-12-22：技术路线定为原生 Kotlin + Jetpack Compose + Room（否决 Flutter/RN/Web 套壳，理由见 PLAN.md 3.1）。
- 2026-12-22：设计研究仅做代码/资源静态分析，不运行参考应用（用户指示）。
- 2026-12-22：DI 采用手工 AppContainer，不引入 Hilt（控制本机注解处理开销）。
- 2026-12-22：单 Gradle 模块起步，规模扩大后再评估拆模块。