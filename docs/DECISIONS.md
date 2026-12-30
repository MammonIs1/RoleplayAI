# 架构决策记录（主代理裁决）

> 2026-12-27 06:05。依据：docs/research/01~08 研究报告 + 源码审计。每条含理由与影响面。

## D-A 渲染技术选型（依据 05-rendering）
- **一期：mikepenz/multiplatform-markdown-renderer 0.27.0**（Apache-2.0，Kotlin 2.0.21 兼容已核实，GFM 全量，`rememberStreamingMarkdownState()` 增量流式，AST 节点级自定义）+ **-code 模块**（dev.snipme:highlights 1.2.0，17 语言，增量重算）。
- **二期：re-ovo/bettertext**（KaTeX/highlight.js 移植最强，但需 Kotlin≥2.4 + BOM 2026.x + compileSdk≥36，与 aarch64 aapt2 限制冲突；★6 单人维护，引入时 vendor 化）。
- **解析器底座**：org.jetbrains:markdown 0.7.x（随 mikepenz 传递引入，不单独引）。
- **不引入**：Markwon（停更）、compose-richtext（实验）、tree-sitter（重）、compose-markdown（View 互操作）。
- **Mermaid**：移动端原生渲染不可行 → 降级「图表代码块」+语言徽标；WebView 方案列为可选后置。
- **LaTeX**：短期原文降级；中期评估移植 bettertext 的 KaTeX Kotlin 移植（不引整库）。
- **JSON/XML/YAML**：不走词法高亮，走结构化折叠组件（自研，T-FOLDSYS）。
- **图片**：一期沿用自研降采样（Coil 引入列入二期与 bettertext 同期评估）。

## D-B 设置与配置体系（依据 07-settings-tools，r-conf 五决策点裁决）
- **D1 参数优先级**：请求覆盖 > 对话 > 角色/Agent > 应用默认 > 模型配置 > 协议默认。**现码「角色 genParams 压会话 temperature」判为 bug**（与目标相反），ConfigResolver 上线时纠正。四处重复参数组装段（ChatScreen:258/440/544/730）收敛到单一解析函数。
- **D2 应用默认**：走新表 `app_defaults`（单行），不走 prefs——与备份导出口径一致、可查询。
- **D3 生成预设**：`prompt_presets` 加列复用（presetKind/paramsJson/modelConfigId），提示词预设链 100% 继承。
- **D4 codex tool_call 一期不进**：一期搜索=显式指令路（搜索→注入 PromptEngine 模块→生成，全协议可用）；codex 工具流二期（需 ModelProvider 接口加工具事件，影响四适配器）。
- **D6 modelConfigId 口径**：统一存 configId；读路径兼容旧值（模型名回退解析）。
- **四层落地**：L1=tool_services 表+app_defaults；L2=conversations.settingsJson（新列，工具开关/参数覆盖/genPresetId）；L3=内存 one-shot（下一条失效），审计借 message_versions.paramsJson（现成列补写）；L4=prompt_presets 扩展。
- **工具安全**：SecretCipher 复用、模型参数校验、SSRF 防护（https/禁私网/大小截断）、危险操作确认、全局总闸。
- **MCP 二期仅 HTTP/SSE**（Android 无 stdio）；代码执行=远程连接器，明确不在本地跑命令。

## D-C 消息数据模型（依据 01-audit + 03-sillytavern）
- **v10 已迁移**（无损，全增量）：conversations.settingsJson、prompt_presets 三列、tool_services/tool_runs/app_defaults 三新表。
- **swipe 组语义**（ST 借鉴）：约定「同 parent 的多版本=并列组」，树形表达，无需新列；气泡 ‹2/3› 箭头直接消费 versionCount（数据已齐）。
- **消息级上下文排除**：branch_messages 需 hidden 标志 → **列入 v11**（避免现在动复合主键风险；v10 先不动）。
- **工具事件/附件/折叠状态承载**：metadataJson 扩展（工具事件引用 tool_runs.id；折叠状态内存态为主、持久化后置）。
- **世界书增强字段**（selectiveLogic/position/depth/probability/计时）：列入 v11+，一期先用现有字段。

## D-D 交互体系（依据 02-chatgpt + 03-sillytavern + 07-交互审计）
- **AI 消息去气泡化**（ChatGPT 范式+任务书既定决策）：AI 全宽文档流直排；用户消息保留气泡。
- **锚定菜单替代 BottomSheet 全家桶**：5 个 ModalBottomSheet 中，长按消息菜单/内容块菜单改锚定 Popup（就近、空间自适应）；模型选择器改**右侧滑出面板**（任务书既定）；分支/上下文/Inspector 保留 Sheet（管理类，低频）。
- **版本切换**：气泡内 ‹2/3› 箭头（S 级，versionCount 已齐）+ 长按菜单保留全量入口。
- **编辑语义**：用户消息=保存并重发（已实现）；AI 消息=仅保存/重新生成（已修）。
- **动作行**：最后一条 AI 消息常驻（已实现）；扩展到每条 AI 消息 hover-free 紧凑行（视觉批次落地）。
- **不照搬**（02 报告 §10）：赞踩（无后端意义，暂缓）、编辑自动重发无确认（我们保留确认）、分享=公开链接（改系统分享）。

## D-E 视觉（依据 08-visual）
- **定位**：中性克制通用骨架 + RP 场景层（同令牌双皮肤，绝不做两套组件）。
- **Token 补齐清单**（8 组）：材质组（glass*/scrim/skeleton）、海拔 e0-e5+shadow1-3、文字四级补全（textTertiary/Disabled/Accent）、语义 container 系、code/math 字阶+密度变体、动效曲线对+spring+shimmer、触觉映射六令牌、布局度量（contentMaxW 640dp/bubbleMaxRatio 85%/头像档 20/24/40/56/96）。
- **玻璃材质**：API 31+ RenderEffect 模糊；26-30 实底降级（同布局换填充）；玻璃仅限输入坞+顶栏。
- **审查流程**：ADB screencap → ModelScope 视觉子代理（串行铁律）→ 问题清单 → 修复 → 复检；明暗双主题。

## D-F 工程与代理纪律
> **2026-12-31 宪章 06 更新**：下列组织分工为历史记录；现行角色、代理授权和交付机制见 LEAD_RULES。保留串行截图和 NIM 禁图约束。测试以实际全量 XML 为准，不能以旧数量阈值验收。

- **kimi-k3.1-pro 列入子代理黑名单**（TRANSPORT 三连死）；glm-5.3-flash/qwen4-35b-a3b 存活。
- 子代理只做只读研究/复查；实现全部主代理。
- 截图串行铁律；NIM 主对话不进图片。
- 每批次：构建+90+单测+APK present 交付。
## D7：REPLACE upsert 禁区（2026-12-27，P0 教训）

**规则：对「有 CASCADE 外键子表的父表」，编辑已有行禁止 @Insert(REPLACE)，必须 @Update。**

根因链（真机 P0「回复完毕后必定消失」）：
- branch_messages.versionId → message_versions.id 有 `onDelete=CASCADE` 外键；
- `updateVersionContent` 用 `upsertVersion`（@Insert REPLACE）更新已有版本行；
- SQLite REPLACE = 先 DELETE 再 INSERT → **CASCADE 删除指向该版本的 branch_messages 行** → refresh 后消息消失；
- DB 实证：8/21 条 AGENT 消息成孤儿（有 message+version 无 branch 行），用户消息 0 孤儿（从不 REPLACE）。

同族修复（全部路由 @Update）：角色（character_fields）、世界（worldbook_entries/world_states）、世界状态（world_state_history）、记忆（memory_events）、关系（relationship_history）、供应商（model_configs）。

**推论**：任何新表设计加 CASCADE 外键时，父表的编辑路径必须审查；或干脆不用 CASCADE（应用层已手动级联）。

## D8：mikepenz 0.27.0 能力边界（真机诊断确认）

- **无表格渲染组件**：表格 AST 无渲染器 → 逐格纯文本+重复。对策：自研 MarkdownTable（FoldParser TABLE 段直渲染，绕开库）。
- **MarkdownComponentModel.content = 整篇文档文本**（AST 偏移为绝对位置）：组件内直接把它当块内容渲染 = 每卡渲染整篇（围栏暴露/语言错配根因）。正确姿势：`model.node.getTextInNode(model.content)` 取本节点文本，围栏块再去首尾行。
- 表格/代码修复后待真机复验；bettertext 二期（工具链升级后）可重评表格/流式能力。

## D9：渲染全维度扩展双轨制（2026-12-27，双子代理调研）

**轨道 A——内联白名单（轻、无 WebView）**：自定义标记 `[color=X]...[/color]` 为主 + `<font color>`/`<span style="color:">` 白名单为辅（颜色值经 android parseColor 校验）。理由：解析可控、无 XSS、流式状态机简单、可在 system prompt 教 AI 稳定输出；兼容 SillyTavern 风格角色卡。已落地：表格单元格内（InlineSpans）。全局文本待 R-1。

**轨道 B——WebView 沙箱（重、全能力）**：HTML/CSS/JS/3D（three.js/WebGL）、LaTeX（KaTeX）、mermaid 共用。关键决策：
- loadDataWithBaseURL + WebViewAssetLoader 自定义 scheme（非 data:/srcdoc）；
- **禁算法深色**（会篡改 AI 显式指定颜色，违背「AI 写什么就是什么」）；主题经 CSS 变量桥注入；
- three.js 本地化到 assets + CDN 拦截重定向（离线可用）；WebGL2 运行时探测降级；
- 高度桥 ResizeObserver→Compose state（>8px 防抖）；
- 安全：JS 视为不可信代码跑隔离容器——网络白名单+CSP+无业务桥+隔离存储+renderProcessGone 恢复。

**放弃项**：CSS 全量样式指令（AI 输出 CSS 无标准语义，仅颜色白名单）；compose-html（无成熟 Android 库）；HtmlCompat.fromHtml（废弃+标签有限）。

任务分解见 MASTER_TASKS §3.3（R-1~R-12）。

## D10：画布（Artifacts）架构决策（2026-12-27，双子代理调研）

1. **承载=全屏 Navigation 路由**（Routes.canvas(convId, messageId, versionId?)），否决 Dialog/Sheet/half-sheet：重组隔离（聊天 LazyColumn 不参与）、返回动线天然、状态自然保留、未来 WebView 容器直接兼容。不进 showBottomBar 白名单。
2. **渲染管线复用=RenderMode 参数透传**（FoldableMarkdown(renderMode=CHAT) 默认参数，现有调用点零迁移）；画布模式=不自动折叠（FoldParser 阈值配置化 CODE 40→200+）+全宽表格+代码卡特化（行号/换行/字号）+图片缩放。风险：mikepenz 0.27.0 内部可配置性未验证（T2 前确认）。
3. **性能=LazyColumn 按 Segment 分块**（key=seg.id），千行代码单 item 限行+展开，>5 万字符保护阈值；独立于对话流分页。
4. **版本联动**：画布绑定 messageId 默认跟随活跃版本；新版本提示条；版本列表复用 versionsOf；版本系统本身不动。
5. **收藏=新表 canvas_bookmarks**（v13 迁移），不复用消息版本（语义不同：版本绑消息、书签是用户维度）。
6. **入口**：动作行「画布」+长按菜单兜底；v2 自动检测 chip（FoldParser 阈值判定），不自动弹窗。
7. **工具栏置底**（单手可及）：复制/导出/版本/收藏；HTML/3D 未来做顶栏 Tab。
8. **不做**：公开画廊、协作、行内选中改稿。
9. RP 特色路线（v2+）：小说分页阅读器、角色卡 JSON 树状编辑（画布编辑独立成层，确认后回填，不直接改对话历史）。

完整设计：docs/CANVAS_DESIGN.md（限制清单/入口/版本/性能/分期任务/MVP 验收标准）。

## D11：Orchestrator visibility 默认 seeAll=true 维持（2026-12-29 05:00，A-5 裁决）

**裁决：不收紧默认。未配置 agent 维持 seeAll=true；可见性隔离改为显式的 per-agent 配置能力（后续 UI + W2 审批闸门联动），不是默认值问题。**

理由：
- `visibleHistory` 过滤的是**会话历史**（谁能看到谁的发言），不是记忆——记忆隔离已由 W0-03 ownerOnly 闭环（默认=无主+角色+自己，agent 间互隔离），两者不要混为一谈；
- RP 群聊的产品前提是「同桌皆闻」：收紧默认为「仅自己角色可见」会让所有未配置 agent 听不到其他角色发言，群聊直接失能——这是功能回退，不是安全增强；
- ChatGPT 群聊 / SillyTavern 群聊语义一致（全可见为默认）；A-5 原表述「可见性隔离默认敞开」属范畴错误：敞开的是群聊全可见，那是产品语义而非缺陷。

影响面：**无代码变更**。未来「某角色忽略部分对话」需求落地为显式 per-agent 配置——visibilityJson 的 seeRoles 读侧已支持（Orchestrator.visibleHistory），缺的是编辑 UI 与 W2 审批闸门联动。
