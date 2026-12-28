package ai.roleplay.domain.export

import ai.roleplay.domain.repo.BranchMessageFullRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * P2：单会话分享导出——Markdown 构建（纯函数，可单测；SAF 写入由 UI 层负责）。
 * 完整数据备份见数据管理页（JSON 全量）；本导出面向「人读可分享」。
 */
object ConversationExporter {

    /**
     * 标题 + 消息行 → Markdown。
     * @param nameResolver speakerId → 显示名（角色/智能体名；null=按类型标签回落）
     * @param exportedAt 导出时间戳（可注入，测试确定性）
     */
    fun buildMarkdown(
        title: String,
        rows: List<BranchMessageFullRow>,
        nameResolver: (String?) -> String?,
        exportedAt: Long = System.currentTimeMillis(),
    ): String {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        sb.append("# ").append(title.ifBlank { "未命名会话" }).append("\n\n")
        sb.append("> 导出自 RoleplayAI · ").append(df.format(Date(exportedAt)))
            .append(" · 共 ").append(rows.size).append(" 条消息\n\n---\n\n")
        rows.forEach { r ->
            val who = nameResolver(r.speakerId) ?: when (r.speakerType) {
                "USER" -> "用户"
                "CHARACTER" -> "角色"
                "AGENT" -> "智能体"
                else -> r.speakerType ?: "未知"
            }
            sb.append("**").append(who).append("**")
            val ct = r.createdAt
            if (ct != null && ct > 0) sb.append(" · ").append(df.format(Date(ct)))
            sb.append("\n\n").append(r.content ?: "").append("\n\n---\n\n")
        }
        return sb.toString()
    }
}