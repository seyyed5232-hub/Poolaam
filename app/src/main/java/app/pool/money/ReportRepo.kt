package app.pool.money

import android.content.Context

object ReportRepo {

    fun loadReport(
        ctx: Context,
        period: ReportPeriod,
        offset: Int,
        accountId: Long?
    ): ReportData {
        val all = Repo.txs(ctx, 1000)
        return ReportCalc.buildReport(
            period = period,
            offset = offset,
            accountId = accountId,
            allTxs = all,
            now = System.currentTimeMillis()
        )
    }
}
 
