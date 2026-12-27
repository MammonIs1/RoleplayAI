# RoleplayAI 全维度调研 · 第一批结果（3/11 维度）

> 2026-12-26。来源：子代理工作流 roleplayai-ux-research-v2（11 个维度，因 modelscope 限流 429 仅 3 个返回）。
> 本文件保存已完成的 3 个维度；其余 8 个维度补跑中（见文末）。
> 完整逐条 current_state（含代码行号）见工作流 job 输出；此处保留可执行的 gaps + quick_wins + 现状主题清单。

---

## 维度 1：消息生命周期管理（agent-4）

### 现状主题（topic → status）
- 编辑并重发 → partial（AI 消息路径有 bug，见 gap1）
- 仅保存语义 → good（EditMessageUseCase 正确，T1-T4/T10 单测覆盖）
- 继续生成 → missing（全库无实现）
- 重新生成 → partial（RegenerateUseCase 语义对，但走阻塞 generate，无流式/落库/stats/后备链/换模型）
- 版本管理 → partial（弹窗有预览+限高，但无气泡内箭头、不显生成模型）
- 分支管理 → partial（forkFrom 正确，但无"设为主线"实现、无分叉点标识）
- 删除与撤销 → partial（软删+5s撤销条，但单删无确认、撤销仅存最后一条、切分支后撤销错位）
- 插入消息 → missing（UI 死功能 it2=it2）
- 消息锁定/收藏 → missing（无字段无 UI）
- 操作可发现性（动作行）→ partial（全藏长按菜单，无 ChatGPT 式常驻动作行）

### gaps（按严重度）
1. **P0/M 编辑并重发：AI 消息路径产生连续两条 AI 回复，批量作废非原子且不可撤销**
   - 改法：① 编辑菜单/对话框按 msg.isUser 分流，AI 消息只留"仅保存"（或走 RegenerateUseCase 替换语义）；② MessageStore 加事务方法 editAndInvalidate(messageId,newContent):List<String>（参照 deleteConversationCascade 用 runInTransaction 原子完成建版本+pin+批量软删），Room/InMemory 双实现；③ VM.editAndResend 改调它，_lastDeleted 存被作废列表，撤销条显示"已作废 N 条"并批量 restore；④ 警示语改"将作废此消息之后的 N 条消息（包括你的输入）"并实时计数；⑤ 修完按专项 A 回归编辑/插入/删除/切版本的上下文同步（顺带验 P0-4）。
2. **P0/S 插入消息对话框输入永不生效（it2 = it2），功能死路**
   - 改法：① ChatScreen.kt:860 `it2 = it2` → `it2 = it`（一字修复）；② 加发言者选择（我/旁白/会话内角色），InsertDeleteUseCase.insertUserMessage 增 speakerType/speakerId 透传（当前硬编码 USER）；③ MessageEditSemanticsTest 补插入回归。
3. **P1/M 重新生成无流式反馈、无部分落库、不计统计、不支持换模型**
   - 改法：① 把 autoGenerate 的流式+flushPartial+NonCancellable 兜底抽成共享 suspend 函数，regenerateMessage 复用（完成后经 RegenerateUseCase createVersion+pinVersion 写入新版本）；② 补 statsDao.insert；③ 改走 resolveChain；④ "重新生成"加二级入口"用其他模型重生成…"（RegenerateUseCase 已接受 modelConfigId）；⑤ 群聊重生成按 speakerId 复用发言者模型与可见性过滤。
4. **P1/M 「继续生成」缺失（从 AI 回复末尾续写）**
   - 改法：① AI 消息菜单加"▶️ 继续"（!isUser && !partial）；② VM.continueGeneration(messageId)：上下文=buildRequestMessages 至该消息+将其当前版本内容作为 assistant 尾部（可加系统提示"接着上文继续写，不要重复"），流式续写；③ 落库：新建版本 parent 指向原版本 pin 替换（保版本链可回退）；④ 复用 gap3 流式/兜底逻辑。
5. **P1/S 删除无确认、撤销仅存最后一条且执行时重取活跃分支**
   - 改法：① 单删接入 ConfirmDeleteDialog（对齐 P0-6）或撤销条升级常驻至 dismiss；② _lastDeleted 改 List<Pair<branchId,messageId>>（删除时记活跃分支），undoDelete 增显式 branchId 按记录分支恢复；③ 撤销条文案显实际条数；④ 与 gap1 批量撤销共用恢复机制。
6. **P2/M 版本切换无气泡内「2 of 3」箭头，版本列表不显生成模型**
   - 改法：① Bubble 对 versionCount>1 的 AI 消息加 ◀「2 / 3」▶ 箭头行，点击调 switchVersion 切相邻版本；流式期与首尾版本禁用；② VersionUi/loadVersions 加模型列（MessageVersionRow.modelConfigId join providerDao）；③ 长按弹窗保留为全量入口。
7. **P2/M 消息锁定/收藏缺失，关键剧情无法锚定**
   - 改法：① branch_messages 加 locked 列（或复用 metadata_json 免迁移），MessageStore 加 toggleLocked，双实现+DAO；② 菜单加"📌 锁定关键剧情"，气泡角标显示；③ ContextBuilder/PromptEngine 裁剪给 locked 最高保留优先级（被裁记入截断事件供 Inspector）；④ 可选 MemoryEngine 纳入锁定消息为长期记忆候选。
8. **P2/S 分支面板无分叉点/父子标识，「设为主线」有规范无实现**
   - 改法：① MessageStore 加 setMainBranch(conversationId,branchId)（事务迁移 is_main），双实现+单测；② 分支面板非主线行加"设为主线"；③ 分支行副标题显分叉点（join forkMessageId+branch_messages 得"分叉自 #N · 消息前 20 字"）；④ 删分支确认框补孤儿化消息数提示。

### quick_wins
- ChatScreen.kt:860 `it2 = it2` → `it2 = it`（一字修复，插入消息复活）
- ChatScreen.kt:849/859：AI 消息编辑对话框隐藏"保存并重发"（仅留"仅保存"）
- ChatScreen.kt:859 警示语改"全部后续消息（包括你的输入）"+显实际条数
- ChatScreen.kt:854 消息删除接入现成 ConfirmDeleteDialog
- ChatScreen.kt:475 loadVersions 给 VersionUi 补模型名列（modelConfigId 已存库）
- ChatScreen.kt:766 撤销条文案按实际删除条数显示

---

## 维度 2：动效与交互手感（agent-10）

### 现状主题
- 页面转场（NavHost）→ partial（已加 fadeIn/fadeOut+slide，参数合理，但 RMotion.easing 未传入、slow 闲置）
- 底部导航栏显隐 → missing（RoleplayRoot.kt:75 瞬时 if，无过渡）
- 列表项进入/更新动画 → missing（全库无 AnimatedVisibility/animateItem/AnimatedContent）
- 消息发送/接收动画 → missing（流式→完成交接 key 替换致整棵子树重建闪跳）
- 流式打字效果与光标 → partial（delta 实时上屏无缓冲，但无光标，"生成中…"静态）
- 流式跟随滚动 → partial（每 token scrollToItem 硬跳，长回复抖动；P1-1 解决跟随未解决手感）
- 按钮按压反馈 → partial（ripple 默认有；haptic 仅 CopyButton 一处；发送/停止无）
- 下拉刷新/上拉加载 → missing（material3 1.3.0 无 PullToRefreshBox）
- Sheet/Dialog 进出动画 → good（全走 M3 默认）
- reduce-motion → missing（注释声称组件层处理但全库无 AccessibilityManager 读取，注释失实）
- 骨架屏/加载占位 → missing（全居中 spinner）
- RMotion 令牌利用率 → partial（仅转场 4 处；easing/slow 死令牌）

### gaps
1. **P1/M 流式气泡→完整消息交接跳变（key 替换致重建）**：streaming 项用稳定 key（VM 暴露 draftMessageId，flushPartial 首建后回填），完成后原地升级不重建；过渡期 AnimatedContent(targetState=streamingVisible)，enter/exit 用 fadeIn+translateY(RMotion.normal, RMotion.easing)。
2. **P1/S 流式跟随硬跳抖动**：ChatScreen.kt:690-692 scrollToItem → "仅当最后一项不完全可见才跟随"+animateScrollToItem；:772 回到底部同改。
3. **P1/M 消息/列表项零进入动画**：items 外包 AnimatedVisibility(enter=fadeIn(tween(RMotion.normal,RMotion.easing))+slideInVertically{it/6})；列表重排用 animateItem（@OptIn ExperimentalFoundationApi）。
4. **P2/S 关键操作无触觉反馈**：封装 Haptics 扩展；发送/停止/回到底部=Click/TextHandleMove，长按菜单+删除确认=LongPress；发送↔停止图标 AnimatedContent crossfade 120ms。
5. **P2/S reduce-motion 未适配且注释失实**：RPTheme 读 AccessibilityManager.isReduceMotionEnabled 经 CompositionLocal 下发；RMotion 加 duration/easingFor（reduce 时位移降级纯 fade 或 0ms）；修正 DesignTokens.kt:85 注释。
6. **P2/S 底部导航栏显隐无过渡**：bottomBar 用 AnimatedVisibility(visible=showBottomBar, enter=slideInVertically{fullHeight}+fadeIn, exit=fadeOut) 包裹。
7. **P3/M 无骨架屏/加载占位**：components/ 加 SkeletonBlock（灰圆角块+alpha 脉冲，reduce-motion 静止）；替换聊天/会话列表居中 spinner。
8. **P3/S RMotion 令牌未成形**：所有 tween 显式传 RMotion.easing；Sheet/大面板展开用 slow；design-system.md 补动效令牌消费规范（与 P3-11/12 合并）。

### quick_wins
- ChatScreen.kt:690/772 scrollToItem→animateScrollToItem + "最后一项可见才跟随"（半小时级消抖动）
- 发送/停止按钮加 performHapticFeedback + AnimatedContent 图标交叉淡化
- RoleplayRoot.kt:75 底栏 if 改 AnimatedVisibility 滑入滑出
- 所有 tween 补传 RMotion.easing（RoleplayRoot.kt:123-126 四行）
- "生成中…"静态文本改三点循环动画（AlphaAnimatable）

---

## 维度 3：性能与稳定性优化（agent-11）

### 现状主题
- 长会话刷新与上下文构建 N+1 查询 → missing（refresh 每消息 3 次查询+逐条 getProvider；千条会话≈3000+ SQL，且每次操作全量 refresh）
- 流式 Markdown 全量重解析与气泡重组 → partial（remember(content) 每 token 失效，整轮 O(n²)，UI 线程解析掉帧发热）
- 图片加载无降采样/缓存/复用 → missing（无 Coil/Glide，全分辨率解码，12MP≈48MB/张，易 OOM）
- 网络层 OkHttp 每轮新建无连接复用 → missing（每条消息重新 TCP+TLS 握手，推高 TTFT）
- 数据库体积治理：审计/统计只增不删 → missing（prompt_builds 每轮 10-20KB 全量 JSON；stats 无保留策略）
- 统计与上下文面板全量载入 → missing（statsDao.all() 全表内存聚合）
- 知识库每轮全量全文扫描；PostTurnUpdater 死代码 → missing（20 万字符库拖慢首 token；PostTurnUpdater 从未被调用）
- 崩溃防护与错误态缺失 → missing（无 UncaughtExceptionHandler；refresh 无 try/catch，Room/JSON 异常闪退无重试）
- 启动速度与包体 → partial（release isMinifyEnabled=false + 全量 icons-extended → APK≈26MB）
- 性能基线/列表分页/计数效率 → missing（无 benchmark；DataManage 计数仍 all().size）

### gaps
1. **P1/M 聊天刷新与上下文构建 N+1 查询**：MessageDao 加 JOIN 投影查询（branch_messages⋈messages⋈message_versions 一次取全字段，版本数用子查询/GROUP BY）；RoomMessageStore 加 branchMessagesWithContent；refresh 与 ContextBuilder 改单查询；模型配置改 allProviders() 建映射。验收：10/100/1000 条数据断言单次刷新 SQL≤3。
2. **P1/M 流式 Markdown 全量重解析与每 token 重组**：MarkdownText 维护"已完成块"增量缓存（按行边界切分，只重解析尾部不完整块）；流式状态改 channel.flowConflate 或 50-100ms 采样节流。
3. **P1/S 图片解码无降采样/缓存，OOM 风险**：最小改法 inJustDecodeBounds 读尺寸+按 340dp 算 inSampleSize；推荐引 io.coil-kt:coil-compose:2.7.0 改 AsyncImage（自动降采样+缓存+生命周期+占位图），删手写 LaunchedEffect 解码。
4. **P1/M 无全局崩溃兜底与数据库错误态**：RoleplayApp.onCreate 设 UncaughtExceptionHandler（写日志+崩溃计数，重启友好提示）；refresh/maybeAutoTitle/StatsViewModel/DataViewModel 加 runCatching+error 状态+重试按钮（推进 P2-16）；withContext(IO) 统一 try/catch。
5. **P2/S OkHttp 客户端每轮新建无连接复用**：ProviderRouter 持单例 base OkHttpClient，newProvider 改 baseClient.newBuilder().readTimeout(...).build()（共享连接池+Dispatcher，跨消息 keep-alive）；Gemini/Anthropic/Codex 同受益。
6. **P2/M prompt_builds/统计无瘦身与保留策略**：recordBuild 只存模块元数据+每消息截断 200 字；generation_stats 加保留策略（90 天或每会话 500 行）；DataManageScreen 加各表行数/体积+"清理旧审计与统计"按钮（ConfirmDeleteDialog）。
7. **P2/M 知识库每轮全量全文扫描**：导入时切段入 knowledge_chunks 表，检索改 SQL LIKE/FTS4/5；过渡方案容器级缓存分段结果+文件变更失效；extractTerms 正则提常量。
8. **P2/L 无性能基线、列表无分页、release 未混淆**：加 macrobenchmark 或查询计数/帧耗时测试；ChatsScreen/ChatScreen 接入分页（P3-23，LIMIT/OFFSET 或 Paging 3）；release 开 isMinifyEnabled+isShrinkResources 并裁剪 icons-extended；DataManage 计数全改 COUNT(*)。

### quick_wins
- ProviderRouter 共享 OkHttpClient（newBuilder 派生）——S，立竿见影降 TTFT
- ImageBlock 解码加 inSampleSize 降采样——S，消最大 OOM 源
- ChatViewModel.refresh 的 versionsOf().size 改批量 COUNT 子查询——S
- 流式 StateFlow 50-100ms 采样节流——S，降重组与解析频率
- RoleplayApp 加全局 UncaughtExceptionHandler 日志兜底——S
- DataManageScreen 显示各表行数+一键清理 prompt_builds/generation_stats 旧记录——S-M
- release 开 minify+shrinkResources 并裁剪 icons-extended——S（需回归测试）

---

## 维度 4：消息展示与消息级操作（agent-2，临终前经 send_message 送达全文）

### 现状主题
- 气泡样式双态区分 → 基本款（仅 isUser 两态；旁白/裁判/系统/工具无视觉区分，群聊旁白与角色同貌）
- 说话人身份 → 部分（8dp 色点+角色名+时间；avatarUri 字段存在但聊天页未用；用户消息无名字）
- 连续同角色消息分组 → 未实现（每条独立头部，群聊头部重复、节奏松散）
- 时间戳展示 → 已实现偏噪（每条常显；无跨天日期分隔头）
- 消息动作 → 仅长按菜单（无常驻动作行；菜单为 emoji+文字非图标风；无继续/赞踩/朗读）
- 文本选择 → AI 侧块内可选（无法跨块）；**用户消息纯 Text 完全不可选中**（新发现）
- 流式气泡与完成态 → 有缺陷（流式硬编码 AGENT 无 speakerName→完成后跳变为角色名，即 P2-26；无光标；完成时先置 null 再异步 refresh 有闪空；partial 恢复后无「已中断」标记）
- Markdown 精致度 → 功能齐质感平（无语法高亮；表格无表头底色/斑马纹、列对齐解析了却丢弃；图片无降采样；引用单层；无任务列表）
- 消息内错误标记 → 弱（错误在列表底部全局行，不挂失败消息；半条回复无错误态）
- 消息密度 → 基本合理（缺同组收紧/跨组拉开层次）

### gaps
1. **P1/M 常驻消息动作行缺失**：Bubble 下加 MessageActionsRow——AI 消息：复制/重新生成/版本箭头「2/3」/赞踩；用户消息：编辑/复制。默认只在最后一条完整回复常驻，其余点按气泡展开（现 onClick 为空）；长按保留全量入口。赞踩需 stats 加 feedback 字段。验收：TalkBack 不长按可复制与切版本；流式期禁用。
2. **P1/S 用户消息无法选中复制**：ChatScreen.kt:937 用户 Text 包 SelectionContainer；处理与 combinedClickable 长按竞争（动作用点按展开后文本区让给系统选择手势）。
3. **P1/S 流式气泡身份跳变+完成交接空白**：VM 加 _streamingSpeaker（autoGenerate/runAgentRound 开始时写入角色名+speakerId），streaming Bubble 传真实 speakerName/色；完成时同一状态更新并入 messages（稳定 UI key），消除闪空。
4. **P1/S partial 中断无标记、错误不挂消息**：msg.partial 且非流式时气泡尾加「⚠ 生成已中断」error 色标签+行内「重新生成/继续」；错误态就近挂目标消息（VM 记 lastFailedMessageId），全局行只留无归属错误。
5. **P2/M 连续同角色消息无分组**：相邻同 speakerId 且间隔<5 分钟归组；组内仅首条显头部，组内间距 4-8dp、组间 16-20dp。纯 UI 层。
6. **P2/M 角色头像数据存在未展示**：8dp 色点升级 28-32dp 圆形头像（有 avatarUri 加载、缺失回退色点+首字母）；VM 下发 speakerId→avatarUri 映射。群聊辨识收益最大。
7. **P3/S 跨天无日期分隔、每消息常显时间偏噪**：相邻跨天插日期分隔 item；时间戳改组内末条显示或点按展开。
8. **P2/M Markdown 块质感**：① ImageBlock inSampleSize 或引 Coil；② 表头行 surfaceVariant 底色+用已解析的对齐符设 textAlign；③ CodeBlock 轻量关键字着色（按语言正则，不引完整高亮库）；④ 标题前间距 12dp。注意流式期 remember 缓存失效频率。

### quick_wins（从 S 级 gaps 提炼）
- 用户消息 Text 包 SelectionContainer（一行）
- 流式状态加 _streamingSpeaker 消身份跳变
- partial 消息气泡尾加「已中断」标签+行内重新生成
- 跨天日期分隔 item

---

## 待补跑维度（7 个，因 modelscope 限流未返回）
输入发送 / 流式反馈 / 会话管理 / 上下文透明 / RP体验 / 空态引导 / **视觉美化**（用户重点）
→ 第二批补跑中，完成后合并为总报告。