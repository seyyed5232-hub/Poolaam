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
    fun installment_schedule_validation_rejects_invalid_counts_and_dates() {
        val valid = ExtraDb.Inst(
            id = 1L,
            provider = "provider",
            title = "title",
            totalAmount = 100L,
            paidCount = 0,
            totalCount = 2,
            instAmount = 50L,
            firstDueTs = Jalali.toMillis(1405, 1, 1),
            intervalDays = 30,
            active = true
        )
        assertEquals(true, isInstallmentScheduleValid(valid))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(totalCount = 37)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(totalAmount = 0L)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(totalAmount = 99L)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(totalAmount = 101L)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(instAmount = Long.MAX_VALUE)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(paidCount = -1)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(firstDueTs = 0L)))
        assertEquals(false, isInstallmentScheduleValid(valid.copy(intervalDays = 0)))
    }

    @Test
    fun person_settlement_handles_partial_full_and_long_boundary_amounts() {
        assertEquals(70L, settledPersonAmount(100L, 30L))
        assertEquals(0L, settledPersonAmount(100L, 150L))
        assertEquals(-70L, settledPersonAmount(-100L, 30L))
        assertEquals(0L, settledPersonAmount(-100L, 150L))
        assertEquals(-1L, settledPersonAmount(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(0L, settledPersonAmount(Long.MAX_VALUE, Long.MAX_VALUE))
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
