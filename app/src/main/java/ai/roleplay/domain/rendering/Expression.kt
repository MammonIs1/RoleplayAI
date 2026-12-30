package ai.roleplay.domain.rendering

/**
 * N-4-1a · 表达式子集——词法→AST→求值（specs/05 §3.1，宪章文件三 PART 10 求值侧第一子轮）。
 *
 * 设计纪律（specs/05 D-N4-1/2/4）：
 * - 自研词法+求值，**不引 QuickJS**；求值面刻意收窄为「表达式子集」而非完整 JS；
 * - **默认拒绝**：标识符只能解析到注入作用域（[ExprEvalScope]），未注入=求值失败；
 *   函数调用=语法错误（无注入即不可用——比黑名单拦截更稳）；
 * - **诚实降级**：语法错误/求值失败 → [EvalOutcome.Err]（调用方=渲染字面量原文，不虚构值）；
 * - 支持受限数组和对象字面量；不支持局部函数定义、赋值、模板串。
 *
 * 文法（递归下降，优先级自低到高）：
 *   expr := ternary
 *   ternary := logic ('?' expr ':' expr)?
 *   logic := comparison (('&&'|'||') comparison)*
 *   comparison := additive (('=='|'!='|'==='|'!=='|'<'|'>'|'<='|'>=') additive)?
 *   additive := multiplicative (('+'|'-') multiplicative)*
 *   multiplicative := unary (('*'|'/'|'%') unary)*
 *   unary := '!' unary | '-' unary | primary
 *   primary := NUMBER | STRING | 'true' | 'false' | 'null' | IDENT | '(' expr ')'
 *
 * 值语义（JS-lite，如实登记差异）：数字=Double；字符串 + 标量 → 拼接；==/!= 为**类型相等**
 * （不做 JS 隐式转换——子集简化，{1=="1"}=false）；&&/|| 返回操作数（JS 语义，非布尔）；
 * falsy = false/0/""/null；除零/模零 → Err（不渲染 Infinity）；字符串比较=字典序。
 * 点路径引用（value.field/array[0]，消费 bindings）= N-4-1b；块指令 = N-4-1c。
 */

// ---- 词法 ----

private sealed class Tok {
    data class Num(val v: Double) : Tok()
    data class Str(val v: String) : Tok()
    data class Ident(val v: String) : Tok()
    data class Op(val v: String) : Tok() // 运算符/?/:/( / )
    data class Keyword(val v: String) : Tok() // true/false/null
}

private class LexException(message: String) : Exception(message)

/** 单遍词法（多字符运算符优先；字符串单双引号+反斜杠转义；未知字符=错误）。 */
private fun lex(src: String): List<Tok> {
    val out = mutableListOf<Tok>()
    var i = 0
    val n = src.length
    fun peek(o: Int = 0) = if (i + o < n) src[i + o] else '\u0000'
    fun at(s: String, o: Int = 0) = src.regionMatches(i, s, o, s.length)
    while (i < n) {
        val c = src[i]
        if (c.isWhitespace()) { i++; continue }
        if (out.size >= RenderBudgets.maxExprTokens) throw JsxLimit("表达式词元过多")
        when {
            c.isDigit() || (c == '.' && peek(1).isDigit()) -> {
                val start = i
                while (i < n && (src[i].isDigit() || src[i] == '.')) {
                    if (i - start >= 128) throw JsxLimit("表达式数字过长")
                    i++
                }
                val v = src.substring(start, i).toDoubleOrNull() ?: throw LexException("非法数字")
                out += Tok.Num(v)
            }
            c == '"' || c == '\'' -> {
                val quote = c
                i++
                val sb = StringBuilder()
                while (i < n && src[i] != quote) {
                    if (src[i] == '\\' && i + 1 < n) {
                        sb.append(
                            when (val e = src[i + 1]) {
                                'n' -> '\n'; 't' -> '\t'; 'r' -> '\r'
                                '\\' -> '\\'; quote -> quote
                                else -> e
                            },
                        )
                        i += 2
                    } else { sb.append(src[i]); i++ }
                }
                if (i >= n) throw LexException("字符串未闭合")
                i++ // 闭引号
                out += Tok.Str(sb.toString())
            }
            c.isLetter() || c == '_' || c == '$' -> {
                val sb = StringBuilder()
                while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) { sb.append(src[i]); i++ }
                val w = sb.toString()
                if (w == "true" || w == "false" || w == "null") {
                    out += Tok.Keyword(w)
                } else {
                    // N-4-1b：路径段延伸（.field / [常量整数下标]）——动态拼接/动态下标/字符串下标
                    // 不匹配常量形态 → 不延伸（留解析器报错 → 字面量降级，11.2「不允许动态拼接」）
                    val path = StringBuilder(w)
                    var segments = 0
                    while (i < n) {
                        when {
                            src[i] == '.' && i + 1 < n && (src[i + 1].isLetter() || src[i + 1] == '_' || src[i + 1] == '$') -> {
                                if (++segments > RenderBudgets.maxPathSegments) throw JsxLimit("表达式路径过深")
                                path.append('.')
                                i++
                                while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) { path.append(src[i]); i++ }
                            }
                            src[i] == '[' -> {
                                var j = i + 1
                                while (j < n && src[j].isDigit()) j++
                                if (j > i + 1 && j < n && src[j] == ']') {
                                    if (++segments > RenderBudgets.maxPathSegments) throw JsxLimit("表达式路径过深")
                                    checkedIndex(src, i + 1, j)
                                    path.append(src, i, j + 1) // append(s, start, end)：end=绝对索引（exclusive）
                                    i = j + 1
                                } else break // 非「[常量整数]」形态 → 停止延伸
                            }
                            else -> break
                        }
                    }
                    out += Tok.Ident(path.toString())
                }
            }
            at("===") || at("!==") -> { out += Tok.Op(if (at("===")) "===" else "!=="); i += 3 }
            at("==") || at("!=") || at("<=") || at(">=") || at("&&") || at("||") -> {
                out += Tok.Op(src.substring(i, i + 2)); i += 2
            }
            // N-4-2：{}[] 与 , 入运算符表（数组/对象字面量）；标识符后紧邻 [数字] 仍走路径延伸（不受影响）
            c in "+-*/%<>?!:(){}[]," -> { out += Tok.Op(c.toString()); i++ }
            else -> throw LexException("非法字符（位置 $i）")
        }
    }
    return out
}

// ---- AST ----

sealed class ExprNode {
    data class NumberLit(val v: Double) : ExprNode()
    data class StringLit(val v: String) : ExprNode()
    data class BoolLit(val v: Boolean) : ExprNode()
    data object NullLit : ExprNode()
    data class Ident(val name: String) : ExprNode()
    /** 同优先级的连续二元运算保持左结合，但不以左深嵌套表示。比较仍为 Binary。 */
    data class Chain(val first: ExprNode, val rest: List<Pair<String, ExprNode>>) : ExprNode()
    data class Binary(val op: String, val l: ExprNode, val r: ExprNode) : ExprNode()
    data class Unary(val op: String, val operand: ExprNode) : ExprNode()
    data class Ternary(val cond: ExprNode, val a: ExprNode, val b: ExprNode) : ExprNode()

    // N-4-2：数组/对象字面量（控件 options/marks 数据前提——specs/05 §3.3 受控控件数据协议）
    data class ArrayLit(val items: List<ExprNode>) : ExprNode()
    data class ObjectLit(val pairs: List<Pair<String, ExprNode>>) : ExprNode()
}

class ParseException(message: String) : Exception(message)

// ---- 递归下降解析 ----

private class Parser(private val toks: List<Tok>) {
    private var pos = 0
    private var entries = 0

    private fun reserveEntry() {
        if (++entries > RenderBudgets.maxLiteralEntries) throw JsxLimit("表达式集合项过多")
    }

    /** AR-18：递归重入深度计数，超限按预算失败处理。 */
    private var depth = 0

    /** AR-18 加固：unary 自递归深度计数（不经 ternary 的递归路径）。 */
    private var unaryDepth = 0
    private fun peek() = toks.getOrNull(pos)
    private fun next(): Tok = toks.getOrNull(pos++) ?: throw ParseException("意外输入结束")
    private fun acceptOp(v: String): Boolean {
        val t = peek()
        return if (t is Tok.Op && t.v == v) { pos++; true } else false
    }
    private fun expectOp(v: String) {
        if (!acceptOp(v)) throw ParseException("期望 '$v'")
    }

    fun parseExpr(): ExprNode {
        val e = ternary()
        if (pos != toks.size) throw ParseException("多余输入（位置 $pos）")
        checkDepth(e, 1)
        return e
    }

    /** 语法重入计数不包括优先级与同层节点；检查最终 AST 的所有分支，包括未命中的分支。 */
    private fun checkDepth(node: ExprNode, level: Int) {
        if (level > RenderBudgets.maxExprDepth) throw JsxLimit("表达式结构过深")
        when (node) {
            is ExprNode.Binary -> { checkDepth(node.l, level + 1); checkDepth(node.r, level + 1) }
            is ExprNode.Chain -> {
                checkDepth(node.first, level + 1)
                node.rest.forEach { checkDepth(it.second, level + 1) }
            }
            is ExprNode.Ternary -> {
                checkDepth(node.cond, level + 1)
                checkDepth(node.a, level + 1)
                checkDepth(node.b, level + 1)
            }
            is ExprNode.Unary -> checkDepth(node.operand, level + 1)
            is ExprNode.ArrayLit -> node.items.forEach { checkDepth(it, level + 1) }
            is ExprNode.ObjectLit -> node.pairs.forEach { checkDepth(it.second, level + 1) }
            else -> Unit
        }
    }

    private fun ternary(): ExprNode {
        // AR-18：深度上限在递归重入点检查（一切嵌套路径——括号/三元/数组/对象——都重入 ternary）；
        // 原无上限=对抗性深嵌套可 StackOverflow 主线程（render-reviewer 确证）；64 层远超合理表达式（规范示例 ≤3 层）
        if (++depth > RenderBudgets.maxExprDepth) throw JsxLimit("表达式嵌套过深")
        try {
            val cond = logic()
            return if (acceptOp("?")) {
                val a = ternary()
                expectOp(":")
                ExprNode.Ternary(cond, a, ternary())
            } else cond
        } finally {
            depth--
        }
    }

    private inline fun chain(a: String, b: String, c: String? = null, operand: () -> ExprNode): ExprNode {
        val first = operand()
        var rest: MutableList<Pair<String, ExprNode>>? = null
        while (true) {
            val op = (peek() as? Tok.Op)?.v ?: break
            if (op != a && op != b && op != c) break
            pos++
            if (rest == null) rest = mutableListOf()
            rest.add(op to operand())
        }
        return if (rest == null) first else ExprNode.Chain(first, rest)
    }

    private fun logic() = chain("&&", "||") { comparison() }

    private fun comparison(): ExprNode {
        val l = additive()
        val t = peek()
        if (t is Tok.Op && t.v in setOf("==", "!=", "===", "!==", "<", ">", "<=", ">=")) {
            pos++
            return ExprNode.Binary(t.v, l, additive())
        }
        return l
    }

    private fun additive() = chain("+", "-") { multiplicative() }
    private fun multiplicative() = chain("*", "/", "%") { unary() }

    private fun unary(): ExprNode {
        // AR-18 加固：unary 自递归深度上限（!!!!x… 链在单个 ternary 帧内无限递归——Astra 交叉审计证据）
        if (++unaryDepth > RenderBudgets.maxExprDepth) throw JsxLimit("表达式一元运算过深")
        try {
            val t = peek()
            if (t is Tok.Op && (t.v == "!" || t.v == "-")) { pos++; return ExprNode.Unary(t.v, unary()) }
            return primary()
        } finally {
            unaryDepth--
        }
    }

    private fun primary(): ExprNode = when (val t = next()) {
        is Tok.Num -> ExprNode.NumberLit(t.v)
        is Tok.Str -> ExprNode.StringLit(t.v)
        is Tok.Keyword -> when (t.v) { "true" -> ExprNode.BoolLit(true); "false" -> ExprNode.BoolLit(false); else -> ExprNode.NullLit }
        is Tok.Ident -> {
            // 函数调用拒绝（默认拒绝纪律：{fetch("…")}/{eval(…)} → 语法错误 → 字面量降级）
            if (peek() is Tok.Op && (peek() as Tok.Op).v == "(") {
                throw ParseException("不支持函数调用")
            }
            ExprNode.Ident(t.v)
        }
        is Tok.Op -> when (t.v) {
            "(" -> {
                val e = ternary()
                expectOp(")")
                e
            }
            // N-4-2：数组字面量 [expr, …]（空数组合法；尾逗号不支持=语法错误→字面量）
            "[" -> {
                val items = mutableListOf<ExprNode>()
                if (!acceptOp("]")) {
                    while (true) {
                        reserveEntry()
                        items += ternary()
                        if (acceptOp(",")) continue
                        expectOp("]")
                        break
                    }
                }
                ExprNode.ArrayLit(items)
            }
            // N-4-2：对象字面量 {key: expr, …}（key=标识符或字符串；空对象合法）
            "{" -> {
                val pairs = mutableListOf<Pair<String, ExprNode>>()
                if (!acceptOp("}")) {
                    while (true) {
                        reserveEntry()
                        val keyTok = next()
                        val key = when (keyTok) {
                            is Tok.Ident -> keyTok.v
                            is Tok.Str -> keyTok.v
                            else -> throw ParseException("对象键须为标识符或字符串")
                        }
                        expectOp(":")
                        pairs += key to ternary()
                        if (acceptOp(",")) continue
                        expectOp("}")
                        break
                    }
                }
                ExprNode.ObjectLit(pairs)
            }
            else -> throw ParseException("意外符号 '${t.v}'")
        }
    }
}

internal fun checkExpressionSource(raw: String) {
    if (raw.length > RenderBudgets.maxExprSource) throw JsxLimit("表达式原文过长")
}

/** 独立入口保留 null 契约；消息内区别语法错误与超限，后者退回整块只读原文。 */
fun parseExpression(raw: String): ExprNode? = try {
    parseForRender(raw)
} catch (_: JsxLimit) {
    null
}

internal fun parseForRender(raw: String): ExprNode? {
    checkExpressionSource(raw)
    return try {
        val toks = lex(raw)
        if (toks.isEmpty()) null else Parser(toks).parseExpr()
    } catch (_: LexException) {
        null
    } catch (_: ParseException) {
        null
    }
}

// ---- 求值（默认拒绝作用域） ----

/**
 * 求值作用域——**默认拒绝**：只解析注入的标识符（[has]=false → 求值失败）。
 * N-4-2 MessageScope（控件状态）与 N-4-4 绑定路径（bindings payload）注入此接口。
 */
interface ExprEvalScope {
    fun has(name: String): Boolean
    fun get(name: String): Any?
}

/** 空作用域（默认拒绝基线）：一切标识符未声明 → 字面量降级（N-4-1c 接线默认态，行为与现状一致）。 */
object EmptyExprScope : ExprEvalScope {
    override fun has(name: String) = false
    override fun get(name: String): Any? = null
}

sealed class EvalOutcome {
    data class Ok(val value: Any?) : EvalOutcome() {
        override fun toString() = "Ok(…)" // 不让调试日志隐式遍历集合或暴露字段值
    }
    data class Err(val reason: String) : EvalOutcome()
}

private class EvalException(message: String) : Exception(message)

/** JS-lite truthiness（falsy=false/0/""/null；其余 truthy——如实登记，不含 undefined/NaN 字面量场景）。 */
internal fun truthy(v: Any?): Boolean = when (v) {
    null -> false
    is Boolean -> v
    is Number -> v.toDouble() != 0.0
    is String -> v.isNotEmpty()
    else -> true
}

/** 类型相等（== 语义子集：无隐式转换——{1=="1"}=false，文档化差异；Number 间按数值相等）。 */
private fun jsEquals(a: Any?, b: Any?): Boolean = when {
    a == null && b == null -> true
    a == null || b == null -> false
    a is Number && b is Number -> a.toDouble() == b.toDouble()
    a is String && b is String -> a == b
    a is Boolean && b is Boolean -> a == b
    else -> false // 跨类型=不相等（子集简化）
}

private fun toDouble(v: Any?, ctx: String): Double = when (v) {
    is Number -> v.toDouble() // N-4-1b：Number 宽容（bindings JSON Integer/Long 与字面量 Double 同权）
    else -> throw EvalException("$ctx 非数值")
}

private fun checkedIndex(path: String, start: Int, end: Int): Int {
    if (end - start !in 1..10) throw JsxLimit("表达式下标过长")
    return path.substring(start, end).toIntOrNull()?.takeIf { it in 0..RenderBudgets.maxPathIndex }
        ?: throw JsxLimit("表达式下标超过允许范围")
}

/**
 * N-4-1b · 路径解析（specs/05 §3.4，PART 11 绑定路径引用的求值侧）：
 * 根=首段（默认拒绝：未注入即失败）；段遍历 .field（JSONObject/Map）与 [常量下标]（JSONArray/List）；
 * 缺失字段/越界下标/标量取段/跨类型 → Err（诚实降级字面量，不猜测不虚构——11.2 纪律）。
 * 支持值形态：org.json.JSONObject/JSONArray（bindings payload 黑盒透传）+ Map/List（MessageScope 前瞻）。
 */
private fun ExpressionSession.resolvePath(path: String, scope: ExprEvalScope): Any? {
    checkExpressionSource(path)
    chargeChars(path.length)
    val rootEnd = path.indexOfFirst { it == '.' || it == '[' }
    val root = if (rootEnd < 0) path else path.substring(0, rootEnd)
    if (!scope.has(root)) throw EvalException("未声明标识符（默认拒绝）")
    var cur: Any? = norm(scope.get(root))
    if (rootEnd < 0) return cur
    var i = rootEnd
    var segments = 0
    while (i < path.length) {
        if (++segments > RenderBudgets.maxPathSegments) throw JsxLimit("表达式路径过深")
        chargeSteps()
        when (path[i]) {
            '.' -> {
                i++
                val segStart = i
                while (i < path.length && path[i] != '.' && path[i] != '[') i++
                val seg = path.substring(segStart, i)
                cur = norm(
                    when (cur) {
                        is org.json.JSONObject ->
                            if (cur.has(seg)) cur.opt(seg) else throw EvalException("路径不存在")
                        is Map<*, *> ->
                            if (cur.containsKey(seg)) cur[seg] else throw EvalException("路径不存在")
                        null -> throw EvalException("路径中断（null）")
                        else -> throw EvalException("路径类型不符（标量/数组取字段）")
                    },
                )
            }
            '[' -> {
                val close = path.indexOf(']', i)
                if (close < 0) throw EvalException("畸形下标")
                val idx = checkedIndex(path, i + 1, close)
                cur = norm(
                    when (cur) {
                        is org.json.JSONArray ->
                            if (idx in 0 until cur.length()) cur.opt(idx) else throw EvalException("下标越界")
                        is List<*> -> {
                            if (idx !in cur.indices) throw EvalException("下标越界")
                            if (cur !is RandomAccess) chargeSteps(idx)
                            cur[idx]
                        }
                        null -> throw EvalException("路径中断（null）")
                        else -> throw EvalException("路径类型不符（标量/对象取索引）")
                    },
                )
                i = close + 1
            }
            else -> throw EvalException("畸形路径")
        }
    }
    return cur
}

/** JSON null 哨兵归一：org.json 的 JSONObject.NULL → Kotlin null（bindings 显式 null=诚实 null 值）。 */
private fun norm(v: Any?): Any? = if (v === org.json.JSONObject.NULL) null else v

/** 独立入口也走完整保护。生产展开共享 [ExpressionSession]，超限直接退回所在块。 */
fun evaluateExpression(node: ExprNode, scope: ExprEvalScope): EvalOutcome = try {
    ExpressionSession().evaluate(node, scope)
} catch (e: JsxLimit) {
    EvalOutcome.Err(e.reason)
}

/** 只存活于一个消息快照或一次点击。按模板字符串身份缓存 AST（包括语法失败），绝不缓存作用域值。 */
internal class ExpressionSession {
    private val parsed = java.util.IdentityHashMap<String, ExprNode?>()
    private var steps = RenderBudgets.maxEvalSteps
    private var chars = RenderBudgets.maxEvalChars

    fun chargeSteps(count: Int = 1) {
        if (count < 0 || count > steps) throw JsxLimit("本条消息的表达式求值步骤过多")
        steps -= count
    }

    fun chargeChars(count: Int) {
        if (count !in 0..RenderBudgets.maxScalarChars) throw JsxLimit("表达式文字过长")
        if (count > chars) throw JsxLimit("本条消息的表达式文字处理量过大")
        chars -= count
    }

    fun compile(raw: String): ExprNode? {
        if (!parsed.containsKey(raw)) parsed[raw] = parseForRender(raw)
        return parsed[raw]
    }

    fun evaluate(node: ExprNode, scope: ExprEvalScope): EvalOutcome = try {
        EvalOutcome.Ok(Evaluator(scope).ev(node, 1))
    } catch (e: EvalException) {
        EvalOutcome.Err(e.message ?: "求值失败")
    }

    private inner class Evaluator(private val scope: ExprEvalScope) {
        private var entries = RenderBudgets.maxLiteralEntries
        private var concatChars = RenderBudgets.maxScalarChars

        private fun reserveEntries(count: Int) {
            if (count !in 0..entries) throw JsxLimit("表达式集合项过多")
            chargeSteps(count)
            entries -= count
        }

        fun ev(node: ExprNode, depth: Int): Any? {
            if (depth > RenderBudgets.maxExprDepth) throw JsxLimit("表达式结构过深")
            chargeSteps()
            return when (node) {
                is ExprNode.NumberLit -> finite(node.v)
                is ExprNode.StringLit -> node.v.also { chargeChars(it.length) }
                is ExprNode.BoolLit -> node.v
                ExprNode.NullLit -> null
                is ExprNode.Ident -> resolvePath(node.name, scope).also {
                    if (it is String) chargeChars(it.length)
                    if (it is Number) finite(it.toDouble())
                }
                is ExprNode.Unary -> {
                    val value = ev(node.operand, depth + 1)
                    when (node.op) {
                        "!" -> !truthy(value)
                        "-" -> -toDouble(value, "一元负号")
                        else -> throw EvalException("未知一元运算符")
                    }
                }
                is ExprNode.Binary -> binary(node.op, ev(node.l, depth + 1), node.r, depth + 1)
                is ExprNode.Chain -> {
                    var value = ev(node.first, depth + 1)
                    for ((op, right) in node.rest) {
                        chargeSteps() // 短路也访问运算符，但不读取右操作数
                        value = binary(op, value, right, depth + 1)
                    }
                    value
                }
                is ExprNode.Ternary -> ev(if (truthy(ev(node.cond, depth + 1))) node.a else node.b, depth + 1)
                is ExprNode.ArrayLit -> {
                    reserveEntries(node.items.size)
                    node.items.map { ev(it, depth + 1) }
                }
                is ExprNode.ObjectLit -> {
                    reserveEntries(node.pairs.size)
                    node.pairs.associate { (k, v) ->
                        chargeChars(k.length)
                        k to ev(v, depth + 1)
                    }
                }
            }
        }

        private fun binary(op: String, l: Any?, right: ExprNode, depth: Int): Any? {
            if (op == "&&") return if (truthy(l)) ev(right, depth) else l
            if (op == "||") return if (truthy(l)) l else ev(right, depth)
            val r = ev(right, depth)
            if (op == "+" && (l is String || r is String)) {
                val a = fmt(l) ?: throw EvalException("拼接仅支持标量")
                val b = fmt(r) ?: throw EvalException("拼接仅支持标量")
                if (a.length > concatChars || b.length > concatChars - a.length) throw JsxLimit("表达式拼接文字过长")
                concatChars -= a.length + b.length
                chargeChars(a.length + b.length)
                return a + b
            }
            return scalarOp(op, l, r)
        }
    }
}

private fun finite(value: Double): Double = value.takeIf { it.isFinite() } ?: throw EvalException("非有限数值")

private fun scalarOp(op: String, l: Any?, r: Any?): Any {
    val number = when (op) {
        "+" -> toDouble(l, "+ 左") + toDouble(r, "+ 右")
        "-" -> toDouble(l, "- 左") - toDouble(r, "- 右")
        "*" -> toDouble(l, "* 左") * toDouble(r, "* 右")
        "/" -> {
            val d = toDouble(r, "/ 右")
            if (d == 0.0) throw EvalException("除零（诚实失败，不渲染 Infinity）")
            toDouble(l, "/ 左") / d
        }
        "%" -> {
            val d = toDouble(r, "% 右")
            if (d == 0.0) throw EvalException("模零（诚实失败）")
            toDouble(l, "% 左") % d
        }
        "==", "===" -> return jsEquals(l, r)
        "!=", "!==" -> return !jsEquals(l, r)
        "<", ">", "<=", ">=" -> return compare(op, l, r)
        else -> throw EvalException("未知运算符")
    }
    return finite(number)
}

private fun compare(op: String, l: Any?, r: Any?): Boolean {
    if (l is Number && r is Number) {
        val a = l.toDouble()
        val b = r.toDouble()
        return when (op) { "<" -> a < b; ">" -> a > b; "<=" -> a <= b; else -> a >= b }
    }
    if (l is String && r is String) {
        return when (op) { "<" -> l < r; ">" -> l > r; "<=" -> l <= r; else -> l >= r }
    }
    throw EvalException("比较类型不匹配（子集不跨类型）")
}

/** 仅格式化可显示的有限标量。拒绝借助 toString 隐式遍历任意集合。 */
internal fun fmt(v: Any?): String? = when (v) {
    null -> "null"
    is Boolean -> v.toString()
    is Number -> {
        val d = v.toDouble()
        if (!d.isFinite()) null
        else if (d == d.toLong().toDouble() && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()
    }
    is String -> v.takeIf { it.length <= RenderBudgets.maxScalarChars }
    else -> null
}
