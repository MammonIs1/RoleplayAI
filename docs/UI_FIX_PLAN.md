# RoleplayAI 全量问题汇总与修复计划

> 来源：6 个 UI 审查子代理（ui-screens 30 / ui-markdown 14 / ui-theme 21 / ui-chat 21 / ui-settings 25 / ui-nav 12）+ 用户反馈 + 闪退堆栈 + 上下文 bug。
> 已去重合并（多个子代理报的同一问题合并为一条）。
> 状态标记：[ ] 待修 / [~] 进行中 / [x] 已修（待真机验证）/ [?] 待定位 / [-] 延后（见文末「延后清单」）。
> 当前以文末晚间复核为准。调研已完成，新增 4 项 P0 风险待处理，原 P0-4 仍待定位。
> 16:10 历史构建记录，90/90 单测通过，产物为 /sdcard/Download/DSH-Go/roleplayai-debug-20261226-1611.apk（md5 2d40ffe746addbcd7ad2f475627d80b0）。

## P0 崩溃 / 数据丢失 / 功能死路（最高优先）

- [x] **P0-1 智能体页加号闪退**：AgentsScreen.kt 主线程查库 → VM state 提供。已装机验证。
- [x] **P0-2 角色编辑弹窗同类闪退**：CharactersScreens.kt 编辑实体从 VM state 读、字段 LaunchedEffect+IO。已装机。
- [x] **P0-3 全站审计**：World/Memory/Knowledge/Prompt 的 DAO 调用均在 VM withContext(IO) 内，无同类问题（2026-12-26 审计结论）。
- [?] **P0-4 增删改消息后上下文未更新**：列表与上下文读取同一分支，尚未定位。见专项 A 和主报告 12。
- [x] **P0-5 数据导入无确认**：选定文件先只读预览（导出时间+各类条数+覆盖警告），确认后才写库（previewImport/confirmImport/cancelImport）。
- [x] **P0-6 子实体删除无确认**：世界书条目/状态/场景/事件、角色字段、记忆/关系、知识文件删除全部经 ConfirmDeleteDialog（新组件 ui/components/ConfirmDeleteDialog.kt）。
- [x] **P0-7 删除供应商无可达入口**：详情页信息卡加「删除」（激活原 confirmDelete 死代码）；列表页长按卡片进编辑态；两处删除均有确认框。
- [x] **P0-8 生成中返回/停止丢弃已生成内容**：流式每 800ms 增量落库（MessageStore.updateVersionContent 新接口；首 flush 建 partial 消息、之后原地更新）；停止/出错/返回（VM 被清，NonCancellable 兜底）均保存 partial；成功时若有草稿则原地升级为完整消息+stats，不产生重复。

## P1 高严重度功能/可用性

### 聊天页（核心）
- [x] **P1-1 自动滚动**：rememberLazyListState + followBottom（用户上滑暂停、滑回底部恢复；流式增长跟随）。
- [x] **P1-2 首 token 反馈**：streamingVisible 改为 isGenerating && 内容非 null——TTFT 期间即显示「生成中…」气泡。
- [x] **P1-3 顶栏溢出**：模型标签 widthIn(110)+Ellipsis；分支/上下文/Inspector 收进 MoreVert 溢出菜单。
- [x] **P1-4 流式全量重解析**：见 Markdown 批次（remember(content) + 正则常量 + 按块 inline 缓存）。
- [x] **P1-5 复制消息**：长按菜单首项「📋 复制」（剪贴板）。
- [x] **P1-6 版本弹窗**：标签·时间·前 40 字预览 + 360dp 限高滚动（VersionUi 增 time 字段）。
- [x] **P1-7 编辑弹窗**：320dp 限高 + 内部滚动 + maxLines 12。
- [x] **P1-8 分支面板**：可滚动 + 重命名（renameBranch 接通）+ 删除（BranchUseCase.delete，仅非主线非活跃；MessageStore.deleteBranch 新接口，级联删 branch 行与排列，消息/版本保留）。
- [x] **P1-9 Inspector**：可滚动 + 截断明细 + 构建时间显示。
- [x] **P1-10 群聊回合进度**：_speakingAgent 状态 + 「某某正在发言…」占位行。
- [x] **P1-11 模型弹层入口**：「管理模型」按钮接通 onOpenModelEdit/onOpenProviders（RoleplayRoot 已接线）。
- [x] **P1-12 空态/加载/无模型**：loading 指示 + 空态引导 + 无模型发送报错「未配置模型…」。
- [x] **P1-13 草稿/回车发送**：rememberSaveable + KeyboardOptions(ImeAction.Send)+KeyboardActions。
- [x] **P1-14 撤销条/错误行**：撤销条 5s 自动消失（clearLastDeleted）；错误行加关闭（CopyableErrorRow.onDismiss + clearError）。

### Markdown 渲染
- [x] **P1-15 表格横滑**：AI 气泡 300→340dp 放宽视口；HorizontalDivider 塌缩根因改用 drawWithContent 按行内容宽度画底边线。
- [x] **P1-16 链接可点击**：LinkableText（TextLayoutResult 命中测试 "link" annotation → ACTION_VIEW）。
- [x] **P1-17 斜体**：单 `*` 分支（非空、不含 `*` 才生效）。
- [x] **P1-18 可选中**：引用/列表项/表格单元格 SelectionContainer（单元格逐个包，避免与横滑手势冲突）。
- [x] **P1-19 图片限高**：heightIn(max=240)+ContentScale.Fit；失败文案不打印 base64。
- [x] **P1-20 图片点按**：file_paths.xml 补 cache/external-cache/external 路径；网络图开浏览器；本地走 FileProvider。
- [x] **P1-21 嵌套列表**：parse 保留原始缩进，渲染按 2 空格/级缩进（12dp）。
- [x] **P1-22 代码块**：复制「已复制 ✓」反馈（1.5s）；空块不渲染；300dp 限高双轴滚动。
- [x] **P1-23 表格解析**：缺尾竖线可识别、单横线分隔符可识别、列数归一补空。

### 设置/供应商
- [x] **P1-24 拖动排序**：lazyListState 传给 LazyColumn(state=)。
- [x] **P1-25 详情页刷新**：RefreshOnResume { vm.refresh() }。
- [x] **P1-26 长对话框**：ProviderDialog/EditProviderDialog/FetchModelsDialog/ProbeDialog 均 verticalScroll。
- [x] **P1-27 测试结果可见**：改 Snackbar（withDismissAction + Long）呈现，移除列表底部长卡片。
- [x] **P1-28 删除模型确认**：pendingDeleteModel + ConfirmDeleteDialog（手动模式与厂商卡片两条路径都拦）。
- [x] **P1-29 ProbeDialog**：停用供应商提示「供应商已停用或不存在，无法探测」；选中状态跨刷新保持（不再 remember(models) 重置）；检测中关闭按钮=停止并关闭。
- [x] **P1-30 思考档位**：档位取探测结果 reasoning_levels（其次 detect、最后默认三档）；自动模式保存不再清除探测数据。
- [x] **P1-31 参数校验**：保存按 range 校验、错误可见（errs 汇总 + SliderParam 越界 isError/supportingText），不再静默丢弃。
- [x] **P1-32 API Key**：PasswordVisualTransformation + KeyboardType.Password + 清除按钮（ProviderDialog 与 EditProviderDialog）。
- [x] **P1-33 headersJson 被清空**：saveProvider 保留 existing 的 headersJson/extraParamsJson。
- [x] **P1-34 保存忙碌态**：saving 状态禁用按钮 + 「保存中…」。
- [x] **P1-35 旋转丢输入**：manifest 锁竖屏（短期方案，见 P1-41）。

### 导航/全局
- [x] **P1-36 世界详情返回键**：BackHandler { onBack() } 先关详情。
- [x] **P1-37 底部 inset 双重应用**：16 处内层 Scaffold 全部 contentWindowInsets=WindowInsets(0)（脚本统一插入，外层 RoleplayRoot 保留）。
- [x] **P1-38 设置首页滚动**：Column verticalScroll。
- [x] **P1-39 状态栏图标随主题**：RPTheme SideEffect 按生效 darkTheme 设 isAppearanceLightStatusBars/NavigationBars（WindowCompat）。
- [x] **P1-40 键盘遮挡**：ModelEditForm imePadding（设置批次已带）；manifest windowSoftInputMode=adjustResize。
- [x] **P1-41 横屏/折叠屏**：短期锁竖屏（manifest screenOrientation=portrait）；草稿已有 rememberSaveable。

## P2 中严重度

- [x] **P2-1 强调色全局生效**：13 处 RColors.accent 硬编码全部改 colorScheme.primary（底导航/5 FAB/发送按钮/图表/高亮）；StatsScreen Canvas 内用 ThemeController.accentColor（DrawScope 非 Composable）。
- [x] **P2-2 onPrimary 对比度**：onAccentFor(accent) 按亮度选黑/白（crossover 0.179 对比度最优），RPTheme.onPrimary + 各 FAB contentColor=onPrimary。
- [x] **P2-3 时间戳透明**：去掉 onSurfaceVariant.copy(0.5) 叠加。
- [x] **P2-4 浅色对比度**：RColors.errorOnLight/infoOnLight；RPTheme 浅色 override error；MarkdownText 链接色按背景亮度选 infoOnLight/info。
- [-] **P2-5 onSurfaceFaint 死令牌**：延后（随 P3-11 文档回写一并处理）。
- [-] **P2-6 魔法数字 ~80 处**：延后到「视觉打磨」专项（与专项 C 合并）。
- [x] **P2-7 FilterChip 主题化**：RPTheme secondaryContainer=accent 16%、onSecondaryContainer=onSurface。
- [x] **P2-8 记忆页**：空态区分「无数据/无结果」、搜索 300ms 防抖、计数用全量 totalCount。
- [x] **P2-9 关系卡片 UUID**：characterNames 映射（缺名时回退 id 前 8 位）。
- [x] **P2-10 导入后标签页旧数据**：Characters/Worlds 加 RefreshOnResume；Chats.refresh 同步重载角色列表。
- [x] **P2-11 统计空区间**：空态判断改 filtered，区分「还没有生成记录/该时间段暂无数据」。
- [x] **P2-12 会话删除/归档**：长按菜单（重命名/归档/删除）+ MessageStore.setArchived/deleteConversationCascade（Room 单事务级联：版本/消息/分支排列/分支/统计；InMemory 同步实现）；列表过滤归档。
- [x] **P2-13 数据管理页**：verticalScroll + busy spinner 文案；会话/消息/版本计数改 COUNT(*)。
- [x] **P2-14 知识库页**：loading 指示 + 空态引导 + 截断有感知（>20 万字符提示）+ 导入忙碌禁用。
- [x] **P2-15 maxLines Ellipsis**：单行 Text 17 处 + 独立行 10 处补 overflow=Ellipsis（9 文件补导入）。
- [-] **P2-16 全站数据库错误态**：延后（需各 VM UiState 加 error+重试，工作量大）。
- [-] **P2-17 字段值手工拼 JSON**：延后（统一 JSONObject.put 重构）。
- [-] **P2-18 number/bool 字段校验**：延后。
- [-] **P2-20 编辑器 composition 同步查库**：已并入 P0-3 审计（无遗留）。
- [-] **P2-22 角色字段即时落库语义**：延后（需统一草稿态设计）。
- [-] **P2-23 世界状态「范围」死控件**：延后。
- [-] **P2-25 模型弹层嵌套滚动/固定 280dp**：延后（与专项 C 合并）。
- [-] **P2-26 流式气泡角色身份/思考块跳变**：延后。
- [x] **P2-27 navigate launchSingleTop**：RoleplayRoot 全部 navigate 加 launchSingleTop（正则批量 + 手工修嵌套括号 1 处）。
- [x] **P2-28 onOpenModelEdit 死接线**：随 P1-11 接通。

## P3 低严重度 / 打磨 / 美观

- [-] **P3-1 统计折线图排序/端点裁切**：延后。
- [-] **P3-2 统计错误下钻维度标识**：延后。
- [-] **P3-3 统计小屏布局/数字格式**：延后。
- [x] **P3-4 密集行内按钮 26-28dp**：6 处 IconButton 高度约束移除（World/Memory/Prompt），恢复 ≥48dp 触控区。
- [-] **P3-5 空状态 4 样版**：延后（抽统一 EmptyState 组件，随专项 C）。
- [-] **P3-6 英文枚举值**：延后（统一中文映射）。
- [x] **P3-7 页面转场**：NavHost enter/exit/pop 淡入淡出+微位移（RMotion 令牌，零引用问题部分解决）。
- [x] **P3-8 预测式返回**：manifest enableOnBackInvokedCallback=true。
- [x] **P3-9 CopyButton**：tick 作定时器 key（重复点击重置计时）+ 触觉反馈。
- [x] **P3-10 RefreshOnResume**：首次 ON_RESUME 跳过 + rememberUpdatedState 跟踪 block。
- [-] **P3-11 design-system.md 漂移**：延后（以代码为准回写文档）。
- [-] **P3-12 死令牌**：RMotion 已用于转场；success/warning/玻璃层延后。
- [x] **P3-13 深色气泡投影**：bubbleShadowAlpha 按背景亮度（深色=0）。
- [x] **P3-14 主题模式持久化**：稳定键 system/dark/light + 旧中文值兼容映射；RPTheme/外观页同步。
- [x] **P3-15 speakerColor 色板**：移入 RColors.speakerPalette 单一来源。
- [x] **P3-16 顶栏模型芯片无上限**：随 P1-3 解决。
- [x] **P3-17 冷启动白闪**：values/values-night themes.xml 窗口背景与画布同色（light_canvas/dark_canvas）。
- [x] **P3-18 .bak 死文件 + levelLabel 三重定义**：删 ChatScreen.kt.bak（1860 行）；删 VM 成员级重复 levelLabel（保留 companion + 顶层）。
- [~] **P3-19 拉取模型对话框**：「仅已存在」保存已禁用（零新增不可保存）；筛选框延后。
- [x] **P3-20 备用模型行可点**：整行 clickable。
- [x] **P3-21 思考模式/档位 chip**：ModeChip/LevelChip 改 FilterChip + horizontalScroll 行。
- [x] **P3-22 拖动手柄 24dp**：sizeIn(min 48dp)（minimumInteractiveComponentSize 在此 Compose 版本不可解析）。
- [-] **P3-23 列表分页**：延后。
- [-] **P3-24 成功/失败颜色**：延后（FetchModels 错误已用 error 色）。
- [-] **P3-25 2.dp 魔法数字**：延后（注意勿误伤边框宽度）。
- [x] **P3-26 引用竖条双重测量**：height(intrinsicSize) → fillMaxHeight。
- [x] **P3-27 列表字号冲突**：bullet 字号统一 15sp。
- [x] **P3-28 链接颜色主题适配**：随 P2-4 解决。

## 专项

### A. 上下文 bug（P0-4）
- 用合成消息依次编辑、插入、删除和切换版本，核对假模型收到的顺序、角色和正文。再用待验版本做真机回归。CtxDebug 只截取每条前 60 个字符，无法据此确认完整请求。

### B. UI 截图导出工具（用户请求）
- 未开工。MediaProjection 全屏采集 → 沿导航路由逐页截 → zip 存下载目录；弹窗只截代表。需用户醒后授权。

### C. 美观度整体提升（用户："太丑太简陋"）
- 部分完成：P2 视觉一致性批次（强调色全局/onPrimary/FilterChip/对比度/转场/防白闪）已落地。
- 剩余：P2-6 魔法数字、P2-25 弹层、P3-5 空状态组件、层次/深度/动效细化——建议下一轮以 adb screencap（子代理视觉评估，主对话不进入图片）驱动。

## 前期实施记录
1. ~~P0 崩溃~~ ✅ → ~~P0 数据保护~~ ✅ → 构建+90/90 单测 ✅ → APK 产出 ✅。
2. ~~P1 四批~~ ✅（聊天→Markdown→设置→导航，每批构建验证）。
3. P2 高价值 ✅ / 深度项延后；P3 快赢 ✅ / 打磨项延后。

后续按[主报告实施顺序](CHAT_UX_AUDIT.md)推进。专项 B 仍单独跟踪。

## 2026-12-26 晚间复核 · 11 维度调研

[交互、视觉与性能调研](CHAT_UX_AUDIT.md)列出 21 项证据与验收。旧勾选保留为当时实现记录。以下为本次新增待办，尚未修复。

- [ ] P0 · 06、07、11、13。编辑重发可恢复、跨分支写入隔离、日志去正文、群聊重生成遵循原角色可见性。
- [ ] P1 · 01、02、04、05、08、09、17。统一发送和重试，修插入输入框，补长气泡跟读、完成时交接、归档恢复、统计失败隔离。复开 P1-1、P2-12 的边界场景。
- [ ] P1 · 10、12、14、16、19。参与者选择、上下文来源、导演近期历史、批量读取、浅色小字对比度。原 P0-4 先用合成对话核对模型请求，避免采集私人正文。
- [ ] P2 · 03、15、18、20、21。消息动作与版本箭头、空态引导、长文本解析、输入区层次、动效与阅读位置。

### 视觉与动效专项复核

[专项报告](VISUAL_UX_AUDIT.md)与[离线交互样例](CHAT_PREVIEW.html)已完成。以下细化主报告 19–21 及关联交互项，实施状态单独跟踪。主报告 20、21 的布局与过渡美化列 P2。涉及控件可达、阅读位置或操作冲突时，优先按 V3、M2、M3、M5 的 P1 验收。

- [ ] P1 · V1–V3、V7–V8。窄屏色板、强调色小字、输入区层级、图表可访问性、思考区展开。
- [ ] P1 · M2、M3、M5。长消息阅读位置、版本与手势冲突、撤销时长。
- [ ] P2 · V4–V6、M1、M4。会话辨识、空态、设置分组、转场与复制反馈。
- [x] 离线样例已检查四种宽度、两种主题和八种配色，Android 真机验收另计。
