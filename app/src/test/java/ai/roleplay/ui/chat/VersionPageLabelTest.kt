package ai.roleplay.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 版本页码标签测试。
 * 背景：真机验证暴露 `${'$'}` 转义误用——普通字符串误套原始字符串转义模式，
 * 页码渲染为字面量 "${pos.cur - 1}/2"。本测试锚定正确插值 + 回归防线。
 */
class VersionPageLabelTest {

    @Test
    fun firstOfTwoOmitsPrev() {
        assertEquals("1/2", versionPageLabel(cur = 1, total = 2))
    }

    @Test
    fun lastOfTwoOmitsNext() {
        assertEquals("1/2", versionPageLabel(cur = 2, total = 2))
    }

    @Test
    fun middleOfThreeShowsAll() {
        assertEquals("1/2/3", versionPageLabel(cur = 2, total = 3))
    }

    @Test
    fun firstOfThreeOmitsPrev() {
        assertEquals("1/2", versionPageLabel(cur = 1, total = 3))
    }

    @Test
    fun lastOfThreeOmitsNext() {
        assertEquals("2/3", versionPageLabel(cur = 3, total = 3))
    }

    @Test
    fun singleVersionShowsCurrentOnly() {
        assertEquals("1", versionPageLabel(cur = 1, total = 1))
    }

    @Test
    fun neverEmitsLiteralTemplateEscape() {
        // 回归防线：输出绝不含转义事故痕迹（'$' 字面量 / 未插值模板）
        for (cur in 1..5) for (total in 1..5) {
            val label = versionPageLabel(cur, total)
            assertFalse("cur=$cur total=$total 输出含字面量 $：$label", label.contains('$'))
            assertFalse("cur=$cur total=$total 输出含花括号：$label", label.contains('{'))
            assertFalse("cur=$cur total=$total 输出含 pos.：$label", label.contains("pos."))
        }
    }
}