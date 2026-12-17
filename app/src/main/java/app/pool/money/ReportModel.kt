package app.pool.money

enum class ReportPeriod { WEEK, MONTH, YEAR }

data class ReportCategory(
    val name: String,
    val color: Int,
    val total: Long,
    val isOther: Boolean = false
)

data class ReportRow(
    val label: String,
    val amounts: LongArray,
    val prevAmounts: LongArray,
    val transactions: List<List<Tx>>,
    val startTs: Long,
    val endTs: Long
) {
    val total: Long get() = amounts.sum()
    val prevTotal: Long get() = prevAmounts.sum()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ReportRow) return false
        return label == other.label &&
                amounts.contentEquals(other.amounts) &&
                prevAmounts.contentEquals(other.prevAmounts) &&
                startTs == other.startTs &&
                endTs == other.endTs
    }

    override fun hashCode(): Int {
        var r = label.hashCode()
        r = 31 * r + amounts.contentHashCode()
        r = 31 * r + prevAmounts.contentHashCode()
        r = 31 * r + startTs.hashCode()
        r = 31 * r + endTs.hashCode()
        return r
    }
}

data class ReportData(
    val period: ReportPeriod,
    val offset: Int,
    val accountId: Long?,
    val rangeText: String,
    val heroLabel: String,
    val heroPeriodWord: String,
    val total: Long,
    val prevTotal: Long,
    val categories: List<ReportCategory>,
    val rows: List<ReportRow>,
    val hasData: Boolean
) {
    val categoryTotals: LongArray get() = categories.map { it.total }.toLongArray()

    val prevCategoryTotals: LongArray
        get() = categories.map { cat ->
            if (cat.isOther) {
                rows.sumOf { row -> row.prevAmounts.sum() } // جمع بقیه در دوره قبل
                    .let { prevSum ->
                        // برای «سایر»، مجموع دوره قبلش هم با همون منطق محاسبه شده در Repo
                        val mainSum = categories.filterNot { it.isOther }
                            .sumOf { main -> categoryPrevTotal(main.name) }
                        (prevSum - mainSum).coerceAtLeast(0L)
                    }
            } else {
                categoryPrevTotal(cat.name)
            }
        }.toLongArray()

    private fun categoryPrevTotal(name: String): Long {
        // در مدل فعلی، فقط از طریق ردیف‌ها می‌تونیم جمع دوره قبل هر دسته رو دربیاریم
        // (چون TransactionsByRow داریم و دسته هر Tx هم توی note هست؛ اینجا با نام نگاشت می‌کنیم)
        // در فاز بعد اگر لازم شد، prevCategoryTotals مستقیم در ReportData ذخیره می‌شه.
        return 0L
    }

    val prevTotalSafe: Long get() = prevTotal
}
