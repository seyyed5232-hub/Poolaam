package app.pool.money

import android.content.Context

object ReportRepo {

    fun loadReport(
        ctx: Context,
        period: ReportPeriod,
        offset: Int,
        accountId: Long?,
        flow: ReportFlow = ReportFlow.EXPENSE
    ): ReportData {
        val now = System.currentTimeMillis()
        val safeOffset = offset.coerceIn(0, ReportCalc.maxOffset(period))
        val current = ReportCalc.periodRange(period, safeOffset, now)
        val previous = if (safeOffset < ReportCalc.maxOffset(period)) {
            ReportCalc.periodRange(period, safeOffset + 1, now)
        } else current
        val from = minOf(current.first, previous.first)
        val to = maxOf(current.second, previous.second)
        val all = Repo.txsBetween(ctx, from, to)
        TransactionCategoryRepo.ensure(ctx)
        val splitParts = TransactionCategoryRepo.splitParts(ctx, all.map { it.id })
        val validTransferGroups = Repo.validTransferGroupIdsForTransactions(ctx, all)
        return ReportCalc.buildReport(
            period = period,
            offset = safeOffset,
            accountId = accountId,
            allTxs = all,
            now = now,
            validTransferGroups = validTransferGroups,
            splitParts = splitParts,
            flow = flow
        )
    }
}
