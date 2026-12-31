package ai.roleplay.domain.agent

/** 仅供绑定投影。Android 与 JVM 的 org.json 对重复键、宽松语法和类型转换的处理不同。
 * 这里按契约逐项消费，不建立可供求值器遍历的 JSON 树。拒绝原因不带任何工具内容。
 */
internal class BindingJson(private val source: String) {
    class Invalid : Exception()
    class Limit : Exception()

    private var at = 0
    private var remaining = 512

    init {
        if (source.length > MAX_BYTES || source.toByteArray().size > MAX_BYTES) throw Limit()
    }

    private fun space() {
        while (at < source.length && source[at] in " \t\r\n") at++
    }

    private fun take(c: Char): Boolean {
        space()
        if (source.getOrNull(at) != c) return false
        at++
        return true
    }

    fun end() {
        space()
        if (at != source.length) throw Invalid()
    }

    fun fields(block: (String) -> Unit) {
        if (!take('{')) throw Invalid()
        if (take('}')) return
        val keys = mutableSetOf<String>()
        do {
            if (--remaining < 0) throw Limit()
            val key = text(64)
            if (!keys.add(key) || !take(':')) throw Invalid()
            block(key)
        } while (take(','))
        if (!take('}')) throw Invalid()
    }

    fun items(max: Int, block: () -> Unit) {
        if (!take('[')) throw Invalid()
        if (take(']')) return
        var count = 0
        do {
            if (++count > max || --remaining < 0) throw Limit()
            block()
        } while (take(','))
        if (!take(']')) throw Invalid()
    }

    fun text(max: Int): String {
        if (!take('"')) throw Invalid()
        val out = StringBuilder()
        while (at < source.length) {
            val c = source[at++]
            if (c == '"') {
                if (out.any { it.isSurrogate() } && !Charsets.UTF_8.newEncoder().canEncode(out)) throw Invalid()
                return out.toString()
            }
            if (out.length >= max) throw Limit()
            if (c < ' ') throw Invalid()
            out.append(if (c == '\\') escape() else c)
        }
        throw Invalid()
    }

    private fun next() = source.getOrNull(at++) ?: throw Invalid()

    private fun escape(): Char = when (val c = next()) {
        '"', '\\', '/' -> c
        'b' -> '\b'
        'f' -> '\u000c'
        'n' -> '\n'
        'r' -> '\r'
        't' -> '\t'
        'u' -> {
            var value = 0
            repeat(4) {
                val digit = next()
                if (digit !in "0123456789abcdefABCDEF") throw Invalid()
                value = value * 16 + digit.digitToInt(16)
            }
            value.toChar()
        }
        else -> throw Invalid()
    }

    /** 只检查对象边界、JSON 文法和限额，保留原始对象；不解释评分项目或将数字转换成 Double。 */
    fun opaqueObject(): String {
        space()
        val start = at
        fields { skipValue(depth = 3) } // 根实体为第 1 层，评分对象为第 2 层
        if (at - start > 8192) throw Limit()
        return source.substring(start, at)
    }

    private fun skipValue(depth: Int) {
        space()
        when (source.getOrNull(at)) {
            '{', '[' -> {
                if (depth > 6) throw Limit()
                if (source[at] == '{') fields { skipValue(depth + 1) }
                else items(64) { skipValue(depth + 1) }
            }
            '"' -> text(4096)
            else -> {
                val start = at
                while (at < source.length && source[at] !in " \r\n\t,]}") {
                    if (at - start >= 128) throw Limit()
                    at++
                }
                if (!PRIMITIVE.matches(source.substring(start, at))) throw Invalid()
            }
        }
    }

    companion object {
        const val MAX_BYTES = 65_536
        private val PRIMITIVE = Regex("""true|false|null|-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?""")
    }
}
