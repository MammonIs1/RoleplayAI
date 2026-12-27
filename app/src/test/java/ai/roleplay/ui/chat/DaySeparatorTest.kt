package ai.roleplay.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** 视觉审查修复（日期分隔线）的边界逻辑测试。 */
class DaySeparatorTest {

    private fun tsOf(daysAgo: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun dayKeyGroupsSameDay() {
        val morning = tsOf(0, hour = 8)
        val evening = tsOf(0, hour = 23)
        assertEquals("同一天不同时刻 key 相同", dayKeyOf(morning), dayKeyOf(evening))
    }

    @Test
    fun dayKeySeparatesDays() {
        assertTrue("昨天与今天 key 不同", dayKeyOf(tsOf(0)) != dayKeyOf(tsOf(1)))
        assertTrue("昨天与前天 key 不同", dayKeyOf(tsOf(1)) != dayKeyOf(tsOf(2)))
    }

    @Test
    fun dayKeyOfZeroIsSentinel() {
        assertEquals(-1L, dayKeyOf(0))
        assertEquals(-1L, dayKeyOf(-5))
    }

    @Test
    fun dayLabelTodayYesterdayOld() {
        assertEquals("今天", dayLabel(tsOf(0)))
        assertEquals("昨天", dayLabel(tsOf(1)))
        val old = dayLabel(tsOf(10))
        assertTrue("10 天前应为 MM-dd 格式：$old", Regex("^\\d{2}-\\d{2}$").matches(old))
    }

    @Test
    fun dayLabelHandlesMidnightBoundary() {
        // 23:59 与次日 00:01 必须分属两天
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59)
        val late = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 1)
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val early = cal.timeInMillis
        assertTrue("23:59 与次日 00:01 应分天", dayKeyOf(late) != dayKeyOf(early))
    }
}