# RoleplayAI 实施路线图与验收矩阵

> 版本：0.2-draft  
> 依据：源码 ZIP 静态核查 + 项目文档 + 官方竞品资料  
> 重要：本文件是目标路线图，不代表任务已经实施。

## 1. 总体顺序

| 波次 | 目标 | 交付物 | 进入下一波的门槛 |
|---|---|---|---|
| W0 | 当前状态统一与 P0 正确性 | CURRENT_STATE、问题证据表、测试基线 | 每项风险有源码证据、复现路径和修复验收 |
| W1 | Runtime Contracts | ModelEvent、ContextCandidate、ToolDefinition、Run/Step 设计与适配层 | 现有聊天链路不回归，接口测试通过 |
| W2 | Agent 最小闭环 | AgentRun 状态机、步骤日志、工具权限、审批、取消/恢复 | 真实模型 + 真实工具完整执行一个任务 |
| W3 | Project + Artifact | 项目、任务、Artifact 版本、文件关联 | 对话产物可独立打开、编辑、导出、再引用 |
| W4 | Skills + MCP + Hooks | Skill Loader、MCP HTTP Client、Lifecycle Hooks | 安装/启用/禁用/权限/失败路径均可测 |
| W5 | Knowledge/RAG | 文件解析、分块、索引、混合检索和引用 | 检索命中可解释，权限隔离通过 |
| W6 | 多模态与场景扩展 | 图片/音频/视频、RP/群聊、设备工具 | 每种模态都有模型能力探测和降级路径 |

## 2. W0：必须先关闭的正确性风险

| ID | 风险 | 证据位置 | 优先级 | 验收 |
|---|---|---|---|---|
| W0-01 | 生成结果写错分支 | `ui/chat/ChatScreen.kt`：生成任务与 activeBranchId 读取路径 | P0 | 生成期间切换分支，结果只写任务启动时绑定的 branchId |
| W0-02 | PostTurnUpdater 输入不含本轮回复 | `ui/chat/ChatScreen.kt`：生成前 history 被传给生成后 updater | P0 | updater 输入包含本轮最终 assistant 内容；失败不影响主回复 |
| W0-03 | Agent memoryScope/ownerOnly 接线不完整 | `domain/prompt/RoleplayPromptBuilder.kt` 等 | P1 | ownerOnly 和 scope 对普通/群聊/子任务一致生效 |
| W0-04 | Prompt 最终消息预算漏算 | `domain/prompt/PromptEngine.kt` 参数组装顺序 | P0 | 最终序列化消息 token 估算不超过预算，包含 prefix/suffix/作者注释 |
| W0-05 | Prompt 构建正文保留策略不清晰 | `prompt_builds.finalMessagesJson` + 会话删除逻辑 | P0 | 删除会话按策略删除/匿名化审计数据；默认不长期保留敏感正文 |
| W0-06 | 诊断日志记录正文片段 | `ui/chat/ChatScreen.kt` CtxDebug | P0 | 日志只保留结构化元数据，默认不含正文/API Key/文件路径 |
| W0-07 | 搜索服务 SSRF 防护不足 | `domain/tools/SearchTool.kt` | P0 | 禁止 loopback/private/link-local/metadata 地址；限制 redirect、DNS rebinding、响应体大小 |
| W0-08 | 搜索 timeoutMs 未完整生效 | `SearchTool.kt` client 固定 timeout | P1 | 每服务配置连接/读取/总超时，取消立即关闭请求 |
| W0-09 | 多表写入事务与 upsert 语义 | DAO/Store/DECISIONS D7 | P0 | 逐个审计 REPLACE；涉及 CASCADE 的父记录更新只用 UPDATE |
| W0-10 | Tool Run 生命周期 | ToolDao/ChatScreen/SearchExecutor | P1 | pending→running→success/failed/cancelled/timeout 状态完整，异常不遗留 pending |
| W0-11 | Agent parallel 语义与实际执行 | `Orchestrator.kt` + `ChatScreen.kt` | P1 | parallel=true 时真正并发且有并发上限；否则策略改名/标记未支持 |
| W0-12 | Provider/HTTP 取消与连接复用 | Provider adapters | P1 | stop 关闭网络调用；连接池复用；取消测试覆盖 |
| W0-13 | 附件/图片数据安全 | 消息 metadata、RichImage、文件加载路径 | P1 | 不允许任意 file URI；采用 SAF 授权和资产引用 |
| W0-14 | 状态文档冲突 | `STATUS.md` / `HANDOFF.md` / `MASTER_TASKS.md` | P1 | 单一状态源，时间戳与证据等级明确 |

## 3. W1：统一 Runtime Contracts

建议先建立纯 Kotlin 数据契约和 Fake 实现，不立即改动所有 UI。

交付：
- `ModelEvent`：统一文本、推理、工具调用、用量、错误、完成事件。
- `ResolvedModelConfig`：模型、协议、能力、参数和参数来源。
- `ContextCandidate` / `ContextBuildSnapshot`：上下文来源和注入原因。
- `ToolDefinition` / `ToolCallRequest` / `ToolResult`：工具 schema 与执行结果。
- `AgentRun` / `RunStep` / `ApprovalRequest`：执行状态机。
- `ArtifactRef`：对话/任务/文件到成果的引用。

验收：
- 现有 OpenAI Compatible、Gemini、Anthropic、Codex Provider 通过 Adapter 输出统一事件。
- FakeProvider 可模拟流式、工具调用、失败、取消、超时。
- 参数解析和上下文构建具备确定性测试。

## 4. W2：Agent 最小闭环验收场景

首个端到端示例不应做复杂自动化。建议从低风险研究任务开始：

用户目标：`读取用户选定的文档，提取关键结论，生成一份 Markdown 报告。`

运行步骤：
1. 创建 Task；
2. Agent 生成计划；
3. 用户确认文件访问范围；
4. 调用文件读取工具；
5. 汇总内容；
6. 创建 Artifact；
7. 将 Artifact 与 Task/Conversation 关联；
8. 保存执行记录；
9. 用户可以打开、编辑、导出或继续追问。

验收必须真实读取用户文件，不能用模拟内容。工具调用、文件权限、执行状态、错误和取消均要有测试。

## 5. W3：Project/Artifact 最小闭环

- Project 可包含多个 Conversation、Task、File、Artifact。
- Artifact 不再只绑定 messageId；可绑定 sourceRunId、sourceTaskId。
- Artifact 内容版本独立于消息版本。
- 从聊天消息创建 Artifact 时保留来源引用。
- Artifact 编辑不改写原始消息。
- 导出 Markdown/TXT/JSON；其他格式按能力分期。

## 6. W4：扩展机制

顺序建议：
1. Skills：本地导入、解析、按需加载、版本和权限展示；
2. MCP HTTP：先做只读工具与资源，后做写入工具；
3. Hooks：先实现内部生命周期事件，后允许受限外部 Hook；
4. Subagents：独立 Run、独立上下文、独立预算、父子关联；
5. Extension Package：最后打包 Skills/MCP/Hooks/Tools。

## 7. 测试矩阵

| 类别 | 必测 |
|---|---|
| 数据库 | 每条 migration、回滚、旧备份导入、删除级联、CASCADE/REPLACE |
| Chat | 流式、停止、重新生成、继续、编辑、分支切换竞态 |
| Provider | 真实协议格式、SSE、usage、取消、超时、重试、fallback |
| Context | 作用域、优先级、冲突、预算、锁定、注入原因 |
| Tools | JSON Schema、权限、审批、SSRF、超时、响应大小、取消、重试幂等 |
| Agent | 状态机、循环上限、子任务、进程中断恢复、审批恢复 |
| Files | SAF 授权、MIME、超大文件、损坏文件、敏感数据 |
| Artifact | 版本、编辑、导出、来源追溯、超长内容性能 |
| UI | 深浅主题、API 26-34、TalkBack、键盘、滚动、窗口尺寸 |
| 安全 | Key 脱敏、日志、Prompt 注入、工具越权、外部内容不可信 |

## 8. 发布前质量门槛

- 无 P0 缺陷。
- 所有数据库迁移有自动化测试。
- 关键链路测试通过；测试数量必须以本次实际运行输出为准。
- 至少一个真实 Provider 完成真实请求验证。
- 至少一个工具完成真实执行验证。
- Agent Run 可取消、可恢复或能明确标记为中断。
- 真机截图审查覆盖聊天、模型设置、Agent 任务、Artifacts、知识库。
- APK、源码、测试报告、变更记录、已知问题和交接文件一并交付。
