package app.pool.money

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JalaliDateTest {
    @Test
    fun manual_date_time_parser_validates_jalali_dates_and_local_time() {
        val timestamp = Jalali.parseManualDateTime("۱۴۰۵/۰۹/۲۷", "۱۲:۴۲")
        assertNotNull(timestamp)
        assertEquals("1405/09/27 12:42", Jalali.formatIso(timestamp!!))

        assertNull(Jalali.parseManualDateTime("1405/12/30", "12:00"))
        assertNull(Jalali.parseManualDateTime("1405/09/27/1", "12:00"))
        assertNull(Jalali.parseManualDateTime("1405/09/27", "24:00"))
        assertNull(Jalali.parseManualDateTime("1405/09/27", "12:60"))
    }

    @Test
    fun parse_iso_accepts_valid_jalali_month_end_dates() {
        assertNotNull(Jalali.parseIso("1403/12/30"))
        assertNotNull(Jalali.parseIso("1405/01/31"))
        assertNotNull(Jalali.parseIso("1405/07/30"))
        assertNotNull(Jalali.parseIso("۱۴۰۳/۱۲/۳۰"))
        assertNotNull(Jalali.parseIso("١٤٠٣/١٢/٣٠"))
    }

    @Test
    fun parse_iso_rejects_invalid_month_and_day_values() {
        assertNull(Jalali.parseIso("1404/12/30"))
        assertNull(Jalali.parseIso("1405/07/31"))
        assertNull(Jalali.parseIso("1405/13/01"))
        assertNull(Jalali.parseIso("1405/01/32"))
    }
}
