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
    fun rejects_bank_dynamic_password_messages_even_when_they_contain_transaction_words_and_amounts() {
        val messages = listOf(
            """
            پاسارگاد
            خرید
            دیجی کالا جت
            مبلغ:220,000
            رمز: 97913
            17:38:47
            """.trimIndent(),
            """
            انتقال به
            502229*2319
            مبلغ 17,030,000
            رمز 650005
            تاریخ 1405/09/27 12:42:52
            """.trimIndent(),
            """
            بانک ملی ایران
            انتقال به
            502229*2319
            مبلغ 10,000
            رمز 2676278]
            """.trimIndent()
        )
        messages.forEach { assertNull(SmsParser.parse(it)) }
    }

    @Test
    fun merchant_name_does_not_make_a_real_purchase_sms_look_like_a_url() {
        val result = SmsParser.parse(
            "خرید از دیجی‌کالا جت\nمبلغ: 220,000 ریال\nمانده: 1,000,000 ریال"
        )
        assertEquals("out", result?.type)
        assertEquals(22_000L, result?.amount)
    }

    @Test
    fun rejects_masked_card_transfer_notice_with_tiny_amount_code() {
        assertNull(SmsParser.parse("انتقال به\n502229*2319\nمبلغ 17"))
        val realTransfer = SmsParser.parse(
            "انتقال به کارت 502229*2319\nمبلغ: 10,000,000 ریال\nمانده: 90,000,000 ریال"
        )
        assertEquals("out", realTransfer?.type)
        assertEquals(1_000_000L, realTransfer?.amount)
    }

    @Test
    fun rejects_tiny_code_like_amounts_for_both_masked_card_transfer_phrasings() {
        assertNull(SmsParser.parse("انتقال وجه به کارت\\n502229*2319\\nمبلغ 17"))
        assertNull(SmsParser.parse("انتقال‌به کارت\\n502229*2319\\nمبلغ 17"))

        val realTransfer = SmsParser.parse(
            "انتقال وجه به کارت 502229*2319\\nمبلغ: 10,000,000 ریال"
        )
        assertEquals("out", realTransfer?.type)
        assertEquals(1_000_000L, realTransfer?.amount)
    }

    @Test
    fun rejects_one_time_codes_even_when_sms_contains_a_valid_amount_and_direction() {
        assertNull(SmsParser.parse("خرید مبلغ: 220,000 ریال کد یکبار مصرف: 123456"))
        assertNull(SmsParser.parse("انتقال مبلغ 17,030,000 ریال کد پویا: 650005"))
    }

    @Test
    fun rejects_standalone_english_otp_tokens_without_matching_inside_words() {
        assertNull(SmsParser.parse("otp: 123456"))
        assertNull(SmsParser.parse("CVV2: 1234"))
        val embeddedLatin = SmsParser.parse("خرید myotpservice 50000 ریال")
        assertEquals("out", embeddedLatin?.type)
        assertEquals(5_000L, embeddedLatin?.amount)
        val adjacentPersian = SmsParser.parse("خرید کدotp 50000 ریال")
        assertEquals("out", adjacentPersian?.type)
        assertEquals(5_000L, adjacentPersian?.amount)
    }

    @Test
    fun rejects_otp_and_promotional_messages_without_a_balance() {
        assertNull(SmsParser.parse("رمز پویا: ۱۲۳۴۵۶"))
        assertNull(SmsParser.parse("رمز‌پویا: ۱۲۳۴۵۶"))
        assertNull(SmsParser.parse("رمز یکبار مصرف: ۱۲۳۴۵۶"))
        assertNull(SmsParser.parse("کد تایید: ۱۲۳۴۵۶"))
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
    fun parses_leading_and_trailing_signed_amounts_without_using_balance() {
        val leading = SmsParser.parse("+ ۵۰۰۰۰\nمانده: ۲۰۰۰۰۰ ریال")
        assertEquals("in", leading?.type)
        assertEquals(5_000L, leading?.amount)
        assertEquals(20_000L, leading?.balance)

        val trailing = SmsParser.parse("50000-\nمانده: 300000 ریال")
        assertEquals("out", trailing?.type)
        assertEquals(5_000L, trailing?.amount)
        assertEquals(30_000L, trailing?.balance)
    }

    @Test
    fun rejects_overflowing_or_malformed_transaction_amounts() {
        assertNull(SmsParser.parse("برداشت 999999999999999999999999 ریال"))
        assertNull(SmsParser.parse("برداشت 1,,000 ریال"))
        assertNull(SmsParser.parse("-1405/09/27"))
        assertNull(SmsParser.parse("+1405/09/27"))
    }

    @Test
    fun account_hint_and_card_digits_do_not_replace_the_transaction_amount() {
        val result = SmsParser.parse(
            "برداشت از کارت شماره 6037.9912.3456.7890\nحساب: ۱۲۳۴۵۶\nمبلغ: ۸۰۰۰۰ ریال"
        )
        assertEquals("out", result?.type)
        assertEquals(8_000L, result?.amount)
        assertEquals("123456", result?.hint)
    }

    @Test
    fun promotional_message_with_balance_but_without_transaction_direction_is_rejected() {
        assertNull(SmsParser.parse("تخفیف ویژه؛ مانده: ۱۰۰۰۰۰ ریال"))
    }

    @Test
    fun parses_outgoing_transfer_to_a_card() {
        val result = SmsParser.parse(
            "انتقال وجه به کارت 502229*2319\nمبلغ: 10,000 ریال\nمانده: 90,000 ریال"
        )
        assertEquals("out", result?.type)
        assertEquals(1_000L, result?.amount)
        assertEquals(9_000L, result?.balance)
    }

    @Test
    fun still_parses_a_direct_amount_after_a_transaction_keyword() {
        val result = SmsParser.parse("برداشت: 50000 ریال")
        assertEquals("out", result?.type)
        assertEquals(5_000L, result?.amount)
    }
}
