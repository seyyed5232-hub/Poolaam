package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavMessagesTest {


    @Test
    fun safe_percent_delta_clamps_large_negative_changes_without_int_overflow() {
        assertEquals(Int.MIN_VALUE + 1, safePercentDelta(Long.MIN_VALUE + 1L, 1L))
        assertEquals(Int.MAX_VALUE, safePercentDelta(Long.MAX_VALUE, 1L))
        assertEquals(0, safePercentDelta(100L, 0L))
    }


    @Test
    fun safe_percent_delta_handles_budget_ratios_without_multiplication_overflow() {
        assertEquals(100, safePercentDelta(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, safePercentDelta(Long.MAX_VALUE, 1L))
        assertEquals(50, safePercentDelta(1L, 2L))
    }

    @Test
    fun compactToman_formatsMillionsAndThousands() {
        assertEquals("۱۲٫۷ میلیون", compactToman(12_700_000L))
        assertEquals("۹۵ هزار", compactToman(95_000L))
        assertEquals("۵۰۰", compactToman(500L))
        assertEquals("-۶۱٫۱ هزار", compactToman(-61_100L))
        assertEquals("-۹۲۲۳۳۷۲۰۳۶۸۵۴٫۸ میلیون", compactToman(Long.MIN_VALUE))
    }

    @Test
    fun faDigits_convertsToPersian() {
        assertEquals("۰۱۲۳۴۵۶۷۸۹", faDigits("0123456789"))
    }

    @Test
    fun shortName_limitsToSixCharsPlusEllipsis() {
        assertEquals("اسنپ", shortName("اسنپ"))
        assertEquals("اسنپ‌پ…", shortName("اسنپ‌پی"))
        assertEquals("سوپرما…", shortName("سوپرمارکت"))
    }

    @Test
    fun finalizeMessage_fallsBackToShortWhenRawTextExceeds24() {
        val worstAmt = compactToman(12_700_000L)
        val longText = "بزرگ‌ترین خرج: $worstAmt"
        val shortText = "بزرگ‌ترین خرج"
        assertTrue(longText.length > NavTokens.msgMaxChars)
        val result = finalizeMessage(longText, shortText)
        assertEquals(shortText, result)
        assertTrue(result.length <= NavTokens.shortMaxChars)
    }

    @Test
    fun finalizeMessage_keepsTextWithin24() {
        val text = "خرج هفته ۱۲٫۷ میلیون"
        val short = "خرج هفته"
        assertTrue(text.length <= NavTokens.msgMaxChars)
        assertEquals(text, finalizeMessage(text, short))
    }

    @Test
    fun worstCaseTemplates_neverExceedLimits() {
        val name6 = shortName("سوپرمارکت")
        val amt7 = compactToman(12_700_000L)
        val cases = listOf(
            Pair("آخرین: $name6 $amt7", "آخرین تراکنش"),
            Pair("بیشترین خرج: $name6", "بیشترین: $name6"),
            Pair("خرج ماه $amt7", "خرج ماه"),
            Pair("قسط $name6 امروز سررسیده", "قسط امروز"),
            Pair("$name6 $amt7 ۳ روز دیگر", "قسط ۳ روز دیگر"),
            Pair("بزرگ‌ترین خرج: $amt7", "بزرگ‌ترین خرج"),
            Pair("مانده کل $amt7", "مانده کل")
        )
        for ((raw, shortRaw) in cases) {
            val msg = finalizeMessage(raw, shortRaw)
            assertTrue("پیام بلندتر از حد: '$msg' (${msg.length})", msg.length <= NavTokens.msgMaxChars)
        }
    }

    @Test
    fun shortVersionAlwaysWithin16() {
        val shorts = listOf(
            "N پیامک جدید",
            "قسط امروز",
            "سقف رد شد",
            "خرج هفته",
            "خرج ماه",
            "بزرگ‌ترین خرج",
            "آخرین تراکنش",
            "مقایسه هفته",
            "مقایسه ماه",
            "مانده کل",
            "قسطی نیست",
            "مجوز فعال",
            "بانک اضافه کن",
            "گزارشی نیست"
        )
        for (s in shorts) {
            val res = capShort(s)
            assertTrue("کوتاه بلندتر از حد: '$res' (${res.length})", res.length <= NavTokens.shortMaxChars)
        }
    }
    @Test
    fun remaining_installment_amount_uses_unpaid_count() {
        assertEquals(3_600_000L, remainingInstallmentAmount(6, 2, 900_000L))
        assertEquals(0L, remainingInstallmentAmount(6, 6, 900_000L))
        assertEquals(0L, remainingInstallmentAmount(3, 5, 900_000L))
        assertEquals(Long.MAX_VALUE, remainingInstallmentAmount(Int.MAX_VALUE, 0, Long.MAX_VALUE))
        assertEquals(0L, remainingInstallmentAmount(Int.MIN_VALUE, Int.MAX_VALUE, 900_000L))
    }

    @Test
    fun overdue_installment_count_counts_missed_due_dates_not_contracts() {
        val firstDue = Jalali.toMillis(1405, 1, 1)
        val today = advanceInstallmentDue(firstDue, 65)
        assertEquals(3, overdueInstallmentCount(firstDue, 30, 6, today))
    }

    @Test
    fun jalali_month_lengths_cover_31_30_and_leap_esfand_days() {
        for (month in 1..6) assertEquals(31, Jalali.daysInMonth(1405, month))
        for (month in 7..11) assertEquals(30, Jalali.daysInMonth(1405, month))
        assertEquals(29, Jalali.daysInMonth(1405, 12))
        assertEquals(30, Jalali.daysInMonth(1403, 12))
    }

    @Test
    fun monthly_schedule_advances_from_leap_esfand_to_farvardin_end() {
        val leapEsfandEnd = Jalali.toMillis(1403, 12, 30, 8, 45)
        val next = advanceInstallmentDue(leapEsfandEnd, 30)
        assertEquals(Jalali.JDate(1404, 1, 31), Jalali.fromMillis(next))
        assertEquals("08:45", Jalali.formatTime(next))
    }

    @Test
    fun monthly_installment_due_date_tracks_jalali_month_end() {
        val lastDayOfSixthMonth = Jalali.toMillis(1405, 6, 31, 14, 25)
        val next = advanceInstallmentDue(lastDayOfSixthMonth, 30)
        val nextDate = Jalali.fromMillis(next)
        assertEquals(Jalali.JDate(1405, 7, 30), nextDate)
        assertEquals("14:25", Jalali.formatTime(next))

        val following = Jalali.fromMillis(advanceInstallmentDue(next, 30, 32))
        assertEquals(Jalali.JDate(1405, 8, 30), following)
    }

    @Test
    fun monthly_installment_due_date_keeps_day_30_when_it_is_not_an_end_month_anchor() {
        val due = Jalali.toMillis(1405, 6, 30, 9, 10)
        val next = advanceInstallmentDue(due, 30)
        assertEquals(Jalali.JDate(1405, 7, 30), Jalali.fromMillis(next))
        val following = advanceInstallmentDue(next, 30, 30)
        assertEquals(Jalali.JDate(1405, 8, 30), Jalali.fromMillis(following))
    }

    @Test
    fun monthly_installment_does_not_overflow_when_gregorian_day_changes_across_months() {
        // 1405/01/11 maps to Gregorian March 31; 1405/02/11 maps to May 1.
        val due = Jalali.toMillis(1405, 1, 11, 10, 20)
        val next = advanceInstallmentDue(due, 30)
        assertEquals(Jalali.JDate(1405, 2, 11), Jalali.fromMillis(next))
        assertEquals("10:20", Jalali.formatTime(next))
    }

    @Test
    fun monthly_installment_due_date_preserves_non_month_end_day() {
        val due = Jalali.toMillis(1405, 6, 29, 9, 10)
        val next = advanceInstallmentDue(due, 30)
        assertEquals(Jalali.JDate(1405, 7, 29), Jalali.fromMillis(next))
        assertEquals("09:10", Jalali.formatTime(next))
    }

    @Test
    fun monthly_due_dates_match_jalali_month_lengths_across_multiple_years() {
        for (year in 1400..1410) {
            for (month in 1..12) {
                val sourceLength = Jalali.daysInMonth(year, month)
                val nextYear = if (month == 12) year + 1 else year
                val nextMonth = if (month == 12) 1 else month + 1
                val targetLength = Jalali.daysInMonth(nextYear, nextMonth)
                for (day in 1..sourceLength) {
                    val due = Jalali.toMillis(year, month, day, 10, 20)
                    val next = Jalali.fromMillis(advanceInstallmentDue(due, 30))
                    val expectedDay = if (day == sourceLength) targetLength else minOf(day, targetLength)
                    assertEquals("year=$year month=$month day=$day", Jalali.JDate(nextYear, nextMonth, expectedDay), next)
                    assertEquals("year=$year month=$month day=$day", "10:20", Jalali.formatTime(advanceInstallmentDue(due, 30)))
                }
            }
        }
    }

    @Test
    fun overdue_installment_count_never_exceeds_unpaid_installments() {
        val firstDue = Jalali.toMillis(1405, 1, 1)
        val today = advanceInstallmentDue(firstDue, 365)
        assertEquals(2, overdueInstallmentCount(firstDue, 30, 2, today))
        assertEquals(0, overdueInstallmentCount(firstDue, 30, 0, today))
    }
    @Test
    fun monthly_total_counts_every_due_date_in_the_month_including_recurring_contracts() {
        val monthStart = Jalali.toMillis(1405, 2, 1)
        val monthEnd = Jalali.toMillis(1405, 3, 1)
        val previousMonthDue = Jalali.toMillis(1405, 1, 15, 9, 0)
        val currentMonthFirstDue = Jalali.toMillis(1405, 2, 15, 9, 0)

        // A contract starting in Farvardin still has an Ordibehesht due date.
        // A weekly contract can have several due dates within the same month.
        assertEquals(1, installmentDueCountInRange(previousMonthDue, 30, 4, monthStart, monthEnd))
        assertEquals(3, installmentDueCountInRange(currentMonthFirstDue, 7, 4, monthStart, monthEnd))
    }

    @Test
    fun installment_month_total_respects_remaining_count_and_excludes_out_of_range_dates() {
        val monthStart = Jalali.toMillis(1405, 2, 1)
        val monthEnd = Jalali.toMillis(1405, 3, 1)
        val firstDue = Jalali.toMillis(1405, 2, 10, 8, 0)

        assertEquals(1, installmentDueCountInRange(firstDue, 30, 1, monthStart, monthEnd))
        assertEquals(0, installmentDueCountInRange(firstDue, 30, 0, monthStart, monthEnd))
        assertEquals(0, installmentDueCountInRange(firstDue, 30, 4, monthEnd, monthEnd + 1L))
    }


    @Test
    fun overdue_installments_ignore_invalid_due_timestamps_and_completed_counts() {
        val today = Jalali.todayStart()
        assertEquals(0, overdueInstallmentCount(0L, 30, 12, today))
        assertEquals(0, overdueInstallmentCount(-1L, 30, 12, today))
        assertEquals(0, overdueInstallmentCount(Jalali.toMillis(1400, 1, 1), 30, 0, today))
        assertEquals(0, overdueInstallmentCount(Jalali.toMillis(1400, 1, 1), 30, 37, today))
        assertEquals(
            0,
            installmentDueCountInRange(
                Jalali.toMillis(1400, 1, 1), 30, 37,
                today, today + 31L * 24L * 60L * 60L * 1000L
            )
        )
    }
}
