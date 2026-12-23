package app.pool.money

import java.util.Calendar

object ReportCalc {

    // طبق پرامپت Claude
    fun maxOffset(period: ReportPeriod): Int = when (period) {
        ReportPeriod.DAY -> 60
        ReportPeriod.WEEK -> 12
        ReportPeriod.MONTH -> 8
        ReportPeriod.YEAR -> 2
    }

    private fun cal(): Calendar = Calendar.getInstance()

    private fun startOfDay(ts: Long): Long {
        val c = cal()
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun addDays(ts: Long, days: Int): Long {
        val c = cal()
        c.timeInMillis = ts
        c.add(Calendar.DAY_OF_YEAR, days)
        return c.timeInMillis
    }

    private fun jalaliMonthLength(jy: Int, jm: Int): Int = Jalali.daysInMonth(jy, jm)

    fun periodRange(period: ReportPeriod, offset: Int, now: Long): Triple<Long, Long, String> {
        val today = startOfDay(now)
        val off = offset.coerceIn(0, maxOffset(period))
        return when (period) {
            ReportPeriod.DAY -> {
                val start = addDays(today, -off)
                val end = addDays(start, 1)
                val jd = Jalali.fromMillis(start)
                val text = "${faNumS(jd.jd)} ${Jalali.monthName(jd.jm)}"
                Triple(start, end, text)
            }
            ReportPeriod.WEEK -> {
                val calendar = cal().apply { timeInMillis = today }
                // Android Calendar: Saturday is 7, Sunday is 1. Modulo 7
                // gives the number of days elapsed since the last Saturday.
                val daysSinceSaturday = calendar.get(Calendar.DAY_OF_WEEK) % 7
                val currentWeekStart = addDays(today, -daysSinceSaturday)
                val start = addDays(currentWeekStart, -off * 7)
                val end = addDays(start, 7)
                val s = Jalali.fromMillis(start)
                val e = Jalali.fromMillis(addDays(end, -1))
                val text = if (s.jm == e.jm) {
                    "${faNumS(s.jd)} تا ${faNumS(e.jd)} ${Jalali.monthName(e.jm)}"
                } else {
                    "${faNumS(s.jd)} ${Jalali.monthName(s.jm)} تا ${faNumS(e.jd)} ${Jalali.monthName(e.jm)}"
                }
                Triple(start, end, text)
            }
            ReportPeriod.MONTH -> {
                val jd = Jalali.fromMillis(today)
                var y = jd.jy
                var m = jd.jm - off
                while (m <= 0) { m += 12; y -= 1 }
                val start = Jalali.toMillis(y, m, 1)
                val nextY: Int
                val nextM: Int
                if (m == 12) { nextY = y + 1; nextM = 1 } else { nextY = y; nextM = m + 1 }
                val end = Jalali.toMillis(nextY, nextM, 1)
                val text = "${Jalali.monthName(m)} ${faNumS(y)}"
                Triple(start, end, text)
            }
            ReportPeriod.YEAR -> {
                val jd = Jalali.fromMillis(today)
                val y = jd.jy - off
                val start = Jalali.toMillis(y, 1, 1)
                val end = Jalali.toMillis(y + 1, 1, 1)
                val text = faNumS(y)
                Triple(start, end, text)
            }
        }
    }

    private fun rowSlices(period: ReportPeriod, start: Long, end: Long): List<Triple<String, Long, Long>> {
        return when (period) {
            ReportPeriod.DAY -> listOf(Triple("امروز", start, end))
            ReportPeriod.WEEK -> {
                val out = ArrayList<Triple<String, Long, Long>>(7)
                var d = start
                while (d < end) {
                    val next = addDays(d, 1).coerceAtMost(end)
                    out.add(Triple(Jalali.weekdayFa(d), d, next))
                    d = next
                }
                out
            }
            ReportPeriod.MONTH -> {
                val jd = Jalali.fromMillis(start)
                val len = jalaliMonthLength(jd.jy, jd.jm)
                val out = ArrayList<Triple<String, Long, Long>>(6)
                var from = 1
                while (from <= len) {
                    val to = if (len - from <= 5) len else minOf(from + 4, len)
                    val s = Jalali.toMillis(jd.jy, jd.jm, from)
                    val e = if (to == len) end else Jalali.toMillis(jd.jy, jd.jm, to + 1)
                    out.add(Triple("${faNumS(from)}–${faNumS(to)}", s, e))
                    from = to + 1
                }
                out
            }
            ReportPeriod.YEAR -> {
                val jd = Jalali.fromMillis(start)
                val out = ArrayList<Triple<String, Long, Long>>(12)
                for (m in 1..12) {
                    val s = Jalali.toMillis(jd.jy, m, 1)
                    val e = if (m == 12) end else Jalali.toMillis(jd.jy, m + 1, 1)
                    out.add(Triple(Jalali.monthName(m), s, e))
                }
                out
            }
        }
    }

    internal fun averageDivisor(period: ReportPeriod, periodStart: Long?): Int = when (period) {
        ReportPeriod.DAY -> 1
        ReportPeriod.WEEK -> 7
        ReportPeriod.MONTH -> periodStart?.let {
            val date = Jalali.fromMillis(it)
            Jalali.daysInMonth(date.jy, date.jm)
        } ?: 30
        ReportPeriod.YEAR -> 12
    }

    fun categoryNameOf(tx: Tx): String {
        val parts = tx.note.split("·").map { it.trim() }
        val name = parts.getOrNull(1).orEmpty()
        return if (name.isEmpty()) "بدون دسته" else name
    }

    fun titleOf(tx: Tx): String {
        val parts = tx.note.split("·").map { it.trim() }
        val t = parts.getOrNull(0).orEmpty()
        return if (t.isEmpty()) "تراکنش" else t
    }

    internal fun reportAllocationTitleParts(rawTitle: String): List<String> =
        rawTitle.split(" / ", limit = 3).map { it.trim() }

    internal fun expandReportAllocations(
        source: List<Tx>,
        splitParts: Map<Long, List<ReportSplitPart>>
    ): List<Tx> = source.flatMap { tx ->
        val parts = splitParts[tx.id]
        val validParts = parts?.takeIf { allocations ->
            if (allocations.size < 2 || allocations.any { it.amount <= 0L }) false
            else {
                var sum = 0L
                var valid = true
                allocations.forEach { part ->
                    if (Long.MAX_VALUE - sum < part.amount) valid = false
                    else sum += part.amount
                }
                valid && sum == tx.amount
            }
        }
        if (validParts == null) listOf(tx) else validParts.map { part ->
            // Preserve an empty subcategory slot so a part note is never
            // interpreted as a subcategory in report details.
            val title = listOf(titleOf(tx), part.subcategoryName.orEmpty(), part.note)
                .joinToString(" / ")
            tx.copy(amount = part.amount, note = "$title · ${part.categoryName} · ")
        }
    }

    fun buildCategories(
        currentTxs: List<Tx>,
        prevTxs: List<Tx>
    ): Triple<List<ReportCategory>, LongArray, LongArray> {
        val currentByCat = currentTxs.groupBy { categoryNameOf(it) }
            .mapValues { (_, list) -> list.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) } }
        val prevByCat = prevTxs.groupBy { categoryNameOf(it) }
            .mapValues { (_, list) -> list.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) } }

        val sortedCurrent = currentByCat.entries.sortedByDescending { it.value }
        val allNames = (currentByCat.keys + prevByCat.keys).distinct()
        val cats = ArrayList<ReportCategory>()
        val curTotals = ArrayList<Long>()
        val prevTotals = ArrayList<Long>()

        if (allNames.size <= 4) {
            val names = allNames.sortedByDescending { currentByCat[it] ?: 0L }
            names.forEachIndexed { idx, name ->
                val current = currentByCat[name] ?: 0L
                cats.add(ReportCategory(name, ReportTokens.catColors[idx.coerceAtMost(3)], current, false))
                curTotals.add(current)
                prevTotals.add(prevByCat[name] ?: 0L)
            }
        } else {
            val top3 = sortedCurrent.take(3)
            top3.forEachIndexed { idx, entry ->
                cats.add(ReportCategory(entry.key, ReportTokens.catColors[idx], entry.value, false))
                curTotals.add(entry.value)
                prevTotals.add(prevByCat[entry.key] ?: 0L)
            }
            val top3Names = top3.map { it.key }.toSet()
            val otherCur = sortedCurrent.drop(3).fold(0L) { total, entry -> saturatingAdd(total, entry.value) }
            val otherPrev = prevByCat.filterKeys { it !in top3Names }.values.fold(0L, ::saturatingAdd)
            cats.add(ReportCategory("سایر", ReportTokens.catColors[3], otherCur, true))
            curTotals.add(otherCur)
            prevTotals.add(otherPrev)
        }

        if (cats.isEmpty()) {
            cats.add(ReportCategory("بدون دسته", ReportTokens.catColors[0], 0L, false))
            curTotals.add(0L)
            prevTotals.add(0L)
        }

        return Triple(cats, curTotals.toLongArray(), prevTotals.toLongArray())
    }

    private fun mapToCategoryIndex(tx: Tx, cats: List<ReportCategory>): Int {
        val name = categoryNameOf(tx)
        val exact = cats.indexOfFirst { !it.isOther && it.name == name }
        if (exact >= 0) return exact
        return cats.indexOfFirst { it.isOther }
    }

    fun buildReport(
        period: ReportPeriod,
        offset: Int,
        accountId: Long?,
        allTxs: List<Tx>,
        now: Long,
        validTransferGroups: Set<Long> = validTransferGroupIds(allTxs),
        splitParts: Map<Long, List<ReportSplitPart>> = emptyMap(),
        flow: ReportFlow = ReportFlow.EXPENSE
    ): ReportData {
        val safeOffset = offset.coerceIn(0, maxOffset(period))
        val filtered = allTxs.filter { tx ->
            val isSelectedFlow = tx.type == flow.transactionType
            val isExternalMoneyMovement = when (flow) {
                ReportFlow.EXPENSE ->
                    tx.groupId == null || tx.groupId !in validTransferGroups || tx.fee > 0L
                ReportFlow.INCOME ->
                    tx.groupId == null || tx.groupId !in validTransferGroups
            }
            tx.status == "saved" && isSelectedFlow && isExternalMoneyMovement &&
                    (accountId == null || tx.accountId == accountId)
        }.map { tx ->
            if (flow == ReportFlow.EXPENSE && tx.groupId != null && tx.groupId in validTransferGroups) tx.copy(
                amount = tx.fee,
                note = "انتقال · کارمزد انتقال · "
            ) else tx
        }
        val curRange = periodRange(period, safeOffset, now)
        val curStart = curRange.first
        val curEnd = curRange.second
        val rangeText = curRange.third

        val prevStart: Long
        val prevEnd: Long
        val prevSlices: List<Triple<String, Long, Long>>
        val prevTxs: List<Tx>
        val prevTotals: LongArray

        // Expand split allocations only for analytical reporting. The parent
        // transaction remains the single persisted transaction and balance event.
        if (safeOffset < maxOffset(period)) {
            val prevRange = periodRange(period, safeOffset + 1, now)
            prevStart = prevRange.first
            prevEnd = prevRange.second
            prevSlices = rowSlices(period, prevStart, prevEnd)
            prevTxs = expandReportAllocations(filtered.filter { it.ts in prevStart until prevEnd }, splitParts)
        } else {
            prevStart = 0L
            prevEnd = 0L
            prevSlices = emptyList()
            prevTxs = emptyList()
        }

        val curTxs = expandReportAllocations(filtered.filter { it.ts in curStart until curEnd }, splitParts)

        val categoriesResult = buildCategories(curTxs, prevTxs)
        val cats = categoriesResult.first
        val curTotals = categoriesResult.second
        val prevCatsTotals = categoriesResult.third

        val curSlices = rowSlices(period, curStart, curEnd)

        val rows = ArrayList<ReportRow>(curSlices.size)
        for (i in curSlices.indices) {
            val (label, rs, re) = curSlices[i]
            val rowAmounts = LongArray(cats.size)
            val rowPrev = LongArray(cats.size)
            val txByCat = List(cats.size) { ArrayList<Tx>() }

            curTxs.filter { it.ts in rs until re }.forEach { tx ->
                val ci = mapToCategoryIndex(tx, cats)
                if (ci >= 0) {
                    rowAmounts[ci] = saturatingAdd(rowAmounts[ci], tx.amount)
                    txByCat[ci].add(tx)
                }
            }
            if (i < prevSlices.size) {
                val pSlice = prevSlices[i]
                val prs = pSlice.second
                val pre = pSlice.third
                prevTxs.filter { it.ts in prs until pre }.forEach { tx ->
                    val ci = mapToCategoryIndex(tx, cats)
                    if (ci >= 0) rowPrev[ci] = saturatingAdd(rowPrev[ci], tx.amount)
                }
            }
            for (c in txByCat.indices) txByCat[c].sortByDescending { it.amount }

            rows.add(ReportRow(label, rs, re, rowAmounts, rowPrev, txByCat))
        }

        val total = curTotals.fold(0L, ::saturatingAdd)
        val prevTotal = prevCatsTotals.fold(0L, ::saturatingAdd)

        val heroLabel = when (period) {
            ReportPeriod.DAY -> if (flow == ReportFlow.INCOME) "درآمد امروز" else "خرج امروز"
            ReportPeriod.WEEK -> if (flow == ReportFlow.INCOME) "درآمد این هفته" else "خرج این هفته"
            ReportPeriod.MONTH -> if (flow == ReportFlow.INCOME) "درآمد این ماه" else "خرج این ماه"
            ReportPeriod.YEAR -> if (flow == ReportFlow.INCOME) "درآمد ۱۲ ماه اخیر" else "خرج ۱۲ ماه اخیر"
        }
        val periodWord = when (period) {
            ReportPeriod.DAY -> if (safeOffset == 0) "امروز" else "آن روز"
            ReportPeriod.WEEK -> if (safeOffset == 0) "این هفته" else "آن هفته"
            ReportPeriod.MONTH -> if (safeOffset == 0) "این ماه" else "آن ماه"
            ReportPeriod.YEAR -> if (safeOffset == 0) "امسال" else "آن سال"
        }
        val unitWord = when (period) {
            ReportPeriod.DAY, ReportPeriod.WEEK, ReportPeriod.MONTH -> "روزانه"
            ReportPeriod.YEAR -> "ماهانه"
        }

        return ReportData(
            period = period,
            offset = safeOffset,
            accountId = accountId,
            flow = flow,
            rangeText = rangeText,
            heroLabel = heroLabel,
            heroPeriodWord = periodWord,
            unitWord = unitWord,
            total = total,
            prevTotal = prevTotal,
            categories = cats,
            categoryTotals = curTotals,
            prevCategoryTotals = prevCatsTotals,
            rows = rows,
            prevHasData = prevTotal > 0,
            canGoPrev = safeOffset < maxOffset(period),
            canGoNext = safeOffset > 0
        )
    }

    fun sortRowsByAmount(rows: List<ReportRow>, selectedCatIdx: Int?): List<ReportRow> {
        return rows.sortedByDescending { row ->
            if (selectedCatIdx != null) row.amounts.getOrElse(selectedCatIdx) { 0L } else row.total
        }
    }

    private fun faNumS(n: Number): String {
        val s = n.toString()
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
        return sb.toString()
    }
}
