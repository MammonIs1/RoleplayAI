# 07 · W2 Agent 入口解绑与工具契约设计（AR-27，P0 产品通路）

> v1.0 ｜ 2026-12-30 08:25 ｜ 主代理（lead，设计先行）
> 依据：GPT-6.3 Astra 03 报告①（推翻 Sol 排序，W2 入口前移 P0）+ 用户模型身份规则（docs/MODEL_IDENTITY.md）。
> 问题实证（Astra）：空库按 UI 配置不可达——AgentsScreen 新建 Agent 的 characterId 恒 null（`old?.characterId`），编辑无角色绑定；ChatScreen runAgentRound 只按 characterId 查找 Agent（`storedAgents.firstOrNull { it.characterId == ch.id }`），未命中合成默认 `toolIdsJson=[]`。即：**用户建了 Agent 却在任何会话里用不到**；specs/03 预设的 T1 装机清单不自动解锁。

## 1. 目标与范围

**交付**（每期独立可验证）：
1. **工具契约先行**（Astra：契约先行再解绑）：Agent 工具暴露 = 其 `toolIdsJson` 声明集——编排器只暴露声明的工具（当前 `toolRegistry = container.searchToolRegistry` 暴露全 registry：web_search+web_fetch+image_search，超声明）。
2. **会话级 Agent 绑定**（零迁移）：`conversations.settingsJson.agentId`（既有 JSON 列，pinned/locked 同范式）——CHAT 会话可绑定任意 Agent（含无角色绑定者）。
3. **单 Agent 轮通路**：CHAT 模式 + 绑定 Agent → 生成走 AgentLoopOrchestrator（工具循环按契约暴露），系统提示词=Agent prompt，结果写为 assistant 消息。
4. **AgentsScreen 独立 Agent 可用**：新建/编辑 Agent 无需角色绑定即可被会话选用（角色绑定仍可选=群聊场景）。
5. **空库通路验证**（Astra 建议路径）：空库→建 Agent（开 web_search）→新建 CHAT 会话绑定→实际使用→fake 工具往返→可见引用。

**明确不做**（如实边界）：
- Agent 自主多轮调度/导演策略（W2 后续）；
- 工具结果 UI 富呈现（现有工具状态行+引用卡已够用）；
- Agent 记忆范围 UI（memoryScopeJson 读侧已支持，UI 后续）；
- 角色-Agent 多对多（v1 一会话一 Agent）。

## 2. 现状资产盘点（文件级，2026-12-30）

| 资产 | 位置 | 与 AR-27 的关系 |
|---|---|---|
| AgentEntity.toolIdsJson | DomainEntities | 工具声明集（契约源）——`["web_search"]` 或 `[]` |
| AgentLoopOrchestrator | domain/agent | 工具循环（runUseCase/toolExecutor/toolRegistry/citationRegistry/redactSnapshots）——toolRegistry 需按契约过滤 |
| SearchToolRegistry | domain/agent | definitions() 全量声明——需过滤包装 |
| settingsJson 范式 | conversations 表 | pinned/locked 已用（ConversationFlags）——agentId 同范式零迁移 |
| runAgentRound | ChatScreen:1042+ | 群聊轮（按 characterId 查找）——单 Agent 轮复用其循环体 |
| ConversationSettingsPanel | ui/chat | 会话设置面板——Agent 选择器挂载点 |
| AgentsScreen.save | ui/agents | characterId=old?.characterId（null 恒）——独立 Agent 无需改（绑定在会话侧） |

## 3. 设计

### 3.1 工具契约（先行）

**规则**：Agent 暴露的工具集 = `toolIdsJson` 声明 ∩ registry 可用。未声明=不暴露（即使 registry 有）。

**实现**：`ContractToolRegistry(delegate: ToolRegistry, declared: Set<String>) : ToolRegistry`——definitions() 过滤声明集；execute() 非声明工具拒绝（防御）。编排器构造点（ChatScreen runAgentRound/runSingleAgentRound）用契约包装替代裸 registry。

**诚实边界**：声明了但 registry 不可用的工具=不暴露（能力门控既有 supportsTools 语义不变）。

### 3.2 会话级 Agent 绑定（零迁移）

- `conversations.settingsJson.agentId`（String?）——与 pinned/locked 同 JSON 范式。
- store API：`getConversationFlag(conversationId, "agentId")` 既有 flag API 复用（或专用 getter）。
- 会话设置面板（ConversationSettingsPanel）：Agent 下拉（全部 Agent + 「无」）；绑定后聊天顶栏/输入区显示 Agent 标识（诚实可见——用户知道当前会话由哪个 Agent 服务）。

### 3.3 单 Agent 轮通路

**生成路径**（autoGenerate）：
```
conv.isGroupRound → runAgentRound（既有群聊，不动）
conv.settingsJson.agentId != null → runSingleAgentRound(conv, agent)   ← 新增
else → 普通生成（既有）
```

**runSingleAgentRound**（复用 runAgentRound 循环体，差异点）：
- 参与者=绑定的 Agent（非角色列表）；
- 系统提示词=Agent prompt（+角色卡？——v1：Agent 自带 prompt，不注入角色卡；绑定角色 Agent 时角色卡经 characterId 可选注入=后续）；
- 上下文构建=ContextBuilder（W0-01 读侧 branchId 快照）；
- 工具循环=AgentLoopOrchestrator + 契约包装 registry；
- 结果写=appendMessage（assistant，speakerId=agent.id？——speakerType 语义：绑定 Agent 发言 speakerType=AGENT，speakerName=agent.name）；
- 停止/取消/错误=既有护栏复用。

**W0-01 一致性**：读写同用 ctx.branchId（ba3cef8 已修读侧）——单 Agent 轮天然继承。

### 3.4 空库通路验证清单（Astra 建议路径）

1. 空库安装新 APK → 设置→智能体→新建「搜索助手」（开 web_search）→保存（characterId=null 不影响）；
2. 会话→新建（CHAT）→对话设置→绑定「搜索助手」；
3. 发消息「搜索 X，使用搜索返回的原始 `[ref:…]` 标记标注出处」→确认实际 `web_search` 工具调用与结果；仅当模型在回答正文复用了真实标记才应见来源卡。无结果、模型未引用和引用缺失须分开记录（见 §9）；
4. fake 工具往返=单测层（FakeEventProvider/RecordingExecutor 既有范式）；真机=Bing 兜底真实往返。

## 4. 分期与任务拆解

| 期 | 内容 | 量 | 验收标准 |
|---|---|---|---|
| **AR-27a** | 工具契约（ContractToolRegistry+编排器接线） | S | 契约过滤单测（声明集外不暴露/拒绝执行） |
| **AR-27b** | settingsJson.agentId 绑定+会话设置面板选择器+顶栏标识 | M | flag 读写单测+面板单测（可测部分） |
| **AR-27c** | runSingleAgentRound 通路+fake 工具往返测试 | M/L | fake 往返单测（工具调用→结果→终答）+真机清单 |
| **AR-27d** | 空库通路真机验证（需用户装机） | S | 清单 1-4 逐项证据 |

依赖：27a → 27c（契约先行）；27b ∥ 27a；27c 依赖 27a+27b；27d 依赖装机。

## 5. 风险与诚实边界

- **god file 风险**：runSingleAgentRound 加入 ChatScreen（2200+ 行）——Astra J3 裁决「按改动面提取接缝」：本轮把单 Agent 轮做成 VM 内聚函数（不新建文件），大重构仍缓议（无 UI 测试垫底）。
- **speakerType 语义**：绑定 Agent 发言用 AGENT 类型+agent.name——与角色发言（CHARACTER）区分；导出/统计兼容（speakerName 已渲染）。
- **多 Agent 会话**：v1 一会话一 Agent（agentId 单值）；群聊多 Agent=既有角色路径不动。
- **角色绑定 Agent 的角色卡注入**：v1 不注入（Agent prompt 自足）；需要角色卡=绑定角色会话用群聊路径（既有）。如实登记。
- **真机验证依赖装机**：27d 需用户装最新 APK——离线批次（27a-c）不等装机。

## 6. 决策记录

- **D-AR27-1**：工具契约=声明集过滤（不暴露超声明工具；execute 防御拒绝）。
- **D-AR27-2**：绑定走 settingsJson.agentId（零迁移；一会话一 Agent）。
- **D-AR27-3**：单 Agent 轮复用 runAgentRound 循环体（VM 内聚函数，不新建文件——J3 接缝原则）。
- **D-AR27-4**：v1 不注入角色卡（Agent prompt 自足；角色场景=群聊路径）。

## 7. AR-32 生产边界修订（2026-12-31，专家 #2）

- `ChatTurnGate` 为单个聊天 VM 内主线程串行入口，不是跨 VM 互斥。发送、编辑并重发、重试、重新生成、继续、手动群聊和绑定写入不可互相超车；占用期间不排队重放。停止取消本轮 Job 并调用当前 provider 的取消句柄，等待子任务和清理退出。异常、模型预检返回及初始化中止都必须归还入口。
- 发送与编辑并重发在短本地事务内捕获会话、分支并写入。点击停止不撤销已接受的本地发送；事务成功后才清对应草稿，随后检查取消，再决定是否请求模型。事务失败不允许对旧历史执行“生成重试”。
- 新消息和重试按本轮 `settingsJson` 读绑定，非 CHAT 不查；已删除绑定回退普通生成。输入区标明智能体与新消息的预期配置；重生成/继续仍各按原路径，不承诺使用智能体工具。智能体覆盖至其他配置时，不把首条正文旁发给会话模型生成标题。独立标题和既有后台记忆任务不属于主生成 Job。
- 不把 T5a/T5b/T6a 的预期写成真机实证。一次性搜索、`[ref:…]` 成卡、终态重开及 Agent partial 仍为 AR-33～35，不能据此签收 AR-27d。

## 8. AR-33 手动搜索所有权（2026-12-31，专家 #3）

- 手动搜索不同于声明工具 `web_search`。结果仅暂存于当前聊天 VM，独立对象代表一次选择。**新消息**在挂起前冻结选择；本地事务成功后按对象身份清除同一份，停止或后续生成失败不恢复。忙、入库失败或群聊/对抗拒绝都不消费。重试、重新生成、继续、编辑并重发和手动群聊不附加、不清空。搜索服务查询本身仍有既有 `tool_runs` 记录；过长结果（超过 65536 字符）提示未加入，不截断。
- 只发给本轮选定的配置。普通轮不自动转备用，绑定智能体取其显式配置或会话配置；失效绑定不带资料回退，未选配置不自动挑首个模型。群聊/对抗可查看但必须清除后再发。普通消息无手动资料时保留原有路由。一次指一个逻辑生成轮，非保证单次 HTTP：同配置网络重试、同轮智能体工具循环仍可携带本轮请求。
- `ContextBuilder` 标记本地来源版本；`PromptEngine` 对临时资料只收预算，保留基础设定。实际加入只在提示构建和诊断记录之后，限定本次新版本对应的末条非 system 消息且为 user（兼容后置作者注释）。被裁剪、被替换或已非末条则拒发；绝不按文本或“上一个 user”猜测。正文经 JSON 字符串引用并标为非可信资料，不提升至 system；这不是保证模型会忽略恶意文本的安全隔离。
- `TurnMessages` 分离请求与历史；提取仍按用户开关、既有未附加历史加最终回答，另在 `PostTurnUpdater` 排除临时请求副本。智能体即使开启完整诊断也不保存该副本的内容预览。**边界**：模型回答或自主工具参数可能引用资料，这些派生输出仍按既有历史、工具和提取规则处理；不承诺自动去除复述内容。设备核验另见 specs/03 T6b～T6d。

## 9. AR-34 正文引用与来源（2026-12-31，专家 #5）

- 工具可向模型提供 `[ref:id]`，**不会**因此自动给回答加引用。聊天页只为已落库的非用户正文生成文末来源卡；正文、复制、导出、历史和模型输入都不改。临时流、就地重生成不复用旧版来源；JSX 仍走自己的属性校验，不把 `href` 当 `ref`。
- 按 GFM 独立短引用或成对的两个显式标记识别，id 为 ASCII 字母或数字起首，后续可含字母、数字、点、横线和下划线，最长 128。排除代码、图片、实际链接、定义和独立 JSX 块。按出现顺序去重，最多 24 卡；正文超过 65536 字符不做二次解析。超限提示回看原文。多词围栏信息可识别；闭栏只认同字符、长度足够且无额外内容的行。
- `ChatHistory` 在单 VM 内串行执行刷新、分页、搜索定位和空正文轮的重查；`ChatWindow` 将消息、分页地板、登记一起发布。先取本会话最近 2000 条，再按内容候选 ID 每批不超过 900 定点补齐。预取可以多查（例如代码中的标记），但不可因此成卡。补拉期间保留旧窗口；失败分批呈现，取消不发布；这不是跨表事务或整个 VM 的刷新互斥。
- **语义边界**：存在=本会话有同 ID 登记，不等于来源支持回答、当前轮调用或内容可信。只有登记中的合法 HTTP(S) 网页才提供显式跳转，不自动下载图片，不接收带用户信息的 URL；查询失败、未登记、无可打开网页和跳转失败分别提示。此约束仅限新增正文卡，非全部旧链接组件安全审计。设备另验 specs/03 T4a～T4c。

## 10. AR-35 智能体发言终态（2026-12-31，专家 #6）

- 单 Agent 与群聊共用 `runAgentReply`。对工具编排的已发布版本，`metadataJson` 写入 `runId`、`agentStatus`（`success/timeout/cancelled`）、`toolLoops`。后两种另有 `partial=true`；版本独立重建提示，不根据最近运行、正文或报错文案猜测原因。纯生成不用虚构运行 ID，旧版本、旧普通中断标记不回填。
- TIMEOUT 是工具循环预算耗尽，不是网络超时。保留**当前**未决工具调用同次返回的模型正文，可能只是工具前导，明确标成未完成；无正文也在原分支留空内容的状态卡，不造替代文本。统计关联消息，分类为工具预算耗尽。模型请求历史、上下文查看、后续普通继续均排除新契约下的两类草稿。用户另存编辑是新版本，不回写旧终态。
- 取消只取本次模型调用中已到达的 `content`，不取节流 UI、`reasoning`、工具消息、上一模型调用的内容或原始错误。四个协议解析到工具信号即排除该次取消草稿，返回已聚合的调用也排除；尚未收到的信号和模型在正文里复述的资料无法推测。未出正文、仅思考、工具执行中、非流式生成取消时不造消息。保存的中断正文按已停止统计。不把中断当失败重试，不按英文 Canceled 字串吞服务端错误。
- 单发言只选一次提交路径。同一 IO 段中，正常终态返回即写；取消只在编排器提供中断快照时补写，随后继续抛出。冻结分支、模型与发言归属，消息、版本、分支关系在短 Room 事务内提交。运行表、统计与该事务分开，统计失败不重试生成。这不是全库事务或跨进程幂等保证；断电、进程死亡和存储失败不保证留稿。流式工具路径的停止控制覆盖重试入口，非流式内部重试、阻塞搜索的即时断开另验。
- 暂不把 Agent 中断版本的普通重生成、继续或表单回填当成智能体续跑。设备验证见 specs/03 T5c～T5e；无授权或无法稳定构造协议时明确记为未验。完整 W2 仍需 AR-27d。
