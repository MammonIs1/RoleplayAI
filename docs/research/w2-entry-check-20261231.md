# w2-entry-check 只读审查报告（2026-12-31）

> 存档：主会话（lead），2026-12-31 00:55（+0800）。
> 审查者：w2-entry-check（custom-nvidia-nim / qwen/qwen4-35b-a3b，只读任务——应专家 #1 astra-expert-1 指令创建；严格只读约束；任务原话与范围见 docs/LEAD_STATE.md §5 事件日志）。
> 审查自报基线：23ca612（审查期间并行轮已把 AR-20/21 在途改动提交；AR-31 在途文件同期在改，行号以审查时点为准，后续专家应自行复核）。
> 状态：报告完整（审查者提交后正常结束，无失败）。**处置权在专家**——前任 #1 未及处置即失败（INVALID_REQUEST/400），按其 00:54 指令「结果转交我或下一任核验」移交专家 #2。
> 以下为报告原文（主会话未概括、未删减）：

---

【w2-entry-check 审查回报】审查基线=23ca612（审查期间并行轮已把 AR-20/21 在途改动提交；ChatScreen.kt 为已提交态，未评论其去留）。全程只读，未改文件/未构建。

**结论**：绑定→工具触发→状态行→停止→终态→引用登记主链路已逐行核验为接通；但「引用卡可见」最后一跳存在断链，停止终态有三处不对称残留。

**已核验事实**（文件:行号）：
- 绑定：面板选择器 ConversationSettingsPanel.kt:137-174 → setAgentBinding ChatScreen.kt:221-226 → settingsJson 合并写 RoomMessageStore.kt:113-126；refresh 载入 ChatScreen.kt:333。
- 分发：autoGenerate 实时读库 ChatScreen.kt:452-457，CHAT+命中→runSingleAgentRound:1353；绑定已删→静默回落普通生成（454-457，诚实）。
- 契约：declaredFrom:1407 → ContractToolRegistry.kt:23-31 过滤+拒绝；编排器仅暴露声明集 AgentLoopOrchestrator.kt:116；四 provider supportsTools=true（OpenAiCompatProvider.kt:35,220-223 等）。
- 状态行：onToolEvent→_toolStatus:1423 → 「正在发言」行显示 1883-1892（runningAgents/speaking 于 1369/1372 置位）。✓
- 停止：job+provider 双取消 693-696；RUNNING→CANCELLED 合法（RunStateMachine.kt:19），DAO 阻塞写（AgentRunDao.kt:39）终态可落库；finally 清态 1495-1502。✓
- 引用登记：工具结果内嵌 [ref:id]（ToolRegistry.kt:141-144）+resourcesJson → 登记（AgentLoopOrchestrator.kt:183-194 → CitationRegistry.kt:44-103）；id 派生同源（ToolRegistry.kt:142 vs CitationRegistry.kt:33-36）；轮末刷缓存 1490。✓

**断链/竞态**：
1. **P1 引用卡最后一跳断**：bracket 形态 `[ref:…]` 无任何渲染路径成卡——引用卡只由 JSX `<cite>/<filecite>/<async-image ref>` 触发（NativeComponents.kt:397-399,1199-1224）；CitationRefs.extract 双形态（CitationLookup.kt:54-61）仅被 VM 补拉消费（ChatScreen.kt:185-199），渲染器不消费。且代码内建提示词无 ref 输出指令（domain/prompt 检索无；agent prompt 为用户层，无法核验）。specs/07 §3.4 第 3 条「引用卡可见」完全押在模型自发输出 JSX 上；模型若回显工具结果里的 bracket 形态则只是纯文本。fake 往返测试只证登记+lookup，不证可见卡（测数当验收陷阱）。
2. **P2 停止错误行残留**：非编排器分支（无工具/协议不支持）IOException("Canceled") 经 1444 rethrow → 1493 显示「生成错误：Canceled」；群聊同异常静默 break（1285）、普通路径抑制（686-687）——三路径不对称，违清单 T6「无残留」。
3. **P2 停止零 partial**：单 Agent 轮非流式、未传 onDelta（1420-1424）、无 flushPartial（普通路径 534-539 有）——停止丢全部内容含已取工具结果（仅 run_steps 审计）；T5「按既有 partial 逻辑处理」在此路径不成立。
4. **P2 顶栏标识未接线**：specs/07 §3.2「顶栏/输入区显示 Agent 标识」——agentBinding 仅面板消费（2167），顶栏 1702-1714/输入区 1922-1948 无标识；台账 27b 标 ✅ 但「诚实可见」半边缺失。
5. **P2 搜索注入不消费**：_searchContext 普通轮注入+清（486-489），单 Agent 轮忽略且不清（1391）——chip 谎报「将注入下一条」，泄漏至后续普通轮。
6. **P2 竞态窗口（既有范式，群聊轮同型 1136）**：preflight IO（1360-1367，先于 job 赋值 1368）期间按停止=no-op；同窗口双击发送可双双过 _runningAgents 闸（1358 查早于 1369 置）；setAgentBinding 异步写（221-226）与 autoGenerate 实时读（452）无顺序保证。均需毫秒级时序。

**最小验证建议（纯 JVM）**：把 autoGenerate 448-458 的分发判定提取为纯函数 routeGeneration(mode, isGroup, boundId, agentExists)，测四分支（绑定命中/已删回落/GROUP 忽略绑定/CHAT 未绑定）——该判定现埋于 VM 巨文件、零测试覆盖； companion 断言：样例工具结果体→CitationRefs.extract→每个 id 须映射到渲染路径（此测试今日即红，钉死断链 1）。

**无法确认**：模型是否自发输出 `<cite ref>`/`[ref:]`（需真机）；prompt 预设用户数据层内容。
