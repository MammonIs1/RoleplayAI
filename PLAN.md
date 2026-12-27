# AI 对话与沉浸式角色扮演平台 — 开发规划书

版本：v1.0 ｜ 日期：2026-12-22 ｜ 状态：规划完成，待进入 P0
工作区：`/root/Qwen4`（本项目根目录；`novelread_work/` 为参考 APK 分析产物，不属于本项目代码）

---

## 1. 环境检查结论

| 项目 | 实测结果 |
|---|---|
| 宿主 | Android 16 手机（vivo V2546A / PD2546，aarch64），proot Ubuntu 24.04 |
| CPU/内存/磁盘 | 22G RAM（可用约 8G）；磁盘可用 147G |
| JDK | OpenJDK 21.0.13（java/javac）✓ |
| 构建工具 | node/npm/pnpm ✓、git ✓、aapt2 ✓、apktool ✓、adb ✓ |
| Android SDK | 已安装 cmdline-tools + platforms;android-35 + build-tools;35.0.0 + platform-tools ✓ |
| Gradle | 未预装 → 使用项目内 Gradle Wrapper（services.gradle.org 可达 ✓） |
| 网络 | dl.google.com ✓、services.gradle.org ✓、registry.npmmirror.com ✓ |
| 真机 | adb 已识别设备（transport 1），可 `adb install` 直接验收 ✓ |
| 设备操控 | mcp__phone 工具可用（读屏/截图/安装确认） |

**结论**：具备在真机上构建、安装、验收原生 Android APK 的完整条件。无模拟器，验收以真机 + adb + 截屏/uiautomator 为准。

## 2. 主工作区项目与 APK 检查

### 2.1 已有产物盘点
- `novelread_work/`：上一会话的 APK 分析/重打包产物（红果系应用去广告版），含 apktool 解包（`manifest_dec/`、`res_dec/` 完整资源解码）、smali、变更说明。**不可复用为本项目代码**，仅作设计研究素材。
- 工作区内无既有应用工程，本项目从零建立，不覆盖任何现有文件。

### 2.2 APK 识别
| APK | 包名 | 版本 | 厂商 | 用途 |
|---|---|---|---|---|
| novelread_analysis.apk（393MB） | com.phoenix.read 红果免费短剧 | 7.4.9.32，targetSdk 35 | 字节跳动 | 设计研究（主参考） |
| manju_adfree.apk（163MB） | com.kylin.read 红果免费漫剧 | 7.4.9.32，同上 | 字节跳动 | 设计研究（同设计族，互证） |
| /root/workspace/.../chatgpt-*.apk | com.openai.chatgpt | 1.2026.314 | OpenAI | **位于主工作区之外，按任务书 16.1 范围限定，不作为参考来源** |

### 2.3 设计参考记录（任务书 16.2）
| 项目 | 内容 |
|---|---|
| APK 名称 | 红果免费短剧 / 红果免费漫剧（同族互证） |
| 分析方式 | 静态资源与代码分析：apktool 全量资源解码（14113 个 XML）、aapt2 资源表（12.8 万行）、smali、assets（274 个 Lottie、字体、Lynx 包）。按用户指示**不做运行观察** |
| 参考页面 | 沉浸信息流（MediaFeedActivity）、评论/社区页、底部弹层、AI 机器人入口（AI_BOT_SUBSCRIPTION）、Lynx 混合页 |
| 交互方式 | 资源层证据：res/anim + res/animator 转场、Lottie 微动画（25fps、深/浅双版本）、0.5dp 发丝分割线、-night 全量深色资源 |
| 借鉴细节 | 见 7.1 设计令牌（深色画布 #161823 系、4dp 间距网格、文字透明度层级、12/14/17sp 字阶、Lottie 双主题微动画、发丝边框、沉浸 feed 手势） |
| 对应页面 | 聊天主界面、角色/世界库、设置、空/加载/错误状态 |
| 实现方案 | 提炼为自研 Design System（第 7 节），不复制其品牌色值、字体文件、Lottie 素材与任何受保护资源 |

## 3. 技术路线决策

### 3.1 候选对比
| 方案 | Insets/手势/动画 | 本机可构建性 | 结论 |
|---|---|---|---|
| **原生 Kotlin + Jetpack Compose** | 一等公民（edge-to-edge、WindowInsets、gestures、动画、Lazy 虚拟化） | Gradle+AGP 纯 JVM 工具链，aarch64 可跑；JDK21 ✓ | **选用** |
| Flutter | 好，但自绘控件树，系统手势/无障碍需桥接 | linux-arm64 宿主非官方支持，需源码编译引擎，不可行 | 否决 |
| React Native | 新架构手势/动画需额外库 | 需 NDK+Hermes 交叉编译，链路重、问题多 | 否决 |
| Web 套壳（PWA/WebView） | Insets/手势/性能均受限 | 易 | 任务书明令禁止作为最终原生产品，否决 |

### 3.2 最终技术栈
| 层 | 选型 | 说明 |
|---|---|---|
| 语言/UI | Kotlin 2.0.x + Jetpack Compose（Material 3 + 自研 Design Token） | 声明式 UI，手势/动画/Insets 原生支持 |
| DI | 手工 AppContainer（不用 Hilt） | 减少注解处理开销，本机可控 |
| 存储 | Room（SQLite）+ 迁移脚本；API Key 用 Android Keystore AES-GCM 字段级加密 | 全部核心数据持久化，支持导出/备份 |
| 网络 | OkHttp 4 + SSE 流式；kotlinx-serialization | 模型调用与流式输出 |
| 图片 | Coil 3 | 头像/多模态占位 |
| Token 估算 | 自研启发式估算器（CJK≈1 token/字，拉丁≈4 char/token，按模型校准系数），UI 标注「估算」 | 零依赖；后续可换 jtokkit |
| 构建 | Gradle Wrapper 8.9 + AGP 8.5 + compileSdk 35 / minSdk 26 / targetSdk 35，JDK 21 | `org.gradle.jvmargs=-Xmx3g`，Kotlin daemon 2g，适配 8G 内存 |
| 测试 | JUnit5（单元/仓储）+ adb 真机验收脚本 | 消息编辑 6 项测试为硬门槛 |

### 3.3 工程结构（单 Gradle 模块，包级分层；规模扩大后再拆模块）
```
app/src/main/java/ai/roleplay/
  core/        # 数据模型、Token 估算、工具
  data/        # Room（entity/dao/db/migration）、repository、provider 实现
  domain/      # use case、ContextBuilder、PromptEngine、Orchestrator、MemoryEngine
  ui/          # Compose 页面、组件、DesignSystem、navigation
  di/          # AppContainer
```

## 4. 产品架构

```
┌─────────────────────────── UI 层 (Compose) ───────────────────────────┐
│ 聊天/角色扮演/群聊/对抗 角色库 世界库 记忆 关系 场景事件 Prompt/Inspector │
│ 供应商/模型 Agent/调度 上下文面板 数据管理 设置/主题                      │
└───────────────┬───────────────────────────────────────────────────────┘
                │ ViewModel → UseCase
┌───────────────▼─────────────── 领域层 ────────────────────────────────┐
│ ChatUseCase  EditMessageUseCase  RegenerateUseCase  BranchUseCase     │
│ Orchestrator(调度)  ContextBuilder(上下文)  PromptEngine(模块/预设)    │
│ MemoryEngine(记忆)  WorldStateEngine  RelationshipEngine              │
└───────────────┬───────────────────────────────────────────────────────┘
                │ Repository 接口
┌───────────────▼─────────────── 数据层 ────────────────────────────────┐
│ Room(消息/版本/分支/角色/世界/世界书/记忆/关系/Prompt/配置)              │
│ ModelProvider 接口 → OpenAiCompat / Gemini / Anthropic / Custom        │
│ ModelRouter(会话/角色/Agent/任务级 + 故障切换)   KeyStore(加密)         │
└───────────────────────────────────────────────────────────────────────┘
```
依赖方向单向：ui → domain → data → core。domain 不依赖 Android 框架（纯 JVM，可单测）。

## 5. 数据结构设计（核心不变量优先）

### 5.1 消息/版本/分支模型（任务书第八部分，最高优先级）
```
conversations(id, title, mode[chat|roleplay|group|arena|custom], active_branch_id,
              model_config_id, prompt_preset_id, archived, tags_json, created_at, updated_at)

messages(id, conversation_id, speaker_id, speaker_type[user|character|agent|narrator|judge|system|tool],
         created_at)                          -- 只存身份，不存内容

message_versions(id, message_id, content, content_type, metadata_json,
                 source[user_input|user_edit|ai_generation|import|insert],
                 parent_version_id, model_config_id, params_json, created_at)
                                             -- 内容只存在于版本中；编辑=新增版本

branches(id, conversation_id, name, parent_branch_id, fork_message_id,
         fork_position, is_main, created_at)

branch_messages(branch_id, position, message_id, version_id)   -- 唯一联合索引
                                             -- 分支=有序(消息,锁定版本)序列；
                                             -- 编辑只改当前分支中该消息的 version_id 指向
```
**不变量**：
1. 编辑消息 M = 新建 version + 仅更新当前分支 branch_messages 中 M 的 version_id；其余行零改动；**不调用模型**。
2. 上下文构建只读当前活跃分支的 branch_messages（按 position），加载锁定版本；构建过程绝不回写 messages/versions。
3. 重新生成 = 用户显式触发：对指定 AI 消息新建版本并更新 pin（或先建分支）；旧版本保留。
4. 插入/删除只增删 branch_messages 行；删除为软删（保留行+deleted 标记）支持撤销。
5. AI 生成任务、记忆更新、世界状态更新是独立事务，各有来源记录；消息编辑默认不触发任何记忆/世界状态重算。

### 5.2 其余核心表（摘要）
- **角色**：characters(id, name, avatar_uri, world_id, model_config_id, prompt_override, system_prompt_extra, visibility_json) + character_fields(id, character_id, key, label, type[text|number|bool|list|json], sort_order, in_prompt, visible_to_others, ai_editable, value_json) + character_behavior_rules(character_id, rule_text, enabled, sort_order)
- **世界**：worlds(id, name, summary, fields_json, time_system_json) + worldbook_entries(id, world_id, category, title, content, keywords_json, regex, priority, always_active, activation_conditions_json, token_budget, enabled, weight, ref_entry_ids, sort_order) + world_states(id, world_id, scope[global|conversation], key, value_json, type, updated_at, source) + world_state_history(id, state_id, old_json, new_json, source_message_id|manual|rule, created_at)
- **记忆**：memories(id, scope[short|long|private|shared|relationship|plot|fact], owner_id, fact_class[confirmed|subjective|inferred|unconfirmed|expired], content, weight, pinned, source[manual|message:<id>|rule:<id>], created_at, updated_at, expires_at) + memory_events(id, memory_id, action[create|update|merge|expire|delete|conflict], before_json, after_json, source, created_at)
- **关系**：relationships(id, world_id|conversation_id, from_id, to_id, rel_type, dims_json[亲密/信任/好感/敌意/依赖/自定义], stage, updated_at) + relationship_history(id, rel_id, dim, old, new, evidence, created_at)
- **场景/事件**：scenes(id, world_id|conversation_id, name, content, time_ref, status)；events(id, world_id|conversation_id, title, content, time_ref, status, participants_json)
- **模型**：providers(id, name, base_url, protocol[openai_compat|gemini|anthropic|custom], api_key_enc, default_model, timeout_ms, max_retries, concurrency, headers_json, extra_params_json, enabled) + model_configs(id, provider_id, model, params_json[temp/top_p/max_tokens/stop/reasoning], capabilities_json[可手动修正], fallback_config_id, name)
- **Agent**：agents(id, name, character_id?, role[narrator|judge|director|simulator|tool|custom], prompt, model_config_id, memory_scope_json, visibility_json, tool_ids_json, behavior_rules_json, gen_params_json)
- **Prompt**：prompt_presets(id, name, parent_preset_id, version, modules_json) —— modules 为有序数组：{id, type, position[system_head|system_tail|developer|user_prefix|context|history|suffix], content|template_ref, priority, enabled, activation_condition_json, override_of}
- **检查器**：prompt_builds(id, conversation_id, agent_id, built_at, total_tokens, budget, modules_json[每模块: type/source/priority/tokens/truncated], final_messages_json, truncations_json)
- **配置**：settings(key, value_json)；api_keys 加密存 providers 表。

### 5.3 消息编辑与上下文同步流程（核心验收路径）
```
用户点击消息M[编辑] → 弹编辑框(预填 M 在当前分支的锁定版本内容)
  ├─ [仅保存] → TX{ insert message_version(source=user_edit, parent=旧版本)
  │              update branch_messages set version_id=新 where branch=活跃 and message=M }
  │            → 刷新消息列表 → 结束。零模型调用，零其他行改动。
  ├─ [从此处继续] → 以 M 为 fork 点创建新分支(复制 ≤M 的 branch_messages) → 切到新分支
  │              → 用户显式点[生成] → Orchestrator 用新分支上下文请求模型 → 新版本写入新分支
  ├─ [重新生成此回复](AI消息) → 新建版本 pin 到当前分支(旧版本保留) → 显式生成 → 新版本替换 pin
  └─ [从此处创建分支] → 建分支不生成，用户自行操作
后续任何模型请求：ContextBuilder 读活跃分支 branch_messages(position 序) → 锁定版本内容
               → PromptEngine 组装(角色卡/行为规则/世界书激活/记忆/关系/场景) → 预算裁剪
               → ChatRequest + prompt_builds 审计记录
```

### 5.4 多智能体调度流程
```
Orchestrator.onUserMessage(conv) → 读取调度策略(固定/轮流/自主/导演/事件/条件/随机/并行)
  → 逐回合：选择发言 Agent(策略) → 构建该 Agent 隔离上下文(可见消息/私有记忆/共享记忆/关系)
  → 该 Agent 专属 model_config 请求 → 流式写入新版本(发言者=该 Agent)
  → 护栏：最大调用次数、同 Agent 连续发言上限(防循环)、超时、失败→备用模型或错误节点
  → 回合结束条件满足 → 等待用户
角色隔离：每个 Agent 的可见性由 visibility_json 决定(消息级/角色级/记忆级)，不默认共享全量上下文
```

### 5.5 记忆提取流程（规则授权制）
```
默认：仅手动新增/编辑记忆。AI 自动提取需会话级开关 + 规则(每N条消息/显式标记/事件触发)
触发 → 独立模型调用(可用廉价备用模型) + 专用提取 Prompt → 产出候选记忆
  → 按规则配置：自动提交(写入 memories, source=rule:<id>) 或 待用户确认队列
  → 冲突检测：同 owner+subject 谓词 → 标记 conflict, 生成 memory_events, 提示用户合并/替换
  → 用户编辑历史消息 ≠ 剧情事件：不触发记忆/世界状态重算；用户显式要求重算时先展示影响预览
```

## 6. 页面结构（信息架构）

```
底部导航：会话 | 角色 | 世界 | 创作(+) | 设置
├─ 会话：列表(普通聊天/角色扮演/群聊/对抗 分型, 搜索/归档/标签) → 聊天页(全模式共用)
│   └─ 聊天页：消息流(长按菜单/滑动切版本/插入/分支) + 输入区(角色/场景/模型状态/停止)
│       └─ 抽屉：分支管理 | 上下文面板 | Prompt Inspector | 记忆速览 | 关系速览
├─ 角色：角色库 → 角色编辑器(结构化字段+自定义字段设计器+行为规则+专属模型/Prompt)
├─ 世界：世界库 → 世界编辑器(字段/世界书管理/世界状态+历史) | 关系网络 | 场景 | 事件
├─ 创作(+)：新建会话(选模式/角色/世界/Preset) | 新建角色 | 新世界 | 导入
└─ 设置：供应商与模型 | Agent 与调度 | Prompt/Preset 管理 | 记忆管理 | 数据备份/导入导出
         | 主题与外观 | 关于
```
高级配置渐进披露：聊天页抽屉收纳上下文/Inspector/记忆，不隐藏核心能力。

## 7. UI/UX 设计方案

### 7.1 Design System（源自红果代码分析，自研实现，不复制其素材）
| 令牌 | 取值（参考→本项目） |
|---|---|
| 深色画布 | 参考 #161823/#1D1F2A → 自研 `canvas=#141620`、`surface=#1C1F2B`、`surfaceHigh=#252938` |
| 浅色画布 | 参考 #F8F8F8/#F1F1F2/#E8E8E9 → `canvas=#F7F7F8`、`surface=#FFFFFF`、`surfaceDim=#EEEFF1` |
| 强调色 | 参考红系(#FE2C55/#FE3824/#FF6E26/#FACE15) → 默认自研珊瑚红 `accent=#E8564B`，**用户可自选**（预设 8 色+自定义） |
| 文字层级 | 参考白字透明度阶(100/90/60/50/12/8/5/3%) → 语义化 onSurface/onSurfaceDim/onSurfaceFaint + 分隔线 12% |
| 间距 | 4dp 网格：4/8/12/16/20/24/32/48（与参考一致的行业通用网格） |
| 字阶 | 12/14/16/20/24/30sp；强调用 medium 字重（参考 sans-serif-medium 用法） |
| 圆角 | 8/12/16/24；卡片 16，弹层顶部 24，按钮 12 |
| 边框 | 发丝分割线 1dp@xxhdpi（参考 0.5dp），半透明叠加 |
| 材质 | 玻璃层仅用于弹层/输入区（Compose 12+ blur，低版本降级半透明）；不牺牲可读性 |
| 动效 | 120/200/320ms，cubic-bezier(.2,0,0,1)；尊重系统「减少动态效果」 |
| 主题 | 深色/浅色/跟随系统 + 强调色自定义；全组件双主题 |

### 7.2 手势地图（含系统返回冲突防护）
| 手势 | 行为 | 防护 |
|---|---|---|
| 消息长按 | 操作菜单(编辑/重新生成/插入/分支/删除/复制/引用/版本) | 编辑与重新生成为独立菜单项 |
| 消息左右滑 | 切换该消息版本（带版本指示器） | 屏幕左右 24dp 边缘不触发，避免与系统返回手势冲突 |
| 消息双击 | 复制 | — |
| 下拉消息流 | 加载更早历史 | 回弹动画 |
| 输入框上滑 | 展开多行 | 键盘联动 |
| 返回键 | 聊天页→会话列表；弹层优先关闭 | OnBackPressedDispatcher 统一调度 |

### 7.3 状态完整性
每个可交互组件实现：正常/按下/选中/禁用/加载/成功/失败/空/异常 9 态；空状态带引导动作；错误状态带重试；加载用骨架屏/Lottie 风格微动画（自研素材）。

## 8. 分阶段开发计划与验收标准

### P0 技术底座（先行验证构建链）
- **P0-0 构建链验证**：Gradle wrapper + AGP + Compose hello-world → `adb install` 真机启动截图。失败则立即调整（降 AGP/关 daemon/调内存）。
- P0-1 工程骨架 + Design System（令牌/主题/基础组件：按钮/卡片/弹层/输入区）+ 导航。
- P0-2 Room 全量 Schema v1 + 迁移机制 + **消息编辑核心**（EditMessageUseCase/ContextBuilder/版本/分支）+ 单元测试覆盖任务书 8.9 测试一~六。
- P0-3 模型接入层：Provider 接口 + OpenAiCompat 适配器 + SSE 流式 + 供应商/模型管理页（Key 加密存储、连通性测试按钮）。
- P0-4 普通聊天：会话管理、流式输出、停止、重新生成、消息编辑/删除/插入 UI、上下文面板雏形、设置页。
- **验收**：真机上真实调用模型完成多轮对话（需用户提供一个 API Key 测试）；数据杀进程后持久；**8.9 六项测试全绿（硬门槛）**；导入导出 JSON 可用。

### P1 角色扮演基础
角色卡(含自定义字段设计器)/角色编辑器/行为规则/角色专属模型与 Prompt/1v1 角色扮演聊天/世界观基础/世界书基础(关键词+正则+常驻+优先级+预算)。
**验收**：两个角色配不同模型不同 Prompt，同会话互动，各自输出风格与设定真实可辨（模型请求日志佐证）；世界书条目按关键词激活/不激活可验证。

### P2 多角色系统
Orchestrator(策略: 固定/轮流/自主/导演/事件/随机/并行)、Agent 隔离上下文(可见性)、多角色群聊、A vs B 对抗(裁判/胜负条件/回合控制)、多对多。
**验收**：3 角色群聊中各角色独立模型/独立记忆空间，请求日志证明上下文隔离；对抗模式完整回合可保存回放；防循环护栏触发有效。

### P3 记忆与世界状态
七类记忆/事实分类/冲突检测/合并/失效/来源追踪/审计；关系网络(结构化维度+历史)；动态世界状态+变化历史；场景/事件系统；记忆回溯 UI。
**验收**：记忆经规则触发自动提取(开关控制)、手动编辑、冲突提示、来源可追溯；世界状态变更留痕可回滚；关系变化有证据链。

### P4 高级能力
消息多版本 UI 完善/历史分支管理(创建/切换/重命名/删除/比较/设主线)/Prompt Inspector(模块级来源+Token+截断审计)/高级 Preset(继承/覆盖/导入导出)/知识库/插件框架/多模态接口预留/高级 UI 自定义/高级数据管理(备份恢复校验)。
**验收**：Inspector 可追踪任意一段提示词的配置来源；分支比较真实；六项消息测试在 UI 层复测通过；备份→清空→恢复数据一致。

每阶段交付物：可安装 APK + 阶段测试记录（docs/testing/phaseP*.md）+ 未完成/已知问题清单更新。

## 9. 测试体系
- 单元（JVM）：编辑隔离、上下文构建、Token 预算、调度策略、记忆冲突 —— domain 层纯 JVM 可全量覆盖。
- 仓储集成（Room in-memory）：版本/分支/软删/撤销。
- 真机验收：adb install + mcp__phone 读屏/截图 + uiautomator dump 关键路径；长对话(500+消息)滚动性能；键盘/深色/横竖屏。
- 模型联调：用户提供的 Key 实测 OpenAI 兼容 + 至少一种其他协议。
- 所有结果写入 docs/testing/，未测功能不得标记完成。

## 10. 已知技术风险
| 风险 | 影响 | 缓解 |
|---|---|---|
| proot ARM 上 Gradle/AGP 构建慢或内存紧张 | 迭代速度 | P0-0 先验证；jvmargs 调优；必要时 daemon 策略降级 |
| Token 启发式估算有误差 | 预算精度 | UI 标注估算；预留 jtokkit 升级位 |
| 参考 APK 资源名被混淆(AndResGuard) | 设计提取精度 | 已用 aapt2 资源表+values 解码补偿；关键值均已提取 |
| 无模拟器，真机验收为手动环 | 回归成本 | adb 脚本化安装/截屏/uiautomator；核心路径单测兜底 |
| 8G 内存同时跑 Gradle+设备 | 构建失败 | 构建时避免并行大任务；Kotlin daemon 限内存 |
| 红果品牌素材受版权保护 | 合规 | 仅借鉴设计模式，令牌自研，素材全部自制 |

## 11. 交付物清单（对应任务书第二十一部分）
可运行项目+源码（本工作区）、数据库结构与迁移（data/db）、模型接入/API 配置说明（docs/providers.md）、角色卡/世界书/Prompt/Agent/记忆/消息版本与分支/精确编辑机制说明（docs/*.md，随阶段产出）、UI/UX 规范（docs/design-system.md）、测试记录（docs/testing/）、未完成与已知问题（docs/STATUS.md，持续更新）、后续路线（本文件第 8 节）、APK+构建配置+安装说明+真机测试记录。

## 12. 立即下一步
1. P0-0：搭建 Gradle 工程，hello-world Compose 构建 + 真机安装验证（构建链硬验证）。
2. 通过后进入 P0-1/P0-2（骨架 + 消息编辑核心 + 测试）。