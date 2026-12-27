# R-CONF 研究报告：设置层级 + 配置继承 + 工具生态架构

> 任务：docs/MASTER_TASKS.md §3.1 R-CONF（产出即本文件）。只读研究，未修改任何项目文件。
> 生成：2026-12-27。证据等级：**[A]** = 源码直接核实（附 文件:行号）；**[B]** = 项目文档声称（providers.md / schema.sql / STATUS.md）；**[C]** = 本报告设计推断。
> 说明：总任务书原文（含「第十部分 10 个问题」）未随仓库分发，磁盘检索无果；§5 按 R-CONF 任务消息中内嵌的问题域重建 10 问并逐条作答，若原文措辞不同请以本报告结构映射核对。

---

## 0. 现状盘点（证据基线）

### 0.1 配置存储现状——五处散点，无统一解析层

| 层级 | 现有载体 | 字段 | 证据 |
|---|---|---|---|
| 应用级 | `AppSettings`（SharedPreferences） | persona、memoryAutoExtract、autoUpdateWorldState、autoUpdateRelationship、extractModelConfigId | [A] `data/settings/AppSettings.kt:50-65` |
| 供应商级 | `providers` 表 | protocol/baseUrl/apiKeyEnc/timeoutMs/maxRetries/headersJson/extraParamsJson/enabled | [A] `data/db/entity/ProviderEntities.kt:10-25` |
| 模型级 | `model_configs` 表 | paramsJson（temp/top_p/max_tokens/stop/penalties/seed/extra）、capabilitiesJson（实际只写 reasoning_* 键）、fallbackConfigId、sortOrder | [A] `ProviderEntities.kt:40-52`、`ui/settings/ModelEditScreen.kt:240-260` |
| 会话级 | `conversations` 表散列 | modelConfigId、reasoningLevel、temperature、mode、characterIdsJson、orchestratorPolicy、promptPresetId、titleAuto、archived | [A] `data/db/entity/MessageEntities.kt:10-29` |
| 角色/Agent 级 | `characters` / `agents` 表 | modelConfigId、promptPresetId、promptOverride、genParamsJson；agents 另有 **toolIdsJson（休眠字段，全仓无任何消费点**，仅存取与导出） | [A] `DomainEntities.kt:11-24,233-247`；grep toolIdsJson 仅命中实体/迁移 SQL/AgentsScreen 默认值/DataManage 导出 |
| 预设级 | `prompt_presets` 表 | name/parentPresetId/version/modulesJson；模块含 id/type/position/priority/enabled/override_of，**继承链合并已实现** | [A] `DomainEntities.kt:251-260`、`domain/prompt/PromptEngine.kt:32-40,339-365` |

### 0.2 参数解析现状——四份重复代码，优先级与任务书不一致

当前唯一「解析」逻辑散落在 `ChatScreen.kt` 四处（普通生成/群聊/重生成/内部调用），顺序为：

```
resolved.params（model_configs.paramsJson，经 ProviderRouter.resolve）
  ← conv.reasoningLevel ?: capabilities.reasoning_level   （会话 > 模型能力默认）
  ← conv.temperature 覆盖                                  （会话级）
  ← 角色 genParamsJson 逐键合并、最后写入 = 覆盖以上全部    （角色级反而最高！）
```

[A] `ui/chat/ChatScreen.kt:258-275`（同型代码另见 :440-447、:544-551、:730-737）；
[A] `data/provider/ProviderRouter.kt:60-77`（供应商 timeout/headers/extraParams + 模型 params 合成 Resolved）。

**关键发现**：
1. 角色 genParams 目前**压过**会话 temperature——与任务书「请求覆盖 > 对话 > 角色默认 > 应用默认」相反。属行为变更点，需主代理决策（§5-Q6）。
2. **不存在**应用级默认生成参数、不存在单次请求覆盖层。
3. 参数合并为「逐键、低层不覆盖高层显式值」的雏形已存在（extraParams/extra 均 `if (!has(k))` 合并，[A] `OpenAiCompatProvider.kt:210-214`），但无来源标注、无能力截断、无校验。
4. 每次生成的模型/参数**已有审计位**：`generation_stats` 记 modelConfigId [A] `ChatScreen.kt:342`；`message_versions.modelConfigId` 在生成路径写入（存的是模型名而非 configId）[A] `ChatScreen.kt:501,520`；`message_versions.paramsJson` 列存在但**活路径未写**（仅导入回填）[A] `MessageEntities.kt:73-74`、`RoomMessageStore.kt:146`——这是单次请求覆盖的现成落库位。
5. `prompt_builds` 已审计提示词组装 [A] `RoleplayPromptBuilder.kt:154-183`，但**参数组装无对应审计**。

### 0.3 四协议 tools 支持核查（任务要求，逐适配器读码结论）

| 协议 | 请求侧 tools | 响应侧 tool_call | 结果回传 | 结论 |
|---|---|---|---|---|
| openai_compat（含 custom→此实现） | ✗ `buildRequestBody` 无 tools 键 [A] `OpenAiCompatProvider.kt:169-232` | ✗ `parseSseLine` 只取 content/reasoning_content，忽略 `delta.tool_calls`；`parseNonStream` 只读 `message.content` [A] :242-277 | ✗ 无 tool role 消息构造 | **完全未支持** |
| gemini | ✗ 无 functionDeclarations [A] `GeminiProvider.kt:40-88` | ✗ `parseResponse` 只取 text/thought parts [A] :91-103 | ✗ | **完全未支持** |
| anthropic | ✗ 无 tools [A] `AnthropicProvider.kt:42-91` | ✗ `parseResponse` 只处理 text/thinking 块，`tool_use` 块被忽略 [A] :94-115 | ✗ | **完全未支持** |
| codex（Responses API） | △ `params["tools"]` 透传 [A] `CodexResponsesProvider.kt:131` | △ 非流式解析 `function_call`（call_id/name/arguments）[A] :280-297；**流式路径未解析 function_call 事件** | △ `params["input_items"]` 原始项透传（function_call_output 可回放）[A] :158-159 | **仅协议层半成品**，编排属领域层且未接 |

统一接口层同样没有工具概念：`ChatRequest` 无 tools 字段（只能塞 params map）、`StreamResult` 无 tool_calls、`ModelProvider.stream` 回调只有 (content, reasoning) [A] `domain/provider/ModelProvider.kt:13-53`。
但**消息系统已预留工具身份**：`SpeakerType.TOOL` 枚举存在 [A] `core/model/Enums.kt`；`agents.toolIdsJson` 字段存在但休眠（§0.1）。
`capabilitiesJson` 的 tools/vision 能力位：providers.md §2 声称支持 [B] `docs/providers.md:36-38`，**实际代码只读写 reasoning_* 键** [A]（ModelEditScreen/ReasoningSpecs 全文无 tools/vision）——文档超前于实现，设计时按「未实现」对待。

### 0.4 安全与 DI 现状

- `SecretCipher`：Keystore AES-GCM，单一 alias `roleplay_api_key`，base64(iv‖ct)，掩码前4后4，导出默认排除 [A] `data/security/SecretCipher.kt`。可直接复用于工具服务 Key。
- 手工 DI：`AppContainer` 全 lazy 单例，`regenerateUseCase(provider)` 为工厂方法先例 [A] `di/AppContainer.kt:22-81`。新服务注册器应在此挂载。
- 备份：DataManageScreen 全表导出（schemaVersion=2），**逐表手工 put 字段**——新增表/列必须同步改导出与导入两处 [A] `ui/data/DataManageScreen.kt:218-268`。
- Room：version=9，24 实体，迁移 1→9 全部为增量式（ADD COLUMN 带 DEFAULT / CREATE TABLE IF NOT EXISTS），schema 5-9.json 已导出 [A] `AppDatabase.kt:74,92-235`、`app/schemas/`。

---

## 1. 信息架构图（文字版）

```
┌────────────────────────── AppContainer（手工 DI，唯一组装点）──────────────────────────┐
│                                                                                      │
│  L1 应用级                                                                            │
│  ├─ app_defaults（新表，单行）：默认模型configId / 默认生成参数JSON / 默认搜索服务        │
│  ├─ AppSettings(prefs，保留)：persona / 自动化开关（现状不动）                          │
│  └─ 服务注册表 tool_services（新表）：kind = search│mcp│code_exec│vision│image_gen     │
│       （一期只有 search 有执行器；其余 kind 仅注册占位→二期）                            │
│                                                                                      │
│  L2 对话级                                                                            │
│  └─ conversations：现有热路径列不动（modelConfigId/reasoningLevel/temperature/         │
│     promptPresetId/mode）＋ 新增 settingsJson 长尾列（工具开关/逐键参数覆盖/genPresetId）│
│                                                                                      │
│  L3 单次请求级（内存态，不新增持久层）                                                  │
│  └─ ChatViewModel 一次性覆盖：模型/参数/工具开关 → 发送即消费                            │
│     审计落位：message_versions.modelConfigId/paramsJson（列已存在）＋ generation_stats   │
│                                                                                      │
│  L4 预设级                                                                            │
│  ├─ prompt_presets（复用）：提示词模块 + parentPresetId 继承链（已实现）                 │
│  └─ 同表扩展 presetKind/paramsJson/modelConfigId → 生成预设（扁平，不继承）              │
│                                                                                      │
│  ─────────────────────────── 解析与执行 ───────────────────────────                   │
│  ConfigResolver（新，纯函数+单测，house style）                                        │
│    输入：L3覆盖 > L2对话 > 角色/Agent > L1应用默认 > 模型配置 > 协议默认                  │
│    输出：EffectiveConfig{ 值 + 每键来源 source + 截断标记 }                              │
│    末段：模型能力约束截断（温度区间/max_tokens/推理档位/工具可用性/参数白名单）             │
│                                                                                      │
│  ToolRunner（新）：服务调用状态机 + tool_runs 审计表                                    │
│    触发：① 显式指令（一期主路，全协议可用）② 模型 tool_call（仅 codex 可用，二期补齐）     │
│    注入：搜索结果作为 PromptEngine 模块（user_prefix/system_tail）进现有预算/截断/审计管线 │
│                                                                                      │
│  UI：设置首页 +「工具与服务」入口；Effective Config 面板（Prompt Inspector 加参数页签）    │
│      工具状态卡（消息流内 + 输入区 chips）                                              │
└──────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. A. 设置层级设计（四层）

### A1 应用级：Provider 体系 → 可扩展服务注册

**结论：新建 `tool_services` 表，不用 SharedPreferences JSON。** 理由：
- providers 表已是「网络服务注册」的成熟先例（baseUrl/key 加密/超时/重试/启用位/测试连接），服务注册照抄其形态，认知成本最低；
- prefs JSON 不透明、不可查询、且现有备份走 DB 导出（AppSettings.exportMap 仅覆盖 4 个开关 [A] `AppSettings.kt:68-73`），服务配置进 prefs 会脱离统一备份/恢复；
- 表结构天然支持「未来 MCP/代码执行/视觉服务」以 kind 扩展，无需再迁移。

DDL 草案（进 schema v10）：

```sql
CREATE TABLE IF NOT EXISTS tool_services (
  id TEXT PRIMARY KEY NOT NULL,
  kind TEXT NOT NULL,                  -- search|mcp|code_exec|vision|image_gen（一期仅 search 可执行）
  name TEXT NOT NULL,
  baseUrl TEXT NOT NULL,
  protocol TEXT NOT NULL,              -- search: serpapi|tavily|bocha|custom_http；二期: mcp_http|mcp_sse 等
  apiKeyEnc TEXT,                      -- Keystore AES-GCM 密文，复用 SecretCipher；导出排除
  authHeaderTemplate TEXT,             -- 如 "Authorization: Bearer {{api_key}}"；空则走 query 参数
  requestTemplateJson TEXT NOT NULL,   -- {"method":"GET","urlTemplate":"...{{query}}...","headers":{...},"bodyTemplate":null}
  responseRuleJson TEXT NOT NULL,      -- {"resultsPath":"$.organic[]","title":"title","url":"link","snippet":"snippet","maxResults":5}
  timeoutMs INTEGER NOT NULL DEFAULT 15000,
  enabled INTEGER NOT NULL DEFAULT 1,
  lastTestAt INTEGER, lastTestOk INTEGER, lastTestError TEXT,   -- 「测试连接」结果，仿 ProviderRouter.testConnection
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS index_tool_services_kind ON tool_services(kind);
```

配套应用默认（新表，单行 id='default'；与 prefs 开关分工：**生成参数类进表，轻量开关留 prefs**）：

```sql
CREATE TABLE IF NOT EXISTS app_defaults (
  id TEXT PRIMARY KEY NOT NULL,               -- 恒为 'default'
  defaultModelConfigId TEXT,                  -- 新会话默认模型
  defaultParamsJson TEXT NOT NULL DEFAULT '{}',  -- 应用级默认生成参数（temperature 等）
  defaultReasoningLevel TEXT,
  defaultSearchServiceId TEXT,                -- 默认搜索服务
  updatedAt INTEGER NOT NULL
);
```

> 备选（零迁移）：默认生成参数塞 AppSettings prefs。缺点：解析器要跨 DB/prefs 双源读取，备份口径分裂。**不推荐**，但成本低，若主代理求快可先 prefs 后迁表。

### A2 对话级：加列 vs 新表 JSON

**结论：混合——热路径保留现有散列，长尾新增一列 `conversations.settingsJson TEXT NOT NULL DEFAULT '{}'`。** 评估：

| 方案 | 优点 | 缺点 |
|---|---|---|
| 全部加列 | 类型安全、可查询 | 每个新配置=一次迁移+实体改动；表已 14 列，工具开关/多参数覆盖会迅速膨胀到 25+ 列 |
| 新表 conversation_settings（1:1） | 隔离干净 | 每次读会话多一次 JOIN；与现有散列形成双头管理，迁移期最乱 |
| **settingsJson 单列（推荐）** | 一次迁移永久扩展；与全仓 JSON 列惯例一致（paramsJson/capabilitiesJson/genParamsJson/modulesJson/headersJson 皆此模式）；无 JOIN | 长尾字段失去 SQL 可查询性（可接受：配置只按会话整读） |

settingsJson 结构约定：

```json
{
  "genPresetId": "uuid|null",
  "toolOverrides": { "search": { "enabled": true, "serviceId": "uuid", "maxResults": 5 } },
  "paramOverrides": { "temperature": 0.7, "max_tokens": 2048 }
}
```

现有 `modelConfigId/reasoningLevel/temperature/promptPresetId` **保持原列不动**（每轮发送都读的热路径；且 DataManage 导出、MessageDao 的 setModelConfig 等 8 个 UPDATE 语句全部免改 [A] `MessageDao.kt:27-51`）。新增 DAO 方法 `setSettingsJson(id, json, now)` 一个即可。

### A3 单次请求覆盖：生命周期与存储

**结论：内存一次性覆盖，「下一条消息失效」，审计借现有列，不新建持久层。**

- **生命周期**：默认 **one-shot**——覆盖只在「下一次发送」生效，发送完成后 VM 状态清空（ChatGPT「换模型重生成」语义）。提供「固定为本会话默认」按钮把覆盖提升到 L2（写 conversations 列/settingsJson），这是唯一持久化路径。理由：会话级已有 L2 承载持久配置，L3 若也持久化会出现两份真相；one-shot 心智负担最小。
- **存储位置**：
  - 生效期：`ChatViewModel` 内存 state（现有 `_currentModelId/_reasoningLevel/_temperature` 即此形态 [A] `ChatScreen.kt:97-99`），新增 `_requestOverride` 容器；
  - 审计：写入**已存在**的 `message_versions.modelConfigId`（现成 [A] `ChatScreen.kt:501`，注意现值存模型名，建议统一改存 configId+模型名双字段或维持现状并记录约定）与 `message_versions.paramsJson`（列在、活路径未写 [A] `MessageEntities.kt:74`，正好补上）；`generation_stats` 已记模型与档位。**零新表**。
- 工具开关的 one-shot：输入区 chip 切换，仅影响当前这条待发消息（工具结果注入该轮上下文），不落库；要常驻去 L2 开。

### A4 预设级：prompt_presets 复用度评估

**结论：提示词预设 100% 复用；生成预设建议同表扩展（加 3 列），不新建表。**

- 已可复用 [A] `PromptEngine.kt:32-40,317-365`：模块规范（position 七档/priority/enabled/override_of）、parentPresetId 继承链合并、会话绑定 `conversations.promptPresetId`、角色绑定 `characters.promptPresetId`、预设管理 UI（PromptAndAppearanceScreens）。
- 生成预设（温度/top_p/max_tokens/推理档/可选模型）缺载体。两案：
  - **推荐**：`prompt_presets` 加列 `presetKind TEXT NOT NULL DEFAULT 'prompt'`、`paramsJson TEXT NOT NULL DEFAULT '{}'`、`modelConfigId TEXT`。存量行零改动（默认 'prompt'）；预设列表/CRUD/绑定 UI 复用；生成预设扁平使用（忽略继承链，resolvePresetModules 对其返回空）。
  - 备选：新表 `gen_presets`。干净但多一套 DAO+UI+备份条目，收益仅「隔离」。
- 绑定链补全：会话生成预设走 `settingsJson.genPresetId`（A2）；角色/Agent 已有 genParamsJson 承载，不动。

---

## 3. B. 配置继承解析

### B1 优先级链（含现状偏差声明）

**目标链（任务书口径，高→低）**：

```
① 请求覆盖（L3，one-shot）
② 对话级（L2：散列 + settingsJson.paramOverrides）
③ 角色/Agent 默认（characters.genParamsJson / agents.genParamsJson）
④ 应用默认（app_defaults.defaultParamsJson）
⑤ 模型配置基线（model_configs.paramsJson，经 ProviderRouter.resolve）
⑥ 协议默认（适配器硬编码，如 Anthropic max_tokens=1024 [A] AnthropicProvider.kt:79）
```

**合并语义**：逐键 first-non-null 获胜；map 类配置**按键合并而非整表替换**（对话设 temperature 不得清空模型的 top_p）。此语义在 extraParams 合并处已有先例 [A] `OpenAiCompatProvider.kt:210-214`。

**⚠ 现状偏差（必须决策）**：现码角色 genParamsJson 最后合并、压过会话 temperature [A] `ChatScreen.kt:268-275`，与目标链②>③相反。改为目标链是**行为变更**（老用户角色卡参数会开始被会话覆盖）。建议：默认按目标链执行 + 设置项「角色参数优先」开关兼容旧行为；或主代理直接拍板目标链（更符合「对话级高于角色默认」的通用心智）。

**能力约束截断（合并后、发请求前，末段执行）**：
1. temperature ∈ [0,2] 截断，越界记 CLAMPED；
2. max_tokens ≤ capabilities.maxOutputTokens（若声明；未声明不截，仅 Anthropic 类有协议默认的照协议默认）；
3. reasoning_level 必须 ∈ `ReasoningSpecs.fromCapabilities` 的 levels [A] `ReasoningSpecs.kt:48-60`，否则回落默认档并记 CLAMPED（现有「会话档位 ?: 能力默认」逻辑 [A] `ChatScreen.kt:258-261` 收编进解析器）；
4. 工具绑定：目标模型/协议无 tools 能力（§0.3 核查表）→ 丢弃绑定并记原因「协议不支持」，**不静默**；
5. 未知参数键：白名单外且不在 extra 显式声明 → 丢弃 + 警告条目（防脏参数打爆第三方 API）。

### B2 Effective Configuration 解析函数设计

新文件 `domain/config/ConfigResolver.kt`，**纯函数 + 全单测**（遵循本仓 buildRequestBody/parseSseLine 纯函数惯例 [A] 各适配器 internal fun 注释「单测覆盖」）：

```kotlin
enum class ConfigSource { REQUEST_OVERRIDE, CONVERSATION, CHARACTER, APP_DEFAULT, MODEL_CONFIG, PROTOCOL_DEFAULT }

data class FieldTrace<T>(
    val value: T,
    val source: ConfigSource,      // 最终取值来源
    val overridden: List<ConfigSource>,  // 被它盖掉的层（UI 展示「盖过了谁」）
    val clamped: Boolean = false,  // 是否被能力截断
    val clampNote: String? = null, // 如「已按模型上限截为 4096」
)

data class EffectiveConfig(
    val modelConfigId: String,
    val params: Map<String, Any?>,
    val reasoning: FieldTrace<String?>,
    val temperature: FieldTrace<Double?>,
    val maxTokens: FieldTrace<Int?>,
    val toolBindings: List<ToolBinding>,     // 含被能力过滤的记录
    val traces: Map<String, FieldTrace<*>>,  // 其余参数逐键来源
    val warnings: List<String>,              // 丢弃键/截断/协议不支持工具等
)

/** 输入：各层原始 JSON/map（可空），输出：解析结果。无任何 IO，可单测。 */
object ConfigResolver {
    fun resolve(
        requestOverride: Map<String, Any?>?,   // L3
        conversation: ConversationLayer?,      // L2：散列列 + settingsJson 解析结果
        character: Map<String, Any?>?,         // L3 角色 genParamsJson
        appDefault: Map<String, Any?>?,        // L1 app_defaults
        modelConfig: Map<String, Any?>,        // L5 model_configs.paramsJson
        capabilities: JSONObject,              // 能力约束（截断用）
        toolRequest: List<ToolBinding>,        // 工具开关请求态
    ): EffectiveConfig
}
```

落点：`AppContainer` 增 `configResolver`（无依赖纯 object 亦可）；**替换** ChatScreen 四处重复组装段（:258-275 等）与 RegenerateUseCase 的 params 入参拼装，使「重新生成/继续生成/记忆提取」与主对话同一解析口径（现 PostTurnUpdater 硬编码 temperature=0.1 [A] `PostTurnUpdater.kt:92` 属内部调用特例，保留但注明来源=内部固定）。

### B3 配置来源可视化（UI）

- **入口**：Prompt Inspector 现有弹层加「参数」页签（提示词组装已有审计 [A] `RoleplayPromptBuilder.recordBuild`，参数审计天然同屏）；每轮生成时 ConfigResolver 的 warnings/traces 随 `prompt_builds` 旁路记录（可扩 prompt_builds 一列 `configTracesJson`，或一期先只在内存展示、Inspector 打开时即时重算——**来源不落库、按需重算**，避免双份真相漂移）。
- **字段行形态**：`温度 0.7  [来自：对话自定义]（盖过：模型配置 0.9） [恢复默认]`；被截断的行尾标 `⚠ 已按模型上限截断`；来源徽标四色：请求覆盖/对话自定义/角色/应用默认。
- **恢复默认按钮**：逐字段——清除该键在 L2 的覆盖值（散列置 NULL / settingsJson 删键），解析立即回落到下一层；面板级「全部恢复默认」清空 settingsJson.paramOverrides。L3 覆盖的「清除」= 取消一次性状态。
- 设置页（模型编辑/对话设置）同步显示「当前生效值 = 解析结果」，避免用户只看模型配置页误判实际参数。

---

## 4. C. 工具生态（分期）

### C1 一期：联网搜索服务闭环（可落地）

**① 服务管理**（应用级）：设置首页新入口「工具与服务」→ 服务列表（仿 ProvidersScreen 卡片列表）→ 服务编辑页：baseUrl / Key（掩码录入，SecretCipher 加密）/ 协议模板选择 / 请求模板（method+url+headers+body，占位符 `{{query}}` `{{api_key}}`）/ 响应解析规则（resultsPath/title/url/snippet 四路径 + maxResults）/ **测试连接**（发一条固定探测 query，记录 lastTestAt/Ok/Error，仿 `ProviderRouter.testConnection` [A] `ProviderRouter.kt:100-115`）。预置模板：SerpAPI / Tavily / Bocha / 自定义 HTTP（cover 主流搜索 API，模板即数据，不改代码加新服务）。

**② 对话级开关 + 参数**：会话设置（L2 settingsJson.toolOverrides.search）：启用开关、选服务（默认 app_defaults.defaultSearchServiceId）、maxResults、注入方式。输入区搜索 chip 显示当前状态。

**③ 执行链路**——一期双触发，**主路是显式指令，不依赖协议 tools**：

```
路 A（显式指令，全协议可用，一期主路）：
  用户开搜索 chip 发送 / 或指令「搜索：xxx」
  → ToolRunner 调服务（状态机见 C3）
  → 结果格式化为文本模块（标题/摘要/链接，限 maxResults × 400 字）
  → 作为 PromptEngine 模块注入（position=user_prefix 或 system_tail，
    复用现有预算/截断/prompt_builds 审计管线 [A] PromptEngine.Inputs.presetModules 同型）
  → 继续正常生成；工具运行记录写 tool_runs

路 B（模型 tool_call，仅 codex 协议现在可用）：
  请求带 tools 定义（CodexResponsesProvider 已透传 [A] :131）
  → 响应解析 function_call（已实现，仅非流式 [A] :280-297；流式事件解析需补）
  → 领域层执行 → function_call_output 经 input_items 回放（已透传 [A] :159）
  → 继续生成。openai_compat/gemini/anthropic 的 tools 请求/响应扩展列为二期，
    扩展点已定位：OpenAiCompat buildRequestBody 加 tools、parseSseLine 加 delta.tool_calls、
    新增 tool role 消息构造；Gemini functionDeclarations/functionCall parts；
    Anthropic tools/tool_use 块/tool_result。ModelProvider 接口需增工具事件
    （StreamResult 加 toolCalls 字段或 stream 回调扩展）——接口变更影响四适配器+全部调用点，故放二期。
```

**④ 四协议 tools 差异核查结论**：见 §0.3 表 [A 级证据]。一期搜索功能因此**必须走路 A 为主**；路 B 作为 codex 用户的增强，且要先补流式 function_call 事件解析（现只解析非流式 [A]）。

**⑤ 新表 tool_runs（执行审计 + 状态机载体）**：

```sql
CREATE TABLE IF NOT EXISTS tool_runs (
  id TEXT PRIMARY KEY NOT NULL,
  conversationId TEXT NOT NULL,
  messageId TEXT,                    -- 关联注入到的消息（可空：预搜索未成消息）
  agentId TEXT,
  serviceId TEXT NOT NULL,
  kind TEXT NOT NULL,                -- 冗余存储，服务删除后仍可审计
  trigger TEXT NOT NULL,             -- explicit|model_tool_call|auto
  status TEXT NOT NULL,              -- 状态机见 C3
  queryText TEXT,
  resultText TEXT,                   -- 截断后的注入文本
  errorCategory TEXT, errorMessage TEXT,
  startedAt INTEGER NOT NULL, finishedAt INTEGER, durationMs INTEGER
);
CREATE INDEX IF NOT EXISTS index_tool_runs_conversationId ON tool_runs(conversationId);
```

### C2 二期：架构预留（只留接口位，不实现）

- **MCP**：`tool_services.kind='mcp'` + `mcp_servers` 扩展字段（transportJson、toolsCacheJson、lastSyncAt）。**Android 硬约束：无 stdio 子进程能力**，只支持 Streamable HTTP / SSE 传输；stdio 需伴生主机，明确标注不支持。工具发现结果缓存进表，调用前过权限确认（`tool_permissions`：toolKey → allow_once/always/never，存 tool_services 侧或新表，二期定）。
- **代码执行**：**明确不在 Android 本地跑任意命令**（无 Root、proot 环境、安全面过大）。设计为远程执行服务连接器：`kind='code_exec'`，连接器接口 = 提交代码/脚本 → 远端沙箱执行 → 回传 stdout/产物。标准参照 E2B/自建沙箱 HTTP API，走同一 tool_services 注册与 tool_runs 审计。
- **视觉/图片生成**：`kind='vision'|'image_gen'`。图片生成结果走消息附件（message_versions.contentType 已支持非 text [A] `MessageEntities.kt:68`）；视觉理解复用现有「ModelScope 视觉子代理」模式（HANDOFF 约束：主对话 NIM 永不进图）。
- 统一抽象：`ToolExecutor` 接口（`suspend fun execute(req: ToolRequest, onEvent: (ToolEvent) -> Unit): ToolResult`），一期只有 SearchExecutor 实现；kind→executor 注册表在 AppContainer 组装，新服务类型=新 executor，不动编排层。

### C3 工具生命周期状态机 + UI 状态卡

```
服务级（设置页）：  未配置 → [测试连接] → 连接中 ─┬→ 就绪(可用)
                                            └→ 失败(可重试，记 lastTestError)
                                        就绪 ⇄ 停用(enabled=0)

调用级（每次执行）：
  待执行 ──(危险操作/首次使用 MCP)──→ 待确认 ──用户拒绝──→ 已取消
    │                                   └─用户允许──→ 执行中
    └──────────────────────────────────────────────→ 执行中
  执行中 ──┬→ 成功（结果注入，记 tool_runs SUCCESS）
           ├→ 失败（网络/超时/解析失败，ErrorClassifier 归类，可重试）
           ├→ 已取消（用户点停止 / 生成中断协程取消，参照现有 cancel 链路 [A] 各适配器 activeCall）
           └→ 超时（timeoutMs 到点 → 失败(timeout)）
  失败 ──重试──→ 执行中（最多 N 次，防死循环；重试计数入 tool_runs）
```

UI 状态卡：
- 输入区：工具 chips（搜索图标 + 状态点：灰=关/蓝=就绪/黄=执行中/红=失败）；
- 消息流内：工具运行卡（复用 thinking 卡片化样式先例 [B] STATUS「thinking 卡片化+色条」）——图标+服务名+状态色条+耗时，可展开看 query/结果摘要，失败行内「重试」，执行中「取消」；
- 一期搜索卡即 tool_runs 一行的可视化，成功卡可点开看来源链接列表。

### C4 安全

1. **Key 加密**：复用 `SecretCipher`（Keystore AES-GCM [A]），tool_services.apiKeyEnc 同规约：不落明文/不进日志（现有铁律 [B] providers.md §5）/导出默认排除（DataManage 手工排除，照 providers 先例 [A] `DataManageScreen.kt:268` 起）/UI 掩码 `mask()`。注意：现单一 alias 全应用共享一把密钥材料，一期可接受；二期若服务增多可评估 per-service alias（Keystore 多 alias 无技术障碍，属增强非必需）。
2. **模型生成参数校验**（防模型幻觉参数打爆服务）：tool_call arguments 按服务声明的参数规则校验（必填/类型/枚举/长度上限，JSON-Schema 子集即可）；校验失败→不执行，错误回注给模型（tool 协议）或提示用户（显式指令）。**SSRF 防护**：baseUrl 强制 https（内网调试开关除外）、拒绝 localhost/私网段/链路本地地址；query 长度上限（如 500 字）；结果总量截断进 token 预算（复用 PromptEngine 预算管线，不另造）。
3. **危险操作确认**：一期搜索为只读、无副作用 → 免确认（但设置页全局开关「允许工具执行」总闸必备）。二期 MCP 写类工具/代码执行 → 状态机「待确认」态 + 每工具权限记忆（允许一次/总是/永不）+ 确认卡展示将执行的命令/URL 摘要。任何工具执行失败不得静默（沿用「防空回」铁律：显式报错可重试）。

---

## 5. 总任务书第十部分 10 问（按任务消息重建映射作答）

> 重建依据：R-CONF 任务消息 A/B/C/D 四节内嵌问题域。原文未随仓库分发（磁盘检索无果），若原文另有措辞，按此映射核对即可，答案实体不变。

| # | 问题（重建） | 结论 |
|---|---|---|
| Q1 | 应用级：Provider 体系怎么扩展成可扩展服务注册？新表 tool_services 还是 JSON 配置？ | **新表 tool_services**（§2-A1 DDL）。providers 形态先例可抄；prefs JSON 不可查询、脱离 DB 备份口径；kind 字段预留 MCP/代码执行/视觉。应用默认生成参数另设单行 app_defaults 表（或临时 prefs，成本更低但备份口径分裂，不推荐）。 |
| Q2 | 对话级：conversations 加列还是新表 conversation_settings JSON？ | **混合**：热路径散列列不动（每轮读、8 个 DAO UPDATE 免改），长尾加一列 `settingsJson TEXT NOT NULL DEFAULT '{}'`（一次迁移永久扩展，符合全仓 JSON 列惯例）。不建新表（免 JOIN、免双头管理）。 |
| Q3 | 单次请求覆盖的生命周期：下一条消息失效？ | **是，one-shot**：下次发送生效、发送后清空；「固定为会话默认」按钮提升到 L2 才持久化。工具开关同规约。 |
| Q4 | 单次请求覆盖存哪里？ | 生效期内存（ChatViewModel state，现有 _currentModelId 等即此形态）；审计借**已存在**的 message_versions.modelConfigId/paramsJson（paramsJson 列在而活路径未写，正好补）+ generation_stats。零新表。 |
| Q5 | 预设级：prompt_presets 能复用多少？ | 提示词侧 **100% 复用**（模块规范/继承链/绑定/UI 全在）。生成预设建议同表加 3 列（presetKind 默认 'prompt'/paramsJson/modelConfigId），存量零改动、UI 复用；备选新表 gen_presets 更干净但多一套 DAO+UI+备份。 |
| Q6 | 优先级链怎么设计（含能力截断）？ | 请求覆盖 > 对话 > 角色/Agent > 应用默认 > 模型配置 > 协议默认；逐键 first-non-null、map 按键合并。**⚠ 现码角色 genParams 压过会话温度，与目标链相反**（ChatScreen.kt:268-275），属行为变更需主代理决策（建议目标链 + 「角色参数优先」兼容开关）。截断五则：温度区间/max_tokens 能力上限/推理档位白名单/工具可用性过滤/未知键丢弃告警（§3-B1）。 |
| Q7 | Effective Configuration 解析函数怎么设计？ | `domain/config/ConfigResolver.kt` 纯函数（house style：纯函数+单测），输入各层可空 JSON/map，输出 `EffectiveConfig`：每键 `FieldTrace{value, source, overridden, clamped, clampNote}` + warnings。替换 ChatScreen 四处重复组装段，统一重新生成/继续生成口径。来源不落库、按需重算，避免漂移。 |
| Q8 | 配置来源可视化怎么做？ | Prompt Inspector 加「参数」页签：每行「值 + 来源徽标（对话自定义/应用默认/角色/模型配置/本次请求）+ 盖过关系 + 恢复默认按钮 + 截断标注」；面板级全部恢复默认。恢复默认=清 L2 覆盖值，解析自动回落。 |
| Q9 | 一期搜索闭环怎么做？四协议 tools 差异？二期怎么预留？ | 一期：服务表（模板+解析规则+测试连接）→ 对话级开关 → **执行主路=显式指令**（搜索→注入 PromptEngine 模块→生成，全协议可用），codex 路 B（tool_call）为辅且需先补流式 function_call 解析。核查结论 [A]：openai_compat/gemini/anthropic **完全无 tools 支持**（请求无 tools、响应忽略 tool_calls/tool_use），codex 仅协议层半成品。二期：MCP（仅 HTTP/SSE 传输，Android 无 stdio）、代码执行（**远程执行连接器，不在本地跑命令**）、视觉/生图（复用子代理与消息附件）；统一 ToolExecutor 接口 + kind 注册表。 |
| Q10 | 工具状态机/安全/迁移？ | 状态机：服务级 未配置→连接中→就绪/失败；调用级 待执行→(待确认)→执行中→成功/失败/已取消/超时，失败可重试有上限（§4-C3）。安全：SecretCipher 复用 + 参数校验 + SSRF 防护（https/禁私网/长度与结果截断）+ 危险操作待确认 + 全局总闸；失败不静默。迁移 9→10 见 §6。 |

---

## 6. D. Room 迁移：schema 9 → 10

### 6.1 变更清单（全部增量，符合「迁移必须无损」铁律）

| # | 操作 | DDL | 目的 |
|---|---|---|---|
| 1 | conversations 加列 | `ALTER TABLE conversations ADD COLUMN settingsJson TEXT NOT NULL DEFAULT '{}'` | L2 长尾（工具开关/参数覆盖/genPresetId） |
| 2 | 新表 tool_services | §2-A1 DDL | 服务注册（一期 search） |
| 3 | 新表 tool_runs | §4-C1⑤ DDL | 工具执行审计/状态载体 |
| 4 | 新表 app_defaults | §2-A1 DDL | L1 默认生成参数（若决策走 prefs 则免此项） |
| 5 | prompt_presets 加列 | `ALTER TABLE prompt_presets ADD COLUMN presetKind TEXT NOT NULL DEFAULT 'prompt'`；`ADD COLUMN paramsJson TEXT NOT NULL DEFAULT '{}'`；`ADD COLUMN modelConfigId TEXT` | 生成预设复用（若决策新表则改为 CREATE TABLE gen_presets） |

**明确不做**：不删列、不改名、不动现有 24 表结构；capabilitiesJson 的 tools/vision 能力位用现有 JSON 列表达（providers.md 已声称，零迁移）；message_versions 零变更（列已够用）。

### 6.2 迁移实现要点

- `AppDatabase.MIGRATE_9_10`（照 MIGRATE_8_9 形态 [A] `AppDatabase.kt:189-195`），**全部 `ADD COLUMN ... NOT NULL DEFAULT` 与 `CREATE TABLE IF NOT EXISTS`**——对存量库与新建库语义一致；Room 校验要求手写 SQL 与实体推导 schema 完全一致（文件头注释铁律 [A] `AppDatabase.kt:44-45`），实体同步加字段并声明 `@ColumnInfo(defaultValue=...)`（照 titleAuto/sortOrder 先例 [A] `MessageEntities.kt:19-24`）。
- `AppContainer.database` 的 addMigrations 列表追加 MIGRATE_9_10 [A] `AppContainer.kt:26-30`；version=10；`exportSchema=true` 导出 10.json。
- 索引名用 Room 规范名（index_表_列），与既有迁移一致。

### 6.3 历史数据保护方案

1. **迁移前备份**：现有 DataManage 全量导出即备份通道（schemaVersion=2 JSON）；迁移发版前引导/自动触发一次导出到 SAF（现有 CreateDocument 链路 [B] STATUS「SAF 导出」）；同时保留 `app/schemas/9.json` 作结构对照。
2. **迁移后验证**：全量单测（现 90/90 基线 [B] STATUS）+ 新增迁移测试（MigrationTestHelper 造 v9 库跑 9→10，断言行数不变、settingsJson='{}' 回填、presetKind='prompt' 回填）+ 真机抽查（老库升级后会话/消息/供应商完整、新页可开）。
3. **备份/恢复同步改**（易漏点）：DataManageScreen 导出与导入**两处**都要加——conversations 段加 settingsJson、新增 toolServices 段（**排除 apiKeyEnc**，照 providers 先例）、toolRuns 段（含 query/result 文本，属用户数据，纳入；失败可接受重导）、appDefaults 段、promptPresets 段加 3 新列。导入沿用现有单事务+同 id 覆盖+已有 Key 保留策略 [A] `DataManageScreen.kt` 导入侧。
4. **回滚预案**：v10 只增不改，旧版本 App 读 v10 库理论上可行（Room 会因版本高拒开——实际旧包打不开新库属预期），故发版即单向；数据无损由「只增量+迁移前备份」双保险覆盖。
5. **InMemoryMessageStore 同步**：MessageStore 接口若因 setSettingsJson 扩方法，Room/InMemory 双实现须同改（HANDOFF 既有约定 [B]）。

---

## 7. 风险与待决策点（交主代理）

| # | 决策点 | 建议 |
|---|---|---|
| D1 | 角色 genParams 与会话温度的优先顺序（现码角色赢，任务书对话赢） | 按任务书目标链 + 兼容开关；属行为变更，需真机回归 |
| D2 | 应用默认生成参数：app_defaults 表 vs prefs | 表（备份口径统一）；求快可 prefs 过渡 |
| D3 | 生成预设：prompt_presets 加列 vs 新表 gen_presets | 加列（复用 UI/DAO/备份） |
| D4 | 一期搜索触发：显式指令主路是否足够，codex tool_call 路 B 是否进一期 | 一期主路 A；路 B 视 codex 用户占比，且须先补流式 function_call 解析 |
| D5 | openai_compat 协议 tools 扩展（请求+响应+tool role 消息）排期 | 二期第一批（覆盖面最大）；ModelProvider 接口变更影响面大，单独批次 |
| D6 | message_versions.modelConfigId 现存模型名而非 configId（:501） | 统一约定存 configId，或加列；影响统计口径，迁移时一并定 |
| D7 | 总任务书第十部分原文 | 未随仓库分发；本报告 §5 为重建映射，请主代理核对原文 10 问是否有遗漏维度 |

## 8. 证据索引（关键 文件:行号）

- 配置散点：AppSettings.kt:50-65；ProviderEntities.kt:10-52；MessageEntities.kt:10-29,73-74；DomainEntities.kt:11-24,233-260
- 参数组装重复与角色覆盖：ChatScreen.kt:258-275（同型 :440-447, :544-551, :730-737）；ProviderRouter.kt:60-77
- 审计位：ChatScreen.kt:342,501,520；RoomMessageStore.kt:146,202；MessageEntities.kt:73-74
- 四协议 tools：OpenAiCompatProvider.kt:169-277；GeminiProvider.kt:40-103；AnthropicProvider.kt:42-115；CodexResponsesProvider.kt:120-179,280-297；ModelProvider.kt:13-53
- 预设继承：PromptEngine.kt:32-40,317-365；RoleplayPromptBuilder.kt:83-97,154-183
- 安全/DI/备份：SecretCipher.kt 全文；AppContainer.kt:22-81；DataManageScreen.kt:218-268
- 迁移基线：AppDatabase.kt:74,92-235；app/schemas/{5..9}.json；MessageDao.kt:27-51
- 文档声称（B 级，需实现核对）：docs/providers.md §2 capabilities 能力位、§3 路由优先级、§5 Key 安全；docs/schema.sql