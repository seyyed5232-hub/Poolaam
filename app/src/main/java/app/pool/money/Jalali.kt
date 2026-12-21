package app.pool.money

import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar

object Jalali {
    data class JDate(val jy: Int, val jm: Int, val jd: Int)

    private val monthNames = arrayOf(
        "", "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )
    private val weekDays = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
    private val breakYears = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )

    // Borkowski's integer arithmetic uses truncation toward zero.
    private fun div(a: Int, b: Int): Int = a / b
    private fun mod(a: Int, b: Int): Int = a % b

    private data class JalCalResult(val leap: Int, val gy: Int, val march: Int)

    /**
     * Borkowski's break-year algorithm. The 33-year cadence is interrupted
     * at known astronomical break years; a fixed 33-year cycle alone drifts.
     * Supported Jalali years: -61 through 3177.
     */
    private fun jalCal(jy: Int): JalCalResult {
        require(jy in breakYears.first() until breakYears.last()) {
            "Jalali year out of supported range: $jy"
        }
        val gy = jy + 621
        var leapJ = -14
        var jp = breakYears[0]
        var jm = 0
        var jump = 0
        for (i in 1 until breakYears.size) {
            jm = breakYears[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ += div(jump, 33) * 8 + div(mod(jump, 33), 4)
            jp = jm
        }
        val n = jy - jp
        leapJ += div(n, 33) * 8 + div(mod(n, 33) + 3, 4)
        if (mod(jump, 33) == 4 && jump - n == 4) leapJ++

        val leapG = div(gy, 4) - div((div(gy, 100) + 1) * 3, 4) - 150
        val march = 20 + leapJ - leapG

        var adjusted = n
        if (jump - n < 6) adjusted = n - jump + div(jump + 4, 33) * 33
        var leap = mod(mod(adjusted + 1, 33) - 1, 4)
        if (leap == -1) leap = 4
        return JalCalResult(leap, gy, march)
    }

    private fun gregorianToDayNumber(gy: Int, gm: Int, gd: Int): Int {
        var days = div((gy + div(gm - 8, 6) + 100100) * 1461, 4) +
            div(153 * mod(gm + 9, 12) + 2, 5) + gd - 34840408
        days = days - div(div(gy + 100100 + div(gm - 8, 6), 100) * 3, 4) + 752
        return days
    }

    private fun dayNumberToGregorian(dayNumber: Int): Triple<Int, Int, Int> {
        var j = 4 * dayNumber + 139361631
        j += div(div(4 * dayNumber + 183187720, 146097) * 3, 4) * 4 - 3908
        val i = div(mod(j, 1461), 4) * 5 + 308
        val gd = div(mod(i, 153), 5) + 1
        val gm = mod(div(i, 153), 12) + 1
        val gy = div(j, 1461) - 100100 + div(8 - gm, 6)
        return Triple(gy, gm, gd)
    }

    private fun jalaliDayNumber(jy: Int, jm: Int, jd: Int): Int {
        require(jm in 1..12) { "Invalid Jalali month: $jm" }
        require(jd in 1..daysInMonth(jy, jm)) { "Invalid Jalali day: $jy/$jm/$jd" }
        val cal = jalCal(jy)
        val monthOffset = (jm - 1) * 31 - div(jm, 7) * (jm - 7)
        return gregorianToDayNumber(cal.gy, 3, cal.march) + monthOffset + jd - 1
    }

    private val firstSupportedDayNumber by lazy { jalaliDayNumber(breakYears.first(), 1, 1) }
    private val lastSupportedDayNumber by lazy {
        jalaliDayNumber(breakYears.last() - 1, 12, daysInMonth(breakYears.last() - 1, 12))
    }

    fun toJalali(gy: Int, gm: Int, gd: Int): JDate {
        val dayNumber = gregorianToDayNumber(gy, gm, gd)
        require(dayNumber in firstSupportedDayNumber..lastSupportedDayNumber) {
            "Gregorian date is outside the supported Jalali range"
        }
        val gregorianYear = dayNumberToGregorian(dayNumber).first
        var jy = minOf(gregorianYear - 621, breakYears.last() - 1)
        val cal = jalCal(jy)
        val firstDay = gregorianToDayNumber(cal.gy, 3, cal.march)
        var k = dayNumber - firstDay
        if (k >= 0) {
            if (k <= 185) return JDate(jy, 1 + div(k, 31), 1 + mod(k, 31))
            k -= 186
        } else {
            jy--
            k += 179
            if (cal.leap == 1) k++
        }
        return JDate(jy, 7 + div(k, 30), 1 + mod(k, 30))
    }

    fun toGregorian(jy: Int, jm: Int, jd: Int): Triple<Int, Int, Int> =
        dayNumberToGregorian(jalaliDayNumber(jy, jm, jd))

    private fun prolepticGregorianCalendar(): GregorianCalendar {
        return GregorianCalendar().apply {
            // Match Borkowski's proleptic-Gregorian day-number arithmetic even before 1582.
            gregorianChange = Date(Long.MIN_VALUE)
        }
    }

    fun fromMillis(ts: Long): JDate {
        val cal = prolepticGregorianCalendar()
        cal.timeInMillis = ts
        val era = cal.get(Calendar.ERA)
        val gregorianYear = cal.get(Calendar.YEAR)
        // Reject extreme timestamps before Gregorian-to-day-number arithmetic.
        // The supported Jalali range (-61..3177) maps to Gregorian years 560..3799.
        require(era == java.util.GregorianCalendar.AD && gregorianYear in 560..3799) {
            "Timestamp is outside the supported Jalali range"
        }
        return toJalali(gregorianYear, cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    fun toMillis(jy: Int, jm: Int, jd: Int, hour: Int = 0, min: Int = 0): Long {
        val (gy, gm, gd) = toGregorian(jy, jm, jd)
        val cal = prolepticGregorianCalendar()
        cal.set(gy, gm - 1, gd, hour, min, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun today(): JDate = fromMillis(System.currentTimeMillis())
    fun todayStart(): Long {
        // Read the local date once so a midnight boundary cannot mix two dates.
        val date = today()
        return toMillis(date.jy, date.jm, date.jd)
    }
    fun monthName(jm: Int): String = monthNames.getOrElse(jm) { "" }

    fun weekdayShort(ts: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        return weekDays[cal.get(Calendar.DAY_OF_WEEK) - 1]
    }

    fun daysInMonth(jy: Int, jm: Int): Int {
        if (jm !in 1..12) return 0
        val leap = jalCal(jy).leap
        if (jm <= 6) return 31
        if (jm <= 11) return 30
        return if (leap == 0) 30 else 29
    }

    fun formatShort(ts: Long): String {
        val d = fromMillis(ts)
        return "${d.jd} ${monthName(d.jm)} ${d.jy}"
    }

    fun formatTime(ts: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        return String.format(
            java.util.Locale.US, "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)
        )
    }

    fun formatDateTime(ts: Long): String = "${formatShort(ts)} · ${formatTime(ts)}"

    fun formatIso(ts: Long): String {
        val d = fromMillis(ts)
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        return String.format(
            java.util.Locale.US, "%04d/%02d/%02d %02d:%02d",
            d.jy, d.jm, d.jd,
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)
        )
    }

    internal fun parseManualDateTime(dateText: String, timeText: String): Long? {
        fun normalizeDigits(value: String): String = value.map { ch ->
            when (ch) {
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                else -> ch
            }
        }.joinToString("")

        val dateParts = normalizeDigits(dateText.trim()).split("/")
        if (dateParts.size != 3) return null
        val jy = dateParts[0].toIntOrNull() ?: return null
        val jm = dateParts[1].toIntOrNull() ?: return null
        val jd = dateParts[2].toIntOrNull() ?: return null
        if (jy !in breakYears.first() until breakYears.last()) return null
        if (jm !in 1..12 || jd !in 1..daysInMonth(jy, jm)) return null

        val time = Regex("^([0-9]{1,2}):([0-9]{2})$").matchEntire(normalizeDigits(timeText.trim()))
            ?: return null
        val hour = time.groupValues[1].toIntOrNull() ?: return null
        val minute = time.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        return try {
            toMillis(jy, jm, jd, hour, minute).takeIf { it > 0L }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun parseIso(s: String): Long? {
        val normalized = s.trim().map { ch ->
            when (ch) {
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                else -> ch
            }
        }.joinToString("")
        val p = normalized.split(" ")[0].split("/")
        if (p.size != 3) return null
        val jy = p[0].toIntOrNull() ?: return null
        val jm = p[1].toIntOrNull() ?: return null
        val jd = p[2].toIntOrNull() ?: return null
        if (jy !in breakYears.first() until breakYears.last()) return null
        if (jm !in 1..12 || jd !in 1..daysInMonth(jy, jm)) return null
        return try { toMillis(jy, jm, jd) } catch (_: IllegalArgumentException) { null }
    }

fun weekdayFa(ts: Long): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = ts
    return when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.SATURDAY -> "شنبه"
        Calendar.SUNDAY -> "یکشنبه"
        Calendar.MONDAY -> "دوشنبه"
        Calendar.TUESDAY -> "سه‌شنبه"
        Calendar.WEDNESDAY -> "چهارشنبه"
        Calendar.THURSDAY -> "پنجشنبه"
        else -> "جمعه"
    }
}
}
