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

private fun faNumS(n: Number): String = faNum(n)

/** فشرده‌سازی مبلغ به تومان با ارقام فارسی */
fun compactToman(amount: Long): String {
    val abs = kotlin.math.abs(amount)
    return when {
        abs >= 1_000_000 -> {
            val v = amount / 1_000_000.0
            val s = String.format(java.util.Locale.US, "%.1f", v)
                .replace(".0", "")
                .replace('.', '٫')
            faNumS(s) + " میلیون"
        }
        abs >= 1_000 -> {
            val v = (amount / 1_000.0)
            val s = String.format(java.util.Locale.US, "%.1f", v)
                .replace(".0", "")
                .replace('.', '٫')
            faNumS(s) + " هزار"
        }
        else -> faNumS(amount)
    }
}

private fun shortName(name: String): String {
    val t = name.trim()
    return if (t.length <= NavTokens.nameMaxChars) t
    else t.take(NavTokens.nameMaxChars) + "…"
}

private fun cap24(s: String): String =
    if (s.length <= NavTokens.msgMaxChars) s else s.take(NavTokens.msgMaxChars - 1) + "…"

private fun capShort(s: String): String =
    if (s.length <= NavTokens.shortMaxChars) s else s.take(NavTokens.shortMaxChars - 1) + "…"

/** انتخاب بین نسخه‌های هم‌معنی بر اساس روز سال شمسی و هش شناسه */
private fun pickVariant(id: String, dayOfYear: Int, variants: List<String>): String {
    if (variants.size == 1) return variants[0]
    val h = id.hashCode()
    val idx = ((dayOfYear + h) % variants.size + variants.size) % variants.size
    return variants[idx]
}

private fun dayOfYearShamsi(ctx: Context, todayStart: Long): Int {
    val jd = Jalali.fromMillis(todayStart)
    val startYear = Jalali.toMillis(jd.jy, 1, 1)
    return ((todayStart - startYear) / 86400000L).toInt().coerceAtLeast(0) + 1
}

private fun shamsiMonthRange(ctx: Context, refTs: Long): Pair<Long, Long> {
    val d = Jalali.fromMillis(refTs)
    val start = Jalali.toMillis(d.jy, d.jm, 1)
    // پایان ماه: اول ماه بعد منهای یک روز
    val ny = if (d.jm == 12) d.jy + 1 else d.jy
    val nm = if (d.jm == 12) 1 else d.jm + 1
    val nextStart = Jalali.toMillis(ny, nm, 1)
    return Pair(start, nextStart)
}

private fun shamsiPrevMonthRange(ctx: Context, refTs: Long): Pair<Long, Long> {
    val d = Jalali.fromMillis(refTs)
    val py = if (d.jm == 1) d.jy - 1 else d.jy
    val pm = if (d.jm == 1) 12 else d.jm - 1
    val start = Jalali.toMillis(py, pm, 1)
    val nextStart = Jalali.toMillis(d.jy, d.jm, 1)
    return Pair(start, nextStart)
}

private fun formatShamsiDate(ts: Long): String {
    val d = Jalali.fromMillis(ts)
    return "${faNumS(d.jd)} ${Jalali.monthName(d.jm)}"
}

private fun buildTab(
    ctx: Context,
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

    // اگر هنوز جا داریم و توجه‌خواه کمتر از ۲ تا داشتیم، از infoهای خانواده‌های مجاز پر کنیم
    if (chosen.size < NavTokens.maxMessages) {
        for (m in info) {
            if (chosen.size >= NavTokens.maxMessages) break
            if (chosen.contains(m)) continue
            chosen.add(m)
        }
    }

    val resolved = chosen.take(NavTokens.maxMessages).map { d ->
        val text = cap24(d.text)
        val short = capShort(d.short)
        Pair(text, short)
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

    val messages = resolved.map { (text, short) ->
        // اگر متن اصلی خیلی بلند بود، نسخه کوتاه
        if (text.length > NavTokens.msgMaxChars) short else text
    }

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
        val txs = Repo.txs(ctx, 300)
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(ctx, todayStart)
        val todayTxs = txs.filter { it.status == "saved" && it.ts >= todayStart }
        val pending = txs.count { it.status == "pending" }

        val defs = ArrayList<MsgDef>()
        val N = faNumS(pending)

        if (pending > 0) {
            defs.add(
                MsgDef(
                    "home_pending", "pending", 1, true,
                    "${N} پیامک منتظر ثبته", "${N} پیامک جدید",
                    "${N} جدید", true
                )
            )
        }

        val insts = ExtraDb.insts(ctx)
        val nextInst = insts.minByOrNull { it.firstDueTs }
        if (nextInst != null) {
            val days = ((nextInst.firstDueTs - todayStart) / 86400000L).toInt()
            val prov = shortName(nextInst.provider)
            when {
                days == 0 -> defs.add(
                    MsgDef(
                        "home_inst_today", "inst", 2, true,
                        "قسط $prov امروز سررسیده", "قسط امروز",
                        "قسط", true
                    )
                )
                days == 1 -> defs.add(
                    MsgDef(
                        "home_inst_tomorrow", "inst", 3, true,
                        "قسط $prov فردا سررسیده", "قسط فردا",
                        "قسط", true
                    )
                )
                days in 2..3 -> {
                    val v = pickVariant(
                        "home_inst_soon", dayOfYear,
                        listOf(
                            "قسط $prov ${faNumS(days)} روز دیگر",
                            "${faNumS(days)} روز تا قسط $prov"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "home_inst_soon", "inst", 4, false,
                            v, "قسط ${faNumS(days)} روز دیگر",
                            "قسط", false
                        )
                    )
                }
            }
        }

        val incomeToday = todayTxs.firstOrNull { it.type == "in" }
        if (incomeToday != null) {
            val title = incomeToday.note.split("·").firstOrNull()?.trim().orEmpty()
            val cat = incomeToday.note.split("·").getOrNull(1)?.trim().orEmpty()
            val isSalary = title.contains("حقوق") || cat.contains("حقوق")
            val amt = compactToman(incomeToday.amount)
            val v = if (isSalary) pickVariant(
                "home_salary", dayOfYear,
                listOf(
                    "حقوق $amt واریز شد",
                    "$amt حقوق واریز شد"
                )
            ) else pickVariant(
                "home_income", dayOfYear,
                listOf(
                    "$amt واریز شد",
                    "$amt به حسابت اومد"
                )
            )
            val nToday = faNumS(todayTxs.size)
            defs.add(
                MsgDef(
                    if (isSalary) "home_salary" else "home_income",
                    "income", if (isSalary) 5 else 6, false,
                    v, if (isSalary) "حقوق واریز شد" else "واریز شد",
                    "${nToday} امروز", false
                )
            )
        }

        if (todayTxs.isNotEmpty()) {
            val nToday = faNumS(todayTxs.size)
            val first = todayTxs.minByOrNull { it.ts }
            if (first != null && todayTxs.size == 1) {
                val v = pickVariant(
                    "home_first_tx", dayOfYear,
                    listOf(
                        "اولین تراکنش امروزته",
                        "اولین تراکنش امروز ثبت شد"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_first_tx", "tx", 7, false,
                        v, "اولین تراکنش",
                        "${nToday} امروز", false
                    )
                )
            } else {
                val v = pickVariant(
                    "home_tx_today", dayOfYear,
                    listOf(
                        "امروز ${nToday} تراکنش ثبت شد",
                        "${nToday} تراکنش امروز ثبت شد",
                        "امروز ${nToday} تا تراکنش داری"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_tx_today", "tx", 8, false,
                        v, "${nToday} تراکنش امروز",
                        "${nToday} امروز", false
                    )
                )
            }

            val outToday = todayTxs.filter { it.type == "out" }.sumOf { it.amount }
            if (outToday > 0) {
                val amt = compactToman(outToday)
                val v = pickVariant(
                    "home_tx_out", dayOfYear,
                    listOf(
                        "خرج امروز $amt",
                        "$amt خرج امروزت بود"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_tx_out", "amount", 9, false,
                        v, "خرج امروز",
                        "${nToday} امروز", false
                    )
                )
            }

            val savedTxs = txs.filter { it.status == "saved" }
            val lookback = savedTxs.filter { it.ts >= todayStart - 30 * 86400000L }
            val daysWithData = lookback.map { it.ts / 86400000L }.toSet().size
            if (daysWithData >= 7) {
                val dailyOutSum = lookback.filter { it.type == "out" }.sumOf { it.amount }
                val avg = dailyOutSum / daysWithData
                if (outToday > 0 && outToday >= 2 * avg) {
                    val v = pickVariant(
                        "home_big_out", dayOfYear,
                        listOf(
                            "امروز خرج بزرگی داشتی",
                            "خرج امروز بزرگ بود"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "home_big_out", "amount", 10, false,
                            v, "خرج بزرگ",
                            "${nToday} امروز", false
                        )
                    )
                }
            }

            val last = todayTxs.maxByOrNull { it.ts }
            if (last != null) {
                val tName = shortName(
                    last.note.split("·").firstOrNull()?.trim().orEmpty().ifEmpty { "تراکنش" }
                )
                val amt = compactToman(last.amount)
                val v = pickVariant(
                    "home_tx_last", dayOfYear,
                    listOf(
                        "آخرین: $tName $amt",
                        "آخرین تراکنش: $tName"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_tx_last", "txlast", 11, false,
                        v, "آخرین تراکنش",
                        "${nToday} امروز", false
                    )
                )
            }
        } else if (txs.isNotEmpty()) {
            val lastTx = txs.maxByOrNull { it.ts }
            val daysGap = if (lastTx != null) ((todayStart - lastTx.ts) / 86400000L).toInt() else 0
            if (daysGap >= 3) {
                val v = pickVariant(
                    "home_gap_days", dayOfYear,
                    listOf(
                        "${faNumS(daysGap)} روزه تراکنشی نداری",
                        "${faNumS(daysGap)} روز بدون تراکنش"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_gap_days", "tx", 13, false,
                        v, "${faNumS(daysGap)} روز بی‌تراکنش",
                        "۰ امروز", false
                    )
                )
            } else {
                val v = pickVariant(
                    "home_no_tx_today", dayOfYear,
                    listOf(
                        "امروز هنوز تراکنشی نداری",
                        "امروز خرجی ثبت نشده"
                    )
                )
                defs.add(
                    MsgDef(
                        "home_no_tx_today", "tx", 12, false,
                        v, "امروز خالی",
                        "۰ امروز", false
                    )
                )
            }
        } else if (pending == 0 && insts.isEmpty()) {
            val v1 = pickVariant(
                "home_new_user", dayOfYear,
                listOf(
                    "هنوز تراکنشی نداری",
                    "اولین تراکنشت رو ثبت کن",
                    "با پیامک بانک شروع کن"
                )
            )
            defs.add(
                MsgDef(
                    "home_new_user", "onboarding", 14, false,
                    v1, "شروع کن",
                    "شروع", false
                )
            )
            val v2 = pickVariant(
                "home_new_user2", "hint_onboarding", 15, false,
                listOf(
                    "پیامک بانک رو فعال کن",
                    "اول پیامک بانک رو وصل کن"
                )
            )
            defs.add(
                MsgDef(
                    "home_new_user2", "hint_onboarding", 15, false,
                    v2, "پیامک رو وصل کن",
                    "شروع", false
                )
            )
        }

        return buildTab(ctx, "home", "خانه", "home", "home", defs, dayOfYear, "شروع")
    }

    fun report(ctx: Context): NavTab {
        val txs = Repo.txs(ctx, 400).filter { it.status == "saved" }
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(ctx, todayStart)
        val jd = Jalali.fromMillis(todayStart)

        val defs = ArrayList<MsgDef>()

        val monthRange = shamsiMonthRange(ctx, todayStart)
        val prevMonthRange = shamsiPrevMonthRange(ctx, todayStart)
        val weekStart = todayStart - 7 * 86400000L
        val prevWeekStart = weekStart - 7 * 86400000L

        val outTxs = txs.filter { it.type == "out" }
        val monthOutTxs = outTxs.filter { it.ts in monthRange.first until monthRange.second }
        val monthInTxs = txs.filter { it.type == "in" && it.ts in monthRange.first until monthRange.second }
        val prevMonthOutTxs = outTxs.filter { it.ts in prevMonthRange.first until prevMonthRange.second }
        val weekOutTxs = outTxs.filter { it.ts >= weekStart }
        val prevWeekOutTxs = outTxs.filter { it.ts in prevWeekStart until weekStart }

        val monthOut = monthOutTxs.sumOf { it.amount }
        val prevMonthOut = prevMonthOutTxs.sumOf { it.amount }
        val weekOut = weekOutTxs.sumOf { it.amount }
        val prevWeekOut = prevWeekOutTxs.sumOf { it.amount }

        val budget = ExtraDb.budget(ctx, jd.jy * 100 + jd.jm)
        if (budget > 0 && monthOut > budget) {
            defs.add(
                MsgDef(
                    "report_over_budget", "budget", 1, true,
                    "خرجت از سقف ماه گذشته", "سقف رد شد",
                    "سقف", true
                )
            )
        }

        if (jd.jd in 1..3) {
            val v = pickVariant(
                "report_month_new", dayOfYear,
                listOf(
                    "ماه جدید شروع شد",
                    "ماه جدید اومد"
                )
            )
            defs.add(
                MsgDef(
                    "report_month_new", "info", 2, false,
                    v, "ماه جدید",
                    "این ماه", false
                )
            )
        }

        // خرج هفته یا ماه (خانواده amount)
        val hasWeek = weekOutTxs.isNotEmpty()
        val hasMonth = monthOutTxs.isNotEmpty()
        if (hasWeek || hasMonth) {
            val chooseMonth = if (!hasWeek) true else if (!hasMonth) false else (dayOfYear % 2 == 0)
            if (chooseMonth) {
                val amt = compactToman(monthOut)
                val v = pickVariant(
                    "report_month_out", dayOfYear,
                    listOf(
                        "خرج ماه $amt",
                        "این ماه $amt خرج شد"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_month_out", "amount", 3, false,
                        v, "خرج ماه",
                        "این ماه", false
                    )
                )
            } else {
                val amt = compactToman(weekOut)
                val v = pickVariant(
                    "report_week_out", dayOfYear,
                    listOf(
                        "خرج هفته $amt",
                        "این هفته $amt خرج شد",
                        "هفته: $amt"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_week_out", "amount", 3, false,
                        v, "خرج هفته",
                        "۷ روز", false
                    )
                )
            }
        }

        // دسته پرخرج (هفته)
        val catSource = if (weekOutTxs.isNotEmpty()) weekOutTxs else monthOutTxs
        if (catSource.isNotEmpty()) {
            val byCat = catSource.groupBy {
                it.note.split("·").getOrNull(1)?.trim().orEmpty().ifEmpty { "سایر" }
            }
            val topEntry = byCat.maxByOrNull { it.value.sumOf { t -> t.amount } }
            if (topEntry != null) {
                val catName = shortName(topEntry.key)
                val v = pickVariant(
                    "report_top_cat", dayOfYear,
                    listOf(
                        "بیشترین خرج: $catName",
                        "بیشترین خرجت $catName بود"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_top_cat", "category", 4, false,
                        v, "بیشترین: $catName",
                        "۷ روز", false
                    )
                )

                val total = catSource.sumOf { it.amount }
                if (total > 0) {
                    val share = (topEntry.value.sumOf { it.amount } * 100 / total).toInt()
                    val v2 = pickVariant(
                        "report_cat_share", dayOfYear,
                        listOf(
                            "$catName ${faNumS(share)}٪ خرجته",
                            "${faNumS(share)}٪ خرج روی $catName"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "report_cat_share", "category_share", 5, false,
                            v2, "${faNumS(share)}٪ $catName",
                            "۷ روز", false
                        )
                    )
                }
            }
        }

        // مقایسه‌ها
        if (prevWeekOut > 0 && weekOut > 0) {
            val pct = ((weekOut - prevWeekOut).toDouble() / prevWeekOut * 100).toInt()
            val v = when {
                kotlin.math.abs(pct) < 1 -> "مثل هفته قبل"
                pct > 0 -> "${faNumS(pct)}٪ بیشتر از هفته قبل"
                else -> "${faNumS(-pct)}٪ کمتر از هفته قبل"
            }
            defs.add(
                MsgDef(
                    "report_week_cmp", "compare", 6, false,
                    v, "مقایسه هفته",
                    "۷ روز", false
                )
            )
        }
        if (prevMonthOut > 0 && monthOut > 0) {
            val pct = ((monthOut - prevMonthOut).toDouble() / prevMonthOut * 100).toInt()
            val v = when {
                kotlin.math.abs(pct) < 1 -> "مثل ماه قبل"
                pct > 0 -> "${faNumS(pct)}٪ بیشتر از ماه قبل"
                else -> "${faNumS(-pct)}٪ کمتر از ماه قبل"
            }
            defs.add(
                MsgDef(
                    "report_month_cmp", "compare", 6, false,
                    v, "مقایسه ماه",
                    "این ماه", false
                )
            )
        }

        // بزرگ‌ترین خرج
        val bigOut = monthOutTxs.maxByOrNull { it.amount }
        if (bigOut != null && monthOutTxs.size >= 3) {
            val amt = compactToman(bigOut.amount)
            val v = pickVariant(
                "report_biggest_out", dayOfYear,
                listOf(
                    "بزرگ‌ترین خرج: $amt",
                    "بزرگ‌ترین خرجت $amt"
                )
            )
            defs.add(
                MsgDef(
                    "report_biggest_out", "amount_big", 7, false,
                    v, "بزرگ‌ترین خرج",
                    "این ماه", false
                )
            )
        }

        // مانده تا سقف
        if (budget > 0 && monthOut < budget) {
            val remain = budget - monthOut
            val amt = compactToman(remain)
            val v = pickVariant(
                "report_budget_remain", dayOfYear,
                listOf(
                    "تا سقف $amt مونده",
                    "$amt تا سقف مونده"
                )
            )
            defs.add(
                MsgDef(
                    "report_budget_remain", "budget", 8, false,
                    v, "مانده تا سقف",
                    "این ماه", false
                )
            )
        }

        // پس‌انداز (فقط با درآمد در همین ماه)
        if (monthInTxs.isNotEmpty()) {
            val inSum = monthInTxs.sumOf { it.amount }
            val save = inSum - monthOut
            if (save > 0) {
                val amt = compactToman(save)
                val v = pickVariant(
                    "report_save_pos", dayOfYear,
                    listOf(
                        "مانده درآمد ماه $amt",
                        "درآمد ماه $amt بیشتره"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_save_pos", "save", 9, false,
                        v, "مانده درآمد ماه",
                        "این ماه", false
                    )
                )
            } else if (save < 0) {
                val v = pickVariant(
                    "report_save_neg", dayOfYear,
                    listOf(
                        "خرجت از درآمد بیشتره",
                        "خرج ماه از درآمد جلو زده"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_save_neg", "save", 9, false,
                        v, "خرج بیشتره",
                        "این ماه", false
                    )
                )
            }
        }

        // گزارش‌های پیچیده: نیازمند ≥ ۷ روز داده
        val last7Start = todayStart - 7 * 86400000L
        val last7 = outTxs.filter { it.ts >= last7Start }
        val daysWithData = outTxs.map { it.ts / 86400000L }.toSet().size
        if (daysWithData >= 7) {
            val dailyAvg = if (daysWithData > 0) outTxs.sumOf { it.amount } / daysWithData else 0L
            if (dailyAvg > 0) {
                val amt = compactToman(dailyAvg)
                val v = pickVariant(
                    "report_daily_avg", dayOfYear,
                    listOf(
                        "میانگین روزانه $amt",
                        "روزی $amt میانگین"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_daily_avg", "info", 10, false,
                        v, "میانگین روزانه",
                        "۷ روز", false
                    )
                )
            }

            val byDay = last7.groupBy { Jalali.fromMillis(it.ts).jd }
            val heaviest = byDay.maxByOrNull { it.value.sumOf { t -> t.amount } }
            if (heaviest != null) {
                val dayName = dayNameOfShamsiDate(heaviest.key, jd.jy, jd.jm)
                val v = pickVariant(
                    "report_heaviest_day", dayOfYear,
                    listOf(
                        "گران‌ترین روز: $dayName",
                        "بیشترین خرج روی $dayName"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_heaviest_day", "info", 11, false,
                        v, "گران‌ترین روز",
                        "۷ روز", false
                    )
                )
            }

            // ۳ روز پشت‌سرهم بدون خرج
            var gap = 0
            var d = todayStart
            while (d >= todayStart - 7 * 86400000L) {
                val has = outTxs.any { it.ts in d until d + 86400000L }
                if (!has) gap++ else break
                d -= 86400000L
            }
            if (gap >= 3) {
                val v = pickVariant(
                    "report_no_spend", dayOfYear,
                    listOf(
                        "${faNumS(gap)} روزه خرجی نداشتی",
                        "${faNumS(gap)} روز پشت‌سرهم بی‌خرج"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_no_spend", "info", 12, false,
                        v, "${faNumS(gap)} روز بی‌خرج",
                        "۷ روز", false
                    )
                )
            }
        }

        if (weekOutTxs.isEmpty()) {
            val v = pickVariant(
                "report_week_none", dayOfYear,
                listOf(
                    "این هفته خرجی ثبت نشده",
                    "این هفته خرجی نداری",
                    "هفته بدون خرج"
                )
            )
            defs.add(
                MsgDef(
                    "report_week_none", "amount", 13, false,
                    v, "این هفته خالی",
                    "۷ روز", false
                )
            )
            if (prevWeekOutTxs.isNotEmpty()) {
                val amt = compactToman(prevWeekOut)
                val v2 = pickVariant(
                    "report_week_prev", dayOfYear,
                    listOf(
                        "هفته قبل $amt بود",
                        "هفته قبل $amt خرج شد"
                    )
                )
                defs.add(
                    MsgDef(
                        "report_week_prev", "compare", 14, false,
                        v2, "هفته قبل",
                        "۷ روز", false
                    )
                )
            }
        }

        if (outTxs.isEmpty()) {
            val v = pickVariant(
                "report_no_data", dayOfYear,
                listOf(
                    "هنوز گزارشی نداریم",
                    "گزارشی برای نمایش نیست",
                    "داده‌ای برای گزارش نیست"
                )
            )
            defs.add(
                MsgDef(
                    "report_no_data", "info", 15, false,
                    v, "گزارشی نیست",
                    "خالی", false
                )
            )
            val v2 = pickVariant(
                "report_no_data2", dayOfYear,
                listOf(
                    "با چند تراکنش پر می‌شه",
                    "چند تراکنش ثبت کن"
                )
            )
            defs.add(
                MsgDef(
                    "report_no_data2", "hint_info", 15, false,
                    v2, "تراکنش ثبت کن",
                    "خالی", false
                )
            )
        }

        // چیپ پیش‌فرض
        val defaultChip = when {
            outTxs.isEmpty() -> "خالی"
            monthOutTxs.isNotEmpty() && weekOutTxs.isEmpty() -> "این ماه"
            else -> "۷ روز"
        }

        return buildTab(ctx, "report", "گزارش", "report", "report", defs, dayOfYear, defaultChip)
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
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(ctx, todayStart)

        val defs = ArrayList<MsgDef>()

        if (insts.isEmpty()) {
            val v = pickVariant(
                "loan_none", dayOfYear,
                listOf(
                    "قسطی ثبت نشده",
                    "هنوز قسطی نداریم",
                    "قسطی نیست"
                )
            )
            defs.add(
                MsgDef(
                    "loan_none", "inst", 16, false,
                    v, "قسطی نیست",
                    "خالی", false
                )
            )
            val v2 = pickVariant(
                "loan_none2", dayOfYear,
                listOf(
                    "از همین‌جا اضافه کن",
                    "قسط جدید اضافه کن"
                )
            )
            defs.add(
                MsgDef(
                    "loan_none2", "hint_inst", 16, false,
                    v2, "اضافه کن",
                    "خالی", false
                )
            )
            return buildTab(ctx, "loan", "اقساط", "loan", "loan", defs, dayOfYear, "خالی")
        }

        val sorted = insts.sortedBy { it.firstDueTs }
        val overdue = sorted.filter { it.firstDueTs < todayStart }
        val todayInsts = sorted.filter {
            it.firstDueTs >= todayStart && it.firstDueTs < todayStart + 86400000L
        }
        val tomorrowInsts = sorted.filter {
            it.firstDueTs >= todayStart + 86400000L && it.firstDueTs < todayStart + 2 * 86400000L
        }
        val soon = sorted.filter {
            val d = ((it.firstDueTs - todayStart) / 86400000L).toInt()
            d in 2..7
        }
        val mid = sorted.filter {
            val d = ((it.firstDueTs - todayStart) / 86400000L).toInt()
            d in 8..30
        }
        val far = sorted.filter {
            ((it.firstDueTs - todayStart) / 86400000L) > 30
        }

        if (overdue.isNotEmpty()) {
            if (overdue.size == 1) {
                val o = overdue.first()
                val days = ((todayStart - o.firstDueTs) / 86400000L).toInt()
                val prov = shortName(o.provider)
                defs.add(
                    MsgDef(
                        "loan_overdue", "inst", 1, true,
                        "قسط $prov ${faNumS(days)} روز دیرتر شده",
                        "${faNumS(days)} روز دیر شده",
                        "معوق", true
                    )
                )
            } else {
                defs.add(
                    MsgDef(
                        "loan_overdue_n", "inst", 1, true,
                        "${faNumS(overdue.size)} قسط معوق داری",
                        "${faNumS(overdue.size)} قسط معوق",
                        "معوق", true
                    )
                )
            }
        }

        if (todayInsts.isNotEmpty()) {
            if (todayInsts.size == 1) {
                val t = todayInsts.first()
                defs.add(
                    MsgDef(
                        "loan_today", "inst", 2, true,
                        "قسط ${shortName(t.provider)} امروز سررسیده",
                        "قسط امروز",
                        "امروز", true
                    )
                )
            } else {
                defs.add(
                    MsgDef(
                        "loan_same_day", "inst", 2, true,
                        "${faNumS(todayInsts.size)} قسط امروز داری",
                        "${faNumS(todayInsts.size)} قسط امروز",
                        "امروز", true
                    )
                )
            }
        }

        if (tomorrowInsts.isNotEmpty()) {
            val t = tomorrowInsts.first()
            defs.add(
                MsgDef(
                    "loan_tomorrow", "inst", 3, true,
                    "قسط ${shortName(t.provider)} فردا سررسیده",
                    "قسط فردا",
                    "فردا", true
                )
            )
        }

        val next = sorted.firstOrNull { it.firstDueTs >= todayStart }
        if (next != null) {
            val days = ((next.firstDueTs - todayStart) / 86400000L).toInt()
            val prov = shortName(next.provider)
            val amt = compactToman(next.instAmount)
            when {
                days in 0..7 && todayInsts.isEmpty() && tomorrowInsts.isEmpty() -> {
                    // قسط ۲ تا ۷ روز دیگر
                    val v = pickVariant(
                        "loan_next_soon", dayOfYear,
                        listOf(
                            "$prov $amt ${faNumS(days)} روز دیگر",
                            "قسط $prov ${faNumS(days)} روز دیگر"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "loan_next_soon", "inst", 5, false,
                            v, "قسط ${faNumS(days)} روز دیگر",
                            "${faNumS(days)} روز", false
                        )
                    )
                }
                days in 8..30 -> {
                    val v = pickVariant(
                        "loan_next_mid", dayOfYear,
                        listOf(
                            "قسط بعدی ${faNumS(days)} روز دیگر",
                            "${faNumS(days)} روز تا قسط بعدی"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "loan_next_mid", "inst", 6, false,
                            v, "${faNumS(days)} روز دیگر",
                            "${faNumS(days)} روز", false
                        )
                    )
                }
                days > 30 -> {
                    val dt = formatShamsiDate(next.firstDueTs)
                    val v = pickVariant(
                        "loan_next_date", dayOfYear,
                        listOf(
                            "قسط بعدی $dt",
                            "قسط بعدی $dt"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "loan_next_date", "inst", 7, false,
                            v, "قسط $dt",
                            "آزاد", false
                        )
                    )
                }
            }
        }

        // این ماه قسط ندارد (ولی قسط بعدی هست)
        val monthRange = shamsiMonthRange(ctx, todayStart)
        val thisMonthInsts = sorted.filter { it.firstDueTs in monthRange.first until monthRange.second }
        if (thisMonthInsts.isEmpty() && sorted.isNotEmpty()) {
            val v = pickVariant(
                "loan_no_this_month", dayOfYear,
                listOf(
                    "این ماه قسط نداری",
                    "این ماه بدون قسط"
                )
            )
            defs.add(
                MsgDef(
                    "loan_no_this_month", "inst", 8, false,
                    v, "این ماه آزاد",
                    "آزاد", false
                )
            )
        }

        // مجموع اقساط این ماه
        if (thisMonthInsts.isNotEmpty()) {
            val totalMonth = thisMonthInsts.sumOf { it.instAmount }
            val amt = compactToman(totalMonth)
            val v = pickVariant(
                "loan_month_total", dayOfYear,
                listOf(
                    "قسط این ماه $amt",
                    "مجموع اقساط ماه $amt"
                )
            )
            defs.add(
                MsgDef(
                    "loan_month_total", "amount", 9, false,
                    v, "قسط این ماه",
                    "${faNumS(((next.firstDueTs - todayStart) / 86400000L).toInt().coerceAtLeast(0))} روز",
                    false
                )
            )
        }

        // پرداخت‌شده‌ها
        val totalCount = insts.size
        val paidCount = 0 // اطلاعات پرداخت در ساختار فعلی نیست؛ از روی مبلغ ثابت
        // اگر ExtraDb.paid تابع داشت اینجا استفاده شود. فعلاً از نسبت paid/total صرف‌نظر می‌کنیم
        // و صرفاً درصد کلی را در صورت وجود محاسبه نمی‌کنیم.

        val totalRemain = insts.sumOf { it.instAmount }
        if (totalRemain > 0) {
            val amt = compactToman(totalRemain)
            val v = pickVariant(
                "loan_total_remain", dayOfYear,
                listOf(
                    "مانده کل $amt",
                    "$amt مونده",
                    "کل مانده: $amt"
                )
            )
            defs.add(
                MsgDef(
                    "loan_total_remain", "amount", 12, false,
                    v, "مانده کل",
                    "${faNumS(((next?.firstDueTs ?: todayStart) - todayStart).let { if (it > 0) (it / 86400000L).toInt() else 0 })} روز",
                    false
                )
            )
        }

        val lastInst = sorted.lastOrNull()
        if (lastInst != null) {
            val amt = compactToman(lastInst.instAmount)
            val prov = shortName(lastInst.provider)
            val v = pickVariant(
                "loan_last_remain", dayOfYear,
                listOf(
                    "آخرین قسط $prov مونده",
                    "آخرین قسط: $prov"
                )
            )
            defs.add(
                MsgDef(
                    "loan_last_remain", "inst", 13, false,
                    v, "آخرین قسط",
                    "${faNumS(((next?.firstDueTs ?: todayStart) - todayStart).let { if (it > 0) (it / 86400000L).toInt() else 0 })} روز",
                    false
                )
            )
        }

        if (sorted.isNotEmpty() && overdue.isEmpty() && todayInsts.isEmpty()) {
            val defaultChip = when {
                tomorrowInsts.isNotEmpty() -> "فردا"
                next != null -> {
                    val d = ((next.firstDueTs - todayStart) / 86400000L).toInt()
                    if (d in 2..30) "${faNumS(d)} روز" else "آزاد"
                }
                else -> "تمام"
            }
            return buildTab(ctx, "loan", "اقساط", "loan", "loan", defs, dayOfYear, defaultChip)
        }

        val chipDefault = when {
            overdue.isNotEmpty() -> "معوق"
            todayInsts.isNotEmpty() -> "امروز"
            tomorrowInsts.isNotEmpty() -> "فردا"
            next != null -> {
                val d = ((next.firstDueTs - todayStart) / 86400000L).toInt()
                if (d in 2..30) "${faNumS(d)} روز" else "آزاد"
            }
            else -> "تمام"
        }
        return buildTab(ctx, "loan", "اقساط", "loan", "loan", defs, dayOfYear, chipDefault)
    }

    fun me(ctx: Context): NavTab {
        val accs = Repo.accounts(ctx)
        val todayStart = Jalali.todayStart()
        val dayOfYear = dayOfYearShamsi(ctx, todayStart)
        val jd = Jalali.fromMillis(todayStart)

        val defs = ArrayList<MsgDef>()

        val hasSmsPerm = ctx.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasSmsPerm) {
            defs.add(
                MsgDef(
                    "me_perm_sms_off", "perm", 1, true,
                    "دسترسی پیامک قطع است", "پیامک قطع",
                    "مجوز", true
                )
            )
            defs.add(
                MsgDef(
                    "me_perm_sms_off2", "hint_perm", 1, true,
                    "تراکنش‌ها ثبت نمی‌شن", "ثبت نمی‌شن",
                    "مجوز", true
                )
            )
        }

        val budget = ExtraDb.budget(ctx, jd.jy * 100 + jd.jm)
        val monthRange = shamsiMonthRange(ctx, todayStart)
        val monthOut = Repo.txs(ctx, 400)
            .filter { it.status == "saved" && it.type == "out" && it.ts in monthRange.first until monthRange.second }
            .sumOf { it.amount }

        if (budget > 0) {
            val pct = ((monthOut * 100.0) / budget).toInt()
            if (pct > 100) {
                defs.add(
                    MsgDef(
                        "me_over_budget", "budget", 4, true,
                        "خرجت از سقف ماه گذشته", "سقف رد شد",
                        "${faNumS(pct)}٪", true
                    )
                )
            } else if (pct >= 80) {
                val v = pickVariant(
                    "me_budget_80", dayOfYear,
                    listOf(
                        "به سقف ماه نزدیکی",
                        "داری به سقف می‌رسی"
                    )
                )
                defs.add(
                    MsgDef(
                        "me_budget_80", "budget", 5, false,
                        v, "نزدیک سقف",
                        "بودجه ${faNumS(pct)}٪", false
                    )
                )
            } else if (pct >= 50) {
                val v = pickVariant(
                    "me_budget_50", dayOfYear,
                    listOf(
                        "بودجه ماه ${faNumS(pct)}٪ مصرف شد",
                        "${faNumS(pct)}٪ از بودجه رفته"
                    )
                )
                defs.add(
                    MsgDef(
                        "me_budget_50", "budget", 6, false,
                        v, "${faNumS(pct)}٪ بودجه",
                        "بودجه ${faNumS(pct)}٪", false
                    )
                )
            } else {
                val v = pickVariant(
                    "me_budget_under50", dayOfYear,
                    listOf(
                        "بودجه ماه ${faNumS(pct)}٪ مصرف شد",
                        "${faNumS(pct)}٪ از بودجه رفته"
                    )
                )
                defs.add(
                    MsgDef(
                        "me_budget_under50", "budget", 7, false,
                        v, "${faNumS(pct)}٪ بودجه",
                        "بودجه ${faNumS(pct)}٪", false
                    )
                )
            }

            // مانده روزانه تا آخر ماه
            val remain = budget - monthOut
            if (remain > 0) {
                val totalDays = ((monthRange.second - monthRange.first) / 86400000L).toInt().coerceAtLeast(1)
                val passedDays = ((todayStart - monthRange.first) / 86400000L).toInt().coerceAtLeast(0)
                val leftDays = (totalDays - passedDays).coerceAtLeast(1)
                val daily = remain / leftDays
                if (daily > 0) {
                    val amt = compactToman(daily)
                    val v = pickVariant(
                        "me_budget_remain", dayOfYear,
                        listOf(
                            "روزی $amt مونده",
                            "تا آخر ماه روزی $amt"
                        )
                    )
                    defs.add(
                        MsgDef(
                            "me_budget_remain", "budget", 8, false,
                            v, "روزی $amt",
                            "بودجه ${faNumS(pct)}٪", false
                        )
                    )
                }
            }
        } else {
            val v = pickVariant(
                "me_budget_none", dayOfYear,
                listOf(
                    "سقف ماهانه تنظیم نشده",
                    "سقف ماه نداری"
                )
            )
            defs.add(
                MsgDef(
                    "me_budget_none", "budget", 9, false,
                    v, "سقف نداری",
                    "بدون سقف", false
                )
            )
        }

        if (hasSmsPerm) {
            val v = pickVariant(
                "me_perm_ok", dayOfYear,
                listOf(
                    "مجوز پیامک فعال است",
                    "دسترسی پیامک برقراره",
                    "پیامک‌ها فعاله"
                )
            )
            defs.add(
                MsgDef(
                    "me_perm_ok", "perm_ok", 10, false,
                    v, "مجوز فعال",
                    "بودجه ۰٪", false
                )
            )
        }

        if (accs.isEmpty()) {
            val v = pickVariant(
                "me_no_bank", dayOfYear,
                listOf(
                    "هنوز بانکی اضافه نشده",
                    "بانکی اضافه نکردی",
                    "اولین بانکت رو اضافه کن"
                )
            )
            defs.add(
                MsgDef(
                    "me_no_bank", "bank", 11, false,
                    v, "بانک اضافه کن",
                    "بانک", false
                )
            )
        } else {
            val n = faNumS(accs.size)
            val v = pickVariant(
                "me_bank_count", dayOfYear,
                listOf(
                    "$n حساب متصل شده",
                    "$n بانک وصل شده"
                )
            )
            defs.add(
                MsgDef(
                    "me_bank_count", "bank", 12, false,
                    v, "$n حساب",
                    "بانک", false
                )
            )
        }

        // tools: فقط اگر در بیلد وجود داشته باشد
        val hasTestTools = try {
            val cls = Class.forName("app.pool.money.BuildConfig")
            val f = cls.getField("DEBUG")
            f.getBoolean(null)
        } catch (_: Throwable) {
            false
        }
        if (hasTestTools) {
            val v = pickVariant(
                "me_tools", dayOfYear,
                listOf(
                    "ابزار تست در دسترس است",
                    "ابزار تست فعاله",
                    "ابزار تست هست"
                )
            )
            defs.add(
                MsgDef(
                    "me_tools", "info", 13, false,
                    v, "ابزار تست",
                    "بودجه ۰٪", false
                )
            )
        }

        // چیپ پیش‌فرض
        val pct = if (budget > 0) ((monthOut * 100.0) / budget).toInt() else 0
        val defaultChip = when {
            budget <= 0 -> "بدون سقف"
            pct > 100 -> "${faNumS(pct)}٪"
            else -> "بودجه ${faNumS(pct)}٪"
        }

        return buildTab(ctx, "me", "من", "me", "me", defs, dayOfYear, defaultChip)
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
