package app.pool.money

import android.content.Context

data class NavTab(
    val id: String,
    val title: String,
    val chip: String,
    val chipAttention: Boolean,
    val messages: List<String>,
    val iconKind: String,
    val widgetKind: String
)

private data class MsgDef(
    val id: String,
    val family: String,
    val priority: Int,
    val attention: Boolean,
    val text: String,
    val short: String,
    val chip: String,
    val chipAttention: Boolean = attention
)

internal fun faDigits(s: String): String {
    val sb = StringBuilder(s.length)
    for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    return sb.toString()
}

internal fun faNumS(n: Number): String = faDigits(n.toString())

internal fun remainingInstallmentAmount(totalCount: Int, paidCount: Int, installmentAmount: Long): Long {
    val remaining = (totalCount.toLong() - paidCount.toLong()).coerceAtLeast(0L)
    if (remaining == 0L || installmentAmount <= 0L) return 0L
    return if (installmentAmount > Long.MAX_VALUE / remaining) Long.MAX_VALUE else remaining * installmentAmount
}

internal fun lastInstallmentDueTs(
    firstDueTs: Long,
    intervalDays: Int,
    remainingCount: Int,
    anchorDay: Int = 0
): Long {
    if (firstDueTs <= 0L || intervalDays <= 0 || remainingCount !in 1..36) return 0L
    val effectiveAnchor = if (anchorDay in 1..32) anchorDay else {
        val firstDate = Jalali.fromMillis(firstDueTs)
        if (firstDate.jd == Jalali.daysInMonth(firstDate.jy, firstDate.jm)) 32 else firstDate.jd
    }
    var due = firstDueTs
    repeat(remainingCount - 1) {
        val next = advanceInstallmentDue(due, intervalDays, effectiveAnchor)
        if (next <= due) return due
        due = next
    }
    return due
}

internal fun overdueInstallmentCount(firstDueTs: Long, intervalDays: Int, remainingCount: Int, todayStart: Long, anchorDay: Int = 0): Int {
    if (firstDueTs <= 0L || todayStart <= 0L || intervalDays <= 0 || remainingCount !in 1..36) return 0
    val effectiveAnchor = if (anchorDay in 1..32) anchorDay else {
        val firstDate = Jalali.fromMillis(firstDueTs)
        if (firstDate.jd == Jalali.daysInMonth(firstDate.jy, firstDate.jm)) 32 else firstDate.jd
    }
    var due = firstDueTs
    var count = 0
    while (count < remainingCount && due < todayStart) {
        count++
        due = advanceInstallmentDue(due, intervalDays, effectiveAnchor)
    }
    return count
}

internal fun installmentDueCountInRange(
    firstDueTs: Long,
    intervalDays: Int,
    remainingCount: Int,
    rangeStart: Long,
    rangeEnd: Long,
    anchorDay: Int = 0
): Int {
    if (firstDueTs <= 0L || intervalDays <= 0 || remainingCount !in 1..36 || rangeStart >= rangeEnd) return 0
    val effectiveAnchor = if (anchorDay in 1..32) anchorDay else {
        val firstDate = Jalali.fromMillis(firstDueTs)
        if (firstDate.jd == Jalali.daysInMonth(firstDate.jy, firstDate.jm)) 32 else firstDate.jd
    }
    var due = firstDueTs
    var remaining = remainingCount
    var count = 0
    while (remaining > 0 && due < rangeEnd) {
        if (due >= rangeStart) count++
        val next = advanceInstallmentDue(due, intervalDays, effectiveAnchor)
        if (next <= due) break
        due = next
        remaining--
    }
    return count
}

fun compactToman(amount: Long): String {
    val abs = safeMagnitude(amount)
    return when {
        abs >= 1_000_000 -> {
            val v = amount / 1_000_000.0
            val s = String.format(java.util.Locale.US, "%.1f", v)
                .replace(".0", "")
                .replace('.', '٫')
            faDigits(s) + " میلیون"
        }
        abs >= 1_000 -> {
            val v = amount / 1_000.0
            val s = String.format(java.util.Locale.US, "%.1f", v)
                .replace(".0", "")
                .replace('.', '٫')
            faDigits(s) + " هزار"
        }
        else -> faNumS(amount)
    }
}

internal fun shortName(name: String): String {
    val t = name.trim()
    return if (t.length <= NavTokens.nameMaxChars) t else t.take(NavTokens.nameMaxChars) + "…"
}

internal fun cap24(s: String): String =
    if (s.length <= NavTokens.msgMaxChars) s else s.take(NavTokens.msgMaxChars - 1) + "…"

internal fun capShort(s: String): String =
    if (s.length <= NavTokens.shortMaxChars) s else s.take(NavTokens.shortMaxChars - 1) + "…"

internal fun finalizeMessage(rawText: String, rawShort: String): String {
    val s = capShort(rawShort)
    return if (rawText.length > NavTokens.msgMaxChars) s else cap24(rawText)
}

private fun pickVariant(id: String, dayOfYear: Int, variants: List<String>): String {
    if (variants.size == 1) return variants[0]
    val h = id.hashCode()
    val idx = ((dayOfYear + h) % variants.size + variants.size) % variants.size
    return variants[idx]
}

private fun dayOfYearShamsi(todayStart: Long): Int {
    val jd = Jalali.fromMillis(todayStart)
    val startYear = Jalali.toMillis(jd.jy, 1, 1)
    return (localDayOrdinal(todayStart) - localDayOrdinal(startYear)).toInt().coerceAtLeast(0) + 1
}

private fun shamsiMonthRange(refTs: Long): Pair<Long, Long> {
    val d = Jalali.fromMillis(refTs)
    val start = Jalali.toMillis(d.jy, d.jm, 1)
    val ny = if (d.jm == 12) d.jy + 1 else d.jy
    val nm = if (d.jm == 12) 1 else d.jm + 1
    val nextStart = Jalali.toMillis(ny, nm, 1)
    return Pair(start, nextStart)
}

private fun shamsiPrevMonthRange(refTs: Long): Pair<Long, Long> {
    val d = Jalali.fromMillis(refTs)
    val py = if (d.jm == 1) d.jy - 1 else d.jy
    val pm = if (d.jm == 1) 12 else d.jm - 1
    val start = Jalali.toMillis(py, pm, 1)
    val nextStart = Jalali.toMillis(d.jy, d.jm, 1)
    return Pair(start, nextStart)
}

internal fun shiftLocalDays(ts: Long, days: Int): Long =
    java.util.Calendar.getInstance().apply {
        timeInMillis = ts
        add(java.util.Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

internal fun localDayOrdinal(ts: Long): Long {
    val local = java.util.Calendar.getInstance().apply { timeInMillis = ts }
    val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            local.get(java.util.Calendar.YEAR),
            local.get(java.util.Calendar.MONTH),
            local.get(java.util.Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
    }
    return utc.timeInMillis / 86400000L
}

internal fun daysBetweenLocal(fromTs: Long, toTs: Long): Int =
    (localDayOrdinal(toTs) - localDayOrdinal(fromTs)).toInt()

private fun formatShamsiDate(ts: Long): String {
    val d = Jalali.fromMillis(ts)
    return "${faNumS(d.jd)} ${Jalali.monthName(d.jm)}"
}

private fun buildTab(
    id: String,
    title: String,
    iconKind: String,
    widgetKind: String,
    defs: List<MsgDef>,
    dayOfYear: Int,
    defaultChip: String
): NavTab {
    val sorted = defs.sortedWith(compareBy({ if (it.attention) 0 else 1 }, { it.priority }))

    val attention = sorted.filter { it.attention }.take(NavTokens.maxAttention)
    val info = sorted.filter { !it.attention }

    val chosen = ArrayList<MsgDef>()
    chosen.addAll(attention)

    val usedFamilies = HashSet<String>()
    for (m in info) {
        if (chosen.size >= NavTokens.maxMessages) break
        if (m.family in usedFamilies) continue
        usedFamilies.add(m.family)
        chosen.add(m)
    }

    if (chosen.size < NavTokens.maxMessages) {
        for (m in info) {
            if (chosen.size >= NavTokens.maxMessages) break
            if (chosen.contains(m)) continue
            chosen.add(m)
        }
    }

    val messages = chosen.take(NavTokens.maxMessages).map { d ->
        finalizeMessage(d.text, d.short)
    }

    val first = chosen.firstOrNull()
    val chip = when {
        first != null && first.chipAttention -> capShort(first.chip).let {
            if (it.length <= NavTokens.chipMaxChars) it else it.take(NavTokens.chipMaxChars - 1) + "…"
        }
        first != null -> first.chip
        else -> defaultChip
    }
    val chipAtt = first?.chipAttention == true

    return NavTab(
        id = id,
        title = title,
        chip = chip,
        chipAttention = chipAtt,
        messages = messages,
        iconKind = iconKind,
        widgetKind = widgetKind
    )
}

object NavMessages {

    fun home(ctx: Context): NavTab {
        val latestSavedTx = Repo.latestSavedTx(ctx)
        val todayStart = Jalali.todayStart()
        val todayEnd = shiftLocalDays(todayStart, 1)
        val dayOfYear = dayOfYearShamsi(todayStart)
        val todayTxs = Repo.txsBetween(ctx, todayStart, todayEnd)
            .filter { it.status == "saved" }
        val pending = Repo.pendingCount(ctx)

        val defs = ArrayList<MsgDef>()
        val N = faNumS(pending)

        if (pending > 0) {
            defs.add(MsgDef("home_pending", "pending", 1, true, "$N پیامک منتظر ثبته", "$N پیامک جدید", "$N جدید", true))
        }

        val insts = ExtraDb.insts(ctx)
        val validInsts = insts.filter { isInstallmentScheduleValid(it) && it.paidCount < it.totalCount }
        val todayValidTransferGroups = Repo.validTransferGroupIdsForTransactions(ctx, todayTxs)
        // Match the home timeline: one logical row per valid transfer group.
        val todayDisplayTxs = timelineTransferRows(todayTxs, todayValidTransferGroups)
        val overdueCount = validInsts.fold(0L) { total, inst ->
            saturatingAdd(total, overdueInstallmentCount(
                inst.firstDueTs, inst.intervalDays,
                (inst.totalCount.toLong() - inst.paidCount.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                todayStart, inst.anchorDay
            ).toLong())
        }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (overdueCount > 0) {
            if (overdueCount == 1) {
                val overdueInst = validInsts.first { inst ->
                    overdueInstallmentCount(
                        inst.firstDueTs, inst.intervalDays,
                        (inst.totalCount.toLong() - inst.paidCount.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                        todayStart, inst.anchorDay
                    ) > 0
                }
                val late = daysBetweenLocal(overdueInst.firstDueTs, todayStart).coerceAtLeast(1)
                val prov = shortName(overdueInst.provider)
                defs.add(MsgDef("home_inst_overdue", "inst", 1, true, "قسط $prov ${faNumS(late)} روز معوقه", "قسط معوق", "معوق", true))
            } else {
                val count = faNumS(overdueCount)
                defs.add(MsgDef("home_inst_overdue_n", "inst", 1, true, "$count قسط معوق داری", "$count قسط معوق", "معوق", true))
            }
        }

        val nextInst = validInsts.filter {
            it.firstDueTs > 0L && it.intervalDays > 0 &&
                it.totalCount in 1..36 && it.paidCount in 0 until it.totalCount &&
                daysBetweenLocal(todayStart, it.firstDueTs) >= 0
        }.minByOrNull { it.firstDueTs }
        if (nextInst != null) {
            val days = daysBetweenLocal(todayStart, nextInst.firstDueTs)
            val prov = shortName(nextInst.provider)
            when {
                days == 0 -> defs.add(MsgDef("home_inst_today", "inst", 2, true, "قسط $prov امروز سررسیده", "قسط امروز", "قسط", true))
                days == 1 -> defs.add(MsgDef("home_inst_tomorrow", "inst", 3, true, "قسط $prov فردا سررسیده", "قسط فردا", "قسط", true))
                days in 2..3 -> {
                    val v = pickVariant("home_inst_soon", dayOfYear, listOf("قسط $prov ${faNumS(days)} روز دیگر", "${faNumS(days)} روز تا قسط $prov"))
                    defs.add(MsgDef("home_inst_soon", "inst", 4, false, v, "قسط ${faNumS(days)} روز دیگر", "قسط", false))
                }
            }
        }

        val incomeToday = todayTxs.firstOrNull { txCountsAsIncome(it, todayValidTransferGroups) }
        if (incomeToday != null) {
            val title = incomeToday.note.split("·").firstOrNull()?.trim().orEmpty()
            val cat = incomeToday.note.split("·").getOrNull(1)?.trim().orEmpty()
            val isSalary = title.contains("حقوق") || cat.contains("حقوق")
            val amt = compactToman(incomeToday.amount)
            val v = if (isSalary) pickVariant("home_salary", dayOfYear, listOf("حقوق $amt واریز شد", "$amt حقوق واریز شد"))
            else pickVariant("home_income", dayOfYear, listOf("$amt واریز شد", "$amt به حسابت اومد"))
            val nToday = faNumS(todayDisplayTxs.size)
            defs.add(
                MsgDef(
                    if (isSalary) "home_salary" else "home_income",
                    "income", if (isSalary) 5 else 6, false, v,
                    if (isSalary) "حقوق واریز شد" else "واریز شد",
                    "$nToday امروز", false
                )
            )
        }

        if (todayDisplayTxs.isNotEmpty()) {
            val nToday = faNumS(todayTxs.size)
            val first = todayDisplayTxs.minByOrNull { it.ts }
            if (first != null && todayTxs.size == 1) {
                val v = pickVariant("home_first_tx", dayOfYear, listOf("اولین تراکنش امروزته", "اولین تراکنش امروز ثبت شد"))
                defs.add(MsgDef("home_first_tx", "tx", 7, false, v, "اولین تراکنش", "$nToday امروز", false))
            } else {
                val v = pickVariant("home_tx_today", dayOfYear, listOf("امروز $nToday تراکنش ثبت شد", "$nToday تراکنش امروز ثبت شد", "امروز $nToday تا تراکنش داری"))
                defs.add(MsgDef("home_tx_today", "tx", 8, false, v, "$nToday تراکنش امروز", "$nToday امروز", false))
            }

            val outToday = todayTxs
                .mapNotNull { txExpenseAmount(it, todayValidTransferGroups) }
                .fold(0L, ::saturatingAdd)
            if (outToday > 0) {
                val amt = compactToman(outToday)
                val v = pickVariant("home_tx_out", dayOfYear, listOf("خرج امروز $amt", "$amt خرج امروزت بود"))
                defs.add(MsgDef("home_tx_out", "amount", 9, false, v, "خرج امروز", "$nToday امروز", false))
            }

            val lookbackStart = shiftLocalDays(todayStart, -29)
            val lookbackRows = Repo.txsBetween(ctx, lookbackStart, todayEnd).filter {
                it.status == "saved"
            }
            val lookbackValidGroups = Repo.validTransferGroupIdsForTransactions(ctx, lookbackRows)
            val lookback = lookbackRows.mapNotNull { tx ->
                txExpenseAmount(tx, lookbackValidGroups)?.let { amount -> tx.copy(amount = amount) }
            }
            val daysWithData = lookback.map {
                Jalali.fromMillis(it.ts).let { date -> Triple(date.jy, date.jm, date.jd) }
            }.toSet().size
            if (daysWithData >= 7) {
                val dailyOutSum = lookback.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }
                val avg = dailyOutSum / daysWithData
                if (outToday > 0 && outToday / 2L >= avg) {
                    val v = pickVariant("home_big_out", dayOfYear, listOf("امروز خرج بزرگی داشتی", "خرج امروز بزرگ بود"))
                    defs.add(MsgDef("home_big_out", "amount", 10, false, v, "خرج بزرگ", "$nToday امروز", false))
                }
            }

            val last = todayDisplayTxs.maxByOrNull { it.ts }
            if (last != null) {
                val tName = shortName(last.note.split("·").firstOrNull()?.trim().orEmpty().ifEmpty { "تراکنش" })
                val amt = compactToman(last.amount)
                val v = pickVariant("home_tx_last", dayOfYear, listOf("آخرین: $tName $amt", "آخرین تراکنش: $tName"))
                defs.add(MsgDef("home_tx_last", "txlast", 11, false, v, "آخرین تراکنش", "$nToday امروز", false))
            }
        } else if (latestSavedTx != null) {
            val daysGap = daysBetweenLocal(latestSavedTx.ts, todayStart).coerceAtLeast(0)
            if (daysGap >= 3) {
                val v = pickVariant("home_gap_days", dayOfYear, listOf("${faNumS(daysGap)} روزه تراکنشی نداری", "${faNumS(daysGap)} روز بدون تراکنش"))
                defs.add(MsgDef("home_gap_days", "tx", 13, false, v, "${faNumS(daysGap)} روز بی‌تراکنش", "۰ امروز", false))
            } else {
                val v = pickVariant("home_no_tx_today", dayOfYear, listOf("امروز هنوز تراکنشی نداری", "امروز خرجی ثبت نشده"))
                defs.add(MsgDef("home_no_tx_today", "tx", 12, false, v, "امروز خالی", "۰ امروز", false))
            }
        } else if (pending == 0 && validInsts.isEmpty()) {
            val v1 = pickVariant("home_new_user", dayOfYear, listOf("هنوز تراکنشی نداری", "اولین تراکنشت رو ثبت کن", "با پیامک بانک شروع کن"))
            defs.add(MsgDef("home_new_user", "onboarding", 14, false, v1, "شروع کن", "شروع", false))
            val v2 = pickVariant("home_new_user2", dayOfYear, listOf("پیامک بانک رو فعال کن", "اول پیامک بانک رو وصل کن"))
            defs.add(MsgDef("home_new_user2", "hint_onboarding", 15, false, v2, "پیامک رو وصل کن", "شروع", false))
        }

        return buildTab("home", "خانه", "home", "home", defs, dayOfYear, "شروع")
    }

    fun report(ctx: Context): NavTab {
        val savedAccountId = ctx.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
            .getLong("account_id", -1L)
        val selectedAccountId = if (savedAccountId >= 0L) savedAccountId else null
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(todayStart)
        val jd = Jalali.fromMillis(todayStart)

        val defs = ArrayList<MsgDef>()

        val monthRange = shamsiMonthRange(todayStart)
        val prevMonthRange = shamsiPrevMonthRange(todayStart)
        // Keep smart report insights aligned with the report tab's
        // Saturday-to-Friday calendar weeks.
        val currentWeek = ReportCalc.periodRange(ReportPeriod.WEEK, 0, todayStart)
        val previousWeek = ReportCalc.periodRange(ReportPeriod.WEEK, 1, todayStart)
        val weekStart = currentWeek.first
        val weekEnd = currentWeek.second
        val prevWeekStart = previousWeek.first
        val from = minOf(prevMonthRange.first, prevWeekStart)
        val to = maxOf(monthRange.second, weekEnd)
        val txs = Repo.txsBetween(ctx, from, to).filter {
            it.status == "saved" && (selectedAccountId == null || it.accountId == selectedAccountId)
        }

        val validReportTransferGroups = Repo.validTransferGroupIdsForTransactions(ctx, txs)
        val outTxs = txs.mapNotNull { tx ->
            txExpenseAmount(tx, validReportTransferGroups)?.let { amount ->
                tx.copy(amount = amount, note = if (tx.groupId != null && tx.groupId in validReportTransferGroups) {
                    "انتقال · کارمزد انتقال · "
                } else tx.note)
            }
        }
        // Smart category insights must use the same split allocations as the
        // report tab, while preserving the original transaction total.
        TransactionCategoryRepo.ensure(ctx)
        val reportSplitParts = TransactionCategoryRepo.splitParts(ctx, outTxs.map { it.id })
        val analyticalOutTxs = ReportCalc.expandReportAllocations(outTxs, reportSplitParts)
        val inTxs = txs.filter { txCountsAsIncome(it, validReportTransferGroups) }
        val monthOutTxs = analyticalOutTxs.filter { it.ts in monthRange.first until monthRange.second }
        val monthInTxs = inTxs.filter { it.ts in monthRange.first until monthRange.second }
        val prevMonthOutTxs = analyticalOutTxs.filter { it.ts in prevMonthRange.first until prevMonthRange.second }
        val weekOutTxs = analyticalOutTxs.filter { it.ts in weekStart until weekEnd }
        val prevWeekOutTxs = analyticalOutTxs.filter { it.ts in prevWeekStart until weekStart }

        val monthOut = monthOutTxs.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }
        val prevMonthOut = prevMonthOutTxs.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }
        val weekOut = weekOutTxs.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }
        val prevWeekOut = prevWeekOutTxs.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }

        val budget = ExtraDb.budget(ctx, jd.jy * 100 + jd.jm)
        if (budget > 0 && monthOut > budget) {
            defs.add(MsgDef("report_over_budget", "budget", 1, true, "خرجت از سقف این ماه", "سقف رد شد", "سقف", true))
        }

        if (jd.jd in 1..3) {
            val v = pickVariant("report_month_new", dayOfYear, listOf("ماه جدید شروع شد", "ماه جدید اومد"))
            defs.add(MsgDef("report_month_new", "info", 2, false, v, "ماه جدید", "این ماه", false))
        }

        val hasWeek = weekOutTxs.isNotEmpty()
        val hasMonth = monthOutTxs.isNotEmpty()
        if (hasWeek || hasMonth) {
            val chooseMonth = if (!hasWeek) true else if (!hasMonth) false else (dayOfYear % 2 == 0)
            if (chooseMonth) {
                val amt = compactToman(monthOut)
                val v = pickVariant("report_month_out", dayOfYear, listOf("خرج ماه $amt", "این ماه $amt خرج شد"))
                defs.add(MsgDef("report_month_out", "amount", 3, false, v, "خرج ماه", "این ماه", false))
            } else {
                val amt = compactToman(weekOut)
                val v = pickVariant("report_week_out", dayOfYear, listOf("خرج هفته $amt", "این هفته $amt خرج شد", "هفته: $amt"))
                defs.add(MsgDef("report_week_out", "amount", 3, false, v, "خرج هفته", "۷ روز", false))
            }
        }

        val catSource = if (weekOutTxs.isNotEmpty()) weekOutTxs else monthOutTxs
        if (catSource.isNotEmpty()) {
            val byCat = catSource.groupBy { it.note.split("·").getOrNull(1)?.trim().orEmpty().ifEmpty { "سایر" } }
            val topEntry = byCat.maxByOrNull { it.value.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) } }
            if (topEntry != null) {
                val catName = shortName(topEntry.key)
                val v = pickVariant("report_top_cat", dayOfYear, listOf("بیشترین خرج: $catName", "بیشترین خرجت $catName بود"))
                defs.add(MsgDef("report_top_cat", "category", 4, false, v, "بیشترین: $catName", "۷ روز", false))

                val total = catSource.fold(0L) { sum, tx -> saturatingAdd(sum, tx.amount) }
                if (total > 0) {
                    val share = safePercentDelta(topEntry.value.fold(0L) { sum, tx -> saturatingAdd(sum, tx.amount) }, total)
                    val v2 = pickVariant("report_cat_share", dayOfYear, listOf("$catName ${faNumS(share)}٪ خرجته", "${faNumS(share)}٪ خرج روی $catName"))
                    defs.add(MsgDef("report_cat_share", "category_share", 5, false, v2, "${faNumS(share)}٪ $catName", "۷ روز", false))
                }
            }
        }

        if (prevWeekOut > 0 && weekOut > 0) {
            val pct = safePercentDelta(weekOut - prevWeekOut, prevWeekOut)
            val v = when {
                kotlin.math.abs(pct) < 1 -> "مثل هفته قبل"
                pct > 0 -> "${faNumS(pct)}٪ بیشتر از هفته قبل"
                else -> "${faNumS(-pct)}٪ کمتر از هفته قبل"
            }
            defs.add(MsgDef("report_week_cmp", "compare", 6, false, v, "مقایسه هفته", "۷ روز", false))
        }
        if (prevMonthOut > 0 && monthOut > 0) {
            val pct = safePercentDelta(monthOut - prevMonthOut, prevMonthOut)
            val v = when {
                kotlin.math.abs(pct) < 1 -> "مثل ماه قبل"
                pct > 0 -> "${faNumS(pct)}٪ بیشتر از ماه قبل"
                else -> "${faNumS(-pct)}٪ کمتر از ماه قبل"
            }
            defs.add(MsgDef("report_month_cmp", "compare", 6, false, v, "مقایسه ماه", "این ماه", false))
        }

        val bigOut = monthOutTxs.maxByOrNull { it.amount }
        if (bigOut != null && monthOutTxs.size >= 3) {
            val amt = compactToman(bigOut.amount)
            val v = pickVariant("report_biggest_out", dayOfYear, listOf("بزرگ‌ترین خرج: $amt", "بزرگ‌ترین خرجت $amt"))
            defs.add(MsgDef("report_biggest_out", "amount_big", 7, false, v, "بزرگ‌ترین خرج", "این ماه", false))
        }

        if (budget > 0 && monthOut < budget) {
            val remain = budget - monthOut
            val amt = compactToman(remain)
            val v = pickVariant("report_budget_remain", dayOfYear, listOf("تا سقف $amt مونده", "$amt تا سقف مونده"))
            defs.add(MsgDef("report_budget_remain", "budget", 8, false, v, "مانده تا سقف", "این ماه", false))
        }

        if (monthInTxs.isNotEmpty()) {
            val inSum = monthInTxs.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) }
            val save = inSum - monthOut
            if (save > 0) {
                val amt = compactToman(save)
                val v = pickVariant("report_save_pos", dayOfYear, listOf("مانده درآمد ماه $amt", "درآمد ماه $amt بیشتره"))
                defs.add(MsgDef("report_save_pos", "save", 9, false, v, "مانده درآمد ماه", "این ماه", false))
            } else if (save < 0) {
                val v = pickVariant("report_save_neg", dayOfYear, listOf("خرجت از درآمد بیشتره", "خرج ماه از درآمد جلو زده"))
                defs.add(MsgDef("report_save_neg", "save", 9, false, v, "خرج بیشتره", "این ماه", false))
            }
        }

        val last7 = weekOutTxs
        val daysWithData = last7.map {
            Jalali.fromMillis(it.ts).let { date -> Triple(date.jy, date.jm, date.jd) }
        }.toSet().size
        if (daysWithData >= 3) {
            val elapsedWeekDays = (daysBetweenLocal(weekStart, todayStart) + 1).coerceIn(1, 7)
            val dailyAvg = last7.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) } / elapsedWeekDays
            if (dailyAvg > 0) {
                val amt = compactToman(dailyAvg)
                val v = pickVariant("report_daily_avg", dayOfYear, listOf("میانگین روزانه $amt", "روزی $amt میانگین"))
                defs.add(MsgDef("report_daily_avg", "info", 10, false, v, "میانگین روزانه", "۷ روز", false))
            }

            val byDay = last7.groupBy {
                Jalali.fromMillis(it.ts).let { date -> Triple(date.jy, date.jm, date.jd) }
            }
            val heaviest = byDay.maxByOrNull { it.value.fold(0L) { total, tx -> saturatingAdd(total, tx.amount) } }
            if (heaviest != null) {
                val dayName = dayNameOfShamsiDate(heaviest.key.third, heaviest.key.first, heaviest.key.second)
                val v = pickVariant("report_heaviest_day", dayOfYear, listOf("گران‌ترین روز: $dayName", "بیشترین خرج روی $dayName"))
                defs.add(MsgDef("report_heaviest_day", "info", 11, false, v, "گران‌ترین روز", "۷ روز", false))
            }

            var gap = 0
            var d = todayStart
            val oldestDay = shiftLocalDays(todayStart, -6)
            while (d >= oldestDay) {
                val nextDay = shiftLocalDays(d, 1)
                val has = outTxs.any { it.ts in d until nextDay }
                if (!has) gap++ else break
                d = shiftLocalDays(d, -1)
            }
            if (gap >= 3) {
                val v = pickVariant("report_no_spend", dayOfYear, listOf("${faNumS(gap)} روزه خرجی نداشتی", "${faNumS(gap)} روز پشت‌سرهم بی‌خرج"))
                defs.add(MsgDef("report_no_spend", "info", 12, false, v, "${faNumS(gap)} روز بی‌خرج", "۷ روز", false))
            }
        }

        if (weekOutTxs.isEmpty()) {
            val v = pickVariant("report_week_none", dayOfYear, listOf("این هفته خرجی ثبت نشده", "این هفته خرجی نداری", "هفته بدون خرج"))
            defs.add(MsgDef("report_week_none", "amount", 13, false, v, "این هفته خالی", "۷ روز", false))
            if (prevWeekOutTxs.isNotEmpty()) {
                val amt = compactToman(prevWeekOut)
                val v2 = pickVariant("report_week_prev", dayOfYear, listOf("هفته قبل $amt بود", "هفته قبل $amt خرج شد"))
                defs.add(MsgDef("report_week_prev", "compare", 14, false, v2, "هفته قبل", "۷ روز", false))
            }
        }

        if (!Repo.hasSavedExpense(ctx, selectedAccountId)) {
            val v = pickVariant("report_no_data", dayOfYear, listOf("هنوز گزارشی نداریم", "گزارشی برای نمایش نیست", "داده‌ای برای گزارش نیست"))
            defs.add(MsgDef("report_no_data", "info", 15, false, v, "گزارشی نیست", "خالی", false))
            val v2 = pickVariant("report_no_data2", dayOfYear, listOf("با چند تراکنش پر می‌شه", "چند تراکنش ثبت کن"))
            defs.add(MsgDef("report_no_data2", "hint_info", 15, false, v2, "تراکنش ثبت کن", "خالی", false))
        }

        val defaultChip = when {
            outTxs.isEmpty() -> "خالی"
            monthOutTxs.isNotEmpty() && weekOutTxs.isEmpty() -> "این ماه"
            else -> "۷ روز"
        }

        return buildTab("report", "", "report", "report", defs, dayOfYear, defaultChip)
    }

    private fun dayNameOfShamsiDate(dayOfMonth: Int, year: Int, month: Int): String {
        return try {
            val ts = Jalali.toMillis(year, month, dayOfMonth)
            Jalali.weekdayFa(ts)
        } catch (_: Throwable) {
            "${faNumS(dayOfMonth)}ام ماه"
        }
    }

    fun loan(ctx: Context): NavTab {
        val insts = ExtraDb.insts(ctx)
        val validInsts = insts.filter { isInstallmentScheduleValid(it) && it.paidCount < it.totalCount }
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(todayStart)

        val defs = ArrayList<MsgDef>()

        if (validInsts.isEmpty()) {
            val v = pickVariant("loan_none", dayOfYear, listOf("قسطی ثبت نشده", "هنوز قسطی نداریم", "قسطی نیست"))
            defs.add(MsgDef("loan_none", "inst", 16, false, v, "قسطی نیست", "خالی", false))
            val v2 = pickVariant("loan_none2", dayOfYear, listOf("از همین‌جا اضافه کن", "قسط جدید اضافه کن"))
            defs.add(MsgDef("loan_none2", "hint_inst", 16, false, v2, "اضافه کن", "خالی", false))
            return buildTab("loan", "", "loan", "loan", defs, dayOfYear, "خالی")
        }

        val sorted = validInsts.filter { it.paidCount < it.totalCount }
            .sortedBy { it.firstDueTs }
        val overdue = sorted.filter { daysBetweenLocal(it.firstDueTs, todayStart) > 0 }
        val todayInsts = sorted.filter { daysBetweenLocal(todayStart, it.firstDueTs) == 0 }
        val tomorrowInsts = sorted.filter { daysBetweenLocal(todayStart, it.firstDueTs) == 1 }

        val overdueInstallments = overdue.fold(0L) { total, inst ->
            saturatingAdd(total, overdueInstallmentCount(
                inst.firstDueTs, inst.intervalDays,
                (inst.totalCount.toLong() - inst.paidCount.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                todayStart, inst.anchorDay
            ).toLong())
        }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (overdueInstallments > 0) {
            if (overdueInstallments == 1 && overdue.size == 1) {
                val o = overdue.first()
                val days = daysBetweenLocal(o.firstDueTs, todayStart).coerceAtLeast(1)
                val prov = shortName(o.provider)
                defs.add(MsgDef("loan_overdue", "inst", 1, true, "قسط $prov ${faNumS(days)} روز دیرتر شده", "${faNumS(days)} روز دیر شده", "معوق", true))
            } else {
                defs.add(MsgDef("loan_overdue_n", "inst", 1, true, "${faNumS(overdueInstallments)} قسط معوق داری", "${faNumS(overdueInstallments)} قسط معوق", "معوق", true))
            }
        }

        if (todayInsts.isNotEmpty()) {
            if (todayInsts.size == 1) {
                val t = todayInsts.first()
                defs.add(MsgDef("loan_today", "inst", 2, true, "قسط ${shortName(t.provider)} امروز سررسیده", "قسط امروز", "امروز", true))
            } else {
                defs.add(MsgDef("loan_same_day", "inst", 2, true, "${faNumS(todayInsts.size)} قسط امروز داری", "${faNumS(todayInsts.size)} قسط امروز", "امروز", true))
            }
        }

        if (tomorrowInsts.isNotEmpty()) {
            val t = tomorrowInsts.first()
            defs.add(MsgDef("loan_tomorrow", "inst", 3, true, "قسط ${shortName(t.provider)} فردا سررسیده", "قسط فردا", "فردا", true))
        }

        val next = sorted.firstOrNull { daysBetweenLocal(todayStart, it.firstDueTs) >= 0 }
        if (next != null) {
            val days = daysBetweenLocal(todayStart, next.firstDueTs)
            val prov = shortName(next.provider)
            val amt = compactToman(next.instAmount)
            when {
                days in 0..7 && todayInsts.isEmpty() && tomorrowInsts.isEmpty() -> {
                    val v = pickVariant("loan_next_soon", dayOfYear, listOf("$prov $amt ${faNumS(days)} روز دیگر", "قسط $prov ${faNumS(days)} روز دیگر"))
                    defs.add(MsgDef("loan_next_soon", "inst", 5, false, v, "قسط ${faNumS(days)} روز دیگر", "${faNumS(days)} روز", false))
                }
                days in 8..30 -> {
                    val v = pickVariant("loan_next_mid", dayOfYear, listOf("قسط بعدی ${faNumS(days)} روز دیگر", "${faNumS(days)} روز تا قسط بعدی"))
                    defs.add(MsgDef("loan_next_mid", "inst", 6, false, v, "${faNumS(days)} روز دیگر", "${faNumS(days)} روز", false))
                }
                days > 30 -> {
                    val dt = formatShamsiDate(next.firstDueTs)
                    val v = pickVariant("loan_next_date", dayOfYear, listOf("قسط بعدی $dt", "قسط بعدی $dt"))
                    defs.add(MsgDef("loan_next_date", "inst", 7, false, v, "قسط $dt", "آزاد", false))
                }
            }
        }

        val monthRange = shamsiMonthRange(todayStart)
        val thisMonthDueCount = validInsts.fold(0L) { total, inst ->
            saturatingAdd(total, installmentDueCountInRange(
                inst.firstDueTs,
                inst.intervalDays,
                (inst.totalCount.toLong() - inst.paidCount.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                monthRange.first,
                monthRange.second,
                inst.anchorDay
            ).toLong())
        }
        if (thisMonthDueCount == 0L && overdue.isEmpty()) {
            val v = pickVariant("loan_no_this_month", dayOfYear, listOf("این ماه قسط نداری", "این ماه بدون قسط"))
            defs.add(MsgDef("loan_no_this_month", "inst", 8, false, v, "این ماه آزاد", "آزاد", false))
        }

        if (thisMonthDueCount > 0L) {
            val totalMonth = validInsts.fold(0L) { total, inst ->
                val dueCount = installmentDueCountInRange(
                    inst.firstDueTs,
                    inst.intervalDays,
                    (inst.totalCount.toLong() - inst.paidCount.toLong()).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                    monthRange.first,
                    monthRange.second,
                    inst.anchorDay
                )
                saturatingAdd(total, saturatingMultiplyNonNegative(inst.instAmount.coerceAtLeast(0L), dueCount.toLong()))
            }
            val amt = compactToman(totalMonth)
            val v = pickVariant("loan_month_total", dayOfYear, listOf("قسط این ماه $amt", "مجموع اقساط ماه $amt"))
            defs.add(MsgDef("loan_month_total", "amount", 9, false, v, "قسط این ماه", "این ماه", false))
        }

        val totalRemain = sorted.fold(0L) { total, inst ->
            saturatingAdd(total, remainingInstallmentAmount(inst.totalCount, inst.paidCount, inst.instAmount))
        }
        if (totalRemain > 0) {
            val amt = compactToman(totalRemain)
            val v = pickVariant("loan_total_remain", dayOfYear, listOf("مانده کل $amt", "$amt مونده", "کل مانده: $amt"))
            defs.add(MsgDef("loan_total_remain", "amount", 12, false, v, "مانده کل", "این ماه", false))
        }

        val lastInst = sorted.maxByOrNull { inst ->
            lastInstallmentDueTs(
                inst.firstDueTs,
                inst.intervalDays,
                (inst.totalCount.toLong() - inst.paidCount.toLong())
                    .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                inst.anchorDay
            )
        }
        if (lastInst != null) {
            val prov = shortName(lastInst.provider)
            val v = pickVariant("loan_last_remain", dayOfYear, listOf("آخرین سررسید: $prov", "سررسید دورتر: $prov"))
            defs.add(MsgDef("loan_last_remain", "inst", 13, false, v, "آخرین سررسید", "آزاد", false))
        }

        val defaultChip = when {
            overdue.isNotEmpty() -> "معوق"
            todayInsts.isNotEmpty() -> "امروز"
            tomorrowInsts.isNotEmpty() -> "فردا"
            next != null -> {
                val d = daysBetweenLocal(todayStart, next.firstDueTs)
                if (d in 2..30) "${faNumS(d)} روز" else "آزاد"
            }
            else -> "تمام"
        }
        return buildTab("loan", "", "loan", "loan", defs, dayOfYear, defaultChip)
    }

    fun me(ctx: Context): NavTab {
        val accs = Repo.accounts(ctx)
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(todayStart)
        val jd = Jalali.fromMillis(todayStart)

        val defs = ArrayList<MsgDef>()

        val hasSmsPerm = ctx.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasSmsPerm) {
            defs.add(MsgDef("me_perm_sms_off", "perm", 1, true, "دسترسی پیامک قطع است", "پیامک قطع", "مجوز", true))
            defs.add(MsgDef("me_perm_sms_off2", "hint_perm", 1, true, "تراکنش‌ها ثبت نمی‌شن", "ثبت نمی‌شن", "مجوز", true))
        }

        val budget = ExtraDb.budget(ctx, jd.jy * 100 + jd.jm)
        val monthRange = shamsiMonthRange(todayStart)
        val monthRows = Repo.txsBetween(ctx, monthRange.first, monthRange.second)
            .filter { it.status == "saved" }
        val monthValidGroups = Repo.validTransferGroupIdsForTransactions(ctx, monthRows)
        val monthOut = monthRows
            .mapNotNull { txExpenseAmount(it, monthValidGroups) }
            .fold(0L, ::saturatingAdd)

        if (budget > 0) {
            val pct = safePercentDelta(monthOut, budget)
            if (pct > 100) {
                defs.add(MsgDef("me_over_budget", "budget", 4, true, "خرجت از سقف این ماه", "سقف رد شد", "${faNumS(pct)}٪", true))
            } else if (pct >= 80) {
                val v = pickVariant("me_budget_80", dayOfYear, listOf("به سقف ماه نزدیکی", "داری به سقف می‌رسی"))
                defs.add(MsgDef("me_budget_80", "budget", 5, false, v, "نزدیک سقف", "بودجه ${faNumS(pct)}٪", false))
            } else if (pct >= 50) {
                val v = pickVariant("me_budget_50", dayOfYear, listOf("بودجه ماه ${faNumS(pct)}٪ مصرف شد", "${faNumS(pct)}٪ از بودجه رفته"))
                defs.add(MsgDef("me_budget_50", "budget", 6, false, v, "${faNumS(pct)}٪ بودجه", "بودجه ${faNumS(pct)}٪", false))
            } else {
                val v = pickVariant("me_budget_under50", dayOfYear, listOf("بودجه ماه ${faNumS(pct)}٪ مصرف شد", "${faNumS(pct)}٪ از بودجه رفته"))
                defs.add(MsgDef("me_budget_under50", "budget", 7, false, v, "${faNumS(pct)}٪ بودجه", "بودجه ${faNumS(pct)}٪", false))
            }

            val remain = budget - monthOut
            if (remain > 0) {
                val totalDays = (localDayOrdinal(monthRange.second) - localDayOrdinal(monthRange.first)).toInt().coerceAtLeast(1)
                val passedDays = (localDayOrdinal(todayStart) - localDayOrdinal(monthRange.first)).toInt().coerceAtLeast(0)
                val leftDays = (totalDays - passedDays).coerceAtLeast(1)
                val daily = remain / leftDays
                if (daily > 0) {
                    val amt = compactToman(daily)
                    val v = pickVariant("me_budget_remain", dayOfYear, listOf("روزی $amt مونده", "تا آخر ماه روزی $amt"))
                    defs.add(MsgDef("me_budget_remain", "budget", 8, false, v, "روزی $amt", "بودجه ${faNumS(pct)}٪", false))
                }
            }
        } else {
            val v = pickVariant("me_budget_none", dayOfYear, listOf("سقف ماهانه تنظیم نشده", "سقف ماه نداری"))
            defs.add(MsgDef("me_budget_none", "budget", 9, false, v, "سقف نداری", "بدون سقف", false))
        }

        if (hasSmsPerm) {
            val v = pickVariant("me_perm_ok", dayOfYear, listOf("مجوز پیامک فعال است", "دسترسی پیامک برقراره", "پیامک‌ها فعاله"))
            defs.add(MsgDef("me_perm_ok", "perm_ok", 10, false, v, "مجوز فعال", "بودجه ۰٪", false))
        }

        if (accs.isEmpty()) {
            val v = pickVariant("me_no_bank", dayOfYear, listOf("هنوز بانکی اضافه نشده", "بانکی اضافه نکردی", "اولین بانکت رو اضافه کن"))
            defs.add(MsgDef("me_no_bank", "bank", 11, false, v, "بانک اضافه کن", "بانک", false))
        } else {
            val n = faNumS(accs.size)
            val v = pickVariant("me_bank_count", dayOfYear, listOf("$n حساب متصل شده", "$n بانک وصل شده"))
            defs.add(MsgDef("me_bank_count", "bank", 12, false, v, "$n حساب", "بانک", false))
        }

        val hasTestTools = try {
            val cls = Class.forName("app.pool.money.BuildConfig")
            val f = cls.getField("DEBUG")
            f.getBoolean(null)
        } catch (_: Throwable) { false }
        if (hasTestTools) {
            val v = pickVariant("me_tools", dayOfYear, listOf("ابزار تست در دسترس است", "ابزار تست فعاله", "ابزار تست هست"))
            defs.add(MsgDef("me_tools", "info", 13, false, v, "ابزار تست", "بودجه ۰٪", false))
        }

        val pct = if (budget > 0) ((monthOut * 100.0) / budget).toInt() else 0
        val defaultChip = when {
            budget <= 0 -> "بدون سقف"
            pct > 100 -> "${faNumS(pct)}٪"
            else -> "بودجه ${faNumS(pct)}٪"
        }

        return buildTab("me", "من", "me", "me", defs, dayOfYear, defaultChip)
    }
}

object BottomNavHelper {
    fun tabIndexFor(tabValue: Int): Int = tabValue.coerceIn(0, 3)

    fun buildTabs(act: MainActivity): Array<NavTab> {
        return arrayOf(
            NavMessages.home(act),
            NavMessages.report(act),
            NavMessages.loan(act),
            NavMessages.me(act)
        )
    }
}
