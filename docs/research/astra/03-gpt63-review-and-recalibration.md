# RoleplayAI｜修复复审与路线重新定标

2026-12-30 · Pirten GPT-6.3 Astra 独立审查；lead 负责研发。按[身份规则]，01/02 属 GPT-6.1 Sol。行号冻结于 `bc11088..20b0dd0` 末版（含 `abef805`），后续另验。

**【判断】先修分支读写与 Agent 选择，重开身份验收；暂缓持久化和大工作区。**

【事实】[既有结果] 585 绿。本次未重编；JDK 21 + JUnitCore 4.13.2 复跑已有类 100+102=202 测通过。下称「实测」为 JVM 生产函数与内存库样例，非 Room/Compose/真机。代码路径为事实，评级为判断，→ 为建议。

索引：[C]聊天 [N]组件 [Q]引用 [F]分段 [M]折叠 [R]富文 [E]表达式 [B]备份 [L]工具循环 [D]容器。

## ① 修复批复审

### AR-2｜P0 完整性不通过，主线程与主查询分态通过

- [C] 142–175、265–305 IO 预载，`mutableStateOf` 整图交换；[Q] 12–43 缓存三态、单项四结果。[N] 611–645、1076–1116、1153–1177、1215–1241 图片、链接、cite、filecite 单 ref 分态，复数 refs 仅计数。
- [C] 149–171、317–328、1256 首屏只取最新 2000，旧页先发布，补查中及失败仍报 Missing。[Q] 45–51 仅认工具文本 `[ref:x]`，实测 JSX `<cite ref="r"/>` 提取为空。CitationLookupTest:18–71 未测真实分页。
- [DAO] 25–30 预载按会话，补查只按 id，可合入外会话行；补查与刷新可互相覆盖。[C] 1188–1206、1234–1249 正常空正文会刷新，失败/取消可跳过，手动入口 1040 不像 399 有额外刷新。
- → 按可见版本的节点与文字提取，限会话、分批、按代次发布。**查成功且无行才 Missing**。AR-6 绑定按版本→run/step，不取最早同名项（[DAO] 40–42）。

### AR-18、4、3、5、13｜窄范围通过

- **AR-18 两条原路径通过，P1 预算未过。** [E] 169–224、285–300、409–446 独立计一元深度，lex 后限 1024 token，左链仍递归。ExpressionTest:294–310 用 500 个 `!`、2000 项加法命中两限；求值仅 100 项，非最长，三元仅一层。实测 63 个 `!` 过、64 拒（含终结帧），512 个 1 求和成功、513 拒。→ 另限原文、lex、AST 深度和求值量，勿按 [02] 放宽至 2048。
- **AR-4 软截止通过，硬取消未过（P1）。** [N] 679–689、1421–1483 和 [R] 250–259 透传 CE。逐跳复验、≤3 跳、跳转即断、use/finally、12 MiB、单调 30s 与 EOF 后复核成立。剩余超时每跳只设一次，不能打断 DNS/阻塞读；file 先量后整读，data/file 仅入口查取消。→ 可取消句柄、解析与连接一致、像素/并发预算。
- **AR-3 时间边界通过（P2）。** [D] 27、103–109，AgentRunDao:44–53 用 updatedAt，ToolDao:44–48 用 createdAt 严格早于容器初始化，仅 pending/running。LaunchCleanupBoundaryTest:19–52、ToolRunRecorderTest:169–181 均为 Fake，覆盖前/等/后。回拨、同毫秒旧记录、失败吞没仍在。→ 进程归属或就绪门。
- **AR-5 预览语义通过。** [L] 162、179、235–245 默认减敏，诊断截 2000 字；工具参数和正文仍入库并导出。AgentRunUseCase:86–96 仅中断定位，非恢复。
- **AR-13 当轮提示通过，P1 重开辨识未过。** [L] 140–152 和 [C] 1168–1178、1207–1237、1664 区分 TIMEOUT，但部分正文仍作普通生成，无 runId/partial，统计无错误；空结果不走该统计。→ 版本绑定终态，空结果也留运行卡。

### AR-9/10｜五表路径存在，不能合并判通过

- **AR-9 P1 往返不通过。** [B] 237、481–527、533–546、865–915 格式 v3 五表映射齐，导入同事务，旧版缺数组按空。[实体] 19–21、43–45 两表 runId/stepId 可空，485、495 裸 put(null) 实测键消失，869、879 却 getString 必取，合法空关联可令整单失败（正常 register 非空）。→ 显式 NULL、可空读兼容缺键。
- [B] 141–150 导出无共同快照；182–190、1125–1134 预览缺五表，926–929 是导入后汇总。→ 一致性读，确认同一份内容和关联，旧 running 不作活任务。
- **AR-10 正常归属删除通过。** RoomMessageStore:117–136 单事务先删步骤再删 run；AgentRunDao:86–97、ToolDao:58–62、[DAO] 49–59 覆盖五表。孤立步骤、空 cid、后到写除外；MessageDao:121–134 整批 IN 须验长会话。

### N-5A｜对照[身份规格] 110–115、127–132，整体不通过

1. **块 P1。** [F] 74–87、167–192、221–227、274–284 闭合独立行后追加通常稳定，但仍依赖全段 idx。实测首属性带引号时换第二属性名 seed 不变，补 `</card>` 却变；标题下含 form 的正文 60→61 行，`TEXT/JSX/TEXT→SECTION`，交互块消失。→ 优先保留结构节点，用版本内锚点和路径。
2. **控件 P1 回归。** [C] 133–135、301 已分版本，但 seed 带 position。`5bc690a` 删除 id 优先；[N] 281–290、920–937 写 tag@start，MessageScope:21–30 与 [E] 357–361 精确读。按生产键模拟写入，实测收集 `{temp=typed}`，求值 temp 却报未声明；MessageScopeTest:36–48 直接写裸 temp 漏检。→ 局部唯一别名指向状态键，重复报错禁用。
3. **each P1。** [N] 122–137、174–182、225、848–863 单层索引有效，内层覆盖外层，无 key 未只读；仅 roots 处理指令，form 内未展开。→ AR-11b 连同累计预算、实例路径做，暂禁动态提交。
4. **折叠 P2、门控 P1。** [F] 109–122、238–282 围栏键带行数，表/列表/章节/图/文件无 seed；FoldParserJsxTest:216–227 反而断言变键。[M] 81–104、145–155 外卡回退旧键，[R] 151–158、209 内卡共享代码 hash。实测错闭 `<form><input/></card>` complete=true，void `<divider>` 后接 input 反而 false。[C] 1588–1625 普通流无 scope/提交器，重生成却借旧版本二者。→ 按树问题及独立生成身份门控。

### 表单｜[交互规格] §7 本地动作通过，提交流程 P1 不通过

[N] 848–891→[C] 178–183、1340–1348：无 handler 或 form 外禁用；提交只回填保存，发送在 1685–1690，**未见自动发送或执行模型 onClick**。但未查 complete/scope，`submit={false}`、`disabled={true}` 不阻止启用（JsxTableGrid:80–82）；空表也覆盖草稿。

[N] 245–278、1047–1066 静态遍历，不隔离嵌套表单、不验 required。实测同 id 仅余后值，slider 上限 10、初值 12 仍收 12。FormSubmitTest:26–81 不写交互值，57 的静态 options 在 [N] 984–997 仅占位却能收值。→ 显示与提交共用已验证字段，排除敏感输入，明确“填入草稿”，可追加/撤销。

## ② 对 [02] 八维指导逐项定标【判断与建议】

1. **定位确认**：[宪章]通用平台保留 RP 深度。CHAT 中性，CUSTOM 空值兼容历史。
2. **架构修正**：先统一读写上下文与 Agent 选择，再提取引用仓库、图片服务、表单模型，不先拆模块。
3. **核心确认**：手动发送；工具声明与执行同取用户所选∩本地可用∩协议支持。
4. **体验修正**：扩 RenderTestScreen:114–120、223 现有画廊，注入真实引用/交互环境，先验失败、禁用、撤销。
5. **工程补强**：四层间补配置到请求、显示到提交的接线测试。[F] 95–112 逐行重扫，[L] 145–162 限轮不限调用数；须限扫描、树深、嵌套乘积、数值属性及总调用量。
6. **任务修正**：N-5A 重开，B 先限容量但不静默丢草稿；C 等身份和设备验收。AR-6 不阻塞本地表单。
7. **推翻串行门**：入口实现不等控件装机；它正是工具设备验收的前置。
8. **风险补充**：审计≠重放；加验配置生效、全程归属、所见即所交。

## ③ 三方交叉校准【判断】

对照 [lead] 35–63 与 [02] 13–24：

|项|裁决与理由|
|---|---|
|J1|lead 重设备债、Sol 不等待均对；都漏 T1 配置入口。|
|J2|同意先做回路；Sol 对 VM 持有正确，回填不等于提交正确。|
|J3|采 Sol 按行为拆分，读写同源优先，见④。|
|J4|双方定位正确，反对入口排 P2。|
|J5|同意精简；[台账] 213–214 仍写表单已做/待做。|
|J6|采 Sol，截图不能证明零发送，纯测不能代替点击。|
|J7|lead 记约束、Sol 逐依赖验证均对，无需先升级。|
|J8|同意身份先行，采 Sol 对尾追加的限定，见①。|
|J9|同意保留旧史、标明失效；旧署名非本轮背书。|
|J10|采 Sol，不只等设备；重扫、展开先离线测。|

AR-14：lead 纠正、Sol 撤回成立（[C] 411、798、907）；但重生成/继续仍可取首角色参数（770–783、883–897）。AR-19 同意降格，TableLayoutEngine:64、87 对现有列设正下限。

## ④ 主动发现【事实→判断】

- **P0 W0-01 读写不是同一分支。** [C] 395–410、534、758–806、1066、1123、1211–1216 快照写 A，但 [历史] 29–35 再读活跃分支；1463、1912 允许切换。内存实测 capture A→切 B→读历史→按快照追加模拟回答，`read=B-only, A=[A-only, reply-to-B-only]`。BranchRaceTest:29–71 只验写。群聊下一发言也会重读；继续生成 873–876 已显式取分支，是反例。→ 传固定分支，重生成目标不在分支则拒绝；每轮记录实际使用版本。
- **P0 W2 空库入口断开。** [创建] 65–76、204–254 新建只继承 old?.characterId，即 null，无角色选择；另一写口是 [B] 778–792 导入。[C] 1052–1064、1146–1159 只匹配角色，未中合成默认空工具 Agent（DomainEntities:244）。故全新用户开搜索不能依[设备清单] 12、18 进入循环；不排除历史已绑定库。命中时又传整套搜索/抓取/图片工具（[D] 59–81、ToolRegistry:86–110）。
- **P1 两条搜索体验不等价。** [C] 398–400、428–431、1667–1683、2190–2225 手动注入要求服务，群聊提前返回，可能留下“下一条”内容。[C] 2179、2213–2232 与 ToolServicesScreen:124–148 在 UI 协程同步记账且 cid=null；[D] 29–36 未开放主线程，ToolRunRecorder:22–59 吞 DAO 失败，运行中也写 finishedAt。Agent 循环实际记 run_steps，不能拿五表存在证明 tool_runs 已写。→ IO 内记录、区分会话与全局测试，明确只认哪份审计。
- **P2 折叠设置冷启失效。** [D] 100 先读、113 后声明委托；`javap -c` 构造偏移 311 调 getter、426 才赋 delegate，异常被吞。→ 调整顺序并验非默认阈值重启。

## ⑤ 下一步优先级【建议】

1. P0 数据归属：分支读写同源、AR-2 限域与失败分态；同期小修备份空值、表单门控和草稿保护。
2. P0 产品验证：空库普通会话选 Agent→显示能力→假工具返回→引用可点→重开仍辨终态；关闭工具时断言零调用。同步 P1 修身份、N-5B 清理、预算、记账和备份一致性。
3. P2 复用 CanvasScreen:41–56、94，从“当前分支或最新”改成固定版本及来源，再做轻成果保存/导出。暂缓大工作区、全面持久化、更多控件与连接器。

## ⑥ 待验证

真实 Room：v13→14、旧备份/空关联/回滚、跨会话与 2001 项、并发刷新和在途删除。HTTP：慢读、取消、释放及多图峰值。设备独立线：核实候选版本冷启，空库与历史库分验；表单点击零请求、重生成/切版/IME、分支切换、预算耗尽重开、四协议抽样。T11 区分内置兜底和手动服务，T15 验往返归属而非不报错。以上未用 JVM 代签。

[身份规则]: </root/Qwen4/docs/MODEL_IDENTITY.md#L15-L27>
[既有结果]: </root/Qwen4/app/build/reports/tests/testDebugUnitTest/index.html#L22-L36>
[02]: </root/Qwen4/docs/research/astra/02-cross-calibration-and-guidance.md#L67-L135>
[lead]: </root/Qwen4/docs/LEAD_UNDERSTANDING.md#L35-L63>
[宪章]: </root/Qwen4/docs/charters/01-项目总任务与研发蓝图.md#L36-L64>
[台账]: </root/Qwen4/docs/MASTER_TASKS.md#L283-L318>
[设备清单]: </root/Qwen4/docs/specs/03-w2-device-verification-checklist.md#L12-L52>
[交互规格]: </root/Qwen4/docs/specs/05-n4-expression-interaction-design.md#L135-L153>
[身份规格]: </root/Qwen4/docs/specs/06-n5a-component-identity-design.md#L110-L132>
[C]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L133-L183>
[N]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/NativeComponents.kt#L245-L290>
[F]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/FoldParser.kt#L219-L285>
[M]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/FoldableMarkdown.kt#L71-L155>
[R]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/RichMarkdown.kt#L151-L158>
[Q]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/CitationLookup.kt#L12-L51>
[B]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/data/DataManageScreen.kt#L481-L527>
[创建]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/agents/AgentsScreen.kt#L65-L85>
[历史]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/context/ContextBuilder.kt#L29-L45>
[D]: </root/Qwen4/app/src/main/java/ai/roleplay/di/AppContainer.kt#L98-L115>
[E]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/rendering/Expression.kt#L216-L224>
[L]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/agent/AgentLoopOrchestrator.kt#L140-L196>
[DAO]: </root/Qwen4/app/src/main/java/ai/roleplay/data/db/dao/RegistryDao.kt#L25-L42>
[实体]: </root/Qwen4/app/src/main/java/ai/roleplay/data/db/entity/RegistryEntities.kt#L16-L52>
