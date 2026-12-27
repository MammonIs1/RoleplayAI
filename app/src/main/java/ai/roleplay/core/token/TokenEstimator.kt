package ai.roleplay.core.token

/**
 * 启发式 Token 估算（PLAN.md 3.2）：CJK≈1 token/字，其他≈4 char/token。
 * 仅用于 usage 缺失时的兜底，UI 标注「估算」。
 */
object TokenEstimator {
    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code >= 0x2E80) cjk++ else other++
        }
        return cjk + (other + 3) / 4
    }
}