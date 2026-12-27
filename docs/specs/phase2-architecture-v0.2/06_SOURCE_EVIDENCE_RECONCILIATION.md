# RoleplayAI 源码证据复核与文档状态校准

> 版本：0.2  
> 核查对象：`roleplayai-source-20261227.zip`  
> 方法：直接读取 Kotlin 源码、Room Entity/DAO、项目交接文档；以下结论以源码路径与行号为准。  
> 注意：这是静态审查，不等于运行时复现或构建通过。

## 1. 为什么需要这份校准文件

项目内部文档存在不同时间点的状态叠加。`HANDOFF.md` 声称若干功能已完成，但当前 ZIP 中仍能看到部分调用链未闭合或实现与声明不一致。反过来，旧 `STATUS.md` 也有功能已经在后续源码中落地、但表格未及时更新的情况。

因此采用以下优先级：
1. 当前源码行为；
2. 当前测试源码；
3. 当前数据库 schema/migration；
4. 项目文档；
5. 口头/历史状态描述。

“源码中有字段/函数”不能证明功能已接线；“有测试文件”不能证明本轮测试已执行。

## 2. 已确认问题

### E-01 自动记忆更新未包含本轮刚生成的回答

**证据：** `app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt`

- 生成前读取历史：315 行 `history = ...buildRequestMessages(conversationId)`。
- 生成结果持久化：428–435 行。
- 之后触发 `PostTurnUpdater`：454–465 行。
- 传入参数仍是原来的 `history`：461 行。

因此 PostTurnUpdater 已从死代码接入后台调用，但本轮生成的 assistant 回复没有被追加到传入的 history。项目文档所称“自动记忆维护已接线”只能判定为**已接入调用、输入数据不完整**，不能判定自动记忆闭环正确。

**验收修复：**
- 将刚生成的最终回答以正确 speaker/metadata 追加到 updater 的分析输入，或让 updater 从数据库按本轮 messageId 读取最终消息。
- 不要把 partial 流式草稿误当成最终事实。
- 为普通对话、RP、群聊分别建立测试，验证本轮消息被纳入、被取消/失败的生成不会错误写入长期记忆。

### E-02 Agent memoryScopeJson 未接入调用链，ownerOnly 未实现

**证据：**
- `domain/prompt/RoleplayPromptBuilder.kt`：`buildFor()` 有 `memoryScopeJson` 参数（52 行）；筛选只读取 `scopes`（131–136 行），没有读取 `ownerOnly`。
- 全项目搜索 `memoryScopeJson`，除实体、编辑 UI、备份导入导出和 RoleplayPromptBuilder 本身外，没有运行时调用者。
- `ui/chat/ChatScreen.kt` 单聊调用（326 行）没有传 Agent scope。
- 群聊调用（944–951 行）传了 `characterId/history/systemBase/budgetTokens/presetId`，没有传 `turn.agent.memoryScopeJson`。

**判定：** Agent 编辑页能保存记忆范围字段，但字段未接入 Prompt 运行时；`ownerOnly` 是声明存在、逻辑缺失。

**验收修复：**
- 明确定义 `ownerOnly=true` 的语义：只允许 ownerId 与当前 Agent/Character ID 匹配，还是只允许当前 Agent 自己创建的记忆；两者不能混用。
- 在群聊每个 Agent 的 Prompt 构建中传入其 scope。
- 对 ownerId=null 的全局记忆、角色私有记忆、Agent 私有记忆和共享记忆建立隔离测试。

### E-03 纯状态条件的 Worldbook 条目无法独立触发

**证据：** `domain/prompt/PromptEngine.kt` 136–145 行：

```kotlin
val hit = e.alwaysActive ||
    kw.any { it.isNotBlank() && text.contains(it, ignoreCase = true) } ||
    e.regex?.let { runCatching { Regex(it).containsMatchIn(text) }.getOrDefault(false) } == true
if (!hit) return false
return conditionsMet(e, text, states, historyCount)
```

`conditionsMet()` 支持 `state` 条件，但它只在 `alwaysActive/keyword/regex` 已命中后执行。因此，一个只有状态条件、没有常驻/关键词/正则的条目不会进入状态条件判断。

**验收修复：**
- 激活逻辑应区分“触发器”与“附加条件”。
- 若条目配置了 state/minMessages 等触发型条件，应允许它们独立成为触发器。
- 保持 AND/OR 语义显式化，避免把全部条件无差别混为一类。

### E-04 Prompt 预算未计入 user_prefix / user_suffix

**证据：** `domain/prompt/PromptEngine.kt`：
- 264–265 行生成 `userPrefix/userSuffix`。
- 267–307 行计算 `total`、裁剪模块和历史。
- 317–321 行在最终构建用户消息时才把 prefix/suffix 拼接进去。
- 326 行返回的 `totalTokens` 是拼接前计算结果。

因此 Inspector 的 totalTokens 可能小于真正发出的消息 token 估算。预算不具备“最终请求级”完整性。

**验收修复：**
- 预算计算必须在最终消息序列化之后进行，或把 prefix/suffix 纳入同一预算阶段。
- 对每个位置类型（system_head/system_tail/developer/context/user_prefix/user_suffix/history/suffix）做预算测试。
- 若超过预算，按显式优先级裁剪，并将最终实际 token 估算写入 BuildSnapshot。

### E-05 CtxDebug 日志记录真实对话正文片段

**证据：** `ui/chat/ChatScreen.kt` 337–342 行：

```kotlin
history.forEachIndexed { i, m ->
    Log.i("CtxDebug", "  [$i] ${m.role}: ${m.content.take(60).replace("\n", " ")}")
}
```

**风险：** 用户消息、角色设定、检索资料等正文片段进入 Android Log。即使只截取 60 字，也属于不必要的敏感内容落日志。

**验收修复：**
- 默认只记录 role、字符数、估算 token、source type、截断状态。
- 如需正文诊断，必须用户显式启用临时调试模式，明确提示可能包含隐私数据，并设置自动关闭/不导出。
- 确保异常日志、HTTP 日志和崩溃日志也不输出密钥或完整请求头。

### E-06 SearchExecutor 未使用 ToolService.timeoutMs，响应体无大小限制

**证据：** `domain/tools/SearchTool.kt`：
- 104–107 行构建 OkHttpClient 时固定 connectTimeout=10s/readTimeout=20s。
- `execute()` 112–120 行没有引用 `service.timeoutMs`，并直接 `resp.body?.string()`。
- `ToolServiceEntity` 中存在 `timeoutMs` 配置字段。

**风险：** UI 可配置的超时没有真正生效；任意大响应可能被完整读入内存。

**验收修复：**
- 按服务配置构造/复用合适的 Call timeout，且支持总超时与取消。
- 读取响应流时设置最大字节数，超过上限立即中止。
- 记录状态码、耗时和截断原因，不记录 API Key。
- 处理重定向目标，防止跳转到本地/私网地址。

### E-07 搜索服务仅以 HTTPS 作为 SSRF 防护

**证据：** `SearchTool.kt` 116–118 行只验证 `baseUrl.startsWith("https://")`，随后直接执行请求；`buildRequest()` 142–151 行基于服务配置拼接目标 URL 和请求头。

HTTPS 只保护传输，不限制目标地址。它不能阻止 localhost、私网、链路本地、云元数据地址、恶意 DNS 或重定向访问。

**验收修复：**
- URL 解析后校验 scheme/host/port。
- 阻止 loopback/private/link-local/multicast/unspecified/metadata 地址。
- 对每次 DNS 解析结果做校验，限制/禁用跨域重定向。
- 不能只靠字符串前缀判断 URL。

### E-08 会话删除事务没有清理 prompt_builds

**证据：**
- `data/db/RoomMessageStore.kt` 100–111 行的 `deleteConversationCascade()` 删除消息版本、消息、分支消息、分支、会话和统计。
- `data/db/dao/DomainDaos.kt` 106–109 行提供 prompt_builds 插入/查询/全量读取，但未提供按 conversationId 删除。
- `PromptBuildEntity` 保存 `finalMessagesJson`（`DomainEntities.kt` 中 prompt_builds 定义）。

**判定：** 删除会话后，Prompt 构建记录可能残留完整请求内容。除非另有未发现的清理路径，否则当前删除事务没有覆盖该表。

**验收修复：**
- 增加按 conversationId 清理或匿名化的 DAO 操作，并纳入同一事务。
- 对全局诊断保留设定期限、容量上限和用户清理入口。
- 默认减少完整正文保存，优先保存模块摘要和来源 ID。

### E-09 生成草稿写入时动态读取 activeBranch，存在分支切换竞态

**证据：**
- `ChatScreen.kt` 315 行通过 `buildRequestMessages(conversationId)` 获取当前分支上下文，但没有将 branchId 显式固定到生成任务。
- `ChatScreen.kt` 384–399 行的 `flushPartial()` 在首次落库时调用 `insertDelete.appendMessage(conversationId, ...)`。
- `domain/usecase/InsertDeleteUseCase.kt` 61–74 行的 `appendMessage()` 在写入时调用 `activeBranch(conversationId)`，即重新读取当前活跃分支。
- 完成时若没有 draftMid，434 行仍调用同一 `appendMessage()` 路径。

**判定：** 如果生成过程中用户切换 activeBranch，首次 partial flush 或最终落库可能写入新的活跃分支，而不是生成开始时构建上下文的分支。

**验收修复：**
- 创建 GenerationContext 快照：conversationId、branchId、modelConfigId、params、contextBuildId。
- `appendMessageToBranch(branchId, ...)` 必须显式接收固定 branchId。
- 所有 partial flush、完成、错误保留、停止保留路径都使用同一个 branchId。
- 增加并发测试：生成开始→切换分支→收到 chunk→完成；断言只写原分支。

## 3. 目前不应重复列为“未实现”的能力

下列能力在当前源码中已能看到真实实现痕迹，不能再用旧版报告简单称为“完全没有”：

- 消息版本、分支、编辑、重新生成和继续生成：有独立表、DAO/Store 与 UI 操作。
- 角色卡、开场白、Persona、Worldbook、作者注释、消息锁定：源码已有实体/设置/Prompt 接入。
- 群聊编排：`Orchestrator` 支持 fixed/round_robin/random/director/event/condition/parallel/autonomous 策略；但策略的实际并发执行、工具调用和 Agent scope 仍需逐项验收。
- 搜索：有 tool_services 管理、模板解析、HTTP 执行与聊天注入入口；但安全、超时、大小限制和完整工具协议闭环不足。
- Canvas：已有独立路由与基础内容渲染；不是完整 Project Artifact 工作区。
- Knowledge：有知识文件存储和关键词命中注入；不能因此称为完整向量 RAG。

## 4. 状态校准建议

建议项目状态表每项功能拆成：

| 字段 | 取值 |
|---|---|
| source_present | yes / partial / no |
| runtime_wired | yes / partial / no |
| unit_tested | pass / fail / not_run |
| device_tested | pass / fail / not_run |
| security_reviewed | pass / issue / not_reviewed |
| evidence | 文件路径、函数、测试名、构建日志或设备记录 |
| known_gap | 具体缺口 |

不要再只写“代码完成”。例如：
- 自动记忆：`source_present=yes, runtime_wired=partial, unit_tested=not_run, device_tested=not_run`。
- Agent memory scope：`source_present=partial, runtime_wired=no, unit_tested=not_run`。
- 搜索：`source_present=yes, runtime_wired=partial, security_reviewed=issue`。
- Canvas：`source_present=yes, runtime_wired=partial`（当前仍是 message-bound canvas，不等于完整 Artifact workspace）。

## 5. 本次静态检查边界

- 未运行 Gradle 测试或 Android 真机验证。
- 未对每一个 DAO/Provider/Composable 做全量逐行审计。
- 本文件列出的行号对应 ZIP 内当前文本文件行号；后续修改源码后需要重新定位。
- 风险优先级是工程判断，不是运行时事故概率统计。
