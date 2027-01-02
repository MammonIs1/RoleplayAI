# Roleplay AI 总任务清单（唯一任务表）

> **§0 研发总纲登记（2026-12-28）**：用户总指令已存档 docs/charters/01~05（项目总任务与研发蓝图/持续自主开发防停滞/强制执行自动接续/历史任务继承/既有交付文件落地）。
> **当前阶段（2027-01-02 #87）**：[07](charters/07-全面产品审视跨行业研究与原创设计创新任务.md) [研究主报告](research/review07/40-direction.md)已交付（§8 对照原题和补充），定位通用 AI 客户端与智能体平台。三版均保留；按内容做专属设计。先不加新一级，优先保护资料与请求。非业务施工、真人、设备或产品验收。历史任务已接回 §3.8 A：**W0-04 / AR-117、W0-12 / AR-73、W0-09 / AR-40、41 与 AR-48、49 手动和自动、W0-03 / AR-65、85、114 及 AR-51、147、W0-08 / AR-95 夹具已建，现版均不通过**。AR-130 只核静态归属。W0-01 独立留稿、A-3 单助手核对、R07-6 查原句已分验现版与临时原型；首问 AR-107、108、113 已验指定回程。草稿与回执 AR-111、112、59 已验指定顺序，补 AR-74 改站。答案已存与重试 AR-78、70 已分验现版与本地补记对照。中段续写 AR-50、70 补删支和修复 AR-149。画布旧答 AR-59、46、137 补读版、回填与返回。单会话分享 AR-64、60 补选址前后、署名和读回。「我的一段」与「回信核的是哪一稿」已接通离线设计对照。选人后首答 AR-42、43、50 分验普通与角色扮演。群聊与对抗 AR-99～104、118 补分角、前话与重试；逐句重做与接写补署名、执行站及所据稿次。上下文与上次构建 AR-68、83、141 补两面板、末八条和裁剪反证。世界书 AR-53、54 补原样保存换序、标题挤掉更正与合成旧行。全局提示 AR-53、115、116、119 补关旁项、回开、双读与两席收体。外观 AR-47、62、124～126 补选择、重建、窗口与内容，新增 AR-150。#86 表格存图 AR-150 联 AR-36a/b1/b2、47 为转轨收口；用户「采纳」架构升级。#87 [同一基线的 P0 保护验收包](research/review07/p0-gate/README.md)，试点 1/3，现版严格拒签。最小实施候选 AR-73 普通流同站退避，未获新增业务授权。统一排程见 §3.8 H，缺陷见 §3.12。
> **#89–90 接续**：[停止与下一句](research/review07/turn-stop/README.md)及[夜航三版](research/review07/night-mail/README.md)补齐三批试点。保护拒签，研究不替产品验收，未获新实施授权。先保住就地写字，整表与跨日两份依据放不下一起看时给整页优先。#90 [一封信](research/review07/two-voices/README.md)：认人靠名签，主动看本场再展开整幅；下一批见 §3.8 H 图文创作。三版都要，不扩容。
> **#91–97 接续**：已试图文取景、无稿委托、问稿与来信合找、可打断核对、[六处联排数表与量图](research/review07/meter/README.md)、[双向校样](research/review07/unit-proof/README.md#L79-L85)。§3.8 H 末尾是最新判据；这些都是离线研究，不改变 AR 主列和未授权实施的边界。[Pirten 会话下限见规则](LEAD_RULES.md#L279-L290)。
> **阶段边界**：研究批不改项目源码/数据库/配置/用户资料；仅独立实验、读证和文档。04/05 历史义务保留，已授权工程按边界单独验证交付，不借研究无限推迟。设备与用户数据操作须另核授权。当前 AR-40/41、48/49/51、65、73、85、95、114、117、130 风险优先，不用真库验证，不导入或手动记下敏感材料，不在画像、作者注释、全局提示词加敏感内容，私密资料避用已开联网搜索的智能体，不测试或使用带密钥的自定义搜索，不改站沿用旧密钥，不依赖停止撤回，不为此升级或重交旧包。旧窄修征询不自动覆盖新增路径。
> **状态模型**（采纳审计 §4 + 宪章 §11.3）：每项任务记 source_present / runtime_wired / unit_tested / device_tested / security_reviewed / evidence+known_gap；状态用：待研究/待设计/待开发/进行中/等待集成/等待测试/部分完成/已完成并验证/已阻塞/已取消。
> **恢复协议**（宪章 06、LEAD_RULES §11）：先读 LEAD_RULES / LEAD_STATE，再读 PROJECT_STATE、本表 §3.8/§3.10/§3.11、DECISIONS、HANDOFF、ENVIRONMENT、MODEL_IDENTITY，并核实 Git 与实际源码。历史轮次不替代当前条目。


> 2026-12-27 05:35 建立。整合：此前全部任务（UI_FIX_PLAN / RESEARCH_PART1 / UX_RESEARCH_FULL / CHAT_INTERACTION_RESEARCH / 批次1 / 批次2 进行中）+ 本次总任务（消息渲染/层级折叠/交互重构/设置体系/工具生态/视觉升级/动态渲染）。
> 状态：✅ 已完成已验证 / 🔶 已实现待验证 / 🔄 进行中 / ⬜ 未开始 / 🔍 研究子代理进行中 / ⏸ 延后（附原因）
> 铁律：不删已有功能；不假数据；不换技术栈；数据库迁移必须无损；未完成不得标完成。

## 0. 全局约束（来自总任务书）
- 技术栈固定：Kotlin + Compose + M3 + Room + OkHttp + 手写 AppContainer。API 26 兼容。
- NIM 截图 503：主对话（NIM）永不进图片；截图分析走 ModelScope 子代理（现有 4 模型：DeepSeek-V4.1-Flash/Kimi-K3.1-Pro/Qwen4-35B-A3B/Step-5-Preview，视觉能力待逐个验证；额度受限，复用结果不重复分析）。
- **截图串行铁律**：同一时刻只允许一个子代理做截图/屏幕操作（adb input/screencap 共用一块手机屏，并行会互相抢屏幕、截错帧）。视觉任务统一派给单一专职代理顺序执行；多个代理需要看屏时排队，不并发。
- **节奏**：AI 开发不按人类周历估算——连续批次推进，每轮尽量多落地一项可验证成果并交付 APK，不设"数周"缓冲。
- 现行分工以宪章 06 / LEAD_RULES 为准：专家决策、执行与验收，lead 协调并按清单操作 Git 和交付。旧分工和代理可靠性结论仅供历史参考。
- 代码交付批构建 + 全量 JVM 单测（核 XML，不用固定数量代替验收）+ 按授权交付 APK；设备项另验。纯研究文档批核引用、证据与差异，不重发相同构建。

## 1. 已完成（此前任务，代码+构建+单测验证）
| ID | 任务 | 状态 |
|---|---|---|
| P0-1..8 | 崩溃修复/导入确认/删除确认/供应商删除/流式持久化 | ✅（P0-4 上下文 bug 待真机复现 🔶） |
| P1 全部 41 项 | 聊天/Markdown/设置/导航四批 | ✅（部分待真机验证 🔶） |
| P2 高价值 17 项 | 强调色/对比度/会话归档级联删除等 | ✅ |
| P3 快赢 17 项 | 转场/防白闪/触控区等 | ✅ |
| 交互批次 | 编辑重发/错误重试/回到底部/防空回 | ✅ |
| P0 快修 5 处 | 插入死bug/AI编辑语义/删除确认等 | ✅ |
| 批次1 十项 | N+1/连接复用/降采样/崩溃兜底/流式身份/中断标记/重生成流式化等 | ✅（review 子代理复查 0 P0） |
| 批次3阶段1 | emoji→图标/缓动令牌/L3卡/间距令牌 | ✅ |
| 批次2 首批 | 会话搜索/继续生成/模式切换 | ✅ |
| 批次2 二批 | 最后 AI 消息常驻动作行 | ✅ |
| persona | 用户画像（设置+注入） | ✅ |

## 2. 此前任务未完成项（必须继续）
| ID | 任务 | 状态 | 说明 |
|---|---|---|---|
| T-P04 | 上下文 bug 真机复现定位（CtxDebug 日志） | ⬜ | 待用户装机后 logcat |
| T-FLOW | 流式→完成交接 key 闪跳（稳定 draftMessageId + AnimatedContent） | ⬜ | 归入渲染架构改造 T-R2 |
| T-LOCK | 消息锁定/关键剧情锚定（裁剪最高保留） | ⬜ | 批次2 余项 |
| T-GREET | 角色开场白（greeting 字段+新会话引导） | ⬜ | 批次2 余项 |
| T-OOC | 作者注释/防 OOC（间隔注入） | ⬜ | 批次2 余项 |
| T-WBHIT | 世界书/记忆/知识命中可视化（记录→Inspector 展示） | ⬜ | 批次2 余项 |
| T-MEMCAND | 记忆候选接线 PostTurnUpdater（提取+待确认列表） | ⬜ | 批次2 余项 |
| T-AVATAR | 角色头像展示（avatarUri→气泡头像） | ⬜ | 批次2 余项 |
| T-P2REST | P2 延后项：错误态/JSON转义/字段校验/范围控件/弹层滚动/身份跳变 | ⬜ | UI_FIX_PLAN [-] |
| T-P3REST | P3 延后项：统计图排序/空态组件/英文枚举/动效令牌消费/分页等 | ⬜ | 部分并入 T-VIS |
| T-VER | 真机验证积压（用户装机反馈闭环） | 🔶 | 每次 APK 交付后收集 |

## 3. 本次新增任务（总任务书）
### 3.1 研究（子代理并行，🔍 进行中）
| ID | 研究 | 产出 |
|---|---|---|
| R-AUDIT | ✅ 01-audit.md（12 差距带证据） | docs/research/01-audit.md |
| R-GPT | ✅ 02-chatgpt.md（22 借鉴+14 重设计） | docs/research/02-chatgpt.md |
| R-ST | ✅ 03-sillytavern.md（Top10+数据缺口 G1-G7） | docs/research/03-sillytavern.md |
| R-PROD | ✅ 04-products.md（8 产品+18 补充能力） | docs/research/04-products.md |
| R-RENDER | ✅ 05-rendering.md（一期 mikepenz 0.27.0 定案） | docs/research/05-rendering.md |
| R-FOLD | ✅ 06-folding.md（主代理自研，r-fold2 溢出未竟） | docs/research/06-folding.md |
| R-CONF | ✅ 07-settings-tools.md（四层+DDL+D1-D6） | docs/research/07-settings-tools.md |
| R-VIS | ✅ 08-visual.md（token 缺口 8 组+审查流程） | docs/research/08-visual.md |

### 3.2 实施状态（2026-12-27 11:00）
| ID | 任务 | 状态 |
|---|---|---|
| T-RENDER | 一期 ✅（mikepenz 0.27.0+GFM+高亮+链接+图片，0625）；二期 bettertext 待工具链升级 | 🔶 |
| T-FOLDSYS | F1 ✅ 自动折叠+复制本块+版本隔离（0645）；F2 ✅ 消息内搜索+跳转高亮（0930）；F3 JSON 结构化节点/F4 状态持久化 ⬜ | 🔶 |
| T-CONFARCH | 数据层 ✅ v10+v12；ParamResolver ✅ D1 修复（0715）；对话设置右侧面板 ✅（0750）；配置来源可视化 ⬜ | 🔶 |
| T-UNIMsg | 锚定菜单 ✅（0800）；AI 去气泡化 ✅（0800）；动作行 ✅；内容块专属操作/操作注册表 ⬜ | 🔶 |
| T-TOOLS | 搜索一期 ✅：服务管理+执行器+聊天注入+测试连接（0840，6 单测）；MCP/代码执行二期 ⬜（07 报告有设计） | 🔶 |
| T-VIS2 | 令牌批次 ✅（0825）；AI 去气泡 ✅；右侧面板 ✅；玻璃材质（前置：内容延伸到栏后）⬜；截图审查 ⬜（待视觉模型验证） | 🔶 |
| T-PERF | 历史分页 ✅（0900）；流式 100ms 节流 ✅（1100）；块级延迟解析/千条压测 ⬜ | 🔶 |
| T-A11Y | 触控目标 ✅（既有）；TalkBack/API26-34 矩阵 ⬜ | ⬜ |
| 批次2余项 | 头像 ✅/开场白 ✅/作者注释 ✅/锁定 ✅/命中可视化 ✅/记忆候选 ⬜ | 🔶 |
| S/P3 批次 | JSON 转义 ✅/枚举中文 ✅/统计三项 ✅/未闭合围栏 ✅/错误态兜底 ✅/消息动画 ✅/EmptyState 统一 ✅（1145） | ✅ |
| 视觉审查闭环 | 管线验证 ✅（Qwen4-35B-A3B 可读图）/列表页+聊天页+设置页审查 ✅/审查驱动修复：null 标题 ✅/列表密度 ✅/元信息去重 ✅/日期分隔 ✅/用户气泡浅底 ✅/检查点 ✅ | 🔶 |

## 4. 执行顺序
1. 🔍 研究波（8 子代理）→ 主代理汇总冲突 → 架构决策记录（docs/DECISIONS.md）
2. T-CONFARCH 数据层（Room v10 迁移设计，无损）→ T-RENDER/T-FOLDSYS（语义层+渲染）→ T-UNIMsg（交互）
3. T-TOOLS（先搜索服务闭环，MCP 设计分期）→ T-VIS2（贯穿进行）→ T-PERF（渲染稳定后）
4. 期间穿插：T-LOCK/T-GREET/T-OOC 等批次2余项、T-P2REST/T-P3REST
5. 每阶段：构建+单测+APK 交付；视觉验收用 ModelScope 视觉子代理截图审查
6. 最终：完整验收矩阵逐项核对，如实报告完成/未完成/阻塞

## 5. 验收红线
- 不得只交报告；不得 TODO/假数据/空按钮冒充完成
- 数据库迁移前备份 schema；迁移后跑全量单测+真机抽查
- 视觉不接受"编译通过=合格"；核心页面多轮截图审查（真实运行）
- 未完成事项必须给真实原因，不得静默丢弃
### 3.3 渲染全维度扩展（2026-12-27 双子代理调研落任务：r-research-formats + r-research-html）

**已落地（1900 版）**：表格默认模板设置可调（边框/颜色/字号/表头）+ 单元格内联渲染（粗斜删码链/JSON 等宽/[color=X]+font+span 颜色指令）+ 表格图片保存同步模板。

| ID | 任务 | 优先级 | 方案 | 量 |
|---|---|---|---|---|
| R-1 | 内联颜色指令全局化（现在仅表格单元格生效；普通文本需内联管道或 HTML 白名单） | P0 | 自研正则+span（调研推荐：自定义标记为主+受限 HTML 为辅，SillyTavern 白名单策略） | S |
| R-2 | JSON 可折叠树视图（RP 卡牌/状态栏刚需） | P0 | 自研 Compose LazyColumn 树+kotlinx.serialization | M |
| R-3 | 表格 colspan/rowspan/单元格内换行（RP 状态面板） | P0 | 扩展自研表格模型（cellspan 字段）+`<br>` 解析 | M |
| R-3a | ✅ 已落地（1930）：用户表格排版规范全量实现——TableLayoutEngine 共用引擎（列宽 word-safe ≤15 字母英文单词/数字列自动右对齐/正文段落分类 justify/表头永不拉伸/行高 1.8/内边距 12×10/顶对齐可设置）；屏上 TextAlign.Justify 引擎级 + 图片导出逐词/逐字分配；设置加水平（左/中/右/正文两端）垂直（顶/中/底）对齐；规范存档 docs/research/11-table-typography-spec.md | P0 | — | ✅ |
| R-4 | LaTeX 行内+块级（咒语/契约公式高频） | P1 | WebView(KaTeX 离线打包) M / 自研轻量 L；流式未闭合 `$` 按纯文本 | M/L |
| R-5 | HTML 受限富文本 v1（静态 HTML+CSS 颜色，AI 写什么颜色就是什么颜色） | P1 | WebView 沙箱：loadDataWithBaseURL+WebViewAssetLoader；Jsoup 剥 script/on*；禁 JS；高度桥（ResizeObserver→Compose state）；主题 CSS 变量注入（禁算法深色——会改 AI 显式颜色） | M |
| R-6 | emoji 短代码 :smile: | P1 | 自研映射表（~1500 常用内嵌） | S |
| R-7 | 高亮 ==text== / 上下标 x^2^ H~2~O | P1 | 自研正则→Background/baseline span | S |
| R-8 | SVG 渲染（AI 自绘图标/头像框） | P1 | AndroidSVG 移植或 Coil+SVG decoder | M |
| R-9 | 任务列表 - [ ] 可勾选 | P1 | 自研前缀解析+checkbox | S |
| R-10 | mermaid 图表 | P2 | WebView+mermaid.js(~1MB) 或文字流程图降级 | L |
| R-11 | 脚注/GitHub alerts/kbd/CSV→表格 | P2 | 各自研 | S~M |
| R-12 | HTML v2：JS+3D 场景（three.js/WebGL） | P2 | JS 沙箱加固（网络白名单/CSP/隔离存储/桥仅基本类型）+three.js 本地化（CDN 拦截重定向到 assets）+WebGL2 运行时探测降级+生命周期管理（离屏暂停/renderProcessGone 恢复） | M/L |

**架构原则（调研共识）**：①块级渲染器插件化（识别 fence/标签→分发渲染器，避免每加格式改主流程）②流式安全：富格式只在「块完整」时升级渲染，流式中显示降级形态③WebView 实例池复用（LaTeX/HTML/mermaid 共用离屏渲染缓存）④竞品对标：SillyTavern（markdown+LaTeX+受限 HTML 白名单+mermaid）已验证组合可行。

**流式安全细则**：LaTeX `$` 奇偶检测；HTML/SVG/mermaid 块级原子化（攒到闭合再渲染）；[color=] 未闭合按字面量；表格按行 diff 防每 token 重建。

### 3.4 画布（Artifacts）——设计定稿 2026-12-27，详见 docs/CANVAS_DESIGN.md

双子代理调研整合（产品形态 + 技术架构）。核心决策：全屏 Navigation 路由（非 Dialog/Sheet）；RenderMode 透传现有渲染管线（聊天流零迁移）；LazyColumn 分块懒加载；版本联动跟随活跃版本；canvas_bookmarks 新表（Room v13）。

| ID | 任务 | 期 | 规模 |
|---|---|---|---|
| T1 | 画布路由+入口（动作行/长按菜单） | v1 | S |
| T2 | RenderMode 透传+FoldParser 阈值配置化（先验证 mikepenz 可配置性） | v1 | M |
| T3 | 画布页骨架（顶栏/版本 chip/字号/LazyColumn 分块/底部工具栏） | v1 | M |
| T4 | MarkdownTable 画布模式（全宽+横滚+字号档） | v1 | S |
| T5 | 代码卡画布特化（行号/换行/字号） | v1 | S |
| T6 | 版本联动（活跃版本跟随+新版本提示+版本列表） | v1 | M |
| T7 | canvas_bookmarks 表（v13 迁移）+收藏列表页 | v2 | M |
| T8 | 导出 Markdown/txt | v2 | S |
| T9 | 图片缩放平移 | v2 | M |
| T10 | 阅读模式字号/行距持久化 | v2 | S |
| T11 | 自动检测建议 chip | v2 | S |
| T12 | HTML 画布 Tab（WebView，对接 R-5） | v3 | M/L |
| T13 | 3D/three.js（对接 R-12） | v3 | L |
| T14 | PNG/PDF 离屏导出 | v3 | L |

依赖：T1→T2→T3→(T4/T5/T6 并行)→v2→v3。明确不做：公开画廊/协作/行内选中改稿。

### 3.5 图表/卡片渲染 + 画布进展（2026-12-27 晚）

**已落地（2100/2115 版）**：
- ✅ 图表渲染：```chart 围栏 JSON 规范（type: line/bar/pie/donut，支持中文别名；categories+series[name,values]；values/data 键兼容）→ 原生 Compose Canvas（网格/Y 轴刻度/X 轴跳步标签/分组柱/折线数据点/饼图百分比标签/环心总量/图例）；JSON 非法降级代码块。测试间 +4 图表样本。
- ✅ 链接预览卡：独立 URL 行（FoldParser Kind.LINK）→ 域名卡片点按开浏览器；行内 URL 仍走 mikepenz autolink。元数据抓取（标题/描述）= v2。
- ✅ 交付文件卡：```file 围栏 JSON（name/type/size/desc/uri）→ 类型图标+名称+元信息+可选打开按钮。测试间 +2 样本。
- ✅ 画布 T1（2115）：Routes.canvas(convId,messageId) 全屏路由 + 动作行「画布」chip + 长按菜单「在画布中打开」+ CanvasScreen（活跃版本内容完整滚动渲染）。**待做 T2-T6**（RenderMode 不折叠/分块懒加载+工具栏/表格代码特化/版本切换）。
- ✅ 单测 140（+5 图表分类测试 ChartFoldTest）。
- ⚠️ 编译陷阱记录：kotlin.math.cos/sin 在本项目上下文 Float/Double 入参均触发重载推断失败——图表三角一律 java.lang.Math + 纯 Double 算术（ChartBlock 已注释）。
- 📋 新任务 R-13：提示词模块教 AI 输出 ```chart/```file 规范（否则 AI 不知道何时用；S，等画布 T2 后做）。

### 3.6 规范文档库（docs/specs/）

用户陆续提供的外部规范文档，存档于 docs/specs/（原文照存+存档头）：
- 01-chatgpt-native-output-v1.0.md——ChatGPT 风格原生内容输出规范（20 PART：JSX 组件/属性 Schema/图表数据协议/JS 表达式与受限运行时/数据绑定/流式增量解析/安全降级）。后续 RoleplayAI 原生渲染器（组件树渲染、交互组件、图表协议对齐）的实现依据。

### 3.7 源码复核发现处置（GPT-6.3-Astra 审计 06_SOURCE_EVIDENCE_RECONCILIATION，2026-12-28）

审计文档：docs/specs/phase2-architecture-v0.2/06_SOURCE_EVIDENCE_RECONCILIATION.md（9 项发现，逐项核对全部成立）。

| 项 | 问题 | 处置 |
|---|---|---|
| E-01 | PostTurnUpdater 输入缺本轮回复 | ✅ 已修（0445）：history + 本轮 assistant 最终回复 |
| E-05 | CtxDebug 日志落对话正文（隐私） | ✅ 已修（0445）：只记角色/字数元数据 |
| E-06 | 搜索 timeoutMs 未生效/无响应大小上限 | ✅ 已修（0445）：Call 级超时（3s-120s 夹取）+ 2MB 流式上限超限中止 |
| E-08 | 删会话不清理 prompt_builds（含完整请求正文） | ✅ 已修（0445）：同事务级联删除 |
| E-09 | 生成中切分支竞态（appendMessage 写时重读 activeBranch） | 🔜 待修（M）：GenerationContext 快照 branchId，全部落库路径显式传参+并发测试 |
| E-07 | 搜索仅 https 前缀防 SSRF | 🔜 待修（M）：host 校验（loopback/私网/link-local/云元数据拦截）+重定向校验；**产品权衡待定**：局域网自建搜索后端（SearXNG）默认拦截 vs 服务编辑页加「允许内网地址」显式开关——倾向后者 |
| E-04 | 预算未计入 userPrefix/Suffix | 🔜 待修（S-M）：预算计算纳入 prefix/suffix，Inspector 写最终估算 |
| E-02 | Agent memoryScopeJson 未接线、ownerOnly 未实现 | 🔜 待修（M）：先定义 ownerOnly 语义（owner 匹配 vs Agent 私有），群聊/单聊构建传 scope，隔离测试 |
| E-03 | 纯状态条件的世界书条目无法独立触发 | 🔜 待修（M）：激活逻辑区分「触发器」（always/keyword/regex/state/minMessages 可独立）与「附加条件」，AND/OR 显式化 |

**采纳审计 §4 状态校准**：功能状态表改用六字段（source_present / runtime_wired / unit_tested / device_tested / security_reviewed / evidence+known_gap），本表后续更新遵循；不再单写「完成」。

## 3.8 统一任务总账（2026-12-28，总指令§11 历史继承 + 四份子代理研究整合）

> 本节为唯一研发队列。状态词汇：未开始/已研究/已规划/开发中/部分实现/已实现未验证/已完成并验证/阻塞/已取消。
> 六字段校准（审计§4 采纳）：source_present / runtime_wired / unit_tested / device_tested / security_reviewed / evidence。

### A. W0 正确性风险（Phase2 路线图继承，§12.1.7 不得推迟）
| ID | 项 | 状态 | 证据/备注 |
|---|---|---|---|
| W0-01 | 分支竞态（=E-09） | 原写入快照已验证（0515，147 测），AR-23 补读侧 | 保留 genBranchId×3、runAgentRound conv、InsertDelete/RegenerateUseCase 的 branchId 和 BranchRaceTest×4。#44：不涵盖流式归属、检查点共享在写版、不同 VM 的互斥，见 AR-136～138。#48：分支快照不冻结分支内每行的版次，AR-141。#68 [一段文字](research/review07/w0-01/README.md)：检查点另改不动主线指针，版本集合仍共享；现版编辑、切版和会话导出不替代独立稿。#72 [受理与捕获](research/review07/draft-receipt/README.md#L7-L29)：新问在事务里才取分支，排队期间切走可改变整问去向。 |
| W0-02 | PostTurnUpdater 输入（=E-01） | 原补齐终答已验证（0445），不代表限定用途 | history+本轮 assistant 回复。#64 [合成提取](research/review07/w0-09/auto.md)均含问题和终答，但同一请求还可带其他会话的状态、他人记忆与画像等，停用后晚到也可写。联 AR-51/90；无真实外发实证。 |
| W0-05 | prompt_builds 删除清理（=E-08） | 部分完成 | 删除侧历史批已修，默认 finalMessagesJson 写摘要；#25 JVM 核实 modulesJson 仍存记忆摘录，且随 v3 导出。见 AR-52；来源、旧记录及备份闭环仍待查。 |
| W0-06 | 诊断日志正文（=E-05） | 历史 CtxDebug 批已验证（0445） | 该处只记 role/字数。#45 限定：不涵盖错误回显、构建明细、工具步骤与备份，见 AR-52/58/84/135。 |
| W0-08 | 搜索超时（=E-06） | 历史超时与读取上限已修；**接收者与停止联验未过** | SearchTool:119–124,283–285 和 WebFetch:71 已用 consumeCancellable。#66 [四种去向](research/review07/w0-08/README.md)：自配三路合成响应读取中取消协程，Call 都取消且关闭响应；手动取消回调未停。42 例主项 18 合、24 不合，凭据只核静态。非传输或设备实证。联 AR-95/96、130～133。 |
| W0-09 | REPLACE/CASCADE 审计（=D7） | **重开 P0** | #25 已核 v14 全部 10 个级联父表与 4 唯一索引，见 AR-40/41、48/49 和相邻 AR-50。#50：只保子行不能保证旧图与另一次保存；旧编辑遇已删对象不能转新建（AR-142）。#62 [恢复确认](research/review07/w0-09/README.md)：31 例中 19 不合。#63 [手动保存](research/review07/w0-09/edits.md)：提交间可见不一致，故障后重存也会漏记或重记。联 AR-91/53。#64 [自动维护](research/review07/w0-09/auto.md)：75 例终库 36 符合，全判据仅 9 符合。#67 [头像](research/review07/w0-09/portrait.md)：26 例数据判据 9 合；库回滚仍可能换图。原方法与 KSP DAO 到替代驱动；未修，Android 驱动、全量编解码、文件与崩溃一致性另验。 |
| W0-03 | Agent memoryScope/ownerOnly（=E-02） | 历史读侧限定通过（07:22，范围/严格/默认 3 测）；**跨用途与在途撤销未过** | runAgentRound 已传 memoryScopeJson 与 agentId；严格=无主+自己，默认=无主+角色+自己。#34 校正：管理页可新建无主全局手记；普通单聊可写会话内无主或首角色条。#65 [逐次收体](research/review07/w0-03/README.md) 83 例 35 合、48 不合；过期手记从提取直查消失，历史副本仍可转交。联 AR-51、65、85～92、114、147；写侧 Agent 归属仍是 W2 前置，D11 不改。 |
| W0-04 | 预算漏算 prefix/suffix（=E-04） | **最终预算和目标重开 P0，见 AR-117** | 历史修正（0530，156 测，PromptBudgetTest×5）保留：计入尾部 user 附加和固定开销，重新估算。#38 核裁剪前后尾项可能不同；无锁无预设的拼接也可使最终估算超限。#60 [独立夹具](research/review07/w0-04/README.md)：RP 文本 128 格，48 通过、72 不合、8 留稿待证；不是新增应用测数。待授权修复及扩路。 |
| W0-07 | SSRF（=E-07） | ✅ 已完成并验证（0530，SsrfGuardTest×4）——validatePublicUrl（DNS 全记录校验：loopback/私网/link-local/组播/ULA fc00::7（含 fd00:ec2::254）/CGNAT 100.64/10（含阿里元数据）/0-8）+手动重定向逐跳复验（≤3 跳）；残余：DNS TOCTOU（IP pinning 未做，代码注释在案）；局域网开关随 v13 |
| W0-10 | tool_runs 生命周期 | 历史 0545 批 ×8 绿（164 测基线），实际生命周期未过 | ToolRunRecorder 路径与容错、搜索注入+服务测试、启动清扫；AR-28 补手动会话归属和线程。#43 校正：AR-132/135，点击取消与协程取消不等价，记录失败仍可暂存。#66 [本机收词](research/review07/w0-08/README.md#L26-L34)：23 条 running 已有结束时间，重开成功 17、失败 2、取消 4。自主步骤另见 AR-105，真机待验。 |
| W0-11 | parallel 伪装 | ✅ 已完成并验证（0540）——**核验修正**：UI 策略选择器仅 fixed/轮流/随机/导演 四项，parallel 根本不可达（仅备份导入可触）；修复=Orchestrator 注释诚实化（标明当前串行现状+W2 预留契约）；真并发归 W2/A-3 |
| W0-12 | 取消/连接复用 | 历史单调用与复用通过；**停止后新业务尝试重开 P0，AR-73** | 06:58 批 ProviderCancelTest ×4：真实 OkHttp Call 取消语义/activeCall 清空/幂等/连接池共享 assertSame（defaultClient 派生自同一 baseClient）；stopGeneration+onCleared 双桥接在位。#61 [独立夹具](research/review07/w0-12/README.md)：四协议 503 退避中止后都可同站重试。构造、执行、旧轮写回和主动新发分验。#45 限定仍在：不保证跨 VM 互斥，不将离页当停止；联验 AR-77/79/132/136～139。 |
| W0-13 | 附件/图片安全 | 历史路径专项通过，非输入与交付验收 | 0645 批 UriGuard：file:///裸路径限应用私有沙箱（canonical 包含判定），data/http/content 另走相应处理；RichImage 加载+点开双收口；AvatarImage 越界回落首字母；死代码 MarkdownText.kt 删除（decodeSampled 迁至 RichMarkdown）；UriGuardTest×5。#45 限定：不能代证来源身份、外取许可、裁片范围、协议附件、重开读权与整页资源预算。联验 AR-4/39/72/120～123/127～129。 |
| W0-14 | 状态文档单一源 | ✅ 本轮收尾（STATUS.md 已废止指向本表；PROJECT_STATE.md 为恢复文档） |

### B. 用户直接要求（历史继承）
| 项 | 状态 |
|---|---|
| 表格排版规范 14 条（research/11） | 🔶 既有排版与 AR-36b2 的导出换行及显式左对齐已接，未逐条通过真机视觉验收（尤其是短英文词与前文能否同排、不同设备字距和字体）；colSpan/rowSpan 见 N-1 的限制。 |
| 图表/卡片渲染+测试间样本 | ✅ 已实现（2100/2130）；**协议对齐规范 chartType/xKey 行式**→N-4 |
| 画布 v0.1（T1） | ✅（2115）限入口与整页阅读；#75 [初读与重挂](research/review07/canvas-reply/README.md)不是固定版或持续跟随。T2-T6 排队，建议先分定版与在途再扩动作。 |
| 孤儿 AI 回复修复（8 条） | ⏸ 待用户答复（修/弃），不催。历史数量不是当前检测结果。#74 [AR-149](research/review07/middle-reply/README.md#L57-L63)：禁止拿全库“修复”代替逐条辨认，不动真库。 |
| 消息操作直觉例子 | ⏸ 待用户答复 |

### C. 原生渲染体系（specs/01 规范落地，native-render 报告设计）

> #31 [范围纠偏](research/review07/12-route.md)：下方 N-2、N-3 历史「全清」只读作当批子集。`chart` 围栏能解析行式数据，不等于 PART 7 `<Chart>` 标签可用，更不等于 R-10 Mermaid 已做。PART 8 视频、图片组轮播操作、PART 12 文件导航与跨路由来源、PART 13 代码与独立稿件仍有缺口；以真实入口及证据分级为准。

| ID | 任务 | 期 | 量 |
|---|---|---|---|
| N-0 | JsxScanner 扫描层（纯 Kotlin，token 流，未闭合按字面量=流式安全，注册表外标签降级文本） | v1 | M ✅ **已完成并验证（2026-12-29 05:00，ba76b42）**——domain/rendering/JsxScanner.kt：Text/Element/ElementClose/Expression 扁平 token 流（带 start/end 原串下标供 N-5 派生身份）；属性三形态（静态/{表达式}/裸属性）+花括号配对字符串感知；未闭合一律降级字面（无状态可随流重扫）；JsxTagClassifier 注入判定（N-1 接注册表）；`<escape>` 保留组件；测试 ×24（规范原文锚点+无损还原+流式前缀稳定），362 测全绿 |
| N-1 | 组件注册表+Schema 校验+静态组件子集（badge/card/row/col/text/title/caption/divider/list/table）+FoldParser Kind.J 融合+表格 colSpan/rowSpan（=R-3） | v1 | ✅ **已完成并验证（2026-12-29 06:50）**——N-1a（1348e0a，×29）：ComponentRegistry（PART 4/5/6 全量白名单+renderableV1 对账 14 件）+ComponentTreeBuilder（PART 18 降级全落地）。N-1b（362057c，×23）：FoldParser Kind.JSX 块检测（平衡累积，吞行前查平衡）+NativeComponents 14 件 Compose 渲染（语义色/4pt 间距/横滚/降级如实）+JsxTableGridModel（colSpan 权重对齐完整；rowSpan 锚点+占位，垂直合并无缝绘制如实登记待 foundation-table）。**414 测全绿**；Compose 渲染真机目检列设备清单（065056 APK） |
| N-2 | chart 协议对齐（行式 chartType/xKey/data→列式映射+scatter/band/横条/compact）（=R-10 部分） | v2 | ✅ **已完成并验证（2026-12-29 07:58，dd01190）——N-2 全清**：N-2a 协议模型（ChartRowParser，×20，70519ed）+ 增量 1 接线+可空值模型（缺失→null 不置 0/断线/空柱/饼跳过/负数轴基线，×16，ecd26ec）+ 2a compact（万/亿/K+舍入进位）+轴字段全链+饼图 bug 修复（×10，34e73da）+ 2b scatter 散点（数值双轴）+band 区间带（×6，9c98117）+ 2c 横条转置（layout=vertical，+2，dd01190）——**全程 ×54 测试，468 测全绿**。降级面收敛为 7.8 未知类型/无数据；xAxisScale=log 未实现如实登记。真机目检列设备清单（075805 APK：全图表型+JSX 组件+W2 搜索） |
| N-3 | 图片组（carousel/bento）+引用组件（Cite/FileNavList/Link 对齐 FileBlock/LinkPreviewCard） | v2 | M 🔶 **N-3a ✅（5c8189e，×4）+ N-3c ✅（10425bd，×3）+ N-3d ✅（2026-12-29 08:41，0e75538，×3，478 全绿）**——N-3a：async-image 静态 src 渲染（复用 RichImage 管线无需 Coil）。N-3c：PART 12 引用组件呈现端五件（link/cite/codecite/filecite/filenavlist 对齐 FileBlock/LinkPreviewCard；Entity/FollowUp 降级不注册）。N-3d：async-image-group 图片组（bento-four=2×2/bento-six=3×2 网格+尾行补位；carousel/缺省=只读轮播首图+指示点，交互=锚定库就绪后；子项兼容 carousel-item 包裹；JsxImage cellMode fillMaxSize+Crop）。**N-3b 进度**：设计 ✅（ca4a06f，specs/04）+ **N-3b-1 ✅（fd1778e，×12，490 全绿）**：v14 双表（citations+bindings，14.json KSP 验证）+CitationRegistry（register 钩子逐项容错/lookup=PART 12 校验源+N-4 声明表入口）+ToolResult.resourcesJson 契约（默认 null 零行为变化）+SearchToolRegistry 填充+编排器钩子（round=toolCallCount 全关联）。**N-3b-2 ✅（b96756a，×5）**：ref 校验闭环（deriveCitationId 共享派生+搜索结果内嵌 [ref:id]+渲染侧 LocalCitationLookup 校验）+图片 src SSRF 收口（validateImageUrl，消息图片既有缺口关闭）。**N-3b-3 ✅（1b74556，×17，512 全绿）**：image_search 工具（ImageSearch 领域件+Bing /images/async 端点 m= JSON 解析实证+imageProviders 扩展+ref 内嵌+kind=image 登记闭环——全链路 image_search→citations→ref→async-image 渲染）。**✅ N-3 全清**（3a/3b-1/3b-2/3b-3/3c/3d=PART 7/8/12 渲染面全交付） |
| N-4 | 表达式子集（{a?b:c}/{#if}/{#each}/路径引用，自研词法+求值——**不引 QuickJS**，native-render 报告结论）+交互控件状态接线 | v3 | M/L 🔶 **设计 ✅（09e627e，specs/05：文法+默认拒绝求值+MessageScope+控件十件 M3 映射+绑定路径+八原则验收面+分期 4-1~4-4+决策 D-N4-1~6）+ N-4-1a ✅（2026-12-29 09:35，64783b6，×16，528 全绿）**：表达式词法+AST+求值器——递归下降（优先级层级）+函数调用语法错误拒绝+EvalScope 默认拒绝（未注入=Err→字面量降级）+JS-lite 值语义如实登记（类型相等无隐式转换/操作数返回逻辑/除零 Err）+规范原文锚点三例。**N-4-1b/1c ✅（2026-12-29 09:55，774f13b，×20，548 全绿）**：点路径引用（词法路径段+resolvePath JSON/Map/List 三形态+缺失/越界/标量取段诚实 Err+Number 宽容+NULL 归一）+块指令处理器（静态配对 {#if}/{:else if}/{:else}/{#each as item,i}，孤立→字面，未闭合→逐层 Degraded；resolveIf/resolveEach 解析期；ChildScope 注入遮蔽）+渲染接线（NativeJsxBlock exprScope+LocalExprScope CompositionLocal+renderParts 四态+内联 Expr 求值 Ok=结果文本/Err=字面量回退）。**N-4-2 ✅（2026-12-29 19:44 入档，6d85190，×8，556 全绿；已实现+单测通过+真机待验）**：MessageScope（mutableStateMapOf+ExprEvalScope 适配+初值不写回）+首批六控件注册/渲染/受控接线（button/checkbox/input/textarea/segmented-control/slider，A3 白名单对账，无 scope=禁用态诚实纪律）+表达式数组/对象字面量（畸形降级；字面量下标 v1 不支持如实登记）；前会话实现 17:23 验证，新主代理复核入档。**表单批 ✅（2026-12-30 03:19，specs/05 §7，585 全绿）**：form 容器渲染+submit 白名单本地动作（AR-1 唯一例外）+collectFormValues 纯函数值收集+formatFormSummary+回填输入框桥（不自动发送）+测试 ×5——4-3 的 form 最小提交提前完成。**现行拆分与验收状态见下列 N-4-3a～d、N-4-4；N-4 仍未全清。** |
| N-4-3a | 单选组 radio-group / radio（specs/01 §9.6，specs/05 §10） | v3 | 🔶 #16 代码与 JVM 批通过。9+4 属性、直属约束、1～100 个静态项；组键唯一，显示、表达式、事件、原树回填复用选项域；失效旧值不读不填，禁用/循环/未发布及离散旧事件拒绝。另堵只读外层容器内表单回填初值；测试间增加隔离样本。`bash-c31f1e098a374891` 离线禁缓存全量 83 套 **876 测**零错败跳，assembleDebug 成功；新增 RadioGroupTest 17、ComponentRegistryTest 1。设备待 specs/03，不等于 §9.12 全控件已验。 |
| N-4-3b | select（§9.7）与分段选项值域共用（AR-38） | v3 | 🔶 #17 代码与 JVM 批通过。17 属性登记、原生下拉与分段、清除/未选/失效区分、类型及离散权限、原树投影与测试间联动样本。align、side、icon、size、variant 仅登记；设备菜单、回收和真实草稿待 specs/03。`bash-0d8c29fd97614fc0` 离线禁缓存 84 套 **894 测**零错败跳（OptionFieldsTest 17 + ComponentRegistryTest 1），assembleDebug 成功。边界见 specs/05 §11。 |
| N-4-3c | date-picker（§9.10） | v3 | 🔶 #20 代码与 JVM 批通过。16 属性无 name，align、side、size、variant 仅登记。M3 原生日历、严格静态日期、1900～2100 闭区间与 UTC 零点往返；弹层独立授权、清空、失效重选、别名与原树回填、隔离测试间样本。`bash-b81c0206f60c4862` 离线禁缓存 86 套 **914 测**零错败跳（DateDomainTest 4、DateFieldTest 15 含实际 M3 状态、ComponentRegistryTest +1），assembleDebug 成功。见 specs/05 §12；实机时区、弹层、回收与草稿待 specs/03。 |
| N-4-3d | form（§9.11）与八原则（§9.12）全控件对账 | v3 | 🔶 #21 本地代码与 JVM 批通过。29 属性登记（布局只实现固定纵排）、32 个 v1 标签；标量声明与实际值同源，checked=false / 空串优先，事件分型、历史与别名、加载和重复声明、按钮所属与过期实例复核；同步手动追加，移除 VM 单槽。十例先红后绿。`bash-f4455012819d4ee0` 离线禁缓存 87 套 **929 测**零错败跳（FormContractTest 14、ComponentRegistryTest +1），assembleDebug 成功。八原则对账见 specs/05 §13，样本「组件 · 本地行程表单」。未执行模型回调或外部动作，未实现 DIL；焦点、键盘、回收、手势、聊天回填及性能待 specs/03 设备验收。 |
| N-4-4 | 绑定来源与字段契约（PART 11、AR-6） | v3 | 🔄 已拆成以下三批。a 来源、b 字段批通过本地测试。实际声明与展示仍待 c，不等于绑定可用于展示或交互。 |
| N-4-4a | 版本收据与精确查找（AR-6） | v3 | 🔶 #22 写侧接入生产 W2，后台查询接入 DI，无渲染调用。成功版本冻结完整 run / tool_call、会话、消息、版本、智能体与发言角色。事务查重和归属验证，拒绝旧版反推；结果分态见 specs/05 §14。`bash-57f58360865d4c18` 禁缓存离线全量 88 套 **946 测**零错败跳（VersionBindingsTest 16、AgentReplyTest +1），assembleDebug 成功。宿主 SQLite 按 v14 实际表与四条 DAO SQL 核验通过，设备与备份恢复待 specs/03 T4d。 |
| N-4-4b | 资源形状、字段投影与路径契约 | v3 | 🔶 #23 代码与 JVM 批通过。Room 限制进入游标的载荷，超限区别失配；`Matched.projection` 不公开原文。按完整工具名限制两种搜索数组、静态下标与显示用途；§11.3～5 仅独立验契约，商家评分不透明。无模型声明或展示。`bash-54c03e2562d94d6d` 离线禁缓存全量 89 套 **963 测**零错败跳（BindingProjectionTest 15、VersionBindingsTest +1、SearchToolRegistryTest +1），assembleDebug 成功。宿主 SQLite 与 KSP 生成代码另核，见 specs/05 §15；设备待 specs/03 T4e。 |
| N-4-4c | 模型可见声明、后台加载和展示接线 | v3 | 已预查，分三步，详 specs/05 §15.4。不得把已有 bindingV1 或 PART 12 引用当成已声明字段。 |
| N-4-4c1 | 声明计划、版本化收据与工具回填一致性 | v3 | #27 [四协议与七探针复评](research/review07/08-wire.md)完成，**工程未开**；保留为 N-4 下个工程节点，保护问题先行，授权另核。先在独立环境验证结构化完整项计划与逐请求实际关联两道门。登记成功后才可声明，核用途、同名、失败、重试、整批与累计预算、旧收据及内容替换失效；AR-56/57/58。不得诱导模型输出未支持语法。 |
| N-4-4c2 | 后台加载和版本快照 | v3 | 待 c1。只按页面与精确版本所需的根有界加载，核声明与投影交集、预算、取消、失败重试、重开、切版和旧页到达顺序。不得按表达式查库。 |
| N-4-4c3 | 模型与只读展示同步开放 | v3 | 待 c2。核 §11.6、控件直接键与别名、循环遮蔽、纯文本消费和可见降级。不可注入 MessageScope 或通用求值器，不自动执行、上传、打开或发送。设备另验。 |
| N-5 | 流式门控、组件身份与状态 | v1 | 🔶 **N-5A 重开**：36a83d9/5bc690a/c1f3d16/2fb2173 为初版；bba4425 修复静态别名。恢复批修 AR-16/22/29③（见 specs/06 §8）；嵌套实例、动态表单/别名见 AR-26/31。**N-5B** 已接容量和删除清理，待设备验证；**N-5C** 身份和设备验收前不做持久化。最小本地回填已实现，不等于提交内容已验收。 |
| 降级决策 | LaTeX 短期原文（已决策）；Carousel/Popover/Reveal 无锚定库→后置；WritingBlock/Entity 依赖工具层→v3 后 | — | — |

### D. Agent 平台演进（agent-platform 报告）
| ID | 任务 | 期 | 量 |
|---|---|---|---|
| A-1 | W1 Runtime Contracts | ✅ 核心完成（07:50）——契约全类型落地（ModelEvent 五态/Tool 三件/ResolvedModelConfig/RunStatus 六态对齐 tool_runs/AgentRun/RunStep/ApprovalRequest/ArtifactRef）+ModelEventAdapter（Failed 先发后重抛）+FakeEventProvider（脚本化替身）+测试 ×7（含 W2 轮次骨架烟测三件套协同）；细节设计按台账要点重建（原报告未落盘） | W1 | M/L |
| A-2 | OpenAiCompat tool_calls 解析+群聊 usage 修复 | ✅ 已完成并验证（07:56）——parseSseLine tool_calls 片段提取+accumulateToolCalls 纯函数聚合（跨行拼接/多 index/残缺丢弃）；StreamResult.toolCalls+generateWithUsage（默认回退+覆写+parseNonStreamFull）；群聊成功路径统计从零到真实 usage+耗时+tps；Adapter ToolCallRequested 桥；测试 ×8 | W1 | S-M |
| A-3 | W2 Agent 闭环 | 🔶 batch-1 完成（07:59）——设计文档 specs/02+决策 D-R1（中断=failed 标记不新增态）；v13 纯增量迁移（agent_runs/run_steps+tool_runs 加列）+AgentRunDao 全套+启动清扫接线；RunStateMachine+测试×5；schema 13 KSP 验证。**W2 实施进行中**：✅ AgentRunUseCase 核心（×10）+FakeAgentRunDao ✅ 编排循环骨架 AgentLoopOrchestrator（×7：闸门/失败定格/节流桥/快照）；✅ 工具接入轮①②（协议序列化+web_search 真实工具+registry 优先+runId/stepId 关联，测试×13）；✅ ③VM 接线（opt-in 分支+取消桥+容器组装）④UI 工具状态行（P1-2 载体）⑤群聊接入+agent 编辑器开关（测试×2，基线 259）；🔜 真机验证轮（需用户装机） | W2 | L |
| A-4 | 分层重构前置 | ✅ 实质完成（09:05 收口决策）——第一步 GenerationContext（×5 测）+第二步 StreamSupervisor（×11 测）已实现原目标（W2 竞态防护类型化：快照绑定+流式机制纯化，Agent Runtime 不复演竞态模式）；第三步（VM 编排层大重构）**缓议**：无功能增益+无 UI 测试垫底风险高，W2 编排已在 domain/agent 独立成层（Orchestrator/UseCase/Registry 全可测）——god screen 剩余体量按「具体需求驱动再拆」原则挂起 | W1 前置 | M/L |
| A-5 | Orchestrator visibilityJson 缺失默认 seeAll=true（可见性隔离默认敞开）——收紧默认 | W2 | ✅ **已裁决（2026-12-29，D11）：维持默认 seeAll=true 不收紧**——visibleHistory 过滤的是会话历史非记忆（W0-03 仅覆盖记忆部分读侧，见 #34 校正）；群聊全可见是 RP/ChatGPT/ST 共同产品语义，收紧=功能回退。隔离能力=显式 per-agent 配置（seeRoles 读侧已支持，缺 UI），列后续 UI 批次 |
| A-6 | W4：Skills（2-3 天）/MCP HTTP 只读（3-5 天，**W0-07 前置**）/Hooks（1-2 天） | W4 | M |

> **#36 校正，不改 D11。** [按实际委托核验](research/review07/23-reviewer.md)：A-3 的 runId/stepId 在调用、步骤、登记间传递，未见自主搜索另写 `tool_runs`；启动清扫和续跑原语不等于可续任务。A-5 显式过滤仅在群聊逐人历史，`seeRoles` 匹配协议角色，不是按人物类型隔离。A-6 的工期为历史规划，不据此承诺上线；真实执行与资料转交要先有独立授权、接收者、结果和中止契约。

> **#69 校正 A-3：有运行、已存回信和本人采用分开验。** [核第二稿](research/review07/a-3/README.md)。不因运行成功就称委托已完成，不用工具开关换取任务记录。无工具也需要有独立的查证路径。保留 AR-3、5、10、W0-10 和 D11，未修。

### E. UX 改进 TOP10（chatgpt-app 报告，按感知度×成本）
U-1 流式光标闪烁 / U-2 思考块时序（完成自动收起+耗时）/ U-3 工具状态行+来源 chips / U-4 输入条 animateContentSize+发送停止形变 / U-5 代码块行号+展开 / U-6 应用内图片画廊（HorizontalPager）/ U-7 模型选择器 chip 化 / U-8 触感反馈覆盖 / U-9 空态建议 chips / U-10 转场+回底按钮打磨——**均 S-M，随 UI 批次排期**（复刻甄别结论：不 fork 薄壳客户端，按官方公开行为 Compose 自建）。

> #45 校准：上行是历史候选，不据旧排序直接施工。**U-4 停止原位变发送不推荐**，联查 AR-139；U-1/2/3/7/8/9/10 先比[正文、整页、留行与动效的独立收益](research/review07/40-direction.md)。U-5/6 先保所见版、源文及取用范围。与旧决策冲突处只作研究建议，保留原记录。

### F. 竞品/产品研究待整合
- phase2-gap 建议#8：IA 迁移渐进化（先加智能体/工作区入口，RP 资源降级分组）——W3 Project 波次时做原型验证。
- 04§8 18 张新表分批（见 A-3）。
- 能力声明 capability_source 字段（provider 声明/手动/探测/推断四态，推断降为低可信 fallback）——W1 顺带。

### H. 07 产品重审与历史工程统一排程（#59，2027-01-01 18:15:33 +0800，核交付前应用和工作树时）

旧 §4、U-1～10 和既有视觉/产品决策是可质疑的输入，不是验收答案。证据分 P 规划 / D 设计 / S 实现 / W 生产接线 / J 局部实验 / R 标明构建的实际运行；无 R 不能宣称体验已验证。保留 §3.8 六字段，另按 [首轮审计 §1](research/review07/01-evidence.md) 的十个问题逐场景判断。建议、权限、代码和验收分开记录。

| ID | 来源与状态 | 下一动作、依赖与退出依据 |
|---|---|---|
| R07-0 | 07 §一、二、十一及补充；**基线初查完成，非全域完成** | [首轮审计](research/review07/01-evidence.md)：18 路由，聊天七问、角色、备份与色彩样本；AR-40～47。JVM 和 SQL 可复现，真机、整库往返、体验仍缺。 |
| R07-1 | 07 §三、四、十及补充，**隔离审计批完成，非验收** | [恢复预检与拒绝条件](research/review07/03-recovery.md)、[角色/世界/后台请求](research/review07/04-identity.md)、[复现附录](research/review07/06-probes.md)；AR-48～55。明确授权后才另拆窄保护批。单卡往返、真实 Room 与配置切换、界面动态状态、真机可用性仍缺，待许可及可观察版本，不等用户才推进其他研究。 |
| R07-2 | 07 §五、六、九；**跨路由初查，非验收** | [四协议与固定稿件](research/review07/08-wire.md)、[探针](research/review07/09-wire-probes.md)：复评 c1 未实施，AR-56～59。[分格式、六出口和三份历史交付](research/review07/12-route.md)、[12 JVM 与 3 SQL 对照](research/review07/13-route-probes.md)：AR-37 提级、60～64。[同图两稿](research/review07/30-media.md)、[18 JVM 与宿主 SQL](research/review07/31-media-probes.md)：AR-39 补证、120～123。[文件与多模态](research/review07/34-parcel.md)、[13 JVM、静音字幕、合成稿与几何](research/review07/35-parcel-probes.md)：AR-127～129，缺件不能拼成另一句话。继续核原文范围、编辑/分享目的地、实际读回、媒体持久性、图表语义和预览成本。AR-55 提示预算不等于工具回填预算。 |
| R07-3 | 07 §五、九、十；**九批初查，非验收** | [资料问答](research/review07/14-document.md)、[11 例和宿主 SQL](research/review07/15-disclosure-probes.md)，AR-65～72。[去向与参数](research/review07/17-attempts.md)、[20 个路由与中断反例](research/review07/18-attempt-probes.md)，AR-73～84。[记忆和更正](research/review07/20-corrections.md)、[25 项 JVM × 宿主 SQL](research/review07/21-memory-probes.md)，AR-85～94。[智能体、群聊与任务](research/review07/23-reviewer.md)、[34 项 JVM](research/review07/24-reviewer-probes.md)，AR-95～106。[正则、宏、分层与协议](research/review07/28-layers.md)、[33 项 JVM，含 3 项补验](research/review07/29-layer-probes.md)，AR-114～119。[配图与工作区](research/review07/30-media.md)、[材料去向](research/review07/34-parcel.md)：分一次选择、一次请求、可读副本和可编辑稿；输入与交付未闭环。[工具与扩展](research/review07/36-handover.md)、[18 项 JVM、双库与五排法](research/review07/37-handover-probes.md)，AR-130～135；承接 W2/W4，先核执行后果，不以协议名称代验。[离开与回来](research/review07/38-away.md)、[17 项 JVM、宿主 SQL 与回程](research/review07/39-away-probes.md)，AR-136～140；观察、执行、留稿与结果分开。在途版不当检查点。缺实机生命周期、耗电、存储与内存成本。应用对照仅隔离合成，不用真工具或外部服务。 |
| R07-4 | 07 §三、七、八、十；**研究纳入 R07-16，审美和实机待验** | [首组](research/review07/02-mechanisms.md)、[第二组](research/review07/05-focus.md)、[四案](research/review07/07-proposals.md)、[固定稿件](research/review07/08-wire.md)。静态三批未获认可，原因未指明，不重发。#31 [字距](research/review07/11-spacing.html) 与 [代价](research/review07/11-spacing.md) 是预写文案。#32 [核读](research/review07/16-proofreading.md)、#33 [改址](research/review07/19-address.md)、#34 [复写校样](research/review07/22-proof.md) 测局部。#36 [折口](research/review07/25-fold.md) 联排任务进度与完整阅读；#37 [对页](research/review07/26-return.md) 比较跨页回程；#38～39 [校条](research/review07/28-layers.md) 分改稿、临时要求与长期规则，另分留空和重新排满、试算失效和草稿读权。#40 [按句取景](research/review07/30-media.md) 双主体几何合格仍可反义。#41 [跨页视觉](research/review07/32-light.md)、[8 项 JVM](research/review07/33-light-probes.md) 核库与配色、遮罩、返回和句位，分整页、定句、只动接缝。#42 [原处圈取与抽印清样](research/review07/34-parcel.md)：逐项范围、改口重叠、原句与稿件分别返回。#43 [核对不是交稿](research/review07/36-handover.md)：触点和焦点分验，核原句与交出一份不共用动作。#44 [回来不重做](research/review07/38-away.md)：编辑与受托的那一次分别接回，焦点不等于判断所需信息可见。非实际体验或审美认同；纳入综合路线，不密集发图。 |
| R07-5 | 07 §十一～十四，依赖前述证据；**研究决策、一次集中挑战与复核完成，非产品验收** | [入口与重开](research/review07/26-return.md)、[动效](research/review07/32-light.md)、[离开](research/review07/38-away.md) → [主报告](research/review07/40-direction.md)、[检索对照](research/review07/41-find.md)、[非文稿与排版反证](research/review07/42-countercheck.md)。问完可走；明确要继续的对象和确需决定的事才进续做。找原话按实际命中处，保留收拢选项。先排完整差别、能回原处，再试局部留行；不以钉在中线或固定双栏作全局风格。全新隔离归档 963 项与调试构建绿，另两项图表通过；分包一次失败原因未证。旧 AR-40～140 未修，无新增事故判断。获相应授权后 W0 保护优先；先核来源与封存→W3 最小本地稿与 W5 范围→W2 单委托真正闭环；不提前开 c1。 |
| R07-6 | 07 §三、八、十～十二与聊天补充；**回程与查字各一组隔离对照，非施工或真人验收** | [更正与改稿](research/review07/43-back.md)、[复现](research/review07/44-back-probes.md)。同一动作集合只换谈话或工作归组，均能从第八稿查第七稿回信、看更正、中途离开、回原选区；同名角色换线复现同一差异。保留最近编辑位置与这次查阅起点，不拿当前版倒推请求体（AR-141）。#70 [凭回信中的字查](research/review07/r07-6/README.md)，先只读原话，再决定要不要回原处；不把别版自动换成当前。先在讨论内直接接回，不给续做升一级。下一项能改变入口取舍的是真人独立找回与设备观察，不再堆模拟；未决委托与脱离讨论的工作仍要可达。 |
| R07-7 | 07 §四、九～十三，承接 W0-09、D7、AR-40/42/53；**一组保护反证完成，无业务改动** | [换图何时算数](research/review07/45-portrait.md)、[42 个库重开](research/review07/46-portrait-probes.md)。同址写可先伤原件；独立新图切换后仍可被另一次整行保存改回。只改名字别写头像，一次确认图和名则须同成同败。AR-142 另记已删对象。现版真实 Room、图片解码、失败与重建仍未验。获准范围内分开验“此路不删字段”和“可安全换图”，不再堆同型模拟，不扩大旧征询。 |
| R07-8 | 07 §三、十及聊天补充，承接 AR-44/46/139；**一组顶栏反证完成，无设备验收** | [认出是哪一场](research/review07/47-topbar.md)、[实调本版测量与放置](research/review07/48-topbar-probes.md)。只减一个入口仍可能丢锁；不把设置或可点标题的位置换成群聊启动。先试顶栏只查阅、发言另排，以稳定专位直达为对照。首用、三个报错和底部去向一起改才完整。终止横向模拟；未实测字形排版、手势、读屏或主观偏好。 |
| R07-9 | 07 §三、十及聊天补充第 5～7 点；**一组纵向取舍完成，非实机验收** | [不发我的字](research/review07/49-draft.md)、[实调列行与资料拦截](research/review07/50-draft-probes.md)。淘汰常驻加一行；先试去向与原因合写、按需核对发言、给停止专位，保留固定专位直达对照。低窗两种搜索可同时在，提示有位置而末位可以为零（AR-143）。终止列高模拟；需用原生窗口和人验清除、回程、选区、读屏与重复操作。 |
| R07-10 | 07 §三、四、七、八、十；**选稿取证与一组跨页反证完成，非审美或真机验收** | [三版均留](research/review07/51-choice.md)；两窗三版放大 2/6 句首在、整句越界，切外观 6/6 回顶。[票背上的第二句](research/review07/52-scene.md)：同名异线、同句异版、无图、无角色与失权另测。比较整页与留句后单改短线；放大返回 6/24 组动作换边，先保原句→解释→动作读序，不默认上插或运动。不继续堆同类窗口，不发内部件，选稿反馈不阻塞。 |
| R07-11 | 07 §五、六、八、九、十～十二；**一组取用粒度对照完成，非产品或设备验收** | [前提](research/review07/53-coverage.md) → [甲说的八点](research/review07/54-extract.md)、[九项复现](research/review07/55-extract-probes.md)。真调同版段落构造，指定端点，唯一字面命中也能指错。首路限明确封存版、指定单一自然段、连续未变换区间，先见实留字，不补取整块。补 AR-122，新增 AR-144。独立保留和回查资格分验。停切串模拟；须另验原生选择、缺件、换权、独立重开与导出读回。 |
| R07-12 | 07 §三、四、六～八、十；**图形和交互各一组完成，无真人或设备验收** | [几何和材质](research/review07/56-stage.md)十五组投影与二维相合，半透明六组露出遮挡部分，WebGL2 深度不过，WebGPU 未得适配器。[左名右印](research/review07/57-seats.md)及[复现](research/review07/57-seats.cjs)：两案都能核部位；试排和采用分开，撤销、失效、无图有对照。先取平剖，核构图再看坐席；无遮挡不等于认清。停止同型模拟。 |
| R07-13 | 07 聊天补充及 §三、五、六、八～十二；**一轮实际接线与局部实验、两种落点取舍完成，非应用端到端验收** | [案例](research/review07/58-turn.md)、[七项复现](research/review07/58-turn-probes.py)及[回程设计](research/review07/59-reading.md)、[离线脚本](research/review07/59-reading.cjs)。分查版、实际使用、重写候选与写回目标，分末项和末沿，分查变化与看结尾。补 AR-45/83/98/141，新增 AR-145/146。核多入口操作一致性和统计缺项，未测真实选择竞争、滚动、审美与读屏。 |
| R07-14 | 07 §三、五、九～十二及关键页；**去向与设置走查、局部反证及两案取舍完成** | [同一条成功统计，两种去向](research/review07/60-destination.md)、[十项复现](research/review07/60-destination-probes.py)、[清单和分面](research/review07/60-sheet.cjs)。补 AR-77/80/83/113，新增 AR-147。保留上次和下问对照，移出查阅途中的修改动作；无记录不倒推。非设备导航、旧账恢复、真实发送或真人验收。 |
| R07-15 | 07 §三～六、九、十及关键页；**联合走查与一组局部反证完成** | [一封信](research/review07/61-identity.md)、[三项与 SQL 复现](research/review07/61-identity-probes.py)。仅改未参演者更新时间，关系起点可变；旧档无会话仍改变本机旧话的导出署名与下问世界。比现档试排和另存人物，核卡片提案，不把 v3 局部映射当无损单卡或真实整库。补 AR-41/42/53/94/114，新增 AR-148。 |
| R07-16 | 07 全文及补充；**研究判断、审计、设计比较和规划可交付** | [主报告](research/review07/40-direction.md) §1～8。三版×内容、七项聊天问题及跨页、跨行业证据、Android 视觉交互取舍、十四域差距、投入与否决条件已对照原题。R07-4 概念与研究选型并入本次交付，真人审美等仍未验；缺原截图、本版装机、人和设备、真实服务及生产迁移。没有把静态稿、局部实证或历史工程记作现版验收。 |

**研究之后，接回 §A W0-04 / AR-117。** 依据[28 预算反例](research/review07/28-layers.md)、[29 复现](research/review07/29-layer-probes.md)与 [40 §6](research/review07/40-direction.md)。#60 [验收与边界](research/review07/w0-04/README.md)及[可运行入口](research/review07/w0-04/check.py)已建。以提交时的动作与原文为准，分别看适配前版号、协议体逐段文字、估算和实际调用；32 条件×四协议，独立判据非应用单测。现版严格验收不过，不关闭 AR-55/93/117/141。修后另验真实留稿、重试、换站、工具、非单人和 Android 线程与写回。

**§A W0-12 / AR-73，未修。** 从[首调用内停止](research/review07/17-attempts.md#L63-L78)和[工具分路](research/review07/23-reviewer.md#L50)接入。#61 [两次尝试之间停止](research/review07/w0-12/README.md)与[入口](research/review07/w0-12/check.py)：原 963 项外另核 132 格。72 未停对照符合；60 停止例中 40 再次执行共 48 次，16 工具流仅构造未执行，4 在读备用配置时停未新建。另问独立计数；不把同站重试和[在途停用备用站](research/review07/60-destination.md#L52-L54)混为一谈。未覆盖真实传输、销毁、后台、不同 VM 与注册同时停止。

**§A W0-09 / AR-41，未修。** 接[恢复 §2](research/review07/03-recovery.md#L56)、[人物与恢复](research/review07/61-identity.md#L32-L46)、[预览和确认](../app/src/main/java/ai/roleplay/ui/data/DataManageScreen.kt#L172-L225)。#62 [结果与边界](research/review07/w0-09/README.md)、[入口](research/review07/w0-09/check.py)：独立 31 例 12 过 19 不过。查原预览、取消、确认、二读及导入函数，Room KTX 和 KSP 到临时 SQLite，分执行尝试、事务结局和重开 DAO 联表读回。同长同数内容可变，二读完到事务前新添本地内容也可丢。真正实现需同时绑定输入和本机影响，核对与提交不能按地址各取一次；不以数量或外键干净验收。

**§A W0-09 / AR-48、49，联验 AR-91、53，未修。** 接[历史与自然键](research/review07/03-recovery.md#L30-L44)、[记忆编辑与图钉](../app/src/main/java/ai/roleplay/ui/memory/MemoryScreens.kt#L88-L133)、[世界状态保存](../app/src/main/java/ai/roleplay/ui/world/WorldScreens.kt#L159-L181)。#63 [手动保存反证与复跑](research/review07/w0-09/edits.md)、[入口](research/review07/w0-09/check.py) `--edits`。新连接查每次提交或回滚，重开对照全列与生成 DAO，无额外外层事务。第二笔失败后同稿重存：记忆正文在却缺事件，世界一次改值两份历史。已删/过期与同键创建须在写前区分。字段旧对象编辑未见入口，不与有接线的添加和开关混为一谈。

**§A W0-09 / AR-48、49 自动更新，联验 W0-02、AR-51、90、94、148，未修。** 接[最小输入](research/review07/04-identity.md#L47)、[旧替身](research/review07/21-memory-probes.md#L23)、[同名](research/review07/61-identity.md#L20)及[维护入口](../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L46-L239)。#64 [合成开关与重开](research/review07/w0-09/auto.md)、[入口](research/review07/w0-09/check.py) `--auto`。跟踪读到哪些 ID、离线收体、回包后判人、生成 DAO 和每次提交后另一连接所见、重开管理及下问。不能用返回数量代替读回。对照只允许在本场写；既有全局同键却能被改，下一会话可读，旧历史和此次新记都不在。提取接收者与材料范围要独立核定，写入时再查是否仍有权、仍是同一对象和版本。

**§A W0-03，联验 AR-65、85、114 及 AR-51、147，未修。** 从[资料](research/review07/14-document.md#L32-L39)、[记忆](research/review07/20-corrections.md)、[画像](research/review07/28-layers.md#L33-L37)、[组装](../app/src/main/java/ai/roleplay/domain/prompt/RoleplayPromptBuilder.kt#L56-L106)、[普通路径](../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L453-L503)及[绑定助手](../app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1298-L1314)接回。#65 [证据与边界](research/review07/w0-03/README.md)、[入口](research/review07/w0-03/gate.py)：用同一句的三种来源、首调用前和各次回包前的变更，分查标题、答复、提取与下一次实际尝试。绑定无普通回合后的提取。42 例在动作内变更，之后 54 次本机收体中 31 次仍带撤下的来源。改址或改手记还会让同一问跨两版；只冻结或只重读都不够。

**§A W0-08 联验 AR-95、130，兼顾 AR-96、131～133 与 W0-10，未修。** 从[自主与手动](research/review07/23-reviewer.md#L40-L51)、[三入口与设置](research/review07/36-handover.md#L20-L25)、[生产选站](../app/src/main/java/ai/roleplay/di/AppContainer.kt#L64-L86)、[保存](../app/src/main/java/ai/roleplay/ui/settings/ToolServicesScreen.kt#L280-L393)与[构造](../app/src/main/java/ai/roleplay/domain/tools/SearchTool.kt#L193-L220)接入。#66 [同名两站](research/review07/w0-08/README.md)、[入口](research/review07/w0-08/gate.py)：删 B 后手动仍用旧 B，测试拒绝，自主改用 A。已构造未建 Call 时停用 B 三路仍用，取消协程则三路均未建。无密钥离线合成，内置只到取页函数输入，凭据归属只看静态状态。没有设备、试连或用户记录。

**§A W0-09 / AR-40，联 AR-42、53、142 与 W0-13，未修。** 从[已有 42 库顺序实验](research/review07/45-portrait.md#L17-L45)、[复制与移除](../app/src/main/java/ai/roleplay/ui/characters/CharactersScreens.kt#L369-L414)与[保存](../app/src/main/java/ai/roleplay/ui/characters/CharactersScreens.kt#L96-L158)接入。#67 [头像与角色](research/review07/w0-09/portrait.md)、[独立入口](research/review07/w0-09/portrait.py)：26 例 9 合 17 不合。用合成 PNG、原回调段和生成 DAO，实际读写文件与重开。旧址被覆盖，读错和短 EOF 都留下坏图，只有后者提交并删两字段；普通改名遇旧规则重新启用，移除后空串与无图的编辑条件不同。主机解码不代替 [Android 显示](../app/src/main/java/ai/roleplay/ui/components/AvatarImage.kt#L47-L78)。

**§A W0-01，联 AR-63、64、137、141，未修。** 接[已有取字边界](research/review07/54-extract.md#L44-L72)。#68 [从原答到本机稿](research/review07/w0-01/README.md)、[入口](research/review07/w0-01/study.py)。现版 11 路对照：同文换版后保存指向另一父版；同号续写后父版含补句，编辑版没有；会话导出不区分同文的用户编辑与 AI 生成。另给一个封存自然段明示独立保留权，临时原型 13 路中 7 不受理、1 故障回滚、5 按约成稿。断源后新进程改字，原答未动，纯文本换址读回。不是产品功能；首问、历史查找、真实封存与授权、Android 恢复、SAF 仍未验。

**§D A-3（W2），联 AR-98、105，未修。** #69 [一个助手核第二稿](research/review07/a-3/README.md)、[入口](research/review07/a-3/check_round.py)。现版 21 路，19 次本机收体、9 个临时 JVM 在指定位置中断、重开纯读 42 次。无工具可收到终答且未留下比组装时更多的记录；声明但未调用时，模型步骤成功后中断能查到运行失败，运行成功后中断查不到失败，两者都可无答。正常、迟答、无稿同文的各自请求与查证投影相同。独立设计 17 路，第二稿的回信不能直接用到同文第四稿；只读、授权变化和保存失败不等于采用。只到宿主替代驱动和临时稿库，不是应用恢复验收。

**§H R07-6 联 AR-109、110、45、46、137，未修。** 接[主报告 §7](research/review07/40-direction.md#L298-L307)、[三种搜索](research/review07/26-return.md#L23-L27)、[检索对照](research/review07/41-find.md)。#70 [凭原句查西廊](research/review07/r07-6/README.md)、[入口](research/review07/r07-6/check_lookup.py)。现版生成查询 8 路 7 错 1 真空，均 0/0；三个非当前版同时间同预览却写不同方向。只在宿主驱动更正转义的 19 路对照：同号续写、同文异版、迟到、换支、软删、200 上限、前翻失败和关闭后待跳分验。另 30 项跨讨论只读判据，分额外授权、失效和未命中。均不改当前版、不接重发，非真人、Android 或业务闭环。

**§H 首问 AR-107、108、113，联 AR-76，未修。** 接[首问断点](research/review07/26-return.md#L18-L21)。#71 [第一问在哪里](research/review07/first-question/README.md)、[入口](research/review07/first-question/check_first.py)。空库起 31 路、190 个观察点；保留对象的 22 次指定返回均无新增聊天选项查询。留稿时可直达供应商，先发送入历史则空态直达消失；重开不再有原错误的重试。17 份答复请求、3 份起题请求由本机拦截器捕获。选过模型不能证明本次只问一句、只给所选站、不另起题。不是实机导航、进程恢复或越权事故判断。

**§H 草稿与回执 AR-111、112、59，联 W0-01、AR-33、74、138，未修。** #72 [西岸潮表](research/review07/draft-receipt/README.md)、[入口](research/review07/draft-receipt/check_drafts.py)。42 路 338 个观察点，47 次入库回执、45 次本机拦截。已受理未写时切线或改站，原问和暂存表可跟到新去向；已提交后改则不同。旧回执可清另一编辑页的共享缓存，不一定清其局部字。实调两份输入回调、Compose 注册表与持有器同键或换键重挂、生成 DAO 到临时驱动。不代表设备时序、系统恢复或用户事故。

**§H 答案已存与重试 AR-78、70，联 AR-83、74、33，未修。** #73 [回答已经在了](research/review07/saved-answer/README.md)、[入口](research/review07/saved-answer/check_saved.py)。43 路 301 个观察点，76 份本机收体；只拒统计写、统计已存但模拟回执丢失、无答再拒失败统计三路可给同一重试行。24 次由错误行重试，23 次进拦截，16 份含原答；换空主线后有空消息数组。13 次独立本地核账只补一笔，不接生成；前提是有可信原绑定，现版不能靠输出数重建。不是实机、真实外发、费用或业务验收。

**§H 中段续写 AR-50、70，联 W0-09、AR-71、137、138，新增 AR-149，未修。** #74 [西灯亮时上船](research/review07/middle-reply/README.md)、[入口](research/review07/middle-reply/check_middle.py)。同样后两行，写入次序不同可有相反结果。完整与 partial 同文均未挂接时，关闭或重开不补，错误行另起请求。主动删支也能留下待修项，另确认修复后连软删过的提问与已切走的版本也可能进另一线的下问。非设备、真实服务或用户事故；AR-71 仍仅推断。

**§H 画布旧答 AR-59、46、137、145、45，联 AR-141、144、149，未修。** #75 [西岸原稿](research/review07/canvas-reply/README.md)、[入口](research/review07/canvas-reply/check_canvas.py)。34 路 220 个观察点，18 份本机重生成体。正常选回原答仍能直接打开它。原位重生成时可从长按读到旧版；强制换线、软删、删支未修后，重挂可读到换下的版本。区分原控制器再点与新开聊天、正文与手填值、返回请求与屏幕结果。不动 D10 历史，建议放大这一版与追看这一轮分开。非设备、真实外发或修复验收。

**§H 单会话分享 AR-64、60，联 AR-42、59、63、137、145、149，未修。** #76 [点的是西岸](research/review07/share-reply/README.md)、[入口](research/review07/share-reply/check_share.py)。81 路 247 个观察点 6 份本机重生成。点击后重挂，列表可丢待选行；强制改题再改字，两入口都可拼出未同时成立的题文。原位重写气泡为半句，文件可能是旧稿、新答或未标半句；另一组删支后修复，已软删过的改写在东岸末尾。分清发言人与改写人，分会话、人读稿、摘录与备份。不是设备或真实选址，不能据写调用称已交付。

**§H「我的一段」，联 W0-01、R07-6、10、11。** #77 [门是我改的](research/review07/my-line/README.md)、[可操作入口](research/review07/my-line/check.cjs)。一份合成通知，两处同文只取获准段；一次预写首问、核句、改一字、断源关浏览器、重开读回。三版三窗两取法 18 路，分别只留 27 或 48 字节，另 21 项对照。原句、改写、清样、写与不写首屏同见：重排改写 6，改写即清样 9，题头再让位 18；收矮后另 6 组均放不下。电表分母不能照搬。只证离线试件，封存、独立权、输出权系另给；非 Android、真人、真实交付或现版修复。

**§H「回信核的是哪一稿」，联 A-3、W0-01。** #78 [东门是第二稿](research/review07/which-draft/README.md)、[操作和复跑](research/review07/which-draft/check.cjs)。接上项真的改稿操作，三版三窗 54 路，54 次本机委托、45 封信、9 次明确采用。稿次相同还有未存输入，字一样也可能晚两稿。拒旧确认、不补旧字、重开只查，另验失权。按住查阅键时插长提示，窄窗三版都挪键，短句不挪。段旁与整页分别 21、43 路同见稿、回信或未知及边界。只证离线试件，非应用、设备或真人验收。

**§H「选人、开场，第一答还是那个人吗」，AR-42、43、50。** #79 [看见阿芜开口](research/review07/first-voice/README.md)、[复跑](research/review07/first-voice/check_voice.py)。空聊与新建至首答、重开，36 路，35 份主问、16 份提取；另验读空后再点、先送再插和插入失败。三版选人和回程 54 次，区别词来自试件许可而非偷读提示。非设备、真人或产品修复。

**§H「同桌两人，谁被点名，谁真的答过」，AR-99～104、118，联 AR-75、83。** #80 [不同的五种未答](research/review07/table-talk/README.md)、[复跑](research/review07/table-talk/check_table.py)。接[旧反例](research/review07/23-reviewer.md#L30-L36)与[首答](research/review07/first-voice/README.md#L17-L45)。34 路 172 点，47 次排人、93 份本机拦截。对抗三人上限二，第二位失败后重试会带入首次未排入的参与者。导演可重新点人。三版比较缺答留在本人台词位置与另放场末，回焦不等于还看得见对应人。非设备、真人、真实外发或修复。

**§H「在第二人的话下重写或续一句，还是那个人吗」，AR-42、43、46、70、75、83、100、101、103、104、118、138、141。** #81 [就在那座钟下](research/review07/second-voice/README.md)、[复跑](research/review07/second-voice/check_second.py)。从已成双答验 30 路 254 点、群内 134 与逐句 32 份本机收体。灯站的原答，重写仍署雪照却去会话站用首选人的温度；不选会话站，逐句报错后“重试”可叫两人各答一次。三版对照换这句与接一句、回看接的是哪一稿。联 AR-50、59、68、79、80。非设备、真人、事故或修复。

**§H「上下文面板和上次构建，能证明这一答用了什么吗」，AR-68、83、141，联 AR-54、55、70、80、93、100、101、117、118。** #82 [改九点](research/review07/why-here/README.md)、[复跑](research/review07/why-here/check_why.py)。32 路 179 点，成对读面板 142 次，110 群内与 6 逐句本机拦截。相反的改时、无站重写与 D 站拒绝，两对都能有相同的面板（除时刻）、统计行和重开正文。三版先看来路或先看结论，能一眼同见人次、去留、原因、结果和前话或缺席说明各 48、108／108。非真人、设备、实发或修复。

**§H「世界书里只改标题，下一次还按原条件用吗」，AR-53、54，联 AR-68、93、101、117、118。** #83 [为什么又说八点](research/review07/book-title/README.md)、[复跑](research/review07/book-title/check_title.py)。92 路 644 点，184 份本机拦截。表单可建的两条同级，原样存也能让更正换成旧表；另验停后再开和长标题。合成旧行分验单词内逗号、附加条件、引用和顺序。三版按原改两稿或同一线索并读，首屏见全解释与动作各 49、69／72。非设备、真人、外发或修复。

**§H「只关一条全局提示，另一条还在原处吗」，AR-53、115、116、119，联 AR-68、114、117、118。** #84 [少了个零](research/review07/other-line/README.md)、[复跑](research/review07/other-line/check_other.py)。194 路 1332 点，388 份本机拦截和 388 次同库双读。默认全局下关闭未进入第二份请求的末句，原本完整的时间反而受截；合成旧行显式引用，第一人不复述也能让第二份直接多带后缀原文。三版首屏同见两席三步、原因、来源和动作，按步骤与按人 88、86／90；再要求完整图例都只有 50。非设备、真人、外发或修复。

**§H「我选的是金色，回到聊天还能看清吗」，AR-124、125，联 AR-47、62、126、150。** #85 [金色落在哪里](research/review07/gold/README.md)、[复跑](research/review07/gold/check_gold.py)。72 组选择与标记重建，288 次读面。浅底发送图形 8.087，随发提示 2.026。九线互换首尾值，图例与按色折线集合没变。表头三档可读回，屏上未铺色。合成格“不开船”首字同底。三版 36 路，窄窗大字两排都不能同见八色和核心样张；收起后都见所选、样张与返回键。非原生屏幕、真实偏好落盘、存图或修复。

**§H「表里是‘不开船’，长按存图还是这句话吗」，AR-150，联 AR-36a/b1/b2、47。** 07 §三、六、十和聊天补充。接[色字与表头](research/review07/gold/README.md#L35-L41)、[历史排版要求](research/11-table-typography-spec.md)、[表格准入](../app/src/main/java/ai/roleplay/ui/components/rendering/TableAdmission.kt#L30-L71)、[屏上](../app/src/main/java/ai/roleplay/ui/components/rendering/MarkdownTable.kt#L61-L205)、[导图排版](../app/src/main/java/ai/roleplay/ui/components/rendering/TableImageRenderer.kt#L27-L114)、[单飞与生命周期](../app/src/main/java/ai/roleplay/ui/components/rendering/PngAction.kt#L35-L61)。#86 [两种清样](research/review07/table-proof/README.md)与[复跑](research/review07/table-proof/check_table.py)。转轨收口，非并行试点、设备或产品验收。

**§H「同一基线的 P0 保护验收包」，并行试点 1/3。** 用户「采纳」[新架构](LEAD_RULES.md#L258-L264)，仅组织方式，不扩业务授权。终止同型小题滚动扩张。要决定的是：在同一候选上，哪些保护有能拒绝坏结果的独立判据、哪些缺证，先实施哪一窄项以及停在哪里。不要把原版 963 项、观察模式、能复现坏行为或判据自测当放行。主列 12 个 P0 固定分工：

- 请求与停止：AR-51、65、73、85、95、114、117、130。对[实际问题](research/review07/w0-04/README.md)、[停止](research/review07/w0-12/README.md)、[撤去资料](research/review07/w0-03/README.md)、[查询去向](research/review07/w0-08/README.md)分别核已覆盖与剩余路径；AR-130 仅登记现有静态边界，禁带凭据试验。
- 本地写入与恢复：AR-40、41、48、49。对[恢复](research/review07/w0-09/README.md)、[手动](research/review07/w0-09/edits.md)、[自动](research/review07/w0-09/auto.md)、[换图](research/review07/w0-09/portrait.md)分别核拒绝、回滚、重开与未测边界。
- 共同出口：总负责合并一份短清单与可复跑判据，列出基线、观察与严格入口、允许对照、拒绝样本、缺证和下一最小候选。独立验收人先自列反例，再尝试以缺件、旧证、重复计数及观察绿代替严格结果，任一漏放就退回。历史结果不冒充新跑，无法覆盖的不准写过。单构建队列、单合并口、每线一单，记录可比较的用时、返工漏项、交接与调用成本。后两批由试点结果决定，不为凑数开题。

只用隔离归档和本机合成资料；不动业务、设备、真实选址、配置与用户资料，不开诊断全文、不发真实请求、不开 c1、不重交、不催两项征询，实施另核权限。保留 AR-3、5、10、W0-10、D7、D11、其他 P0 与历史三份交付。

**#87 裁决：不放行，不再追加同型审计。** [两线与总门](research/review07/p0-gate/README.md#L26-L54)、[入口](research/review07/p0-gate/check_p0.py)。冻结 `8c32f64`，原版构建和 963 项绿；八组另跑严格，562 格 212 合、342 不合、8 待证。不能按 AR 多算，也不能把自动组不合全算错写、把查询不合全算错投。12 项各有缺证，AR-130 只静态。主列未改，均未修。普通席新建、补开与返工依[星驰新规](LEAD_RULES.md#L266-L271)。

**下一最小可实施项：[停止后不再重试](research/review07/p0-gate/README.md#L56-L64)，AR-73。** 普通对话 OpenAI 兼容、同站流式退避，已测五个不停对照合、四个停止例全再入。必须保住合法重试和下一次主动发送。停止、登记与启动交错还缺证；仅此一处过也不解除全门，未获授权不动业务。

**试点 2/3 的单一问题：止住的是哪一步，何时才能把操作还给下一问？** 不再复现旧缺陷。只用隔离合成，作 AR-73 同一条路的可执行契约：停止先于登记、登记后未启动、已启动三种交错与未停对照；定同一事件序列下三版如何保留下一句、避免停止变误发、区分“本机不会再试”和“上次处理未知”。输出应能决定现有同步边界是否足够、用户能看到和做什么；若不能证明，停在明确未决点，不把模型演算冒作真实并发。业务、设备与网络权限不变。

**#88 裁决：[现有边界不够](research/review07/turn-stop/README.md#L15-L36)。** [隔离契约](research/review07/turn-stop/check.py)用真实 OkHttp 启动回调与合成应答，5 个不停、28 个停止脚本合；8 次停止返回后才进拦截器，都是封住前已启动的同一只。停止意图先反馈，确认封住才说本机不再试，不替对方作答。旧轮退出且结果隔离后，须新动作发下一句；[三版](research/review07/turn-stop/README.md#L38-L46)同序 297 次回放。保留 U-4 停止、发送分位。另核权限后最小实施项仍是普通同站这一条：按轮将构造、登记、实际异步启动与封门排序，取消与等网在门外，拒绝/重入等未决即停。非现版、原生或全门验收；AR 主列不改，不再扩停止模拟。

**试点 3/3｜同一封夜航来信和一张改班表，该不该把核对搬出聊天？** 回 [07 聊天补充](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L668-L778)、[跨内容三版](research/review07/40-direction.md#L142-L153)、[表中否定与表外更正](research/review07/table-proof/README.md)和[独立草稿](research/review07/turn-stop/draft/README.md#L137-L172)。不再增加局部审计或单页色稿。只交一份可从头使用的离线设计样张和验收决定：同一轮回复中，来信写旧时刻，表格按船次列更正、停航和替代班；能核依据、保住正在写的下一句而不代发。用完整聊天内就地核对与精排整页核对作强对照；同一内容、字号与动作，晴昼、蓝夜、画报均须有各自的正文节奏、表格读法和共同归属，不能把来信、数据和状态都装进同款卡片。实操从顶栏辨来处、读答与核版本、核班次、回到稿中原处，错版、误发、否定或单位丢失即退。结果须改变默认路径或给出不能定夺的验证条件；不凭几何判审美。仅合成研究，不改业务，不重交旧件；同时复盘三批，缺同类基准不报 25% 或扩容。

**#89 裁决：[单文件试读](research/review07/night-mail/night-mail.html)与[同序实操、三批复盘](research/review07/night-mail/README.md)。** 晴昼、蓝夜、画报各比较就地、整页，四窗×两种稿位共 48 次走通，另六次改错下一动作撤下对应物。合并相同稿位结果后，点替代班表行同见该行与补记就地 6/12、整页 12/12；点选班次同见完整判断 6/12、9/12。短核先留在聊天；明确核全表或就地放不下跨日依据时优先给整页选择，不强跳。非审美、真人、原生、任意缩窗原句同见、防误发或产品放行。三批结束，不据异题报提速，不扩容；工程最小候选不变，AR 主列未改。

**下一批｜两个阿芜，一句台词，人物大图什么时候值得占掉文字的位置？** 回 [07 §四、五、十](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L190-L224)、[三种景别](research/review07/40-direction.md#L155-L165)、[开场与首答](research/review07/first-voice/README.md)、[同名和改名](research/review07/61-identity.md)。将人物目录、详情、选开场、首答署名、列表找回与历史回看做成一条可操作的三版合成路径，至少一位无图。用同一组人和内容比较为本场构图的宽景与精排的文字出场，不以改配色或挪头像交差。区分普通问话、扮演、角色、助手和拟用站；有图、无图、改名、缺旧署名、同名另一线和取消均不能串人。决定哪个时刻展开场景，何时应该退场；不靠私密视野或真实资料，不做同型局部审计，不以艺术稿冒充产品。延续单裁决和独验，未获实施授权不动业务、设备与资料；AR-3、5、10、W0-10、D7、D11、其他 P0 和历史三份交付保留。

**#90 裁决：[一封信试排](research/review07/two-voices/two-voices.html)与[三版实操](research/review07/two-voices/README.md#L28-L60)。** 两线均曾参演。48 路另六次改错人、取消与普通对照。三版四窗按同读机会比，选后从详情顶端能同时容下身份、布景、两句、后果与试排键，宽景 3/12、纯字 6/12。按「去选句」后只要求选句题至试排键，两路 9/12。默认精排字，详情可主动展开整幅；开口、回看、续写都退景。图不认人，旧答缺署名不补。非真人、设备、真素材、原生送达或修复。工程候选仍为 AR-73 普通流同站退避。

**下一批｜船在红灯右边。只换简报第二幅，怎样看出这句话还对不对？** 继续 [07 §三、六、七、十](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L276-L318)，回[同图两稿](research/review07/30-media.md#L65-L108)、[只留裁片](research/review07/34-parcel.md#L5-L11)及[我的一段](research/review07/my-line/README.md)。将图、题字和句子真正排成一份可操作的三版离线创作样张。不再加局部审计或只做裁框算例。合成同图在简报两处及海报一次，只换简报第二处，试图、调构图、核方向和题字、查另一处、取消或确认、重看成品与回原句。让能直接看到裁掉什么的取景法与把整图和成品分清的另一套完整操作公平对照。验全在却左右颠倒、题字遮船、无依据与不可见范围、取消、回稿，区分换此处和换原件；图不能证明文字、导出或权限。裁决默认核法和退路，不把媒体专用操作做成全应用新入口。三版都要，统一但不降质；研究边界与前项保留不变。

**#91 裁决｜[渡口两刻](research/review07/lantern/lantern.html)与[同题实操](research/review07/lantern/README.md#L63-L81)。** 返潮两块全，船却在灯左边；暮汐的船区高 78，下题挡住 71。每组 26 种排法，3 种满足给定图内关系，从初照真换一幅只有暮汐居中、上题。先看不含框外的成品，主动调边才带回整图。三版四窗，正确候选两法的净成品图、句与判断各 12/12 同见，另含范围和确认键各 7/12。原件、开篇、海报与两处同句不改。只做合成研究，未改应用或 AR 主列。工程候选仍为 AR-73 普通流同站退避，实施另核权限。

**下一批｜我只问过一次末班船。回来读到「今晚」，还要再查吗？** 继续 [07 §二、三、九、十和聊天补充](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L422-L466)。回[工作与查证两种回程](research/review07/38-away.md#L75-L102)、[一封迟到的信](research/review07/which-draft/README.md)及[委托第二条路](research/review07/40-direction.md#L283-L297)，补**没有稿件也能交代清楚的一次委托**。用同题、近名去向、不同末班依据，把限定一次、未开始、只留半句、取得完整依据、本人离开与回来查记录、决定下一步做成可操作的三版全程。比较在原问下找与从独立来信处找，不能用排得差的一方当陪衬；决定要不要独立入口及何时退回原问。未定不作失败或完成，原话与执行凭据分开，查阅、切页、回来、撤销都不能重问，未发的下一句不被回信吞掉。不复做晚信局部审计，不把演示计数器当联网、后台、权限或重启保证。无真实请求、业务、设备或用户资料，三版都要，其他边界与前项不变。

**#92 裁决｜[昨晚的末班船](research/review07/last-boat/last-boat.html)与[两路三轮实操](research/review07/last-boat/README.md#L65-L89)。** 18 日的「今晚」不能作证 19 日。北埠牌和原答相符才认 20:10，错附北浦牌只说答称；未问、无回音、半句各有去处。60 次双路回访，12 次不查为零、48 次各入本页假函数一次；另 6 路嵌套两击各入一次。原话或缺席连判断同见，会话 54、来信 60；再含原问及所附牌，会话 51、来信 45。会话默认，查问记录独立可找，不升常驻一级；续写回准确原问。非真人、设备、网络或后台验证，未改业务和 AR 主列。工程候选仍为 AR-73 普通流同站退避，实施另核权限。

**下一批｜我只记得「读书夜入场」，不记得从哪聊的。第三次回来，还要重找吗？** 继续 [07 §二、三、七、八、九、十、十二](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L162-L188)，对照[谈话和续做](research/review07/40-direction.md#L65-L75)、[同稿命中不是同一处](research/review07/41-find.md#L99-L115)、[两种回来](research/review07/43-back.md#L1-L15)和[无稿查问](research/review07/last-boat/README.md#L75-L89)。把已分开验证的问、稿、来信放回同一套三版可用入口，不能再给每种内容另造一个首页。第一次只给文字线索、不给目标编号或正确入口，第三次隔开别的工作再找本人明确留下的地方。比较从谈话接回与按事接回，保住轻问直达、独立稿不重复、无稿委托不虚造文档；同名同句、跨谈话合稿、缺项、不可见和错点回退都要能辨。实测首次发现与明确回访各自的代价，不能把给定编号的脚本算成人找对。决定该不该有独立续做与何时让全文搜索接手，不再做同型局部审计。三版都要，统一不降质；只用合成离线研究，实施、设备、真实资料与历史交付边界不变。

**#93 裁决｜[折在这一行](research/review07/foldmark/foldmark.html)与[首次、隔事再回](research/review07/foldmark/README.md#L30-L63)。** 两题各五处，周五也不唯一；读书夜的场馆来信没说停止时间，观星夜说 20:20。三版四窗，去重首题 72 格，半窗扫到底的下移中位数谈话 9、按事 6.5、查字 1.5；查字另需输入。不知来处先逐处查字。隔事 96 路，两目录各两下回本人留处，另从起点的单处折角一下直回；改稿失准不猜，撤读不留投影。保留按事读法，不升常驻一级。脚本遍历不代表真人发现率，非原生或持久化实证。未改业务和 AR 主列，工程最小候选仍 AR-73 普通流同站退避，实施另核权限。

**下一批｜开场后的「待定」还在吗？我退到一半，又想留下核对。** 接 [07 §三、十与聊天补充](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L74-L188)、[查阅与返回三案](research/review07/32-light.md#L98-L128)、[同字换版](research/review07/51-choice.md#L28-L34)、[变化不是末尾](research/review07/59-reading.md#L7-L24)和[折页的同一处](research/review07/foldmark/brief.md#L13-L30)。不要再造一个首页。承接已明确的同一处，在三版全程里把查原信、核一句、退出一半又取消、回来续写与另行采用做成可打断的离线交互。保留整页强对照，先看静止时原句与依据能否一起看全，再只改变一项可逆的局部动效或材质，核减动、反向、完成和未完成、换窗和依据失效。题内没有的时间不能借来改稿。要能否决多余的动效，不能把位移或好看的单帧当任务收益；不要冒充 Android 手势或性能验收。继续三版都要、通用不降质，其他边界与前项不变。

**#94 结果｜[可打断交互](research/review07/interrupt/interrupt.html)和[边界](research/review07/interrupt/README.md#L28-L58)。** lead 已代收 `9dde130`，#95 复核样张及脚本双指纹后补登记。固定一行一信的离线状态机，九组合、169 个脚本动作、21 次加载，限该版研究。未实证整稿或整封原信、选区、焦点和滚动复原，也未测真人和 Android。保留静态路，不因短线动过就给产品排期。

**#95 题目｜少了三度，真的更省吗？** 回 [07 §三、五、六、九、十、十二](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L276-L316)、[原先只读的两根柱](research/review07/42-countercheck.md#L5-L19)、[未做可编辑数表](research/review07/my-line/README.md#L33)与[分析和表单的缺口](research/review07/53-coverage.md#L29)。把[六处联排](research/review07/meter/brief.md)同一次旧答、原表、两张单、本人假设、工作版本和文字清样放进同一份三版可用样张。实测图和表何时多帮一步，不能把同数假设当成核过的单据。题内本页临时试算，研究不写业务，不把页面控件当工作区。

**#95 裁决｜[数表还是量图](research/review07/meter/meter.html)与[同题实排](research/review07/meter/README.md#L25-L38)。** 原表只确认排练厅。礼堂缺本周时长，不足 90 分才反转；单据 60 分与手填假设 60 分虽同图，旧清样各有来源。三版四窗各法 12 路，从同一比较起点整处同见合计各 27，扫到底半窗格合计表 39、图 54。先排原数与分钟，图供选读；分界留在核单处，预览同看原用版、候选、放弃与采用。强制色双倍字的另 6 路不保证一屏看全。非真人、设备、跨进程或业务验收，未改 AR 主列；工程最小候选仍 AR-73 普通流同站退避，实施另核权限。

**#96 题目｜我把 kWh 看成「度」，交给助手的字也会变吗？** 继续 [07 §五、六、七、九与聊天补充](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L226-L316)，把[一条规则的不同去处](research/review07/28-layers.md#L87-L120)、[高级控制的取舍](research/review07/40-direction.md#L273-L277)接到[联排用电](research/review07/meter/brief.md)。让读者从一句话试一条有界规则、看影响、取消、另留一份文字或拟给本次助手；**显示、稿件副本、拟交出的内容、原文不能互相偷换**。比较从原处看局部改动与从最终用途反查，三版都要，原文与代码字面量、单价单位、别处相同字、缺时、手填同数、版本变化、撤销与未发下一句均须分清。用固定的字面或有界模式、只读局部变量和不用改规则的反例，决定何时该给人一个简明读法，何时才值得展开规则编辑。不要运行外来表达式、联网或把预览当作真实请求；无新业务、配置、设备与资料授权，保留前三份历史义务和保护门。

**#96 研究、#97 裁决｜[台口的校样](research/review07/unit-proof/unit-proof.html)与[两头校对](research/review07/unit-proof/README.md#L27-L45)。** 只收 `663afaa` 指定离线版本，原独验二段无语义硬否决。自己的读法不改变助手拟用，按当时文字另留，手填 60 与本周单 60 不共版。三版四窗从页顶到原句及试读键的半窗格合计 6/15，到助手摘句、状态及核对键为 15/6，合看两组及本人读法 15/15；按用途择入口，不定赢家。自读、仅本周拟用的决策框各向均 12/12 同屏，前者连未变助手区各 8/12，后者连完整凭条[另测](research/review07/unit-proof/README.md#L79-L85)各 6/12。320×568／36 px 强制色两向合计两框各 0/6。未证全键盘、真人读屏、设备、真实请求或产品能力，未改 AR 主列。问答优先，不推荐任务。

**#98｜07 §八 · [潮汐来信](research/review07/ripple/ripple.html)与[为什么不用全文替换](research/review07/ripple/README.md#L13-L70)。** 用户新指令「推进RoleplayAI任务啊」。沿信看已知用处，审单件从稿进；三版四窗两组核读半窗合计各 39，双选试 15 到确认每路 5 / 6 次激活，确认框同见各 6/12。只核指定离线研究；不把摘要全见、脚本正例或页面采用当作产品验收。两处显式关系先只读，实施另核；工程首个窄项仍是 AR-73 普通流同站退避。

**#99 题目｜我只想这一次换成北站纸鸢。回到输入，谁会拿到哪句话？** 接 [07 §五、九、十一和聊天补充](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L422-L464)、[同名模型与配置](research/review07/17-attempts.md)、[过去与下问](research/review07/60-destination.md)、[草稿回执](research/review07/draft-receipt/README.md)及[本次一行](research/review07/ripple/brief.md#L9)。不用另造样张目录墙。把聊天中的一次选站、临时参数、只给海报一行、改后核回、放弃或回原草稿、从设置返回串成同一场完整任务。用三版能操作的离线研究，对比在原句边核去向与从接收方反查内容；同名异站、默认未改、标题与提取的去向未知、选站后手改、停用和旧校对不可沿用都要能拒绝。查当前代码能保证的范围，提出可退回的最小设计，不能把预览当实际出站，也不要通过真实调用补证。未经授权不改业务、设备、配置或资料，三份历史义务、保护门与未修台账不变。

**#99 裁决｜[只这一次换北站纸鸢](research/review07/kite/kite.html)与[四段实排](research/review07/kite/README.md#L47-L88)。** 临时选择跟海报开演行，不等下一次按发送才取。由稿来先在句边核，由站来先查旧录。三版四窗两路新旧合看半窗格各 6，核对／保留各需 4／5 次激活。移开演练，回输入各从 12 格降至 7 格，到演练各由 6 增至 15 格。停启、同文改回不续用；原席仅收离线题。无业务或 AR 主列改动，先当场只读，工程首个窄项仍 AR-73 普通流同站退避，实施另核权限。

**#100 题目｜阿芜还没拆信，为什么会说出归期？** 接 [07 §四、五、八、九](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L190-L274)、[未演过的剧情条件](research/review07/22-proof.md#L25-L34)、[两位阿芜](research/review07/two-voices/brief.md)、[更正与冲突](research/review07/20-corrections.md#L63-L82)和[世界书](research/review07/book-title/README.md)。沿用初遇未拆信的北渡旅客与南市同名渡工，另设旅客后来确实读到信的场次。把从一句越界台词追问依据、本人只改一场以后可用的依据、取消或采用、倒回未读时点与继续写到读后串成一条三版离线任务；重心是剧情体验和长期记忆，不是再做一次选人、改站或字段审计。比较随戏中事件显出所知与从人物角度查所知，演出旧话、作者手记、角色经历、世界书候选、拟给助手的内容不能等同。拒同名串人、改初遇抹去重逢、无证当否定、无权仍露预览、剪去撤回语和旧候选复活；另用普通非扮演反例限制通用范围。先定何时不增加任何界面，给可退的最小实现判断。只用合成材料与确定性本地模拟，非真实生成、记忆写入或设备验证；不改业务、重要设置及资料，D11 等保护门、三份历史义务不变。

**#100 裁决｜[封口那道水痕](research/review07/seal/seal.html)与[从戏查，从人查](research/review07/seal/README.md#L52-L80)。** 旧戏说中不是亲见信文；手记和世界书同文不能判成因。只留初遇旅客在等灯到拆读前的后用依据，倒回不等于撤下，另线与渡工各凭自己的经历。三版四窗，拟用组提前后，两向半窗格由 33 / 33 到 20 / 28，交叉核全由 18 / 18 到 27 / 27。续写沿戏查，辨同名从人查，普通不加流程。离线研究，不是实际记忆、出站或设备验收。先只读，未改 AR 主列，工程首个窄项仍是 AR-73 普通流同站退避，实施另核。

**#101 题目｜剪掉开头两秒，灯亮时字幕还对吗？** 接 [07 §三、六、七、八、十](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L276-L388)、[字幕边界与轨道修订](research/review07/34-parcel.md#L66-L88)、[灯与船](research/review07/lantern/README.md)、[戏中先后](research/review07/seal/README.md#L32-L42)。推进一整件动态创作：用原创合成静音短景和两处同文字幕，从一句问话定位灯亮那刻，试剪开头、只改第二处、停下对照、取消或采用、另留字幕并读回。比较跟画面走和从字幕逐行查，三版都能真操作。至少测一次独立读回与边界前后帧，区分片源时间、成片时间、活动字幕与所留字，别把只留字幕说成留了画面。重叠、字幕换版、断源、撤权和只想看不想剪要有退路。重心是动态视觉、交互和创作连续性，不再做字段审计。无音乐、真人、外来执行或真实投递，非 Android 装机；保护门、已有义务和未修台账不变。

**#101 裁决｜[一线灯影](research/review07/wake/wake.html)与[四行都在，仍可能错](research/review07/wake/README.md#L44-L58)。** 首亮原 125 变剪 75，甲水、二同在，乙二晚 400 ms。正反取样 1,400 幅次，四份实际另留的 WebVTT 分开读。查灯看画，辨同文查行；长字幕不能挤走暂停键，控制条放在画前，标题离画更远。仅合成网页，不是媒体接入、文件持久性或设备验收。先做有权定帧样片的只读停查，工程首窄项仍 AR-73 普通流同站退避，实施另核。未改 AR 主列。

**下一批｜译好四行，校对停在第三行。还要从头来吗？** 接 [07 §二、三、九、十一](charters/07-全面产品审视跨行业研究与原创设计创新任务.md#L422-L466)、[群聊与分工的差别](research/review07/23-reviewer.md#L18-L25)、[单助手迟到](research/review07/which-draft/README.md#L1-L15)、[交接与许可](research/review07/36-handover.md#L118-L124)和[灯影剪后四行](research/review07/wake/README.md#L44-L58)。推进一次真的能操作的多助手分工研究，不把群聊轮流发言当协作。只用独立留下的合成字幕，第一位拟译，第二位只核明确给出的原文与译文，不得声称看过画面。将本人改一行、部分核完、暂停后离开、回来只补未核处、收下或拒绝串成三版完整任务。用同题比较按成品行接回与按经手者接回，另设只要一人或自己改的反例。用确定性离线替身与实际记录检验哪份字给过谁；分未开始、已交出而结果未知、回得太晚、已核但版本不同，不能一键重做全员或把已知部分标成全稿通过。决定何时值得第二位、何时宁可停下。不要另起首页或滚动审计，不触真实服务、业务、设备、配置、用户资料。保护门、历史义务和未修台账不变。

## 3.8-W0-OLD W0 台账（⚠️ 已废止——由上方「3.8 统一任务总账 §A」取代，2026-12-28 05:40 单源合并，宪章 W0-14；本表仅留档不维护）

> W0 = Phase2 路线图要求先关闭的正确性风险；与 GPT 审计 E-01~E-09 合并去重。

| ID | 风险 | 来源 | 状态 | 证据/备注 |
|---|---|---|---|---|
| W0-01 | 生成结果写错分支（生成中切分支竞态） | 路线图=E-09 | 🔜 待开发（P0） | appendMessage 写时重读 activeBranch；需 GenerationContext 快照 branchId 全路径显式传参+并发测试 |
| W0-02 | PostTurnUpdater 输入不含本轮回复 | 路线图=E-01 | ✅ 已完成并验证（0445 版） | history + 本轮 assistant 最终回复；单测 143 绿 |
| W0-03 | Agent memoryScope/ownerOnly 接线不完整 | 路线图=E-02 | 🔜 待开发（P1） | 先定 ownerOnly 语义；群聊/单聊构建传 scope；隔离测试 |
| W0-04 | Prompt 预算漏算 prefix/suffix/作者注释 | 路线图=E-04 | 🔜 待开发（P0） | 预算计算纳入最终序列化消息；Inspector 写实际估算 |
| W0-05 | prompt_builds 保留策略+删除清理 | 路线图=E-08 | 🔶 部分完成 | 级联删除✅（0445）；「默认不长期保留敏感正文」（finalMessagesJson 减敏）未做 |
| W0-06 | 诊断日志记录正文 | 路线图=E-05 | ✅ 已完成并验证（0445 版） | CtxDebug 只记角色/字数 |
| W0-07 | 搜索 SSRF 防护不足 | 路线图=E-07 | 🔜 待开发（P0） | host 校验+重定向校验；**产品决策已定（宪章§17）**：默认拦截内网+服务编辑页「允许内网地址」显式开关（兼容局域网 SearXNG）；2MB 上限✅已做 |
| W0-08 | 搜索 timeoutMs 未生效 | 路线图=E-06 | ✅ 已完成并验证（0445 版） | Call 级超时（3-120s）+2MB 流式上限；取消关闭随 W0-12 验证 |
| W0-09 | REPLACE/CASCADE upsert 语义 | 路线图=D7 | ✅ 已完成并验证 | 6 处编辑路径路由 @Update；D7 红线入 DECISIONS |
| W0-10 | Tool Run 生命周期状态完整 | 路线图新增 | 🔜 待开发（P1） | pending→running→success/failed/cancelled/timeout；异常不遗留 pending |
| W0-11 | Agent parallel 语义与真实并发 | 路线图新增 | 🔜 待开发（P1） | parallel=true 真并发+上限，否则标记未支持 |
| W0-12 | Provider HTTP 取消与连接复用 | 路线图新增 | 🔜 待验证（P1） | stop 关闭网络调用+取消测试（连接复用此前已做） |
| W0-13 | 附件/图片数据安全（file URI 任意读） | 路线图新增 | 🔜 待开发（P1） | RichImage file:// 任意读应用可见文件——收 SAF 授权/资产引用 |
| W0-14 | 状态文档冲突（单一状态源） | 路线图新增 | 🔶 进行中 | MASTER_TASKS=唯一任务源；STATUS.md 待标记过时 |

## 3.9 第一阶段研究波计划（宪章 §19，2026-12-28 启动）

| 波次 | 方向 | 执行者 | 状态 |
|---|---|---|---|
| A1 | ChatGPT 官方 Android App 复刻专项 | ModelScope 子代理 | ✅ 已返回（225 行 phase1/A1-*，含实机观察证据级 [O]）；与并行方 chatgpt-app 报告（未落盘，见 PROJECT_STATE 缺口登记）互补，整合以实机证据为准 |
| A2 | 竞品与开源生态能力地图 | ModelScope 子代理 | ✅ 已返回并结构审查（216 行 phase1/A2-*）；细节结论整合时逐条核 |
| A3 | Phase2 规格/架构 vs 源码逐项对照（§12.1 文件一） | 主代理亲自（宪章 §3.1B） | 🔜 下一轮 |
| A4 | 原生输出规范 vs 渲染管线差距清单（§12.1 文件三） | 主代理亲自 | 🔜 下一轮 |
| A5 | 系统架构与模块协作审计（§10） | 主代理（结合 A3） | 🔜 |
| — | 历史开发任务并行推进（W0 台账 🔜 项，P0 优先） | 主代理亲自 | 🔄 持续 |

### G. A1/A2 研究整合（2026-12-28 第 5 轮，主代理审查通过）

**A1 报告**（225 行，docs/research/phase1/A1-chatgpt-android-app.md）：证据分级严格（【O】本机 ChatGPT App 实机元素树观察/【K】/【D】/【U】），代码定位经主代理抽查属实。**A2 报告**（216 行）：能力地图+可移植性评估+P0/P1/P2 引入清单（结构审查已过，细节结论整合时逐条核）。

**本轮已落地（063513 版，真实 mtime 命名）**：
- ✅ A1-P0-1：动作行每条 AI 消息常驻+图标化（复制/重新生成/继续/画布，34dp IconButton，逐条重生成保护——实机证据【O】，直接回应用户「消息操作不全面」反馈）
- ✅ A1-P0-2：锚定菜单首行消息时间戳（保持锚定形态——A1 建议(a)，代码已声明刻意偏差）
- ✅ A1-P0-3：回到底部按钮改水平居中（ChatGPT 实机位置）

**P1 进度**：✅ 会话内搜索（P1-1，DB 级全分支）/ ✅ 推理折叠收尾（P1-3：自动折叠+实测耗时标签+限高内滚；历史消息不编造耗时）/ ⏸ 工具状态条（P1-2）排 W2——当前无生成中自动工具调用循环（搜索=手动注入对话框，已有在途态），ChatGPT 式状态条属 W2 Agent Runtime 交付物 / ✅ 会话级菜单补全（P1-6，2026-12-28 07:32）：置顶（settingsJson.pinned 零迁移+列表钉顶排序）/锁定（settingsJson.locked，聊天内隐藏编辑删除+顶栏锁标识）/归档✓既有/会话内搜索✓=P1-1；「添加到主屏幕/单会话分享」登记 P2。ConversationFlagsTest ×5。
✅ 空态 chips（P1-5，2026-12-28 07:37）：垂直居中 ≤3 枚最近角色 chips+新建角色入口；点击=绑角色（setCharacterIds 四层落地）+**空会话且有开场白时补开场白为首条 AI 消息**（复刻创建时路径语义，防重复插入守卫）；预置不直发（A1 语义）；ConversationBindTest ×4。
排队：代码块头栏核对（≈达标低优先）。
**P2 池**：语音听写/TTS（角色音色）/图片全屏查看器/临时聊天/选择文本。
**明确不复刻**（A1 判定+主代理认可）：赞踩（RP 无对错可评）/去头像去名字（RP 角色身份核心）/编辑自动重发替换子树（RP 默认编辑不重发）/生成中禁排队（RP 支持）/公开链接分享（本地导出优先）。
**A1 遗留**：流式/思考块/停止键未实机观察（耗额度）；开源复刻普查需联网复核（检索式在 A1 §1.3）；模型选择器位置版本漂移（以【O】为准）。

### 3.10 独立审查缺陷台账（2026-12-29 20:20 建立；20:34 刷新——来源=astra-review-1e 独立审视（报告 docs/research/astra/01-independent-review.md）+ render-reviewer 渲染管线审查（NIM TRANSPORT 中断，103KB 推理已恢复至 /tmp/render-review-partial.md）；主代理逐项回代码核实）

> 纪律：专家核实后登记、验收，lead 协调。按代码接线、自动化验证、设备验收分别记录。严重度：P0=数据/安全/核心功能失效，P1=功能缺陷，P2=卫生/边界。01/02 报告的历史作者为 GPT-6.1 Sol，03 才是 GPT-6.3 Astra。
> **恢复批 23ca612**：AR-16/20/21/22/29③，63 套 621 测和 debug 构建通过，设备验证见 specs/03。AR-15、AR-26 重开，新增 AR-31。
> **复核 044b5f0（专家 #2）**：独立离线重建 63 套 629 测通过。§3.11 末 AR-31～35 为后续核验项，不归于历史报告作者。W2 的设备验证并非唯一剩余工作，AR-27b/c 尚有生产缺口。历史 §3.8 中的完成表述以此处及逐项复核为准。
> **修复批次 1171cd1（559 测全绿）**：AR-1/2/3/4/5/6/7 + AR-8 部分 + AR-11a + AR-12 已修；真机验证待装机。
> **修复批次 33e70db（561 测全绿）**：AR-16/17/18/19 已修（render-reviewer 恢复发现）；真机验证待装机。APK：roleplayai-debug-20261229-203952.apk（md5 27f94ed0…2580c）。
> **加固批 abef805（561 测全绿，Astra 交叉审计驱动）**：AR-18 token 上限 1024+unary 自递归深度 64+回归测试（unary 链/扁平链）；AR-2 StateFlow 可观察缓存+预载先于 _messages 发布+上限 2000。
> **加固批 2（Astra 裁决驱动，提交号见下）**：AR-3 时间边界（before=processStartedAt，readiness 竞态关闭）；AR-4 suspend+ensureActive 取消桥+30s 总 deadline+重定向前断旧连接；AR-5 注释如实化（快照非可恢复 checkpoint）。
> **Astra 交叉校准（docs/research/astra/02-cross-calibration-and-guidance.md）**：J1-J10 裁决+修复批质量审查+八维度指导方案；AR-14 主代理纠正成立（Astra 撤回）；AR-19 证据降格为防御性增强；优先级路线图=①P0 可靠性批②P1 生命周期/诚实终态批③P1 身份批（N-5A→最小提交回路）④P2 通用价值批⑤独立设备线。

| ID | 严重度 | 缺陷 | 证据锚点 | 状态 |
|---|---|---|---|---|
| AR-1 | P1 | button 默认 enabled+空 onClick=装饰性控件（注释宣称「禁用态呈现」未落实，违反 9.12 #5/#7 诚实纪律） | NativeComponents.kt renderButton | ✅ 已修（1171cd1：v1 一律禁用态） |
| AR-2 | P0 | 引用查询组合期主线程同步 Room 查询+runCatching 吞异常→主聊天引用全部误判缺失（N-3b-2 校验闭环实际失效） | ChatScreen.kt → CitationRegistry.kt:106 | ✅ **全闭环**（1171cd1 主线程消除→abef805 预载先于发布→**CitationUiState 重设计批**：三态 Loading/Found/Missing/Failed 纯解析接缝（CitationLookup.kt）+四渲染点分态呈现（假缺失/吞失败关闭）+失败可见（LoadFailed 不再吞）+每轮末刷新（不限 text 非空）+分页补齐（CitationRefs.extract+citationsByIds 定点补拉）+纯测试 ×7） |
| AR-3 | P2 | AppContainer init failStaleRuns 主线程 Room 查询+runCatching 吞→W0-10/A-3 启动清扫从未生效 | AppContainer.kt:98-100 | ✅ 修复+加固（1171cd1 后台线程+5c86378 时间边界 before=processStartedAt）——**Astra 窄范围验收：新起 run 误清扫竞态关闭（条件=生产时钟未回拨+新 run 用当下时间）；强契约=就绪门/session 归属（残余登记）**；边界测试=LaunchCleanupBoundaryTest（<清/＝不清/＞不清/终态保留）+ToolRunRecorderTest.failStaleRunsTimeBoundary |
| AR-4 | P1 | 图片加载双份重复实现仅校验初始 URL；自动重定向无逐跳复验（SSRF 可绕）+readBytes 无上限（内存耗尽） | NativeComponents/RichMarkdown 图片块 | ✅ 修复+加固 v2（1171cd1 loadImageBytes+5c86378 取消桥/deadline+本批 v2：单调时钟 elapsedRealtime/剩余预算超时/读完成复核/Location 分支立即释放/CE 显式透传/入口取消检查）——**Astra 裁决：协作式取消检查/软截止**（ensureActive 不能打断进行中的阻塞读——真取消钩子=OkHttp callTimeout/cancel 桥，残余登记）；DNS/像素/并发预算残余继续保留 |
| AR-5 | P1 | run/step 快照无条件持久化每消息前 2000 字（含 system 角色卡/记忆/知识）=旁路 W0-05b 减敏政策 | AgentLoopOrchestrator snapshotJson | ✅ 已修（1171cd1 默认减敏+diagKeepFullPrompts 承接）——**Astra 裁决**：无生产消费者重跑 inputJson→无功能回归；快照本截断+缺协议字段=非可恢复 checkpoint（注释已如实化）；剩余=审计摘要与恢复契约分离/诊断开关保留-删除语义 |
| AR-6 | P1 | 仅凭短名或会话取首条，跨会话或同会话多 run 误绑定 | RegistryDao / CitationRegistry / AgentReply / BindingReceipt / VersionBindings | 🔶 1171cd1 原先仅修跨会话。#22 N-4-4a 删除最早条和吞错查询，按版本收据、成功 run 和完整工具步骤查找；同名候选先查重再验步骤。旧数据无收据不猜来源。JVM 和宿主 SQLite 通过；无设备或渲染验收，见 specs/05 §14、specs/03 T4d。 |
| AR-7 | P1 | segmented-control 把 EvalOutcome 直接 `as? List<*>` 未解包→该控件从未可用 | NativeComponents renderSegmented | ✅ 已修（1171cd1：解包 Ok.value） |
| AR-8 | P1 | 控件键碰撞（跨分段同 tag@start / #each 多实例同键）+messageScope 不按版本隔离 | NativeComponents:208 / ChatScreen:1507 | ✅ 部分修（1171cd1：source 指纹+版本隔离）——**Astra 裁决：source 指纹仅临时降碰撞**（同段文本变化改键/重复 id/each 实例仍碰撞；32 位摘要非身份）→停止内容 hash 补丁，**N-5 身份是正解** |
| AR-9 | P2 | 备份导出未含 citations/bindings/agent_runs/run_steps（v13/v14 四表），消息正文已持久化 [ref:…] 文本→换机恢复后引用登记全失 | DataManageScreen buildBackupJson | ✅ 已修（生命周期契约批：schemaVersion 2→3，五表全量导出/导入+预览计数+范围注释更新；DAO all* 方法+Fake 镜像） |
| AR-10 | P2 | deleteConversationCascade 不清理 citations/bindings/agent_runs/run_steps（无 FK 级联）→删除会话遗留登记与运行快照 | RoomMessageStore.kt:118-130 | ✅ 已修（同批：RoomMessageStore db 类型改 AppDatabase+同事务清理五表；DAO delete*OfConversation+Fake 镜像） |
| AR-11b | P1 | 块指令仅处理 tree.roots | NativeComponents renderParts / BlockDirective.process | 9b0d7be，604 测：row/col/card/降级文本/降级容器接入；不涵盖所有容器，尤其 form、列表、表格须分开判断。 |
| AR-30 | P0 | 生产树 Expr.raw 不含外层花括号，旧处理器只接受带括号的合成测试值 | BlockDirective.directiveKind / ComponentTreeBuilder | 9b0d7be，604 测：兼容两形态并加真实管线回归 ×2；条件/循环首次实际生效，真机待验。 |
| AR-11a | P1 | textContent 把 Expr 拼回字面量→`<text>{x}</text>` 有值也不求值 | NativeComponents textContent | ✅ 已修（1171cd1：scope 求值+fmt 结果/字面量回退） |
| AR-12 | P2 | Expression.binary 无 &&/|| 短路（`false && missing` 误 Err） | Expression.kt binary | ✅ 已修（1171cd1：短路+契约测试） |
| AR-13 | P1 | 工具循环 TIMEOUT 当轮提示 | 旧 ChatScreen runAgentRound；现见 AR-35 | 初版仅当轮提示预算耗尽，不能认定重开后可辨。版本、空输出、取消和统计由 AR-35 接续。 |
| AR-14 | 设计 | DEFAULT_SYSTEM=「沉浸式角色扮演引擎」专属回落（核实：用于 ROLEPLAY/CUSTOM/重生成路径，非所有普通会话——Astra 表述偏宽）；与通用平台定位的冲突需显式场景默认值 | RoleplayPromptBuilder:229 | 🔍 **交叉校准裁决：主代理纠正成立，Astra 撤回旧报告宽泛表述**；剩余=CUSTOM 含义与场景默认值不够显式（统一场景策略：CHAT 中性/ROLEPLAY 明确角色/CUSTOM 用户指令优先——产品定位设计项） |
| AR-15 | P1 | 模型可控渲染负载预算与真实降级 | specs/06 §9～11、05 §9；设备 specs/03 | 🔶 **部分完成**：0642134 初版重开，a 静态准入、b 动态展开、c 表达式、d1 后台静态分段均已有代码与 JVM 证据；d2 动态重算与设备校准待办。普通表格另见 AR-36。 |
| AR-15a | P1 | 逐行重扫、静态超限未取回原文、组件/指令嵌套 | FoldParser / JsxScanner / JsxBlock / ComponentTreeBuilder / ComponentSource | 059f95e 代码及 JVM 通过，70 套 705 测（新增 JsxAdmissionTest 16）。单次有限窗口、分块/消息上限、严格配对与静态配对复用；32 层含 void 叶及指令。已知边界只降该块，不能安全判界则余文只读。原文可翻页及复制，保留 CRLF；渲染测试间已有离线样本，未验设备。 |
| AR-15b | P1 | 跨容器与重组的确定性展开预算 | JsxExpansion / FoldableMarkdown / NativeComponents / BlockDirective.resolveEach | 5dbfb32 代码及 JVM 通过，71 套 727 测（新增 JsxExpansionTest 22）。先验长度再取 List/JSONArray，按消息快照展开并约束迭代、指令访问、节点、跨度、文件卡片、选项与文字量。容器与特化路径消费相同计划，未选不求值、失败或超限显示整块原文，静态表单保留原树校验并复核计划。测过 Compose 快照重算，不等于设备重组和阈值验收。 |
| AR-15c | P1 | 表达式原文、词法、AST 深度、求值量 | Expression / BlockDirective / JsxExpansion / FormProjection；specs/05 §9 | feabb87 代码及 JVM 通过，73 套 753 测（新增 ExpressionBudgetTest、ExpressionPlanTest 各 13）。原文先查、词元 1,024、真实 AST 64 层，同级迭代保持短路。消息快照共用 10,000 步与文字量，路径、集合、累计拼接及选项先限后用，超限退回整块原文，诊断不携值。含 100 项加法、60 层括号、1,024 词元求值、100 个双字段选项与点击复核；未验设备。 |
| AR-15d1 | P1 | 首次和流式静态分段阻塞组合，过期页面仍可写入 | FoldLoad / FoldParser / FoldableMarkdown / NativeComponents；specs/06 §11 | 8541e52 代码和 JVM 通过，75 套 776 测（新增 FoldLoadTest 14、BlockEventsTest 9）。版本、内容和阈值换代，独立结果槽、后台协作取消，预览只显示本次纯文本，异常分页取回原文。每份显示计划挂载后才可写，移除撤销，离散选择与回填另核当前计划。JVM 手动驱动生命周期，不代表实际 Compose 或设备性能已验。 |
| AR-15d2 | P1 | 快照展开仍在组合期；阈值未经设备校准 | componentPlans / MessageScope / BlockEvents；specs/03、06 §11、§14 | **代码+JVM 已交付 5101ff8**：`ComponentPlanSnapshot`/`MessageScopeSnapshot` 只读页快照与 revision；生产 `rememberComponentPlanState` 后台 `Dispatchers.Default` 展开，旧树保留以维持 IME/Slider 焦点，pending 禁离散点击/草稿；旧代回调与页别名隔离；组件树以 blockSeed/节点起始偏移稳定 key。`bash-690e9b5809964069` 全量 81 套 **842 测 0 败/错/跳**，assembleDebug 通过，070131 APK 20,499,338 bytes MD5 `7a3befb6da1c0e80346de1b5916ba0d4`。#15 隔离复验 842 测；组合侧别名登记由 AR-26 替换。仍待设备真实 Compose 焦点/回收/帧耗/堆峰值、阈值校准；动态回填、循环编辑、持久化继续关闭。 |
| AR-16 | P1 | 内容哈希使相同代码块共享折叠状态，流式增长重置键 | RichMarkdown / MarkdownRun | 已修代码并通过 JVM：合并 Markdown 的 AST 偏移映射回版本内块锚点和局部偏移；无消息身份的独立预览仅用局部状态。设备滚动、折叠卡内外切换待验。 |
| AR-17 | P1 | 行首孤立闭合标签（如 `</text>`，常见 LLM 错误）被 jsxBlockStarts 吞并→余下整篇按 JSX 块渲染（表格/图表/文件卡降级丢失） | FoldParser consumeJsxBlock/jsxBlockStarts | ✅ 已修（33e70db：jsxOpenStartRegex 仅开标签+回归测试） |
| AR-18 | P1 | 表达式嵌套缺少保护可能耗尽解析和求值调用栈 | Expression Parser / ExpressionSession | 33e70db、abef805 的词元、一元深度及混合求值保护属初版。AR-15c 补语法、最终结构和独立求值三层防护，平坦链不再累积左深递归，含 64 层真实求值与 65 层拒绝；不代签 Android 设备性能。 |
| AR-19 | P1 | 空表格列宽 total=0 → weight(w/total)=NaN/Infinity 布局风险 | MarkdownTable colWeight | ✅ **防御性加固**（33e70db）——**Astra 裁决降格：TableLayoutEngine 已钳制列宽≥64dp，「全空表必 total=0」为不可达推导**；guard 无害保留，登记为防御性增强+可达夹具待补（不得作为已复现崩溃修复宣传） |
| AR-20 | P2 | 饼图/环图负值、无正总量或非有限值误导 | ChartBlock / ChartRowIntegrationTest | 已修代码并通过 JVM：校验实际绘制的首序列，分母为 Double 真实总量，缺失值不入分母；不可绘制则提示并展示原始数据。直角坐标仍支持负值。 |
| AR-21 | P2 | 折叠、交互状态无限增长，消息删除未清理 | FoldStateCache / MessageScopeCache / MessageDao | 已修代码并通过 JVM：各限 2000；折叠以写入序单项淘汰、恢复默认即释放。VM 按消息/版本 LRU 仅淘汰未编辑项，全有编辑则新块只读提示。软删撤销期、其他分支和分页保护；分批 IO 核对、失败保留。SQLite 语义夹具、KSP 通过，设备 Room/Compose 联动待验。 |
| AR-22 | P2 | 流式中段 idx 和内容长度改变引发状态漂移 | FoldParser / ChatScreen / CanvasScreen | 已修代码并通过 JVM：折叠键改版本内起始行+种类，围栏不带行数；JSX 结构由真实 token 派生。位置不再参与聊天身份，画布含版本；临时流式输出有独立身份，不承诺跨版本恢复。 |

### 3.11 GPT-6.3 Astra 03 报告缺陷台账（2026-12-30 08:20 登记；来源=docs/research/astra/03-gpt63-review-and-recalibration.md，冻结基线 20b0dd0；主代理逐项核实后登记）

> 模型身份：本节发现来自 **Pirten gpt-6.3-astra**（首个真实 Astra 会话，见 docs/MODEL_IDENTITY.md）。修复批提交号在构建验证后回填。

| ID | 严重度 | 缺陷 | 证据锚点 | 状态 |
|---|---|---|---|---|
| AR-23 | P0 | **W0-01 读侧**：生成快照 A→切 B→buildRequestMessages 读活跃分支 B、写侧走快照 A——读写不统一（Astra 现成 JVM 类实测复现） | ContextBuilder:29-35 活读 activeBranchId vs ctx.branchId 写侧 | ✅ 已修（本批）：buildRequestMessages 增 branchId 参数，四生成调用点传冻结快照（autoGenerate/regenerate/runAgentRound×2）+RegenerateUseCase.regenerate 同修+回归测试 ×2（BranchRaceTest 读侧+全链路） |
| AR-24 | P1 | **表单门控漏+草稿覆盖**：submit={false} Expr 形态不识别仍启用/disabled={true} 不识别/无 complete+scope 门；form 回填覆盖非空草稿无撤销 | NativeComponents renderButton/ChatScreen 输入桥 | ✅ 已修（本批）：submit 仅 Bare/Static≠false 启用（Expr→不启用）+disabled=Expr 保守禁用+complete+scope 门；草稿**追加不覆盖**；formDraftInsert seq 包装（连续相同提交也触发） |
| AR-25 | P2 | **AppContainer 初始化顺序**：init 块先于 appSettings lazy 委托初始化→读取 NPE 被 runCatching 吞→冷启折叠阈值丢失（Astra javap 确证） | AppContainer init/appSettings 声明顺序 | ✅ 已修（本批）：init 块移类尾（全委托初始化后） |
| AR-26 | P1 | 控件 id 表达式断链、嵌套实例单层索引碰撞、重复 id 歧义 | ComponentAliases / NativeComponents / MessageScope / BlockEvents；specs/03、06 §14 | 🔶 bba4425、044b5f0、AR-15b/d2 基础上，**#15 代码+JVM 已完成一批**：完整 eachPath；后台统一构造页级计划与别名，不再在组合中反复改 revision；未选、保护、禁用、循环、未闭合及已降级字段不导出声明。跨块歧义禁用，变化的读者只修正一次、共享原总额度，未稳定则连带撤销；控件与真实事件白名单同源，回填复核代次与别名。`bash-d5c7f0a58b3f4821` 全量 82 套 **858 测**零错败跳及 assembleDebug 通过。设备真实重组、焦点、跨版本手势与回收仍待验；索引不是业务身份，循环编辑、动态回填、持久化不开放。 |
| AR-27 | P0 | W2 空库：独立 Agent 需可选、有标识、可使用声明工具、看得见来源 | specs/07 §3、§7～10；w2-entry-check-20261231 | 27a 工具契约已接（326122a）；27b 绑定读写和选择器已接（181bf2a），AR-32 补输入区标识、失效回落及非 CHAT 说明；27c 单 Agent 轮可分发（eb8cb83），预检、手动搜索、正文引用链及版本终态已接（AR-32～35）。27d 空库设备验证待用户授权安装，另需可用模型；不把 Bing 兜底等同必有结果，也不把工具命中等同模型已引用。 |
| AR-28 | P2 | 手动搜索/测试连接：UI 主线程写 tool_runs 异常被吞，手动搜索缺会话归属 | ToolRunRecorder / SearchInjectDialog | 104b9ba（600 测）：suspend+内部 IO、取消路径 NonCancellable、会话归属；仍待设备 Room 实证。 |
| AR-29 | P2 | ①长章节吞 JSX ②错闭误判 ③重生成借旧版本 scope | FoldParser / ChatScreen | 49c0064（602 测）修①②；恢复批补 void 元素与③：已闭合的流式块也可能误用旧状态，故重生成明确断开旧 scope 和提交器，不改生成状态机；真机待验。 |
| AR-31 | P1 | 表单静态收集与实际显示不一致：条件/迭代、嵌套、同名覆盖、敏感输入、必填、滑块超界和占位选项 | FormProjection / NativeComponents / FormSubmitTest | 044b5f0 已落静态范围（specs/05 §8；629 测）：仅明确 submit → “填入草稿”，点击重验，Blocked 不携带部分值。禁用字段不收、内外表单隔离，拒绝协议内 inputType 密码/未知类型、mask、表单内条件与循环、冲突名称、无效值；滑块和选项同源校验。新增 8 测。AR-15b 补条件包围的表单拒绝回填及同计划旧快照回调拦截；AR-15c 补表单复核共用选项求值额度，超限拒绝。AR-15d1 补显示计划移除时撤销事件，手动生命周期通过。**未验**：实际换版与回收、设备交互、超大表单重组开销；不承诺检测普通文本内容中的秘密。 |
| AR-32 | P1 | 单 Agent 启动/停止竞态、绑定读写竞争；预检挂起才占位，provider 创建不受 finally 保护 | ChatTurn / ChatScreen.launchGeneration / ChatTurnTest | fb855d6 代码与 JVM 通过（64 套 639 测，新增 10）。单 VM 同步占位，六个生成入口和绑定互斥；发送事务、草稿回执、快照路由、双取消、按所有权清理、已完成落库后防重复 partial，智能体覆盖配置时不向另一配置旁发标题。旧群聊检查至置位无挂起，非同型窗口，但共用入口互斥。**待验**：真实 Room 事务/Compose 与取消时序（specs/03 T5a/T5b/T6a）；不保证跨 VM 互斥、后台标题/记忆取消或独立刷新整体时序。 |
| AR-33 | P1 | 手动搜索滞留、升为 system、短历史可能旁发独立提取模型 | TurnSearch / ChatScreen / PostTurnUpdater / AgentLoopOrchestrator / PromptEngine；specs/07 §8 | a896252 代码与 JVM 通过（65 套 652 测，新增 13）。只随新消息，成功入库消费同一份，停止/重试不复用；群聊拒发，普通/绑定只给明确目标，资料仅进入目标 user 版本副本。不直接进入提取请求或诊断预览；提取仍含用户问题和最终回答，模型复述及派生工具参数不在过滤承诺内。#72 [边界](research/review07/draft-receipt/README.md#L27-L46)：同文新资料没被旧回执清除；不保证事务里读到的线和站仍是点发前所选。真实配置、Room 与交互待 specs/03 T6b～T6d。 |
| AR-34 | P1 | 工具结果 `[ref:…]` 只触发补拉，缺 Markdown 到引用展示的路径 | ChatHistory / CitationLookup / MarkdownSources / FoldableMarkdown / FoldParser；specs/07 §9 | 64ceb73 代码与 JVM 通过（67 套 669 测，新增 17）。GFM 显式标记按序去重，原文不改，代码/链接/独立 JSX 排除；已登记、缺失、查询失败分明，网页只在点击后打开。窗口串行读、本会话分批补齐后同消息发布，空轮重查保留已载入页。真实工具实现（假搜索提供方）→登记→历史重载→来源卡纯投影有 JVM 证据。**待验**：真实网络、Room、Compose 点击与重开（specs/03 T4a～T4c）。 |
| AR-35 | P1 | TIMEOUT 与普通正文重开后不可区分；取消时无可辨 partial | AgentReply / AgentLoopOrchestrator / StreamControl / AgentReplyUi / ChatScreen / StatsScreen；specs/07 §10 | 186f837 代码与 JVM 通过（69 套 689 测，新增 20）。绑定与群聊在冻结分支单次提交，版本带运行 ID 与终态。预算耗尽空正文亦留状态卡；取消只保留当前无工具信号的非空正文，不读节流末值。未完成版本不入后续请求；统计区分成功、停止、失败。四协议以本地 SSE 拦截实测。**待验**：设备 T5c～T5e；非流式无增量，未到达的工具信号不可预判，不保证杀进程保存，也未验真实网络、Room 与 Compose。 |
| AR-36 | P1 | 普通 Markdown 表格补空和长按图片导出未限面积（专家 #10 代码核查，非历史报告） | 见 specs/06 §12～13、设备 specs/03 | 🔶 5eb50e3 a/b1 代码及 JVM 通过，78 套 805 测（+29）；31c9a96 b2 代码及 JVM 通过，81 套 839 测（+34）。与 AR-19、JSX 额度不同。设备验收仍待办；非设备崩溃实证。 |
| AR-36a | P1 | 宽表头 × 大量短行在折叠前补空；另发现合法 `[ref:…]`、数组或未闭合标记可让行内扫描游标停滞 | TableAdmission / FoldParser / FoldLoad / FoldableMarkdown / MarkdownSources / InlineSpans | 代码及 JVM 通过。后台按单表和消息总量在补空前查原文、行、列、面积；受限原文保留 CRLF、分页且不进入图链、来源或交互。按表块数约束退化卡片。长章节识别无前导竖线表格；行内扫描消费未匹配字符、限制嵌套范围。TableAdmissionTest 18 + InlineSpansTest 5。实际测量和流式性能未验。 |
| AR-36b1 | P1 | 导出单张 ARGB 位图无尺寸上限 | TableImagePlan / TableImageRenderer / MarkdownTable | 代码及 JVM 通过。先验最低尺寸，逐行验实际高度，单边 8,192、4,194,304 像素，超限不分配，表头换行用表头画笔，按列预计算对齐，保存后释放位图。TableImagePlanTest 6 只用虚拟尺寸，未验真机与文件系统。 |
| AR-36b2 | P1 | 长按同步导出、超长词换行不完整、逐字分配可截断代理对，保存忽略 compress=false | TableImageText / TableImageRenderer / PngAction / PngExport / PngWrite / LocalSaver；specs/06 §13 | 代码和 JVM 通过。优先自然断点、按字符簇换行，保留词间宽度，区分 GFM 显式左与未指定。表格、普通及组件图片、测试间截图共用单飞，后台压缩，前台退出撤销，不回收屏上图片。检查写入、流和提交；仅尝试清理未提交新项。TableImageTextTest 12、PngWriteTest 14、PngExportTest 8 含故障注入、JVM 临时目录和人工生命周期。**未验**：Android 字库与排版、MediaStore、旧系统文件、进程死亡、实际页面与性能，另见 specs/03。 |
| AR-37 | P1（#31 由 P2 提级） | 未闭合且无尾换行时内框代码提取可少末行甚至为空；CRLF 归一、语言多词影响文件扩展名。文本 UI 同步写，流失败可能遗留下载项，旧版可覆盖同名文件 | RichMarkdown:139–196 / LocalSaver.saveText；[GFM 与等价内框提取](research/review07/12-route.md) | 未修，非真机文件事故，不属 AR-36b2 的 PNG 路径。分原文与去标记源码，核流式、停止、编码、空文件及写后读回；待发布、独占创建、取消清理，不回落相对路径。 |
| AR-38 | P1 | 分段选择的值与当前选项域可能脱节，表达式仍能取到 UI 未选择、草稿不接受的值 | ChoiceDomain / ComponentAliases / MessageScopeSnapshot / NativeChoices / BlockEvents / FormProjection（#16 发现、#17 回归） | 🔶 N-4-3b 代码与 JVM 已过。五例先红后绿：非法初值、别名实际类型、同帧动态换项、同锚跨页异型值与非法事件；实际选项驱动别名、交互、回填，过期不回落默认值。修正沿用原消息预算，声明按可读状态比较，菜单回调额外按选项授权实例校验。旧手势与设备时序待验。 |
| AR-39 | P2 | PART 12 引用 id 仅取 kind 短名、run/step 各前 8 字及序号，重合时全局主键 REPLACE 可覆盖旧登记 | CitationRegistry.deriveCitationId / RegistryDao.upsertCitation / ToolRegistry / CitationEntity | #22 代码核查，非实机事故：例如同种同下标的 `same-run-one` / `same-run-two` 配 `same-key-one` / `same-key-two`。另行评估新 ID 格式、标记长度预算、旧引用与备份恢复兼容、冲突拒绝。AR-6 绑定读取不使用该短 ID；本批未改 PART 12 行为。 |
| — | P2 | **导出非一致性快照**（Astra⑤附带）：buildBackupJson 无事务，并发写入可致快照不一致 | DataManageScreen buildBackupJson | 📝 登记（低风险——导出时用户通常不写入；如需修=只读事务包裹） |

**AR-2 状态更新**（Astra③ 部分通过→本批二轮修复）：①extract 双形态（JSX `ref="…"` 属性形态实测恒空已修）②citationsByIds 会话限定③补拉失败 per-id Failed（failedIds）④首次可见页也补齐（不只旧页）——测试 ×2 新增（双形态提取/failedIds）+cid 镜像更新。
**AR-9 状态更新**（Astra⑤ 可空关联回滚已修）：①citations/bindings 导出 runId/stepId `?: JSONObject.NULL`+导入 `s()` 空安全②五表计数入导入预览（原仅导入后汇总）。

**路线图注记（AR-8 引出）**：N-5（组件身份/状态持久化）由「后置」调整为**控件回路/任何状态持久化之前的前置项**——Astra 独立审查建议+主代理 J8 判断一致；#each 实例身份需要迭代索引穿透渲染路径，属身份层设计，不在本批补丁内假装解决。

**审查方法论注记（Astra §6 共同模式）**：「将错误容错成不存在、将接口当接线、将测数当验收」——缺陷集中在胶水层（Room 异常吞没/Ok 未解包/Expr 重串化）。后续验收按用户动作跨层追踪，不按目录审完即认闭环。

### 3.12 07 穿透审计（#24～59，#60～86 补工程验证与设计对照，冻结 6228b71；全部未修）

证据、合成实验和界限见 [01 §3–5](research/review07/01-evidence.md)。均非设备验收或已知用户事故。正式改动前核权限；禁止使用真实数据复测。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-40 | P0 | W0-09 重开：CharactersScreens.saveAvatar 对旧角色 REPLACE，更换/移除均使字段 2→0。#50：提示“其余内容需点底部「保存角色」”但头像不等；普通改名查写间插入移除，旧引用可回来。#67 [文件联验](research/review07/w0-09/portrait.md#L7-L23)：旧图同址，选图作用域取消无库写、INSERT 回滚，两个结局均能重开读到新图。 | 头像不替换父行只保一处。独立代次、取消不改、普通保存不带旧图、同次提交全成或全弃，验冲突、失败、移除与重建；联验 AR-42/53/142。 |
| AR-41 | P0 | DataManageScreen v3 宣称保留本机独有数据，REPLACE 同父再写子集可丢本地字段和后续消息。双向漏 greeting、分支消息锁；头像路径不等于媒体。#62 [隔离复现](research/review07/w0-09/README.md)：两次同长同数可写第二份；本机冲突 9 例中 8 例提交，1 例强制故障才回滚。 | 同一输入和同一影响才可确认，提交前再核。对照全部父表、外键、自然键和分支位置；合并冲突预检、无损或拒绝、版本兼容和可恢复性另验，不能仅靠事务或计数。 |
| AR-42 | P1 | 角色创建选图回调需旧 ID、空白无法清既有开场白；列表仅标题首字；RP 流式有角色而三处追加未传 speakerId。#76 [署名](research/review07/share-reply/README.md#L33)：改名后保留的聊天导出仍用旧名，列表用新名。合成人物与助手跨表同键，改发言类型也未改变聊天取助手名、列表取人物名。#79 [开场与首答](research/review07/first-voice/README.md#L30-L45)：开场带号，RP 流中有名和图引用，半句、停止、断流、完整重开均无号；跨类同键开场可配助手名人物图。 | 角色库→新建→列表→开场→流式/部分/定稿→续写→切版/重开/导出，分群聊与个人，勿推填旧记录。 |
| AR-43 | P1 | CHAT 空态“和某人开始”仅改角色 ID，不改模式；首发、再生成、后处理条件不同。#79 [选人至请求](research/review07/first-voice/README.md#L17-L28)：普通点人有开场无人设，创建前改回普通无开场仍可把记忆落给藏起的人。RP 勾选同两人改顺序可换主角。[两次判空](research/review07/first-voice/README.md#L47-L60)可把两句开场同交，参与者只剩后一位；问已交后才到的开场仍能排到最前。#81 [联 AR-42、75、100](research/review07/second-voice/README.md#L23-L37)：群聊重做第 2 人，流字段是第 1 人，气泡仍第 2 人。重做和接写都无角色提示，用会话站与首选人温度，接写改存 AGENT 加原人物号。 | 人物绑定非助手互斥；选人、模式、开场同成同弃。核各版请求、执行者、提取归属、同名、撤销、失效与并发；非真实外发。 |
| AR-44 | P1 | ChatScreen:1586 顶栏 inset 参数被注释，外层 padding 未消费。#51 [W/J](research/review07/47-topbar.md)：可用 320dp、模型按钮 110dp、群聊题名行上限 0；只合并入口，长标题仍可挤掉锁。普通配置位与群聊直接发言位在两态横向交集可达 46dp。 | 同机对照列表/画布，量顶部 inset 与内容、不同模式/字体、横屏和 IME；另验锁范围、首用和报错去向、加载与切模式时查阅位置不换成执行。联验 AR-46/139。未测像素、触控或误发。 |
| AR-45 | P1 | 日期分隔按版本日，A-B-A 会同键；回底计数漏前导与分隔；逐条时间仍在。#57 [J 实调列表测量](research/review07/58-turn.md)：净高 240，长问 320 可让末位进度 52 全不见；修正序号，末项 720 仍只到开头。同项内退 80，跟随判断仍可为真。#75 [回程](research/review07/canvas-reply/README.md)：重挂片段请求 3，原答在 2，末答在 4。 | 分验看变动与到末沿、同项回读、旧版编辑/切版、分页搜索、多屏长答、滚动保持、时区与跨日；未在设备上复现跳转或崩溃。 |
| AR-46 | P1 | 版本标签多个状态同文，箭头夹到端点仍写版本；会话锁/关键剧情锁语义不一。#70 [三个选项](research/review07/r07-6/README.md#L13-L17)来源标签、时间、前 40 字相同，末行指向三处，点非当前项接换版而非只读。#75 [缺行回退](research/review07/canvas-reply/README.md#L13-L34)：强制切东、软删、删支未修均可读到换下的西岸新稿；同创建值可取先插的一版。 | 区分浏览、采用、后续上下文和可更改范围；版本状态可读，切换/取消/旧页到达不误写。 |
| AR-47 | P1 | 模型名浅底八色对比预筛均低于 4.5:1，lightSurfaceDim alpha=0，徽章语义色取系统而非应用模式。#85 [浅底选金](research/review07/gold/README.md#L15-L31)发送图形 8.087，搜索随发提示 2.026，通常引用 1.879；同一浅底只切系统，状态警告 2.508→1.507。 | 核实际前景/底色合成及混合主题，无障碍、控件状态、读屏和多设备；先保可读再论材质。联 AR-150，分色样、文字、数据身份和应用状态。 |

#25 补证见 [03](research/review07/03-recovery.md)、[04](research/review07/04-identity.md) 与 [06](research/review07/06-probes.md)。AR-41 另漏预设种类/参数/模型；预览与确认分别读 URI，未验同一输入。只读预检须核全部本机差异、配置和授权边界。AR-42/43 另核同名、改名、删除、导出、模型与 Agent 归属。严重度为风险处置优先级，不表示已有用户事故。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-48 | P0 | #63 [手动](research/review07/w0-09/edits.md)：KSP 列表图钉两向均清旧事件，编辑框勾选保住；状态手改先记历史再更新，后者中止可留假历史，重存可重复。#64 [自动](research/review07/w0-09/auto.md)：更新地点连新旧历史一起空，关系只余新历史；同类型同维度仅省略阶段，保存沿旧阶段也会清旧记。 | 定列更新与审计同一事务，失配、零影响和中断不留半份。比较实际生效的差异并记全。勿把 MemoryEngine 无可达证据的替换路径视为已触发。 |
| AR-49 | P0 | 同角色字段、同范围世界状态及关系的异 ID 同键会替换。#63 同键新建状态换 ID、清历史；编辑改到已占键可留假记录。同角色同键字段会重置注入。#64 自动同键竞写也可替换，关系世界 NULL 则两份并存。同键全局与本场、同会话不同世界的关系，反转无排序读可换命中行。 | 区分创建和编辑，按完整键和代次选目标；空范围与歧义不能猜，冲突拒绝、无损重读。核新建同键、导入、编辑改键及并发。 |
| AR-50 | P1 | 分支项重插为 ABORT。#74 [中段续写](research/review07/middle-reply/README.md#L20-L39)：宿主 SQLite 顺次追加两行后整体 +1 可两次冲突，留完整与 partial 同文两份无挂接；双软删也可。先放后一行再插前一行，同位同锁可成功。#79 [迟到的开场](research/review07/first-voice/README.md#L47-L60)：判空后先答完再插首位，同段冲突留一份未挂接开场。 | 真实 Room 隔离测头中尾、软删、空洞、并发、取消和重试；不依赖 UPDATE 次序，整个动作一次事务，回执不明不再造一份。 |
| AR-51 | P0 | 自动维护默认关。#64 [合成提取](research/review07/w0-09/auto.md)两组各八种开关。只开关系也可在同一序列化体中见他人及日期到期记忆、另一会话状态、画像、底稿与作者注。无世界仅开状态仍问。指定提取站停用但备选可用，首次即有备用收体。#65 [一问跨两版](research/review07/w0-03/README.md)：主答中改手记，提取直查新版，最近对话仍带旧版。 | 独立用途与接收者，核全部来源、时效、无目标、切支、失效、停机和回包再授权。仅本机兼容协议拦截，非实发。 |
| AR-52 | P1 | 默认 final 已脱敏，modulesJson 仍可存前 24 单位记忆摘录并随备份导出。 | 区分全文开关、审计和导出；用合成标记逐面搜索，默认不存正文。未授权不清旧数据。 |
| AR-53 | P1（字段注入回开按 P0 前置） | 旧字段编辑入口/刷新不完整，规则保存重启用；世界书编辑可丢条件与引用，全局预设编辑会扁平化高级字段。#63 [手动保存](research/review07/w0-09/edits.md)：关注入再用同一旧行开 AI 可改，重开注入、原组装器含该字段；先后重读则不含。非真机时序或实发。#83 [合成旧行](research/review07/book-title/README.md#L41-L57)改名，单词拆开，放行条件与更正引用丢失，排序归零；两种前话一份多带旧表、一份漏更正。#84 [全局提示](research/review07/other-line/README.md#L41-L55)：关旁项再开，13 组合成旧行列表和开关同，显式引用 12 组消息仍不同。 | 单项动作定列更新、核身份修订，验证提交、界面回读与实际组装一致。保留同名、停用、未知扩展、取消、连续切换；明确覆盖实际为追加。 |
| AR-54 | P1 | 世界书条件遇同键范围依输入顺序、坏条件放行；世界预算 1 仍可进估算 103 的完整模块。#83 [同级两条](research/review07/book-title/README.md#L11-L27)：表单可建 401+400，取消只带更正，原样存只带旧表。停后再开 18 列相同也换序，本机 SQL 读序不是保证。 | 作用域优先级、平级稳定次序、无效条件反馈、引用递归、实际序列化成本与编辑往返，区分候选/入选/最终请求。 |
| AR-55 | P1 | RP 默认预算 3000，旧锁定消息 3001 时仅余旧 assistant，新 user 及基础 system 均被裁掉，无搜索请求副本仍接受。#60 同一旧答 2999：锁住时只带旧答，解锁只剩新问 2，放得下的基础段未回来。 | 发送前核必要指令和目标版本；超限明示拒绝。不解锁、不隐式删除历史；重生、续写、群聊与独立 Agent 分开验。 |

#27 [四协议证据和稿件走查](research/review07/08-wire.md)、[独立复现](research/review07/09-wire-probes.md)。J 是 JVM 合成试验，W 是生产接线；非事故、非产品修复或设备验收。不得为复测索取真实工具内容或备份。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-56 | P1 | J 搜索全文登记和 8000 单位回填分离；代理对可截成半个，第三项未回填仍可投影。一侧登记失败仍有短码。 | 结构化预选完整项，登记后生成回填，逐协议核实际内容、用途、失败态、空/重 ID 和 Unicode。PART 12 与绑定分别准入。 |
| AR-57 | P1 | J 同轮 3 搜索共 24000 单位，四请求体各超 7 万字节；单轮 66 个轻量调用全执行，v1 编码按设计放弃。轮数/收据上限不是执行与请求总预算。 | 执行前核数量与成本，续轮重算实际协议、上下文及输出预留；超额拒绝，核重试、取消、计费反馈。不可据此估计实际费用。 |
| AR-58 | P1 | J 模型步骤输入默认减敏，工具步骤仍写原参数和结果。W 备份透传步骤、引用与 binding 全资源。AR-5 修复不涵盖该面。 | 分开审计摘要、重开资料与私有备份；用户可理解的保留、分享与删除范围。合成标记核失败/停止/导出，不清真实历史。 |
| AR-59 | P1 | W 聊天到画布只带会话/消息，无固定回复版。会话草稿键不区分分支或对象。#72 [重挂](research/review07/draft-receipt/README.md#L48-L55)：同一控制器换持有器的页面键可取另一页的字、仍带自己的材料。#75 [J 同版表单](research/review07/canvas-reply/README.md)：画布未接来源查询和回填，表单一位，聊天手填两位。重建控制器、保留原输入键，字段一位草稿两位。读失败同空文条件。 | 衔接 AR-46，核同一版时来源一致，未启用能力标只读；过期、错版和目的地变化显式反馈，不隐式采用或发出。 |

#31 [跨路由审计](research/review07/12-route.md)、[可复验附录](research/review07/13-route-probes.md)。另更新 §3.11 AR-37。下列均未修；J 不代表真实 UI 操作、实际存储、分享或已发生事故。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-60 | P1 | J 未闭合代码块吸收下一发言者与正文。#76 [两入口写后重解析](research/review07/share-reply/README.md#L47-L49)：两路各八种，合计八份吞后发言。引用容器内未闭的对照没有。局部改作字面样本保住这组边界。 | 两路统一分享契约，整篇重解析核发言独立、未闭合、嵌套和换行。源文交换另行无损，不改历史。 |
| AR-61 | P1 | J 未闭合 chart / file 围栏已有完整 JSON 就可认成卡，尾注仍在 rawText 却不在展示模型；W 成功路径不回显原文。 | 按合法结束和整段消费准入；流式、停止、尾注、异常、重开，未完成保留文字而不冒充交付。 |
| AR-62 | P1 | J `chart` 围栏与规范 `<Chart>` 分派不同。旧列式 radar 进入 W 柱状分支，类别数和数值数可不等，Float 转换可不再有限。#85 [两条金线](research/review07/gold/README.md#L43-L50)：九条折线互换首尾值，图例与按色记录的折线集合均同；八条时集合不同。未比像素。 | 区分协议与别名，统一类型、轴、对齐和可表示范围校验，错误保留原数据；分辨重色、缺值与同名线，提供可读对应，不撤销 AR-20 的饼图修复。 |
| AR-63 | P1 | J 普通保存按执行时活动分支选父版，强制交错可指向另一稿；KSP 两次写分别提交，pin 缺行更新 0，软删更新 1 仍不可见，未查影响数。#68 [同支旧清样](research/review07/w0-01/README.md#L21-L23)：保存前换同文版，父版也换；同号追加后再存，父版含补句而编辑版没有。 | 所见分支、父版及封存修订、权限与活动行在同一事务复核；冲突保留草稿。另验真实 Room、迟到事件与失败。用户「保存并重发」有外层事务，区别验证。 |
| AR-64 | P1 | W/J 两处单会话分享均在选址后读活动分支，未固定点击时版本。#68 [构文](research/review07/w0-01/README.md#L24-L27)：改写仍列「智能体」名下。#76 [选址与写出](research/review07/share-reply/README.md#L7-L45)：列表重挂丢待选行，保留时回主线程写；聊天另起作业，开流中销毁控制器仍能写。强制交错可输出旧题新文。空流、拒绝、写与关异常缺可靠反馈。 | 明示导出对象与改写来源，变化则重核或取消。核真实文档提供方、系统重建、取消及写后读回，非备份合并 AR-41。 |

#32 [资料问答全路径](research/review07/14-document.md)、[JVM 与 SQL 对照](research/review07/15-disclosure-probes.md)。W 是生产接线，不保证可用；J 仅离线合成实验。无真实外发、用户损失或设备故障实证；以下均未修。不得为验证导入敏感材料、取用户配置或重跑真实请求。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-65 | P0 | W 知识入口只提示角色扮演；导入默认启用、检索不按会话/角色/Agent 限定。J 无角色 CHAT 绑定智能体，不用工具也有全局启用段落与文件名进入四种请求体的系统上下文；普通历史对照无标记。#65 兼容协议：组装后尚未构造调用即停，首答仍见；在首站回包前停，备用及短历史提取仍见。 | 范围先于检索，明确副本、用途和每个接收方，不与指令混排。不同会话、绑定/失效、群聊、备用、诊断、重试、提取和停用后负例；旧资料不默许迁移。兼看 AR-51。 |
| AR-66 | P1 | W 知识导入读完整份才截 20 万，未见显式关闭，提示易被刷新替换，列表与切换均取全库正文。J 错码替换与半个代理对；恢复另无同样上限。 | 有界流与总量、元信息、严格解码、关闭和可见结果；取消、云端未知大小、权限丢失、空文件、重复、末端字符与多文件峰值。 |
| AR-67 | P1 | J 短事实可丢，段尾命中却只交前 400，重复同名可占满两席；DAO 同分顺序不定。 | 在允许范围内稳定排序、完整证据窗、版本和段内定位。短文、数字、否定、重复、相邻上下文、追问与无答案，分别核候选和实际交付。 |
| AR-68 | P1 | J 截断后第 2 条不在消息，明细仍两项；默认摘要按角色正文读为空。W Inspector 取会话最近构建却称「最终发送」，先于附加、协议和结果；纯生成回复重读无文件身份。#82 [两面板](research/review07/why-here/README.md#L41-L54)：南市群内被拒也有构建；逐句被拒与根本未发起却不增构建或统计。两条相反的改时，面板除时刻外相同。 | 分构建/请求尝试/结果/明确引用，按接收方、版本和实际范围核；未核对、缺失、脱敏、失败均诚实呈现，不补录全文。 |
| AR-69 | P1 | W 开关以旧副本整行 REPLACE；强制交错下宿主 SQL 可恢复已删副本或覆盖同 ID 修订。 | 用行版本与影响数验证定列更新，删除、导入、空行、迟到与失败需重读。不是原文件删除或 D7 父表级联。 |
| AR-70 | P1 | W 通用错误重试改走当前 autoGenerate，不固定原动作、接收方和资料。CHAT 重生成/继续按旧设计绕开绑定。J 换同名资料再构建请求改变，原消息重生可保留智能体名而改模型。#73 [错误行](research/review07/saved-answer/README.md#L23-L39)换东线只交东岸旧话，换空主线可交空数组；甲停用后有备用，乙能收到原答里的转述。#74 [同一旧答](research/review07/middle-reply/README.md#L7-L18)继续取到②，冲突后原地重试取到④且没续写指令，重生成只取①。 | 逐动作展示差异与后果，不能以说话者替代模型身份。核当前与旧分支、手动资料、重试、停用、切模型、转述、未提交与已提交失败。 |
| AR-71 | P1 | W 推断：RP/CUSTOM 继续回调直接在 VM 原作用域构建，含同步 Room，预期主线程拒绝；非实测崩溃，不同于 AR-50 后段。 | 仅授权后在隔离设备核无/有角色、准备线程、模型调用次数、错误文案、重试目标和取消；勿在真实历史尝试。 |
| AR-72 | P2（图片输入接入前置） | S/J 构造图片参数，合成 content URI 在两协议以原串入体、另两协议丢项，Gemini 对远端 `.png` 填 JPEG。聊天未见图片输入接线。 | 未支持时明确拒绝，禁止传本地标识或无声少图；验 URI 授权、实测类型、像素、总量、编码、协议能力和失败，不当现版外发。 |

#33 详见 [模型和重试](research/review07/17-attempts.md)、[20 个反例](research/review07/18-attempt-probes.md) 与 [去向变化对照](research/review07/19-address.md)。J 是冻结源码函数摘编和生产组件配合合成 DAO、内存库、**应用层离线拦截**，非完整 VM、网上请求或用户事故。AR-32 绑定互斥不覆盖其他设定，AR-33 手动前缀未随通用重试或提取复用，AR-35 工具流取消不等于普通生成和无工具分支。另补 AR-70：J 重生失败后重试可改成绑定智能体追加，带原答，接着继续又回会话配置。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-73 | P0 | J 首调用内取消，余量 1 时 Anthropic、Gemini 普通流式及绑定无工具再进本机拦截器；流式余量 0 仅一次。#61 换成 503 退避间停：**四协议**这两路都可再进，尚余两次可再进两次。已轮到备用也能在该站重试；工具流仅新建 Call，未执行。 | 一旦停止，不再启动本轮新业务调用；构造前检查与启动交接分验。联验 AR-79/138，另验后台、销毁、重生与继续、工具副作用；不得声称可撤回已经交付的内容。 |
| AR-74 | P1（涉资料时为阻断门） | J 换模型写入前阻塞，带手动搜索发送先获接受，仍去原站，下一条才去新站；未证明界面已显示新站。#72 [反向顺序](research/review07/draft-receipt/README.md#L9-L27)：在甲点发，事务排队时改乙，提交后改回甲，原问与暂存表只在乙被本机截获。W 其他模式和参数也非绑定互斥。 | 切换未决可留稿，不隐式沿旧站或改投新站；核连续点击、持久化失败、迟到、同 ID 改站、重建、分支变化。 |
| AR-75 | P1（涉及资料时与 AR-51/65 联验） | J 群聊导演未选会话配置仍可用表首项。另例标题与导演到甲、发言到丙；RP 主站拒绝后备用作答，提取又回主站。 | 同站异用与同名异站分开，明确真正参与方、材料和授权，后台与换站可独立拒绝，不拿群聊可见历史作同意。 |
| AR-76 | P1 | J 原标题任务晚于人工重命名返回并覆盖手改；W 自动写只查 ID，触发条件不查第一条。#71 [首问](research/review07/first-question/README.md#L36)：默认题名且首次未选，选好另问只取第二问起题，答复请求含两问；重试原问无起题请求。 | 校验用户掌握的标题修订、启动时对象和最新用途，验重复、停机、删除、同名手改和跨 VM。 |
| AR-77 | P1 | J 同站 400 有的适配器重试、有的不试，503 均能再试。主站 401 无增量也能改站；普通空流反而止于本项。 | 先按语义、是否已产生效果、用户许可、预算、操作类型和协议判定，不拿无字当无副作用。核参数降级与不可重放。 |
| AR-78 | P1 | J 普通回答写好，仅统计异常仍可展示生成错误和重试；重试会再带原答并多写 AI 消息。#73 [生成 DAO 与宿主库](research/review07/saved-answer/README.md#L7-L32)：有答缺统计、无答且记错失败、两者都存但模拟失回执可得同一提示。关错和重建不补记，重挂输入不等于重建控制器。 | 区分模型、解析、落库、附属统计。已提交不再默认生成，核单次原绑定、修订、撤权和冲突；分离后不得顺带开启后处理。 |
| AR-79 | P1 | J 增量后同形合成错误帧，三种路径记普通成功，Codex 标 partial；四者正文仍进请求历史。无工具绑定空对象或普通错误含 Canceled 可无错无稿无统计。 | 逐协议有效终态、截断和空答分开；未完成不冒充成功或自动入历史，停止要有本地意图证据。非四端线上格式断言。 |
| AR-80 | P1 | J 同名模型跨站版本均存协议模型串而非配置 ID，按 ID 无法解析。W 当前会话栏、说话者、版本、统计及请求不是一种身份。 | 逻辑配置、修订、接收站、发言者、请求与响应声明分开，旧数据缺失不回猜；核同名、重命名和共享编辑。 |
| AR-81 | P1 | J 会话温度可压角色，但独立 Agent 参数未用；思考选关仍可传 high，四站统计 high 实际只有两体带档。W 应用默认、单次、生成预设不等于已接线。 | 协议能力、参数来源、缺项与覆盖可试算；自定义扩展不能破坏保留字段。核变更、保存往返、必需项、非法范围与服务采用证据。 |
| AR-82 | P1 | J 档位探测收到五次空对象仍列全部支持。W 固定 OpenAI 兼容，批量取消句柄非实际调用者，失败/取消后的部分结果仍可能改能力。 | 探测与保存分开，按站与协议核实，归属同一次调用。失败、取消、旧修订不能覆盖配置；未报错不是支持。 |
| AR-83 | P1 | J 失败统计一行拼 X 配置、Y 站、Z 错误与档位；同一成功上下文累计为 0 却有估算。部分 usage 也可把估算输出标成来自 API。#73 [同一输出数](research/review07/saved-answer/README.md#L41-L54)：只报输入 17 与同时报输出 6 都记 17、6、无合计。输入行能拼甲站和乙的 29，反过来也能拼乙和甲的 18。#81 [同一消息改稿](research/review07/second-voice/README.md#L45)，仍连原发言站统计，版本模型已改。32 份逐句请求未增加统计。 | 逐尝试关联动作、版本、配置和用途；按字段分实报、估算、未知，覆盖范围及成本不可伪装精确。 |
| AR-84 | P1 | J 合成错误回显原问题进入错误状态和统计，W 备份还含错误、地址、扩展字段。限制显示字符数也未限制先读响应体大小。 | 错误先有界读取和脱敏，分显示、复制、诊断、留存和备份验标记；不索要真实配置、日志和备份。 |

#34 [记忆与更正](research/review07/20-corrections.md)、[25 项反例](research/review07/21-memory-probes.md)、[复写校样](research/review07/22-proof.md)。J：摘编生产函数、实际 KSP SQL、宿主 SQLite 外键开、内存消息库与本地拦截合成响应。未做真实 Room、真机、外发或用户事故认定。D11 群聊历史不改；补 AR-51：无世界只开状态也会提取，前 30 条之外还可经短历史 system 进入。AR-33 暂用前缀未直传，转述另算。以下未修。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-85 | P0 | W 手动新增记忆默认无主、无会话。J 自动维护全关，普通 CHAT 绑定无工具智能体四协议请求体均见手记；不绑定对照无。另会话严格 ownerOnly 构建也可收无主。#65 同文异源：主答回包前改过期，兼容协议下一次重试仍有旧手记；问前改过期，问题同文仍在、手记副本不在。 | 新增明确接收者、用途与期限，不以空归属默许共享；坏范围拒绝扩张，旧条只读核对。逐站含转交、后台与停用负例；独立于 AR-65。 |
| AR-86 | P1 | J JSON 缺、空、未知甚至 expired 分类会写「确认」；缺数组时合法的其他字段含竖线也可成确认，表头亦可写。 | 整体结构、类型和证据校验，非法不降为行文本或默认确认；核多对象、空值、截断、数量与 Android JSON 差异。 |
| AR-87 | P1 | J 无主同文反复新增；同角色异会话可互相压住新增，把 B 新话记进 A 冲突事件。日期到期可继续参与判重与提取，分类过期反而查不到原行。 | 按相同授权与时效限定读写和冲突对象，核空谓词、同文等级、多人、世界、自然键并发和恢复；不要误称 B 主请求看见 A。 |
| AR-88 | P1 | J 更正被标未确认但仍与旧话进 system，手改确认后两条均确认。W 管理入口称冲突审计，未见事件与成对裁决接线。 | 证据、候选、采纳与当前有效值分离，支持无结论；核不同来源与角色认知，明示用户改过的部分。 |
| AR-89 | P1 | J 改原答更新了当前历史，分叉和重生正确排除原答，记忆仍可把原话送回。W 无分支或来源版本。 | 分清改稿、未来依据、哪条线和谁可见，核重开、换版、删支、回退与依赖。W0-01 冻结分支不是派生资料隔离。 |
| AR-90 | P1 | J 强制关维护晚于请求、早于回包，仍能提交。删除或分类过期后，同文可重新写新 ID；删记忆不删历史。#64 提取已开始，单项、全部、仅撤状态都仍按原组合写；反过来晚开未加写。#65 主答未回时才开则可出现提取；提取已收体才关，503 后仍可再提取。 | 复核许可、来源与在途任务；分停用、删除、以后禁止采用、已送达。核后台、重启、晚到、重提与恢复。 |
| AR-91 | P1（范围扩张同 AR-85 优先） | J 手改仅改分类未记事件；旧图钉能回写已过期内容并清历史。#63 KSP 事件写失败后再存同稿仍缺事件；删除在查询后则更新 0 行，正文改动续写事件触发外键错，只勾选仍走刷新。查询前已删，旧编辑可重建成无主，重开另一会话严格组装含该条。 | 新建/编辑分离，预期修订与影响数、事件同事务；失效与权限变更拒写。联验 D7/AR-48，非所有独立引擎方法已触发。 |
| AR-92 | P1 | W 删除会话未清记忆，J 删父行仍可导出、压住别处同文；旧内容可留在事件和构建明细。人为缺范围、等级的备份导入可成全局确认。 | 明确保留/随会话移除，列出副本与未决任务。联验 AR-10/41/52，不能推定已有备份缺字段或擅自全删。 |
| AR-93 | P1 | J RP 默认预算 3000、2935 字问题，置顶记忆只剩八点开场前缀，紧随的撤回语与八点半更正均不在请求，明细仍有。#60 另例 2997 未越限，置顶更正只剩「原约七…」。 | 结论、否定和修订按完整单元决策；超限不能只截字，核真实序列化与诊断，勿把记忆置顶当历史锁。 |
| AR-94 | P1 | J 自动生成关系后全表 1、会话 1、管理查询 0，下一轮仍入模。W `of(null,null)` 用两个 `=`。#64 43 个有关系的合成库共 51 行，管理查询全空，本场下问均组装到关系，含可见另一世界关系的例。 | 按授权范围明查，核空/有世界与会话、刷新和可见结果、编辑及历史，不拿不可达操作作验收。 |

#36 [智能体复核](research/review07/23-reviewer.md)、[34 项对照](research/review07/24-reviewer-probes.md)。J 为冻结生产源码摘编、四适配器应用层拦截、模拟搜索和内存替身。没有真实模型决定、外发、设备或事故实证。补 AR-81：合成无工具绑定的自定义 `tools` 键可入三协议根、Gemini 生成参数区，不等于有效声明或工具执行。AR-33 临时材料给定模型转述为查询后仍可入工具步骤（AR-58）。AR-73 不外推至工具流，四协议首调拦截时取消各只见一次。以下未修。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-95 | P0 | W 智能体联网搜索开关称需配置服务。J 开启后零配置，四协议给定查询都走到内置 Bing 地址；自配失败也可改交，成功空列表不改站。#66 [执行前变更](research/review07/w0-08/README.md#L11-L24)：先停用或删默认 B 自主选 A；B 本机 503 则直接走内置取页回调，未试 A。 | 区分手动与自主，列明将交字段、用途、接收者和换站条件，未决不外发。保留可选内置路径；只读给定材料、停用、换站、失败、角色及后台逐项核。 |
| AR-96 | P1 | J 强制换模拟服务，甲站结果可标乙站，同一运行两次同词可去不同站。W 可用性、执行与标签分别解析，进度只报提议项数和工具名。#66：判可用后停两站，自配未构造，内置失败仍写“已尝试 2 种方式”，不能据此数实际交接。 | 固定每次实际执行者、配置修订、查询与结果对应，改站重核；按步骤对照授权、尝试、回填与标签。 |
| AR-97 | P1 | J 工具片段后跟同形模拟错误帧，三种适配器仍进入假搜索并成功结束；Codex 未执行，运行失败。 | 核各协议合法终态与未决信号、截断、无结果、取消和重试；未确认不执行。不是对线上错误格式断言。 |
| AR-98 | P1 | J 搜索失败或未声明遭拒，运行仍可成功；失败例存下“已发出”原话，未见实际发布执行器。工具后空流或模拟保存前失败亦可留成功 run 无答，后者有错误提示。#69 [实际提交两侧](research/review07/a-3/README.md#L11-L23)：声明未调用也可成功无答；两路均可有答无统计。 | 区分步骤、发言、保存、核验、交付与未知，模型说法不是回执；保留保存失败禁重试。核空答、部分失败、无统计、跨页找回。 |
| AR-99 | P1 | W 管理页强调群聊，新建智能体无角色关联选择；专属模型只列前三，工具开关子串读、单项覆盖。J 单改名称、类型与规则，绑定体不变；有多个旧关联只取首个。#80 [旧关联](research/review07/table-talk/README.md#L39-L44)创建次序能换执行站，首个配置失效不会顶上第二个。 | 分开职责、角色与执行者，列明当前能力和模型站点，未知字段不丢；验空库建立关系、停用、同名、旧关联与编辑保真。 |
| AR-100 | P1 | J 两位角色同场，互换旧发言归属，历史 ID 有别，四协议各自两人的请求体序列未变。#80 [两位同名同答先后互换](research/review07/table-talk/README.md#L56)，第三位兼容协议 JSON 相同。 | 在可见范围内表达说话人，核同名、改名、转述、截断及旧版；不裸发内部 ID，不以头像代作者信息。 |
| AR-101 | P1 | J 手工关联 `seeAll:false` 缺列表仍全见；无自己话时仅 `character` 连问题也看不见，`user` 只见问题。绑定普通聊天不读此范围。#80 [含重试](research/review07/table-talk/README.md#L46-L56)，可见末句影响附加要求。#81 [联 AR-118](research/review07/second-voice/README.md#L41-L42)：`user` 仍见 D 站替同人物写的两类话；会话站也选 X，原助手未见的前人答能在逐句路给 X。 | D11 默认不改。划清协议角色、人物和执行者，显式未决不得扩张；逐项核导演、旁路、资料与历史。无现版私密群聊 UI 实证。 |
| AR-102 | P1 | J 导演返回「白羽」却选排前的「白」；长历史取开头可丢当轮问题，导演 400 可无发言无错误。#80 [只勾一位雪照](research/review07/table-talk/README.md#L39-L44)，阿芜的旧关联也叫雪照，回雪照却是阿芜出声。 | 稳定候选键、必要上下文、歧义/缺项/费用反馈；不把点名当转交或授权，联验 AR-75。 |
| AR-103 | P1 | J 对抗三人选轮流，每轮一问两答，三轮均 B、C；人工 parallel 策略仍串行。W 未传连续计数。#80 [第二席失败](research/review07/table-talk/README.md#L10-L21)后重试改排 C、A，同一问最终三个人都答。#81 [多接一句](research/review07/second-voice/README.md#L43)下问也换 C、A；重写未换。 | 按轮次和已发言人续排，核有人缺席、重试、回退、中止、分支与重复点名。不承诺并发。 |
| AR-104 | P1 | J 群聊配置无效可静默跳过；甲成功乙失败，重试又发甲、乙。手工关联时还可重复同一查询。预算耗尽留草稿后仍会轮到下一人。#80 [五例重开同答](research/review07/table-talk/README.md#L23-L37)含没排、跳过、空答和失败；重试可重选、重复、换站。#81 [联 AR-70、138](research/review07/second-voice/README.md#L27-L44)：两席已完，逐句未配站、拒绝或断流再试变整轮；断流半句进重试，停止后才给的余字也能进另问。 | 有整体名单与每人结果，区分补缺、重排与重做；核已完成不重放、依赖未满足不替报成功。联验 AR-70/78。 |
| AR-105 | P1 | W 自主工具步骤与手动工具表不同，未见恢复消费。J 清扫后旧运行失败、步骤仍运行，错误文字可误选，200 条之外清扫项找不到。#69 [模型步骤先结束](research/review07/a-3/README.md#L11-L23)再中断，清扫后运行失败、步骤成功、无答也无可续步骤。 | 明确中断来源、运行归属和各步骤终态；先找事实，未知不自动重放。保留 AR-3 边界与 AR-5 减敏。 |
| AR-106 | P2（开放跨页续跑前置） | J 仅模拟四表清理与在途结果交错，未取消任务，无 run 可再留步骤、引用和绑定并继续模型。未证真机删除流程能到该交错。 | 保留 AR-10 既有清理；另核 VM 销毁、跨 VM、晚到事件、写入影响数及删除后不再启动。不得删真实会话复测。 |

#37 [三入口与回程](research/review07/26-return.md)、[局部对照](research/review07/27-return-probes.md)。J 是宿主 SQLite、摘编生产函数及内存替身、假请求本地拦截；网页另量设计假设。未实测设备、整套 Room、用户使用或真实外发。补 AR-43：新建选人再切普通，隐藏的选择仍随创建传入。AR-33 只随下一条和 W0-01 接受后的冻结不等于接受前已限定目的地。以下未修。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-107 | P1 | W 创建后只刷新，归档页或不匹配的标题过滤可隐藏新会话。J 会话与主线两次提交间强制中断，活动 ID 缺目标且外键检查无错。#71 [生成 DAO](research/review07/first-question/README.md#L40-L44)：主线插入失败，重开有会话行，输入可点发但写失败，稿仍在。 | 验新建、取消、失败、同名和旧筛选下的到达；会话、主线和必要初态原子就绪或可恢复。不自动修写旧记录。 |
| AR-108 | P1 | J 普通无绑定且会话未选配置，问题已留历史、同文草稿已清才报错。选配置无请求，再发另一句，四协议请求各有两句。另例临时搜索无模型后重试无前缀。#71 [空库起](research/review07/first-question/README.md#L15-L34)：入历史后空态直达消失，重开无原错误重试，重打有两份；重试只交原问，另写的稿仍在。 | 明确留稿、本地写入、网络尝试与未来历史范围；未配置、停用、取消、首次配置后返回、重试与另问分测。非选模型即外发。 |
| AR-109 | P1 | J 本地消息搜索实际 KSP SQL 的 ESCAPE 是两个字符，有可比正文时五种入口词均报错；W 失败折为空列表可显示 0/0。#70 [实调 DAO 到文案](research/review07/r07-6/README.md#L15-L21)：宿主 7 错 1 真空均 0/0。 | 隔离 Room 检查 SQL、错误可辨、命中/无命中、通配字面量、空分支、跨支与结果上限。不是标题筛选、知识检索或联网搜索。 |
| AR-110 | P1 | J 内存查询清空后旧命中仍可返回；换支换版同 ID 不含原词。2201 条首条命中，前推十页仍未到，手动再翻才见，重载又回末 200。#70 [仅改驱动转义](research/review07/r07-6/README.md#L21-L38)，两条可见消息间 2299 软删位置，旧待跳经换词、关闭、手动前翻仍能指挥跳转。200 和 201 处均报 1/200。 | 联验 AR-45/46/109/137。查询、分支、消息版本、正文修订和页面代次一致；过期不得跳。精确定位或明说无法到达，区分加载失败、限制与空。 |
| AR-111 | P1 | J 同名两支，输入和手动搜索留在一支，切另一支后明确发送，后者得文且本次请求含暂存资料。#72 [点发之后](research/review07/draft-receipt/README.md#L14-L29)：事务排队时切东、已存后才切回西，问答在东，旧话取东、潮表来自西。未自动发送。 | 衔接 AR-59，草稿、材料和动作对到目标分支、用途和收件者，换支/模型/人物要可核对；未确认不默认转用。 |
| AR-112 | P1 | J 写入受阻时输入换文再回同文，旧回执清掉新输入；最终异文保留。#72 [两页](research/review07/draft-receipt/README.md#L31-L55)实调输入，旧回执清另一页共享稿、不清其局部字。提交后回执前换键重挂，缓存空但刚存的字仍可再发；同键重挂对照为空。 | 草稿所有者与编辑代次一起校验。核同文再写、组字、离开重入、并发回执、冷启和删除，不据此断言真机双窗口已复现。 |
| AR-113 | P2（首用验证前置） | W 聊天未见从供应商页返回即刷新；列表等用的恢复观察器每次装入跳过首个恢复事件。#71 [J 指定事件](research/review07/first-question/README.md#L34-L38)：保留聊天 VM 新增和改名后仍是旧选项；列表重挂读旧题，同一观察器持续在则读新题。非实机结论。 | 分保留 VM、重装观察器、真销毁及前后台，量新增/停用/重命名后的实际可选项、发送目标和草稿，别用重进碰巧刷新代验。 |

#38 [高级配置与用途核对](research/review07/28-layers.md)、[离线复现](research/review07/29-layer-probes.md)。J：摘编生产函数、内存数据、四适配器本地拦截，显式预设和高级字段为合成已有行，不等于 UI 可配。未做整库、设备或真实外发测试。补 AR-41/53：世界条目条件、引用和排序能经 v3 映射往返，但只改标题的保存函数会丢掉三者，原被挡内容随后入选。补 AR-54：触发可跨发言，先引用可截断递归，触发源未入选而下游仍可入选。补 AR-51：提取转述可带预设后缀。补 AR-68/81：Responses 手工模型行顶层 `input_items` 空数组经生产解析可取代消息，界面自定义 `extra` 内同名键不等效。以下未修。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-114 | P0 | W 画像归在角色扮演组，模块与作者注释提示未说明独立智能体用途。J 无角色 CHAT 绑定无工具智能体，维护全关、无记忆与知识，四协议主请求都可带画像、注释和启用的全局模块；不绑定或失效绑定的普通对照没有。#65 兼容协议：主答中清偏好并停模块，短历史提取三项仍见；加十句后仍有尾注。 | 逐字段明确用途、范围、接收站和保留。旧值不隐式扩张；核改站、回落、重试、提取、停用与诊断，不把有角色等同同意。区别于 AR-65/85。 |
| AR-115 | P1 | J 同 id 正常覆盖，若同时显式指定覆盖自己则结果为空，a→b→a 也可消失；成环取决于起点，失效显式 ID 不回落全局。W 五处会话引用，未用角色预设回落。#84 [合成父项](research/review07/other-line/README.md#L41-L52)：同 ID 替父项可占原位，旁项关闭时与单字段对照一致，再开反而换序。 | 先明确缺失、停用、同名、成环与作用范围；预检继承关系和实际合并效果，保留旧语义或明确冲突，禁止静默改全局。 |
| AR-116 | P1 | J 指定头可排尾后，developer 仍属 system，history 位置可无内容、同名类型可占预算却不进消息。作者注释在两协议分项、两协议合并；构建明细不含用户前后缀及注释。#84 [关旁项](research/review07/other-line/README.md#L47-L53)：两种 history 都可从未带变为两席系统段直接带；尾部优先级 110 可从最前变成角色之后。 | 分位置、优先级、内容性质和协议身份；从每次实际用途核对，不支持时说明变化。区分当前试算与 AR-68 上次记录，勿存新全文。 |
| AR-117 | P0（W0-04 重开） | J 无锁和预设时分算正好 3000、合并 3001 仍有请求。另例显式预设、旧 user 锁定，发 3001 字后附加语进了旧 user，新话未入；裁剪后还可拼上事前未预留的要求。#60 [夹具](research/review07/w0-04/README.md)：应拒 50 格中 46 次进拦截器，26 越限，20 缺必要内容但数值未超。作者注释合并可令 3000→3001；继续先丢锁和版号，记录为零也可能只交续写指令 51；再生成中上文以助手收尾，裁后仍可回挂给旧用户句。#82 [两席](research/review07/why-here/README.md#L24-L39)：无锁 2396 字提问，首席有、次席仅剩前席六字答，构建 6/2400。#83 [联 AR-68](research/review07/book-title/README.md#L29-L39)：2314 字提问，只改世界书标题前后都为 2400，后者截在题名内，整句更正消失。#84 [普通全局](research/review07/other-line/README.md#L7-L21)：2333 字提问，关末句后次席 2400→2399，前面的 09:30 变 09:3…。 | 与 AR-55 分测：目标版本、必要段和实际预算逐次终检，缺目标拒发且留稿。核精确边界、前后缀、注释、锁、重生、继续、工具和协议转换，不能只看 total 已重算。 |
| AR-118 | P1 | J 群聊两人，合成显式用户后缀只给首位，第二位可经第一人复述收到同文或由其触发世界书；两次构建间改配置，后者可按新值。#80 [限定条件](research/review07/table-talk/README.md#L46-L56)：看各自可见末条，第二位只见 `user` 时两次都附上，首人重答反而不再有。#82 [联 AR-101](research/review07/why-here/README.md#L7-L22)：同一前话全听倒数第九、只听答话变第七，两份都带前话，后者反而带上世界书更正。#84 [不复述](research/review07/other-line/README.md#L29-L39)：显式指同一合成行，关旁项后提问后缀转两席系统段，单字段对照仍只给首席。 | 区分本次提问、整轮约束、各人可知与可能转述；动态后续须再核。按来源和字段而非搜词识别。D11 不变，不以此声称有私密群聊。 |
| AR-119 | P1 | J 全局编辑加载和写入分别按同名首项；强制交错可错写别行，版本递增仍丢他处改动。缺 id 的两项可一次删掉，generation 同名行也可作为提示。#84 [无同名竞争](research/review07/other-line/README.md#L41-L55)：关旁项即失父项、种类、参数与模型关联，显式取值与仅改开关有别。 | 用类型、稳定 ID、预期修订与影响数，不按显示名重选。隔离复验坏行、取消、迟到、单项改动与二次读取；另验 AR-53 字段保真及画像/注释异步反馈。 |

#39 [补验](research/review07/29-layer-probes.md) 沿原编号：J 四协议调用全局模块添加和切换函数，关闭后绑定请求仍有画像与注释（AR-114）；对绑定回答重生 Y→X，三项均消失，构建记录仍只有 Y（AR-68/70）。角色请求只关闭同一条全局要求，另一条世界材料可由全被挤掉或仅余题名变为带上正文，开着时总估算各为 3001、3002 / 3000，有余量则两边都全带（AR-68/117）。预览应比较实际新增范围，不止条目数；验“只取走不补入”和“允许再排”分开。研究网页展开中途变更时两条回程不一致，是试件的设计反例，不给应用另列缺陷。全部非用户事故，未修。

#40 [两稿一图](research/review07/30-media.md)、[复现](research/review07/31-media-probes.md)。AR-39 补 J：强制同前缀、同序号，两条正文不变，换登记后两张投影均指新图，再换会话同键则旧会话缺失；v14/KSP 宿主内存 SQL 同序。非自然碰撞率。AR-45 回底、59 画布与 72 输入端另核。以下未修，无设备或事故证据。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-120 | P1 | J 单图静态 src 与 ref、query 同时保留，投影选 src，表达式 src 本例改走 ref。W 单图按会话登记取非空 URI，未核为图片种类或落实 §8.1 来源约束。 | 区分登记、展示与准许外取。验证单一来源、授权绑定、媒体类型、错误、失效、重生、重开与画布，不能仅看地址校验或 AR-6。 |
| AR-121 | P1 | W 单图 ref 有效时图像说明用登记名；同一子项入组只读 src，缺省为空。J 轮播项两图只收第一、旁注不在图组模型，循环两格可为同源节点。 | 图组与单图同源同说明，缺图和未知子项保留位置与文字。区分只读首图、可翻和逐处替换；真实手势、读屏、失败与大组总成本另验。 |
| AR-122 | P1 | J GFM 三种图片写法中，引用式和尖括号网址的 IMAGE 下均查不到 LINK_DESTINATION；W RichImage 此时直接返回，成功分支固定说明“图片”。 | 验库实际派发、段内与独行、替代文字、定义跨段、流式、失效和读屏。未证实际整页空白。 |
| AR-123 | P1 | J Compose 800×400 入 200 方格，contain 仍裁去左右；W 长按 PNG 用整张已解码位图，可能带上框外部分，亦非原文件。 | 分清整图预览、保存原件和输出排版，先见实际范围。核方向、质量、权限、同名、取消、发布与写后读回。AR-36b2 写出保护保留，AR-4 像素与并发余项仍待。 |

#41 [跨页视觉与动态焦点](research/review07/32-light.md)、[复现](research/review07/33-light-probes.md)。沿用 AR-45：J 真实列表 Saver 复得索引 4、偏移 217，30 条时暂停不请求滚动；W/J `followBottom` 重建初值配摘编条件却请求 29。回底索引修对也可能顶掉读旧文意图。沿用 AR-47：J 浅色已选页签字、搜索去向、设置分组标题均 8/8 低于 4.5；明暗一致也有弱色。检查透明前景合成、`surfaceTint` 沿用珊瑚、生成内容与操作层区分。以下均未修，非设备或用户事故证据。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-124 | P1 | W 外观八色点未给名称与选中语义、单行无换行。J 余宽与 Compose 约束对照：可用宽 344/360dp、密度 1，末点分得 0/16。#85 [偏好替身](research/review07/gold/README.md#L9-L13)72 组选择和重建标记相同，不能保证换窄窗后还看得见金色。 | 各点可见、可听、可选、重开一致；48dp 不相交，窄窗、大字、RTL、键盘和读屏实测。非已证每台点不到；序号持久化勿直接重排。 |
| AR-125 | P1 | W API 26～28 Activity 导航底按资源明暗，随后图标跟应用覆盖。J 浅系统、深应用、画布假设底与理想白图标约 1.225:1。冷启动也有两套明暗来源。#85 [重读对照](research/review07/gold/README.md#L33)锁深切系统，同一理想图标可到 17.924；不等于实际栏色。 | 主窗口、弹窗、输入法和启动过渡分帧核；双向覆盖、状态栏与导航栏分开。29+ 平台保护路径不可套用旧算式。 |
| AR-126 | P2 | W 设置面板的滑入声明在独立 Dialog 窗口外，和页面可取消返回并非同层；模型选择行用普通点击及圆点，关闭不撤回直连写入。#85 [浅底选金](research/review07/gold/README.md#L24)面板内实点对底 1.941、未选圈 4.501。 | 区分即时设置与只读查阅，验证真实窗内进退、选中播报、关闭时重复点、遮挡、取消与焦点归还。未证窗口完全无动画或已发生误写。 |

#42 [文件与多模态](research/review07/34-parcel.md)、[复现](research/review07/35-parcel-probes.md)。沿用 AR-33/77：J 手动搜索请求前缀在同站自动再试、同轮工具后均可再入体，不是用户点重试。补 AR-72：构造 PNG 四体能回读同一 72 字节，聊天未见选图。AR-120/123：远程图可能自动加载，屏上相同不证明导出范围相同；不上传不是离线保证。仍未修，无设备或真实事故证据。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-127 | P1 | W 完整 `file` 围栏只凭回复展示，打开前未标实际目标、启动失败无反馈。J 同名异站正面同；附加字段未进卡但在分享、备份片段和四体中。 | 区分说明、外链和实际副本，核对种类、目的地、有效读权、启动反馈、读回及分享范围。与 AR-61 未闭合分开；未执行打开。 |
| AR-128 | P1 | J `filecite` 所引网页登记为 Found，界面逻辑仍可给 `L12-3`、`L尾页`；同名文件列表只余两个相同名字。W 未校验目标类型与行范围，两种卡均无定位动作。 | 按来源版、种类、可读性、位置验有效范围；只读或未核不得当成已定位。核画布、无查询、失权、同名、缺项与读屏，保留 AR-2 四态。 |
| AR-129 | P1 | J 合成 Gemini 回包只有图，两条 Agent 路径可成功无稿；夹图时 `第2` 与 `0页` 拼成 `第20页`，另例跨图拼成文件卡。S 统一结果没有媒体次序。 | 保留有序部分与未读位置，禁止跨缺件拼正文和组件。逐协议核流式、非流式、未知、停止、重开、再次入模与分享。联验 AR-79/98，不推断线上发生率。 |

#43 [核对不是交稿](research/review07/36-handover.md)、[复现](research/review07/37-handover-probes.md)。W2 有声明和循环，未见通用审批与 W4 安装、发现、停用链。补 AR-41/56～58/95～99/105/111，非设备或事故证据。以下未修，不试带密钥调用或导入，不真实交稿。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-130 | P0 | W 自定义搜索默认查询模板会将提供的 Key 放进网址，认证方式与模板并非互斥；留空保留旧值，选“无”或改站不保证解绑。#66 [状态](research/review07/w0-08/README.md#L36-L47)：服务 ID、目标修订和用途要分别核；仅无密钥对照走本机拦截，未解密或试连。 | 分离凭据与普通模板，明确目标、方式、用途与移除，改站和恢复先重核。无把握不连接，不拿真实配置复测。仅静态防护提醒，lead 已发勿重复。 |
| AR-131 | P1 | J 同名 A/B 明确默认 B，手动初选 A 自主选 B；模拟空转单项，按钮可用却无选择。合成旧项改名可丢模板语言偏好。W 停用也可点测试、结果无版本。 | 逐入口说明默认适用面，验单项、改站、停用、删除、重建、迟到及编辑保真；不把旧快照当当前许可。 |
| AR-132 | P1 | W/J 手动搜索中按取消无动作，摘编逻辑换到乙问乙站仍暂存甲答并关窗；过长拒收时旧材料仍在。 | 区分在途与下一问、停止后续与拒绝加入；保留来源、目标和版本，验重入、迟回、离页、改发与旧份标识。 |
| AR-133 | P1 | J 成功响应解析段，空列表、路径错等五类含非 JSON 均能提示连接成功零条，非 JSON 还可回填未找到。声明词为字符串可收数值，要求一项可给三项。 | 分传输、解析、无命中、无效与截断；不因解析失败自动另投。核 Schema、按项/轮/服务的实际限额与四协议回填。 |
| AR-134 | P1 | J 合成 OpenAI 兼容同轮不同下标重号，两次搜索都执行并回填同号，一项缺号仍执行另一项；故意让替身返回异号，仍按原号回填。 | 执行前核完整批次、逐项身份、重复语义与对应结果，错配不回填。异号替身是契约反例，非已见真实服务行为。 |
| AR-135 | P1 | J 手动搜索尚在 running 已有 finishedAt；模拟记账写失败无记录也暂存，正常写入的原词随导出片段保留。 | 依动作后果区分可选记录和必须落下的状态，区分清暂存与清历史。核取消、留存范围、启动清扫、晚到与无记录；不重开 AR-28 线程问题。 |

#44 [离开与回来](research/review07/38-away.md)、[复现](research/review07/39-away-probes.md)。J 以真实生命周期库驱动摘编，停观察仍能保存，清 store 不撤销已接受本地写入。补 AR-113：三次保留观察者对每次重装，执行刷新 3 比 0；不推断真机重入必旧。AR-3/4/23/32/35/73/79/105/108/111/112 保留原验证边界。以下均未修，非实机事故或已验证的双窗口操作。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-136 | P1 | W/J 主动重读在途普通半句，历史满足“生成已中断”、尾流也满足显示条件。切空支尾流仍有资格，完整答只写原支。 | 按分支、尝试和内容代次合并，重载、切支、消息重复出现与取消时检验唯一归属；没终态不标已中断。 |
| AR-137 | P1 | W/J 在途版重读后可作检查点的逻辑路径。J 按此建支，原生成继续后两支同版号都从“八点”变整句，宿主 SQL 版本数和创建值也未变。#75 [同号补字](research/review07/canvas-reply/README.md#L13-L34)：直接调用流式更新补「请勿上船。」后，画布保留组合读不到，重挂才有。 | 待写版本不可当封存稿；独立摘取半句须另存并标未完成。核复制、重开、导出、来源与固定位置。不撤销纯 UPDATE 的防级联保护。 |
| AR-138 | P1 | J 两个控制器共享内存历史，乙可在甲未结束时另问，带甲的半句，后来历史显示甲整句。单控制器停止再另问也会带普通 partial。#61 联验 AR-73：四协议共 16 例普通流，停止返回后新尝试才给的答案也落成 partial 并进入下一次主动提问。#72 [另一页未刷新](research/review07/draft-receipt/README.md#L46)时，另问可带本页还没读到的完整一问一答。 | 同一尝试唯一持有、未完成默认不进后续请求；保留所用修订证据。分实际退栈、保存退栈、跨窗、晚到和进程丢失核。 |
| AR-139 | P1 | W 输入行停止和发送占同一末位。J 下一句已写，门释放前再选不新发，释放后按新槽动作可发送下一句。需新动作，非 AR-73 自动重试。 | 操作归属分位；核坐标、重复触摸、键盘、读屏与转场。未实测误发或点击时间。 |
| AR-140 | P2（后台与长答前置） | J 普通流首存后再两次同值更新；相同 65,536 字分 1 与 512 次脏刷新，累计回调长度相差 256.5 倍。 | 观察与保存分离、按增量合并，验末次、取消与异常；监测全链内存、写放大与能耗。不是已测物理写量或峰值。 |

#48 [回程与实际取版](research/review07/43-back.md)、[复现](research/review07/44-back-probes.md)。版本箭头是改所用版，不是只读翻看。未修，非真机事故或真实外发。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-141 | P1 | W/J 同一分支接受发送时用八，左右切回八。两次切换在取历史前完成，四协议拦截体均含八；若在两次之间取历史、请求体形成后才切回，四者均含七。每例一次明确发送，非切换自动发送。#60 入库回执后人为给新用户句换同文版，四协议 JSON 与不切版对照相同，适配前来源不同；同号换文也可进请求。#81 [联 AR-46](research/review07/second-voice/README.md#L7-L21)：接句前、中、后换回第 1 稿，三份重开正文和下问首站 JSON 相同；两句到底接哪稿不同。 | 暂看不改分支。接受时固定可用范围与不可变修订或失配不投，投递前重核读权。验真实数据库和设备时序、取消、重试、重建与同版内容变化，不据当前版猜上次。保留 AR-23；联验 AR-46/59/137/138。 |

#50 [角色编辑](research/review07/45-portrait.md)与[重开对照](research/review07/46-portrait-probes.md)。宿主强制交错，未证实设备时序；候选写法不是产品代码。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-142 | P1 | W/J 角色普通编辑携旧 ID，删除先于查行，保存会按原 ID 重建部分资料；查后再删，普通更新 0 行，调用方不知。移除头像查后再删，晚到替换也重建。#67 [选图](research/review07/w0-09/portrait.md#L25-L36)：先删后选，库中未重建，旧址却已被覆盖；查后再删，选图写回重建人物。与 AR-40 的删字段分开。 | 已有编辑不转新建，删除与失配拒写，按对象代次、预期修订与影响数核对；保住眼前修改，不能无声重建或报成功。验单页快操作、跨编辑、重开和同 ID 再用。 |

#52 [草稿与发言](research/review07/49-draft.md)及[复现](research/review07/50-draft-probes.md)。W 的共存条件与 J 的指定尺寸分开；未证实机发生或命中结果。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-143 | P1 | W/J 找消息与手动搜索暂存可同在；群聊拦发输入，不拦角色轮。列先量非权重项，输入行无保底。示例净高 150、查找 64、标签 23、资料 52，正文、输入及末位分高均 0；运行中末位是停止。 | 分验阻断说明与可执行对象。缩窗、字号、IME 进退、两种搜索和生成中，核正文、组字选区、停止、回程与读屏；不能靠清掉资料让位。联验 AR-44/45/111/112/139。 |

#56 [甲说的八点](research/review07/54-extract.md)与[复现](research/review07/55-extract-probes.md)。补 AR-122：J 段落里直写图的替代串为地址，引用式图带定义仍可在构造串丢位，`第2` 与 `0页` 合成 `第20页`。与 AR-129 丢于接收层不同。无实际触点、选区、剪贴板、外发或事故证据，均未修。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-144 | P1 | W/J 普通段中裸网址和尖括号网址各接空格与“后文”，地址到 18，注释却到 21。给定“文”的偏移 20 依同版定位后查询式取到网址，截下两字仍带注释；具名链接对照不命中后文。 | 视觉边界与操作范围须一致。分验正文、嵌套、连续链接、换行、按住选字、取消、抬起、键盘和读屏；不让普通字变成打开动作。取纯字不携活动去向。 |

#57 [真实接线与局部反证](research/review07/58-turn.md)、[复现](research/review07/58-turn-probes.py)。补 AR-83/98/141：助手等待搜索时切回旧版，两次拦截体仍含原选版，搜索步骤失败仍可交一条成功文字，统计只有一行、取数 3 是输出估算。合成材料无设备与事故结论。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-145 | P1 | W/J 重写流给气泡“八点”，原消息菜单仍交“七点开场”给模拟复制和编辑。先存编辑或先结束重写可互换最终选用版，三版都在。不是 AR-29 表单旧状态。#75 [半句时长按](research/review07/canvas-reply/README.md#L13-L34)：行内画布隐藏，长按回调仍在，先读得旧稿，先完成得新稿。 | 正文、长按、常驻、键盘与读屏动作同一目标，明确旧答与未完候选。核选择容器实际手势、取消、回包、编辑代次与冲突，不按消息 ID 默改现版。 |
| AR-146 | P2（统计可用前置） | W/J 统计按日两组值全缺或全零都得到 0、0，图表的防零上限又作峰值 1。稀疏样本峰从同月 2 日换到 30 日，横位和首尾标记都相同。 | 分开量程和观测值；日期刻度、空白、零、用量未知与跨年可区分，联验 AR-83 估算、表格、读屏和大字。未证实际费用损失。 |

#58 [两馆同名](research/review07/60-destination.md)与[复现](research/review07/60-destination-probes.py)。补 AR-77/80/83：J 同名完整选项不可辨，停用仍能选，选本身不发。名称聚合可合并两站、拆开一站；普通 X→Y 与只走 Y 可有相同最终设置、答复、模型串和除时间、速率、随机号外一致的一行统计。补 AR-113：同一 LifecycleRegistry 保留观察器首次返回回调 1 次，退至 CREATED 重装则 0 次；未证设备转场或旧数据必现。均为受控研究。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-147 | P1（涉资料时为阻断门） | W/J 普通聊天主站合成 400 前，在替身中停用已解析的备用站，仍有一次新的备用请求进入本地拦截器。事前停用对照只走主站。#65 [KSP 读回](research/review07/w0-03/README.md)：角色主答中同 ID 改址，503 后重试沿旧址，后台用新址。非 AR-73 停止后同站再试。 | 先前计划限制最大范围，每次行动前核当下可用性与范围，不许静默新添接收者。验停用生效点、保存失败、同 ID 修订、取消、改站、重建及在途结果，不承诺已开始的可撤回。无真实请求、配置或事故证据。 |

#59 [人物与恢复](research/review07/61-identity.md)、[复现](research/review07/61-identity-probes.py)。补 AR-41/42/53：J v3 映射子集在空库保住已说的开场但丢卡上开场及锁，已知字符串内未知键留、角色层未知键丢。旧档无会话，合并前后十二表各共 17 行，本机独有会话导出署名和下问世界仍变，外键检查无错。补 AR-94/114：原世界关系可因同会话再入构建，本机画像另供，不等于备份独立迁移。均非设备、真实备份、线上结果或事故。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-148 | P1 | W/J 自动关系按全库同名末项定人，开关默认关。给定同一候选，记忆归 A，只改未参演的另一世界同名者 B 更新时间，关系起点从 B 变 A。#64 [收体后](research/review07/w0-09/auto.md) A 才改名，旧称也会写到 B；未知称呼能原样入端点，「玩家→用户」成 user→user。不同于 AR-49 同键替换、AR-94 管理查询。 | 按本场参与范围、提取时的身份修订和一次性标识核，撤权、改名、未参演、重名及保留词不能自动猜。用户可不认定，查候选与实际入模分开；无真实开启或外发实证。 |
| AR-149 | P1（接入下问前阻断） | W/J [未挂接不等于误丢](research/review07/middle-reply/README.md#L41-L63)。确认删非活跃分支只删排列，符合提示。但后续全库“修复”会把其独有消息也列为历史缺陷。另确认修复后，软删过的锁定问句和换下的新稿变为另一线当前可见历史，另问可都给乙。取消对照没有。还会收进 AR-50 两份同文。 | 先核确切原因、版次、候选与去向；无依据不入上下文。软删不是撤回修复；分开核只读、权限、确认变化、回滚和下问。无真实资料或外发验证。 |

#85 [我选的是金色](research/review07/gold/README.md)补 AR-47、62、124～126。以下是合成表格与导图输入，不是原机误读或真实写出。AR-40～150 主列 P0/P1/P2＝12/93/6。

| ID | 级别 | 事实与差距 | 下一验证门 |
|---|---|---|---|
| AR-150 | P1 | W/J [表头不是表里的字](research/review07/gold/README.md#L35-L41)。普通浅底合成格“不开船”首字自带同底六位色，替身解析后对比 1，其余 16.424；图像断行收含标记原格。表头三档能读回，屏上算底未铺，图片强调底另用固定淡紫。#86 [23 张合成表](research/review07/table-proof/README.md#L16-L32)：桌面绘制读回，公告只换目标字 378 像素变，五列外更正反义 0 变。 | 保原文，读字和色样分别验；联原话、表内、画布、导图和重开，核否定、单位、样式、链接目标与输出范围。保 AR-36a/b1/b2 与历史排版约束。 |
| AR-151 | P1 | W/J [表内代码与划去](research/review07/table-proof/README.md#L26-L30)。两种标记各自包同一链接，生产内联串相同，只有带下划线的“不开船”，没有等宽或删线，代码内链接字面量也变了。普通删线、代码对照正常。 | 先分字面量与可解释范围，再核内层链接与删线、色、粗体组合，联验读屏、复制和出口；不把表内下划线当可打开，不混同 AR-144。 |

#86 表格读写与清样：AR-40～151 主列连续，P0/P1/P2＝12/94/6。非设备、用户事故或实际文件写出，未修。
