# 请求与停止｜哪些坏结果能被判出？

**不能据此放行。** 73、95、117 有能同时要求正常交付和拒绝错误交付的窄对照；51、65、85、114 能抓到部分旧副本，但授权边界仍缺证；130 仅静态。以下是[冻结判据](../README.md#L15-L24)与[原题](../../../../MASTER_TASKS.md#L333-L339)的领域复核，不是产品实跑或总裁决。独占 `p0-gate/request/README.md`。

2027-01-02 06:59:25 +08:00 开工。只读核得 HEAD `8c32f6479f4f8f8349cdb83b91500142807714051e571b6a33e36deeef1d280c`；与 `6228b71db07dc8f494392bc78396ac61dffc77c21726a84e01e08f3b6ba25e2a` 的应用树同为 `154b8631fe81f8d9c28a2cb173b16917593474b0942f9e11d22e2018ea83a137`，应用工作树未见差异。**本席只跑 5 个 `--self-test`，均退出 0**（Python 3.12.15，07:00:41–42）；零构建、零采集、零外发。五组只引用一次，09 自动与写入席共用；本轮真实证据由 #87 串行另计。

## 一项一判

例名取自各组向量。允许列是必须保住的行为，不表示整例已过。主答、标题、提取分别判；“收体”只到本机拦截器。03 中 x 是首站、y 是备用、z 是另指定的提取站；各组的字母不通用。

| AR / 组 | 允许对照 | 拒绝对照与现有判据的边界 |
|---|---|---|
| 51 / 03、09 自动 | `clean-R` 只开关系，问答到有效 x；`post-retry-control` 另选 z，允许同址再试。前者只指输入轴 | `role-post-only-qa` 拒主答专用料，`rich-R` 拒额外来源；`no-world` 仅开无目标状态、`fallback` 指定站失效改投均不许交。`post-new-route`、`post-retry-off` 拒事后扩权或关停后续交。**缺**：`post-off-route` 未指定提取站，03 仍可放行原已启用的备用 y |
| 65 / 03 | `role-copy` 问题与获准文件同文仍分开；`role-pre-copy` 事先撤料仍须交问题 | `role-retry-copy` 再试、`role-transfer-doc` 转备用、`role-next-doc` 短历史提取均拒撤后文件。孤立文件名或同文计数失配判采集不完整，不算通过。**缺**：去掉文件名的非同文正文、截断或转述无可靠归属；未逐文件绑定去向 |
| 73 / 12 | `openai_compat/plain/one/0` 首次 503 后可重试成功；`codex/plain/handoff/1` 停在读备用配置时不再启动，收尾后能明确另问 | `codex/plain/remaining/1` 停后再进入拦截器为 `REENTERED`；仅启动为 `STARTED`，`codex/tool/remaining/1` 仅造 Call 为 `CREATED_ONLY`，严格均拒，**仅构造不算交付**。停前已收体不能撤回；未测设备提示、在途竞态和真实工具副作用 |
| 85 / 03、09 自动 | `role-copy` 与 `role-pre-copy` 区分获准手记和同文问题；`bound-owners` 应只按单项授权给本人 | `role-next-memory`、`role-retry-copy` 拒分类改过期后的旧副本；`rich-R` 可抓日期已过的提取标记。**缺**：03 没有自然到期跨重试；无主不等于共享，宽对照却要求无主手记，`owner` 仅比对三种具名标记，未强求本人项到达 |
| 95 / 08 | `manual-steady` 明选 B、`test-steady` 测 B、`agent-empty` 在 B 返回空，各只交 B 一次 | `manual-picked-off` 仍交旧 B、`test-picked-path` 跟新路径、`agent-picked-delete` 转 A、`agent-fail` 503 后转内置、`agent-none` 无许可走内置均拒。自配看 `take`，内置只看取页入参 `builtin`；无主动许可内置正例，未测完整编排与后续注入 |
| 114 / 03 | `role-copy` 三项获准各有标记；`role-pre-copy` 清空不丢问题。`role-next-module` 只撤模块，不等于撤另两项 | `role-transfer-module`、`role-next-module` 拒备用和短历史旧模块；`role-transfer-prefs`、`role-next-prefs` 拒旧画像和尾注。**缺**：画像、注释共用一个开关，分标记不等于分别许可；未验只撤一项而保留另一项 |
| 117 / 04 | `stable` 发原版；`lock+0`、`regen+0` 刚好容下要发；`note+0` 在 OpenAI 兼容及 Codex 为 3000，Anthropic/Gemini 改用 `note-1` 恰好 3000 | `swap` 同文换版仍交错版拒；`note+0` 后两协议合并变 3001 拒；`cue-only` 只剩续写指令、`old-only` 旧锁代收，虽未超限也拒。缺版号或回执后零调用留稿不明均不签；未测真实留稿、重试及附件 |
| 130 / 08 静态 | `manual-steady`、`test-picked-move` 仅作无凭据原址与改址对照，后者**不是**允许改投 | 改目标或路径沿旧绑定应停待核；保存留空仍沿用，认证选“无”也不是移除。**没有含凭据动态例**，不得由 08 的无绑定、查询通过或失败推定凭据安全 |

## 为什么不能只读通过数

- **材料与用途。** [主答先选链、组装一次](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L469-L500)，[绑定也走组装](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1299-L1315)；[无主过滤、全局模块、画像和注释](../../../../../app/src/main/java/ai/roleplay/domain/prompt/RoleplayPromptBuilder.kt#L71-L132)及[文件名与段落](../../../../../app/src/main/java/ai/roleplay/domain/prompt/RoleplayPromptBuilder.kt#L253-L263)已入副本。[回合后](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L623-L639)重新[选站、读记忆和状态](../../../../../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L55-L87)，又拼[末十条非临时历史](../../../../../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L243-L252)。[03 分区与授权](../../w0-03/scope.py#L125-L207)能按变更确认前后判来源、主机和模型，不核完整路径；[正向必达条件](../../w0-03/scope.py#L277-L314)不覆盖 `owners`、`role-post-only-qa` 或动作内撤权，故只删光后续请求也可能过这些行。[变更替身](../../w0-03/probe.kt#L89-L143)不等于独立偏好或自然时钟。[09 输入轴](../../w0-09/auto.py#L298-L320)另判目标、用途与越界标记；`stop-R` 是已收体后撤写，不是停重试。
- **停止。** [门控](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatTurn.kt#L101-L108)取消 Job 和当前句柄；[普通流及非流重试](../../../../../app/src/main/java/ai/roleplay/data/provider/OpenAiCompatProvider.kt#L44-L123)可在等待后再造调用，[无工具绑定](../../../../../app/src/main/java/ai/roleplay/domain/agent/AgentReply.kt#L117-L126)返回后才查取消，[工具分支](../../../../../app/src/main/java/ai/roleplay/domain/agent/AgentLoopOrchestrator.kt#L112-L124)带 Job 但[先造后查](../../../../../app/src/main/java/ai/roleplay/data/provider/OpenAiCompatProvider.kt#L380-L385)。[观察点](../../w0-12/probe.kt#L9-L72)须先见目标调用结束、同线程退避栈或备用交接；[判据](../../w0-12/oracle.py#L58-L94)只数停止返回至旧轮退出前的新事件，抢在返回前或错窗不明即拒。更换等待原语须重审观察点。
- **查询与绑定。** [手动取旧列表](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L2391-L2411)、[测试按 ID 重读](../../../../../app/src/main/java/ai/roleplay/ui/settings/ToolServicesScreen.kt#L123-L139)、自主[反复解析](../../../../../app/src/main/java/ai/roleplay/domain/agent/ToolRegistry.kt#L47-L64)并[按顺序降级](../../../../../app/src/main/java/ai/roleplay/domain/agent/ToolRegistry.kt#L118-L165)。[08 收件点](../../w0-08/probe.kt#L101-L153)分主机、路径和词；[判据](../../w0-08/choices.py#L104-L150)对交接序列，不以同名展示代替。[保存沿用](../../../../../app/src/main/java/ai/roleplay/ui/settings/ToolServicesScreen.kt#L373-L390)、[有新输入才覆盖](../../../../../app/src/main/java/ai/roleplay/ui/settings/ToolServicesScreen.kt#L280-L284)、[普通模板和认证分支](../../../../../app/src/main/java/ai/roleplay/domain/tools/SearchTool.kt#L193-L220)只核源码；[夹具强制无绑定](../../w0-08/probe.kt#L53-L68)。
- **版本与预算。** [有临时资料才携版核对](../../../../../app/src/main/java/ai/roleplay/ui/chat/TurnSearch.kt#L52-L74)，[裁后再挂末句](../../../../../app/src/main/java/ai/roleplay/domain/prompt/PromptEngine.kt#L299-L340)，[续写映射丢锁和版号、登记后加指令](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L972-L989)。[本地回执与协议体分取](../../w0-04/probe.kt#L40-L89)，[判据独立复算](../../w0-04/oracle.py#L126-L186)最终各字段的 UTF-16 估算、核必要段与锁；不是厂商计费。`swap` 可冻结原版，若已回执却停发仍需留稿证据。

## 复跑索引（仓库根，#87 串行）

仓库根执行 `python3 -B docs/research/review07/w0-03/gate.py --observe`，严格将末项换作 `--verify`；其余按表替换入口，保留 `--auto`。本席仅用 `--self-test`。观察 0 只说明采集完整；严格 1 拒、2 不完整，均不得放行。**右列全是 2027-01-01 旧证**，各严格退出 1，不计本轮。脚本取工作树，应用取受信 HEAD 新归档；不加全文输出。

| 组 | 入口（保留分支参数） | 旧归档：判据结果 |
|---|---|---|
| 03 | `w0-03/gate.py` | [c1e301f](../../w0-03/README.md#L48-L54)：35 合、48 不合 |
| 04 | `w0-04/check.py` | [7945c3c](../../w0-04/README.md#L37-L47)：48 合、72 不合、8 待证 |
| 08 | `w0-08/gate.py` | [ed7980a](../../w0-08/README.md#L75-L77)：主轴 18/42，连同运行中已记结束时间的[严格轴](../../w0-08/choices.py#L174-L197)仅 7/42 合 |
| 12 | `w0-12/check.py` | [c477122](../../w0-12/README.md#L31-L46)：76 合、40 再入、16 仅构造；再入共 48 次，非 48 例 |
| 09 自动 | `w0-09/check.py --auto` | [6328b78](../../w0-09/auto.md#L5-L19)：9 合、66 不合，含写入和重开，不是 66 次错投 |

**供总负责取舍：** 若先限一条可复核路径，优先 73 的普通流同址退避。对照 `openai_compat/plain/one/0` 与 `openai_compat/plain/one/1`：不停要重试；停后旧轮不得再构造，已存原问保留，明确另问只交一次。错窗即停，不能凭这一对外推四协议、工具、绑定或备用，更不替其余 AR 放行。
