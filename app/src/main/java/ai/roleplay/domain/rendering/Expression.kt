package ai.roleplay.domain.rendering

/**
 * N-4-1a · 表达式子集——词法→AST→求值（specs/05 §3.1，宪章文件三 PART 10 求值侧第一子轮）。
 *
 * 设计纪律（specs/05 D-N4-1/2/4）：
 * - 自研词法+求值，**不引 QuickJS**；求值面刻意收窄为「表达式子集」而非完整 JS；
 * - **默认拒绝**：标识符只能解析到注入作用域（[ExprEvalScope]），未注入=求值失败；
 *   函数调用=语法错误（无注入即不可用——比黑名单拦截更稳）；
 * - **诚实降级**：语法错误/求值失败 → [EvalOutcome.Err]（调用方=渲染字面量原文，不虚构值）；
 * - 局部函数定义/赋值/模板串/字面量数组不支持（N-4-1a 边界，遇之 Err——文档化）。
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
 * 值语义（JS-lite，如实登记差异）：数字=Double；字符串 + 任意 → 拼接；==/!= 为**类型相等**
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
        when {
            c.isWhitespace() -> i++
            c.isDigit() || (c == '.' && peek(1).isDigit()) -> {
                val sb = StringBuilder()
                while (i < n && (src[i].isDigit() || src[i] == '.')) { sb.append(src[i]); i++ }
                val v = sb.toString().toDoubleOrNull() ?: throw LexException("非法数字：$sb")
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
                out += if (w == "true" || w == "false" || w == "null") Tok.Keyword(w) else Tok.Ident(w)
            }
            at("===") || at("!==") -> { out += Tok.Op(if (at("===")) "===" else "!=="); i += 3 }
            at("==") || at("!=") || at("<=") || at(">=") || at("&&") || at("||") -> {
                out += Tok.Op(src.substring(i, i + 2)); i += 2
            }
            c in "+-*/%<>?!:()" -> { out += Tok.Op(c.toString()); i++ }
            else -> throw LexException("非法字符：'$c'（位置 $i）")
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
    data class Binary(val op: String, val l: ExprNode, val r: ExprNode) : ExprNode()
    data class Unary(val op: String, val operand: ExprNode) : ExprNode()
    data class Ternary(val cond: ExprNode, val a: ExprNode, val b: ExprNode) : ExprNode()
}

class ParseException(message: String) : Exception(message)

// ---- 递归下降解析 ----

private class Parser(private val toks: List<Tok>) {
    private var pos = 0
    private fun peek() = toks.getOrNull(pos)
    private fun next(): Tok = toks.getOrNull(pos++) ?: throw ParseException("意外输入结束")
    private fun acceptOp(v: String): Boolean {
        val t = peek()
        return if (t is Tok.Op && t.v == v) { pos++; true } else false
    }
    private fun expectOp(v: String) {
        if (!acceptOp(v)) throw ParseException("期望 '$v'，实际 ${peek()?.let { (it as? Tok.Op)?.v ?: it.toString() } ?: "EOF"}")
    }

    fun parseExpr(): ExprNode {
        val e = ternary()
        if (pos != toks.size) throw ParseException("多余输入（位置 $pos）：${toks[pos]}")
        return e
    }

    private fun ternary(): ExprNode {
        val cond = logic()
        return if (acceptOp("?")) {
            val a = ternary()
            expectOp(":")
            ExprNode.Ternary(cond, a, ternary())
        } else cond
    }

    private fun logic(): ExprNode {
        var l = comparison()
        while (true) {
            val t = peek()
            if (t is Tok.Op && (t.v == "&&" || t.v == "||")) { pos++; l = ExprNode.Binary(t.v, l, comparison()) } else return l
        }
    }

    private fun comparison(): ExprNode {
        val l = additive()
        val t = peek()
        if (t is Tok.Op && t.v in setOf("==", "!=", "===", "!==", "<", ">", "<=", ">=")) {
            pos++
            return ExprNode.Binary(t.v, l, additive())
        }
        return l
    }

    private fun additive(): ExprNode {
        var l = multiplicative()
        while (true) {
            val t = peek()
            if (t is Tok.Op && (t.v == "+" || t.v == "-")) { pos++; l = ExprNode.Binary(t.v, l, multiplicative()) } else return l
        }
    }

    private fun multiplicative(): ExprNode {
        var l = unary()
        while (true) {
            val t = peek()
            if (t is Tok.Op && (t.v == "*" || t.v == "/" || t.v == "%")) { pos++; l = ExprNode.Binary(t.v, l, unary()) } else return l
        }
    }

    private fun unary(): ExprNode {
        val t = peek()
        if (t is Tok.Op && (t.v == "!" || t.v == "-")) { pos++; return ExprNode.Unary(t.v, unary()) }
        return primary()
    }

    private fun primary(): ExprNode = when (val t = next()) {
        is Tok.Num -> ExprNode.NumberLit(t.v)
        is Tok.Str -> ExprNode.StringLit(t.v)
        is Tok.Keyword -> when (t.v) { "true" -> ExprNode.BoolLit(true); "false" -> ExprNode.BoolLit(false); else -> ExprNode.NullLit }
        is Tok.Ident -> {
            // 函数调用拒绝（默认拒绝纪律：{fetch("…")}/{eval(…)} → 语法错误 → 字面量降级）
            if (peek() is Tok.Op && (peek() as Tok.Op).v == "(") {
                throw ParseException("不支持函数调用：${t.v}(…)（表达式子集=默认拒绝）")
            }
            ExprNode.Ident(t.v)
        }
        is Tok.Op -> if (t.v == "(") {
            val e = ternary()
            expectOp(")")
            e
        } else throw ParseException("意外符号 '${t.v}'")
        null -> throw ParseException("意外输入结束")
    }
}

/** 解析入口：raw → AST；语法错误=null（调用方降级字面量）。 */
fun parseExpression(raw: String): ExprNode? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return try {
        Parser(lex(trimmed)).parseExpr()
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

sealed class EvalOutcome {
    data class Ok(val value: Any?) : EvalOutcome()
    data class Err(val reason: String) : EvalOutcome()
}

private class EvalException(message: String) : Exception(message)

/** JS-lite truthiness（falsy=false/0/""/null；其余 truthy——如实登记，不含 undefined/NaN 字面量场景）。 */
private fun truthy(v: Any?): Boolean = when (v) {
    null -> false
    is Boolean -> v
    is Double -> v != 0.0
    is String -> v.isNotEmpty()
    else -> true
}

/** 类型相等（== 语义子集：无隐式转换——{1=="1"}=false，文档化差异）。 */
private fun jsEquals(a: Any?, b: Any?): Boolean = when {
    a == null && b == null -> true
    a == null || b == null -> false
    a is Double && b is Double -> a == b
    a is String && b is String -> a == b
    a is Boolean && b is Boolean -> a == b
    else -> false // 跨类型=不相等（子集简化）
}

private fun toDouble(v: Any?, ctx: String): Double = when (v) {
    is Double -> v
    else -> throw EvalException("$ctx 非数值：$v")
}

/** 求值入口：AST+作用域 → Ok/Err（Err=调用方降级字面量，诚实不虚构）。 */
fun evaluateExpression(node: ExprNode, scope: ExprEvalScope): EvalOutcome = try {
    EvalOutcome.Ok(ev(node, scope))
} catch (e: EvalException) {
    EvalOutcome.Err(e.message ?: "求值失败")
}

private fun ev(node: ExprNode, scope: ExprEvalScope): Any? = when (node) {
    is ExprNode.NumberLit -> node.v
    is ExprNode.StringLit -> node.v
    is ExprNode.BoolLit -> node.v
    ExprNode.NullLit -> null
    is ExprNode.Ident -> {
        if (!scope.has(node.name)) throw EvalException("未声明标识符：${node.name}（默认拒绝）")
        scope.get(node.name)
    }
    is ExprNode.Unary -> when (node.op) {
        "!" -> !truthy(ev(node.operand, scope))
        else -> -toDouble(ev(node.operand, scope), "一元负号")
    }
    is ExprNode.Binary -> binary(node, scope)
    is ExprNode.Ternary -> if (truthy(ev(node.cond, scope))) ev(node.a, scope) else ev(node.b, scope)
}

private fun binary(node: ExprNode.Binary, scope: ExprEvalScope): Any? {
    val l = ev(node.l, scope)
    val r = ev(node.r, scope)
    return when (node.op) {
        // &&/|| 返回操作数（JS 语义，非布尔）
        "&&" -> if (!truthy(l)) l else r
        "||" -> if (truthy(l)) l else r
        "+" -> if (l is String || r is String) "${fmt(l)}${fmt(r)}" else toDouble(l, "+ 左") + toDouble(r, "+ 右")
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
        "==", "===" -> jsEquals(l, r)
        "!=", "!==" -> !jsEquals(l, r)
        "<", ">", "<=", ">=" -> compare(node.op, l, r)
        else -> throw EvalException("未知运算符 ${node.op}")
    }
}

private fun compare(op: String, l: Any?, r: Any?): Boolean {
    if (l is Double && r is Double) {
        return when (op) { "<" -> l < r; ">" -> l > r; "<=" -> l <= r; else -> l >= r }
    }
    if (l is String && r is String) {
        return when (op) { "<" -> l < r; ">" -> l > r; "<=" -> l <= r; else -> l >= r }
    }
    throw EvalException("比较类型不匹配（子集不跨类型）：$l $op $r")
}

/** 值→显示文本（拼接/错误消息用；整数去 .0）。 */
private fun fmt(v: Any?): String = when (v) {
    null -> "null"
    is Boolean -> v.toString()
    is Double -> if (v == v.toLong().toDouble() && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
    is String -> v
    else -> v.toString()
}