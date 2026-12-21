package app.pool.money

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JalaliDateTest {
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
