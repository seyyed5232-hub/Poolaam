package app.pool.money

internal data class InstallmentForecastMonth(
    val year: Int,
    val month: Int,
    val amount: Long
)

/**
 * Projects unpaid installments into the current Jalali month and the next five.
 * Overdue installments are grouped into the current month; future installments
 * retain the schedule's Jalali month-end anchor.
 */
internal fun forecastInstallments(
    installments: List<ExtraDb.Inst>,
    nowMillis: Long
): List<InstallmentForecastMonth> {
    val today = try { Jalali.fromMillis(nowMillis) } catch (_: IllegalArgumentException) {
        return emptyList()
    }
    val startIndex = today.jy * 12 + today.jm - 1
    val amounts = LongArray(6)
    for (inst in installments) {
        if (!inst.active || !isInstallmentScheduleValid(inst) || inst.paidCount >= inst.totalCount) continue
        var due = inst.firstDueTs
        val remaining = inst.totalCount - inst.paidCount
        for (index in 0 until remaining) {
            val dueDate = try { Jalali.fromMillis(due) } catch (_: IllegalArgumentException) { break }
            val dueIndex = dueDate.jy * 12 + dueDate.jm - 1
            val targetIndex = maxOf(startIndex, dueIndex)
            val slot = targetIndex - startIndex
            if (slot in 0..5) {
                amounts[slot] = saturatingAdd(amounts[slot], inst.instAmount)
            }
            if (slot > 5) break
            if (index < remaining - 1) {
                due = try {
                    advanceInstallmentDue(due, inst.intervalDays, inst.anchorDay)
                        .also { Jalali.fromMillis(it) }
                } catch (_: IllegalArgumentException) { break }
            }
        }
    }
    return (0..5).map { offset ->
        val monthIndex = startIndex + offset
        InstallmentForecastMonth(
            Math.floorDiv(monthIndex, 12),
            Math.floorMod(monthIndex, 12) + 1,
            amounts[offset]
        )
    }
}
