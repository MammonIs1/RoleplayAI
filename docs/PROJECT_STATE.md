# PROJECT_STATE —— 项目恢复状态（每轮执行结束前必须更新）

> 总指令§9 要求：上下文压缩/中断/换轮后，先读本文件恢复，不得从头研究。
> 最后更新：2026-12-28 07:55（第 8 轮：**A1-P1-1 会话内搜索完成**（DB 级全分支+未加载自动载入+分隔线错位修复）；基线 175 测）
>
> **Git 仓库**：https://github.com/MammonIs1/RoleplayAI.git（main 分支，664 文件，HEAD=2f2dd7f 已推送验证）。
> ⚠️ **仓库为 SHA-256 对象格式**（远程初始提交即 sha256）——切勿用 sha1 重新 init，否则算法不匹配无法推送。
> 🔑 **凭据**：~/.git-credentials（600 权限，仓库外，git credential.helper=store 全局配置）——推送自动认证，**token 不在仓库/配置/提交/日志任何位置**（已核查）。
> 📤 **自主推送政策（用户常驻指令）**：每完成一个验证批次（构建+单测绿）即 commit+push，无需等待指示；红状态不推；提交信息不含敏感信息。

## 当前阶段

**第一阶段（研究）收尾整合 + 第二阶段（开发）按 W0 台账推进**。任务唯一源 = MASTER_TASKS §3.8 统一任务总账（含 A W0 / B 用户要求 / C 原生渲染 N / D Agent 平台 A / E UX U 系列）。

## 构建/测试基线

- **156 单测全绿**（05:40 复验）；构建 `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- 最新 APK：roleplayai-debug-20261228-0540.apk（主代理构建+验证；0530 版为并行方产物，已核验继承）
- Room schema v12；环境见 docs/ENVIRONMENT.md；真机 vivo（screencap/input 免授权，装机需用户确认）

## W0 台账现状（详见 MASTER_TASKS §3.8-A）

✅ 已完成并验证：W0-01（分支竞态）/02（PostTurn 输入）/04（预算）/06（日志）/07（SSRF）/09（REPLACE 审计）/11（parallel 诚实化）/14（单一状态源）
✅ 本轮新增：W0-05b（产生侧减敏）/W0-08 取消桥接（onCleared→cancel）/W0-10 专属单测×8/W0-13（UriGuard 安全门+死代码清理）
🔶 部分：W0-12（取消+池在位，缺专门取消单测）
未开始：W0-03（Agent memoryScope/ownerOnly，P1）

## 本轮完成（第 3 轮，0600-0605）

- ✅ **W0-10 专属单测 ×8**（状态机全路径/容错/runCatching/failStaleRuns 语义/并发独立）——164 测全绿
- ✅ **W0-08 残留**：ChatViewModel.onCleared → provider.cancel() 桥接（VM 清除即断在途 HTTP，止住配额空耗；四 Provider SSE 均已跟踪 activeCall，核验确认）
- ✅ **W0-05b**：prompt_builds 产生侧减敏——默认存脱敏摘要（redacted/count/roles/totalChars，Inspector 可解析），「诊断完整正文」开关在数据管理页（AppSettings.diagKeepFullPrompts，含备份导出导入）；测试更新双模式断言
- ✅ **GitHub 仓库建立**：检查（密钥扫描干净）→ init（sha256）→ 首传 664 文件 → 远程验证（HEAD 一致/工作区干净/token 零落盘）
- ✅ APK：roleplayai-debug-20261228-0600.apk（164 测绿基线）

## 本轮完成（第 4 轮，06:05-06:35）

- ✅ **孤儿消息修复工具**（用户搁置两项之一的落地）：MessageStore.findOrphanMessages（接口+Room+InMemory 三实现）+ InsertDeleteUseCase.repairOrphanMessages（时间序接回当前分支/主线回退/跳过计数）+ 数据管理页「孤儿消息修复」卡（计数显示/确认框/结果报告/软删可逆）+ OrphanRepairTest ×6——**170 测全绿**。用户装机后一键修回设备上那 8 条孤儿消息。
- ✅ 设备信息入档：iQOO 15 Ultra / Android 17(API 37) / OriginOS 7 / arm64-v8a（ENVIRONMENT §7 + HANDOFF 同步，已推送）

## 下一批任务（按优先级）

1. ~~A1-P0-4~~ ✅（0735）：Enter=换行（ImeAction.None，裁决理由记录在码）+ AppContainer.draftCache 按会话草稿（跨导航/切会话；发送即清；rememberSaveable 兜底进程死亡）+ maxLines=4 内滚（已有）
2. ~~A1-P1-1~~ ✅（0750）：会话内搜索升级——DB 级全分支搜索（MessageStore.searchMessages 三实现+LIKE 转义+Room KSP 验证）；命中未加载窗口自动逐页载入（revealSearchHit≤10 轮）+pendingJumpId 跳转；顺带修复日期分隔项导致的搜索跳转索引错位隐患；300ms 防抖
3. W0-12 取消单测补齐
4. A1-P1-2/P1-3：工具状态条 / 推理折叠收尾
5. W1 前置 A-4：ChatScreen god screen 拆分
6. W0-03（Agent memoryScope/ownerOnly，P1）

## ⚠️ 缺口登记（宪章 §11.8）

- **四份并行方报告未落盘**：agent-platform / native-render / phase2-gap / chatgpt-app——台账引用的细节设计（数据契约草案/六层管线/18 表设计）已失；台账结论（N/A/U 系列）可用。用户 GPT 会话若存请补发；否则 W1 波次主代理重建。
- A1 未观察项：流式/思考块/停止键实机行为（耗额度未做）。

## 待用户（非阻塞）

- 「消息操作不符合直觉」具体例子（两次未复；不阻塞，UX 批次按 A1 实机观察 U 系列推进）

## 关键决策指针

DECISIONS D1-D10（D7 REPLACE+CASCADE 红线 / D8 mikepenz 边界 / D9 渲染双轨 / D10 画布）；charters 01-05（总纲）；specs/phase2-architecture-v0.2 + specs/01 原生输出规范；research/phase1（A1/A2）。
