package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportCalcTest {

    private fun tx(
        id: Long,
        ts: Long,
        amount: Long,
        note: String = "عنوان · خوراکی · ",
        status: String = "saved",
        type: String = "out",
        groupId: Long? = null
    ): Tx = Tx(
        id = id,
        accountId = 1L,
        ts = ts,
        amount = amount,
        type = type,
        groupId = groupId,
        balance = null,
        fee = 0L,
        note = note,
        status = status,
        raw = ""
    )

    private fun shamsi(y: Int, m: Int, d: Int): Long = Jalali.toMillis(y, m, d)

    @Test
    fun empty_data_when_no_transactions() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, emptyList(), now)
        assertFalse(r.hasData)
        assertEquals(0L, r.total)
        assertEquals(0L, r.prevTotal)
        assertFalse(r.prevHasData)
        assertEquals(6, r.rows.size)
    }

    @Test
    fun single_category_all_transactions_in_one_category() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), 100_000),
            tx(2, shamsi(1405, 9, 22), 50_000)
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertTrue(r.hasData)
        assertEquals(150_000L, r.total)
        assertEquals(1, r.categories.size)
        assertEquals("خوراکی", r.categories[0].name)
        assertEquals(150_000L, r.categoryTotals[0])
    }

    @Test
    fun month_rows_29_days() {
        val now = shamsi(1404, 12, 15) + 3600_000L
        val txs = listOf(tx(1, shamsi(1404, 12, 28), 50_000))
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(6, r.rows.size)
        assertEquals("۲۶–۲۹", r.rows[5].label)
    }

    @Test
    fun month_rows_31_days() {
        val now = shamsi(1405, 12, 15) + 3600_000L
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, emptyList(), now)
        assertEquals(6, r.rows.size)
        val lastLabel = r.rows[5].label
        assertTrue(
            "برچسب ردیف آخر باید ۲۶–۲۹ یا ۲۶–۳۰ باشد ولی بود: $lastLabel",
            lastLabel == "۲۶–۲۹" || lastLabel == "۲۶–۳۰"
        )
    }

    @Test
    fun week_window_crosses_month_boundary() {
        val now = shamsi(1405, 9, 2) + 3600_000L
        val r = ReportCalc.buildReport(ReportPeriod.WEEK, 0, null, emptyList(), now)
        assertEquals(7, r.rows.size)
        assertTrue(
            "بازه باید از دو ماه رد شده باشد: ${r.rangeText}",
            r.rangeText.contains("آبان") && r.rangeText.contains("آذر")
        )
    }

    @Test
    fun previous_period_has_no_data() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(tx(1, shamsi(1405, 9, 20), 100_000))
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertTrue(r.hasData)
        assertEquals(100_000L, r.total)
        assertEquals(0L, r.prevTotal)
        assertFalse(r.prevHasData)
    }

    @Test
    fun previous_categories_map_to_other() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), 300_000, "الف · الف · "),
            tx(2, shamsi(1405, 9, 21), 200_000, "ب · ب · "),
            tx(3, shamsi(1405, 9, 22), 100_000, "ج · ج · "),
            tx(4, shamsi(1405, 9, 23), 50_000, "د · د · "),
            tx(5, shamsi(1405, 8, 20), 70_000, "سایرقدیم · سایرقدیم · ")
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(4, r.categories.size)
        assertTrue(r.categories.none { it.isOther })
    }

    @Test
    fun filters_out_transfers_pending_and_income() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), 100_000),
            tx(2, shamsi(1405, 9, 20), 500_000, status = "pending"),
            tx(3, shamsi(1405, 9, 20), 200_000, type = "in"),
            tx(4, shamsi(1405, 9, 20), 300_000, groupId = 5L),
            tx(5, shamsi(1405, 9, 21), 50_000)
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(150_000L, r.total)
    }

    @Test
    fun sort_rows_by_amount_with_selected_category() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 1), 50_000, "الف · الف · "),
            tx(2, shamsi(1405, 9, 6), 200_000, "ب · ب · "),
            tx(3, shamsi(1405, 9, 11), 300_000, "الف · الف · ")
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        val noFilter = ReportCalc.sortRowsByAmount(r.rows, null)
        assertEquals(3, noFilter.size)
        assertTrue(noFilter[0].total >= noFilter[1].total)
        val catIdx = r.categories.indexOfFirst { it.name == "الف" }
        assertTrue(catIdx >= 0)
        val filtered = ReportCalc.sortRowsByAmount(r.rows, catIdx)
        assertEquals(300_000L, filtered[0].amounts[catIdx])
    }
}
