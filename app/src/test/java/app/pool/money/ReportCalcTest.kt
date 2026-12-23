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
    fun historical_daily_report_does_not_label_past_day_as_today() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val past = ReportCalc.buildReport(ReportPeriod.DAY, 1, null, emptyList(), now)
        val current = ReportCalc.buildReport(ReportPeriod.DAY, 0, null, emptyList(), now)
        assertEquals(past.rangeText, past.rows.single().label)
        assertEquals("امروز", current.rows.single().label)
    }

    @Test
    fun report_totals_saturate_instead_of_wrapping_when_amounts_overflow() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), Long.MAX_VALUE - 10L),
            tx(2, shamsi(1405, 9, 21), 100L)
        )
        val report = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(Long.MAX_VALUE, report.total)
        assertEquals(Long.MAX_VALUE, report.categoryTotals[0])
        assertTrue(report.rows.all { it.total >= 0L })
        assertEquals(Long.MAX_VALUE - 10L, report.rows.maxOf { it.total })
    }

    @Test
    fun monthly_average_uses_actual_jalali_month_length() {
        assertEquals(29, ReportCalc.averageDivisor(ReportPeriod.MONTH, shamsi(1404, 12, 1)))
        assertEquals(30, ReportCalc.averageDivisor(ReportPeriod.MONTH, shamsi(1405, 7, 1)))
        assertEquals(31, ReportCalc.averageDivisor(ReportPeriod.MONTH, shamsi(1405, 1, 1)))
        assertEquals(7, ReportCalc.averageDivisor(ReportPeriod.WEEK, null))
        assertEquals(1, ReportCalc.averageDivisor(ReportPeriod.DAY, null))
        assertEquals(12, ReportCalc.averageDivisor(ReportPeriod.YEAR, null))
        assertEquals(30, ReportCalc.averageDivisor(ReportPeriod.MONTH, null))
    }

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
    fun month_rows_respect_30_day_months() {
        val now = shamsi(1405, 7, 15) + 3600_000L
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, emptyList(), now)
        assertEquals(6, r.rows.size)
        assertEquals("۲۶–۳۰", r.rows.last().label)
    }

    @Test
    fun month_rows_respect_31_day_months() {
        val now = shamsi(1405, 1, 15) + 3600_000L
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, emptyList(), now)
        assertEquals("rows=${r.rows.map { it.label }}", 6, r.rows.size)
        assertEquals("rows=${r.rows.map { it.label }}", "۲۶–۳۱", r.rows.last().label)
    }

    @Test
    fun esfand_length_matches_leap_and_common_years() {
        assertEquals(30, Jalali.daysInMonth(1403, 12))
        assertEquals(29, Jalali.daysInMonth(1404, 12))
        assertEquals(29, Jalali.daysInMonth(1405, 12))
        assertEquals(31, Jalali.daysInMonth(1405, 6))
        assertEquals(30, Jalali.daysInMonth(1405, 7))
    }

    @Test
    fun week_ranges_start_on_saturday_and_previous_week_is_adjacent() {
        val now = shamsi(1405, 9, 26) + 3_600_000L
        val current = ReportCalc.periodRange(ReportPeriod.WEEK, 0, now)
        val previous = ReportCalc.periodRange(ReportPeriod.WEEK, 1, now)

        assertEquals("شنبه", Jalali.weekdayFa(current.first))
        assertEquals("شنبه", Jalali.weekdayFa(previous.first))
        assertEquals(current.first, previous.second)
        assertEquals(7, ReportCalc.buildReport(
            ReportPeriod.WEEK, 0, null, emptyList(), now
        ).rows.size)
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
        assertTrue(r.categories.last().isOther)
        assertEquals(50_000L, r.categoryTotals.last())
        assertEquals(70_000L, r.prevCategoryTotals.last())
    }

    @Test
    fun filters_out_transfers_pending_and_income() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), 100_000),
            tx(2, shamsi(1405, 9, 20), 500_000, status = "pending"),
            tx(3, shamsi(1405, 9, 20), 200_000, type = "in"),
            tx(4, shamsi(1405, 9, 20), 300_000, groupId = 5L).copy(fee = 5_000L),
            tx(5, shamsi(1405, 9, 21), 50_000)
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(450_000L, r.total)
    }

    @Test
    fun income_report_counts_only_saved_external_income_and_excludes_internal_transfers() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val txs = listOf(
            tx(1, day, 100_000L, "حقوق · درآمد · ", type = "in"),
            tx(2, day, 80_000L, "خرید · خوراکی · ", type = "out"),
            tx(3, day, 500_000L, "واریز نامعتبر · درآمد · ", status = "pending", type = "in"),
            tx(4, day, 70_000L, "انتقال · انتقال · ", type = "in", groupId = 8L),
            tx(5, day, 20_000L, "واریز · درآمد · ", type = "in", groupId = 9L)
        )
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH,
            0,
            null,
            txs,
            now,
            validTransferGroups = setOf(8L),
            flow = ReportFlow.INCOME
        )

        assertEquals(ReportFlow.INCOME, report.flow)
        assertEquals(120_000L, report.total)
        assertEquals(120_000L, report.categories.first { it.name == "درآمد" }.total)
        assertReportReconciles(report)
    }

    @Test
    fun report_uses_validated_group_ids_even_when_transfer_peer_is_outside_range() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val validOut = tx(10, shamsi(1405, 9, 20), 103_000, groupId = 10L)
            .copy(fee = 3_000L)
        val malformedOut = tx(20, shamsi(1405, 9, 21), 80_000, groupId = 20L)
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH,
            0,
            null,
            listOf(validOut, malformedOut),
            now,
            validTransferGroups = setOf(10L)
        )
        assertEquals(83_000L, report.total)
    }


    private fun assertReportReconciles(report: ReportData) {
        fun sum(values: Iterable<Long>): Long = values.fold(0L, ::saturatingAdd)

        assertEquals(report.total, sum(report.categoryTotals.asIterable()))
        assertEquals(report.total, sum(report.rows.map { it.total }))
        for (categoryIndex in report.categoryTotals.indices) {
            assertEquals(
                "current category index=$categoryIndex",
                report.categoryTotals[categoryIndex],
                sum(report.rows.map { it.amounts.getOrElse(categoryIndex) { 0L } })
            )
        }

        assertEquals(report.prevTotal, sum(report.prevCategoryTotals.asIterable()))
        assertEquals(report.prevTotal, sum(report.rows.map { it.prevTotal }))
        for (categoryIndex in report.prevCategoryTotals.indices) {
            assertEquals(
                "previous category index=$categoryIndex",
                report.prevCategoryTotals[categoryIndex],
                sum(report.rows.map { it.prevAmounts.getOrElse(categoryIndex) { 0L } })
            )
        }
    }

    @Test
    fun report_rows_and_categories_reconcile_for_every_period_with_other_categories() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        for (period in ReportPeriod.values()) {
            val current = ReportCalc.periodRange(period, 0, now)
            val previous = ReportCalc.periodRange(period, 1, now)
            val txs = buildList {
                listOf("الف", "ب", "ج", "د", "هـ", "و").forEachIndexed { index, category ->
                    add(tx(
                        id = (index + 1).toLong(),
                        ts = current.first + (index + 1) * 3600_000L,
                        amount = (index + 1) * 10_000L,
                        note = "هزینه · $category · "
                    ))
                }
                listOf("ز", "ح", "ط", "ی", "ک").forEachIndexed { index, category ->
                    add(tx(
                        id = (index + 20).toLong(),
                        ts = previous.first + (index + 1) * 3600_000L,
                        amount = (index + 2) * 7_000L,
                        note = "هزینه · $category · "
                    ))
                }
            }

            val report = ReportCalc.buildReport(period, 0, null, txs, now)
            assertReportReconciles(report)
            assertTrue("other bucket should exist for $period", report.categories.any { it.isOther })
        }
    }

    @Test
    fun valid_transfer_fee_is_reconciled_without_counting_transferred_principal() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val ordinary = tx(1, day, 20_000L, "خرید · خوراکی · ")
        val outgoing = tx(10, day + 60_000L, 103_000L, "انتقال · انتقال · ", groupId = 10L)
            .copy(fee = 3_000L)
        val incoming = tx(11, day + 60_000L, 100_000L, "واریز · انتقال · ", type = "in", groupId = 10L)
            .copy(accountId = 2L)
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH,
            0,
            null,
            listOf(ordinary, outgoing, incoming),
            now
        )

        assertEquals(23_000L, report.total)
        assertEquals(3_000L, report.categories.first { it.name == "کارمزد انتقال" }.total)
        assertReportReconciles(report)
    }

    @Test
    fun account_filter_counts_only_its_own_expenses_and_valid_transfer_fee() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val ordinary = tx(1, day, 20_000L, "خرید · خوراکی · ")
        val validOut = tx(10, day + 60_000L, 103_000L, "انتقال · انتقال · ", groupId = 10L)
            .copy(fee = 3_000L)
        val validIn = tx(11, day + 60_000L, 100_000L, "واریز · انتقال · ", type = "in", groupId = 10L)
            .copy(accountId = 2L)
        val malformedOut = tx(20, day + 120_000L, 80_000L, "انتقال · انتقال · ", groupId = 20L)
        val malformedIn = tx(21, day + 120_000L, 79_000L, "واریز · انتقال · ", type = "in", groupId = 20L)
            .copy(accountId = 2L)

        val txs = listOf(ordinary, validOut, validIn, malformedOut, malformedIn)
        val accountOne = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, 1L, txs, now
        )
        val accountTwo = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, 2L, txs, now
        )

        // Account 1: ordinary expense + valid transfer fee + malformed outgoing as full expense.
        assertEquals(103_000L, accountOne.total)
        assertReportReconciles(accountOne)
        // The receiving account has no outgoing expense from this transfer group.
        assertEquals(0L, accountTwo.total)
        assertReportReconciles(accountTwo)
    }

    @Test
    fun report_refresh_reflects_edited_category_and_deleted_transactions() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val original = tx(1, day, 42_000L, "خرید · خوراکی · ")

        val beforeEdit = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, null, listOf(original), now
        )
        assertEquals(42_000L, beforeEdit.total)
        assertTrue(beforeEdit.categories.any { it.name == "خوراکی" })

        val edited = original.copy(note = "خرید · درمان · ")
        val afterEdit = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, null, listOf(edited), now
        )
        assertEquals(42_000L, afterEdit.total)
        assertTrue(afterEdit.categories.any { it.name == "درمان" })
        assertFalse(afterEdit.categories.any { it.name == "خوراکی" })

        // A fresh repository read after deletion no longer supplies the row.
        val afterDelete = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, null, emptyList(), now
        )
        assertEquals(0L, afterDelete.total)
        assertFalse(afterDelete.hasData)
    }

    @Test
    fun delta_percentage_clamps_when_large_expense_exceeds_previous_period() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), Long.MAX_VALUE),
            tx(2, shamsi(1405, 8, 20), 1L)
        )
        val report = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        assertEquals(Long.MAX_VALUE, report.total)
        assertEquals(1L, report.prevTotal)
        assertEquals(Int.MIN_VALUE + 1, report.deltaPct)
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

        // مبلغ کل هر ردیف
        val row1 = r.rows[0] // ۱-۵
        val row2 = r.rows[1] // ۶-۱۰
        val row3 = r.rows[2] // ۱۱-۱۵
        assertEquals(50_000L, row1.total)
        assertEquals(200_000L, row2.total)
        assertEquals(300_000L, row3.total)

        // ترتیب بر اساس مبلغ کل: ردیف ۳ اول، بعد ۲، بعد ۱
        val byTotal = ReportCalc.sortRowsByAmount(r.rows, null)
        assertEquals(300_000L, byTotal[0].total)
        assertEquals(200_000L, byTotal[1].total)
        assertEquals(50_000L, byTotal[2].total)

        // ترتیب بر اساس دسته «الف»: ردیف ۳ اول (۳۰۰ هزار)، بعد ۱ (۵۰ هزار)، ردیف ۲ صفر
        val catIdx = r.categories.indexOfFirst { it.name == "الف" }
        assertTrue("دسته «الف» باید وجود داشته باشد", catIdx >= 0)
        val byCat = ReportCalc.sortRowsByAmount(r.rows, catIdx)
        assertEquals(300_000L, byCat[0].amounts[catIdx])
        assertEquals(50_000L, byCat[1].amounts[catIdx])
        assertEquals(0L, byCat[2].amounts[catIdx])
    }
    @Test
    fun previous_only_category_is_not_assigned_to_current_category() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val txs = listOf(
            tx(1, shamsi(1405, 9, 20), 100_000, "خرید · خوراکی · "),
            tx(2, shamsi(1405, 8, 20), 70_000, "خرید · پوشاک · ")
        )
        val r = ReportCalc.buildReport(ReportPeriod.MONTH, 0, null, txs, now)
        val food = r.categories.indexOfFirst { it.name == "خوراکی" }
        val clothing = r.categories.indexOfFirst { it.name == "پوشاک" }
        assertTrue(food >= 0)
        assertTrue(clothing >= 0)
        assertEquals(100_000L, r.categoryTotals[food])
        assertEquals(0L, r.prevCategoryTotals[food])
        assertEquals(0L, r.categoryTotals[clothing])
        assertEquals(70_000L, r.prevCategoryTotals[clothing])
    }
    @Test
    fun split_allocations_are_counted_once_and_grouped_by_their_own_categories() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val split = tx(101, day, 100_000L, "خرید · خرید · ")
        val ordinary = tx(102, day + 60_000L, 20_000L, "خرید · خوراکی · ")
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH,
            0,
            null,
            listOf(split, ordinary),
            now,
            splitParts = mapOf(
                101L to listOf(
                    ReportSplitPart(60_000L, "خوراکی", "میوه"),
                    ReportSplitPart(40_000L, "خانه", "نظافت")
                )
            )
        )
        assertEquals(120_000L, report.total)
        assertEquals(80_000L, report.categories.first { it.name == "خوراکی" }.total)
        assertEquals(40_000L, report.categories.first { it.name == "خانه" }.total)
        assertReportReconciles(report)
        val listed = report.rows.flatMap { row -> row.transactions.flatten() }
        assertEquals(3, listed.size)
        assertEquals(2, listed.count { it.id == 101L })
        assertEquals(100_000L, listed.filter { it.id == 101L }.sumOf { it.amount })
    }

    @Test
    fun split_allocations_respect_account_filter_without_double_counting() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val day = shamsi(1405, 9, 20)
        val split = tx(151, day, 100_000L, "خرید · خرید · ").copy(accountId = 1L)
        val otherAccount = tx(152, day + 60_000L, 90_000L, "خرید · خانه · ").copy(accountId = 2L)
        val allocations = mapOf(
            151L to listOf(
                ReportSplitPart(65_000L, "خوراکی", "میوه"),
                ReportSplitPart(35_000L, "خانه", "نظافت")
            )
        )

        val first = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, 1L, listOf(split, otherAccount), now,
            splitParts = allocations
        )
        val second = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, 2L, listOf(split, otherAccount), now,
            splitParts = allocations
        )

        assertEquals(100_000L, first.total)
        assertEquals(65_000L, first.categories.first { it.name == "خوراکی" }.total)
        assertEquals(35_000L, first.categories.first { it.name == "خانه" }.total)
        assertEquals(90_000L, second.total)
        assertEquals(90_000L, second.categories.single().total)
        assertReportReconciles(first)
        assertReportReconciles(second)
    }

    @Test
    fun category_icon_keys_reject_unknown_values() {
        assertTrue(isValidCategoryIconKey("shapes"))
        assertTrue(isValidCategoryIconKey("utensils"))
        assertFalse(isValidCategoryIconKey("not-an-app-icon"))
    }

    @Test
    fun invalid_split_allocation_falls_back_to_original_transaction_without_partial_reporting() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val original = tx(201, shamsi(1405, 9, 20), 100_000L, "خرید · خوراکی · ")
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, null, listOf(original), now,
            splitParts = mapOf(201L to listOf(ReportSplitPart(60_000L, "خانه", null)))
        )
        assertEquals(100_000L, report.total)
        assertEquals("خوراکی", report.categories.single().name)
        assertReportReconciles(report)
    }

    @Test
    fun report_split_detail_parser_keeps_optional_subcategory_separate_from_part_note() {
        assertEquals(
            listOf("خرید", "", "مواد غذایی / میوه"),
            ReportCalc.reportAllocationTitleParts("خرید /  / مواد غذایی / میوه")
        )
        assertEquals(
            listOf("خرید", "میوه", ""),
            ReportCalc.reportAllocationTitleParts("خرید / میوه / ")
        )
    }

    @Test
    fun split_amount_helpers_preserve_exact_total_and_reject_invalid_ratios() {
        val equal = TransactionCategoryRepo.splitEvenly(100L, 3)!!
        assertEquals(listOf(34L, 33L, 33L), equal)
        assertEquals(100L, equal.sum())

        val percentage = TransactionCategoryRepo.splitByBasisPoints(101L, listOf(3333, 3333, 3334))!!
        assertEquals(101L, percentage.sum())
        assertEquals(null, TransactionCategoryRepo.splitByBasisPoints(100L, listOf(5000, 4000)))
        assertEquals(null, TransactionCategoryRepo.splitEvenly(1L, 2))
        assertTrue(isValidSplitAmountTotal(100L, listOf(60L, 40L)))
        assertFalse(isValidSplitAmountTotal(100L, listOf(60L, 39L)))
        assertFalse(isValidSplitAmountTotal(100L, listOf(100L)))
        assertFalse(isValidSplitAmountTotal(100L, listOf(0L, 100L)))
        assertFalse(isValidSplitAmountTotal(Long.MAX_VALUE, listOf(Long.MAX_VALUE, 1L)))
    }

    @Test
    fun previous_period_split_allocations_reconcile_by_category_and_time_slice() {
        val now = shamsi(1405, 9, 26) + 3600_000L
        val previous = ReportCalc.periodRange(ReportPeriod.MONTH, 1, now)
        val split = tx(301, previous.first + 4 * 3600_000L, 100_000L, "خرید · خرید · ")
        val report = ReportCalc.buildReport(
            ReportPeriod.MONTH, 0, null, listOf(split), now,
            splitParts = mapOf(
                301L to listOf(
                    ReportSplitPart(70_000L, "خوراکی", "میوه"),
                    ReportSplitPart(30_000L, "خانه", "نظافت")
                )
            )
        )
        assertEquals(0L, report.total)
        assertEquals(100_000L, report.prevTotal)
        val foodIndex = report.categories.indexOfFirst { it.name == "خوراکی" }
        val homeIndex = report.categories.indexOfFirst { it.name == "خانه" }
        assertEquals(70_000L, report.prevCategoryTotals[foodIndex])
        assertEquals(30_000L, report.prevCategoryTotals[homeIndex])
        assertReportReconciles(report)
    }


    @Test
    fun changing_transaction_category_preserves_legacy_purchase_details() {
        assertEquals(
            "خرید روزانه · خانه · نان، شیر و میوه",
            replaceTransactionNoteCategory("خرید روزانه · خوراکی · نان، شیر و میوه", "خانه")
        )
        assertEquals(
            "عنوان · درمان · ",
            replaceTransactionNoteCategory("عنوان · خوراکی · ", "درمان")
        )
        assertEquals(
            "تراکنش · خرید",
            replaceTransactionNoteCategory("تراکنش", "خرید")
        )
    }


    @Test
    fun split_allocations_reconcile_for_all_report_periods_and_adjacent_ranges() {
        val now = shamsi(1405, 9, 26) + 3_600_000L
        for (period in ReportPeriod.values()) {
            val maxOffset = ReportCalc.maxOffset(period)
            for (offset in 0..minOf(1, maxOffset - 1)) {
                val currentRange = ReportCalc.periodRange(period, offset, now)
                val previousRange = ReportCalc.periodRange(period, offset + 1, now)
                val currentTx = tx(
                    800L + offset, currentRange.first + (currentRange.second - currentRange.first) / 2L,
                    100_000L, "خرید · خرید · "
                )
                val previousTx = tx(
                    900L + offset, previousRange.first + (previousRange.second - previousRange.first) / 2L,
                    50_000L, "خرید · خرید · "
                )
                val allocations = mapOf(
                    currentTx.id to listOf(
                        ReportSplitPart(60_000L, "خوراکی", "میوه"),
                        ReportSplitPart(40_000L, "خانه", "نظافت")
                    ),
                    previousTx.id to listOf(
                        ReportSplitPart(30_000L, "خوراکی", "میوه"),
                        ReportSplitPart(20_000L, "خانه", "نظافت")
                    )
                )
                val report = ReportCalc.buildReport(
                    period, offset, null, listOf(currentTx, previousTx), now,
                    splitParts = allocations
                )
                assertEquals("current total for $period offset=$offset", 100_000L, report.total)
                assertEquals("previous total for $period offset=$offset", 50_000L, report.prevTotal)
                assertEquals(60_000L, report.categoryTotals[report.categories.indexOfFirst { it.name == "خوراکی" }])
                assertEquals(40_000L, report.categoryTotals[report.categories.indexOfFirst { it.name == "خانه" }])
                assertReportReconciles(report)
            }
        }
    }


}
