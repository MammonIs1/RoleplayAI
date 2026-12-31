package ai.roleplay.domain.rendering

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DateDomainTest {
    private fun domain(attrs: String = ""): DateDomain {
        val raw = "<date-picker $attrs/>"
        val tree = ComponentTreeBuilder.build(raw, JsxScanner.scan(raw, ComponentRegistry.classifier()))
        return (tree.roots.single() as ContentNode.Component).node.dateDomain!!
    }

    @Test fun utcDayRoundTripsAcrossEpochLeapAndDeviceOffsets() {
        val dates = domain()
        assertEquals(1900..2100, dates.years)
        for (iso in listOf("1900-01-01", "1969-12-31", "1970-01-01", "2000-02-29", "2024-03-10", "2100-12-31")) {
            val utc = Instant.parse("${iso}T00:00:00Z").toEpochMilli()
            assertEquals(iso, dates.fromUtc(utc))
            val state = dates.resolve(true, iso)
            assertEquals(utc, dates.selectedUtc(state))
            for (zone in listOf("Pacific/Kiritimati", "America/Los_Angeles", "Pacific/Apia")) {
                val today = Instant.ofEpochMilli(utc).atZone(ZoneId.of(zone)).toLocalDate()
                assertEquals(utc, dates.displayAnchorUtc(state, today))
            }
        }
    }

    @Test fun boundsRejectNonMidnightAndUnsafeMillisWithoutNormalizing() {
        val dates = domain("min='1969-12-31' max='1970-01-01'")
        assertEquals("1969-12-31", dates.fromUtc(-86_400_000L))
        assertEquals("1970-01-01", dates.fromUtc(0L))
        for (invalid in listOf(Long.MIN_VALUE, -172_800_000L, -86_400_001L, -1L, 1L, 86_400_000L, Long.MAX_VALUE)) {
            assertFalse(dates.acceptsUtc(invalid))
            assertNull(dates.fromUtc(invalid))
        }
    }

    @Test fun emptyOrInvalidDisplayClampsToRangeWithoutInventingASelection() {
        val dates = domain("min='2028-02-29' max='2028-03-03' value='2028-03-04' clearable")
        assertEquals(2028..2028, dates.years)
        assertEquals(ChoiceState.Invalid, dates.resolve(false, null))
        for (state in listOf(ChoiceState.Invalid, ChoiceState.Unset, ChoiceState.Cleared)) {
            assertNull(dates.selectedUtc(state))
            for ((today, expected) in listOf("2027-01-01" to "2028-02-29", "2028-03-01" to "2028-03-01", "2029-01-01" to "2028-03-03")) {
                val anchor = dates.displayAnchorUtc(state, LocalDate.parse(today))
                assertTrue(dates.acceptsUtc(anchor))
                assertEquals(expected, dates.fromUtc(anchor))
            }
        }
    }

    @Test fun historyMustAlreadyBeCanonicalAndCannotFallBackToInitial() {
        val dates = domain("defaultValue='2024-01-02' min='2024-01-01' max='2024-01-03'")
        assertEquals(ChoiceState.Selected("2024-01-02"), dates.resolve(false, null))
        for (bad in listOf(null, false, 0.0, 0L, LocalDate.parse("2024-01-01"), "2023-12-31", "2024-01-04", "2024-01-01 ")) {
            assertEquals(ChoiceState.Invalid, dates.resolve(true, bad))
        }
        assertEquals(ChoiceState.Selected("2024-01-01"), dates.resolve(true, "2024-01-01"))
    }
}
