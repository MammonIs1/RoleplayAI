package ai.roleplay.domain.rendering

/**
 * AR-15 渲染负载预算（GPT-6.3 Astra 02 报告⑤⑥：「先给可配置保守初始预算，非已测指标」）。
 *
 * 背景：模型可控渲染此前无负载预算——深度/节点数/#each 展开量/解析时间均无界，
 * 极端负载（对抗性模型输出）可致组合期卡顿/内存压力。本批给保守初始预算 + 诚实降级
 * （**超限=保留原文+明确提示，绝不静默截断**）。阈值为初始保守值，待真机校准（Astra：最终阈值由真机校准）。
 *
 * 可配置（var）：设置页/诊断可调（后续）；默认值=保守初始预算。
 */
object RenderBudgets {
    /** 单 JSX 块源码字符上限（64KiB）——扫描/建树前检查（防超大源解析）。 */
    var maxSourceChars: Int = 64 * 1024

    /** 组件树节点数上限——建树后检查。 */
    var maxNodes: Int = 1000

    /** 组件树深度上限——建树后检查。 */
    var maxDepth: Int = 32

    /** #each 单层展开项数上限——展开前检查。 */
    var maxEachItems: Int = 100

    /** #each 累积展开项数上限（跨嵌套，覆盖乘积）——renderParts 递归线程化预算。 */
    var maxEachTotal: Int = 1000

    // 表达式预算（AR-18 已落地）：token 上限 1024（parseExpression）+ AST 深度 64（unary/ternary）——
    // 求值步骤燃料（Astra ⑤「求值步骤 10000」）登记后续：现有 token/深度上限已隐式界定 AST 规模
    // （1024 token ≈ ≤500 节点，求值步数 ≤ 数千），显式燃料计数器需穿透 ev/binary 核心（侵入大、边际价值低）。
}

/**
 * AR-15 · #each 累积展开预算——renderParts 递归线程化（嵌套 EachBlock 共享同一实例，覆盖乘积）。
 * 每次 NativeJsxBlock 组合期新建（默认参数）→ 每组合 pass 重置（per-pass 语义）。
 * 诚实登记：used 为组合期突变（LazyColumn 独立回收场景下可能轻微偏差，仍有界）。
 */
class EachBudget(val maxTotal: Int) {
    var used: Int = 0
        private set

    /** 尝试消费 n 个展开额度；超限返回 false（调用方诚实降级，不静默截断/不展开巨型列表）。 */
    fun tryConsume(n: Int): Boolean {
        if (n < 0) return false
        if (used + n > maxTotal) return false
        used += n
        return true
    }
}