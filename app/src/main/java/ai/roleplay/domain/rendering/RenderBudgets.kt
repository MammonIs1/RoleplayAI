package ai.roleplay.domain.rendering

/**
 * AR-15 渲染负载预算（历史研究 02 报告⑤⑥：「先给可配置保守初始预算，非已测指标」）。
 *
 * 背景：模型可控渲染此前无负载预算——深度/节点数/#each 展开量/解析时间均无界，
 * 极端负载（对抗性模型输出）可致组合期卡顿/内存压力。本批给保守初始预算 + 诚实降级
 * （**超限=保留原文+明确提示，绝不静默截断**）。阈值为初始保守值，待真机校准（Astra：最终阈值由真机校准）。
 *
 * 可配置（var）：设置页/诊断可调（后续）；默认值=保守初始预算。
 */
object RenderBudgets {
    /** 单 JSX 块最多读取的 UTF-16 单元数，不是 UTF-8 字节数。 */
    var maxSourceChars: Int = 64 * 1024

    /** 单块节点上限；建树时连同未闭合帧一起计。 */
    var maxNodes: Int = 1000

    /** 组件（含自闭合和 void 叶）与指令合计的嵌套上限。 */
    var maxDepth: Int = 32

    /** 按整条消息再限一次，避免大量相邻小块各自刷新额度。普通 Markdown 不消费。 */
    var maxJsxBlocks: Int = 128
    var maxJsxCharsTotal: Int = 256 * 1024
    var maxJsxNodesTotal: Int = 4000

    /** #each 单层展开项数上限——展开前检查。 */
    var maxEachItems: Int = 100

    /** 同一条消息的全部块、兄弟、容器和嵌套循环共享。空循环体也计项。 */
    var maxEachTotal: Int = 1000

    /** 动态树独立计费，包含选项和表格跨度。按每块/消息两级约束，不取代静态准入。 */
    var maxExpandedNodes: Int = 1000
    var maxExpandedChars: Int = 64 * 1024
    var maxExpandedNodesTotal: Int = 4000
    var maxExpandedCharsTotal: Int = 256 * 1024
    /** 嵌套空循环与空分支也可能产生大量求值而没有任何输出。 */
    var maxDirectiveVisits: Int = 4000

    // AR-15c：语法栈、路径、字面量是硬限制，不随可调的展示额度扩大。
    const val maxExprSource = 8192
    const val maxExprTokens = 1024
    const val maxExprDepth = 64
    const val maxPathSegments = 32
    const val maxPathIndex = 4095
    const val maxLiteralEntries = 320 // 100 个 {label,value} 对象连数组项共 300，仍在词元上限内

    /** 每份消息计划共用；单独求值及单次表单复核也各自有界。文字含读取与中间拼接。 */
    const val maxEvalSteps = 10_000
    const val maxEvalChars = 512 * 1024
    const val maxScalarChars = 64 * 1024
    const val maxOptionItems = 100
}

/** 仅供一次同步展开调用；不交给 Compose 子树消费，重组、回收与版本之间均不共享。 */
class EachBudget(val maxTotal: Int) {
    var used: Int = 0
        private set

    internal fun canConsume(n: Int) = n >= 0 && used <= maxTotal && n <= maxTotal - used

    /** 尝试消费 n 个展开额度；超限返回 false（调用方诚实降级，不静默截断/不展开巨型列表）。 */
    fun tryConsume(n: Int): Boolean {
        if (!canConsume(n)) return false
        used += n
        return true
    }
}
