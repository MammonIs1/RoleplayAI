# 北站纸鸢｜留下的是一次预案，不是下一问的设置

领域席 · [冻结题](../brief.md#L3-L15) `5db0e55`（非文档同 `6228b71`）。仅沿普通聊天这条线静读、手推；下文的站、版号、温度和事件均为题例。**可以离线核对，不可接现版发送。** 即使正文和温度都对，送去起标题也是第二个用途。

## 人回到输入处，应能分开读出三件事

| 时点 | 可以说 | 不能推知或带入 |
|---|---|---|
| 旧校对 | [第二版](../../ripple/brief.md#L9)北站纸鸢拿过「20:30 开演」，旧答「20:30，和给我的那行相同。」南站没接这次校对。 | 当时标题、提取去向无记录；不能说从未旁发，也不能说北站核过第三版。 |
| 这一次，未发 | 北岸海报第三版 → **北站**纸鸢，拟校对；正文恰为 `20:40 开演`。本次 0.2；另可对照「沿用会话 0.7」。 | 没有入场行、标题、用途说明、附加指令、旧答、历史、草稿、搜索或附件。站别、版号、用途是核对信息，不拼进正文。无备用、标题生成或提取。 |
| 下一问 | **南站**纸鸢 · 会话 0.7；「灯光单还要再核吗？」以及其后本人所写，仍可编辑。 | 不继承北站或 0.2。撤下、演练用完都不还原旧草稿快照，不产生新答或回执。 |

手算：两站的 `(显示名, 协议模型串)` 只有 **1** 组，`(供应商 ID, 配置 ID)` 是 **2** 组；同串反查有两个解。两个读序都要读得到独立站别，不能靠颜色、排序或截短后剩下的「纸鸢」。本题温度的覆盖优先级从低到高为 **北站模型 0.5 → 会话 0.7 → 本次 0.2**；去掉最后一层得 **0.7**，不是 0.5，也不是清会话。下一问从未被改，不需要事后改回。题设协议支持温度；不外推模型实际接受值。

## 为什么不能把现版按钮换个名字

1. **已能按 ID 选，不等于只换一次。** [顶栏模型名和齿轮](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1592-L1597)都开「对话设置」。[选项](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L295-L311)带供应商名、取全部配置；[侧栏](../../../../../app/src/main/java/ai/roleplay/ui/chat/ConversationSettingsPanel.kt#L180-L246)按 ID 选，「模型参数…」只开当前配置。点选和滑完经[面板回调](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L2057-L2074)、[会话写口](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L778-L782)更新[会话行](../../../../../app/src/main/java/ai/roleplay/data/db/dao/MessageDao.kt#L30-L37)，温度甚至不改 `updatedAt`。旧弹层 `showModelPicker` [初值为假](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1489-L1490)，未见置真路径，不能作可用入口证据。[参数合并器](../../../../../app/src/main/java/ai/roleplay/domain/settings/ParamResolver.kt#L17-L49)预留 `requestOverride`，空值跳过；[普通生成实参](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L513-L540)没有传它。不能先写会话再赌一定恢复。
2. **本地接收 ≠ 对方收到。** [输入回调](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1471-L1483)按文本相等清草稿；[新消息](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L401-L415)先入库再生成。[会话快照](../../../../../app/src/main/java/ai/roleplay/domain/generation/GenerationContext.kt#L16-L35)不冻结站点配置和海报。[无手动搜索的普通路径](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L453-L481)组历史、查备用链，无部分内容且非停止的异常[可转下一站](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L655-L680)。设北停、备用南可用，[`resolveChain(北, 1)`](../../../../../app/src/main/java/ai/roleplay/data/provider/ProviderRouter.kt#L47-L76)计可用项，结果仍是 **[南]**；单查北才是空。手动搜索虽单查，仍是附入既有消息，不是单行模式。
3. **同站也能多用。** 普通新消息满足[路由许可](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatTurn.kt#L37-L39)、仍为「新对话」、未自动命名且会话配置可解析时，[标题](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L418-L461)可在主答成功前另用会话配置，取这条用户文本的前至多 200 个 UTF-16 码元并加指令，温度 0.3。[主答后](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L623-L645)记忆、关系、世界更新任一开启，[提取](../../../../../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L46-L88)优先专用配置，否则从原主配置起链，取首个可用者，不保证跟成功站；含背景与[最近至多 10 条非临时消息，0.1](../../../../../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L245-L252)。假设只改主答指向北、会话仍南、标题条件成立且专用提取选南，三者均能执行，则 **北 1 + 南 2 = 3** 个逻辑调用（不计重试）。本题拟 **1** 用途、实际 **0** 调用。此例不是旧校对的事实。
4. **统计不能补旧凭据。** [普通回复写入](../../../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L598-L621)新建版本时 `modelConfigId` 传的是协议模型串；另写的[统计](../../../../../app/src/main/java/ai/roleplay/data/db/entity/StatsEntities.kt#L15-L38)有站和配置、消息 ID，却没有本次来源版本、选行、温度来源或各旁路收件凭据。不能把同名、当前设置或同消息的旧成功行当本版回执。

## 最小可退门与反例

只留一个独立的本页预案。每次明确重选给新编号 `p`，锁住来源对象、行、版与原文，站与配置 ID、有效设置代次，温度值及来源、单一用途。改站或温度也换编号，新组合须重新核清才可留；输入另管。**核对 → 留在输入旁 → 明示演练用完**，前两步均不消费。保留、演练在变更状态时一起核验当前编号、阶段及依赖，不凭最后一次画面。失效时让人看见差异、从当前版重选或撤下，不自动改投、不默默换字。取消或撤下只按当前编号丢弃对应预案，即使它已失效也能退出。

| 离线反证操作（两种读序共用） | 应得结果；反之即推翻 |
|---|---|
| 预览中、已留后分别只查设置返回，再各试北站 开₀→停₁→开₂ | 两个只查仍原样；两个停复均作废，停时不可选，开后须重选。只比最终 `enabled` 会错放两例；逢返回一律清空又错杀两例。 |
| 同两阶段，第三版 → 第四版「开演时间请见现场通知」→ 第五版「20:40 开演」 | 第四版不猜时间；第五版同文仍非第三版。旧计划两阶段都失效，须明确重选第五版。换主题、读序、查旧答不能让它复活。 |
| 第三版 `p1` 作废，第五版留 `p2`；再撤下、原样重留第五版 `p3`。假设迟到的清除或完成信号先指 `p1`、再指 `p2` | 两次都不能动 `p3` 或草稿。比正文挡不住前者，比版本挡不住后者；`p3` 自己的演练连按两次也只移去一次。此为假事件推演，页面不造回执。 |
| 北→南→北、0.2→沿用→0.2；另把草稿删改再写成海报同文 | 旧核对不能授权新组合；草稿即便同文也不是选行。若查阅即消费、普通输入被改写或变成预案出口，判失败。 |

可借[搜索槽的对象身份](../../../../../app/src/main/java/ai/roleplay/ui/chat/TurnSearch.kt#L15-L35)、[消息版本检查](../../../../../app/src/main/java/ai/roleplay/ui/chat/TurnSearch.kt#L66-L73)与[同文旧回执用例](../../../../../app/src/test/java/ai/roleplay/ui/chat/TurnSearchTest.kt#L31-L45)，不能借其入库即清空或拼接正文。[站点保存](../../../../../app/src/main/java/ai/roleplay/ui/settings/ProvidersScreen.kt#L141-L168)用墙钟，[模型配置](../../../../../app/src/main/java/ai/roleplay/data/db/entity/ProviderEntities.kt#L40-L52)只有创建时刻，不能充当跨写口的连续代次。若不能证明变更连续性，退到**当场只读对照**，不跨设置保留有效决定；连站别或版别也不能辨明，只展示已知与未知。未来真接仍须独立核验版本、站点与参数来源、[最终适配后](../../../../../app/src/main/java/ai/roleplay/data/provider/OpenAiCompatProvider.kt#L222-L257)的唯一正文和目标，隔离历史写入、标题、提取、工具、备用与自动重试；任一不明就停，不回落普通发送。

**读法假设，不作总裁决。** 已指明海报行，先试原句边核站；先问「谁拿过什么」或同名易混，先试从站反查。相同入口、题料和操作权，交替先后，分别记辨旧新、调组合、核留、回输入再辨四段的动作与误判，不能把少翻一页算作更懂。若前者误认站，或后者把旧版当本版，就撤回相应推荐；若两者都误认或无法区分已留和已发，都不用。未测真人、浏览器、Android 或真实服务；未运行构建或测试。
