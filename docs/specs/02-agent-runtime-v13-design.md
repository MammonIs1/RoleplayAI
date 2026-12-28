# 02 · W2 Agent Runtime 数据层设计（v13 迁移）

> v1.0 ｜ 2026-12-28 ｜ 主代理（A-3 设计先行）
> 依据：MASTER_TASKS §D-A-3（W2 Agent 闭环：分批建表+状态机+循环上限+中断恢复）；A-1 契约（RuntimeContracts）为表结构蓝本；A2 报告可移植结论（LangGraph checkpointer 思想=输入/结果快照可恢复）。
> 原则：**纯增量迁移**（新表+加列，不动既有表结构），v12 用户数据零风险；batch-2（approvals/artifacts/projects）随 W2 后期。

## 1. 批次划分

| 批次 | 内容 | 时机 |
|---|---|---|
| **batch-1（本轮）** | `agent_runs` + `run_steps` 新表；`tool_runs` 加 `runId`/`stepId` 列（关联既有工具记录，**不新建 invocations 表**——W0-10 tool_runs 已承担工具执行记录，避免双表重复） | v13 |
| batch-2 | `approvals`（审批）、`artifacts`(产物)、projects（工作区） | W2 中后期按需 |

## 2. 表结构（batch-1 DDL，与 Room 实体逐字段对应）

### agent_runs（一次 Agent 任务 = 一个 run）
```sql
CREATE TABLE agent_runs (
  id TEXT PRIMARY KEY NOT NULL,
  conversationId TEXT,          -- 可空（未来无会话任务）
  agentId TEXT,                 -- 可空（编排器直驱）
  status TEXT NOT NULL,         -- RunStatus 小写：pending|running|success|failed|cancelled|timeout
  inputJson TEXT NOT NULL,      -- 输入快照（任务描述/上下文摘要——checkpointer 恢复素材）
  resultJson TEXT,              -- 结果快照
  error TEXT,
  loopCount INTEGER NOT NULL,   -- 已循环轮数（A-3「循环上限」计数）
  maxLoops INTEGER NOT NULL,    -- 循环上限（默认 8，防失控）
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, finishedAt INTEGER
);
CREATE INDEX index_agent_runs_conversationId ON agent_runs (conversationId);
```

### run_steps（run 内步骤 = 审计与断点恢复粒度）
```sql
CREATE TABLE run_steps (
  id TEXT PRIMARY KEY NOT NULL,
  runId TEXT NOT NULL,
  kind TEXT NOT NULL,           -- model_call|tool_call|approval|custom
  status TEXT NOT NULL,         -- 同 RunStatus 小写
  inputJson TEXT NOT NULL, outputJson TEXT, error TEXT,
  startedAt INTEGER, finishedAt INTEGER, createdAt INTEGER NOT NULL
);
CREATE INDEX index_run_steps_runId ON run_steps (runId);
```

### tool_runs 加列（关联）
```sql
ALTER TABLE tool_runs ADD COLUMN runId TEXT;
ALTER TABLE tool_runs ADD COLUMN stepId TEXT;
```

## 3. 状态机（RunStateMachine）

```
PENDING ──→ RUNNING ──→ SUCCESS（终态）
   │            ├──→ FAILED（终态，含中断标记）
   │            ├──→ CANCELLED（终态）
   │            └──→ TIMEOUT（终态）
   ├──→ CANCELLED / FAILED（启动即取消/失败）
终态不可再转移（转移表校验，非法转移抛 IllegalStateException）
```

**决策 D-R1（中断恢复语义）**：台账原文「RUNNING→INTERRUPTED 启动扫描」——**不新增 INTERRUPTED 状态**：
- RunStatus 六态与 tool_runs 状态字符串逐字对齐（A-1 测试锚定），加第七态会破坏该对齐且与 W0-10 failStaleRuns 先例不一致；
- 中断 = 启动扫描把 pending/running 标记为 **failed + error=「进程中断（启动扫描标记）」**（与 tool_runs 完全同语义）；
- **恢复**（checkpointer 思想）：W2 AgentRunUseCase 启动时扫描 failed(中断) 的 run → 从最后一个未完成 run_step 的 inputJson 快照续跑（步骤级断点，非整 run 重放）。

## 4. DAO 面（AgentRunDao，runs+steps 同 DAO——steps 恒按 run 查询）

- runs：upsert / getRun / forConversation(cid, limit) / updateStatus（终态自动落 finishedAt）/ setLoopCount / failStaleRuns（启动清扫）
- steps：upsertStep / stepsOf(runId 升序) / getStep / updateStepStatus（output/error COALESCE 保留旧值）

## 5. 实施映射（本轮落地清单）

| 件 | 文件 |
|---|---|
| 实体 | `data/db/entity/AgentRunEntities.kt`（AgentRunEntity/RunStepEntity，@Index 与 DDL 索引名一致） |
| ToolRunEntity | 尾部加 `runId`/`stepId`（可空默认 null——构造点全命名参数，零破坏） |
| DAO | `data/db/dao/AgentRunDao.kt` |
| 迁移 | AppDatabase `MIGRATE_12_13` + version=13 + 实体注册 + `agentRunDao()`；AppContainer addMigrations 链 + 启动 failStaleRuns 接线 |
| 状态机 | `domain/runtime/RunStateMachine.kt` + 测试（合法/非法/终态/DB 往返） |
| schema | KSP 自动导出 13.json（构建验证） |

## 6. 测试策略

- 状态机：转移表全对（合法 6+3、非法抽验、终态封闭、toDb/fromDb 往返）——JVM 单测
- 迁移：纯增量 SQL（CREATE IF NOT EXISTS + ALTER ADD COLUMN），KSP schema 校验列名/类型一致性；真机 v12→v13 升级冒烟列设备清单（DeviceSelfTest 模式，随 W2 首轮）
- DAO：Room 编译期校验；运行时行为随 W2 AgentRunUseCase 测试覆盖

## 7. 与 W2 上层的关系（本设计不含，随 W2 实施）

AgentRunUseCase（状态机驱动+循环上限执行+中断恢复续跑）/ 工具循环（ModelEvent.ToolCallRequested → tool_runs(runId,stepId) → ToolResult 回填）/ UI（run 进度卡——P1-2 工具状态条的真实载体）/ approvals 闸门（batch-2）。