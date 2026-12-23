package app.pool.money

enum class ReportPeriod { DAY, WEEK, MONTH, YEAR }

enum class ReportFlow(val transactionType: String) { EXPENSE("out"), INCOME("in") }

data class ReportCategory(
    val name: String,
    val color: Int,
    val total: Long,
    val isOther: Boolean = false
)

data class ReportRow(
    val label: String,
    val startTs: Long,
    val endTs: Long,
    val amounts: LongArray,
    val prevAmounts: LongArray,
    val transactions: List<List<Tx>>
) {
    val total: Long get() = amounts.fold(0L, ::saturatingAdd)
    val prevTotal: Long get() = prevAmounts.fold(0L, ::saturatingAdd)
}

data class ReportData(
    val period: ReportPeriod,
    val offset: Int,
    val accountId: Long?,
    val flow: ReportFlow,
    val rangeText: String,
    val heroLabel: String,
    val heroPeriodWord: String,
    val unitWord: String,
    val total: Long,
    val prevTotal: Long,
    val categories: List<ReportCategory>,
    val categoryTotals: LongArray,
    val prevCategoryTotals: LongArray,
    val rows: List<ReportRow>,
    val prevHasData: Boolean,
    val canGoPrev: Boolean,
    val canGoNext: Boolean
) {
    val hasData: Boolean get() = total > 0

    val deltaPct: Int
        get() {
            if (prevTotal <= 0) return 0
            return safePercentDelta(prevTotal - total, prevTotal)
        }

    val deltaSign: Int
        get() = when {
            prevTotal <= 0 -> 0
            total < prevTotal -> 1
            total > prevTotal -> -1
            else -> 0
        }
}


internal fun safePercentDelta(delta: Long, base: Long): Int {
    if (base <= 0L) return 0
    val percent = delta.toDouble() / base.toDouble() * 100.0
    return percent.coerceIn(-Int.MAX_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt()
}
