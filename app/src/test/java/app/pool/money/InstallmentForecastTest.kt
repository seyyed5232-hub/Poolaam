package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Test

class InstallmentForecastTest {
    private fun installment(
        id: Long,
        due: Long,
        amount: Long = 100L,
        total: Int = 6,
        paid: Int = 0,
        active: Boolean = true
    ) = ExtraDb.Inst(
        id = id,
        provider = "فروشگاه",
        title = "خرید",
        totalAmount = amount * total,
        paidCount = paid,
        totalCount = total,
        instAmount = amount,
        firstDueTs = due,
        intervalDays = 30,
        active = active,
        anchorDay = 32
    )

    @Test
    fun projects_only_unpaid_installments_into_six_jalali_months() {
        val now = Jalali.toMillis(1405, 1, 10, 12, 0)
        val rows = forecastInstallments(
            listOf(
                installment(1, Jalali.toMillis(1405, 1, 20, 12, 0), amount = 100, total = 3, paid = 1),
                installment(2, Jalali.toMillis(1405, 2, 5, 12, 0), amount = 50, total = 2),
                installment(3, Jalali.toMillis(1405, 1, 1, 12, 0), amount = 900, total = 4, active = false)
            ),
            now
        )
        assertEquals(6, rows.size)
        assertEquals(100L, rows[0].amount)
        assertEquals(150L, rows[1].amount)
        assertEquals(50L, rows[2].amount)
        assertEquals(0L, rows[5].amount)
    }

    @Test
    fun overdue_installments_are_counted_in_the_current_month() {
        val now = Jalali.toMillis(1405, 3, 10, 12, 0)
        val rows = forecastInstallments(
            listOf(installment(1, Jalali.toMillis(1405, 1, 10, 12, 0), amount = 75, total = 2)),
            now
        )
        assertEquals(150L, rows[0].amount)
        assertEquals(0L, rows[1].amount)
    }

    @Test
    fun completed_and_invalid_schedules_are_excluded() {
        val now = Jalali.toMillis(1405, 1, 10, 12, 0)
        val valid = installment(1, Jalali.toMillis(1405, 1, 20, 12, 0))
        val rows = forecastInstallments(
            listOf(
                valid.copy(paidCount = valid.totalCount),
                valid.copy(totalAmount = 1L),
                valid.copy(firstDueTs = 0L)
            ),
            now
        )
        assertEquals(List(6) { 0L }, rows.map { it.amount })
    }
}
