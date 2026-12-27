# 08 · 视觉设计系统与商业产品体验研究

只读研究 · 2026-12-27 · 输入：`docs/design-system.md`（v0.9）、`ui/theme/DesignTokens.kt`、`ui/theme/Theme.kt`、`ui/theme/ThemeController.kt`、`docs/VISUAL_UX_AUDIT.md`
证据等级：**[A]** = 本仓库代码/文档可直接验证；**[B]** = 行业公开共识、多来源一致；**[C]** = 凭记忆/经验推断（含具体色值），采纳前需真机核对。本文不附截图，所有商业产品取值为近似参考值而非抄录。

---

## 1. 商业产品视觉语言分析

### 1.1 逐产品分析

**ChatGPT（OpenAI）** —— 克制到极点的中性系 [B]
- 画布：浅色纯白/近白 #FFF–#F9F9F9，深色近黑灰 #212121 系（刻意不用纯黑）。[C]
- 唯一容器规则：**AI 回复无气泡、全文直排**；仅用户消息有浅灰气泡右对齐。这是全行业最清晰的"读文档"模型。[B]
- 单一强调色（早期绿 #10A37F，2025 改版后基本退到黑白灰 + 少量品牌色），强调色只出现在主操作和品牌点。[B]
- 字体自定义无衬线（OpenAI Sans），层级几乎全靠字号/字重/留白，不用分隔框。[C]
- 留白极大，发丝分割线为主，图标单一线性粗细；空态 = 居中问候 + 少量建议胶囊。
- 启发：克制 = **做减法的纪律**，不是风格；"少即是层级"成立的前提是留白节奏和字阶必须严格。

**Claude（Anthropic）** —— 暖纸感与温度 [B]
- 画布暖米白 #F0EEE6 系（非冷灰），深色是暖棕黑 #262624 系而非蓝黑。[C]
- 标题用衬线体（Copernicus 系），正文人文无衬线（Styrene 系），衬线只用于标题/问候，制造"纸面感"。[C]
- 强调色陶土橙红 #DA7756 系，饱和度中等、偏暖，与米白画布同温。[C]
- 容器规则同 ChatGPT（AI 直排 + 用户软气泡），但圆角、行高、字色都偏暖，"信任感"来自温度而非留白量。
- 启发：**温度感 = 画布色温 + 一处衬线 + 中饱和暖强调**，三件事即可成立，不需要插画。

**Gemini（Google）** —— M3 Expressive 与渐变点缀 [B]
- Material 3 + 动态取色（Material You 跟壁纸），大圆角 24–28dp，Google Sans 系字体。[B]
- 蓝紫渐变只出现在品牌标识、加载动画（渐变星芒闪烁）、极少数点缀；正文区仍是中性画布。[B]
- 用户消息 = primary-container 彩色气泡，AI 回复直排。[B]
- 启发：**渐变是"点"不是"面"**——只在品牌符号和加载态出现一次，其余全部克制；动态色是 Android 端的差异化选项（可作为后续 P2）。

**Character.AI** —— 插画驱动的活泼 [B]
- 品牌紫 #6C4CE0 系，角色封面图即视觉主角，卡片圆角大、字重粗、插画/表情元素多。[C]
- 面向年轻用户：发现页卡片瀑布流、消息区头像 + 名字常驻、气泡更"聊天软件"。
- 启发：**角色存在感（头像 + 名字 + 说话人色）是 RP 产品的核心资产**；但插画密度高、装饰强，不适合作为默认基线，适合作为 RP 场景的可选皮肤来源。

**lobe-chat（开源）** —— 精致卡片与微妙层次 [B]
- 中性灰 + 蓝紫品牌渐变，antd 系令牌，1px 发丝线 + 极轻投影（浅色）构建层次。[C]
- 消息以卡片容器呈现，操作按钮悬停/长按浮现；设置页用侧边导航 + 分组面板，信息密度高但秩序感强。
- 玻璃拟态仅用于顶栏/局部，不污染正文。[C]
- 启发：**"精致"来自一致的小细节**（1px 线、统一圆角、悬停态、快捷键提示），令牌化程度最高的开源样板，其"侧边导航 + 分组面板"的设置组织方式值得借鉴。

**RisuAI** —— RP 氛围与自由度 [C]
- 定位类 SillyTavern 的轻量替代：主题高度可定制（预设主题、自定义 CSS、背景图、逐角色气泡样式与名字牌）。
- 视觉方向是"氛围"：沉浸背景、纸张/羊皮纸主题、衬线正文选项，一致性让位于个性化。
- 启发：**RP 沉浸感的正确做法是"场景皮肤"**（背景层 + 名字牌 + 正文行高），而不是给每个组件做第二套样式。

### 1.2 共性原则（六款交集）

1. **内容即界面**：AI 输出一律直排无气泡；用户输入才有容器。唯一的例外是"双气泡"消费级应用。[B]
2. **单一强调色纪律**：accent 只用于主操作/选中/品牌点；其余全中性。八款无一例外。[B]
3. **层次靠表面色阶 + 发丝线**，深色尤甚（禁投影），浅色允许一档轻投影。[B]
4. **字体驱动层级**：字阶少（6–8 档）、行高大（正文 ≥1.5）、字重对比明确。[B]
5. **圆角是小集合**：2–3 档半径贯穿全应用，半径与元素尺寸成比例。[B]
6. **克制动效**：150–320ms、位移 ≤16dp、流式文本无逐字动画、尊重 reduce-motion。[B]
7. **留白有节奏**：组内 8 / 组间 20–24 / 区块 32+，不做随机间距。[B]
8. **空态 = 一个视觉锚点 + 一个 CTA**，不做多按钮引导页。[B]

### 1.3 差异轴

| 轴 | 冷端 | 暖端 | 本项目建议落点 |
|---|---|---|---|
| 温度 | ChatGPT/Gemini 冷灰蓝 | Claude 米白暖 | 默认中性；RP 可选暖主题 |
| 容器 | AI 直排 | 双气泡 | AI 直排 + 用户气泡（现状延续） |
| 装饰 | 零装饰 | 插画/渐变 | 默认零装饰，RP 氛围层可选 |
| 个性化 | 固定主题 | 用户 CSS | 强调色 8 色板（已有）+ 场景皮肤，不做 CSS |
| 密度 | 极简 | 功能面板 | 中密度 + 分组收纳（学习 lobe-chat） |

### 1.4 Roleplay AI 定位建议（通用聊天 + RP 双场景）

**一句话定位：中性克制的通用骨架 + 可注入温度的 RP 场景层——同一套令牌，两种"场景皮肤"，绝不做两套组件。**

- **骨架共享**：布局、字阶、间距、圆角、动效、组件全场景同一套；通用聊天对标 ChatGPT/Claude 的克制水准。
- **温度注入**（RP 场景 = 会话模式为 roleplay/arena 时）：可选暖纸主题、RP 正文行高加大、说话人名字牌 + 说话人色、沉浸背景（模糊 + 55% 压暗 scrim）；对标 Claude 的温度 + Character.AI 的角色存在感 + RisuAI 的氛围，但全部经令牌实现。
- **强调色**：延续现有 8 色板 [A]；建议 RP 默认暖珊瑚（现状默认），通用聊天可推荐黛蓝/青，随会话模式给出建议但不强制。
- **不做**：双组件样式、每页独立设计语言、用户自定义 CSS（维护成本 > 收益，RisuAI 的自由度用"场景皮肤开关"即可覆盖 80% 需求 [C]）。

---

## 2. 设计令牌体系（完整草案）

命名沿用现有 `R*` 前缀习惯 [A]，值优先保留现状 [A]，新增项标注 ★。

### 2.1 颜色（明暗双主题）

**中性面（三级表面）**

| 令牌 | 深色 | 浅色 | 用途 | 现状 |
|---|---|---|---|---|
| canvas | #101218 | #F6F6F7 | 页面背景 | ✅ [A] |
| surface | #171A22 | #FFFFFF | 卡片/列表项/气泡 | ✅ [A] |
| surfaceHigh | #21252F | #EDEEF0* | 弹层/输入区/悬浮 | ✅ [A]（浅色语义需澄清：#EDEEF0 现名 surfaceDim） |
| canvasScrim ★ | #000 @ 55% | #000 @ 55% | RP 沉浸背景上的文字保护 | ❌ |

*浅色建议三级为 canvas(#F6F6F7) < surfaceDim(#EDEEF0) < surface(#FFFFFF)，浮层用 surface + shadow2，避免"灰上灰"。*

**文字（四级）**

| 令牌 | 深色 | 浅色 | 用途 | 现状 |
|---|---|---|---|---|
| textPrimary | #F2F3F5 | #17181C | 正文/标题 | ✅ onSurface [A] |
| textSecondary | 65% / 60% | — | 次级说明 | ✅ [A] |
| textTertiary ★ | 46% | 45% | 辅助信息/占位（与 disabled 分离） | ❌（现 faint 38% 一员两用） |
| textDisabled ★ | 30% | 30% | 禁用态 | ❌ |
| textAccent ★ | accent 提亮/压暗至对 canvas、surface 双背景 ≥4.5:1 | 同 | 模型名/选中文字/链接 | ❌（VISUAL_UX_AUDIT V2 直接依赖此令牌） |
| textOnAccent | 由 onAccentFor() 亮度推导 | 同 | accent 底上的文字/图标 | ⚠️ 有函数 [A]，未固化为静态令牌 |

**边框与分割**

| 令牌 | 值 | 现状 |
|---|---|---|
| hairline | onSurface @ 10% | ✅ [A] |
| borderStrong | onSurface @ 18% | ✅ [A]（输入框） |
| focusRing ★ | accent @ 60%，2dp | ❌（键盘导航/读屏焦点需要） |

**强调色系**

| 令牌 | 值 | 现状 |
|---|---|---|
| accent | 8 色板（珊瑚红 #E05D4B 默认）[A] | ✅ |
| accentDim | accent @ 15–16% | ✅ [A] |
| accentText | = textAccent（同一令牌，别名） | ❌ |
| onAccent | onAccentFor(accent) | ⚠️ |
| 8 色板 speakerPalette | ✅ [A] | 需补 onSpeaker（每色推导可读前景）★ |

**语义色（补全容器与浅色变体）**

| 令牌 | 深色 | 浅色 | 现状 |
|---|---|---|---|
| success / successOnLight | #3FA874 / #1E7A4D★ | — | 主色 ✅ / OnLight ❌ |
| successContainer ★ | success @ 14% | success @ 12% | ❌ |
| warning / warningOnLight | #DE9A3A / #8A5A00★ | — | 主色 ✅ / OnLight ❌ |
| warningContainer ★ | warning @ 14% | warning @ 12% | ❌ |
| error / errorOnLight | #D8574A / #B3261E | — | ✅ [A] |
| errorContainer ★ | error @ 14% | error @ 10% | ❌ |
| info / infoOnLight | #5B8DEF / #1565C0 | — | ✅ [A] |
| infoContainer ★ | info @ 14% | info @ 12% | ❌ |

**材质与状态 ★（全新组）**

| 令牌 | 深色 | 浅色 | 用途 |
|---|---|---|---|
| glassFill | surface @ 72% | #FFFFFF @ 76% | 玻璃层填充（§4） |
| glassBorder | #FFFFFF @ 14% | #000000 @ 8% | 玻璃层 1dp 内边框 |
| glassHighlight | #FFFFFF @ 6% → 0%（120dp 顶缘渐变） | 同 | 玻璃高光 |
| scrim | #000 @ 40% | 同 | 弹层遮罩 |
| scrimDrawer | #000 @ 32% | 同 | 抽屉遮罩 |
| skeletonBase | onSurface @ 6% | 同 | 骨架底 |
| skeletonHighlight | onSurface @ 12% | 同 | 骨架微光 |
| overlayPressed | onSurface @ 8% | 同 | 按压叠加（现散落在组件规范里，未成令牌 [A]） |

### 2.2 字体字阶

| 令牌 | 大小/行高/字重 | 用途 | 现状（Theme.kt [A]） |
|---|---|---|---|
| display | 28/36 Bold | 空态大标题 | ✅ displaySmall |
| titleL | 22/30 Bold | 页面标题 | ✅ headlineSmall |
| titleM | 19/26 SemiBold | 卡片/区块标题 | ✅ titleLarge |
| titleS | 15/22 SemiBold | 行标题 | ✅ titleMedium |
| body | 15/24 Regular（紧凑档） | 消息正文 | ✅ bodyLarge |
| bodyComfortable ★ | 16/25–26 Regular | 舒适密度档（VISUAL_UX_AUDIT 建议档） | ❌ |
| bodyRp ★ | 16/26–27，段距 8–10 | RP 沉浸阅读档（行高 1.6+） | ❌ |
| bodyS | 14/21 | 次要内容 | ✅ bodyMedium |
| caption | 12/16 Medium + tnum | 标签/时间戳 | ✅ labelMedium |
| micro | 11/15 Medium + tnum | 脚注（限非关键信息） | ✅ labelSmall（审计建议升 12，注意 V1/V5） |
| code ★ | 13/1.5 等宽，配 codeBg=surfaceHigh、radius 8、内边距 8/12 | 行内/块代码 | ❌ |
| math ★ | 行内 = body 斜体；块 = 16/1.6 居中 | 公式 | ❌（MarkdownText 现未区分 [A]） |

行高规则：标题 1.25–1.35，正文 ≥1.5，中文不 <1.45；时间/统计一律 tnum（已实现 [A]）。

### 2.3 间距（4dp 网格）

- 基数：x1=4 / x2=8 / x3=12 / x4=16 / x5=20 / x6=24 / x8=32 / x12=48 ✅ [A]
- 页面级：screenH=16 ✅、listEnd=72、fabEnd=88 ✅ [A]
- 节奏规范 ★（新增为文档约定）：**组内 8 / 组间 20–24 / 区块间 32+**；消息轮内 8、跨轮 20（与 VISUAL_UX_AUDIT"空间"节一致）。
- 内容度量 ★：`contentMaxW = 640dp`（平板居中正文列）；`bubbleMaxRatio = 0.85`（用户气泡最大宽/屏宽）。❌ 现无任何最大宽度令牌。
- 触达：最小 48dp（审计口径一致 [A]）。
- 头像尺寸档 ★：20（消息行内点）/ 24 / 40（列表）/ 56（角色卡）/ 96（详情头图）。❌ 现散落硬编码。

### 2.4 圆角

| 令牌 | 值 | 现状 |
|---|---|---|
| none | 0 | ⚠️ 隐含 |
| tag ★ | 6 | ❌（行内代码/小标签需要；bubbleTail=6 已存在但语义不同） |
| button | 12 | ✅ [A] |
| card | 16 | ✅ [A] |
| input | 20 | ✅ [A] |
| bubble | 20 / tail 6 | ✅ [A] |
| sheet | 24（顶部） | ✅ [A] |
| full | 999（胶囊/头像圆） | ⚠️ 隐含（CircleShape 硬用） |

规则：半径 ≤ 元素短边一半，胶囊仅用于 chip/avatar/进度条；**禁止全应用 pill 化**（反 AI 感 §5.3）。

### 2.5 阴影 / 海拔

| 令牌 | 深色 | 浅色 |
|---|---|---|
| elevation | e0=0 / e1=1 / e2=3 / e3=6 / e4=8 / e5=12（dp）★ ❌ 全缺 | 同左 |
| shadow1 ★ | **禁用** | y=1 blur=2 @ 6% |
| shadow2 ★ | **禁用** | y=2 blur=8 @ 8%（现文档值 [A]） |
| shadow3 ★ | **禁用** | y=8 blur=24 @ 12% |

规则（沿用 design-system.md §5 并收紧 [A]）：深色一律无投影，层次用 surface 阶 + hairline + scrim；浅色**每屏最多出现一种阴影档**，弹层优先 scrim 而非阴影；投影永不与玻璃层叠加。

### 2.6 动效

| 令牌 | 值 | 现状 |
|---|---|---|
| duration | instant 0（reduce-motion）/ fast 120 / normal 200 / slow 320 / shimmer 1200 | 前 3 档 ✅ [A]，后 2 档 ❌ |
| easingStandard | CubicBezier(.2, 0, 0, 1) | ✅ [A] |
| easingEnter ★ | CubicBezier(.05, .7, .1, 1)（减速进入） | ❌ |
| easingExit ★ | CubicBezier(.3, 0, .8, .15)（加速退出） | ❌ |
| spring ★ | dampingRatio 0.85 / stiffness 380 | ❌（仅拖拽/FAB 类用） |

场景映射 ★：按钮/开关 120 standard；消息入场 200 enter+8dp；弹层/抽屉 320 enter（scrim 独立 150 淡入）；版本/分支切换 200 + 6–8dp 位移（审计 M3 口径）；骨架 shimmer 1200 linear 循环；光标闪烁 800ms；reduce-motion 全部降为 0ms（沿用 §6 [A]）。

### 2.7 触觉映射表 ★（全缺 [A]，现仅 CopyButton 有触觉）

| 令牌 | 效果 | 场景 |
|---|---|---|
| hapticSelect | 轻敲 tick（CLOCK_TICK） | 选项/开关/segment/滑块过档 |
| hapticConfirm | VIRTUAL_KEY 20ms | 发送、保存成功 |
| hapticSuccess | 双 tick（间隔 60ms） | 复制成功、生成完成 |
| hapticError | 双重震（40ms × 2） | 删除确认、生成失败 |
| hapticLongPress | LONG_PRESS 30ms | 长按唤起消息菜单 |
| hapticSnap | CLOCK_TICK | 版本/分支滑动过档 |

实现注：Compose `HapticFeedbackType` 覆盖不了的全部走 `VibrationEffect`；遵守系统触觉总开关；同一动作只发一次（审计 M4 口径：复制只反馈一次）。

### 2.8 与现有 DesignTokens.kt 的缺口对照（Top 8 加粗）

| # | 缺口 | 证据 | 影响 |
|---|---|---|---|
| 1 | **材质组全缺**（glass/scrim/skeleton/overlayPressed） | DesignTokens.kt 无任何对应 [A]；design-system.md §5 有 glass 但代码未落地 | §4 材质规范无从引用 |
| 2 | **海拔/阴影令牌全缺** | 无 e0–e5 / shadow1–3 [A] | 浅色投影各自硬编码，深色禁投影无令牌级保证 |
| 3 | **textTertiary/textDisabled 缺失，textAccent 缺失** | 文字只有 3 级 [A]；审计 V2 可读强调色无令牌 | 占位/禁用/辅助一员两用；小字用 accent 对比度 2.19–3.75:1 不达标 |
| 4 | **语义色只有主色**：container 系、warning/success 的 OnLight 变体全缺 | 仅 errorOnLight/infoOnLight [A] | 状态提示只能靠裸色文字，浅底 warning 对比度不足 |
| 5 | **code/math 字阶与密度变体缺**（bodyComfortable/bodyRp） | Typography 无 mono 风格、无舒适档 [A] | Markdown 代码块样式漂移；中文阅读档单一 |
| 6 | **动效只有单一 easing + 3 时长**：enter/exit 对、spring、shimmer 时长缺 | RMotion 仅 fast/normal/slow + 一个曲线 [A] | 进出场同曲线显"钝"；shimmer 无规范时长 |
| 7 | **触觉映射全缺** | 仅 CopyButton 一处 [A] | 触感不成体系，各组件随机 |
| 8 | **布局度量令牌缺**：contentMaxW / bubbleMaxRatio / 头像尺寸档 | 全部硬编码 [A] | 平板适配、气泡宽度、头像规格无单一事实来源 |
| 9 | focusRing、tag=6 圆角、full 圆角、textOnAccent 静态化 | 隐含/函数态 [A] | 键盘焦点、小标签无规范 |
| 10 | onSpeaker（说话人色上可读前景）未推导 | speakerPalette 裸色 [A] | 名字牌文字对比度风险（金色系） |

---

## 3. 关键页面视觉规范

> 度量一律引用 §2 令牌。每条规范都给出可验收的数值。

### 3.1 聊天页（核心页）

**结构**：状态栏透明（Edge-to-Edge 已实现 [A]）→ 顶栏 → 消息流（canvas 底，全出血）→ 输入停靠区。

**顶栏**：高 56dp，canvas 底，滚动后升为 surface + hairline 底边；左返回 48dp 触达，中标题 titleS 单行（长按出全名），**模型名作为副标题 micro 色 textTertiary**（修复 V3 的重复显示：输入区不再显示模型名 [A→审计]），右溢出菜单 48dp。

**消息流**：
- 内容列最大宽 contentMaxW，水平居中；手机上左右边距 screenH=16。
- **AI 消息：无气泡直排** [B 定位]。结构 = 名字行（8dp 说话人色点 + 说话人名 caption 色 textTertiary + 时间 micro）→ 正文 body / bodyRp。名字行仅在说话人变更时出现；连续段落 0 名字行，段距 x2=8。
- **用户消息：气泡**。右对齐，最大宽 85%×内容列，surfaceHigh 底、bubble=20 圆角、靠右下收角 bubbleTail=6，内边距 12/12；文字 textPrimary。**用户气泡保持中性色**（对标 ChatGPT），RP 场景可选 accent @ 10% 染色——但不放大 accent 文字对比问题（气泡内仍用 textPrimary）。
- 跨轮间距 x5=20；同一说话人连续消息间距 x1–x2。
- **操作栏**：仅最后一条 AI 消息常驻（对标 ChatGPT），其余消息收进长按菜单（现有 ModalBottomSheet 行为 [A]）。常驻栏 = 图标行 24dp 图标 / 40dp 触达 / 色 textTertiary→按下 textSecondary：复制 · 重新生成 · 继续 · 分支；版本数 >1 时在消息尾部显示 `‹ 2/3 ›` 胶囊（micro + tnum）。
- 流式生成中：正文尾部 2dp×1em accent 光标 800ms 闪烁；无逐字动画（§2.6）。

**输入停靠区**（全应用唯一常驻玻璃候选，见 §4.3）：
- 容器：surfaceHigh（或 glassFill），radius input=20，边框 hairline→聚焦 borderStrong，内边距 12/16；
- 草稿编辑区 body 行高 1.45，placeholder textTertiary；
- 右下发送键 44dp 圆（full 圆角），可用态 accent 底 + textOnAccent 图标，禁用态 accent @ 12% 底；流式中变停止键（同尺寸，error @ 14% 底 + error 图标）[C 视觉建议]；
- 上沿与键盘之间不留缝（imePadding 已有 [A]）。

**快捷胶囊行**（现有横向 chip 行 [A]）：限一行可横滚，chip = outline 1dp hairline + radius full + 高 32dp + caption 字；选中态 accentDim 底 + textAccent 字。

### 3.2 模型选择器（右侧滑出面板规格）

**载体**：右缘滑入面板（ModalNavigationDrawer 类），非底部弹层——理由：模型列表是"浏览+切换"任务，右面板保留消息上下文可见性，且为后续"会话设置并入右面板"铺路 [C 设计判断]。

**规格**：
- 宽度 min(360dp, 屏宽 85%)，全高，surface 底（深色不用玻璃）；左缘 1dp hairline；滑入 320ms easingEnter，scrim scrimDrawer 32% 独立 150ms 淡入；返回手势/ESC/点 scrim 关闭（退出 240ms easingExit）。
- 头部：标题 titleM"选择模型" + 关闭钮；下方搜索框（input 圆角、borderStrong、放大镜 20dp）。
- 列表：按供应商分组，组头 caption + textTertiary + 上下 x3=12；条目高 ≥56dp：模型名 titleS，副行 caption（供应商 · 上下文长度 · 标签），选中态 = 右缘 radio accent + 行底 accentDim @ 50%；收藏星标 40dp 触达。
- 尾部固定入口："管理模型" 行（48dp，右侧 chevron）。
- 状态：加载中骨架（§3.7）；空搜索结果 = 空态（§3.6）微缩版；长模型名中段省略。
- A11y：面板语义名"模型选择器"，条目选中态广播，TalkBack 焦点入面板。

### 3.3 对话设置面板

- 载体：底部弹层（高频快捷调整），sheet=24 顶圆角，surfaceHigh 底，高 ≤ 60% 屏高可滚。
- 分区（每组之间 x6=24，组内行高 48dp + hairline）：
  1. 会话模式：三段 segmented（聊天 / 角色扮演 / 竞技场），选中 accentDim + textAccent；
  2. 温度：滑块 + 数值 caption（tnum），过档 hapticSnap；
  3. 思考级别：单选行（继承/关/低/中/高）；
  4. 上下文预览入口行（右 chevron）；
  5. 高级（折叠）：分支管理入口。
- 规则：每行一个决策点；破坏性操作（清空对话）不放本面板，收进会话溢出菜单并以 error 文字呈现。

### 3.4 设置页

- 结构采纳审计 V6 方案：**同类设置合并进一张 surface 卡（radius card=16），行间轻 hairline，组头 caption 悬挂卡外**；行 = 图标 24dp（线性、单粗细）+ 标题 titleS + 副题 bodyS/textSecondary（≤2 行）+ chevron，行高 56dp。
- 分组：外观（主题/强调色/密度）、模型与供应商、数据、关于。每组前留 x6=24。
- 强调色选择：FlowRow 两行四列，色块 32dp 于 48dp 触达区内，选中外环 focusRing + 勾（修 V1 [A→审计]）；每色附色名语义。
- 破坏性项（清空数据）独立"数据"组尾部，error 色，二次确认对话框（现有 ConfirmDeleteDialog [A]）。
- 禁止：每行一张带边框卡（现状 [A]）、图标彩色化、行高 <48。

### 3.5 角色卡

- **列表卡**：surface 底 + radius card + 1dp hairline（不用投影）；横向布局 = 头像 56dp（radius 12，或圆）+ 名字 titleS + 一句话设定 bodyS/textSecondary 两行截断 + 标签胶囊（tag=6 圆角、hairline 边、caption 字）；卡内边距 16；按压 overlayPressed 8%。
- **封面图（可选）**：仅当角色自带立绘时显示 16:9 顶图，图上文字区压 canvasScrim 55%；**默认无图角色绝不生成渐变占位**——用说话人色 10% 底 + 首字母 avatar（反 AI 感 §5.11）。
- **详情头**：头像 96dp + 名字 titleM + 作者 caption；问候语 bodyS 斜体块（hairline 左缘 2dp accent）[C 视觉建议]。
- 交互：整卡可点 48dp+ 触达；长按出"编辑/导出/删除"底部菜单（复用消息菜单样式）。

### 3.6 空态

- 单一范式：图标/插画位 96dp（线性 1.5dp 描边，单色 textTertiary，accent 只允许一处）→ 标题 titleM → 说明 bodyS/textSecondary ≤2 行 → 主按钮（accent 底、onAccent 文字、radius button）。
- **最多一个主按钮 + 一个文字链接**，无次级按钮堆叠。
- 垂直居中于剩余空间，不贴顶（修 V5 的"固定顶间距" [A→审计]）；键盘弹出时仍可滚动到达按钮。
- 三个必备空态共用此范式：创建角色 / 新建会话 / 选择模型（V5）。

### 3.7 加载骨架

- 骨架 = 目标布局的同形剪影：底 skeletonBase、微光 skeletonHighlight，radius 随目标（行 8、卡 16、气泡 20）；文本行高 = 1em(body)，宽度序列 100% / 85% / 40%。
- 动效：shimmer 1200ms linear 循环或透明度 0.5→1 脉冲 800ms；reduce-motion → 静态色块。
- 使用位：模型选择器列表、角色列表首载、统计图；**消息流内生成中不用骨架**（已有流式光标），列表内禁止转圈 spinner 与骨架混用。

---

## 4. 材质与高级效果（液态玻璃 / 实时模糊）

### 4.1 方案 A：API 31+（Android 12）RenderEffect 实时模糊 [B]

- Compose 实现：背景层 `Modifier.graphicsLayer { renderEffect = RenderEffect.createBlurEffect(rx, ry, Shader.TileMode.CLAMP).asComposeRenderEffect() }`（或 `Modifier.blur()`），模糊半径 24–40dp。
- 玻璃层叠法（自下而上）：被模糊内容 → glassFill（surface @ 72%，深色）/（#FFF @ 76%，浅色）→ glassBorder 1dp 内描边 → glassHighlight 顶缘 120dp 渐变高光。文字直接排 glassFill 上，不再叠 blur。
- `BlendColor`/混合仅用于给玻璃加 4% accent 染色（可选装饰），**不参与可读性方案**。
- 性能红线 [C 经验值]：半径 ≤40dp；同屏玻璃层 ≤2；列表滚动中如掉帧，降级为静态 surface（检测：滚动时帧率或低端机标志）。

### 4.2 方案 B：API 26–30 降级 [B/C]

- 实时内容后模糊在 26–30 无 RenderEffect；RenderScript ScriptIntrinsicBlur 已弃用且只能模糊静态位图。**结论：不做运行时近似，直接换材质**：
  - 默认降级材质 = surfaceHigh 实底 @ 92–100% 不透明 + 1dp hairline + 无高光。布局、圆角、边框与玻璃版**完全一致**，只换填充（避免两套布局）。
  - 仅"静态图片背景"（RP 场景背景图）允许一次性预模糊：26–30 用 RenderScript 对下采样位图模糊一次并缓存；31+ 用 RenderEffect。
- 判定：`Build.VERSION.SDK_INT >= 31` 单点开关，封装成 `GlassMaterial` composable，组件层无版本分支。

### 4.3 分层材质规范（何时用什么）

| 层 | 材质 | 深色 | 浅色 |
|---|---|---|---|
| L0 画布 | 实色 | canvas | canvas |
| L1 卡片/列表项 | 实色，无模糊无投影 | surface + hairline | surface + shadow1(可选) |
| L2 浮层（sheet/抽屉） | 实色 + scrim | surfaceHigh + scrim40% | surface + shadow3 |
| L3 停靠玻璃（仅 2 处：聊天输入坞、滚动后的顶栏） | 玻璃 | glassFill 系（31+）/ surfaceHigh 实底（≤30） | 同 |
| RP 沉浸背景 | 图片 + canvasScrim 55% + 可选预模糊 | — | — |

**防滥用规则**（每条可判违规）：
1. 玻璃层禁止覆盖正文消息流（只允许停靠区与顶栏两个位置）。
2. 玻璃上文字对**最亮背景内容**仍须 ≥4.5:1（取玻璃后最坏情况合成色校验）。
3. 玻璃不得与投影、渐变三者同元素叠加；最多玻璃+1px 边+高光。
4. 玻璃面积 ≤ 屏 50%；同屏 ≤2 层。
5. 省电模式/低端机/ reduce-transparency 一律回退实底材质。

---

## 5. 反 AI 生成感清单（每项 = 判定标准 + 修正手法）

| # | 检查项 | 判定标准（出现即违规） | 修正手法 |
|---|---|---|---|
| 1 | 默认模板感 | 任意两页首屏结构完全同构（居中标题+按钮+卡网格三件套） | 每页按内容定布局：聊天=流、列表=行、统计=图；空态是唯一允许的居中范式 |
| 2 | 卡片堆叠 | 卡里套卡（容器嵌套 >2 层）；同一屏 70%+ 面积被描边卡覆盖 | 用间距+hairline 分组，容器最多一层；设置页改组卡（§3.4） |
| 3 | 圆角过度 | 小元素 radius ≥ 短边一半；全应用 pill 化 | 半径只用 6/12/16/20/24；胶囊仅 chip/avatar；半径随尺寸（§2.4） |
| 4 | 阴影过重 | 深色出现可见投影；同元素阴影叠 scrim；透明度 >12% | 深色零投影（令牌级禁用）；浅色单档 ≤12%，每屏一种 |
| 5 | 渐变滥用 | 文字正文下有渐变背景；渐变 ≥3 色相；渐变出现在 ≥2 类组件 | 渐变仅限品牌符号/加载微光；≤2 色相；正文区零渐变 |
| 6 | 图标混杂 | 同屏混用填充+线性；两套图标家族混用 | 单一线性家族（Material Symbols Rounded 类），填充仅表激活态 |
| 7 | 密度失衡 | 列表行高 <48 或 >96；内边距非 4dp 倍数；一屏 >14 行操作 | 网格令牌化；行高 56/72；每屏主要操作 ≤3 |
| 8 | 留白无节奏 | 出现 12/14/22 等游离值；组间=组内间距 | 4dp 网格 + "8/20-24/32+"三档节奏（§2.3） |
| 9 | 菜单像开发工具 | 菜单/设置出现原始 ID、JSON、camelCase、"（调试）"字样 | 人话标签 + 技术细节收进副行 caption 或详情页 |
| 10 | 设置像后台 | 单页 >20 行无分组无搜索；表单无默认值展示；危险项与普通项混排 | 组卡+组头+搜索；默认值即展示；危险项隔离+二次确认（§3.4） |
| 11 | 占位头像随机 | 有的角色灰块、有的是彩色渐变球，混用 | 统一"说话人色 10% 底 + 首字母"规范 avatar，颜色取 speakerPalette |
| 12 | 强调色失控 | accent 同时用于文字、底色、边框三层；小字 accent 对比 <4.5:1 | accent 层级：每元素最多一层 accent；小字一律 textAccent（V2 修复） |

---

## 6. 视觉审查流程（多轮截图审查操作规程）

### 6.1 采集（每轮固定矩阵）

- 工具：`adb shell screencap -p /sdcard/vp.png && adb pull /sdcard/vp.png`（或封装循环脚本）。
- 场景矩阵（固定种子数据：3 条会话，含长文/代码块/表格/双角色 RP 消息，保证逐轮可比）：
  - 主题：深 × 浅；强调色：珊瑚红 × 金（对比度最坏组）；
  - 页面：聊天（流式中/完成/版本切换后/错误态）、会话列表、模型选择器、对话设置、设置页、角色列表、空态 ×3、骨架态；
  - 尺寸：360×800（小）、412×915（中）、800×1280（平板横竖）；字体缩放 1.0 / 1.3。
  - 每张图命名 `{页}_{主题}_{accent}_{尺寸}_{字号}.png` 入 docs/audit/shots/（按轮次子目录）。
- 像素断言脚本（可选）：PIL 采样令牌色样点（画布中心、发送键中心、hairline 像素行）断言 hex——把"令牌落地"变成可机检项。

### 6.2 视觉子代理分析

- 输入：本轮截图集 + 固定审查提示词（= §5 清单 12 项 + §3 各页规格数值 + §2.8 缺口令牌名）。
- 要求输出结构化问题清单：`{页, 截图, 违反令牌/规范条目, 现象, 严重度 P0(可读性/功能)/P1(明显违规范)/P2(打磨), 建议修法}`。
- 纪律：**无截图不下结论**；子代理结论是建议，合并与定级由主代理/人工确认；同一问题跨多图出现只记一条并注明覆盖面。

### 6.3 修复 → 复检闭环

1. 每轮只合并一批问题（≤10 条），按 P0→P2 排序修复；一轮一个主题（如"只动颜色令牌落地"），避免多变量混杂。
2. 修复后重跑 6.1 完整矩阵采集，新旧同场景成对对比。
3. 复检通过标准：本轮问题清零 + **无新增违规** + 像素断言脚本通过；P0 项要求深浅双主题、大小屏全部通过。
4. 结果记入 `docs/audit/`（沿用 VISUAL_UX_AUDIT 的编号法，如 V9、V10…），附截图相对路径与违规条目引用。
5. 连续两轮无 P0/P1 后，冻结该批令牌值进 design-system.md 正式版（升 v1.0）。

### 6.4 与现有审计的关系

- 本文 §2.8 缺口 Top 8 是 VISUAL_UX_AUDIT 中 V2（textAccent）、V1（色板触达）、V6（设置组卡）、M4（触觉统一）的令牌级根因；落地顺序建议：**令牌文件扩充（缺口 1–4、6）→ 聊天页规范 → 模型选择器/设置页 → 材质（§4）→ 每步跑 §6 流程**。

---

## 附：研究方法与局限

- 无网络环境，商业产品分析基于训练知识（2025 中之前），具体色值为近似 [C]；结构级结论（容器规则、层次策略、动效纪律）为多来源一致 [B]。
- 未做截图与真机验证（任务约束）；所有 [C] 项在 §6 流程首轮采集时顺带核对。
- 本报告为只读研究，未修改任何项目文件；§2 草案供令牌扩充时直接翻译进 DesignTokens.kt。
