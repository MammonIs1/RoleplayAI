package ai.roleplay.domain.rendering

/** 只捕获本管线主动终止的预算异常，不把其他编程错误吞成「超预算」。 */
internal class JsxLimit(val reason: String) : RuntimeException(reason)

/** 分段、身份、静态配对和渲染共用同一次扫描；不让 Compose 对深树做结构相等性比较。 */
sealed class JsxBlock(val length: Int) {
    class Literal(length: Int, val reason: String) : JsxBlock(length)

    class Parsed internal constructor(
        length: Int,
        val complete: Boolean,
        val structureHash: Int,
        val roots: List<RenderPart>,
        private val children: Map<Int, List<RenderPart>>,
    ) : JsxBlock(length) {
        // 节点在块内的起点唯一。保存静态配对结果；动态选择与迭代仍由作用域驱动。
        fun partsOf(node: ComponentNode): List<RenderPart> = children[node.start].orEmpty()
    }
}

/** 仅在一次消息分段调用中使用，不能保留到组合期，也不跨版本共享。 */
internal class JsxMessageBudget {
    private var blocks = RenderBudgets.maxJsxBlocks
    private var chars = RenderBudgets.maxJsxCharsTotal
    private var nodes = RenderBudgets.maxJsxNodesTotal
    private var reads = 64L + 16L * chars

    fun take(source: String, start: Int, firstLineLength: Int): JsxBlock {
        val remaining = source.length - start
        val scan = try {
            if (blocks <= 0 || chars <= 0 || nodes <= 0) throw JsxLimit("本条消息的组件额度已用完")
            val available = minOf(chars, RenderBudgets.maxSourceChars)
            if (firstLineLength > available) throw JsxLimit("组件首行超过 $available 字符的可用额度")
            JsxScanner.firstBlock(source, start, available, reads)
        } catch (limit: JsxLimit) {
            // 未可靠找到边界：余文一并按源码保留，不能从半截标签中恢复可执行语义。
            return JsxBlock.Literal(remaining, "${limit.reason}，以下内容按原文显示")
        }
        blocks--
        chars -= scan.length
        reads -= scan.reads
        return try {
            val tree = ComponentTreeBuilder.build(
                source.substring(start, start + scan.length), scan.tokens,
                maxNodes = minOf(nodes, RenderBudgets.maxNodes), depthLimit = RenderBudgets.maxDepth,
            )
            nodes -= tree.nodeCount
            val roots = BlockDirective.process(tree.roots, strict = true)
            val children = mutableMapOf<Int, List<RenderPart>>()
            checkStructure(roots, 0, children)
            JsxBlock.Parsed(scan.length, scan.complete, structureHash(scan.tokens), roots, children)
        } catch (limit: JsxLimit) {
            // 已有可信边界：只降级这一个块，不影响后面的正文、围栏或独立组件。
            JsxBlock.Literal(scan.length, limit.reason)
        }
    }

    /** 组件与指令共用同一条深度路径；所有分支和未闭合指令也须先通过再允许遍历别名。 */
    private fun checkStructure(parts: List<RenderPart>, depth: Int, children: MutableMap<Int, List<RenderPart>>) {
        fun checkNext() {
            if (depth >= RenderBudgets.maxDepth) throw JsxLimit("组件与指令嵌套超过 ${RenderBudgets.maxDepth} 层")
        }
        for (part in parts) {
            if (part !is RenderPart.Nodes) checkNext()
            when (part) {
                is RenderPart.Nodes -> for (child in part.nodes) {
                    val node = (child as? ContentNode.Component)?.node ?: continue
                    checkNext()
                    if (node.children.isNotEmpty()) {
                        val nested = BlockDirective.process(node.children, strict = true)
                        children[node.start] = nested
                        checkStructure(nested, depth + 1, children)
                    }
                }
                is RenderPart.EachBlock -> checkStructure(part.body, depth + 1, children)
                is RenderPart.IfBlock -> part.branches.forEach { checkStructure(it.parts, depth + 1, children) }
                is RenderPart.Degraded -> checkStructure(part.children, depth + 1, children)
            }
        }
    }

    private fun structureHash(tokens: List<JsxToken>): Int = buildString {
        for (token in tokens) when (token) {
            is JsxToken.Element -> {
                append('<').append(token.tag)
                token.attrs.forEach { append(':').append(it.name) }
                append(if (token.selfClosing) "/>" else ">")
            }
            is JsxToken.ElementClose -> append("</").append(token.tag).append('>')
            else -> Unit
        }
    }.hashCode()
}
