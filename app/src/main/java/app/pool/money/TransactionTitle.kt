package app.pool.money

/**
 * A conservative display title. It describes only an operation explicitly
 * present in the SMS; it never infers the real-world purpose of a payment.
 * A non-empty legacy note title is retained for existing transactions.
 */
internal fun transactionDefaultTitle(
    tx: Tx,
    isValidTransfer: Boolean = false
): String {
    val legacyTitle = tx.note.substringBefore("·").trim()
    if (legacyTitle.isNotEmpty()) return legacyTitle
    if (isValidTransfer) return "انتقال بین حساب‌ها"
    if (tx.raw == "manual") return if (tx.type == "in") "درآمد دستی" else "هزینه دستی"

    val raw = tx.raw.lowercase()
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace('\u200c', ' ')
    val explicitMerchant = Regex("(?:خرید|پرداخت)\\s+از\\s*([^\\r\\n]+)", RegexOption.IGNORE_CASE)
        .find(raw)?.groupValues?.get(1)?.trim()
        ?.takeIf { it.length in 2..40 && !Regex("^(مبلغ|مانده|کارت|شماره|تاریخ|زمان|رمز)\\b").containsMatchIn(it) }
    if (!explicitMerchant.isNullOrBlank()) return explicitMerchant

    val title = when {
        Regex("کارت\\s*به\\s*کارت|انتقال(?:\\s+وجه)?\\s+به\\s+کارت|card\\s*to\\s*card", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "کارت‌به‌کارت"
        Regex("برداشت\\s+وجه\\s+نقد|خودپرداز|atm|cash\\s+withdrawal", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "برداشت وجه نقد"
        Regex("قبض|bill\\s+payment", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "پرداخت قبض"
        Regex("شارژ\\s+(?:سیم.?کارت|تلفن)|top.?up", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "خرید شارژ"
        Regex("خرید|purchase|pos", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "خرید"
        Regex("انتقال|transfer", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            if (tx.type == "in") "دریافت وجه" else "انتقال وجه"
        Regex("واریز|دریافت|deposit|credit", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "واریز به حساب"
        Regex("برداشت|debit|withdraw", RegexOption.IGNORE_CASE).containsMatchIn(raw) ->
            "برداشت از حساب"
        tx.type == "in" -> "واریز به حساب"
        else -> "برداشت از حساب"
    }
    return title
}

internal fun smsTitleSignature(raw: String): String {
    if (raw.isBlank() || raw == "manual") return ""
    return raw.lowercase()
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace(Regex("[0-9۰-۹٠-٩]+"), "#")
        .replace(Regex("\\s+"), " ")
        .trim()
}
