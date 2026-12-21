package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsParserTest {
    @Test
    fun card_number_is_not_mistaken_for_transaction_amount() {
        val result = SmsParser.parse(
            "برداشت از کارت شماره 6037991234567890\nمبلغ: 50000 ریال\nمانده: 100000 ریال"
        )
        assertEquals("out", result?.type)
        assertEquals(5_000L, result?.amount)
        assertEquals(10_000L, result?.balance)
    }

    @Test
    fun does_not_invent_an_amount_from_a_card_number() {
        assertNull(SmsParser.parse("برداشت از کارت شماره 6037991234567890"))
    }

    @Test
    fun parses_persian_and_arabic_digits_and_toman_amounts() {
        val persian = SmsParser.parse("برداشت ۵۰۰۰۰ تومان")
        assertEquals("out", persian?.type)
        assertEquals(50_000L, persian?.amount)

        val arabic = SmsParser.parse("واریز ٥٠٠٠٠ ریال")
        assertEquals("in", arabic?.type)
        assertEquals(5_000L, arabic?.amount)
    }

    @Test
    fun rejects_otp_and_promotional_messages_without_a_balance() {
        assertNull(SmsParser.parse("رمز پویا: ۱۲۳۴۵۶"))
        assertNull(SmsParser.parse("جشنواره تخفیف ویژه، برای خرید کلیک کنید"))
    }

    @Test
    fun rejects_rial_amounts_that_round_down_to_zero_toman() {
        assertNull(SmsParser.parse("برداشت 1 ریال"))
        assertNull(SmsParser.parse("برداشت 9 ریال"))

        val minimumConvertible = SmsParser.parse("برداشت 10 ریال")
        assertEquals("out", minimumConvertible?.type)
        assertEquals(1L, minimumConvertible?.amount)
    }

    @Test
    fun still_parses_a_direct_amount_after_a_transaction_keyword() {
        val result = SmsParser.parse("برداشت: 50000 ریال")
        assertEquals("out", result?.type)
        assertEquals(5_000L, result?.amount)
    }
}
