# P0 阶段测试记录

## 消息编辑语义测试（任务书 8.9 / docs/message-system.md 第 5 节）

- 执行时间：2026-12-22 12:06（+08:00）
- 执行环境：proot Ubuntu 24.04 aarch64，JDK 21，Gradle 8.9，AGP 8.5.2，Kotlin 2.0.20
- 执行命令：`gradle :app:testDebugUnitTest`（JVM 单元测试，无需设备）
- 结果：**BUILD SUCCESSFUL；tests=10, failures=0, errors=0, skipped=0，耗时 0.107s**
- 原始结果文件：`app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.domain.MessageEditSemanticsTest.xml`

| 测试 | 内容 | 结果 |
|---|---|---|
| T1 | 单条消息编辑：仅目标消息变化，其余版本/pin/内容逐字不变 | 通过 |
| T2 | 局部词编辑：只改一个词，其他文字原样 | 通过 |
| T3 | 上下文同步：后续请求使用修改后版本，旧内容不再进入上下文，后续消息不被改写 | 通过 |
| T4 | 不自动调用模型：编辑/插入/删除/版本切换均零模型调用（FakeProvider.callCount==0） | 通过 |
| T5 | 重新生成隔离：仅目标消息 pin 变化，旧版本保留，请求上下文=目标之前消息 | 通过 |
| T6 | 分支保护：fork 后在新分支编辑，原分支 pin 与内容完整保留 | 通过 |
| T7 | 插入不触发模型，后续生成使用含新消息的上下文（扩展测试） | 通过 |
| T8 | 删除为软删且可撤销，撤销后序列完全恢复（扩展测试） | 通过 |
| T9 | 版本切换：全部版本保留，上下文随 pin 切换（扩展测试） | 通过 |
| T10 | 编辑不触碰会话/分支/消息实体，唯一变化=+1 版本+1 pin（扩展测试） | 通过 |

## 构建链验证（P0-0）

- `gradle assembleDebug` → BUILD SUCCESSFUL in 18s，产出 app-debug.apk（9,444,980 字节）
- md5：ef6af90f00cd7154e7af1c9510c54a2b（构建产物与 /sdcard/Download/DSH-Go/roleplayai-p0-0-hello.apk 一致）
- 设备安装：按用户要求改由用户手动安装（vivo 安装确认需本人操作）
- 环境约束及解法见 docs/STATUS.md「已知问题」第 3 条

## P0-1 UI 骨架构建验证（2026-12-22 12:21）

- `gradle :app:assembleDebug` → BUILD SUCCESSFUL in 19s；APK 20,884,138 字节
- md5：f590926c8c10a76f0188f31f49859dc5（构建产物与下载目录副本一致）
- 测试复跑：10/10 通过（04:21:32）
- 真机渲染验证：待用户手动安装后进行（mcp__phone 只读观察）

## 真机验证记录（2026-12-22 13:27–13:40，vivo V2546A / Android 16）

| 项 | 结果 | 证据 |
|---|---|---|
| 安装运行 | 通过 | 用户手动安装（13:17 首装，13:27 更新） |
| 主屏渲染 | 通过 | 浅色主题、空状态、底部导航、FAB 正常 |
| 状态栏（浅色） | 通过 | 原图顶部 140px 为 app 画布透色；深色图标 292–492 像素，对比度正确 |
| 状态栏（深色） | 通过 | `cmd uimode night yes` 后画布实测 (20,22,31)=#141620 与令牌一致；浅色图标清晰；已恢复浅色 |
| 会话创建 | 通过 | 新建会话→弹窗→创建→列表显示「验证会话 · 普通聊天」 |
| 消息发送 | 通过 | 输入→发送→气泡右对齐上屏；输入框清空、发送禁用 |
| 持久化 | 通过 | `am force-stop` 后重启，会话与消息完整保留（Room 真机验证） |
| 键盘 | 通过 | 输入聚焦后键盘弹出，输入区不被遮挡（imePadding 生效） |
| 横屏 | **受环境限制** | vivo/Android 16 静默忽略 `settings put system user_rotation`（put rc=0 但 get=0，mRotation=0）；无头环境无法物理转动。布局为 Compose 自适应+动态 Insets，代码层面无固定方向假设；标记为未验证 |

### 发现并修复的缺陷
1. **FAB 颜色**：M3 默认 primaryContainer 映射到半透明 accentDim → 淡粉+黑图标。改为显式 accent 实色+白图标。
2. **底部导航**：M3 默认淡紫容器/指示器。改为 surface 容器 + accent 选中色 + 16% accent 指示器。
3. **状态栏下空档（用户指出红框非状态栏）**：根 Scaffold 消费状态栏 top inset 后，页面内 TopAppBar 再次消费 → 双重内边距产生一段 app-bar 高度空档。修复：页面 TopAppBar `windowInsets = WindowInsets(0)`，由根容器统一处理状态栏区域。待新包复验。

## P0-3 模型接入层（2026-12-22 15:00）

- 单元测试：OpenAiCompatProviderTest 7/7（请求体构造/SSE delta 解析/[DONE] 忽略/非流式兜底/畸形 JSON 不崩溃/非流式解析）+ 消息编辑 10/10，共 17/17 全绿
- DB v2 schema 已导出（7 表）；v1→v2 迁移含 providers/model_configs 建表 + conversations.modelConfigId 补列
- 真机联调（待办）：需用户提供任一 OpenAI 兼容 API Key（DeepSeek/Kimi/OpenRouter 等），验证连通性测试 → 流式对话 → 停止生成 → Key 不出现在导出/日志

## 闪退修复记录（2026-12-22 15:48）

- 现象：覆盖安装 P0-3 包后启动即崩（logcat：`Migration didn't properly handle: model_configs`）
- 根因：手写迁移 SQL 与 Room 实体推导 schema 两处不一致——① 列写了 `DEFAULT '{}'`/`DEFAULT 0` 等，而实体未声明 `@ColumnInfo(defaultValue)`，Room 期望无默认值；② 索引名 `idx_model_configs_provider` ≠ Room 规范名 `index_model_configs_providerId`
- 修复：迁移 SQL 去掉全部 DEFAULT 子句 + 索引名改为 Room 规范（AppDatabase.kt MIGRATE_1_2）
- 验证：迁移失败时事务回滚，设备库仍为 v1，覆盖安装修复包后正常迁移；17/17 测试全绿
- 教训入库：Room 手写迁移必须对照 schemas/*.json 逐列核对（notNull/默认值/索引名/外键），后续阶段新增表时先看导出 schema 再写迁移

## UI 重构构建验证（2026-12-22 20:42）
- `gradle :app:assembleDebug` → BUILD SUCCESSFUL in 19s；APK 26,108,814 字节，md5 5f79869c87ba202e05c321525a1c3d54
- 单元测试 31/31 全绿（21 适配器 + 10 消息编辑）
- 结构变化：SETTINGS（首页入口）→ PROVIDERS（列表）→ provider/{id}（详情：编辑/拉取/模型列表/拖拽/思考档位/测试）；STATS 加返回键
- 待真机复验：拖动手感、详情页导航、底部弹层选择器、新字阶渲染

## 拉取保留已选 + 模型参数编辑页（2026-12-22 21:32）
- 拉取对话框：已添加模型预勾选并标「已添加」；确认可选「保存后顺序：默认（厂商分组）/ 已选在前」；选后者写入 sortOrder（进入手动模式，可继续拖动微调）
- 模型行点击 → 独立参数编辑页（model/{configId}）：显示名、思考（自动检测展示+模式覆盖 无/恒开/开关/档位+档位选择）、采样参数（temperature/top_p/max_tokens/seed 数值键盘、stop 文本、presence/frequency_penalty）、备用模型（失败切换，单选）；空字段不发送
- 适配器新增 presence_penalty/frequency_penalty/seed 透传；34/34 测试全绿；APK md5 c5f572daeac9b1a3640af6bec2cb1224
- 待真机复验：预勾选、已选在前落库、编辑页保存后详情页刷新

## 会话级参数 + 滑块 + 探测修正（2026-12-22 21:49）
- DB v5：conversations.temperature（会话温度覆盖）；迁移 4→5
- 模型选择弹层：本会话参数区（思考档位含关闭/超高/最大，会话覆盖 > 模型配置；温度滑块 0–2 带默认chip；「全部参数」直达模型编辑页）
- 编辑页：temperature/top_p/penalties 改滑块+精确填空；新增「自定义参数 JSON」（extra 合并进请求体，不覆盖标准项）；适配器支持 extra 透传
- 拉取对话框：每行加完整标识符小字（含厂商前缀，不让用户猜来源）
- 已选在前：写入后回读校验，结果卡显示「已按已选在前排序 N 个模型」便于确认
- 探测对话框：全部模型可见（启发式开关/恒开型标「开关型?/恒开型?」默认不勾、可强制勾选实测）；VM 不再强制跳过
- 参数诚实说明：OpenAI 兼容生态无「能力查询端点」，可调参数为人工维护的通用集 + extra JSON 兜底（与 DSH 同策略）
- 37/37 测试全绿；APK md5 f688dad1f9899b253d96e2e60d87c852；schema 5.json 导出

## 错误统计（2026-12-22 23:12）
- DB v6：generation_stats 增加 errorCategory/errorMessage（null=成功行）；迁移 5→6
- 生成异常分类入库：网络/认证/配额/参数/服务端/解析/取消/其他（ErrorClassifier 纯函数，9 断言测试）
- 统计页新增「错误」Tab：错误总览（分类计数+占比）、按分类（含最近错误原文）、按供应商/厂商/模型错误次数下钻；总览卡增加成功/失败/失败率
- 38/38 测试全绿；APK md5 f2608863241f15c27fc11174d391f2b5；schema 6.json 导出
- 注：用户主动「停止生成」不计入错误（属用户操作）

## P0-4 消息系统 UI + 数据管理（2026-12-22 23:32）
- 消息长按菜单（编辑与重新生成严格分离）：编辑（仅保存，零模型调用）/重新生成此回复（仅 AI 消息）/在此后插入用户消息/从此创建分支/版本(N)/复制/删除（软删+撤销条）
- 分支管理弹层：切换（radio）/重命名；新分支从消息菜单创建
- 上下文面板：当前分支有效历史逐条（#位置 角色_tok_预览）+ 总 token 估算（只读不发送）
- 数据管理页（设置→数据管理）：导出 JSON（会话/消息/全版本/分支/有效历史 → /sdcard/Download/DSH-Go/，不含 Key）+ 文件选择器导入（schemaVersion 校验，同 id 覆盖）
- 38/38 测试全绿；APK md5 54ae05c0c1ed88fa869da51e8968fc98
- 待真机复验：长按菜单全链路（T1–T6 UI 复测）、分支切换后消息渲染、导入导出往返一致性

## P0-4 真机复测（2026-12-23 03:10–03:20，用户安装 54ae05c0 后）

| 项 | 结果 | 证据 |
|---|---|---|
| 消息菜单（长按） | 通过 | 用户消息正确隐藏「重新生成」，单版本隐藏「版本」项 |
| T1/T2 UI 编辑 | 通过 | 仅第二条更新为「已编辑 V2」，第一条逐字不变 |
| T9 版本切换 | 通过 | 版本(2) 双向切换，气泡随 pin 恢复/更新 |
| T6 分支 | 通过 | 从消息建分支 → 分支页 ●分支1/○主线 → 切回主线内容完整 |
| T8 删除/撤销 | 通过 | 软删出列表 + 撤销条恢复 |
| T3 上下文同步 | 通过 | 上下文面板显示 2 条、第二条为编辑后 V2 内容、24 tok 估算 |
| 数据导出 | 通过 | JSON 落盘 3 分支/6 有效历史行/版本链 USER_INPUT+USER_EDIT，schemaVersion=1 |

## 七项用户反馈修复（2026-12-23 07:50，APK 9d3f2a60…39a8，DB v7）
1. 导入闪退：根因=导入暂存文件写到了不可写路径（/data/data/roleplayai_import.json）；改为应用私有 filesDir，文件选择器回调不再崩溃
2. 拖动无响应：draggableHandle 默认 Press 手势与 LazyColumn 滚动竞争失败；改 DragGestureDetector.LongPress（长按拖柄后拖动）
3. 已选在前：写入后回读校验 + 结果卡反馈「已按勾选优先排序 N 个模型」；语义明确化（勾选的在前，未勾选沉底）
4. 档位检测停止：取消标记改为逐档位检查 + activeProbeProvider.cancel() 取消进行中 HTTP 请求，立即生效
5. 自动标题：新建会话默认「新对话」；首轮发送后用会话模型（或首个可用模型）生成 ≤12 字标题（titleAuto=1，仅一次）；长按会话可重命名（titleAuto=0，永不自动更新）。DB v7 迁移
6. 输入框下方信息：压缩为单行（模型 · 思考 · 上轮耗时/token），会话累计移入上下文面板
7. 统计增强：时间范围筛选（全部/今天/本周/本月/今年，FilterChip）；每日 Token 折线图（Canvas）；模型 Token Top6 横向柱状图；次数与 token 已有；错误 Tab 同样受范围过滤
38/38 测试全绿；schema 7.json 导出
待真机复验：以上 7 项逐一手测

## 方案 A 第一批接线（2026-12-23 22:14）

- 命令：`./gradlew :app:testDebugUnitTest --offline` → BUILD SUCCESSFUL；**44/44**（ErrorClassifier 1、ModelVendor 6、OpenAiCompatProvider 21、ProviderRouter 2、MessageEditSemantics 10、RoleplayPromptBuilder 4）
- 新增测试：RoleplayPromptBuilderTest（角色卡/规则/世界书关键词与常驻/禁用/世界状态隔离/记忆 owner+过期过滤/关系/场景/知识库命中/全局模块/历史/预算裁剪/recordBuild 落库）；ProviderRouterTest（fallback 链跳过停用供应商、防环）
- 命令：`./gradlew :app:assembleDebug --offline` → BUILD SUCCESSFUL；APK 26,109,336 字节，md5 `6cd4ff45f84c9490f6321d67895f84c2` → `/sdcard/Download/DSH-Go/roleplayai-wired-20261223.apk`
- 未运行：Lint（离线缺 lint-gradle 构件，BLOCKED）；真机安装/交互（NOT RUN，待在用户安装后复验）；Data 导入导出往返（NOT RUN，无设备/无单测）。

## 方案 A 第一批真机验证（2026-12-25 04:25–04:50，vivo V2546A / Android 16）

| 项 | 结果 | 证据 |
|---|---|---|
| 安装旧包 6cd4ff45… | 通过 | 用户在 vivo 安装确认弹窗授权后 `adb install -r` Success |
| 启动/会话列表 | PASS | 会话列表 3 条（123/验证会话/123），截图 /tmp/airoleplay_4.png |
| 进入聊天页 | PASS | 顶部模型胶囊、消息气泡、思考过程、统计行均渲染（/tmp/airoleplay_3.png 前序 dump） |
| 模型选择弹层新控件 | PASS | 显示「本会话思考档位」模型默认/关闭/低/中/高/超高 chips 与「本会话温度 模型默认」滑块 |
| 思考档位落库 | PASS | 点击「高」→ 界面 思考:高；sqlite: conversations.reasoningLevel=`high` |
| 温度滑块落库 | PASS | 点击滑块 → 本会话温度 0.97；sqlite: conversations.temperature=`0.969348669052124` |
| 新包 b38b415d… 安装 | **BLOCKED** | vivo 超级守护页面 → 点击「授权本次安装」后弹出 vivo 账号密码验证（AccountVerifyActivity），需用户本人输入密码；adb install / pm install 均挂起 |
| 角色编辑器保存 | **FAIL→已修（未复验）** | ModalBottomSheet 内 Column 无 verticalScroll，保存按钮在屏幕外不可达 |
| 新建角色字段 | **FAIL→已修（未复验）** | 字段设计器 onSave 在 editingId==null 时为空操作，草稿字段被静默丢弃；已改为 DraftField 暂存随 saveCharacter 落库 |
| 世界书条目编辑框 | 代码审查 FAIL→已修（未复验） | AlertDialog 内容无滚动，字段多时可能不可达；已加 verticalScroll |

- 新包（b38b415dbf17803a3b19c6e39ebb482b）已复制到 `/sdcard/Download/DSH-Go/roleplayai-20261225.apk`
- 待用户授权安装后可继续：创建角色（含字段/规则）→ 创建世界书 → 角色扮演会话发消息 → 查看 Prompt Inspector 是否有模块记录 → 数据管理导出导入。

## 待测项（P0 验收前）

- [ ] Room 数据层（entity/DAO/迁移）行为与 InMemory 契约一致性（设备或 Robolectric）
- [ ] UI 层编辑/重新生成/分支操作复测 T1–T6（P0-4 后）
- [ ] 真机真实模型调用（需用户提供 API Key）
- [ ] 持久化（杀进程重启数据保留）
- [ ] 导入导出 JSON 校验