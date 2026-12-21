package app.pool.money

object SmsParser {

    data class Result(val type: String, val amount: Long, val balance: Long?, val hint: String?)

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                    '\u066C', '\u060C' -> ','
                    '\u0643' -> '\u06A9'
                    '\u064A' -> '\u06CC'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun toL(s: String): Long? {
        if (s.contains(",") && !Regex("^[0-9]{1,3}(,[0-9]{3})+$").matches(s)) return null
        return s.replace(",", "").toLongOrNull()
    }

    private val otp = Regex(
        "(?<![\\p{L}])رمز(?:\\u200c?(?:پویا|عبور)|\\s|[:：]|$)|" +
            "کد\\s*(?:تایید|تأیید|فعال|پویا|یکبار\\s*مصرف|یک‌بار\\s*مصرف)|(?<![\\p{L}\\p{N}])(?:otp|cvv2)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE
    )
    private val urlRe = Regex("(?i)(https?://|www\\.|\\.com|\\.ir|\\.net|\\.org|t\\.me/|bit\\.ly|splus\\.ir|snapp\\.ir)")
    private val promoRe = Regex(
        "(تبلیغ|تخفیف|قرعه|جایزه|جشنواره|حراج|فروش ویژه|کد تخفیف|کد قرعه|لغو\\s*[0-9]{1,6}|لغو کنید|برای لغو|استخدام|کارگزینی|وام فوری|وام بدون ضامن|سرمایه‌گذاری|سود تضمینی|طرح ویژه|کارت هدیه|کسب درآمد|درآمد دلاری|ثبت نام|ثبت‌نام|مسابقه|برنده|هدیه|رایگان|فرصت محدود|تخفیف ویژه)",
        RegexOption.IGNORE_CASE
    )
    private val balanceRe = Regex("(?:مانده|موجودی)[^0-9\\n]{0,15}([0-9][0-9,]*)")
    private val leadSignRe = Regex("(?m)^[ \\t]*([+\\-])[ \\t]*([0-9][0-9,]*)(?![0-9,/])")
    private val trailSignRe = Regex("(?m)([0-9][0-9,]*)[ \\t]*([+\\-])[ \\t]*\$")
    private val keywordRe = Regex(
        "(?:مبلغ|برداشت|واریز|خرید|پرداخت|انتقال|دریافت)(?:(?!کارت|شماره|حساب)[^0-9\\n]){0,20}([0-9][0-9,]*)"
    )
    private val acctRe = Regex("حساب[ \\t]*[:：]?[ \\t]*([0-9][0-9.\\-]*)")
    private val maskedCardTransferRe = Regex("انتقال(?:[\\s\\u200c]+وجه)?[\\s\\u200c]+به[\\s\\S]{0,50}[0-9]{4,8}\\*[0-9]{2,8}")
    private val dottedRe = Regex("(?m)^[ \\t]*([0-9]{2,}(?:\\.[0-9]+){2,})[ \\t]*\$")
    private val outWords = listOf("برداشت", "خرید", "پرداخت", "انتقال از", "انتقال به", "انتقال وجه به", "کارت به کارت")
    private val inWords = listOf("واریز", "دریافت", "سود")

    fun isPromo(raw: String): Boolean {
        val t = norm(raw)
        return urlRe.containsMatchIn(t) || promoRe.containsMatchIn(t)
    }

    fun parse(raw: String): Result? {
        val t = norm(raw)
        if (otp.containsMatchIn(t)) return null
        if (urlRe.containsMatchIn(t)) return null

        val isToman = t.contains("تومان")
        fun conv(v: Long): Long = if (isToman) v else v / 10

        val balance = balanceRe.find(t)?.groupValues?.get(1)?.let { toL(it) }?.let { conv(it) }

        if (promoRe.containsMatchIn(t) && balance == null) return null

        var amount: Long? = null
        var type: String? = null

        val lead = leadSignRe.find(t)
        val trail = if (lead == null) trailSignRe.find(t) else null
        when {
            lead != null -> {
                amount = toL(lead.groupValues[2]) ?: return null
                type = if (lead.groupValues[1] == "+") "in" else "out"
            }
            trail != null -> {
                amount = toL(trail.groupValues[1]) ?: return null
                type = if (trail.groupValues[2] == "+") "in" else "out"
            }
            else -> {
                amount = keywordRe.find(t)?.groupValues?.get(1)?.let { toL(it) }
            }
        }
        if (amount == null || amount <= 0) return null
        // A tiny amount attached to a masked-card transfer notice is an OTP-like code, not a real transfer.
        if (amount < 1_000L && maskedCardTransferRe.containsMatchIn(t)) return null

        if (type == null) {
            val outIdx = outWords.map { t.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: -1
            val inIdx = inWords.map { t.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: -1
            type = when {
                outIdx >= 0 && (inIdx < 0 || outIdx < inIdx) -> "out"
                inIdx >= 0 -> "in"
                else -> return null
            }
        }

        val hint = (acctRe.find(t)?.groupValues?.get(1) ?: dottedRe.find(t)?.groupValues?.get(1))
            ?.filter { it.isDigit() }
            ?.takeIf { it.isNotEmpty() }

        val convertedAmount = conv(amount)
        if (convertedAmount <= 0L) return null

        return Result(type, convertedAmount, balance, hint)
    }
}
