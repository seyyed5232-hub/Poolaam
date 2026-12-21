package app.pool.money

import java.util.Calendar

object Jalali {
    data class JDate(val jy: Int, val jm: Int, val jd: Int)

    private val gDays = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    private val monthNames = arrayOf(
        "", "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )
    private val weekDays = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")

    private fun div(a: Int, b: Int): Int = Math.floorDiv(a, b)

    fun toJalali(gy: Int, gm: Int, gd: Int): JDate {
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + div(gy2 + 3, 4) - div(gy2 + 99, 100) +
            div(gy2 + 399, 400) + gd + gDays[gm - 1]
        var jy = -1595 + (33 * div(days, 12053))
        days %= 12053
        jy += 4 * div(days, 1461)
        days %= 1461
        if (days > 365) {
            jy += div(days - 1, 365)
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + div(days, 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + div(days - 186, 30)
            jd = 1 + ((days - 186) % 30)
        }
        return JDate(jy, jm, jd)
    }

    fun toGregorian(jy: Int, jm: Int, jd: Int): Triple<Int, Int, Int> {
        val jy2 = jy + 1595
        var days = -355668 + (365 * jy2) + (div(jy2, 33) * 8) + div((jy2 % 33) + 3, 4) +
            jd + (if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186)
        var gy = 400 * div(days, 146097)
        days %= 146097
        if (days > 36524) {
            gy += 100 * div(--days, 36524)
            days %= 36524
            if (days >= 365) days++
        }
        gy += 4 * div(days, 1461)
        days %= 1461
        if (days > 365) {
            gy += div(days - 1, 365)
            days = (days - 1) % 365
        }
        var gd = days + 1
        val leap = (gy % 4 == 0 && gy % 100 != 0) || (gy % 400 == 0)
        val sal = intArrayOf(0, 31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        var gm = 1
        while (gm <= 12 && gd > sal[gm]) {
            gd -= sal[gm]
            gm++
        }
        return Triple(gy, gm, gd)
    }

    fun fromMillis(ts: Long): JDate {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ts
        return toJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    fun toMillis(jy: Int, jm: Int, jd: Int, hour: Int = 0, min: Int = 0): Long {
        val (gy, gm, gd) = toGregorian(jy, jm, jd)
        val cal = Calendar.getInstance()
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
        if (jm <= 6) return 31
        if (jm <= 11) return 30
        val g = toGregorian(jy, 12, 30)
        val back = toJalali(g.first, g.second, g.third)
        return if (back.jd == 30) 30 else 29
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
        if (jm !in 1..12 || jd !in 1..daysInMonth(jy, jm)) return null
        return toMillis(jy, jm, jd)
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
