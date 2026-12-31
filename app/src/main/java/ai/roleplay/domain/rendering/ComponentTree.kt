package ai.roleplay.domain.rendering

/**
 * N-1 · 组件树模型——JsxToken 扁平流经 [ComponentTreeBuilder] 构建为有序内容树。
 * 校验问题按规范 PART 18 处置：无效属性忽略或报告 / 缺少必要字段显示错误态 /
 * 解析失败尽可能保留可读文本——任何结构问题都不丢内容、不整条消息失败。
 */

enum class IssueKind {
    /** 防御性：扫描器分类器之外的未知标签（正常管线经 scanner 已降级，不到达此处）。 */
    UNKNOWN_TAG,

    /** 白名单外属性——忽略该属性，内容保留（PART 18「无效属性：忽略或报告」）。 */
    UNKNOWN_ATTR,

    /** 同一属性重复出现——保留首值，报告后续。 */
    DUPLICATE_ATTR,

    /** 必填属性缺失/被剔除——节点标记错误态，渲染层显示降级形态（PART 18「缺少必要字段：显示错误状态」）。 */
    MISSING_REQUIRED,

    /** 枚举值非法（仅静态值可判；表达式值动态放行）。 */
    BAD_ENUM,

    /** 孤儿闭合标签（无对应开标签）——忽略闭合，文本保留。 */
    ORPHAN_CLOSE,

    /** 开标签未闭合至文尾/父级错位——EOF 自动补齐，内容保留（PART 16 流式宽容）。 */
    UNCLOSED_AUTO,

    /** 闭合标签与栈顶不匹配——中间未闭合元素自动补齐后按匹配闭合。 */
    MISMATCH_CLOSE,

    /** 父级约束违反（规范明写「必须」的约束，如 stack-item 须在 stack 内）——节点保留+报告。 */
    PARENT_CONSTRAINT,
}

data class JsxIssue(val kind: IssueKind, val message: String, val at: Int)

/** 有序内容块：文本 / 表达式 / 组件（保持源顺序——N-1b 按序渲染）。 */
sealed class ContentNode {
    data class Text(val raw: String, val start: Int, val end: Int) : ContentNode()

    /** {表达式}；注释（{/*…*/}）构建树时已丢弃。raw 不含花括号。 */
    data class Expr(val raw: String, val start: Int, val end: Int) : ContentNode()

    data class Component(val node: ComponentNode) : ContentNode()
}

data class ComponentNode(
    val tag: String,
    val spec: ComponentSpec,
    /** 仅含通过校验的属性（无效属性已剔除并记入 issues）。 */
    val attrs: Map<String, JsxAttrValue>,
    val children: List<ContentNode>,
    val selfClosing: Boolean,
    val start: Int,
    val end: Int,
    /** 本节点校验问题（空 = 完全合法）；父级约束等问题同时汇总到 BuildResult.issues。 */
    val issues: List<JsxIssue>,
) {
    /** 禁用、必填等保护位仅在未声明或明确静态 false 时关闭，动态表达式不提供授权。 */
    internal fun flag(name: String): Boolean {
        val value = attrs[name] ?: return false
        return value !is JsxAttrValue.Static || !value.text.trim().equals("false", ignoreCase = true)
    }

    /** 在建树时一次解析；计划、重组、事件和原树投影均不得再解释子标签。 */
    internal val scalar = if (tag in scalarFieldTags) parseScalarField(this) else null
    internal val radioGroup = if (tag == "radio-group") parseRadioGroup(this) else null
    internal val dateDomain = if (tag == "date-picker") DateDomain.parse(this) else null
}

class BuildResult(
    val roots: List<ContentNode>,
    /** 全部校验问题（含各节点问题汇总），按发生顺序。 */
    val issues: List<JsxIssue>,
    /** AR-15 渲染负载预算：建树期测量的节点总数（ContentNode 创建计数，相邻文本合并计 1）。 */
    val nodeCount: Int = 0,
    /** AR-15：树最大深度（根=1；构建期栈深峰值）。 */
    val maxDepth: Int = 0,
)
