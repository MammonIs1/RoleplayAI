# PROJECT_STATE —— 项目恢复状态（每轮执行结束前必须更新）

> 总指令§9 要求：上下文压缩/中断/换轮后，先读本文件恢复，不得从头研究。
> 最后更新：2026-12-28 05:42（第 2 轮，**单一主代理接管**——并行主代理已由用户关闭，其成果经主代理逐项核验后继承）

## 当前阶段

**第一阶段（研究）收尾整合 + 第二阶段（开发）按 W0 台账推进**。任务唯一源 = MASTER_TASKS §3.8 统一任务总账（含 A W0 / B 用户要求 / C 原生渲染 N / D Agent 平台 A / E UX U 系列）。

## 构建/测试基线

- **156 单测全绿**（05:40 复验）；构建 `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- 最新 APK：roleplayai-debug-20261228-0540.apk（主代理构建+验证；0530 版为并行方产物，已核验继承）
- Room schema v12；环境见 docs/ENVIRONMENT.md；真机 vivo（screencap/input 免授权，装机需用户确认）

## W0 台账现状（详见 MASTER_TASKS §3.8-A）

✅ 已完成并验证：W0-01（分支竞态）/02（PostTurn 输入）/04（预算）/06（日志）/07（SSRF）/09（REPLACE 审计）/11（parallel 诚实化）/14（单一状态源）
🔶 部分：W0-05（删除侧✅/产生侧减敏=W0-05b 未做）/W0-08（超时+2MB✅，**取消桥接残留**）/W0-10（生命周期✅编译+逻辑验证，**专属单测与真机待补**）/W0-12（取消+池在位，缺专门取消单测）/W0-13（头像/知识 SAF✅，RichImage file:// 直读残留）
未开始：W0-03（Agent memoryScope/ownerOnly，P1）

## 下一批任务（按优先级）

1. **W0-10 专属单测**（状态机全路径+failStaleRuns）
2. **W0-08 残留**：协程取消→OkHttp call.cancel() 桥接
3. **W0-05b**：prompt_builds 产生侧减敏（默认摘要+sourceId，正文保存改用户可控诊断选项）
4. **孤儿消息修复工具**（主代理自主决策，宪章§17）：数据管理页「修复孤儿消息」维护动作（扫描有版本无分支行的 AGENT 消息→按 createdAt 接回主分支，确认框+可撤销）
5. **W0-13 残留**：RichImage/MarkdownText file:// 直读收口
6. 研究整合：A1/A2 审查→蓝图整合（A1 实机证据逐条核）
7. W1 前置 A-4：ChatScreen god screen 拆分（W0-01 快照模式已打基础）

## ⚠️ 缺口登记（宪章 §11.8）

- **四份并行方报告未落盘**：agent-platform / native-render / phase2-gap / chatgpt-app——台账引用的细节设计（数据契约草案/六层管线/18 表设计）已失；台账结论（N/A/U 系列）可用。用户 GPT 会话若存请补发；否则 W1 波次主代理重建。
- A1 未观察项：流式/思考块/停止键实机行为（耗额度未做）。

## 待用户（非阻塞）

- 「消息操作不符合直觉」具体例子（两次未复；不阻塞，UX 批次按 A1 实机观察 U 系列推进）

## 关键决策指针

DECISIONS D1-D10（D7 REPLACE+CASCADE 红线 / D8 mikepenz 边界 / D9 渲染双轨 / D10 画布）；charters 01-05（总纲）；specs/phase2-architecture-v0.2 + specs/01 原生输出规范；research/phase1（A1/A2）。
