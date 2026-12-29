# 04 · N-3b 绑定登记与引用登记设计（v14 提案）

> v1.0 ｜ 2026-12-29 ｜ 主代理（天枢，N-3b 设计先行）
> 依据：A3 盘点 docs/research/phase1/A3-spec-parts7-13.md §4-6（PART 10/11/12）+ N-3 呈现端已交付事实（N-3a async-image 5c8189e / N-3c 引用五件 10425bd / N-3d 图片组 0e75538）+ W2 工具体系现状（本设计 §2 文件级核查）。
> 原则：**纯增量迁移**（新表，v13 用户数据零风险，同 v13 模式）；**登记侧先行**（PART 10/11 求值侧=N-4，本设计只补登记基础设施）；**诚实降级**（ref 缺失/未授权 src → 错误态/占位，不伪造）。

## 1. 目标与范围

**N-3b 解锁的能力**（N-3 呈现端占位 → 真实来源）：
1. async-image `query`/`ref` 来源（N-3a 诚实占位 → 图片搜索/引用登记）；
2. cite/filecite `ref` 校验（N-3c 占位 → 真实引用验证：存在=可点/有效，缺失=错误态）；
3. async-image `src` 授权绑定（PART 11「已授权数据绑定」语义 + 关闭 N-3a 安全观察项：http 无 SSRF）；
4. **N-4 数据绑定路径引用的登记侧前置**（A3 §5.1：声明表全仓无基础设施——本设计补齐，N-4 求值侧直接消费）。

**明确不做**（如实边界）：
- PART 10 表达式词法/AST/求值、PART 11 路径解析器（`reference.field`/`array[0]`）= **N-4**（本设计只提供登记表+lookup API）；
- 电商卡片本体（11.3，超出 RoleplayAI 范围，A3 §5.3 建议仅契约校验）；
- 引用登记的「跨会话全局引用库」（v1 会话内/run 内登记，全局库=产品决策点后置）。

## 2. 现状资产盘点（文件级核查，2026-12-29）

| 资产 | 位置 | 与本设计的关系 |
|---|---|---|
| W2 工具循环 | `domain/agent/AgentLoopOrchestrator.kt`（工具检测→执行→回填→循环） | 登记钩子挂其结果落库处 |
| 工具结果落库点① | `tool_runs.resultJson`（ToolRunRecorder；**截断存储防膨胀**——ToolEntities.kt L56-57） | 不复用（截断丢元数据）→ 专用登记表（D-N3b-1） |
| 工具结果落库点② | `run_steps.outputJson`（orchestrator finishStep，L172-173） | 轮次序号 = turn{N} 派生源 |
| ToolRunEntity | `data/db/entity/ToolEntities.kt`（kind 注释已预留 image_gen/vision；v13 runId/stepId） | kind 词表兼容 image_search 新工具 |
| ToolRegistry 接口 | `domain/agent/ToolRegistry.kt`（definitions/execute） | image_search 同构接入 |
| SearchProvider 三层路由 | `domain/tools/`（ServiceSearchProvider→BuiltinSearchProvider 兜底；SSRF/2MB/超时/重定向复验防护） | image_search 复用同路由与防护（D-N3b-4） |
| agent_runs/run_steps | v13（AgentRunDao；步骤记录 beginStep/finishStep） | run{N}/step 关联键 |
| 绑定/引用登记 | **全仓无基础设施**（A3 grep turn0/dataBinding 零命中，本次复核一致） | 本设计补齐（§3.1/3.2） |
| src 安全现状 | JsxImage http 直载无 SSRF（N-3a 安全观察项，RichImage 同病=既有行为） | §3.4 收口 |

## 3. 设计

### 3.1 引用登记（citations 表，v14 纯增量）

```sql
CREATE TABLE IF NOT EXISTS citations (
  id TEXT PRIMARY KEY NOT NULL,          -- 引用 ID（ref/citation_id 指向此处）
  conversationId TEXT,
  runId TEXT,                            -- W2 工具循环关联（手动交付场景可 null）
  stepId TEXT,
  kind TEXT NOT NULL,                    -- file | image | doc | url | artifact
  name TEXT NOT NULL,                    -- 显示名（文件名/标题）
  uri TEXT,                              -- 可定位地址（http/file 沙箱路径/data 摘要引用）
  mimeType TEXT,
  sizeBytes INTEGER,
  metadataJson TEXT,                     -- 扩展（行数/页数/来源服务等；黑盒透传原则，A3 §5.4）
  createdAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS index_citations_conversationId ON citations (conversationId);
CREATE INDEX IF NOT EXISTS index_citations_runId ON citations (runId);
```

- **ref 命名**：`{kind短名}-{runId前8}-{stepId}`（可派生、会话内不碰撞）或工具返回自定义 id（校验会话内唯一，冲突加后缀）。
- **写侧（钩子，不开新路径）**：① W2 工具循环结果落库点（finishStep SUCCESS → 结果含资源结构 → 登记）；② 文件交付场景（```file 产出/artifact——现无独立 artifact 体系，钩子位预留，N-3b-4）；③ 图片搜索结果（N-3b-3）。
- **读侧（校验）**：`CitationRegistry.lookup(conversationId, ref): Citation?`——渲染器 cite/filecite/async-image(ref) 校验入口（N-3b-2）。
- **校验语义**（PART 12 硬约束「不得编造引用 ID」）：ref 存在 → 有效态（可点/可载）；缺失 → 诚实错误态（N-3c 占位文案升级「引用不存在：{ref}」，不伪造）。

### 3.2 绑定登记（bindings 表，PART 11 登记侧，N-4 消费）

```sql
CREATE TABLE IF NOT EXISTS bindings (
  id TEXT PRIMARY KEY NOT NULL,
  conversationId TEXT,
  runId TEXT,
  stepId TEXT,
  refName TEXT NOT NULL,                 -- turn{N}{entity}{idx}（A3 §5.1，N=工具调用轮次派生）
  toolKind TEXT NOT NULL,                -- web_search | image_search | file | ...
  payloadJson TEXT NOT NULL,             -- 结构化工具结果载荷（黑盒透传；N-4 路径解析器消费）
  createdAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS index_bindings_refName ON bindings (refName);
```

- **refName 派生**：`turn{run 内工具轮次序号}{toolKind 短名}{idx}`——序号取 run_steps 中 tool_call 步序（既有记录，零新计算源）。
- **声明表语义**（11.1「只使用已声明的数据引用」）：本表即声明表——N-4 求值侧查 `bindings.refName` 存在性；未声明 → 降级字面量（呼应「不假装成功」）。
- **写侧**：与 citations 同钩子（工具结果落库点），payload=结果结构化部分（web_search 结果集/图片搜索条目/文件资源元数据）。
- **路径解析器（N-4）**：点分+常量下标（`reference.field`/`reference.array[0]`），解析失败 → 降级字面量/占位符（A3 §5.2）——本设计不实现，仅保证表结构可支撑。

### 3.3 图片搜索工具（query → tools，N-3b-3）

- **现状**：web_search 仅文本（SearchToolRegistry/SearchProvider）；async-image query 占位中。
- **方案（推荐，D-N3b-4）**：**SearchProvider 层扩展 image_search 工具类型**——既有三层路由（API 主路径→BUILTIN 兜底）加 ImageSearchProvider 实现，复用 SSRF/2MB/超时/重定向复验全套防护；Bing 图片兜底（HTML 解析与 BuiltinSearchProvider 网页抓取同源，b_img 块/缩略图提取）。
- **工具定义**：`image_search(query: string, count?: int)` → 结果 `{url, title, thumbnailUrl?}[]` → 落库 citations(kind=image) + bindings(toolKind=image_search)。
- **备选（不推荐）**：独立图片服务表——重复 tool_services 管理体系，违背单一状态源（W0-14）。
- **诚实边界**：Bing 图片抓取属尽力而为（反爬/结构变化会失效，同 web 兜底定位）；正规替代=搜索 API image 端点（用户提供 Key 时 ServiceSearchProvider 自动升级，同 web_search 模式）。

### 3.4 src 授权绑定（PART 11 src → async-image，N-3b-2）

- **「已授权」语义**（关闭 N-3a 安全观察项）：async-image src 白名单 = ① `data:` URI（内联，无网络）② citations/bindings 登记 uri ③ http(s) **且过 SsrfGuard**（W0-07 复用：loopback/私网/link-local/云元数据拦截）。
- **校验钩子位**：JsxImage 加载入口（LaunchedEffect 前）→ 白名单检查 → 未通过 → 诚实降级（不加载，fallback 占位「src 未授权或地址不安全」）+ 日志。
- **权衡记录（D-N3b-3）**：严格白名单（仅登记 uri）会拒绝模型直出的合法图片 URL（未经工具）——v1 采**宽松白名单**（登记 或 SsrfGuard 通过的 http 均放行）；升级严格白名单=产品决策点（N-3b-4，默认宽松+SSRF 守护）。RichImage（消息内图片）同钩子顺带收口（既有 SSRF 缺口一并关闭）。

## 4. 分期与任务拆解（每期独立可验证）

| 期 | 内容 | 量 | 验收标准 |
|---|---|---|---|
| **N-3b-1** | citations+bindings 表（v14 纯增量）+ DAO + 登记钩子（工具结果落库点，fake registry 单测） | M | 迁移 KSP 验证（14.json 导出）+ 钩子单测（工具结果→登记断言）+ 全量回归绿 |
| **N-3b-2** | 渲染器 ref 校验（cite/filecite/async-image ref → lookup；缺失→错误态）+ src SsrfGuard/白名单钩子（JsxImage+RichImage 收口） | S-M | fake registry 单测（存在/缺失/未授权三态）+ 真机目检列设备清单 |
| **N-3b-3** | image_search 工具（SearchProvider 扩展 + Bing 图片兜底）+ 结果登记（citations+bindings） | M | fake provider 单测（路由/兜底/登记）+ 真机搜索验证（Bing 兜底零配置） |
| N-3b-4 | （可选）严格白名单产品决策 + artifact 交付登记钩子 | S | 决策记录入 DECISIONS |

依赖：3b-1 → 3b-2/3b-3（可并行）；3b-4 独立。**N-4 消费面**：bindings 表+lookup API 就绪后，N-4 求值侧（词法/路径解析）直接接入，无需再动数据层。

## 5. 风险与诚实边界

- v14 迁移纯增量（新表+索引），v13 既有数据零风险（同 v13 模式；KSP schema 校验锚定）。
- 登记钩子性能：工具结果小（resultJson 已截断），表写入异步（runCatching 不影响主流程，同 ToolRunRecorder 范式）。
- Bing 图片抓取=尽力而为（反爬/结构变化失效风险，兜底定位）；正规替代=API（用户 Key）。
- 引用登记 v1=会话内/run 内；跨会话全局引用库=产品决策点后置。
- 电商契约（11.3 title/displayed_price/merchant/product_page.uri）仅表结构可承载（payloadJson），校验规则=N-4。

## 6. 决策记录（本设计内裁决，入 DECISIONS 候选）

- **D-N3b-1**：引用登记=独立 citations 表，**不复用 tool_runs.resultJson**（截断防膨胀会丢元数据；专用表可索引查询/校验）。
- **D-N3b-2**：citations+bindings 同批 v14（同属登记侧基础设施，一次迁移补两缺口，避免连续迁移）。
- **D-N3b-3**：src 授权 v1=宽松白名单（登记 或 SsrfGuard http）+严格白名单留产品决策点（默认拒绝合法模型直出图的代价 > 收益，SSRF 守护已兜底安全风险）。
- **D-N3b-4**：image_search 复用 SearchProvider 三层路由（与 web_search 同构，SSRF/2MB/超时/重定向防护全套复用，不新造轮子）。