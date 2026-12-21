package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JalaliCalendarTest {

    @Test
    fun matches_known_borkowski_conversion_vector() {
        assertEquals(Triple(2016, 4, 11), Jalali.toGregorian(1395, 1, 23))
        assertEquals(Jalali.JDate(1395, 1, 23), Jalali.toJalali(2016, 4, 11))
    }

    @Test
    fun handles_consecutive_common_and_leap_esfand_boundaries() {
        assertEquals(30, Jalali.daysInMonth(1403, 12))
        assertEquals(29, Jalali.daysInMonth(1404, 12))
        assertEquals(Triple(2025, 3, 20), Jalali.toGregorian(1403, 12, 30))
        assertEquals(Triple(2025, 3, 21), Jalali.toGregorian(1404, 1, 1))
        assertEquals(Jalali.JDate(1404, 1, 1), Jalali.toJalali(2025, 3, 21))
    }

    @Test
    fun round_trips_dates_around_every_borkowski_break_year() {
        val years = listOf(
            -60, 8, 9, 37, 38, 198, 199, 425, 426, 685, 686, 755, 756,
            817, 818, 1110, 1111, 1180, 1181, 1209, 1210, 1634, 1635,
            2059, 2060, 2096, 2097, 2191, 2192, 2261, 2262, 2323, 2324,
            2393, 2394, 2455, 2456, 3177
        )
        for (year in years) {
            val first = Jalali.toGregorian(year, 1, 1)
            assertEquals(
                "Farvardin 1 round-trip for Jalali year $year",
                Jalali.JDate(year, 1, 1),
                Jalali.toJalali(first.first, first.second, first.third)
            )

            val esfandLength = Jalali.daysInMonth(year, 12)
            assertTrue(esfandLength == 29 || esfandLength == 30)
            val last = Jalali.toGregorian(year, 12, esfandLength)
            assertEquals(
                "Last day round-trip for Jalali year $year",
                Jalali.JDate(year, 12, esfandLength),
                Jalali.toJalali(last.first, last.second, last.third)
            )
        }
    }

    @Test
    fun parsing_rejects_jalali_years_outside_supported_range() {
        assertEquals(null, Jalali.parseIso("9999/01/01"))
        assertEquals(null, Jalali.parseIso("-62/01/01"))
    }

    @Test
    fun from_millis_accepts_both_supported_calendar_year_boundaries() {
        val first = Jalali.toMillis(-61, 1, 1)
        val lastDay = Jalali.daysInMonth(3177, 12)
        val last = Jalali.toMillis(3177, 12, lastDay)
        assertEquals(Jalali.JDate(-61, 1, 1), Jalali.fromMillis(first))
        assertEquals(Jalali.JDate(3177, 12, lastDay), Jalali.fromMillis(last))
    }

    @Test
    fun from_millis_rejects_extreme_timestamps_before_calendar_arithmetic() {
        for (timestamp in listOf(Long.MIN_VALUE, Long.MAX_VALUE)) {
            var rejected = false
            try {
                Jalali.fromMillis(timestamp)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("Timestamp $timestamp must be rejected", rejected)
        }
    }

    @Test
    fun rejects_invalid_jalali_month_and_esfand_day() {
        var monthRejected = false
        var esfandRejected = false
        try { Jalali.toGregorian(1404, 13, 1) } catch (_: IllegalArgumentException) { monthRejected = true }
        try { Jalali.toGregorian(1404, 12, 30) } catch (_: IllegalArgumentException) { esfandRejected = true }
        assertTrue(monthRejected)
        assertTrue(esfandRejected)
    }

    @Test
    fun rejects_years_outside_documented_borkowski_range() {
        var lowerRejected = false
        var upperRejected = false
        try { Jalali.toGregorian(-62, 1, 1) } catch (_: IllegalArgumentException) { lowerRejected = true }
        try { Jalali.toGregorian(3178, 1, 1) } catch (_: IllegalArgumentException) { upperRejected = true }
        assertTrue(lowerRejected)
        assertTrue(upperRejected)
    }
}
