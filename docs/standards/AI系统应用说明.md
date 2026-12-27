# 《AI 商业级产品研发体系 v2.0》应用方式（Qwen4 / RoleplayAI）

本体系（`docs/standards/ai-commercial-engineering/`）是**工作规范与检查表**，不是任务范围本身。
它不覆盖 `PLAN.md` 与原任务书的产品范围；冲突时以用户直接指令与原任务书为准。

## 采用的规则

1. **工作顺序**：既有项目模式 —— 先审计（已完成，见 `docs/audit/2026-12-23-project-audit.md`），
   再按 `11_workflows/stage_gates.md` G0–G10 推进；G4 设计规格、G5 技术准备、G6 实现、G7 真机验证逐项补证据。
2. **诚实标签**：所有验证只能标 PASS / FAIL / NOT RUN / BLOCKED / INFERRED；编译成功、代码存在不算 PASS；
   没跑过的测试不写通过。
3. **每轮收尾必报**：完成项、改动文件、实际执行的测试与结果、未执行及原因、阻塞与风险、下一步。
4. **设计质量**：采用 `01_foundations/quality_bar.md` 反模式清单与 `08_quality/scoring_rubric.md` 维度自检；
   页面覆盖正常/加载/空/错误/极端数据/恢复状态；触控目标 ≥48dp 等效、对比度、读屏语义。
5. **工程可靠性**：`08_implementation/data_state_api.md`、`security_privacy.md`、`performance.md`
   （超时/重试/取消/幂等/单事务/密钥不落盘/无日志泄漏）。
6. **独立审查**：G8 由独立视角（子代理或重新以审查者角色）按需求+规格+运行证据检查，不以实现者自评替代。
7. **交付产物**：`12_templates/` 的模板落到 `docs/`：
   - `docs/design/product-brief.md`、`docs/design/page-specs.md`
   - `docs/testing/TEST_PLAN.md`、`docs/review/REVIEW_REPORT.md`、`docs/DELIVERY_REPORT.md`
8. **重复目录取舍**：`README` 说明旧 09 与 11 并存时以后者为准；本目录有 09_workflows、11_workflows 两套，
   采用 `11_workflows/stage_gates.md` 的 G0–G10。
9. **工具能力边界**：真机验证用 adb + mcp__phone；安装经 vivo 验证页拦截时如实标 BLOCKED，不绕过密码框。

## 本项目的门禁映射

| Gate | 内容 | 状态 |
|---|---|---|
| G0 项目理解 | PLAN/任务书/审计 | 通过（审计 2026-12-23） |
| G1 产品定义 | 产品简报 | 进行中（补 product-brief.md） |
| G2 产品架构 | IA/流程/状态 | 部分（PLAN 第 4–6 节 + 补信息架构） |
| G3 参考与艺术指导 | 红果静态分析（PLAN 2.3） | 有限完成（未运行观察，用户指定） |
| G4 设计规格 | 页面规格/交互/状态 | 补 `docs/design/page-specs.md` |
| G5 技术准备 | 审计/架构/测试计划 | 补 TEST_PLAN |
| G6 实现 | P1–P4 补齐与精修 | 进行中 |
| G7 真机验证 | 安装、核心任务、截图/日志 | 进行中（安装被 vivo 账号验证阻塞时标 BLOCKED） |
| G8 独立审查 | 四视角审查 | 待做 |
| G9 修复回归 | P0/P1 清零 | 待做 |
| G10 交付 | 交付报告/限制/风险 | 待做 |
