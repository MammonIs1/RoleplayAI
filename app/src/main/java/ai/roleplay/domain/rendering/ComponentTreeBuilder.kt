package ai.roleplay.domain.rendering

/**
 * N-1 · 组件树构建器——JsxToken 扁平流 → 校验后的有序组件树。
 *
 * 处置策略（规范 PART 16/18，一律保内容、不整条失败）：
 * - 未知属性：忽略该属性 + 报告（UNKNOWN_ATTR）；重复属性：保留首值 + 报告（DUPLICATE_ATTR）。
 * - 必填缺失 / 枚举非法：报告（MISSING_REQUIRED / BAD_ENUM），节点保留——渲染层按 issues 显示降级形态。
 * - 孤儿闭合：忽略 + 报告（ORPHAN_CLOSE）；闭合错位：中间未闭合元素自动补齐（MISMATCH_CLOSE）。
 * - 未闭合至文尾：EOF 自动补齐（UNCLOSED_AUTO）——内容全部保留（流式宽容）。
 * - 父级约束（规范明写「必须」者，如 stack-item∈stack）：违反报告 PARENT_CONSTRAINT，节点保留。
 * - 防御性 UNKNOWN_TAG：注册表外标签直达本层（未经扫描器降级）时按字面文本保留。
 *
 * 表达式：内容区 {/*…*/} 注释丢弃；属性区表达式值动态不可静态校验（枚举检查放行，N-4 运行时求值后再校）。
 * 问题归属：属性类问题随节点（ComponentNode.issues）；结构类问题（孤儿/错位/未闭合/父级约束）汇总 BuildResult.issues。
 */
object ComponentTreeBuilder {

    fun build(
        source: String,
        tokens: List<JsxToken>,
        registry: ComponentRegistry = ComponentRegistry,
        maxNodes: Int = Int.MAX_VALUE,
        depthLimit: Int = Int.MAX_VALUE,
    ): BuildResult {
        class Frame(
            val tag: String,
            val spec: ComponentSpec,
            val start: Int,
            val selfClosing: Boolean,
            val attrs: Map<String, JsxAttrValue>,
            val nodeIssues: MutableList<JsxIssue>,
            val children: MutableList<ContentNode>,
        )

        val issues = mutableListOf<JsxIssue>()
        val roots = mutableListOf<ContentNode>()
        val stack = ArrayDeque<Frame>()
        // 未闭合的帧也是节点。入栈前限深度，孤立闭合的反查成本也随之有界。
        var nodeCount = 0
        var maxDepth = 0

        fun checkRoom() {
            if (nodeCount + stack.size >= maxNodes) throw JsxLimit("组件节点超过 $maxNodes 个可用额度")
        }

        fun currentChildren(): MutableList<ContentNode> = stack.lastOrNull()?.children ?: roots

        fun appendText(raw: String, start: Int, end: Int) {
            if (raw.isEmpty()) return
            val cur = currentChildren()
            val last = cur.lastOrNull()
            if (last is ContentNode.Text && last.end == start) {
                cur[cur.lastIndex] = ContentNode.Text(last.raw + raw, last.start, end) // 相邻文本合并（不计新节点）
            } else {
                checkRoom()
                cur += ContentNode.Text(raw, start, end)
                nodeCount++
            }
        }

        fun closeFrame(closeEnd: Int) {
            val f = stack.removeLast()
            issues += f.nodeIssues
            val node = ComponentNode(
                tag = f.tag, spec = f.spec, attrs = f.attrs, children = f.children.toList(),
                selfClosing = f.selfClosing, start = f.start, end = closeEnd, issues = f.nodeIssues.toList(),
            )
            val parentList: MutableList<ContentNode> = if (stack.isEmpty()) roots else stack.last().children
            parentList += ContentNode.Component(node)
            nodeCount++
        }

        for (t in tokens) when (t) {
            is JsxToken.Text -> appendText(t.raw, t.start, t.end)

            is JsxToken.Expression -> if (!t.isComment) {
                checkRoom()
                currentChildren() += ContentNode.Expr(t.raw, t.start, t.end)
                nodeCount++
            }

            is JsxToken.ElementClose -> {
                val idx = stack.indexOfLast { it.tag == t.tag }
                if (idx < 0) {
                    issues += JsxIssue(IssueKind.ORPHAN_CLOSE, "孤儿闭合标签 </${t.tag}>（无对应开标签），已忽略", t.start)
                } else {
                    while (stack.size - 1 > idx) {
                        val f = stack.last()
                        issues += JsxIssue(IssueKind.MISMATCH_CLOSE, "闭合标签 </${t.tag}> 与未闭合 <${f.tag}> 不匹配，已自动补齐", f.start)
                        closeFrame(t.end)
                    }
                    closeFrame(t.end)
                }
            }

            is JsxToken.Element -> {
                val spec = registry.spec(t.tag)
                if (spec == null) {
                    issues += JsxIssue(IssueKind.UNKNOWN_TAG, "注册表外标签 <${t.tag}>，按字面文本保留", t.start)
                    appendText(source.substring(t.start, t.end), t.start, t.end)
                    continue
                }
                checkRoom()
                if (stack.size >= depthLimit) throw JsxLimit("组件嵌套超过 $depthLimit 层")
                maxDepth = maxOf(maxDepth, stack.size + 1)

                // 属性校验（白名单 + 必填 + 枚举）
                val valid = LinkedHashMap<String, JsxAttrValue>()
                val nodeIssues = mutableListOf<JsxIssue>()
                val seen = mutableSetOf<String>()
                for (a in t.attrs) {
                    val aspec = spec.attrs[a.name]
                    if (aspec == null) {
                        nodeIssues += JsxIssue(IssueKind.UNKNOWN_ATTR, "<${t.tag}> 未知属性 ${a.name}，已忽略", t.start)
                        continue
                    }
                    if (!seen.add(a.name)) {
                        nodeIssues += JsxIssue(IssueKind.DUPLICATE_ATTR, "<${t.tag}> 重复属性 ${a.name}，保留首值", t.start)
                        continue
                    }
                    val v = a.value
                    if (aspec.enumValues.isNotEmpty() && v !is JsxAttrValue.Expr) {
                        val bad = (v is JsxAttrValue.Static && v.text !in aspec.enumValues) || v is JsxAttrValue.Bare
                        if (bad) {
                            nodeIssues += JsxIssue(
                                IssueKind.BAD_ENUM,
                                "<${t.tag}> 属性 ${a.name}=${if (v is JsxAttrValue.Bare) "(bare)" else "\"${(v as JsxAttrValue.Static).text}\""} 不在枚举 ${aspec.enumValues}，已忽略",
                                t.start,
                            )
                            continue
                        }
                    }
                    valid[a.name] = v
                }
                for ((name, aspec) in spec.attrs) {
                    if (aspec.required && name !in valid) {
                        nodeIssues += JsxIssue(IssueKind.MISSING_REQUIRED, "<${t.tag}> 缺少必要属性 $name", t.start)
                    }
                }

                // 父级约束（仅规范明写「必须」的约束强制）
                if (spec.allowedParent != null) {
                    val parentTag = stack.lastOrNull()?.tag
                    if (parentTag == null || parentTag !in spec.allowedParent) {
                        issues += JsxIssue(IssueKind.PARENT_CONSTRAINT, "<${t.tag}> 仅可位于 ${spec.allowedParent} 内，当前父级=${parentTag ?: "无"}", t.start)
                    }
                }

                if (t.selfClosing || spec.voidElement) {
                    issues += nodeIssues
                    val node = ComponentNode(t.tag, spec, valid, emptyList(), t.selfClosing, t.start, t.end, nodeIssues.toList())
                    currentChildren() += ContentNode.Component(node)
                    nodeCount++
                } else {
                    stack.addLast(Frame(t.tag, spec, t.start, t.selfClosing, valid, nodeIssues, mutableListOf()))
                }
            }
        }

        // EOF 自动补齐（PART 16：未闭合不丢消息）
        while (stack.isNotEmpty()) {
            val f = stack.last()
            issues += JsxIssue(IssueKind.UNCLOSED_AUTO, "<${f.tag}> 未闭合至文尾，已自动补齐（内容保留）", f.start)
            closeFrame(source.length)
        }

        return BuildResult(roots.toList(), issues.toList(), nodeCount, maxDepth)
    }
}
