package ai.roleplay.domain.rendering

/**
 * N-1 · 组件规格与注册表——ChatGPT 风格原生内容输出规范
 * （docs/specs/01-chatgpt-native-output-v1.0.md）PART 4（原生文本组件）/ PART 5（布局组件）/
 * PART 6（结构化表格组件）的组件与属性白名单。
 *
 * 范围决策（如实登记，MASTER_TASKS §3.8-C N-1）：
 * - 注册表 v1 = PART 4 + PART 5 + PART 6（= N-1b 静态渲染子集的范围）。
 *   PART 7-13（图表/图片视频/交互/表达式运行时/引用/特殊组件）不在注册表——
 *   经 JsxScanner 降级为字面文本（现状行为，无损），随 N-2/N-3/N-4 连同实现一起纳入。
 * - Schema 校验深度（PART 17.2「所有属性必须通过 Schema 验证」+ PART 18 降级策略）：
 *   ① 属性名白名单（未知属性忽略+报告）② 必填属性（缺失报告错误态）
 *   ③ 枚举值（仅规范明示例举的属性，如 stack-item placement；表达式值静态不可判，放行）。
 *   规范未给出类型定义的值域不做臆造类型校验（宁可宽松放行，不误杀合法输出）。
 * - allowedParent 仅对规范明写「必须」的约束生效（PART 5.8「StackItem 必须是 Stack 的直接子组件」）；
 *   「子组件：X」属描述性预期，v1 不强制（避免误伤合法嵌套）。
 * - renderableV1 = N-1b 静态渲染子集成员（MASTER_TASKS 承诺子集
 *   badge/card/row/col/text/title/caption/divider/list/table + 其结构子件 list-item/table-section/table-row/table-cell）。
 *   非成员 = 注册表认识但渲染器暂不画——N-1b 按此标志决定渲染或安全降级，注册表与渲染能力一一对账。
 */

/** 属性规格：必填性 + 枚举白名单（空 = 不限）。 */
data class AttrSpec(
    val required: Boolean = false,
    val enumValues: List<String> = emptyList(),
)

/**
 * 组件规格（与规范逐条对应，来源见 ComponentRegistry 注释）。
 *
 * @param attrs 属性名 → 规格（白名单；白名单外属性被忽略并报告）
 * @param allowedParent 直接父标签白名单（null = 任意；非 null = 必须直接位于其中之一）
 * @param voidElement 空元素（divider/spacer——无子内容；显式闭合标签按孤儿闭合报告，内容保留至父级）
 * @param renderableV1 N-1b 静态渲染子集成员（见类注释对账规则）
 */
data class ComponentSpec(
    val tag: String,
    val attrs: Map<String, AttrSpec>,
    val allowedParent: Set<String>? = null,
    val voidElement: Boolean = false,
    val renderableV1: Boolean = false,
)