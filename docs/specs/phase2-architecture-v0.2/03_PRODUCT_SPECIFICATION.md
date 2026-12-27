# RoleplayAI 产品规格（目标产品定义）

> 版本：0.2-draft  
> 适用对象：产品、架构、Android 开发、AI Agent、测试与后续接手模型  
> 核心约束：通用 AI 客户端与智能体工作平台；RP 是并列场景。

## 1. 产品定义

### 1.1 一句话定义

RoleplayAI 是一个 Android 原生、以本地数据为基础、可连接多种模型和外部能力的 AI 工作平台：用户可以聊天、研究、创作、管理知识、委派 Agent 任务、操作工具并产出可持续编辑的成果；角色扮演只是其中一个场景。

### 1.2 产品目标

1. **统一入口**：一个客户端管理多模型、多供应商、多会话和多种 AI 工作模式。
2. **从回答到执行**：支持目标型任务、工具调用、多步骤执行、状态跟踪、暂停/恢复和交付物。
3. **上下文可控**：用户知道模型本轮看到了什么、为什么注入、预算如何分配、哪些内容被裁剪。
4. **成果可持续**：AI 产物不是只能留在聊天气泡中；可在工作区查看、编辑、版本化、导出和再次引用。
5. **场景并列**：通用助手、研究、创作、编程辅助、知识管理、角色扮演等共享同一 Runtime。
6. **本地优先**：会话、配置、知识、角色、项目和执行记录默认保存在设备；云端能力按需连接。

### 1.3 非目标

- 不把 RP 设为唯一主流程或唯一数据模型。
- 不在 Android 客户端直接实现完整桌面 IDE 或任意本地 Shell。
- 不把工具接入等同于 MCP，不把 MCP 等同于插件市场。
- 不承诺离线使用远程模型、远程搜索或远程代码执行。
- 不把模型生成的文本自动当作可信事实、记忆或执行结果。
- 不以“页面存在”“数据库有字段”作为功能完成标准。

## 2. 用户与核心场景

| 场景 | 用户目标 | 关键能力 | 产出 |
|---|---|---|---|
| 普通 AI 助手 | 快速问答、分析、写作 | 模型选择、上下文、搜索、附件、流式 | 答案/草稿 |
| 深度研究 | 多来源收集、比较、结论 | Web Search、文件读取、引用、任务计划 | 研究报告/资料库 |
| Agent 执行 | 委派多步骤任务并跟踪 | Agent Runtime、工具、子任务、审批、恢复 | 完成任务/执行日志 |
| 项目工作区 | 围绕长期目标持续工作 | 项目指令、文件、会话、知识、任务 | 项目成果 |
| 文件与知识 | 让模型理解用户资料 | 导入、解析、索引、检索、引用 | 知识条目/答案 |
| 创作与 Artifacts | 创建可查看/编辑的内容 | 文档、代码、表格、图表、HTML/交互预览 | 可编辑成果 |
| 多角色协作 | 多个 AI 角色分工或对话 | Agent/角色身份、群聊、可见性、轮次策略 | 多角色回复/模拟 |
| 角色扮演 | 保持角色、世界、关系和剧情一致 | 角色卡、Persona、Worldbook、状态、记忆、群聊 | 连贯剧情/角色互动 |
| 设备/游戏辅助 | 观察环境并按计划执行 | 视觉输入、动作工具、状态感知、护栏 | 可审计操作序列 |

## 3. 产品信息架构（建议）

底部主导航控制在 4 个一级入口，避免把所有模块塞入底栏：

1. **聊天**：最近会话、搜索、新建、模型快切。
2. **工作区**：项目、任务、Artifacts、文件与知识。
3. **智能体**：Agent 模板、运行中的任务、工具与 Skills。
4. **资源**：角色/世界、知识库、提示词、收藏、历史成果。

设置作为全局入口，不占底栏。RP 资源（角色、世界、群聊）作为资源与场景能力，而不是应用首页唯一中心。可通过“新建”入口选择普通对话、项目任务、Agent 任务或角色会话。

> IA 是目标方案，不是当前源码现状；应通过用户流程原型和真机验证后再定版。

## 4. 核心概念与对象边界

| 概念 | 定义 | 不应混淆 |
|---|---|---|
| Conversation | 一段对话及其分支、消息、当前模型配置 | Project / Task |
| Project | 长期目标的容器，聚合指令、文件、知识、会话、任务和产物 | 单个会话 |
| Task | 一次有目标、有状态、有结果的执行实例 | 一条用户消息 |
| Agent | 具备身份、指令、模型、工具权限、Skills 和执行策略的执行配置 | Character |
| Character | 对话中的角色身份/表现配置，可参与 RP 或一般多角色对话 | Agent Runtime |
| Tool | Runtime 可调用的原子能力，具有 Schema、权限、超时和结果 | Skill |
| Skill | 可复用知识/流程/参考资源包 | 可执行工具 |
| Hook | 在 Runtime 生命周期事件触发的确定性动作 | 模型自由决定的步骤 |
| MCP Server | 远端工具/资源/Prompt 服务 | 本地插件包 |
| Context Source | 可被上下文引擎检索/选择/注入的数据来源 | 只限 RP 的 Worldbook |
| Artifact | 由任务或对话产生、可独立查看/编辑/版本化的成果 | 普通消息文本 |
| Run | Agent/Task 的一次实际执行，含步骤、工具调用、模型调用和状态 | Task 定义 |
| Approval | 对高风险工具/动作的用户授权记录 | 普通确认弹窗 |

## 5. 功能规格

### 5.1 模型与供应商中心

**目标**：统一管理协议、供应商、模型配置、能力、参数和路由。

必须支持：
- Provider 与 ModelConfig 分离。
- 协议适配器独立，统一 ChatRequest/Stream/Event 接口。
- 能力声明：streaming、vision、tools、json_schema、reasoning、audio、video、context_limit、max_output。
- 模型能力优先使用显式配置/实测结果，不仅依赖模型名猜测。
- 参数优先级统一解析并展示来源。
- 主备路由、失败分类、重试策略、调用历史、首 token 延迟、Token 用量和估算标记。
- 密钥加密保存；默认备份不导出密钥；日志脱敏。

验收：
- 同一会话可切换两个真实 Provider，调用历史能证明实际路由。
- 参数覆盖优先级有单元测试。
- 未配置能力时明确显示未知，不假装支持。
- 网络取消/超时/失败时状态完整，不留下无限生成状态。

### 5.2 Chat 与消息系统

必须支持：
- 消息、消息版本、分支和分支消息 pin 分离。
- 编辑只改变目标消息版本与当前分支 pin。
- 重新生成产生新版本；继续生成有明确语义。
- 生成任务绑定创建时的 conversationId/branchId/modelConfigId/参数快照。
- 停止后保留部分结果并标记 partial/interrupted。
- 流式消息使用稳定身份，不因临时态切换而整棵重建。
- 多模态附件作为独立资产/引用，不把大文件直接塞入消息 JSON。
- 搜索会话和消息；导出/导入具备完整性校验。

验收：
- 编辑/切换分支/重新生成/停止生成的并发测试。
- 在生成期间切换分支，结果只能写入原任务绑定的分支。
- 任意分支消息版本可追溯。
- 删除会话时相关辅助数据按保留策略清理。

### 5.3 Context Engine

将现有 PromptEngine、ContextBuilder、Worldbook、Memory、Knowledge、Persona 和 Project Instructions 逐步统一为上下文管线。

上下文来源：
- 系统指令、应用/项目/会话/Agent 指令；
- 用户 Persona；
- Character/Agent 身份与行为规则；
- Skill 指令与参考资料；
- Context Source（知识库、Worldbook、文件、网页、记忆）；
- 当前会话历史与分支；
- 工具返回、任务状态、Artifacts；
- 用户临时指令与一次性覆盖。

管线步骤：
1. 收集候选来源；
2. 按作用域与权限过滤；
3. 触发规则/检索；
4. 去重、冲突检测和排序；
5. Token 预算；
6. 裁剪与保留锁定项；
7. 按模型协议序列化；
8. 记录完整构建快照与来源明细；
9. 供 Inspector 解释“为何注入/为何排除”。

验收：
- 每个模块有 sourceId、scope、priority、tokenCount、reason、truncated。
- 预算必须覆盖最终发送的全部内容。
- 锁定内容优先保留但不得突破硬性模型限制。
- 记忆事实要区分 confirmed / inferred / unconfirmed / expired。
- 编辑消息不自动篡改长期记忆；记忆更新应有候选/审阅策略。

### 5.4 Agent Runtime

**Agent 定义**与**Agent Run**必须分开。

Agent 定义：
- 名称、说明、系统指令；
- 模型策略与参数；
- 工具白名单与权限；
- Skills；
- 可访问的 Project/Knowledge/Memory scope；
- 子 Agent 委派策略；
- 生命周期 Hooks；
- 最大步骤数、预算、超时、并发和停止策略。

一次 Run：
- runId、taskId、agentId、parentRunId；
- 状态：queued → planning → running → awaiting_approval / paused → completed / failed / cancelled；
- 步骤序列：模型调用、工具调用、子任务、用户确认、结果写入；
- token/cost/duration 预算与实际值；
- checkpoint、错误、恢复点和输出。

必须支持：
- 计划预览（可配置：先计划后执行/直接执行）。
- 工具调用参数 Schema 校验。
- 风险分级与审批。
- 超时、取消、重试和幂等键。
- 步骤日志与结果回传。
- 任务暂停/恢复；应用进程被杀后状态可恢复或明确标为中断。
- 最大循环、最大工具调用、最大 token 和时间护栏。

### 5.5 Tools / MCP / Skills / Hooks

- Tool Registry：工具名称、描述、JSON Schema、实现类型、版本、权限、风险级别。
- Tool Gateway：统一鉴权、限流、超时、取消、结果大小限制、日志脱敏。
- MCP Client：先支持远程 Streamable HTTP；旧 SSE 作为兼容路径；不承诺 Android stdio。
- Skill Loader：导入目录/ZIP/仓库包；解析 `SKILL.md`、资源文件、版本和权限声明；按需加载，不默认全量注入。
- Hook Runner：固定事件集合，如 RunCreated、BeforeModelCall、BeforeToolCall、AfterToolCall、RunPaused、RunCompleted、RunFailed；Hook 必须有超时和失败策略。
- Extension Package：把 Skills、MCP Server 配置、Hooks 和工具定义打包；安装前展示权限。

### 5.6 Project Workspace 与 Artifacts

Project 聚合：
- 项目指令与默认模型策略；
- 文件与知识源；
- 会话；
- Agent Tasks / Runs；
- Artifacts；
- 决策、笔记和任务历史。

Artifact 类型首批：
- Markdown/纯文本文档；
- 代码与 JSON；
- 表格与图表；
- 图片/附件；
- HTML 预览（受沙箱限制）；
- 后续可扩展交互式应用/3D。

每个 Artifact：
- artifactId、projectId、sourceConversationId、sourceMessageId、sourceRunId；
- MIME/type、content reference、version、createdAt；
- 编辑状态、导出方式、权限和安全策略。

### 5.7 Knowledge / RAG

分阶段：
1. 文件导入与类型识别；
2. 文本抽取和元数据；
3. 分块、索引和增量更新；
4. 关键词检索；
5. 向量检索（需要可选本地/远端 Embedding 服务）；
6. 混合检索、重排、引用；
7. 权限过滤与来源追踪。

当前 `knowledge_files` + top2 关键词命中不能标记为完整 RAG。无 Embedding/向量索引/分块策略/引用定位时，应明确显示为关键词知识注入。

### 5.8 RP 与多角色场景

保留并增强：
- Character Card、Persona、Greeting、World、Worldbook、状态、关系、场景、事件；
- 多角色群聊、发言策略、可见性和每角色模型；
- 角色记忆范围、ownerOnly、私有/共享记忆；
- 作者注释、防 OOC、关键消息锁定；
- Worldbook 命中解释与状态条件；
- 角色卡导入/导出兼容性。

架构要求：这些对象通过通用 Context Source、Agent Identity、Conversation Mode 和 Orchestration 接入 Runtime；不得让通用聊天也必须创建 Character。

## 6. 优先级与分期

### P0：正确性与可信基础
- 生成任务上下文绑定；
- 分支写入竞态；
- 数据库事务与 CASCADE/REPLACE 规则；
- Prompt 完整预算；
- 日志脱敏；
- Prompt/Tool Run 数据生命周期；
- 搜索 SSRF/响应体/超时/取消；
- Agent 与 Tool 实际接线核验。

### P1：通用 Runtime 最小闭环
- 统一 Model Event；
- Tool Registry + Tool Gateway；
- 工具调用完整闭环；
- Agent Run 状态机、持久化和恢复；
- Context Engine 来源明细；
- 项目/任务基本对象；
- Artifact 独立存储与版本。

### P2：工作区与可扩展性
- Skills；
- MCP HTTP；
- Subagents；
- Hooks；
- Knowledge RAG；
- 任务计划与后台执行；
- Artifact 编辑和导出。

### P3：高级多模态与场景
- 语音输入/输出；
- 图片/音频/视频理解；
- HTML/交互式 Artifact 沙箱；
- RP 深度兼容和高级群聊；
- 游戏/设备自动化连接器。

## 7. 产品完成定义（DoD）

一项功能只有同时满足适用项才可标记完成：
1. 数据结构/迁移；
2. UI 或 API 入口；
3. 真实运行链路；
4. 权限与安全；
5. 错误/取消/超时；
6. 持久化和恢复；
7. 测试；
8. 真实环境验证（若涉及网络/设备）；
9. 文档和交接更新。

状态字段必须使用：
- `implemented`：源码实现存在；
- `wired`：已接入真实调用链；
- `unit_verified`：单测通过；
- `device_verified`：真机验证通过；
- `blocked`：存在具体阻碍；
- `not_started`：尚未实现。

不得用单一“完成”覆盖不同验证层级。
