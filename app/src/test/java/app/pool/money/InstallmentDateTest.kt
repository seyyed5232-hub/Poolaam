package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class InstallmentDateTest {
    @Test
    fun invalid_due_timestamps_are_not_displayed_as_today() {
        assertEquals(null, installmentDueDate(0L))
        assertEquals(null, installmentDueDate(-1L))
        val due = Jalali.toMillis(1405, 1, 1)
        assertEquals(Jalali.JDate(1405, 1, 1), installmentDueDate(due))
    }

    @Test
    fun signed_calendar_day_offsets_remain_available_for_demo_dates() {
        val start = Jalali.toMillis(1405, 1, 1, 12, 0)
        val previous = advanceInstallmentDue(start, -1)
        assertEquals(1, daysBetweenLocal(previous, start))
        assertEquals("12:00", Jalali.formatTime(previous))
    }

    @Test
    fun advancing_due_date_preserves_local_time_across_dst() {
        val originalZone = TimeZone.getDefault()
        val zone = TimeZone.getTimeZone("America/New_York")
        try {
            TimeZone.setDefault(zone)
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
                timeZone = zone
            }
            val start = format.parse("2026-03-01 09:00")!!.time
            val next = advanceInstallmentDue(start, 30)
            assertEquals("2026-03-30 09:00", format.format(Date(next)))
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }
}
