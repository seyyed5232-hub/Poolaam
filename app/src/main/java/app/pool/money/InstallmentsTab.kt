package app.pool.money

import android.graphics.Color
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout

internal fun MainActivity.buildInstallments(c: LinearLayout) {
    val jd = Jalali.today()
    val dim = Jalali.daysInMonth(jd.jy, jd.jm)

    val head = LinearLayout(this)
    head.orientation = LinearLayout.HORIZONTAL
    head.gravity = Gravity.CENTER_VERTICAL

    val plus = IconView(this).apply { kind = "plus"; color = Color.BLACK }
    val plusWrap = FrameLayout(this).apply {
        background = roundBg(Color.WHITE, 0, 12)
        setOnClickListener { addInstDialog() }
        addView(plus, FrameLayout.LayoutParams(dp(this@MainActivity, 22), dp(this@MainActivity, 22), Gravity.CENTER))
    }
    head.addView(plusWrap, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))

    val tCol = LinearLayout(this)
    tCol.orientation = LinearLayout.VERTICAL
    tCol.gravity = Gravity.END
    tCol.addView(tv("اقساط و بدهی", 20f, NC.WHITE, true))
    tCol.addView(tv("INSTALLMENTS", 10f, NC.MUTED))
    head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    c.addView(head)

    val insts = ExtraDb.insts(this)
    val remainingTotal = insts.sumOf { (it.totalCount - it.paidCount) * it.instAmount }
    val dueSoon = insts.filter { it.firstDueTs <= System.currentTimeMillis() + 7 * 86400000L }.sumOf { it.instAmount }

    val rowTop = LinearLayout(this)
    rowTop.orientation = LinearLayout.HORIZONTAL
    val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    lp1.topMargin = dp(this, 12); lp1.leftMargin = dp(this, 5)
    val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    lp2.topMargin = dp(this, 12); lp2.rightMargin = dp(this, 5)
    rowTop.addView(reportStatCard("تا آخر ماه (DUE)", dueSoon), lp1)
    rowTop.addView(reportStatCard("کل باقی‌مانده (DEBT)", remainingTotal), lp2)
    c.addView(rowTop)

    val calBox = LinearLayout(this)
    calBox.orientation = LinearLayout.VERTICAL
    calBox.background = roundBg(NC.CARD, NC.STROKE, 18)
    calBox.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))
    calBox.addView(tv("CALENDAR · سررسیدهای ${Jalali.monthName(jd.jm)}", 10f, NC.MUTED))
    val calBar = SegBarView(this).apply {
        count = dim
        active = jd.jd
        redSet = (1 until jd.jd).toSet()
        whiteSet = setOf(jd.jd - 1)
    }
    val lpCal = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 10))
    lpCal.topMargin = dp(this, 10)
    calBox.addView(calBar, lpCal)
    val calFoot = LinearLayout(this)
    calFoot.orientation = LinearLayout.HORIZONTAL
    calFoot.addView(tv("1", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    calFoot.addView(tv("امروز ${jd.jd}", 10f, NC.WHITE))
    calFoot.addView(tv("$dim", 10f, NC.MUTED).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    calBox.addView(calFoot)
    val lpCalBox = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    lpCalBox.topMargin = dp(this, 10); lpCalBox.bottomMargin = dp(this, 10)
    c.addView(calBox, lpCalBox)

    if (insts.isEmpty()) {
        val seedBtn = tv("بارگذاری اقساط نمونه (اسنپی، دیجی‌پی، تارا)", 13f, NC.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = roundBg(NC.CARD2, NC.STROKE, 14)
            setPadding(0, dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12))
            setOnClickListener { ExtraDb.seedDemo(this@MainActivity); refresh() }
        }
        c.addView(seedBtn)
    } else {
        for (ins in insts) {
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            box.background = roundBg(NC.CARD, NC.STROKE, 18)
            box.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))

            val tr = LinearLayout(this)
            tr.orientation = LinearLayout.HORIZONTAL
            tr.gravity = Gravity.CENTER_VERTICAL
            val titleCol = LinearLayout(this)
            titleCol.orientation = LinearLayout.VERTICAL
            titleCol.addView(tv(ins.provider, 15f, NC.WHITE, true))
            titleCol.addView(tv("${ins.title} · ${Jalali.formatShort(ins.firstDueTs)}", 11f, NC.MUTED))
            tr.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val badge = tv(ins.provider.take(1), 12f, NC.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = roundBg(NC.CARD2, NC.STROKE, 10)
            }
            tr.addView(badge, LinearLayout.LayoutParams(dp(this, 34), dp(this, 34)))
            box.addView(tr)

            val amtRow = LinearLayout(this)
            amtRow.orientation = LinearLayout.HORIZONTAL
            amtRow.setPadding(0, dp(this, 8), 0, 0)
            amtRow.addView(tv(Money.fmt(ins.instAmount), 18f, NC.WHITE, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val rem = (ins.totalCount - ins.paidCount) * ins.instAmount
            amtRow.addView(tv("${ins.paidCount} از ${ins.totalCount} · باقی ${Money.fmt(rem)}", 11f, NC.MUTED))
            box.addView(amtRow)

            val seg = SegBarView(this).apply {
                count = ins.totalCount
                active = ins.paidCount
            }
            val lpS = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 7))
            lpS.topMargin = dp(this, 8)
            box.addView(seg, lpS)

            val payBtn = tv("پرداخت شد", 12f, NC.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = roundBg(NC.CARD2, NC.STROKE, 12)
                setPadding(dp(this@MainActivity, 16), dp(this@MainActivity, 7), dp(this@MainActivity, 16), dp(this@MainActivity, 7))
                setOnClickListener { ExtraDb.payInst(this@MainActivity, ins.id); refresh() }
            }
            val lpPay = LinearLayout.LayoutParams(dp(this, 100), LinearLayout.LayoutParams.WRAP_CONTENT)
            lpPay.topMargin = dp(this, 10)
            box.addView(payBtn, lpPay)

            val lpBox = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lpBox.bottomMargin = dp(this, 10)
            c.addView(box, lpBox)
        }
    }

    val people = ExtraDb.people(this)
    if (people.isNotEmpty()) {
        val pBox = LinearLayout(this)
        pBox.orientation = LinearLayout.VERTICAL
        pBox.background = roundBg(NC.CARD, NC.STROKE, 18)
        pBox.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))
        pBox.addView(tv("PEOPLE · بدهی و طلب شخصی", 10f, NC.MUTED))
        for (p in people) {
            val pr = LinearLayout(this)
            pr.orientation = LinearLayout.HORIZONTAL
            pr.setPadding(0, dp(this, 10), 0, dp(this, 10))
            pr.addView(tv(p.name, 14f, NC.WHITE, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val sign = if (p.amount >= 0) "+" else "-"
            pr.addView(tv(sign + Money.fmt(Math.abs(p.amount)), 14f, if (p.amount >= 0) NC.WHITE else NC.RED))
            pBox.addView(pr)
        }
        c.addView(pBox)
    }
}
