package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 只计划尺寸，不加载 Android Paint，也不分配图片。 */
class TableImagePlanTest {
    private val single = listOf(listOf("a"))

    private fun rejectsBeforeWrap(widths: FloatArray, height: Float, count: Int = 1, padding: Float = 0f) {
        assertNull(planTableImage(widths, count, height, padding) { error("should not wrap") })
    }

    @Test fun exactPixelAndSideLimitsAreAllowedButOneFractionMoreIsNot() {
        for ((w, h) in listOf(8192 to 512, 512 to 8192, 2048 to 2048)) {
            val plan = planTableImage(floatArrayOf(w.toFloat()), 1, h.toFloat(), 0f) { single }!!
            assertEquals(w, plan.width)
            assertEquals(h, plan.height)
            rejectsBeforeWrap(floatArrayOf(w + 0.1f), h.toFloat())
            rejectsBeforeWrap(floatArrayOf(w.toFloat()), h + 0.1f)
        }
        rejectsBeforeWrap(floatArrayOf(8193f), 1f)
        rejectsBeforeWrap(floatArrayOf(1f), 8193f)
    }

    @Test fun nonFiniteNegativeAndOverflowCannotProduceTinyImages() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f, 0f, Float.MAX_VALUE)) {
            rejectsBeforeWrap(floatArrayOf(bad, 10f), 1f)
            rejectsBeforeWrap(floatArrayOf(1f), bad)
            if (bad != 0f) rejectsBeforeWrap(floatArrayOf(1f), 1f, padding = bad)
        }
        rejectsBeforeWrap(floatArrayOf(1f), 1f, count = Int.MAX_VALUE)
        rejectsBeforeWrap(floatArrayOf(), 1f)
        rejectsBeforeWrap(FloatArray(16) { 1f }, 1f, count = 33)
    }

    @Test fun parsedRectangleIsNotPermissionToAllocateAnImage() {
        val source = "|h".repeat(16) + "|\n" + "|-".repeat(16) + "|" + "\n|x|".repeat(31)
        val table = parseMarkdownTable(source)!!
        val widths = FloatArray(table.headers.size) { 224f }
        rejectsBeforeWrap(widths, 85f, table.rows.size + 1, 35f)
    }

    @Test fun usesTallestCellPlusBothPaddingsAndRoundsOnlyAfterSumming() {
        val result = planTableImage(floatArrayOf(11.3f, 21.1f), 2, 10.5f, 2f) { i ->
            listOf(listOf("a"), List(i + 1) { "b" })
        }!!
        assertEquals(33, result.width)
        assertArrayEquals(floatArrayOf(14.5f, 25f), result.rowHeights, 0f)
        assertEquals(40, result.height)
        assertEquals(listOf("b", "b"), result.rows.last().last())
    }

    @Test fun actualWrappedHeightCanCrossPixelOrSideLimitAndStopsAtFirstBreach() {
        for (w in listOf(2048f, 8f)) {
            var calls = 0
            val lines = if (w == 2048f) 21 else 82
            assertNull(planTableImage(floatArrayOf(w), 3, 100f, 0f) {
                calls++
                listOf(List(lines) { "a" })
            })
            assertEquals(1, calls)
        }
    }

    @Test fun malformedWrapperCannotPublishAPartialLayout() {
        assertNull(planTableImage(floatArrayOf(8f), 3, 1f, 0f) { if (it == 2) emptyList() else single })
        assertNull(planTableImage(floatArrayOf(8f), 1, 1f, 0f) { listOf(emptyList()) })
    }
}
