# RoleplayAI 第一阶段研究 · A2 竞品与开源生态能力地图

> 版本 v1.0 ｜ 2026-12-28 ｜ 子代理 r-phase1-landscape（A2）
> 对齐：总纲 §7-8 / Phase2 路线图 W1-W6
> **依据声明**：本报告基于模型知识撰写，**未联网验证**。项目能力描述截至模型知识截止点，可能滞后于最新 releases。
> 配套阅读：`03-sillytavern.md`（ST 源码级深研）、`04-products.md`（Claude/Gemini/Character.AI/Poe/RisuAI/Open WebUI/Chatbox/Cherry Studio 能力标杆）。本报告不重复其细节，只做「能力地图 + 可移植性 + 路线图对标」。
> 证据分级图例：**[K]** 公开资料确认（模型知识）／**[D]** 技术原理推导／**[U]** 未验证假设。

---

## 1. 通用 AI 客户端能力地图

### 1.1 官方 App 三巨头

| 维度 | ChatGPT App | Claude App | Gemini App |
|---|---|---|---|
| 对话管理 | 会话/项目(Projects)/记忆(Memory)/任务(Tasks 定时) | 会话/项目(Projects)/记忆(2025 起) | 会话/Gems(自定义)/临时聊天 |
| 多模型 | GPT-4o/o3/o4 系(自有) | Claude Sonnet/Opus/Haiku(自有) | Gemini Pro/Flash/Nano(自有+端侧) |
| 工件与画布 | Canvas(网页)/代码解释器 | **Artifacts**(网页/移动可看) | 网页端画布/代码执行 |
| 知识库 | 项目内文件上传+检索 | Projects 知识库(文件+指令) | Gems 指令+文件 |
| 工具与 MCP | Connectors(MCP 式)/浏览/代码执行/Operator | **MCP 支持**(2025)/计算机使用(API)/Skills(2025) | Deep Research/Workspace 集成/函数调用 |
| Agent | Operator(浏览器)/Deep Research/任务 | Claude Code(桌面)/Skills 工作流 | Project Astra(演示)/Agent 模式(2025) |
| 多模态 | 语音模式/视觉/文件/图像生成(DALL·E) | 视觉/语音(2025)/文件 | **原生多模态**/Live 语音/视频生成(Veo)/端侧 Nano |
| 导入导出 | 导出对话/记忆管理 | 导出/项目导出 | 导出较弱/Workspace 互通 |

**独有亮点**：
- **ChatGPT**：生态最大——GPTs 商店、Tasks 定时任务、Connectors 接第三方数据、跨会话记忆。[K]
- **Claude**：Artifacts 是「可运行工件」范式开创者之一；Skills(文件夹+SKILL.md)把「技能」变成可移植资产。[K]
- **Gemini**：系统级集成(Android 层)/原生多模态/免费额度激进；Veo 视频生成独有。[K]

### 1.2 开源客户端

| 维度 | LibreChat | Open WebUI | Cherry Studio | ChatWise | SillyTavern(角色扮演向) |
|---|---|---|---|---|---|
| 部署 | 自托管 Node+Mongo | 自托管 Docker | 桌面 Electron | 桌面 Electron | 自托管 Node |
| 多模型 | 多 Provider+本地 | Ollama+OpenAI 兼容 | 云+本地(Ollama) | 云+本地 | 极多 API 后端 |
| 对话管理 | 分支/提示词库/多模型对比 | 对话/文件夹/标签 | 对话/助手/智能体 | 工作区/对话 | **角色卡/场景/人格/分支** |
| 工件与画布 | 代码解释器 | 代码执行/图像生成 | 小应用/绘图 | 弱 | 聊天样式/正则渲染 |
| 知识库 | RAG(文件+向量库) | **知识库(文档集合)+RAG** | **本地知识库 RAG** | 本地检索 | 世界书(Lorebook 关键词触发) |
| 工具与 MCP | MCP(2025 起) | Functions/Pipelines/Tools(经 mcpo 接 MCP) | **MCP 市场**(2025) | MCP(较新版本) | 扩展(Extensions) |
| Agent | LangChain agents | Pipelines/Functions 编排 | 智能体+工具 | 弱 | 无(纯对话编排) |
| 多模态 | 视觉/语音(部分) | 语音(部分)/图像 | 图像生成/TTS | 图像 | **TTS/图像生成/角色语音** |
| 导入导出 | 导出/备份 | 导出 | 备份/数据管理 | 导出 | 角色卡 PNG 嵌入/导入导出生态 |

**独有亮点**：
- **LibreChat**：多模型并排对比 + LangChain agent 生态 + 企业自托管。[K]
- **Open WebUI**：Functions(Python 函数即工具)+Pipelines(可插拔管线)是「用户自带工具」范式最彻底的。[K]
- **Cherry Studio**：MCP 市场 + 知识库 + 小应用，中文社区渗透率最高；桌面端体验完整。[K]
- **ChatWise**：轻量桌面 + 本地模型优先 + 简洁多 Provider。[K]（MCP 支持具体版本存疑，[U]）
- **SillyTavern**：**与 RoleplayAI 直接对标**——角色卡(V2 规范/PNG 嵌入)、世界书(关键词递归触发+预算控制)、作者注释(深度注入)、群聊多角色、提示词管理器(排序/角色过滤/预算)、正则表达式渲染、TTS/图像生成。RoleplayAI 现有角色扮演模块能力清单几乎就是 SillyTavern 的子集（源码级细节见 `03-sillytavern.md`）。[K]

### 1.3 能力矩阵结论

- **对话管理**：业界共识 = 会话/项目/分支/记忆四层。RoleplayAI 已有会话+分支+记忆，缺「项目」容器层(W3)。
- **多模型**：全部支持多 Provider；差异在「统一契约」深度——官方 App 各自封闭，开源靠 OpenAI 兼容层收敛。**W1 的 ModelEvent 统一契约正是补这块**。
- **工件与画布**：Claude Artifacts / ChatGPT Canvas 已验证「对话旁挂可编辑工件」范式；RoleplayAI 画布 v0.1 对应此方向(W3)。
- **知识库**：开源侧 RAG 已普及(向量+关键词混合)；官方侧以「项目文件」轻量形态出现。W5 对标开源侧。
- **工具与 MCP**：MCP 已成事实标准(OpenAI/Google/Anthropic 均接入)；但**移动端 MCP 客户端几乎空白**，是差异化机会(W4)。
- **Agent**：官方 App 走「云端重 Agent」(Operator/Deep Research)；开源走「轻工具循环」。移动端只能做后者(W2)。
- **多模态**：Gemini 最强(原生)；开源侧 STT/TTS 靠外接。W6 对标官方但受端侧算力限制。

---

## 2. Agent 平台与多 Agent 框架

### 2.1 核心机制一句话拆解

| 项目 | 核心机制(一句话) |
|---|---|
| LangGraph | 把 Agent 建模为**有向图状态机**：节点=步骤，边=条件转移，checkpointer 持久化状态，支持断点恢复与 human-in-the-loop。[K] |
| AutoGen | **多 Agent 对话**：Agent 间以消息协作(群聊/双 Agent)，UserProxy 代执行代码，靠对话收敛任务。[K] |
| CrewAI | **角色协作**：Agent 有 role/goal/backstory，Task 分配，按 sequential/hierarchical 流程编排，本质是「结构化提示词+任务路由」。[K] |
| MCP | **JSON-RPC 协议**：Server 暴露 tools/resources/prompts 三类原语，Client 发现并调用；传输层 stdio/HTTP+SSE。[K] |
| Dify | **可视化工作流**：节点(LLM/代码/知识检索/条件)连线成 DAG，配套 LLMOps(监控/标注/数据集)。[K] |
| n8n | **事件驱动自动化**：触发器+节点(400+ 集成)+分支/循环，数据在节点间流动。[K] |
| OpenAI Agents SDK | **Handoff 模式**：Agent 间显式移交控制权，guardrails 校验输入输出，内置 tracing。[K] |
| smolagents(HF) | **代码即行动**：Agent 直接写 Python 代码作为 action 执行，比 JSON tool-call 表达力强。[K] |

### 2.2 可移植性评估(对 Android 单机)

**适合移植(机制层)**：
- ✅ LangGraph 的 **checkpointer+状态机**思想 → 直接映射为 W2 的 AgentRun 持久化(Room 存状态快照，崩溃/杀进程后恢复)。这是移动端 Agent 最该抄的机制。[D]
- ✅ MCP 的 **tools/resources/prompts 原语划分** → W4 直接采用其 schema 定义，但传输层选 HTTP/SSE(见 §3)。[D]
- ✅ Claude Skills 的 **文件夹+SKILL.md 约定** → 轻量、可移植、无需进程，适合做「技能包」导入导出。[D]
- ✅ OpenAI Agents SDK 的 **guardrails(输入输出校验)** → 移动端工具调用需要前置参数校验，防幻觉工具名。[D]
- ✅ CrewAI 的 **role/goal 结构化提示** → 群聊编排(现有模块)可借鉴角色卡字段化。[D]

**不适合移植(及原因)**：
- ❌ **AutoGen 式自由多 Agent 群聊**：移动端**成本/延迟/不可控**三重灾难——多 Agent 对话 token 消耗指数级，单机无法并行跑多 LLM 调用，且对话收敛无保障。只适合「单 Agent+受控子任务」模式。[D]
- ❌ **Dify/n8n 式可视化 DAG 编辑器**：手机屏幕小、交互成本高；工作流在移动端应退化为**线性/浅层技能管线**，可视化编排是桌面/云端需求。[D]
- ❌ **stdio 传输的 MCP Server**：Android 应用**无法自由 spawn 子进程**(无 root，SELinux 限制)，stdio MCP 生态(占多数)不可直接用，必须走 HTTP/SSE 或内置 in-process server。[K/D]
- ❌ **smolagents 式「写代码即行动」**：移动端无安全沙箱执行任意 Python，风险高；退化为受控 DSL 或预定义工具集。[D]
- ❌ **LangGraph 完整 Python 运行时**：太重；只取状态机+checkpoint 思想，用 Kotlin Flow/StateFlow 重写。[D]

---

## 3. Android 端特有约束与方案

| 约束 | 现实 | 可行方案 |
|---|---|---|
| 后台限制 | Android 8+ 后台进程被杀；Doze/App Standby 冻结网络与 CPU；Android 14 起前台服务必须声明类型且 dataSync 类型每 24h 限时 6h | 活跃 Agent 循环用 **foregroundService(type=dataSync 或 specialUse)+常驻通知**；超 6h 任务必须分片让出 |
| 电池/发热 | 持续 LLM 推理/网络流式请求触发温控降频，长时间任务电量焦虑 | 任务预算化：max iterations/token/时间上限；流式优先(早返回早停止)；充电时才跑重任务(WorkManager 约束) |
| 内存 | 单应用堆上限约 256-512MB(依设备)，大上下文+本地模型易 OOM | 上下文窗口裁剪/摘要压缩；本地模型用量化(GGUF Q4)；Room 分页加载 |
| 无 root/无子进程 | 不能 spawn 进程、不能装系统服务 | 工具执行退化为：HTTP 调用/WebView 受限自动化/ContentResolver/Intent；MCP 走 HTTP+SSE |
| 存储 | 应用私有目录安全，但跨应用共享受限 | 知识库/角色卡/技能包用 SAF(Storage Access Framework)导入导出 |
| 网络 | 移动网络抖动、弱网常见 | 流式断点续传(记录已收 token 偏移)、请求重试+指数退避、本地缓存最近响应 |

**业界可行模式(移动端 Agent)**：
1. **前台服务 + 通知 + 可取消**：长任务挂前台服务，通知栏显示进度，用户可停。[K]
2. **WorkManager 分片 + 断点恢复**：可延迟任务(如批量知识库索引)用 WorkManager，状态存 Room，进程被杀后从 checkpoint 恢复。[K/D]
3. **任务预算与看门狗**：每任务设 token/迭代/墙钟上限，超时强制总结收尾(而非崩溃)。[D]
4. **端侧小模型兜底**：弱网/隐私场景用 Gemini Nano(AICore)/本地量化模型做摘要、分类、轻量生成。[K]
5. **SQLite 即状态机**：Room 表即 LangGraph checkpointer 的移动端等价物——每个 AgentRun 一行状态快照。[D]

---

## 4. W1-W6 逐波对标

| 波次 | 业界已验证做法 | RoleplayAI 适配建议 | 风险 |
|---|---|---|---|
| **W1 Runtime Contracts** | LangChain astream_events 统一事件流；Vercel AI SDK data stream parts；Anthropic/OpenAI 各自流式事件；MCP ToolDefinition(JSON Schema) | 定义 Kotlin sealed `ModelEvent`(text/tool_call/thinking/usage/error/done)；`ToolDefinition` 镜像 MCP inputSchema；`AgentRun` 状态枚举。Provider 适配器各自映射到统一事件 | 过度设计契约；reasoning token/引用/工具流式各家差异大，契约要留扩展字段 |
| **W2 Agent 最小闭环** | OpenAI/Claude tool-use 循环；LangGraph ReAct+checkpoint；Agents SDK handoff+guardrails | 单协程循环：plan→tool_call→observe→repeat；Room 存 AgentRun 状态快照支持恢复；max_iter+token 预算；工具参数 JSON Schema 校验 | 无限循环/成本失控；幻觉工具名；取消与恢复竞态 |
| **W3 Project+Artifact** | Claude Artifacts；ChatGPT Canvas/Projects | 项目容器(角色卡+知识库+设置聚合)；工件卡片(代码/文档/图表)可编辑可版本化；与消息流并排 | 移动端编辑 UX 成本高；工件与消息状态同步复杂 |
| **W4 Skills+MCP+Hooks** | MCP(tools/resources/prompts)；Claude Skills(SKILL.md 文件夹)；Hooks(前后置钩子) | MCP 客户端走 **HTTP/SSE 传输**+权限门控(每工具首次调用需用户确认)；技能包=Markdown+资源文件夹导入导出；hooks 挂在 AgentRun 生命周期 | stdio MCP 生态不可用；工具执行安全(任意 HTTP 调用)；权限模型设计难 |
| **W5 Knowledge/RAG** | Open WebUI/Cherry Studio 知识库；LangChain/LlamaIndex RAG；混合检索(关键词+向量)+rerank | 升级现有关键词检索为**混合检索**：sqlite-vec 向量 KNN + 现有关键词；端侧嵌入(MiniLM 量化)或云嵌入；分块策略针对中文优化 | 嵌入成本/隐私；中文分块质量；sqlite-vec 集成(NDK/Kotlin 绑定)工作量 |
| **W6 多模态** | ChatGPT 语音/Gemini Live/Claude 视觉；开源 TTS/STT 外接 | 视觉输入(拍照/相册→多模态模型)；STT(Vosk 端侧/云)；TTS(云/端侧 edge-tts 类)；角色语音绑定 | 端侧模型体积与电池；中文 STT/TTS 质量；多模态上下文膨胀 |

---

## 5. P0/P1/P2 引入清单

### 5.1 建议引入

**P0-1 统一流式事件契约(ModelEvent)** [W1]
- 场景：所有 Provider 的流式输出归一，UI/记忆/工具调用统一消费。
- 原理：借鉴 LangChain astream_events / Vercel AI SDK 的「事件流」抽象，把各家 SSE 差异收敛为 sealed class 层次。
- 实现：Kotlin sealed interface + Flow<ModelEvent>；每 Provider 一个 mapper。
- 依赖：无外部依赖，纯架构层。与现有流式对话模块直接替换。
- 价值：★★★★★ W2-W6 全部波次的地基；不做则每个新能力都要 ×N Provider 适配。

**P0-2 Agent 循环运行时 + Room 状态快照** [W2]
- 场景：工具调用、多步任务、崩溃/杀进程后恢复。
- 原理：LangGraph checkpointer 的移动端等价——AgentRun 状态(消息/工具结果/迭代计数)持久化到 Room。
- 实现：单协程循环 + 每步写快照；前台服务保活；看门狗超时收尾。
- 依赖：P0-1 契约。与现有消息版本系统共用 Room schema。
- 价值：★★★★★ 没有持久化就没有可信 Agent；这是移动端 Agent 与云端 Agent 的最大差异点。

**P0-3 ToolDefinition + JSON Schema 参数校验** [W2/W4]
- 场景：工具调用前置校验，防幻觉工具名/参数。
- 原理：MCP/Agents SDK guardrails——调用前用 schema 校验，失败即回传错误让模型重试。
- 实现：ToolDefinition data class(name/description/inputSchema)；调用前 json-schema 校验库。
- 依赖：无。与现有搜索工具(HTTP 模板)对接。
- 价值：★★★★ 工具调用可靠性的前提；移动端无法靠服务端兜底。

**P1-4 MCP 客户端(HTTP/SSE 传输 + 权限门控)** [W4]
- 场景：接入外部工具生态(搜索/数据库/第三方 API)，差异化竞争力。
- 原理：MCP JSON-RPC 原语(tools/resources/prompts)，传输层用 HTTP+SSE 绕过 Android 无子进程限制。
- 实现：内置 MCP client；工具首次调用弹用户确认；工具列表缓存。
- 依赖：P0-3。与现有搜索工具合并为统一工具注册表。
- 价值：★★★★ 移动端 MCP 客户端空白 = 机会；但生态以 stdio 为主，可用 Server 受限。

**P1-5 技能包系统(SKILL.md 约定)** [W4]
- 场景：可导入导出的「行为资产」(如「写作助手」「翻译官」技能)。
- 原理：Claude Skills 文件夹约定——Markdown 指令+资源，零进程、纯文本、可移植。
- 实现：技能=ZIP/文件夹导入，解析 SKILL.md，注入系统提示+可选工具绑定。
- 依赖：P0-2 AgentRun。与现有角色卡体系并列(角色卡=人设，技能=能力)。
- 价值：★★★★ 角色扮演场景天然需要「技能化」(如「写诗技能」「战斗裁定技能」)。

**P1-6 项目容器(Project)+工件(Artifact)** [W3]
- 场景：一个小说项目=角色卡+世界书+知识库+画布工件聚合。
- 原理：Claude Projects/ChatGPT Projects 容器范式 + Artifacts 工件范式。
- 实现：Project 实体关联多资源；工件卡片(代码/文档/图表)可版本化。
- 依赖：现有画布 v0.1 升级。与消息系统关联。
- 价值：★★★★ RoleplayAI 的「Project」是角色扮演工作流的核心组织单元。

**P2-7 混合检索(关键词+向量)升级** [W5]
- 场景：世界书/知识库/长文档召回质量提升。
- 原理：现有 BM25/关键词 + sqlite-vec 向量 KNN，RRF 融合。
- 实现：sqlite-vec AAR 集成；嵌入用端侧 MiniLM 量化或云 API；分块中文优化。
- 依赖：现有关键词检索模块。与记忆系统共享索引。
- 价值：★★★ 召回质量质变；但 sqlite-vec 集成有工程量，放 P2。

**P2-8 语音 I/O(STT/TTS)** [W6]
- 场景：语音对话、角色语音、口述创作。
- 原理：STT 端侧(Vosk/whisper 量化)或云；TTS 云(角色音色绑定)或端侧。
- 实现：麦克风→STT→模型；模型输出→TTS→扬声器；角色卡绑定音色。
- 依赖：P0-1 契约扩展 audio 事件。与角色卡体系绑定。
- 价值：★★★ 角色扮演沉浸感强相关；但端侧模型体积/中文质量是瓶颈。

**P2-9 视觉输入管线** [W6]
- 场景：拍照识图、角色立绘理解、文档截图问答。
- 原理：图像→多模态模型 vision 输入；现有图表渲染反向支持「图→代码」。
- 实现：相机/相册选择→压缩→base64/URL 传入多模态请求。
- 依赖：多模态模型支持(P0-1 契约已留扩展)。
- 价值：★★★ 通用客户端标配；RoleplayAI 场景(立绘/截图)有独特价值。

### 5.2 不建议引入

| 能力 | 理由 |
|---|---|
| stdio MCP Server 支持 | Android 无 root 不能 spawn 子进程，SELinux 限制；强行做需 Termux 侧载，违背「通用客户端」定位。[K/D] |
| AutoGen 式自由多 Agent 群聊 | token 成本指数级、单机无法并行多 LLM 调用、收敛不可控；群聊编排现有模块已够，不需要自由对话式多 Agent。[D] |
| Dify/n8n 式可视化工作流编辑器 | 手机屏幕/交互成本不匹配；工作流应退化为线性技能管线。桌面/云端才需要可视化 DAG。[D] |
| 任意代码执行(smolagents 式) | 无安全沙箱，任意 Python 执行风险不可控；退化为受控工具集。[D] |
| 云端专属向量数据库(Pinecone 等) | 隐私+离线违背本地优先；sqlite-vec 端侧方案已覆盖单机需求。[D] |
| 完整 LangGraph Python 运行时移植 | 太重；只取状态机+checkpoint 思想用 Kotlin 重写。[D] |
| 浏览器自动化 Agent(Operator 式) | Android WebView 受限自动化不可靠，无 headless 浏览器全控制；价值低风险高。[D] |

---

## 6. 证据分级汇总

- **[K] 公开资料确认(模型知识)**：§1 各产品能力描述、§2 各项目机制、MCP 协议细节、Android 前台服务/Doze 规则、SillyTavern 特性。※ 均基于模型知识，**未联网验证**，可能滞后于最新 releases。
- **[D] 技术原理推导**：§2.2 可移植性结论、§3 移动端方案、§4 适配建议、§5 引入/不引入理由——由「已知约束+已知机制」推导，非直接引用。
- **[U] 未验证假设**：ChatWise 的 MCP 支持具体版本、Open WebUI 经 mcpo 接 MCP 的成熟度、Gemini Agent 模式(2025)的可用性范围、sqlite-vec Android AAR 的当前维护状态。这些需后续联网核实。

**总体结论**：RoleplayAI 的 W1-W6 路线图与业界演进方向高度一致；最大差异化机会在 **W4 移动端 MCP 客户端** 与 **W2 可恢复 Agent 循环**——这两块官方 App 未做、开源移动端几乎空白。最大风险是 **W5/W6 的端侧模型体积与中文质量**，建议云优先、端侧兜底。