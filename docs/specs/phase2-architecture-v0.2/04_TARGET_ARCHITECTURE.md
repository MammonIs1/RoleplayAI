# RoleplayAI 目标技术架构

> 版本：0.2-draft  
> 目标：在现有 Kotlin + Jetpack Compose + Room + OkHttp 基础上渐进演进，不推倒重写。

## 1. 架构总原则

1. **共享核心、场景插件化**：Chat、Project、Agent、RP、Knowledge、Artifacts 共用 Runtime。
2. **领域边界先于页面边界**：UI 不直接编排 Provider、DAO、工具和 Prompt。
3. **执行有状态、有记录、可恢复**：任何长任务都必须持久化 Run 与 Step。
4. **协议适配与业务逻辑分离**：Provider 只负责协议，不负责 Agent 决策。
5. **上下文构建可解释**：每个注入项必须能追溯来源、作用域和裁剪原因。
6. **权限默认最小化**：工具、文件、网络、MCP、代码执行分别授权。
7. **本地优先但不假装本地全能**：远程模型/搜索/代码沙箱是显式连接器。
8. **增量迁移**：保留现有 Room 数据与消息系统，通过适配层逐步替换耦合点。

## 2. 目标分层

```text
┌─────────────────────────────────────────────────────────────────────┐
│ Presentation                                                        │
│ Chat / Projects / Tasks / Agents / Artifacts / Knowledge / RP       │
│ Compose Screens + ViewModels + Navigation + UI State                │
└──────────────────────────────┬──────────────────────────────────────┘
                               │ Use Cases
┌──────────────────────────────▼──────────────────────────────────────┐
│ Application / Orchestration                                         │
│ ChatUseCase | TaskUseCase | AgentRunUseCase | ArtifactUseCase       │
│ RunSupervisor | ApprovalManager | LifecycleEventBus | Scheduler     │
└──────────────────────────────┬──────────────────────────────────────┘
                               │ Domain Ports
┌──────────────────────────────▼──────────────────────────────────────┐
│ AI Runtime                                                          │
│ Model Gateway | Context Engine | Tool Gateway | Agent Runtime       │
│ Skill Loader | MCP Client | Hook Runner | Memory/Knowledge Services │
│ Event Normalizer | Budget Manager | Policy Engine                    │
└──────────────────────────────┬──────────────────────────────────────┘
                               │ Interfaces
┌──────────────────────────────▼──────────────────────────────────────┐
│ Infrastructure                                                      │
│ Provider Adapters | Room Repositories | File Storage | HTTP         │
│ Remote Code Sandbox | Search Connectors | Embedding/Reranker         │
│ Android WorkManager/Foreground Service (按任务类型使用)               │
└─────────────────────────────────────────────────────────────────────┘
```

现有项目是单 Gradle 模块、包级分层。目标图是逻辑边界，不要求立即拆 Gradle 多模块。先建立接口与依赖方向，再根据编译/测试耗时和团队规模决定是否拆模块。

## 3. 现有代码映射

| 当前源码 | 当前职责 | 目标归属 | 演进建议 |
|---|---|---|---|
| `domain/provider/ModelProvider.kt` | ChatMessage/ChatRequest/StreamResult | Model Gateway Contracts | 扩展统一事件流，不让工具调用只存在 Provider 私有类型 |
| `data/provider/*Provider.kt` | OpenAI/Gemini/Anthropic/Codex 协议 | Provider Adapters | 保持协议隔离，补齐能力声明和取消/重试一致性 |
| `data/provider/ProviderRouter.kt` | Provider 实例与模型路由 | Model Gateway | 与参数解析、能力检查、调用记录统一 |
| `domain/context/ContextBuilder.kt` | 从分支读取历史 | Conversation Context Adapter | 负责历史数据，不承担所有外部上下文检索 |
| `domain/prompt/PromptEngine.kt` | Prompt 模块、激活、预算和 Inspector | Context Engine | 拆候选收集/规则评估/预算/序列化/审计 |
| `domain/prompt/RoleplayPromptBuilder.kt` | RP 专用上下文 | RP Context Adapter | 保留为场景适配器，输出通用 ContextCandidate |
| `domain/memory/MemoryEngine.kt` | 记忆更新/冲突 | Memory Service | 增加作用域、证据、审批和来源链 |
| `domain/orchestrator/Orchestrator.kt` | 多角色发言顺序 | Conversation Orchestrator | 与 Agent Runtime 分开；群聊轮次不是 Subagent |
| `domain/tools/SearchTool.kt` | 搜索模板与 HTTP 执行 | Tool Gateway Adapter | 加安全策略、超时、大小限制、取消和审计 |
| `data/db/entity/ToolEntities.kt` | tool_services/tool_runs/app_defaults | Tool/Policy Persistence | tool_runs 扩展为统一 ToolInvocation 记录 |
| `ui/canvas/CanvasScreen.kt` | 消息全屏查看 | Artifact Viewer | 从“消息画布”扩展为独立 Artifact 资源 |
| `data/db/entity/DomainEntities.kt` | Character/World/Memory/Agent/Knowledge 等 | 场景与知识域 | 不合并成一个大 JSON；按实体语义逐步增加外键和索引 |

## 4. Model Gateway

### 4.1 统一事件接口

当前 `ModelProvider.stream()` 返回 content/reasoning 两个字符串通道，工具调用、结构化输出、音频、图片等事件尚未形成统一 Runtime 事件模型。建议逐步引入：

```kotlin
sealed interface ModelEvent {
    data class TextDelta(val text: String) : ModelEvent
    data class ReasoningDelta(val text: String) : ModelEvent
    data class ToolCallStart(val callId: String, val name: String) : ModelEvent
    data class ToolCallArgumentsDelta(val callId: String, val jsonDelta: String) : ModelEvent
    data class ToolCallReady(val callId: String, val name: String, val argumentsJson: String) : ModelEvent
    data class Usage(val input: Int?, val output: Int?, val reasoning: Int?) : ModelEvent
    data class Refusal(val reason: String?) : ModelEvent
    data class ImageOutput(val assetId: String) : ModelEvent
    data class AudioOutput(val assetId: String, val format: String?) : ModelEvent
    data class Completed(val finishReason: String?) : ModelEvent
    data class Failed(val category: String, val message: String, val retryable: Boolean) : ModelEvent
}
```

这是目标接口草案，不是当前代码已经存在的类型。迁移期间可保留现有 `StreamResult`，通过 Adapter 映射到事件流。

### 4.2 Model Capability

能力应有三态：`supported` / `unsupported` / `unknown`，并记录来源：
- provider 声明；
- 用户手动覆盖；
- 真实探测；
- 协议推断（低可信）。

工具调用前必须检查当前模型是否支持该协议能力；不支持时应使用明确的 fallback 策略，而不是把工具字段静默塞入请求。

### 4.3 请求快照

每次调用保存：
- providerId/modelConfigId/modelId；
- resolvedParams + 每项来源；
- protocol/capabilities snapshot；
- conversationId/branchId/taskId/agentRunId；
- contextBuildId；
- request startedAt、TTFT、duration、usage、finishReason；
- retry/fallback chain。

敏感内容按隐私策略分级保存；默认不保存完整请求正文，或采用用户可控的诊断保留策略。

## 5. Context Engine

建议将现有 PromptEngine 拆成 6 个纯/可测试阶段：

```text
ContextRequest
  → CandidateCollector
  → ScopeAndPolicyFilter
  → ActivationAndRetrieval
  → ConflictResolverAndRanker
  → BudgetAllocator
  → ProtocolSerializer
  → ContextBuildSnapshot
```

`ContextCandidate` 建议字段：
- id / sourceType / sourceId；
- scopeType / scopeId；
- content / format；
- priority / tokenEstimate；
- activationReason / retrievalScore；
- trustLevel / freshness；
- pinned / required；
- visibility / allowedAgentIds；
- metadata。

注意：角色卡、项目指令、用户 Persona、Skill、Worldbook 和知识片段应是不同来源类型，但进入同一条管线。场景模块只负责产生候选项，不自行拼接最终消息。

## 6. Agent Runtime

### 6.1 Run 状态机

```text
CREATED → QUEUED → PLANNING → RUNNING
                         ↘ AWAITING_APPROVAL
RUNNING ↔ PAUSED
RUNNING → COMPLETED | FAILED | CANCELLED | INTERRUPTED
```

状态约束：
- `AWAITING_APPROVAL` 不能继续执行被拦截的动作，直到审批记录明确通过。
- `PAUSED` 必须持有可恢复 checkpoint。
- `INTERRUPTED` 表示进程/系统中断，不能伪装为 FAILED 或 COMPLETED。
- `COMPLETED` 必须有终态输出或明确的无输出结果。
- 重试必须使用幂等策略，避免重复执行付款、发送、删除等动作。

### 6.2 Run Step 类型

- `model_call`
- `tool_call`
- `subagent_spawn`
- `approval_request`
- `context_retrieval`
- `artifact_write`
- `checkpoint`
- `user_input`
- `system_event`

每步记录输入/输出摘要、开始/结束时间、状态、错误、重试次数、权限判定和关联 ID。

### 6.3 Subagent 与群聊区分

Subagent 是父 Run 委派的子 Run：
- 有独立 task goal；
- 有独立 context window；
- 有工具白名单；
- 有独立 token/time budget；
- 完成后返回结构化结果/摘要；
- 可以失败、取消和重试。

群聊角色是同一 Conversation 中的发言主体，通常共享会话历史并遵循 visibility 过滤。二者不可共用一个“多 Agent”数据结构后就认为功能等价。

## 7. Tool Gateway 与权限

统一调用管线：

```text
Model ToolCall
 → Parse + JSON Schema Validate
 → Resolve Tool + Version
 → Policy Check
 → Risk Classification
 → Approval (if required)
 → Execute with timeout/cancel/size limits
 → Normalize Result
 → Persist ToolInvocation
 → Append Tool Result to Model Context
```

权限层级建议：
- `read_public`：只读公开数据；
- `read_user_selected`：用户明确选定的文件/目录；
- `network_read`：访问网络；
- `write_workspace`：写入应用工作区；
- `write_external`：对外发送/修改；
- `device_control`：控制设备；
- `execute_code`：运行代码。

风险级别：
- L0 只读本地；
- L1 只读网络；
- L2 写入应用内部；
- L3 对外写入/发送；
- L4 设备控制/代码执行/不可逆操作。

高风险动作必须用户确认，且审批与实际执行参数绑定，避免确认后参数被替换。

## 8. 数据模型演进建议

当前 Room v12 已有：
- conversations/messages/message_versions/branches/branch_messages；
- providers/model_configs/generation_stats；
- characters/character_fields/worlds/worldbook_entries/world_states/history；
- memories/memory_events/relationships/history/scenes/events；
- agents/prompt_presets/knowledge_files/prompt_builds；
- tool_services/tool_runs/app_defaults。

建议未来以增量表承载新概念，避免把所有执行态塞入 `metadataJson`：

| 新表建议 | 作用 |
|---|---|
| projects | 长期工作区 |
| project_memberships | 本地权限/资源归属预留 |
| project_files | 文件与项目关联 |
| artifacts | 成果元数据与当前版本 |
| artifact_versions | 成果版本 |
| tasks | 用户目标与任务定义 |
| agent_runs | 每次 Agent 执行 |
| run_steps | 执行步骤与状态 |
| approvals | 用户授权记录 |
| tool_definitions | 工具 Schema/版本/权限 |
| tool_invocations | 每次工具调用 |
| skills | Skill 元数据/版本/来源 |
| skill_assets | Skill 资源文件 |
| mcp_servers | MCP 连接配置 |
| hooks | 生命周期 Hook 配置 |
| context_sources | 通用知识/上下文来源 |
| context_chunks | 分块与索引元数据 |
| context_build_items | 本轮每个注入项的审计记录 |

所有新表必须：
- 定义删除/归档/保留策略；
- 外键与 CASCADE 语义审查；
- 编辑既有父记录禁止用 SQLite REPLACE；
- 多表状态变更使用事务；
- 提供 migration 测试和备份恢复测试。

## 9. Android 运行环境约束

- 短任务可在协程/前台交互中运行。
- 需要跨进程存活的延迟/周期任务可评估 WorkManager，但它不等于任意长时间实时 Agent。
- 长时间用户可见执行需评估 Foreground Service 与 Android 后台执行政策。
- 任务状态必须落库；进程被杀后不能依赖 ViewModel/单例内存继续。
- 网络请求必须支持取消、超时、响应大小限制和 DNS/私网防护。
- 本地代码执行不作为默认能力；优先远程隔离沙箱，并清晰展示数据发送范围。
- API 26 起兼容性、文件 SAF 授权、通知权限、前台服务类型和系统电池限制都需纳入测试矩阵。

## 10. 迁移路径

1. **先修正确性**：任务绑定、分支写入、Prompt 预算、事务、日志和工具安全。
2. **再统一接口**：ModelEvent、ContextCandidate、ToolDefinition、Run/Step。
3. **再建立 Agent Runtime**：Run 状态机、持久化、审批、恢复。
4. **再引入 Project/Artifact**：从现有 Canvas 和会话文件能力迁移。
5. **最后扩展生态**：Skills、MCP、Hooks、Subagents、RAG 和自动化。

禁止一次性重写 ChatScreen 或 Room。每次迁移必须有兼容层、回归测试和可回滚的 schema migration。
