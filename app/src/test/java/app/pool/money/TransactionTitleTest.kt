package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionTitleTest {
    private fun tx(type: String, raw: String, note: String = "") = Tx(
        id = 1L, accountId = 1L, ts = 1L, type = type, amount = 100L,
        balance = null, fee = 0L, groupId = null, status = "pending",
        raw = raw, note = note
    )

    @Test
    fun numeric_only_sms_uses_generic_direction_title_without_guessing_merchant() {
        assertEquals("برداشت از حساب", transactionDefaultTitle(tx("out", "123456789 500000 1234")))
        assertEquals("واریز به حساب", transactionDefaultTitle(tx("in", "123456789 500000 1234")))
    }

    @Test
    fun explicit_operation_words_produce_only_supported_operation_titles() {
        assertEquals("کارت‌به‌کارت", transactionDefaultTitle(tx("out", "انتقال وجه به کارت 1234")))
        assertEquals("برداشت وجه نقد", transactionDefaultTitle(tx("out", "ATM cash withdrawal 500000")))
        assertEquals("پرداخت قبض", transactionDefaultTitle(tx("out", "پرداخت قبض برق")))
        assertEquals("خرید شارژ", transactionDefaultTitle(tx("out", "خرید شارژ سیم کارت")))
        assertEquals("خرید", transactionDefaultTitle(tx("out", "خرید 500000")))
    }

    @Test
    fun merchant_is_used_only_when_sms_explicitly_names_it() {
        assertEquals("دیجی‌کالا جت", transactionDefaultTitle(tx("out", "خرید از دیجی‌کالا جت\nمبلغ: 220000")))
        assertEquals("خرید", transactionDefaultTitle(tx("out", "خرید مبلغ: 220000")))
    }

    @Test
    fun valid_internal_transfer_and_legacy_note_title_are_preserved() {
        assertEquals("انتقال بین حساب‌ها", transactionDefaultTitle(tx("out", "", ""), true))
        assertEquals("عنوان قبلی", transactionDefaultTitle(tx("out", "raw", "عنوان قبلی · خوراکی")))
    }

    @Test
    fun sms_title_signature_normalizes_variable_digits_but_preserves_message_shape() {
        assertEquals(
            smsTitleSignature("ویپاد 123456 مبلغ 500000"),
            smsTitleSignature("ویپاد 987654 مبلغ 250000")
        )
        assertEquals(
            false,
            smsTitleSignature("ویپاد 123456 مبلغ 500000") == smsTitleSignature("ویپاد مبلغ 500000")
        )
        assertEquals("", smsTitleSignature("manual"))
    }

    @Test
    fun manual_transactions_do_not_use_bank_sms_fallbacks() {
        assertEquals("هزینه دستی", transactionDefaultTitle(tx("out", "manual")))
        assertEquals("درآمد دستی", transactionDefaultTitle(tx("in", "manual")))
    }
}
