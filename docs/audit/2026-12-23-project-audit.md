# 既有项目审计（按《AI 商业级产品研发体系 v2.0》G0/G1）

- 审计日期：2026-12-23（+08:00）
- 审计对象：`/root/Qwen4`（RoleplayAI，`ai.roleplay`）
- 审计依据：`PLAN.md`、`docs/*.md`、源码与构建产物实地检查，以及本机实际运行的编译、单测
- 审计方式：**只读 + 构建/测试**；本轮未修改任何代码

## 0. 结论摘要

项目具备可构建的工程底座与较完整的数据模型/页面 CRUD，但 **P1–P4 宣称的“代码完成”与产品实际能力不符**：
核心角色扮演链路（角色卡 / 世界书 / Prompt 模块 / 知识库 / 记忆 / 关系 / 多智能体编排）的领域类与配置页面都在，
但**当前编译版的聊天页完全没有调用它们**——发消息只发送「原始历史消息」。这属于 P0/P1 级产品缺陷，
不能按 `docs/STATUS.md` 的说法视为 P1–P4 完成。

## 1. 已确认事实

### 1.1 工程与构建
| 项 | 事实 | 证据 |
|---|---|---|
| 技术栈 | Kotlin 2.0.20 + Jetpack Compose (BOM 2024.09.03) + Room 2.6.1 + OkHttp 4.12 + Navigation Compose 2.8.1 | `app/build.gradle.kts`、根 `build.gradle.kts` |
| SDK | compileSdk/targetSdk 34，minSdk 26；versionCode 1 / 0.1.0 | `app/build.gradle.kts` |
| 构建 | `./gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL（up-to-date），APK 26,109,000 字节（mtime 14:16:48） | 本轮实测 |
| 编译 | `./gradlew :app:compileDebugKotlin --offline` → RC=0 | 本轮实测 |
| 单测 | `./gradlew :app:testDebugUnitTest --offline` → RC=0；4 个测试类、38 个测试全过（ErrorClassifier 1、ModelVendor 6、OpenAiCompatProvider 21、MessageEditSemantics 10） | 本轮实测，`app/build/test-results/testDebugUnitTest/*.xml` |
| Lint | **BLOCKED**：`lintAnalyzeDebug` 需要 `com.android.tools.lint:lint-gradle:31.5.2`，离线缓存无此构件 | `/tmp/lint.log` |
| 版本控制 | 工作区不是 git 仓库（`git status` exit 128），无提交历史与回滚点 | 本轮实测 |
| 自动化 UI | `app/src/androidTest` 有 `DeviceSelfTest`（3 步：真实流式调用 / Room 编辑语义 / 统计读写）与 `TestLauncherActivity`；本轮未运行 | 源码；STATUS 记录此前事故：`connectedDebugAndroidTest` 会卸载主应用 |

### 1.2 架构与导航
- 入口 `MainActivity` → `RPTheme { RoleplayRoot() }`；`RoleplayRoot` 底部 4 个 tab：会话 / 角色 / 世界 / 设置（`RoleplayRoot.kt`）。
- 路由均已接线：聊天、会话、角色、世界、设置、数据管理、智能体、记忆关系、提示词与外观、知识库、供应商列表/详情、模型编辑、统计。
- 手工 DI：`AppContainer` 提供 database / DAO / MessageStore / ContextBuilder / use cases / providerRouter；**未提供** PromptEngine、Orchestrator、MemoryEngine 的实例或调用入口。
- 24 个 Room 实体，DB version 9，导出 schema `app/schemas/ai.roleplay.data.db.AppDatabase/1,2,4,5,6,7,8,9.json`（缺 3.json，迁移 2→3 存在但 schema 未导出）；迁移 1→9 全部在 `AppContainer` 注册。
- v9 新增列 entity 默认值与 schema 9 一致（`characterIdsJson '[]'`、`orchestratorPolicy 'fixed'`、`titleAuto 0`）。

### 1.3 核心链路实际接线（关键）
| 能力 | 数据/领域实现 | 配置 UI | 在聊天生成中实际生效 | 证据 |
|---|---|---|---|---|
| 普通聊天上下文 | `ContextBuilder.buildRequestMessages` | — | ✅ 是 | `ChatScreen.kt:153` |
| 角色卡（字段/行为规则/专属模型） | 实体/DAO + `CharactersScreens` CRUD | ✅ | ❌ 否 | `characterDao` 仅被会话创建与角色页使用；聊天页读角色名用于显示 |
| 角色扮演/群聊 Prompt 组装 | `PromptEngine`（未被任何生产代码引用） | 提示词与外观页仅存「全局模块」 | ❌ 否 | `grep PromptEngine` 仅自身与 `Orchestrator` |
| 世界书 / 世界状态 / 场景事件 | 实体/DAO + `WorldScreens` CRUD | ✅ | ❌ 否 | `worldDao` 仅在世界/角色页使用 |
| 记忆 / 关系 | 实体/DAO + `MemoryScreens` CRUD；`MemoryEngine` 未被引用 | ⚠️ 仅手动 CRUD，无自动提取开关 | ❌ 否 | `grep MemoryEngine` 无引用 |
| 多智能体编排 | `Orchestrator.planOrder/visibleHistory/agentSystemPrompt` 未被引用 | 智能体页 CRUD、会话创建可选策略 | ❌ 否（聊天页直接提示「群聊编排将在下个版本完善」） | `ChatScreen.kt:207-208` |
| 知识库 | 实体/DAO + 导入/启停/删除 | ✅ | ❌ 否（设置页文案称“角色扮演自动检索注入”，实际未注入） | `knowledgeDao` 仅 KnowledgeScreen |
| Prompt Inspector | `PromptBuildEntity` / `promptDao.latestBuild` | ✅ 展示 | ❌ 否：`prompt_builds` 无任何写入点 | `grep promptDao` 无 record；`ChatScreen.kt:204-206` |
| 自动标题 | DB/Repository 支持 `titleAuto` | 长按会话可手动重命名 | ❌ 否：当前聊天页无自动标题调用 | 对比 `ChatScreen.kt.bak:276 maybeAutoTitle` |
| 失败切换（备用模型） | `ModelConfig.fallbackConfigId` 字段/编辑 UI | ✅ | ❌ 否 | `ProviderRouter.kt:12` 注释“后续阶段接入” |
| 错误统计 | `ErrorClassifier`、`generation_stats.errorCategory` | 统计页有错误 Tab | ❌ 否：聊天页只在成功时写入统计，无错误行 | `ChatScreen.kt:169`，`grep ErrorClassifier` 仅测试 |
| 思考档位/温度会话覆盖 | `setReasoningLevel` / `setTemperatureOverride` | ❌ 当前聊天页无设置入口（仅显示） | ⚠️ 读取 `conv.reasoningLevel`；温度 override 未进请求 | `ChatScreen.kt:147,181-182` |
| 供应商协议 | 数据字段 protocol / 只实现 OpenAiCompat | 保存固定写 `openai_compat` | ⚠️ 仅 OpenAI 兼容 | `ProvidersScreen.kt:588` |
| 自定义请求头/供应商 extraParams/超时/重试 | 字段存在 | 部分编辑 | ❌ 未在 HTTP 构造中使用 | `OpenAiCompatProvider.kt:253-259,263-267` |
| 普通聊天流式 | `OpenAiCompatProvider.stream` | ✅ | ✅ 有效 | `ChatScreen.kt:142-178` |

### 1.4 当前 ChatScreen 与备份版
- 当前 `ui/chat/ChatScreen.kt`：383 行（mtime 14:16:08），编译产物即此版。
- `ui/chat/ChatScreen.kt.bak`：1860 行（mtime 13:08:07），不在编译源集；包含 `maybeAutoTitle`(276)、`buildRoleplayRequest`(540)、`recordPromptBuild`(618)、`runAgentRound`(657) 等当前版没有的功能。
- 当前版聊天页缺失：角色扮演请求构建、Prompt/知识库/记忆注入、Prompt Inspector 写入、自动标题、群聊实际编排、错误统计入库、复制/引用菜单、温度与思考档位入口。
- `.bak` 是否可编译**未验证**（扩展名不参与编译）；不能直接改回即认为恢复。

### 1.5 数据与一致性
- `RoomMessageStore.allConversations()` 映射 `ConversationRow` 时**丢弃** `characterIdsJson`、`orchestratorPolicy`、`promptPresetId`（`RoomMessageStore.kt:52-58`），与 `getConversation` 行为不一致。
- 数据导出/导入（`DataManageScreen`）仅覆盖会话/消息/版本/分支/分支历史（schemaVersion=1）；不含角色、世界、世界书、记忆、关系、Agent、Preset、知识库、统计、供应商/模型配置。导入按 JSON 顺序 upsert，**非单事务**，无完整性校验/FK 预检（`DataManageScreen.kt:94-250`）。
- 导出目录硬编码 `/sdcard/Download/DSH-Go`（`DataManageScreen.kt:307`），Manifest 无存储权限、无 MediaStore/SAF 写入；Android 16 上很可能因分区存储失败 → 需真机复验（**未确认**）。
- 导入时 `copyTo` 在 composable 回调主线程执行（`DataManageScreen.kt:265-268`），大文件可能卡顿。

### 1.6 安全与隐私
- API Key：`KeystoreSecretCipher` AES-GCM 加密存储（`SecretCipher.kt`）；导出排除 Key（符合说明）。
- `AndroidManifest.xml:9` `android:allowBackup="true"` 且无 `fullBackupContent`/`dataExtractionRules`：数据库（含会话内容与加密 Key）可被云备份；Key 虽加密但同设备 Keystore 仍可解，需评估。
- 无 `networkSecurityConfig` / `usesCleartextTraffic`：targetSdk 34 默认禁止明文 HTTP，自建 `http://` 供应商与本地模型会被系统拦截（需真机确认）。
- 无 API Key 日志输出（代码中未见 `Log.d` 打印 Key）；`OpenAiCompatProvider` 无 `Log` 调用。
- Manifest 未声明 `android:icon`，`res/` 下也没有图标资源（只有 `xml/file_paths.xml`）；启动图标为系统默认（需真机截图确认）。
- 应用 `theme` 为静态 `Theme.Material.Light.NoActionBar`；Compose 内主题/系统栏在运行时切换，冷启动闪屏与系统栏图标对比度需真机验证。

### 1.7 页面与产品范围对照 PLAN
- 会话列表：有创建（模式/角色/策略）、重命名、打开；**无**搜索、归档、标签、按模式筛选（PLAN §6 要求）。
- 聊天页：有流式生成/停止/编辑/重新生成/插入/分支/版本切换/上下文预览/Inspector 展示/分支切换；无抽屉式「记忆速览/关系速览」、无会话重命名、无复制/引用、无温度/思考设置。
- 底部导航：PLAN 为 5 项含「创作(+)」，实现为 4 项（新建入口在 FAB）。
- 设置页：有模型提供商、调用统计、智能体、记忆与关系、提示词与外观、知识库、数据管理；无「关于」。
- `ui/placeholders/PlaceholderScreens.kt` 为无引用死代码；`ChatScreen.kt.bak` 留在源目录。

### 1.8 测试覆盖
- 已有 38 个 JVM 单测，覆盖消息编辑语义（10）、OpenAI 适配器（21）、厂商识别（6）、错误分类（1）。
- **无**测试：RoomMessageStore 与 `AppDatabase` 迁移（1→9 逐级）、PromptEngine、Orchestrator、MemoryEngine、数据导入导出往返、UI（Compose/Instrumentation）。
- `DeviceSelfTest` 未在本轮执行（NOT RUN）。
- 真机渲染/交互/性能/可访问性：本轮 NOT RUN（无真机操作，需用户安装或后续用 adb/手动）。

## 2. 推断（基于代码，未运行验证）
1. 当前 APK 的聊天生成只把分支历史原样发给 `/chat/completions`，因此角色卡、世界书、记忆、Prompt 模块对模型输出没有影响；名为角色扮演/群聊模式的会话实际退化为普通聊天。
2. 自动标题、错误统计、备用模型切换在数据层有准备但 UI 未驱动，属于“半成品”而非“代码完成”。
3. 数据导出在当前 Android 16 真机上可能因分区存储写失败（需复验）。
4. ChatScreen 当前版与 `.bak` 功能差异很可能是在修复编译问题时重写造成的能力回退（`.bak` 生成时间更早、行数更多）。
5. Prompt Inspector、知识库自动注入在 UI 上有可发现入口与承诺文案，但实际无数据/无效果，用户会感到“功能是假的”。

## 3. 未确认 / 未验证
- `.bak` 版本能否编译通过（未尝试）。
- Android 16 真机安装当前 APK 后的状态栏/键盘/深色/字体缩放表现（本次未做）。
- 数据导出在真机上的实际成功/失败与失败文案。
- `http://` 供应商是否被 Android 拦截；配置自定义 Header 后的连通性。
- 现有设备数据库从 v9 覆盖升级/迁移是否无崩溃（本轮未触达设备）。
- `lint` 告警全集（离线缺依赖）。

## 4. 高风险问题（按严重度）
| ID | 严重度 | 问题 | 影响 |
|---|---|---|---|
| A-01 | P0 | 聊天生成未接入角色扮演/世界书/Prompt/知识库/记忆/关系上下文 | 产品核心价值不成立；与 PLAN/STATUS 宣称严重不符 |
| A-02 | P0 | 群聊/对抗模式编排为占位（提示“下个版本完善”） | 多角色功能完全不可用 |
| A-03 | P1 | Prompt Inspector 无任何写入源，面板永远为空 | 宣称的审计能力虚假 |
| A-04 | P1 | 自动标题、错误统计、失败切换未接线 | 已宣称功能缺失，统计页错误 Tab 无数据 |
| A-05 | P1 | 数据导出硬编码 /sdcard 路径；导入非事务、缺校验 | 备份可能失败；导入中途失败会留下半套数据 |
| A-06 | P1 | 备份仅覆盖消息系统，不覆盖 P1–P3 全部数据 | 换机/恢复会丢角色、世界、记忆、Agent、Preset、知识库 |
| A-07 | P1 | `allConversations()` 丢失 3 个会话字段 | 数据契约不一致，可能导致策略/角色/预设丢失（视使用路径） |
| A-08 | P1 | allowBackup=true 无规则；明文 HTTP 未评估 | 隐私与自建供应商可用性风险 |
| A-09 | P2 | 无迁移测试、无引擎测试、无 UI 测试；无 git | 回归无保障，出错无法回滚 |
| A-10 | P2 | 会话列表缺搜索/归档/标签；底部导航少“创作”；无 About | 与 PLAN 页面结构不一致 |
| A-11 | P2 | 无应用图标、主题冷启动静态浅色、仅 openai 协议 | 首次开机/视觉品牌/协议兼容缺口 |
| A-12 | P2 | 死代码（PlaceholderScreens、.bak）与重复 `levelLabel` 定义 | 维护噪音，易误改 |

## 5. 保留 / 扩展 / 替换 / 删除建议
- **保留**：Kotlin+Compose+Room 单体分层；消息/版本/分支五表模型与 `EditMessageUseCase` 等精确语义；手工 DI；Keystore 加密；纯 JVM domain 设计；现有 38 个测试。
- **扩展/接线**：把 `PromptEngine`、`Orchestrator`、`MemoryEngine` 接入聊天生成；补齐 `PromptBuild` 写入；接自动标题/错误统计/失败切换；把数据备份扩到全量数据并改用 SAF/MediaStore。
- **替换**：`ChatScreen.kt` 以“功能完整的干净版”分步重建（以 `.bak` 为需求清单，而非直接覆盖）；硬编码导出路径；占位协议/未用字段的承诺文案。
- **删除**：`PlaceholderScreens.kt`、`ChatScreen.kt.bak`（功能确认迁移后）；重复 `levelLabel` 定义。

## 6. 分阶段计划（映射体系 G0–G10）

### 阶段 0：基线冻结与决策（G0/G5 前置）— 本轮已完成审计
产出：本报告 + 差距清单。
待用户决策：以 `.bak` 的功能清单为准恢复聊天能力，还是缩小产品范围（明确砍掉 P1–P4 并同步改文档/文案）。

### 阶段 1：P0 止血（G6）— 目标：核心链路真实可用
1. 以 `.bak` 为参考重建 ChatScreen（小批次、每批可编译）：角色扮演请求构建（角色卡 + 行为规则 + 世界书激活 + Prompt 模块 + 知识库检索 + 记忆/关系注入）→ 写入 `prompt_builds` → 发送。
2. 群聊/对抗：接入 `Orchestrator`（策略、可见性隔离、每轮护栏、独立模型）。
3. 自动标题、错误统计入库（`ErrorClassifier`）、失败切换、会话温度/思考入口。
4. 数据管理：导出改到 SAF/MediaStore；导入单事务 + 校验；备份范围扩到全部业务表（Key 始终排除）。
5. 修复 `allConversations()` 字段丢失；Manifest 备份规则/明文策略/图标评估。

### 阶段 2：测试与真机验证（G7）
- 新增：RoomMessageStore 契约测试、1→9 逐级迁移测试、PromptEngine/Orchestrator/MemoryEngine 单测、导入导出往返测试。
- 真机：安装 APK → 核心路径走查（会话/角色扮演/编辑/分支/群聊/导出导入）→ 截图与日志存证；`DeviceSelfTest` 择机运行（避开自动卸载）。

### 阶段 3：UI/UX 与规范对齐（G4/G8）
- 按体系做视觉/交互验收：主题、系统栏、键盘、字号缩放、无障碍、空/加载/错误/离线状态；补齐 PLAN 中承诺的导航与列表能力（或正式调整范围）。

### 阶段 4：独立审查与交付（G8–G10）
- 独立审查（另起角色/子代理）按证据逐项标 PASS/FAIL/NOT RUN/BLOCKED；修复 P0/P1 后回归；更新 `docs/STATUS.md` 与交付报告。

## 7. 状态标注（本轮验证）
| 项 | 状态 |
|---|---|
| 源码清点/接线核查 | PASS |
| `:app:compileDebugKotlin` | PASS |
| `:app:testDebugUnitTest`（38/38） | PASS |
| `:app:assembleDebug` | PASS（up-to-date） |
| Lint | BLOCKED（离线缺 lint-gradle 构件） |
| 真机安装/渲染/交互 | NOT RUN（本轮未操作设备） |
| 迁移/引擎/UI 测试 | NOT RUN（尚未编写） |
| 产品能力结论 | INFERRED（代码静态证据充分，未做真机运行验证） |
