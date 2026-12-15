package app.pool.money

import android.app.AlertDialog
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout

internal fun MainActivity.buildReport(c: LinearLayout) {
    val jd = Jalali.today()
    val head = LinearLayout(this)
    head.orientation = LinearLayout.HORIZONTAL
    head.gravity = Gravity.CENTER_VERTICAL
    val tCol = LinearLayout(this)
    tCol.orientation = LinearLayout.VERTICAL
    tCol.addView(tv("گزارش", 20f, NC.WHITE, true))
    tCol.addView(tv("REPORT", 10f, NC.MUTED))
    head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    val flt = IconView(this).apply { kind = "filter"; color = NC.WHITE; boxed = true }
    flt.setOnClickListener {
        val accs = Repo.accounts(this@MainActivity)
        val names = arrayOf("همه حساب‌ها") + accs.map { it.name }.toTypedArray()
        AlertDialog.Builder(this@MainActivity)
            .setTitle("فیلتر حساب")
            .setItems(names) { _, i ->
                reportAccFilter = if (i == 0) null else accs[i - 1].id
                refresh()
            }.show()
    }
    head.addView(flt, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))
    c.addView(head)

    val segWrap = LinearLayout(this)
    segWrap.orientation = LinearLayout.HORIZONTAL
    segWrap.background = roundBg(NC.CARD, NC.STROKE, 14)
    segWrap.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4))
    for (m in listOf("هفته", "ماه", "سال")) {
        val active = reportMode == m
        val b = tv(m, 12f, if (active) Color.BLACK else NC.MUTED, active).apply {
            gravity = Gravity.CENTER
            if (active) background = roundBg(Color.WHITE, 0, 10)
            setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
            setOnClickListener { reportMode = m; refresh() }
        }
        segWrap.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    val lpSeg = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    lpSeg.topMargin = dp(this, 12); lpSeg.bottomMargin = dp(this, 10)
    c.addView(segWrap, lpSeg)

    val dim = Jalali.daysInMonth(jd.jy, jd.jm)
    val (lo, hi) = when (reportMode) {
        "هفته" -> Pair(System.currentTimeMillis() - 7 * 86400000L, System.currentTimeMillis())
        "سال" -> Pair(
            Jalali.toMillis(jd.jy, 1, 1),
            Jalali.toMillis(jd.jy, 12, Jalali.daysInMonth(jd.jy, 12), 23, 59) + 59999
        )
        else -> Pair(
            Jalali.toMillis(jd.jy, jd.jm, 1),
            Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
        )
    }

    val accs = Repo.accounts(this)
    val filteredAcc = reportAccFilter?.let { listOf(it) }
    val (inc, exp) = Repo.totals(this, lo, hi, filteredAcc)
    val txs = Repo.txs(this, 500).filter { t ->
        t.status == "saved" && t.ts in lo..hi &&
            (reportAccFilter == null || t.accountId == reportAccFilter)
    }

    val chips = LinearLayout(this)
    chips.orientation = LinearLayout.HORIZONTAL
    chips.addView(tv("${Jalali.monthName(jd.jm)} ${jd.jy}", 11f, NC.WHITE).apply {
        background = roundBg(NC.CARD2, NC.STROKE, 10)
        setPadding(dp(this@MainActivity, 8), dp(this@MainActivity, 5), dp(this@MainActivity, 8), dp(this@MainActivity, 5))
    })
    if (reportAccFilter != null) {
        val an = accs.firstOrNull { it.id == reportAccFilter }?.name ?: "حساب"
        chips.addView(tv("فقط $an ×", 11f, NC.WHITE).apply {
            background = roundBg(NC.CARD2, NC.STROKE, 10)
            setPadding(dp(this@MainActivity, 8), dp(this@MainActivity, 5), dp(this@MainActivity, 8), dp(this@MainActivity, 5))
            setOnClickListener { reportAccFilter = null; refresh() }
        })
    }
    chips.addView(tv("  ${txs.size} تراکنش", 11f, NC.MUTED))
    c.addView(chips)

    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    val cardInc = reportStatCard("درآمد (فیلتر)", inc)
    val cardExp = reportStatCard("خرج (فیلتر)", exp)
    val lpL = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    lpL.leftMargin = dp(this, 5); lpL.topMargin = dp(this, 10); lpL.bottomMargin = dp(this, 10)
    val lpR = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    lpR.rightMargin = dp(this, 5); lpR.topMargin = dp(this, 10); lpR.bottomMargin = dp(this, 10)
    row.addView(cardInc, lpL)
    row.addView(cardExp, lpR)
    c.addView(row)

    val group = txs.filter { it.type == "out" }.groupBy { t ->
        accs.firstOrNull { a -> a.id == t.accountId }?.name ?: "سایر"
    }
    val totalOut = group.values.flatten().sumOf { it.amount }.coerceAtLeast(1L)
    for ((name, list) in group) {
        val sum = list.sumOf { it.amount }
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = roundBg(NC.CARD, NC.STROKE, 16)
        box.setPadding(dp(this, 14), dp(this, 10), dp(this, 14), dp(this, 10))
        val tr = LinearLayout(this)
        tr.orientation = LinearLayout.HORIZONTAL
        tr.addView(tv(name, 13f, NC.WHITE, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tr.addView(tv(Money.fmt(sum), 13f, NC.WHITE))
        box.addView(tr)
        val bars = SegBarView(this).apply {
            count = 10; active = ((sum * 10) / totalOut).toInt().coerceIn(1, 10)
        }
        val lpB = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 6))
        lpB.topMargin = dp(this, 8)
        box.addView(bars, lpB)
        val lpBox = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpBox.bottomMargin = dp(this, 8)
        c.addView(box, lpBox)
    }
}
