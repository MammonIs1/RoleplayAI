# 屏上是「八点」，为什么长按拿到「七点开场」？

R07-13 · [主报告](40-direction.md) · [离线复验程序](58-turn-probes.py) · [设计对照](59-reading.md)。研究基线 `4439255`，应用同 `6228b71`。W 指生产接线，J 为下面的局部实调。**没有操作用户设备、账号、网络服务、真实工具、业务库或系统剪贴板。**

**这次否决两个看起来很小的修法。** 重写期间只藏掉按钮，没有改变长按操作的对象；跳末尾只修正列表序号，仍可能落在末条长答的开头。更大的方向问题是：**页面拿一个“当前”同时回答了“我在读什么、模型当时用了什么、下一个动作改什么”**。三者可以都指向不同内容。把某个气泡做得更精致并不能解决它。

## 1　把一问走到错误页和统计页

两份答复开头四十字相同，分别以“旧答：七点开场。”和“另答：八点开场。”作结。起初讨论选用后者。用户请排期助手核通知，不发通知。

**先排除一个想当然的演示。** [普通生成](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L478-L486)有流式正文；[绑定助手](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1260-L1324)这条路有工具进度和最终消息，**不是同时在同一气泡逐字流出思考、工具和回答**。后者的进度位于[列表末项](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1762-L1781)，结束时发言者和工具状态都清空。普通流的思考块又有[自己的展开条件](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L2306-L2332)，`remember(startExpanded)` 随条件变化重建，不等于保留读者选择。把三者连成一次连续表演会高估现版。下文分开验证。

### J：先等到真循环进入替身搜索，再换版

| 在搜索等候处做什么 | 两次模型请求的历史里分别有哪段 | 工具步骤 / 整次运行 | 结束重读的讨论与统计 |
|---|---|---|---|
| 不换 | 另答、另答 | 失败 / 成功 | 另答＋问题＋“晚八点”，无总错误；统计一行，取数为 3 |
| 切回旧答 | 另答、另答 | 失败 / 成功 | **旧答**＋问题＋“晚八点”，无总错误；也是一行 3 |
| 切回旧答，后一次合成响应改成 400 | 另答、另答 | 失败 / 失败 | 旧答＋问题，错误可重试；一行，取数为 0 |

三次进入等候时均有“排期”和“工具调用 ×1：web_search”，流式正文状态为 null；第二次模型请求含“搜索失败”。搜索失败是两条替身路径故意均不给有效结果，非线上故障。两次请求指本地拦截器看到的合成模型请求，不含模拟搜索。切版时没有额外发起一问，第二次请求是原任务继续。它沿用开头读到的版本本来合理；**错在不能从眼前讨论看出回答针对的是另一版。** [版本窗](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L2025-L2026)截前 40 个代码单元且最多两行，时间、来源或当前标记可不同，但区分两段内容的字在此次截取之外。选非当前项会[切换所用版](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1107-L1112)，不是展开只读全文。本组直接调用切换方法，未点设备弹窗。补 [AR-141 的时序边界](43-back.md)，不反对进行中的任务固定已有输入。

**W：去哪找原因。** 加载失败行重读，生成失败行按条件重试，两者都可[占用输入上方](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1801-L1810)，[同一类错误控件](../../../app/src/main/java/ai/roleplay/ui/components/CopyButton.kt#L58-L84)都写“重试”。[后者重取当前配置和历史](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L804-L805)，不是补一次原查询。见[已验的换站重试](17-attempts.md)，本次未再按。若模型仍正常回答，第一、二组无该错误提示；点开工具失败的详情不应先要求用户察觉“晚八点”可疑。

**W/J：统计会帮人看穿吗？** [设置首页](../../../app/src/main/java/ai/roleplay/ui/settings/SettingsHome.kt#L65-L74)和[供应商列表](../../../app/src/main/java/ai/roleplay/ui/settings/ProvidersScreen.kt#L475-L483)都到[同一个统计路由](../../../app/src/main/java/ai/roleplay/ui/RoleplayRoot.kt#L202-L229)，没带特定回答或服务。页面读全量，[筛选、六页签和聚合](../../../app/src/main/java/ai/roleplay/ui/stats/StatsScreen.kt#L207-L297)没有这一次查询的去向。按[助手统计](../../../app/src/main/java/ai/roleplay/ui/chat/AgentReplyUi.kt#L28-L52)和[总览](../../../app/src/main/java/ai/roleplay/ui/stats/StatsScreen.kt#L306-L331)，第一组和第二组分别单看都能计作一次成功。**这记的是写出了回答，不是两次模型请求各自成功，更不是通知核对成功。** 3 是没有用量回报时拿到的末段输出估算，不是两次的实际总耗用。失败例的 0 不是实报免费。AR-83/98 的关联，非新增事故。总览“失败率（不含停止）”与错误页“占全部生成”分母有意不同，不把两个百分比有别单独报错。

### J：两个问题在“每日 Token”这张图里完全一样（AR-146）

直接调用本版 [tokensOf 和 dailyTokens](../../../app/src/main/java/ai/roleplay/ui/stats/StatsScreen.kt#L153-L188)，另摘[折线高度上限、横步与标签关系](../../../app/src/main/java/ai/roleplay/ui/stats/StatsScreen.kt#L421-L465)。使用合成日历，不联网，不测 Canvas 观感。

- 两天全是失败且数值为空；另两天都有明确总数 0。两案聚合都得 `[0,0]`。防除零把上限抬至 1，再把它用作**峰值标签**，总数 0，峰值却成 **1 tok**。正对照 `[3,17]` 总 20、峰 17。量程下限不是观测值。未知和确为零也应分开。
- 同为一月一日至三十一日，只把峰从二日改到三十日，其余两点不动。三点值 `3、17、5`，画幅宽 280，两例横位都为 `0、140、280`，首尾文字也相同。按日历线性位置，中点原应各约 9.33 与 270.67。**按记录日次序等距可以成立，但要给能辨别日期的标签，不能让稀疏样本看似连续逐日。** 跨年同月同日有两组，排序正确、标签相同。没有证据的中间日不能擅自补零。
- 设计取舍：核本轮先看“回答已写 · 查询失败 · 两次模型请求 · 仅末段估算 3”，有依据才这样写。再看趋势用日历刻度，未知段断开，确为零的点落基线；清楚写总数覆盖了几笔。稀疏两天就直接排日期和值，附按日可读的文字。不要在聊天里缩放整页统计图，也不从两笔聚合反推谁用了哪条材料。旧库分不出的就写“未分记”。

## 2　另一轮：重写到一半，菜单带的是哪一版？（AR-145）

**W**：[重写流](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L857-L908)就地替换。[气泡](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1726-L1760)收到 `shown`，复制了旧对象但换成流式正文、推理和未完成标志。常驻操作、版本箭头、旧来源和表单提交器都停止。可是[外层长按入口](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L2166-L2173)仍传回调用方，`menuFor = msg` 取的是**原来的对象**。[复制和编辑](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1951-L1965)用菜单对象；[非用户保存](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1982-L2002)按消息 ID 交新文字，不像“保存并重发”那样验生成中。这不是已修的 AR-29 旧表单作用域。正文还有选择容器，实际哪部分手势被它消耗要另测。

**J**：让合成返回真的先流出“八点”，等 `streamingContent` 发出这两个字。固定这个时刻，照生产赋值和两项回调分别取值。`shown` 是未完成的“八点”，仍带旧版 ID；菜单对象是完成的“七点开场”。模拟复制接收端和编辑初值都收到后者。前后非重写态两对象各自相同。没有把按住一次当作已能触发两个动作，更没用系统剪贴板。

| 从该初值加一个问号，谁先完成 | 原版后第一版 | 最后选用的版本 |
|---|---|---|
| 先保存，再放开流 | 七点开场？ | 八点入场，八点半开场 |
| 先放开流，再保存 | 八点入场，八点半开场 | 七点开场？ |

每次三版都在，一次请求，不含“七点开场”。[保存](../../../app/src/main/java/ai/roleplay/domain/usecase/EditMessageUseCase.kt#L23-L37)与[重写落版](../../../app/src/main/java/ai/roleplay/domain/usecase/RegenerateUseCase.kt#L65-L90)在写时各取当下选用的版作父，因此数据库里相邻，不代表后者实际看过前者。不同于 AR-63 的换分支，这里同一分支。实测的是两种**指定的提交顺序**，未证同一设备弹窗能到两种交错，不能说内容被删了或发生了外泄。

**设计决定**：重写时保留旧答可读，另列正在起草的候选，原位只露一行出处和状态，不把一整条新流的操作挂到旧答上。想复制旧答，就从明确署名的“已存原答”取；想摘未完成的字，先停在可固定的副本，不能溯作最终回复。常驻、长按、键盘、读屏都对同一对象做同一资格检查。重写完成默认不夺走阅读与编辑位置；冲突时保留双方，明确选谁继续。审计页可记先后，不能用父版冒充生成依据。

## 3　跳到了最后一条，没跳到最后一行（补 AR-45）

**W**：[滚动判断](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1566-L1581)与[回到底部](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1789-L1800)都用 `itemCount - 1`；计数遗漏[分日项](../../../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1645-L1656)等。在这次最简样本里，只有一处分日，没有加载或更早页。三条历史加发言状态，或四条历史；实际最后索引 4，请求却是 3。即使改成 4，[同版 Foundation 1.7.3](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-android/1.7.3/foundation-android-1.7.3-sources.jar) `LazyListState.kt:296–310` 默认偏移 0，指的是项首，不是项尾。

**J**：直接调用该版 `measureLazyList`，密度 1，纵向，净高 240，前后内边距各 8、间距 12。假定分日、前问、前答高 32、80、110，本问短 48 或长 320。下一项是工具进度 52 或完成后的长答 720。下表为**最后一项与净窗相交的高度**，“到底”还要求末沿完整进入且 `canScrollForward=false`。不是屏幕真实字数。第三列对照只改索引；第四列已知高度，给末项加 `max(0,末项高−240)` 的偏移。

| 本问 → 末项 | 现计数 | 改索引 | 已知末沿 |
|---|---:|---:|---:|
| 48 → 52 | 52，到底 | 52，到底 | 52，到底 |
| 320 → 52 | 0 | 52，到底 | 52，到底 |
| 48 → 720 | 180 | 240，未到底 | 240，到底 |
| 320 → 720 | 0 | 240，未到底 | 240，到底 |

还有一个相反的风险：正在看长答，偏移从 480 回到 400，首项索引仍为 4，列表已能继续往下。把这两个测量结果按“原来跟随、正在回读”给现版条件，跟随仍为真；索引退一才为假。故处理下一段增长时，**仅看索引不能知道读者想停**。这是测量结果加条件对照，未模拟手势调度、异常时实际跳转，未证明一定拉回。

**先分清两个目的**。主动去末尾：用真实布局的末项和末沿，字体、工具、图片或输入高度变化后复核，仅在仍愿跟随时继续。查变化：回最早未读的关键变更和它所修饰的原句，不要求看到最后一行。人回读、展开思路、选择或主动查旧版时，暂停跟随；不要把列表暂时填不满当成授权跟随。不要通过每次字符到达都重测全部历史实现。新行为用[下一组试件](59-reading.md)与实机另验。

## 4　复跑说明

在具备[原构建环境](../../ENVIRONMENT.md)、依赖缓存和已核归档的仓库根执行。脚本按固定摘要检查三份夹具和两份源文件，只在临时目录新建测试；事前审阅 [18:23–185](18-attempt-probes.md#L23-L185)、[24:35–64](24-reviewer-probes.md#L35-L64) 两段 Python 模板。还复用 [24 的合成请求](24-reviewer-probes.md#L75-L92)和 [39 的分段假流](39-away-probes.md#L90-L109)。不用于其他提交或不明输入。

```sh
set -eo pipefail
src=$PWD/docs/research/review07/58-turn-probes.py
d=$(mktemp -d)
git archive 4439255 | tar -xC "$d"
cd "$d"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache --max-workers=1 :app:testDebugUnitTest :app:assembleDebug
cp -r app/build/test-results/testDebugUnitTest original-results
python3 "$src"
./gradlew --offline --no-build-cache --max-workers=1 --rerun-tasks :app:testDebugUnitTest --tests ai.roleplay.ui.chat.Turn57Test
# app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.chat.Turn57Test.xml
```

2027-01-01 +0800，17:24:49 隔离原 89 套 963 项零错败跳、调试构建通过。临时试验最初编译未过，改初始化时机与内部类型导入后 17:28:30 六项过，加入统计对照 17:30:13 七项过，补生成器版本校验后生成内容相同，17:33:06 `--rerun-tasks` 七项全过，22 行 `system-out` 相同。**通过表示能复现问题，不是业务修复，不加到产品测试数。**

`Rig` 摘编本版聊天、发言循环与回调；实际调用项目 OpenAI 兼容适配器，应用拦截器返回合成内容，不 `proceed`。搜索服务与后备取页都是替身。内存消息库、假 DAO、事务直接执行块，`refresh()` 只通知，主动重读；不是整个 Android VM、Room 或生命周期。用生产气泡取值表达式，不调用组合函数；`Commands` 用占位图标和内存接收端。列表用同版本依赖的内部方法、代理提供的定高 `Placeable`、无动画数据、无实际画层；只验测量结果，不验 `scrollToItem` 执行或显示帧。编译器明确警告内部可见性抑制不保证兼容，**仅供此固定版离线研究，不建议在应用里依赖内部 API**。统计日期与时段均为自制样例。没有估算真实成本、发生率、用户理解或视觉满意度。
