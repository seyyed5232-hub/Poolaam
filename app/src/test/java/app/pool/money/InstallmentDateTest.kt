package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class InstallmentDateTest {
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
            assertEquals("2026-03-31 09:00", format.format(Date(next)))
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }
}
