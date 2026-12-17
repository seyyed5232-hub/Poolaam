package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavMessagesTest {

    @Test
    fun compactToman_formatsMillionsAndThousands() {
        assertEquals("۱۲٫۷ میلیون", compactToman(12_700_000L))
        assertEquals("۹۵ هزار", compactToman(95_000L))
        assertEquals("۵۰۰", compactToman(500L))
        assertEquals("-۶۱٫۱ هزار", compactToman(-61_100L))
    }

    @Test
    fun faDigits_convertsToPersian() {
        assertEquals("۰۱۲۳۴۵۶۷۸۹", faDigits("0123456789"))
    }

    @Test
    fun shortName_limitsToSixCharsPlusEllipsis() {
        assertEquals("اسنپ‌پی", shortName("اسنپ‌پی"))
        assertEquals("سوپرم…", shortName("سوپرمارکت"))
    }

    @Test
    fun finalizeMessage_fallsBackToShortWhenRawTextExceeds24() {
        val worstName = shortName("سوپرمارکت") // 6 + …
        val worstAmt = compactToman(12_700_000L) // ۱۲٫۷ میلیون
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
}
