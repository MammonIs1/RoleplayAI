# RoleplayAI 第二阶段：竞品研究与能力基准

> 版本：0.2-draft  
> 基准源码：`roleplayai-source-20261227.zip`  
> 研究日期：2026-12-28  
> 定位约束：RoleplayAI 是通用 AI 客户端与智能体工作平台；角色扮演是并列场景，不是产品中心。

## 1. 研究结论摘要

RoleplayAI 不应试图把某一个竞品完整搬进 Android。它需要组合不同产品已经验证的能力：

1. **ChatGPT Work：任务交付与持续工作流**——从“回答一条消息”扩展到“接收目标、使用上下文和工具、形成可审阅交付物、持续推进任务”。
2. **Claude Code：Agent 执行机制**——Skill、Subagent、Hook、MCP 是不同层次的机制，不能统称为插件。
3. **LibreChat：通用开源 AI 工作台**——模型、Agent、MCP、Artifacts、代码执行、Skills、Subagents、计划任务等能力形成一个可组合平台。
4. **Open WebUI：模型与工具工作空间**——模型、系统提示词、知识库、工具、MCP、函数、管线和语音/图像能力分层管理。
5. **SillyTavern：可编程上下文与多角色体验**——角色卡、Persona、World Info、群聊、扩展、RAG 和脚本系统在角色场景中形成深度配置能力；其中动态知识注入并不只适用于虚构世界。

结论：RoleplayAI 的目标不是“聊天 UI + RP 插件”，而是一个共享 AI Runtime，外层提供聊天、项目工作区、Agent 任务、知识/文件、Artifacts 和角色/世界等场景入口。

## 2. 竞品能力矩阵

| 能力域 | ChatGPT Work | Claude Code | LibreChat | Open WebUI | SillyTavern | RoleplayAI 当前源码 |
|---|---|---|---|---|---|---|
| 多模型/供应商 | 平台内模型体系与工具 | 模型产品内 | 多供应商 | 多模型/连接器 | 多后端 API | Provider/ModelConfig/Router 已有 |
| 普通聊天 | 强 | 非主界面目标 | 强 | 强 | 强（角色导向） | 已有 |
| Agent 任务执行 | 目标驱动、可审阅 | 工程任务执行 | Agents/SDK/Remote A2A | Tools/Functions/Pipelines | 脚本与扩展，不等同现代通用 Agent Runtime | Agent/Orchestrator 有结构，执行闭环需核验 |
| 子 Agent | 委派任务形态 | 独立上下文 Subagents | Subagents | 取决于工具/Agent 扩展 | 非核心 | 尚无完整独立上下文执行系统证据 |
| Skills | 工作流/能力封装形态 | 可复用指令与知识 | SKILL.md | 可加载指令/文件 | Extensions/Prompt 模板 | 尚无标准 Skill 包加载器 |
| Hooks | 内部工具/任务流程 | 生命周期事件钩子 | Agent Plugins 生命周期 hooks | Functions/Event functions | 脚本事件/扩展 | 尚无通用生命周期钩子系统 |
| MCP | 工具/应用连接 | 核心扩展协议 | MCP Server | MCP/OpenAPI | 扩展/连接器 | 目前无 MCP Client 完整实现 |
| Web Search | 内置/连接器 | 工具 | 内置 Web Search | 内置 Web Search | 扩展 | 有搜索服务配置与执行器，安全/协议/模型工具闭环需完善 |
| 代码执行 | 运行环境/工具 | 本地/远程执行环境 | 独立 Sandbox 服务 | Open Terminal/工具 | 扩展 | 尚无可用代码沙箱 |
| 知识/RAG | 文件与项目上下文 | 文件/项目上下文 | File Search/Projects | Knowledge & Documents | RAG/World Info | knowledge_files + 关键词检索；不是完整 RAG |
| 动态上下文 | 项目/任务上下文 | CLAUDE.md/Skills/工具结果 | Projects/Files/Memory | Knowledge/Memory/Prompts | World Info 关键词/正则/条件 | PromptEngine/Worldbook/Memory/Knowledge |
| Artifacts/画布 | 文档/表格/网站/工作区 | 文件与代码产物 | 侧栏可渲染 Artifacts | 通过工具/界面扩展 | 富文本/脚本内容 | Canvas v0.1 已有路由和基础渲染 |
| 任务调度 | 计划任务/持续任务 | Hooks/自动化生态 | Scheduled Chats/Automations | 依部署/扩展 | 扩展脚本 | 尚无可靠持久化任务调度器 |
| 多角色/群聊 | 多 Agent/协作场景 | Subagents | Agents/Channels | 多模型/工具 | 强项：角色卡/群聊/World Info | 角色/群聊/Orchestrator 已有部分链路 |
| 移动端优先 | 移动端与桌面 | 桌面/CLI/IDE | Web | Web | Web | Android 原生，是主要差异化 |
| 本地优先/离线 | 取决于产品功能 | 本地工作区 | 自托管部署 | 自托管 | 本地自托管 | Room 本地数据，适合本地优先 |

## 3. 关键机制拆解

### 3.1 Skill、MCP、Hook、Subagent 必须分开建模

| 机制 | 本质 | 谁决定触发 | 是否执行代码/外部动作 | RoleplayAI 对应设计 |
|---|---|---|---|---|
| Skill | 可复用任务知识、步骤、模板、参考文件 | 模型按任务匹配，或用户显式调用 | 本身通常是指令/资源，不保证执行动作 | Skill Registry + Loader |
| MCP | 标准化外部工具/资源/提示词服务协议 | 模型提出工具调用，Runtime 决定执行 | 是，调用远端服务 | MCP Client + Tool Gateway |
| Hook | 生命周期事件上的确定性拦截/动作 | Runtime 事件触发 | 可以调用本地逻辑、HTTP 或工具 | Lifecycle Event Bus + Hook Runner |
| Subagent | 独立任务执行单元，通常拥有独立上下文 | 主 Agent 委派 | 可使用受限工具 | Agent Supervisor + Child Run |
| Plugin/Extension | 一组可安装能力的分发与打包单元 | 用户安装/启用，内部机制再触发 | 视其包含的能力而定 | Extension Package Manifest |

不要将 Skill 误做成“工具列表”，不要把 MCP Server 当成 Hook，也不要把多角色群聊直接叫 Subagent。角色扮演中的角色发言、Agent 子任务和工具服务是三种不同的执行对象。

### 3.2 工具调用必须形成闭环

合格工具调用至少包含：

`模型请求工具 → Runtime 校验工具名/参数 → 权限与风险判断 → 用户确认（如需）→ 执行 → 超时/取消/重试处理 → 结果规范化 → 回传模型 → 记录审计`

只在 Prompt 中列出工具名称、或在 UI 中放一个“启用工具”开关，都不能算完成工具接入。

### 3.3 动态知识注入应通用化

SillyTavern World Info 的核心价值是：将知识条目作为动态字典，根据当前消息、历史文本、关键词和条件选择性注入 Prompt。该机制可以用于：
- 企业/个人知识库中的按需片段；
- 项目规范和代码库规则；
- 角色设定、世界观和剧情状态；
- 游戏任务、地图、物品、生产配方；
- 设备说明、操作手册和长期个人上下文。

因此，RoleplayAI 应将 Worldbook 能力抽象为通用 Context Source / Context Rule，而不是把它永久锁死在 RP 数据域。

## 4. 产品机会与差异化

### 必须做强
- Android 原生交互与可靠的流式聊天。
- 统一模型/协议/参数配置和调用诊断。
- 本地优先的会话、分支、版本、文件和知识数据。
- 可解释的上下文构建与预算管理。
- 有权限、状态机、审计和恢复能力的 Agent Runtime。
- 可直接查看、编辑、导出和版本化的 Artifacts。

### 不应盲目追赶
- 不在手机本地执行任意高风险代码；应接入隔离的远程执行环境。
- 不在首期实现复杂团队协作和云端共享，需要服务端基础设施。
- 不要为“插件数量”而做一个缺乏权限和版本管理的插件市场。
- 不要将桌面 Agent 的文件系统/终端权限直接映射成 Android 全盘访问。

## 5. 研究来源

- [ChatGPT Work 官方介绍](https://chatgpt.com/work/)：目标驱动任务、跨应用上下文、可审阅交付物、计划/周期任务。
- [ChatGPT Work 入门文档](https://learn.chatgpt.com/docs/get-started-with-work)：区分普通 Chat 与委派完整任务的 Work 模式。
- [Claude Code Features Overview](https://code.claude.com/docs/en/features-overview)：Skill 与 Hook 的触发方式、确定性和上下文成本差异。
- [Claude Code Hooks](https://code.claude.com/docs/en/hooks)：生命周期事件与不同 Hook 类型。
- [LibreChat Features](https://www.librechat.ai/docs/features)：Agents、MCP、Artifacts、Skills、Subagents、Scheduled Chats、Code Interpreter、Projects。
- [LibreChat Code Interpreter](https://www.librechat.ai/docs/features/code_interpreter)：隔离沙箱作为独立服务，不是客户端本地随意执行。
- [Open WebUI Features](https://docs.openwebui.com/features/)：模型、知识库、提示词、工具、MCP、语音/图像与终端能力。
- [Open WebUI Tools](https://docs.openwebui.com/features/tools/)：Tools 由模型调用；Functions 改变应用行为；Pipelines 在独立服务运行。
- [SillyTavern 官方文档](https://docs.sillytavern.app/)：角色卡、Persona、群聊、RAG、扩展和脚本。
- [SillyTavern World Info](https://docs.sillytavern.app/usage/core-concepts/worldinfo/)：按关键词/条件动态注入上下文，条目也可用于非虚构知识。
- [SillyTavern Group Chats](https://docs.sillytavern.app/usage/characters/groupchats/)：群聊回复策略与发言选择。
- [MCP 官方规范](https://modelcontextprotocol.io/specification/2025-11-25)：Host/Client/Server、Tools/Resources/Prompts 与协议交互。

## 6. 证据边界

- 竞品功能以官方文档为主；产品宣传页不代表每个能力在所有计划、部署方式或移动端均可用。
- RoleplayAI 当前状态以 ZIP 源码静态检查为依据；没有把文档中的“已完成”自动视为真机可用。
- 本报告提出的是产品能力基准，不等于要求一次性实现所有竞品功能。
