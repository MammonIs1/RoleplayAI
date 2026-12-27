# 设计 Token 体系

## 原则

Token 应表达语义和用途，不只是颜色或数字。先建立基础值，再建立语义映射，最后由组件消费。

## Token 类别

### 颜色
- `color.background.primary`
- `color.background.secondary`
- `color.surface.default`
- `color.surface.elevated`
- `color.text.primary`
- `color.text.secondary`
- `color.text.disabled`
- `color.border.subtle`
- `color.action.primary`
- `color.status.success`
- `color.status.warning`
- `color.status.error`
- `color.focus`

必须检查正常、悬停、按下、选中、禁用、错误、深浅主题等状态。

### 字体
定义：
- font family；
- display / headline / title / body / label / caption；
- size；
- weight；
- line height；
- letter spacing；
- 数字与等宽文本策略。

不要只用字号区分层级。字重、行高、长度和留白共同形成层级。

### 间距
建立有限尺度，但允许特殊布局有明确例外。所有例外必须有理由。检查 4/8pt 基础网格是否适合平台和项目，不要盲目强制。

### 形状
定义小、中、大圆角与全圆角的适用场景。全圆角不应成为默认。

### 层级与阴影
定义 surface elevation、边框、阴影、遮罩和模糊的用途。不要用阴影替代清晰的结构层级。

### 动效
定义时长档位、缓动曲线、进入/退出、状态变化和减少动态偏好策略。

## Token 验收

- 语义一致；
- 深浅主题可映射；
- 组件不直接散落颜色值；
- 对比度满足可读性；
- 状态可区分；
- Token 数量合理；
- 不为每个页面制造一套互不兼容的值。
