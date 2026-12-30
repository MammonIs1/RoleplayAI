# 会话交接说明（新会话接手用）

> **当前恢复入口（2026-12-31，宪章 06）**：先读 `LEAD_RULES.md`、`LEAD_STATE.md`、`PROJECT_STATE.md` 顶部和 `MASTER_TASKS.md` §3.8、§3.10、§3.11。专家交接时另读 `EXPERT_HANDOFF.md`（如已生成）。主会话负责协调，专家负责研发和验收。当前基线与候选包只以 `PROJECT_STATE.md` 最新实测及 Git 为准。
>
> **以下均为历史记录**：旧团队、旧进度、旧设备快照和 APK 不能直接沿用；保留供追溯。未取得装机确认不得自行安装。

> ## ⚡ 恢复信息（2026-12-29 07:14，N-2a 交付轮）
> **⏱ 时间戳纪律**：版本/时间标注一律取执行时 `date`/文件 mtime，严禁编造（06:53 用户发现造假已纠正，规则详见 PROJECT_STATE「时间戳纪律」）。
> **Git**：github.com/MammonIs1/RoleplayAI（main，**sha256 格式勿改**，凭据 ~/.git-credentials 仓库外）；自主推送生效中。HEAD 含：362057c（W2 搜索 + N-0 + N-1a + N-1b 原生渲染）+ a978cc8（N-1b 入档）+ **N-2a 图表行式协议层（ChartRowParser）**。
> **基线**：**478 单测全绿**（338 + N-0 ×24 + N-1a ×29 + N-1b ×23 + N-2 ×54 + N-3a ×4 + N-3c ×3 + N-3d ×3）。宪章文件三进度：**N-0 ✅ → N-1 ✅ 全清 → N-2 ✅ 全清（dd01190）→ N-3a ✅（async-image 静态渲染，无需 Coil）→ N-3c ✅（PART 12 引用组件五件呈现端）→ N-3d ✅（0e75538：async-image-group 图片组 bento 网格+只读轮播）→ **N-3 ✅ 全清**（PART 7/8/12 渲染面全交付）→ **N-4 进行中**：设计 ✅（09e627e，specs/05）+ **N-4-1a ✅（64783b6：表达式词法+AST+求值器，默认拒绝作用域）+ N-4-1b/1c ✅（774f13b，×20，548 全绿：点路径引用+块指令 {#if}/{#each} 处理器+ChildScope+渲染接线 LocalExprScope/exprScope/内联 Expr 求值）** → 剩余 4-2（MessageScope+首批控件）/4-3（其余控件+八原则验收）/4-4（契约校验+bindings scope 接线）——**N-4 完成=宪章文件三全清**。**最新 APK：roleplayai-debug-20261229-095502.apk（装机即 v13→v14 升级冒烟+表达式/块指令接线可验）**。目标=active Round 10/256（文本更新待 human turn）。
> **双实例纪律**：曾有两个天枢会话并行（另一实例 06:52 完成 N-1b 后静默）——**动手前必查 git log + 文件 mtime 确认无并发**；以先提交者为准，后来者转审查/测试。
> **团队 API 机制**：docs/API_MONITORING_PROTOCOL.md（负责人指令 v1）——核心三人互监/内部优先/全员 7 规则/接管顺位星河→…→星渊/模型优先级/DSH 能力边界实测（无跨代理 seat 切换，唯一杠杆=负责人 seatRebind；不假装自动监控）。
> **多 Agent 协作室**：room/eyhgq 成员资格因 429 限流会话重启丢失（待负责人恢复）；任务现状 tx08iv ✅/tp3tmo ✅（A3 报告 ce7d048）/ty5e0j 天衡审查中（N-1a 预读已过：39 组件白名单忠实+构建器无问题；grid-item 空白名单小风险=N-2 观察）。**任务分配新规（负责人指示）：指定成员认领，不开放自由认领（防限流）**。NIM 五代理严禁图片/手机操控；ModelScope 四代理=手机操控专职。
> **装机状态**：设备仍装 roleplayai-debug-20261228-111134.apk（不含 W2 搜索+渲染管线）；最新 APK=**roleplayai-debug-20261229-065056.apk**（/sdcard/Download/DSH-Go/）——装机可同验 W2 工具循环（T1-T11，Bing 兜底零配置）+ JSX 组件渲染目检。**教训：adb install -r 不重启进程，装后必须 force-stop**。
> **真机验证进度**（docs/specs/03 §6.5）：✅T12 单聊/就地重生成/锚定菜单/Codex 协议真实对话/模型切换；⏳待验：联网搜索开关→群聊工具循环 T1-T11→T5/T6 取消→T14/T15。**T1-T10 不再需要外部 API Key**（d0d99e8 BuiltinSearchProvider Bing 兜底恒可用，零配置搜索解锁）。
> **A-5 已裁决（D11）**：visibility 默认 seeAll=true 维持（群聊全可见语义，收紧=功能回退）；隔离能力=显式 per-agent 配置，无代码任务。
> **设备**：在线（PD2546/V2546A 自报，实为 iQOO 15 Ultra，API 37）；设备上有 4 供应商 13 模型配置、角色「123」、智能体「搜索助手」（自定义，待开联网搜索）。
> **用户约束**：省星驰 API 额度——测试用 NIM（qwen4-35b-a3b），少调用。
> **红线**：D7（REPLACE+CASCADE）/D8（mikepenz 边界）/D9（渲染双轨）/D10（画布）/D11（visibility 默认）。



> 生成时间：2026-12-27 10:40（取代 06:20 版）。新会话请通读本文件 + `docs/MASTER_TASKS.md`（唯一任务表）+ `docs/DECISIONS.md`（架构决策）后继续。
>
> **视觉工作流约束（必须遵守）**：
> - 主对话（NIM）**保持纯文本，绝不让图片进入主对话历史**（NIM 收图 503 fail-closed，一图毒化整会话）。
> - 截图分析走 ModelScope 子代理；**截图串行铁律**：同一时刻只允许一个子代理碰屏幕/截图（单屏设备 adb 并发抢屏）。
> - **视觉管线已验证（2026-12-27 11:50）**：ModelScope `Qwen/Qwen4-35B-A3B` 可读图（read_image 成功+结构化审查输出）——视觉审查工作流可用：adb screencap（免授权）→ 派 ModelScope 子代理读图 → 只回文字结论。额度受限：复用结果、合并分析、不重复消耗。基线审查已产出（docs/research/shots/baseline-main.png + 会话列表页 7 点审查，含 null 标题 bug——已修）。
> - **子代理规则（实测结论）**：只读研究/复查可靠（glm-5.3-flash/qwen4-35b-a3b 存活）；**实现类任务不可靠**（kimi 三连 TRANSPORT 死、上下文溢出两次、静默零产出一次）——实现全部主代理做。**kimi-k3.1-pro 列入黑名单**。子代理作业可能随运行时重载整体消失（unknown job），发现即重启。
> - adb `screencap`/`input` 不需要授权；OriginOS 安装需人工授权（adb install 挂起等用户点，别当失败）。真机=iQOO 15 Ultra / Android 17(API 37) / OriginOS 7 / arm64-v8a（详见 ENVIRONMENT §7）。

## 项目
RoleplayAI（`ai.roleplay`）——Android Kotlin + Jetpack Compose + Room + OkHttp。根目录 `/root/Qwen4`（**非 git 仓库**，改动以文件为准）。
proot Ubuntu 24.04 aarch64；adb 连 iQOO 15 Ultra 真机（Android 17/API 37，adb 序列号显示 emulator-5554 为 proot 映射，实为 USB 真机）。
构建：`./gradlew :app:testDebugUnitTest :app:assembleDebug`（约 40-70s）。aarch64：compileSdk=34、Debian aapt2、jvmargs 1536m。
**当前数据库 schema v12**（迁移链 1→12 全注册 AppContainer；v10 工具生态三表、v11 开场白、v12 消息锁定）。
**单测基线：123 全过**（90 旧 + FoldParser 15 + ParamResolver 6 + SearchTemplate 6 + PromptEngineLock 3 等）。

## 2026-12-26 深夜～12-27 上午 完成清单（全部构建+单测验证，APK 逐版交付）
### 总任务启动（05:30-06:20）
- **全维度调研 8/8 闭环**：docs/research/01-audit（12 差距）、02-chatgpt（22 借鉴）、03-sillytavern（Top10+缺口 G1-G7）、04-products（8 产品）、05-rendering（选型）、06-folding（主代理自研设计）、07-settings-tools（四层+DDL）、08-visual（token 缺口 8 组）、09-render-bugs（表格失败定位）。
- **架构决策**：docs/DECISIONS.md（渲染=mikepenz 0.27.0 一期/bettertext 二期；D1-D6 裁决；锚定菜单；AI 去气泡化等）。
- **总任务表**：docs/MASTER_TASKS.md（唯一任务表，含状态）。

### 代码落地（06:20-10:35，按 APK 版本）
| APK | 内容 |
|---|---|
| 0600 | T-AVATAR 头像全链路 + promptPresetId 死数据接线 |
| 0625 | **T-RENDER 一期**：mikepenz 0.27.0+GFM+17 语言高亮+链接+图片降采样；Room v10（tool_services/tool_runs/app_defaults/settingsJson/预设三列） |
| 0645 | **T-FOLDSYS F1**：FoldParser 自动折叠（代码>40 行/JSON>20 字段/表格>15 行/列表>20 项/章节>60 行）+复制本块+版本隔离 |
| 0715 | **T-CONFARCH**：ParamResolver 统一四处参数组装，修 D1 优先级 bug（会话温度压过角色） |
| 0735 | **渲染测试间**（设置入口，27 样本全场景画廊）+ 表格边界 5 测试 |
| 0750 | **P0 表格修复**（长章节吞表——子代理诊断+修复+3 回归测试）+ **对话设置右侧滑出面板**（模式/模型/档位/温度/画像/参数） |
| 0800 | **T-UNIMsg 锚定菜单**（长按就近 Popup 替代底部弹层）+ **AI 去气泡化**（全宽文档流）+ **作者注释/防 OOC** |
| 0820 | **开场白**（角色卡字段+新会话自动插入，Room v11） |
| 0825 | **消息锁定**（长按锁定→裁剪最高保留，PromptEngine 保护+3 测试，Room v12）+ T-VIS2 视觉令牌（材质/海拔/语义容器/曲线对/布局度量） |
| 0840 | **T-TOOLS 搜索一期**：工具服务管理页（CRUD+测试连接+Key 加密+https 强制）+ 聊天 🔍 注入下一条消息 |
| 0855 | S 批次：JSON 安全转义+标量回读、枚举中文化、统计跨年排序、未闭合围栏标识、**命中可视化**（Inspector 显示世界书/记忆/知识命中明细） |
| 0900 | **T-PERF 历史分页**（UI 渲染窗口 200 条/页+「加载更早」，模型上下文不受影响） |
| 0915 | **P2-16 错误态兜底**（8 VM runCatching，Chat 加载失败行+重试） |
| 0930 | **消息内搜索 F2**（搜索条+命中导航+跳转高亮 2s） |
| 0945 | 统计维度小标题+千分位+时长换算、角色编辑器语义提示、DataVM 兜底 |
| 1030 | **消息进入动画**（LazyItemScope.animateItem） |
| 1100 | **流式 100ms 节流**（长回复 O(n²)→O(n)；停止/中断保存改读缓冲快照） |
| 1115 | **自动记忆维护**：PostTurnUpdater 死代码激活（记忆提取/关系/世界状态，设置开关控制+记忆页开关卡，fire-and-forget）——批次2 余项清零 |
| 1130 | （同 1115 内容版本） |
| 1145 | **P3-5 空态统一**：EmptyState 组件替换 7 处旧样版 |
| 1200 | **智能空态引导**：无模型配置→「去配置供应商」一键直达 |
| 1215 | **备份完整性**：tool_services（Key 保留本机）+ app_defaults 纳入导出/导入 |
| 1230 | **核心路径复查修正**：regenerate/continue 成功路径补最终流式刷新；refresh 的 _loading 移出 runCatching（失败不再永久转圈） |
| 1245 | **会话导出 Markdown**（顶栏菜单，说话人+时间+内容，SAF 保存/分享） |
| 1300 | **null 标题防护**（视觉审查发现的真实 bug）+ 视觉管线验证（Qwen4-35B-A3B 可读图） |
| 1315 | **会话列表密度重设计**（首字母头像+双行+压缩内距，M3 ListItem 对齐；域模型补 updatedAt） |
| 1330 | **元信息「思考:」去重 + 跨天日期分隔线 + 检查点菜单**（视觉审查修复×2 + ST 借鉴） |
| 1345 | **用户气泡 primaryContainer 浅底**（审查点 4，onSurface 字+发丝线边） |
| 1400 | **设置页 IA 重设计**（4 分组+tonal 图标容器+副标题单行）——审查驱动修复闭环，记录见 docs/research/10-visual-audit.md |
| 1500 | **渲染测试间自动截图**（相机按钮：逐项滚动+decorView 绘制，存下载/RoleplayAI-render，免权限）+ 缩进围栏识别修复 |
| 1530 | **渲染三大根因+回复消失 P0**：①表格自研渲染器（mikepenz 0.27.0 无表格组件）②代码卡改节点文本提取（model.content=整篇文档是围栏暴露/语言错配根因）③嵌套围栏保留+折叠预览去围栏行④**REPLACE 触发 CASCADE 删分支行=回复消失根因**（DB 实证 8 孤儿），改纯 UPDATE+6 处同族路由 @Update。单测 135 |
| 1545 | **版本箭头** ‹ n/N ›（多版本 AI 消息快速切换，VM 位置追踪） |
| 2030 | **Token/s 折行根治**：列宽测量改 Compose TextMeasurer（与渲染同引擎；Paint 混用=度量差根因）+word 字符集补 / +段落封顶 240dp/非段落全宽 400dp |+2dp 保险 |
| 2100 | **图表+卡片渲染**：```chart JSON（折线/柱状/饼/环，原生 Canvas）+链接预览卡（独立 URL 行）+交付文件卡（```file）+6 测试样本；单测 140 |
| 0445(28) | **审计修复四项**（GPT-6.3-Astra 源码复核 E-01/05/06/08）：PostTurnUpdater 补本轮回复/CtxDebug 去正文/搜索超时+2MB 上限/删会话级联清 prompt_builds；其余五项（E-09 竞态/E-07 SSRF/E-04 预算/E-02 Agent scope/E-03 世界书触发）排期见 MASTER_TASKS §3.7。单测 143 |
| 0515(28) | **W0-01 分支竞态**：生成入口快照 genBranchId×4，全部落库路径显式传分支；BranchRaceTest×4（147 测） |
| 0530(28) | **W0-04 预算完整性**（prefix/suffix/fixedExtra 计入+真实 total，PromptBudgetTest×5）+ **W0-07 SSRF**（地址校验+重定向逐跳复验，SsrfGuardTest×4）+ **W0-10 tool_runs 生命周期**（记录器+两调用点+启动清扫；真机待验）——156 测 |
| 2115 | **画布 v0.1（T1）**：全屏路由+动作行/长按菜单入口+CanvasScreen 活跃版本完整渲染（T2-T6 待做，设计 docs/CANVAS_DESIGN.md） |
| 1800 | **用户三项需求**：①手动折叠任意代码块（代码卡「折叠/展开」按钮，FoldCollapseCache 跨滚动持久）+ 设置页折叠阈值步进器（5-400 行，AppSettings.foldCodeLines→FoldParser.codeMaxLines 启动接线）②就地重新生成（原消息气泡显示「正在重新生成中……」+流式，抑制独立流式气泡，重生成中隐藏动作行）③版本页码 ‹ 上一页/当前/下一页 ›（端点省略，ensureVersionPos 预缓存）。单测 135 |

## 待办（优先级见 docs/MASTER_TASKS.md）
- **P0-4**：✅ 已修复并经用户确认（CtxDebug 日志证实上下文跟随编辑；日志已按 W0-06 减敏为元数据）。
- **真机验证积压**（最新基线 0600 版）：画布 v0.1/图表卡片/表格样式设置/就地重生成/版本页码/折叠阈值/手动折叠——用户实测中，问题随报随修；W0-10 tool_runs 冒烟待真机。
- **视觉审查**：ModelScope 视觉模型验证→ADB screencap→子代理结构化审查（串行铁律）。T-VIS2 剩余：玻璃材质顶栏/输入坞（前置：内容需延伸到栏后，布局改造）。
- **延后项**：P2-22 语义重构（已提示）；流式「稳定头+不稳定尾」深度增量（现有 100ms 节流已够日常）；MCP/代码执行（二期，远程连接器）；世界书 activationConditions 高级条件 UI（引擎已支持，UI 未暴露）+增强字段（v13+：selectiveLogic/depth/probability/计时）；消息上下文排除（branch_messages.hidden，v13）；检查点（可用命名分支降级实现）；内容块专属操作（表格 CSV 等）；玻璃材质（前置：内容延伸到栏后）。
- **渲染库级边界**（09 报告 S8/S13/S14/S15）：依赖 mikepenz/intellij-markdown 行为，需 instrumented 测试或真机验证。

## 关键约束 / 坑
- **Room 禁止主线程查询**；Composable 里绝不直接调 DAO。
- **内层 Scaffold 一律 contentWindowInsets=0**（外层 RoleplayRoot 保留）。
- **MessageStore 接口新增方法须双实现**（Room+InMemory）；本轮新增：updateVersionContent/deleteBranch/setArchived/deleteConversationCascade/toggleLocked/maxPosition/branchMessagesWithContent(fromPosition)。
- **DrawScope（Canvas）非 Composable**：主题色用 ThemeController.accentColor 或提前捕获。
- **Kotlin 原始字符串里 `$` 模板**：样本字符串含 `$name` 等要写 `${'$'}`（渲染测试间踩过）。
- **REPLACE upsert 禁区（P0 教训，详见 DECISIONS D7）**：有 CASCADE 外键子表的父表，编辑已有行必须 @Update——REPLACE=先 DELETE 再 INSERT 会级联删子表行（回复消失事故根因）。
- **mikepenz 0.27.0 边界（DECISIONS D8）**：无表格组件（自研 MarkdownTable 补位）；MarkdownComponentModel.content=整篇文档，组件内须 `node.getTextInNode(content)` 取本块。
- **大括号匹配包装脚本陷阱**：函数体内字符串模板 `${...}` 会干扰朴素计数（ChatScreen refresh 被包坏过一次，已修复）——包装含模板的函数要用编译器验证。
- 用户语言：中文；回复简洁；**APK 交付必须 present 卡片**；**持续自主推进不等用户**（用户睡眠期间明确要求推进到 12:00）。

## 验证状态（如实）
- 已验证：123 单测、编译构建、逐版 APK 交付。
- 未验证：全部 UI 改动的真机表现；Codex 协议真实对话；P0-4；视觉审查（缺已验证的视觉模型）。
