# Design System 规范

状态：v0.9（令牌定稿，组件随 P0-1 实现）｜ 依据：红果系 APK 代码分析（PLAN.md 2.3/7.1）

## 1. 来源与合规

设计令牌提炼自工作区已有 APK（红果免费短剧/漫剧，字节系）的解码资源：
深色画布、4dp 间距网格、文字透明度层级、12/14/17sp 字阶、发丝分割线、
Lottie 双主题微动画、-night 全量深色适配。
**不复制**其品牌色值、字体文件（DouyinNumberJR/MiPro）、Lottie 素材与任何受保护资源；
全部素材自制，强调色默认值自研且用户可换。

## 2. 颜色令牌

### 深色主题（默认）
| 令牌 | 值 | 用途 |
|---|---|---|
| canvas | #141620 | 页面背景（参考 #161823） |
| surface | #1C1F2B | 卡片/列表项 |
| surfaceHigh | #252938 | 弹层/输入区/悬浮 |
| surfaceGlass | #1C1F2B @ 75% + blur | 玻璃层（仅弹层/输入区） |
| onSurface | #FFFFFF @ 100% | 主文字 |
| onSurfaceDim | #FFFFFF @ 60% | 次级文字 |
| onSurfaceFaint | #FFFFFF @ 38% | 辅助/占位 |
| outline | #FFFFFF @ 12% | 发丝分割线/边框 |
| outlineStrong | #FFFFFF @ 20% | 输入框描边 |

### 浅色主题
| 令牌 | 值 |
|---|---|
| canvas | #F7F7F8 |
| surface | #FFFFFF |
| surfaceDim | #EEEFF1 |
| onSurface | #1A1C22 @ 100% |
| onSurfaceDim | #1A1C22 @ 62% |
| onSurfaceFaint | #1A1C22 @ 40% |
| outline | #1A1C22 @ 12% |

### 强调色（可自定义）
| 令牌 | 默认值 | 说明 |
|---|---|---|
| accent | #E8564B 珊瑚红 | 主操作/选中/品牌感 |
| accentDim | #E8564B @ 16% | 选中背景 |
| 语义色 | success #4CAF7D / warning #E8A33D / error #E8564B / info #5B8DEF | 状态反馈 |
| 预设色板 | 珊瑚红/琥珀/青/黛蓝/紫/绿/粉/金 8 色 + 自定义取色 | 设置-外观 |

## 3. 字阶与排版

| 令牌 | 大小/字重 | 用途 |
|---|---|---|
| display | 30sp / Bold | 大标题（空状态） |
| titleL | 24sp / Bold | 页面标题 |
| titleM | 20sp / Medium | 卡片标题 |
| body | 16sp / Regular | 消息正文/主内容 |
| bodyS | 14sp / Regular | 次要内容/列表副标题 |
| caption | 12sp / Medium | 标签/时间戳/脚注 |
| 行高 | body 1.5；caption 1.3 | 中文可读性 |

数字使用等宽数字特性（tabular figures），保证计时/计数对齐。

## 4. 间距 / 圆角 / 边框

- 间距网格：4dp 基数 → 4/8/12/16/20/24/32/48；页面左右边距 16，卡片内边距 16，列表项高 56/72。
- 圆角：按钮 12 / 卡片 16 / 弹层顶部 24 / 头像圆形 / 输入区 20。
- 边框：发丝线 1dp（@xxhdpi 呈现 0.5dp 效果），颜色用 outline；输入框 outlineStrong。

## 5. 材质与层次

- 三层背景：canvas < surface < surfaceHigh；禁止纯黑 #000 大面积使用。
- 玻璃层：仅底部弹层、聊天输入区、浮动菜单；Android 12+ 用 blur，低版本降级为 88% 不透明 surface。
- 阴影：深色主题不用投影，用 surfaceHigh + outline 表达层次；浅色主题卡片用 8% 黑投影 y=2 blur=8。

## 6. 动效规范

| 场景 | 时长 | 曲线 |
|---|---|---|
| 微反馈（按钮/开关） | 120ms | cubic-bezier(.2,0,0,1) |
| 元素进出（消息/列表项） | 200ms | 同上 + 位移 8dp 淡入 |
| 弹层/抽屉/页面转场 | 320ms | 同上 |
| 流式打字 | 无逐字动画，整段渲染 + 光标闪烁 | — |

- 消息出现：淡入 + 上移 8dp，200ms；删除：反向 150ms。
- 版本切换：水平滑动切换带 200ms 位移反馈。
- 尊重系统「减少动态效果」：开启时全部动效降级为 0ms 直接切换。
- 微动画素材全部自制 Lottie/Rive（参考红果 25fps 双主题做法：每个动画提供深/浅两版）。

## 7. 手势规范

| 手势 | 行为 | 冲突防护 |
|---|---|---|
| 长按消息 | 操作菜单（底部弹层） | — |
| 消息水平滑动 | 切换版本（指示器 1/3） | 左右 24dp 边缘禁用，避让系统返回手势 |
| 双击消息 | 复制 | — |
| 下拉消息流 | 加载更早历史 | 顶部回弹 |
| 输入框上滑 | 展开多行编辑 | 键盘 adjustResize |
| 系统返回 | 弹层→关闭弹层；聊天页→会话列表 | OnBackPressedDispatcher 统一 |

## 8. 组件状态矩阵（每个可交互组件必须实现）

正常 / 按下（表面 8% 叠加）/ 选中（accentDim 背景 + accent 文字）/ 禁用（40% 不透明）/
加载（骨架屏或指示器）/ 成功（语义色瞬时反馈）/ 失败（error 色 + 重试入口）/
空状态（插画位 + 引导按钮）/ 异常（错误说明 + 操作）。

## 9. 主题系统

- 深色 / 浅色 / 跟随系统三态。
- 强调色全局生效（accent 替换所有 Material primary 映射）。
- 后续：字号缩放（跟随系统）、消息气泡样式偏好、密度（舒适/紧凑）。

## 10. 系统栏与 Insets 适配（来源：红果 APK 代码分析）

### 10.1 红果的实现证据（novelread_work 全量扫描）
| 机制 | 引用次数 | 含义 |
|---|---|---|
| WindowInsetsCompat | 1726 | AndroidX 动态 Insets 消费（主力） |
| WindowInsetsController | 447 | 平台新 API（系统栏显隐/外观） |
| status_bar_height 反射 | 119 | 需要高度时读设备真实值，**从不写死像素** |
| setOnApplyWindowInsetsListener | 79 | View 级动态 Insets |
| setDecorFitsSystemWindows | 26 | Edge-to-Edge 窗口设置 |
| statusBarColor=transparent（主题） | 11 处 | 透明状态栏 |
| windowLayoutInDisplayCutoutMode=shortEdges | 主题 m7 | 内容延伸入刘海/挖孔区 |
| SYSTEM_UI_FLAG（旧 API） | 仅 5 | targetSdk 35 下已弃用，基本不用 |

结论：成熟方案 = **全动态 Insets + 透明系统栏 + cutout shortEdges + 反射读真实高度**，无任何固定数值。

### 10.2 本项目等价实现（Compose）
| 红果机制 | 本项目等价物 | 位置 |
|---|---|---|
| setDecorFitsSystemWindows(false) + 透明栏 | `enableEdgeToEdge()` | ui/system/SystemBars.kt |
| WindowInsetsCompat 消费 | Scaffold innerPadding / `Modifier.imePadding()` / WindowInsets API | 各页面 |
| status_bar_height 反射 | `WindowInsets.statusBars`（动态，无需反射） | Scaffold 自动 |
| cutout shortEdges | `layoutInDisplayCutoutMode = SHORT_EDGES`（API 28+） | SystemBars.kt 显式设置 |
| 状态栏图标对比度 | enableEdgeToEdge 默认 auto（随主题） | 自动 |

### 10.3 验收要点（真机）
状态栏高度随设备变化（非固定值）；挖孔屏内容不被遮挡；键盘弹出不遮挡输入框；
深浅主题下状态栏图标可见；横竖屏切换 Insets 正确重算。