package ai.roleplay.core.error

/**
 * 报错分类（统计维度，docs/providers.md §8 扩展）。
 * 依据异常类型与 HTTP 状态码归入：网络 / 认证 / 配额 / 参数 / 服务端 / 解析 / 取消 / 其他。
 * 纯函数，单测覆盖。
 */
object ErrorClassifier {

    const val NET = "网络"
    const val AUTH = "认证"
    const val QUOTA = "配额"
    const val PARAM = "参数"
    const val SERVER = "服务端"
    const val PARSE = "解析"
    const val CANCEL = "取消"
    // 与仅凭错误文本猜测的 CANCEL 不同，此值只在运行明确停止时使用。
    const val STOPPED = "已停止"
    const val OTHER = "其他"

    fun isFailure(category: String?): Boolean = category != null && category != STOPPED

    fun classify(message: String?, exceptionClass: String? = null): String {
        val m = (message ?: "") + " " + (exceptionClass ?: "")
        val mm = m.lowercase()
        return when {
            mm.contains("cancel") || mm.contains("canceled") || mm.contains("中止") -> CANCEL
            // 认证/配额先于通用 4xx 判断
            mm.contains("http 401") || mm.contains("http 403") -> AUTH
            mm.contains("http 429") || mm.contains("rate limit") || mm.contains("quota") -> QUOTA
            mm.contains("http 400") || mm.contains("http 404") || mm.contains("http 422") -> PARAM
            Regex("http 5\\d\\d").containsMatchIn(mm) -> SERVER
            mm.contains("socket") || mm.contains("unknownhost") || mm.contains("ssl")
                || mm.contains("timeout") || mm.contains("econn") || mm.contains("eperm")
                || mm.contains("unable to resolve") || mm.contains("network") -> NET
            mm.contains("json") || mm.contains("invalid response") || mm.contains("parse") -> PARSE
            else -> OTHER
        }
    }
}
