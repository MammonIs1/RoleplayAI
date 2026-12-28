package ai.roleplay.domain.export

import ai.roleplay.domain.repo.BranchMessageFullRow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2：单会话分享导出——Markdown 构建纯函数断言。 */
class ConversationExporterTest {

    private fun row(
        id: String,
        speakerType: String?,
        speakerId: String?,
        content: String?,
        createdAt: Long? = 1_700_000_000_000,
    ) = BranchMessageFullRow(
        position = 1, messageId = id, versionId = "v-$id",
        speakerType = speakerType, speakerId = speakerId, content = content,
        metadataJson = null, createdAt = createdAt, versionCount = 1,
    )

    @Test
    fun headerAndCount() {
        val md = ConversationExporter.buildMarkdown(
            "测试会话",
            listOf(row("m1", "USER", null, "你好"), row("m2", "CHARACTER", "c1", "Hi")),
            nameResolver = { null }, exportedAt = 0,
        )
        assertTrue(md.startsWith("# 测试会话"))
        assertTrue(md.contains("共 2 条消息"))
        assertTrue(md.contains("导出自 RoleplayAI"))
    }

    @Test
    fun nameResolverPreferred() {
        val md = ConversationExporter.buildMarkdown(
            "T", listOf(row("m1", "CHARACTER", "c1", "Hi")),
            nameResolver = { sid -> if (sid == "c1") "艾莉丝" else null }, exportedAt = 0,
        )
        assertTrue(md.contains("**艾莉丝**"))
    }

    @Test
    fun typeFallbackLabels() {
        val md = ConversationExporter.buildMarkdown(
            "T",
            listOf(
                row("m1", "USER", null, "a"), row("m2", "CHARACTER", "x", "b"),
                row("m3", "AGENT", "y", "c"), row("m4", null, null, "d"),
            ),
            nameResolver = { null }, exportedAt = 0,
        )
        assertTrue(md.contains("**用户**"))
        assertTrue(md.contains("**角色**"))
        assertTrue(md.contains("**智能体**"))
        assertTrue(md.contains("**未知**"))
    }

    @Test
    fun nullContentNotPrintedAsLiteral() {
        val md = ConversationExporter.buildMarkdown(
            "T", listOf(row("m1", "USER", null, null)), nameResolver = { null }, exportedAt = 0,
        )
        assertFalse("空内容不得输出 null 字面量", md.contains("null"))
    }

    @Test
    fun blankTitleFallback() {
        val md = ConversationExporter.buildMarkdown("", emptyList(), nameResolver = { null }, exportedAt = 0)
        assertTrue(md.contains("# 未命名会话"))
    }

    @Test
    fun emptyRowsHeaderOnly() {
        val md = ConversationExporter.buildMarkdown("空会话", emptyList(), nameResolver = { null }, exportedAt = 0)
        assertTrue(md.contains("共 0 条消息"))
        assertTrue(md.contains("---"))
    }

    @Test
    fun timestampsRenderedWhenPresent() {
        val withTime = ConversationExporter.buildMarkdown(
            "T", listOf(row("m1", "USER", null, "a", createdAt = 1_700_000_000_000)),
            nameResolver = { null }, exportedAt = 1_700_000_000_000,
        )
        val noTime = ConversationExporter.buildMarkdown(
            "T", listOf(row("m1", "USER", null, "a", createdAt = null)),
            nameResolver = { null }, exportedAt = 0,
        )
        assertTrue(withTime.contains("2023-11-15") || withTime.length > noTime.length) // 时间渲染存在性（时区宽容）
        assertFalse(noTime.substringAfter("**用户**").substringBefore("\n\n").contains("·")) // 无时间戳不加间隔符
    }
}