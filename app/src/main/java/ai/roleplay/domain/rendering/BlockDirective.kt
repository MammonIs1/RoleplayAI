package ai.roleplay.domain.rendering

/**
 * N-4-1c · 块级指令处理器（树级，纯函数）——specs/05 §3.1（PART 10.2/10.3）。
 *
 * 两阶段：
 * - **静态配对**（[BlockDirective.process]，remember 级）：识别 Expr 节点中的块指令
 *   （{#if}/{:else if}/{:else}/{/if}、{#each … as item, i}…{/each}），栈配对成
 *   [RenderPart] 结构——位置天然正确（指令与闭合符之间的全部节点归入块内，
 *   闭合时整块入父级，无需占位回填）；
 * - **解析**（[BlockDirective.resolveIf]/[resolveEach]）：同一个作用域快照内规划条件与迭代。
 *
 * 统一降级纪律（N-0/N-18 范式，不静默隐藏不虚构）：
 * - 指令未闭合（流式途中）/条件或 items 解析失败/求值 Err/[RenderPart.Degraded]：
 *   静态树保留指令与子内容。实际命中的未决指令使所在组件块只读，避免激活未选分支；
 * - 孤立指令（:else 无配对 {#if 等）→ 字面 Text 节点；生产准入要求严格配对；
 * - 闭合后重扫自动升级（与 JSX 块同一 N-5 门控范式）。
 */
sealed class RenderPart {
    /** 普通内容（连续非指令节点归并；内联 Expr 渲染时求值）。 */
    data class Nodes(val nodes: List<ContentNode>) : RenderPart()

    /** 指令降级：源文字面 + 子部分照常渲染。 */
    data class Degraded(val rawText: String, val children: List<RenderPart>) : RenderPart()

    /** 条件块：分支依序求值，首个 truthy 命中；condRaw=null 为 :else。rawText=起始指令原文（降级呈现用）。 */
    data class IfBlock(val rawText: String, val branches: List<Branch>) : RenderPart()

    /** condRaw=null ⇔ :else；condRaw 非空但 cond=null=解析失败（resolveIf → Degrade）。
     *  注意：Branch 不继承 RenderPart（仅存在于 IfBlock.branches，非独立渲染单元）。 */
    data class Branch(val condRaw: String?, val cond: ExprNode?, val parts: List<RenderPart>)

    /** 循环节：items 求值（数组）→ body 逐项克隆 + item/index 注入作用域。itemsExpr 非空（构建期已滤解析失败）。 */
    data class EachBlock(
        val rawText: String,
        val itemsExpr: ExprNode,
        val itemsRaw: String,
        val itemName: String,
        val indexName: String?,
        val body: List<RenderPart>,
    ) : RenderPart()
}

/**
 * {#each} 项作用域：item/indexName 注入优先，回落外层（遮蔽语义=内层覆盖外层）；
 * 下标注入为 Double（{i + 1} 等算术可用）。
 */
class ChildScope(
    private val parent: ExprEvalScope,
    private val itemName: String,
    private val item: Any?,
    private val indexName: String?,
    private val index: Int,
) : ExprEvalScope {
    override fun has(name: String): Boolean =
        name == itemName || (indexName != null && name == indexName) || parent.has(name)

    override fun get(name: String): Any? = when {
        name == itemName -> item
        indexName != null && name == indexName -> index.toDouble()
        else -> parent.get(name)
    }
}

object BlockDirective {

    /** 指令识别：Expr raw（trim 后）→ 指令种类关键字；null=普通内容（含内联表达式）。
     *
     *  **关键修复**（AR-11b 调查中发现，GPT-6.3 Astra P1-C 线索）：ComponentTreeBuilder 的 Expr raw
     *  **不含花括号**（JsxScanner 剥离外层 {}），原实现要求 startsWith("{") → **块指令在真实渲染管线
     *  从未触发**（N-4-1c {#if}/{#each} 生产死代码——单测用带花括号合成 raw 故通过，真实树永不匹配；
     *  设备验证阻塞使缺口未暴露。Astra 方法论注记「接口当接线、测数当验收」活例）。
     *  现兼容带/无花括号双形态：普通内联表达式（2+3 / temp / cond?a:b / 对象字面量）不以指令关键字开头
     *  → 仍 null，安全；带花括号旧形态（既有单测）行为不变。 */
    internal fun directiveKind(raw: String): String? {
        val t = raw.trim()
        val body = t.removeSurrounding("{", "}").trimStart()
        return when {
            body.startsWith("#if") -> "#if"
            body.startsWith(":else if") -> ":else if"
            body.startsWith(":else") -> ":else"
            body.startsWith("#each") -> "#each"
            body.startsWith("/if") -> "/if"
            body.startsWith("/each") -> "/each"
            else -> null
        }
    }

    /** 指令参数提取："{#if x}" + "#if" → "x"；"{:else}" + ":else" → ""（→ null=else 语义）。 */
    private fun extractDirectiveArg(raw: String, keyword: String): String {
        val t = raw.trim()
        val body = t.removeSurrounding("{", "}").trim()
        return body.removePrefix(keyword).trim()
    }

    /** #each 的「as item, i」子句解析；非法 → null（字面降级）。 */
    private fun parseEachClause(rest: String): Triple<String, String, String?>? {
        val m = Regex("""\bas\s+""").find(rest) ?: return null
        val items = rest.substring(0, m.range.first).trim()
        val names = rest.substring(m.range.last + 1).trim()
        if (items.isEmpty()) return null
        val nameParts = names.split(',', limit = 3).map { it.trim() }
        if (nameParts.size > 2 || nameParts.first() == nameParts.getOrNull(1)) return null
        val ident = Regex("""^[A-Za-z_$][A-Za-z0-9_$]*$""")
        if (!nameParts.all { ident.matches(it) }) return null
        return Triple(items, nameParts[0], nameParts.getOrNull(1))
    }

    private class IfBranchAcc(val condRaw: String?) {
        val buf = mutableListOf<ContentNode>()
        val out = mutableListOf<RenderPart>()
        fun parts(): List<RenderPart> =
            out.toList() + if (buf.isNotEmpty()) listOf(RenderPart.Nodes(buf.toList())) else emptyList()
    }

    private sealed class Frame(val rawText: String) {
        class If(raw: String) : Frame(raw) {
            val branches = mutableListOf<IfBranchAcc>()
        }
        class Each(raw: String, val itemsRaw: String, val itemName: String, val indexName: String?) : Frame(raw) {
            val buf = mutableListOf<ContentNode>()
            val out = mutableListOf<RenderPart>()
            fun parts(): List<RenderPart> =
                out.toList() + if (buf.isNotEmpty()) listOf(RenderPart.Nodes(buf.toList())) else emptyList()
        }
    }

    /**
     * 静态配对主入口：ContentNode 根列表 → RenderPart 结构列表（纯函数，结构确定性）。
     */
    fun process(roots: List<ContentNode>, strict: Boolean = false): List<RenderPart> {
        val rootOut = mutableListOf<RenderPart>()
        val rootBuf = mutableListOf<ContentNode>()
        val stack = ArrayDeque<Frame>()
        fun parse(raw: String) = if (strict) parseForRender(raw) else parseExpression(raw)

        // 帧累积器访问（声明先于使用——Kotlin 局部函数顺序作用域）
        fun Frame.outOrNull(): MutableList<RenderPart>? = when (this) {
            is Frame.If -> branches.lastOrNull()?.out
            is Frame.Each -> out
        }
        fun Frame.bufOrNull(): MutableList<ContentNode>? = when (this) {
            is Frame.If -> branches.lastOrNull()?.buf
            is Frame.Each -> buf
        }
        fun Frame.partsNow(): List<RenderPart> = when (this) {
            is Frame.If -> branches.flatMap { it.parts() }
            is Frame.Each -> parts()
        }
        fun curOut(): MutableList<RenderPart> = stack.lastOrNull()?.outOrNull() ?: rootOut
        fun curBuf(): MutableList<ContentNode> = stack.lastOrNull()?.bufOrNull() ?: rootBuf
        fun flush() {
            val buf = curBuf()
            if (buf.isNotEmpty()) {
                curOut() += RenderPart.Nodes(buf.toList())
                buf.clear()
            }
        }

        fun orphanLit(node: ContentNode.Expr): ContentNode.Text {
            // 遗失开端会让循环体被当作可编辑的普通兄弟；不能用这种树驱动交互。
            if (strict) throw JsxLimit("条件或循环指令格式错误，无法确认显示范围")
            return ContentNode.Text(node.raw, node.start, node.end)
        }

        for (node in roots) {
            // 在识别指令、trim、去花括号和提取参数之前检查；不能靠大量空白绕过原文上限。
            if (strict && node is ContentNode.Expr) checkExpressionSource(node.raw)
            val kind = if (node is ContentNode.Expr) directiveKind(node.raw) else null
            if (strict && node is ContentNode.Expr && kind != null) {
                // 前缀匹配仅供识别疑似指令，不能把 :elsewhere 或 /iffy 当合法边界。
                val body = node.raw.trim().removeSurrounding("{", "}").trim()
                val suffix = body.removePrefix(kind)
                val valid = when (kind) {
                    ":else", "/if", "/each" -> suffix.isEmpty()
                    else -> suffix.isEmpty() || suffix.first().isWhitespace() || suffix.first() == '('
                }
                if (!valid) throw JsxLimit("条件或循环指令名称无效")
            }
            when (kind) {
                null -> curBuf() += node

                "#if" -> {
                    flush()
                    val raw = (node as ContentNode.Expr).raw
                    val f = Frame.If(raw)
                    // condRaw 语义：null=:else（仅 :else 指令产生）；""=空条件（{#if} → 解析失败降级）
                    f.branches += IfBranchAcc(extractDirectiveArg(raw, "#if"))
                    stack.addLast(f)
                }

                ":else if", ":else" -> {
                    val f = stack.lastOrNull()
                    if (f != null && f is Frame.If) {
                        flush() // 当前分支收尾
                        if (strict && f.branches.last().condRaw == null) {
                            throw JsxLimit("条件指令的 else 必须是最后一支")
                        }
                        val raw = (node as ContentNode.Expr).raw
                        val condRaw = if (kind == ":else if") extractDirectiveArg(raw, ":else if") else null
                        f.branches += IfBranchAcc(condRaw)
                    } else {
                        curBuf() += orphanLit(node as ContentNode.Expr) // 孤立指令 → 字面
                    }
                }

                "/if" -> {
                    val f = stack.lastOrNull()
                    if (f != null && f is Frame.If) {
                        flush()
                        stack.removeLast()
                        curOut() += RenderPart.IfBlock(
                            f.rawText,
                            f.branches.map { b ->
                                RenderPart.Branch(
                                    b.condRaw,
                                    b.condRaw?.let { parse(it) },
                                    b.parts(),
                                )
                            },
                        )
                    } else {
                        curBuf() += orphanLit(node as ContentNode.Expr)
                    }
                }

                "#each" -> {
                    flush()
                    val raw = (node as ContentNode.Expr).raw
                    val body = raw.trim().removeSurrounding("{", "}").trim()
                    val clause = parseEachClause(body.removePrefix("#each").trim())
                    if (clause == null) {
                        curBuf() += orphanLit(node) // 非法子句 → 字面
                    } else {
                        stack.addLast(Frame.Each(raw, clause.first, clause.second, clause.third))
                    }
                }

                "/each" -> {
                    val f = stack.lastOrNull()
                    if (f != null && f is Frame.Each) {
                        flush()
                        stack.removeLast()
                        val itemsExpr = parse(f.itemsRaw)
                        curOut() += if (itemsExpr == null) {
                            RenderPart.Degraded(f.rawText, f.parts()) // items 解析失败（确定性）→ 直接降级
                        } else {
                            RenderPart.EachBlock(f.rawText, itemsExpr, f.itemsRaw, f.itemName, f.indexName, f.parts())
                        }
                    } else {
                        curBuf() += orphanLit(node as ContentNode.Expr)
                    }
                }

                else -> curBuf() += node
            }
        }

        // EOF 未闭合帧 → 逐层降级（内→外：先 flush 帧内尾部，再弹出入父级）
        while (stack.isNotEmpty()) {
            flush() // 目标=最内层帧累积器
            val f = stack.removeLast()
            curOut() += RenderPart.Degraded(f.rawText, f.partsNow())
        }
        flush() // 根尾部
        return rootOut
    }

    // ---- 解析期（渲染器结合 scope 调用） ----

    sealed class IfResolution {
        data class Selected(val branchIndex: Int) : IfResolution() // 首个 truthy 分支（含 :else 回落）
        object None : IfResolution() // 无 truthy 且无 else → 不渲染
        data class Degrade(val reason: String) : IfResolution() // 条件解析/求值失败 → 降级
    }

    fun resolveIf(
        branches: List<RenderPart.Branch>,
        scope: ExprEvalScope,
        visit: () -> Unit = {},
        evaluate: (ExprNode, ExprEvalScope) -> EvalOutcome = ::evaluateExpression,
    ): IfResolution {
        var elseIndex = -1
        for ((i, b) in branches.withIndex()) {
            visit()
            if (b.condRaw == null) { elseIndex = i; continue } // :else 分支
            val cond = b.cond
            if (cond == null) return IfResolution.Degrade("条件解析失败")
            when (val outcome = evaluate(cond, scope)) {
                is EvalOutcome.Err -> return IfResolution.Degrade(outcome.reason)
                is EvalOutcome.Ok -> if (truthy(outcome.value)) return IfResolution.Selected(i)
            }
        }
        return if (elseIndex >= 0) IfResolution.Selected(elseIndex) else IfResolution.None
    }

    sealed class EachResolution {
        data class Items(val items: List<Any?>) : EachResolution()
        data class Degrade(val reason: String) : EachResolution()
        data class Limit(val reason: String) : EachResolution()
    }

    fun resolveEach(
        itemsExpr: ExprNode,
        scope: ExprEvalScope,
        budget: EachBudget = EachBudget(RenderBudgets.maxEachTotal),
        evaluate: (ExprNode, ExprEvalScope) -> EvalOutcome = ::evaluateExpression,
    ): EachResolution {
        // 字面量已知大小，先验再求值；外部列表及间接结果仍按实际长度检查后整批预留。
        fun excess(size: Int): EachResolution.Limit? = when {
            size > RenderBudgets.maxEachItems -> EachResolution.Limit("单次循环超过 ${RenderBudgets.maxEachItems} 项")
            !budget.canConsume(size) -> EachResolution.Limit("本条消息循环累计超过 ${budget.maxTotal} 项")
            else -> null
        }
        fun take(size: Int, get: (Int) -> Any?): EachResolution {
            excess(size)?.let { return it }
            check(budget.tryConsume(size)) // 同步、单快照，检查和预留之间没有作用域调用
            return EachResolution.Items(List(size, get))
        }
        if (itemsExpr is ExprNode.ArrayLit) excess(itemsExpr.items.size)?.let { return it }
        return when (val outcome = evaluate(itemsExpr, scope)) {
            is EvalOutcome.Err -> EachResolution.Degrade(outcome.reason)
            is EvalOutcome.Ok -> when (val v = outcome.value) {
                is org.json.JSONArray -> take(v.length(), v::opt)
                is List<*> -> take(v.size, v::get)
                null -> EachResolution.Degrade("items 为 null（无数据）")
                else -> EachResolution.Degrade("items 非数组")
            }
        }
    }
}
