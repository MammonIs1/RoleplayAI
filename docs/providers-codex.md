# Codex 交互式协议（Responses API）供应商适配

> 状态：**代码完成 + 单元测试通过；真实服务端验证待用户进行**（见 §6）。
> 本文档所有"官方行为"结论均取自 openai/codex 源码（GitHub `openai/codex`，`main` 分支，≈0.181.0-alpha），非猜测。

## 1. 这是什么

目标第三方服务只开放 `/v1/responses`（OpenAI **Responses API**），不再支持 `/v1/chat/completions`，并校验一组 Codex 引擎指纹请求头（`originator`、`User-Agent`、`x-codex-*`、客户端版本）。

本适配让 RoleplayAI 以**独立客户端**身份接入该服务：只改本地请求构造与响应处理，不改服务端、不依赖官方 Codex CLI、不需要代理或额外进程。服务提供方已明确允许自行适配（用户确认）。

新增协议 `codex`，与现有 `openai_compat` / `gemini` / `anthropic` 并列，互不影响。

## 2. 用户怎么用

1. 设置 → 供应商 → 添加供应商。
2. 协议选 **Codex (Responses)**。
3. 填写：
   - **Base URL**：填到 `/v1`，例如 `https://host/v1`（适配器会拼成 `/v1/responses`）。
   - **API Key**：加密存储。
   - **Model ID**：在供应商详情页的模型配置里填写（可自由配置；若服务未开放 `/models`，拉取列表会失败，手填即可）。
4. 会话里选择该模型即可聊天（流式、多轮、停止、重新生成均复用现有聊天链路）。

## 3. 实现结构（最小侵入）

| 文件 | 职责 |
|---|---|
| `data/provider/CodexIdentity.kt` | 身份头适配模块：构造 `originator` / `User-Agent` / `session-id` / `thread-id` / `x-codex-installation-id`，支持 `extraHeaders` 覆盖 |
| `data/provider/CodexResponsesProvider.kt` | Responses API 协议适配器：请求体、SSE 事件流、流式/多轮、工具调用解析、`x-codex-turn-state` 回放、取消、重试 |
| `data/provider/ProviderRouter.kt` | 新增 `codex` 协议分支（`newProvider` / `listModelsForProvider`），其余协议不变 |
| `ui/settings/ProvidersScreen.kt` | 供应商对话框新增协议选择器 + 按协议提示 Base URL |

未改动：数据库 schema（`protocol` 为自由字符串，无需迁移）、其他 Provider、Agent 执行逻辑、领域层接口。

## 4. 请求头适配（重点）

### 4.1 自动发送的身份头（默认值有源码依据）

| 头 | 默认值 | 官方源码依据 |
|---|---|---|
| `originator` | `codex_cli_rs` | `codex-rs/login/src/auth/default_client.rs` `DEFAULT_ORIGINATOR` |
| `User-Agent` | `codex_cli_rs/0.180.0 (Linux 6.6; aarch64) unknown` | 同文件 `get_codex_user_agent()`：`{originator}/{版本} ({os} {osVersion}; {arch}) {终端token}` |
| `session-id` / `thread-id` | 每实例随机 UUID | `codex-rs/codex-api/src/requests/headers.rs` `build_session_headers()` |
| `x-codex-installation-id` | 进程内稳定 UUID | `codex-rs/core/src/client.rs` `X_CODEX_INSTALLATION_ID_HEADER` |
| `Authorization` / `Content-Type` / `Accept` | `Bearer <key>` / `application/json` / 流式 `text/event-stream` | 请求层 |

版本默认 `0.180.0`（任务书实测可通过）。User-Agent 的 OS/arch/终端段可配置（`CodexIdentity` 的 `osType`/`osVersion`/`arch`/`terminalToken`/`userAgentOverride`）。

### 4.2 动态头：`x-codex-turn-state`

官方 `client.rs` 注释明确：`x-codex-turn-state` 是**粘性路由令牌**——回合开始从**响应头**取得，并在该回合的后续请求中**重放**。它不是固定值。

本适配器据此实现：收到响应时捕获 `x-codex-turn-state` 响应头，后续请求自动回放（见 `CodexResponsesProvider.captureTurnState` / `requestHeaders`）。

### 4.3 不硬编码的 `x-codex-*` 头

官方还存在 `x-codex-routing-hint` / `x-codex-parent-thread-id` / `x-codex-window-id` / `x-codex-turn-metadata` 等头（`client.rs`），但它们要么是会话级动态值、要么取决于具体后端，**无法一概而论**。按任务书"不得假定所有 `x-codex-*` 都是固定值 / 不得凭空编造字段"，这些**不内置默认值**，而是通过 `extraHeaders` 按服务方实测规范配置（见 §5）。

### 4.4 交互式 vs `codex exec` 的差异

官方 CLI 的交互式与 `codex exec` 共用同一二进制与 `originator` 默认值；二者的身份差异来自 CLI 入口注入的 `session_source` / `originator`（`client.rs` 的 `ModelClientState`），**HTTP 层的确切区分点未在源码中完全定位**。任务书实测"`codex exec` 被拒、交互式通过"，故本适配以**交互式**身份为目标（`originator: codex_cli_rs` + 会话头 + Codex 格式 UA）。若你的服务仍有差异校验，请以 §5 的 `extraHeaders` 微调，并对照官方客户端实测。

## 5. 按服务方规范微调（extraHeaders）

供应商的 `headers_json` 字段会作为 `CodexIdentity.extraHeaders` 合并，**优先级最高**，可覆盖任意默认头或新增服务方要求的头。当前 UI 未提供编辑入口，可通过数据导入（`headersJson` 字段）或后续需要时补一个编辑框。示例：

```json
{
  "x-codex-routing-hint": "服务方实测值",
  "x-codex-window-id": "服务方实测值",
  "User-Agent": "codex_cli_rs/0.180.0 (Linux 6.6; aarch64) unknown"
}
```

## 6. 验证状态（如实区分）

| 层级 | 状态 |
|---|---|
| HTTP 请求格式正确（Responses 请求体、input、SSE 事件解析） | ✅ 单元测试覆盖（`CodexResponsesProviderTest` / `CodexIdentityTest`） |
| Responses API 协议兼容（流式/多轮/工具/usage/取消） | ✅ 单元测试覆盖协议逻辑；网络层待真机 |
| 客户端接入规范兼容（身份头按官方源码构造） | ✅ 默认值有源码依据；单测覆盖 |
| **服务端真实验证通过** | ⏳ **待用户用真实 Base URL + Key 实测**（本环境无服务凭据，无法代发请求） |
| 流式聊天和工具调用正常 | ⏳ 待真机 + 真实服务验证 |

> 按任务书要求："没有经过真实 API 验证的功能，不得标记为真实可用。" 上表后两行因此标为待验证。请你在真实服务上跑通后，把结果回填到 `docs/STATUS.md`。

## 7. 已知限制

1. `session-id` / `thread-id` 目前每请求随机（Provider 按请求构造，无会话上下文）。若服务方要求同一会话内一致，需要把会话级 id 下放到 Provider 生命周期——属后续增强。
2. `x-codex-turn-state` 回放是"上一响应 → 下一请求"的近似（官方是回合级）。多数场景足够。
3. 工具调用为**协议层**支持（请求带 `tools`、`input_items` 透传 `function_call_output`、解析 `function_call`）；完整的工具编排属领域层，当前聊天流程未启用，未改动 Agent 逻辑。
4. 模型列表拉取为尽力而为（服务未开放 `/models` 时失败，手填 Model ID）。