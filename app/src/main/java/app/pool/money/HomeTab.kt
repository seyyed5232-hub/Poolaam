package app.pool.money

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

private var heroPageState = 0
private var smsCatState = "خوراکی"

private class TimelineRailView(c: android.content.Context) : View(c) {
    var isFirst = false
    var isLast = false
    var activeColor = NC.WHITE

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            strokeWidth = dp(context, 1).toFloat().coerceAtLeast(1f)
        }
        if (!isFirst) canvas.drawLine(cx, 0f, cx, cy, linePaint)
        if (!isLast) canvas.drawLine(cx, cy, cx, height.toFloat(), linePaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activeColor
            style = Paint.Style.STROKE
            strokeWidth = dp(context, 2).toFloat().coerceAtLeast(2f)
        }
        canvas.drawCircle(cx, cy, dp(context, 4).toFloat().coerceAtLeast(4f), ringPaint)
    }
}

private class ProgressDotsView(c: android.content.Context) : View(c) {
    var total = 6
    var active = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (total <= 0) return
        val gap = dp(context, 5).toFloat()
        val r = dp(context, 3).toFloat().coerceAtLeast(2.5f)
        val totalW = total * (r * 2) + (total - 1) * gap
        var x = (width - totalW) / 2f + r
        val cy = height / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until total) {
            p.color = if (i < active) NC.WHITE else Color.parseColor("#333333")
            canvas.drawCircle(x, cy, r, p)
            x += r * 2 + gap
        }
    }
}

internal fun MainActivity.buildHome(c: LinearLayout) {
    val act = this
    val jd = Jalali.today()
    val dim = Jalali.daysInMonth(jd.jy, jd.jm)
    val now = System.currentTimeMillis()
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour < 12 -> "صبح بخیر"
        hour < 18 -> "عصر بخیر"
        else -> "شب بخیر"
    }

    val topWrap = FrameLayout(this)
    val dotBg = DottedBgView(this)
    topWrap.addView(
        dotBg,
        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(act, 230))
    )

    val topContent = LinearLayout(this)
    topContent.orientation = LinearLayout.VERTICAL
    topContent.layoutDirection = View.LAYOUT_DIRECTION_RTL
    topContent.setPadding(0, dp(act, 2), 0, 0)

    // Header: Date on right, search on left
    val header = LinearLayout(this)
    header.orientation = LinearLayout.HORIZONTAL
    header.gravity = Gravity.CENTER_VERTICAL

    val dateCol = LinearLayout(this)
    dateCol.orientation = LinearLayout.VERTICAL
    dateCol.gravity = Gravity.RIGHT
    val weekFa = Jalali.weekdayFa(now)
    dateCol.addView(txt("$weekFa ${jd.jd} ${Jalali.monthName(jd.jm)}", 14f, NC.MUTED, 400))
    dateCol.addView(txt(greeting, 24f, NC.WHITE, 300).apply {
        setPadding(0, dp(act, 2), 0, 0)
    })
    header.addView(
        dateCol,
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    )

    val searchTile = FrameLayout(this).apply {
        background = tileBg()
        setOnClickListener {
            tab = 3
            act.refresh(true)
            act.updateNav(true)
        }
    }
    val searchIc = IconView(this).apply {
        kind = "search"
        color = NC.WHITE
    }
    searchTile.addView(
        searchIc,
        FrameLayout.LayoutParams(dp(act, 22), dp(act, 22), Gravity.CENTER)
    )
    header.addView(searchTile, LinearLayout.LayoutParams(dp(act, 44), dp(act, 44)))
    topContent.addView(header)

    // Data
    val txs = Repo.txs(this, 400)
    val accounts = Repo.accounts(this)
    val accBal = LinkedHashMap<Long, Long>()
    for (a in accounts) {
        val latest = txs.firstOrNull { it.accountId == a.id && it.balance != null }?.balance
        val bal: Long = latest ?: txs.filter { it.accountId == a.id && it.status == "saved" }
            .sumOf { if (it.type == "in") it.amount else -it.amount }
        accBal[a.id] = bal
    }
    val totalBal = accBal.values.sum()

    val todayLo = Jalali.todayStart()
    val todayHi = todayLo + 86400000L - 1
    val (_, todayExp) = Repo.totals(this, todayLo, todayHi, null)
    val monthLo = Jalali.toMillis(jd.jy, jd.jm, 1)
    val monthHi = Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
    val (_, monthExp) = Repo.totals(this, monthLo, monthHi, null)
    val bLimit = ExtraDb.budget(this, jd.jy * 100 + jd.jm)
    val pct = if (bLimit > 0) ((monthExp * 100) / bLimit).toInt() else 0
    val daysLeft = (dim - jd.jd).coerceAtLeast(0)
    val avgDaily = monthExp / jd.jd.coerceAtLeast(1)

    // Hero swipeable
    val screenW = resources.displayMetrics.widthPixels - dp(act, 36)
    val hScroll = HorizontalScrollView(this)
    hScroll.isHorizontalScrollBarEnabled = false
    hScroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
    hScroll.overScrollMode = View.OVER_SCROLL_NEVER

    val pagesRow = LinearLayout(this)
    pagesRow.orientation = LinearLayout.HORIZONTAL
    pagesRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    fun heroPage(
        line1: String,
        big: String,
        line2: String,
        sub: String
    ): LinearLayout {
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(act, 10), dp(act, 14), dp(act, 10), dp(act, 6))

        box.addView(txt(line1, 16f, NC.MUTED, 300))
        box.addView(hero(big, 46f, NC.WHITE).apply {
            setPadding(0, dp(act, 4), 0, dp(act, 2))
        })
        box.addView(txt(line2, 16f, NC.WHITE, 300))
        box.addView(txt(sub, 13f, NC.MUTED, 400).apply {
            setPadding(0, dp(act, 6), 0, 0)
        })
        return box
    }

    val p0 = heroPage(
        "الان توی کیفت",
        Money.fmt(totalBal),
        "تومان داری",
        "${accounts.size} حساب"
    )
    val p1 = heroPage(
        "امروز تا حالا",
        Money.fmt(todayExp),
        "تومان خرج کردی",
        "معمولا روزی ${Money.fmt(avgDaily)} خرج می‌کنی"
    )
    val p2 = heroPage(
        "این ماه",
        Money.fmt(monthExp),
        "تومان خرج کردی",
        "$pct% از بودجه · $daysLeft روز مونده"
    )

    for (p in listOf(p0, p1, p2)) {
        pagesRow.addView(
            p,
            LinearLayout.LayoutParams(screenW, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
    }
    hScroll.addView(pagesRow)
    topContent.addView(
        hScroll,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 146)).apply {
            topMargin = dp(act, 10)
        }
    )

    // Page indicator
    val dotsRow = LinearLayout(this)
    dotsRow.orientation = LinearLayout.HORIZONTAL
    dotsRow.gravity = Gravity.CENTER
    for (i in 0..2) {
        val d = View(this)
        val lp = LinearLayout.LayoutParams(
            dp(act, if (i == heroPageState) 18 else 4),
            dp(act, 4)
        ).apply {
            leftMargin = dp(act, 3)
            rightMargin = dp(act, 3)
        }
        d.background = roundBg(if (i == heroPageState) NC.WHITE else Color.parseColor("#333333"), 0, 2)
        d.setOnClickListener {
            heroPageState = i
            hScroll.smoothScrollTo(i * screenW, 0)
            for (j in 0..2) {
                val v = dotsRow.getChildAt(j) ?: continue
                val params = v.layoutParams as LinearLayout.LayoutParams
                params.width = dp(act, if (j == heroPageState) 18 else 4)
                v.layoutParams = params
                v.background = roundBg(if (j == heroPageState) NC.WHITE else Color.parseColor("#333333"), 0, 2)
            }
        }
        dotsRow.addView(d, lp)
    }

    hScroll.setOnScrollChangeListener { _, scrollX, _, _, _ ->
        val page = Math.round(scrollX.toFloat() / screenW.toFloat()).coerceIn(0, 2)
        if (page != heroPageState) {
            heroPageState = page
            for (j in 0..2) {
                val v = dotsRow.getChildAt(j) ?: continue
                val params = v.layoutParams as LinearLayout.LayoutParams
                params.width = dp(act, if (j == heroPageState) 18 else 4)
                v.layoutParams = params
                v.background = roundBg(if (j == heroPageState) NC.WHITE else Color.parseColor("#333333"), 0, 2)
            }
        }
    }

    topContent.addView(
        dotsRow,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 12))
    )

    topWrap.addView(
        topContent,
        FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
    )
    c.addView(topWrap)

    // Pending SMS card (RTL aligned)
    val pending = txs.firstOrNull { it.status == "pending" }
    if (pending != null) {
        val accName = accounts.firstOrNull { it.id == pending.accountId }?.name ?: "بانک"
        val smsCard = LinearLayout(this)
        smsCard.orientation = LinearLayout.VERTICAL
        smsCard.layoutDirection = View.LAYOUT_DIRECTION_RTL
        smsCard.background = cardBg()
        smsCard.setPadding(dp(act, 16), dp(act, 14), dp(act, 16), dp(act, 14))

        val smsTop = LinearLayout(this)
        smsTop.orientation = LinearLayout.HORIZONTAL
        smsTop.gravity = Gravity.CENTER_VERTICAL
        val redDot = View(this)
        redDot.background = roundBg(NC.RED, 0, 4)
        smsTop.addView(redDot, LinearLayout.LayoutParams(dp(act, 7), dp(act, 7)))
        smsTop.addView(
            txt("پیامک جدید از $accName", 13f, NC.MUTED, 400).apply {
                setPadding(dp(act, 8), 0, 0, 0)
            }
        )
        smsCard.addView(smsTop)

        val amtRow = LinearLayout(this)
        amtRow.orientation = LinearLayout.HORIZONTAL
        amtRow.gravity = Gravity.CENTER_VERTICAL
        amtRow.setPadding(0, dp(act, 10), 0, dp(act, 8))

        val sign = if (pending.type == "in") "+" else "-"
        amtRow.addView(mono("$sign${Money.fmt(pending.amount)}", 26f, NC.WHITE, false))
        val balText = if (pending.balance != null) "مانده ${Money.fmt(pending.balance)}" else ""
        amtRow.addView(
            txt(balText, 12f, NC.MUTED, 400).apply {
                gravity = Gravity.LEFT
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(act, 8)
                }
            }
        )
        smsCard.addView(amtRow)

        val chipsRow = LinearLayout(this)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.gravity = Gravity.CENTER_VERTICAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val cats = listOf("خوراکی", "حمل‌ونقل", "خانه")
        for (cat in cats) {
            val selected = (smsCatState == cat)
            val chip = txt(cat, 12f, if (selected) Color.BLACK else NC.WHITE, 500).apply {
                isSingleLine = true
                gravity = Gravity.CENTER
                background = chipBg(selected)
                setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6))
                setOnClickListener {
                    smsCatState = cat
                    act.refresh(false)
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(act, 6) }
            chipsRow.addView(chip, lp)
        }

        val regBtn = txt("ثبت", 13f, Color.BLACK, 500).apply {
            isSingleLine = true
            gravity = Gravity.CENTER
            background = roundBg(NC.WHITE, 0, 10)
            setPadding(dp(act, 22), dp(act, 8), dp(act, 22), dp(act, 8))
            setOnClickListener {
                Repo.setSaved(act, pending.id)
                if (pending.note.isBlank()) {
                    val db = Db.get(act).writableDatabase
                    val cv = android.content.ContentValues().apply {
                        put("note", smsCatState)
                    }
                    db.update("tx", cv, "id=?", arrayOf(pending.id.toString()))
                }
                Notifier.cancel(act, pending.id)
                act.refresh(true)
            }
        }
        val btnLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(act, 12) }
        chipsRow.addView(regBtn, btnLp)
        smsCard.addView(chipsRow)

        val lpSms = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) }
        c.addView(smsCard, lpSms)
    }

    // Next installment card (RTL match)
    val insts = ExtraDb.insts(this)
    val nextInst = insts.firstOrNull()
    if (nextInst != null) {
        val insCard = LinearLayout(this)
        insCard.orientation = LinearLayout.HORIZONTAL
        insCard.gravity = Gravity.CENTER_VERTICAL
        insCard.layoutDirection = View.LAYOUT_DIRECTION_RTL
        insCard.background = cardBg()
        insCard.setPadding(dp(act, 16), dp(act, 14), dp(act, 16), dp(act, 14))
        insCard.setOnClickListener {
            tab = 2
            act.refresh(true)
            act.updateNav(true)
        }

        val insInfo = LinearLayout(this)
        insInfo.orientation = LinearLayout.VERTICAL
        insInfo.layoutDirection = View.LAYOUT_DIRECTION_RTL
        insInfo.addView(txt("قسط بعدی", 13f, NC.MUTED, 400))
        insInfo.addView(
            txt("${nextInst.provider} · ${Money.fmt(nextInst.instAmount)}", 16f, NC.WHITE, 500).apply {
                setPadding(0, dp(act, 4), 0, 0)
            }
        )
        insCard.addView(
            insInfo,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val dueDays = ((nextInst.firstDueTs - Jalali.todayStart()) / 86400000L).toInt()
        val daysCol = LinearLayout(this)
        daysCol.orientation = LinearLayout.VERTICAL
        daysCol.gravity = Gravity.LEFT
        val dueLabel = if (dueDays <= 0) "امروز" else "$dueDays روز دیگر"
        daysCol.addView(
            txt(dueLabel, 13f, if (dueDays <= 3) NC.RED else NC.MUTED, 500)
        )
        val dots = ProgressDotsView(this).apply {
            total = nextInst.totalCount
            active = nextInst.paidCount
        }
        val lpDots = LinearLayout.LayoutParams(dp(act, 70), dp(act, 14)).apply {
            topMargin = dp(act, 10)
        }
        daysCol.addView(dots, lpDots)
        insCard.addView(daysCol)

        val lpIns = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 18) }
        c.addView(insCard, lpIns)
    }

    // Timeline of transactions (no balance in home, exact RTL)
    val savedTxs = txs.filter { it.status == "saved" }
    if (savedTxs.isEmpty()) {
        c.addView(
            txt("هنوز تراکنشی ثبت نشده. از تب «کیف» داده نمونه یا پیامک تست بزن.", 13f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 16), 0, dp(act, 16))
            }
        )
        return
    }

    val grouped = savedTxs.groupBy { t ->
        val d = Jalali.fromMillis(t.ts)
        val startOfDay = Jalali.toMillis(d.jy, d.jm, d.jd)
        val today = Jalali.todayStart()
        when (startOfDay) {
            today -> "امروز"
            today - 86400000L -> "دیروز"
            else -> "${d.jd} ${Jalali.monthName(d.jm)}"
        }
    }

    for ((dayTitle, list) in grouped) {
        c.addView(
            txt(dayTitle, 14f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 8), 0, dp(act, 10))
            }
        )
        val dayBox = LinearLayout(this)
        dayBox.orientation = LinearLayout.VERTICAL
        dayBox.layoutDirection = View.LAYOUT_DIRECTION_RTL

        for ((idx, t) in list.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            row.setPadding(0, dp(act, 8), 0, dp(act, 8))

            // Rail is on the RIGHT in RTL layout
            val rail = TimelineRailView(this).apply {
                isFirst = (idx == 0)
                isLast = (idx == list.size - 1)
                activeColor = if (t.type == "in") NC.WHITE else NC.MUTED
            }
            row.addView(
                rail,
                LinearLayout.LayoutParams(dp(act, 22), dp(act, 50))
            )

            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.layoutDirection = View.LAYOUT_DIRECTION_RTL
            info.setPadding(dp(act, 4), 0, dp(act, 8), 0)

            val accName = accounts.firstOrNull { it.id == t.accountId }?.name ?: "حساب"
            val title = when {
                t.note.isNotBlank() && t.note.contains("·") && t.note.contains("،") -> {
                    val parts = t.note.split("·").map { it.trim() }
                    val cat = parts.firstOrNull() ?: "خرید"
                    val items = parts.getOrNull(1) ?: ""
                    val itemCount = items.split("،").size
                    if (itemCount > 2) "$cat · ${items.split("،").take(2).joinToString("، ")} و ${itemCount - 2} مورد دیگه"
                    else t.note
                }
                t.note.isNotBlank() -> t.note
                t.groupId != null -> "انتقال · $accName"
                t.type == "in" -> "واریز"
                else -> accName
            }
            info.addView(txt(title, 16f, NC.WHITE, 500))

            val subParts = ArrayList<String>()
            if (t.note.isNotBlank() && t.note.contains("·")) {
                subParts.add(t.note.split("·").first().trim())
            } else if (t.type == "in") {
                subParts.add("درآمد")
            } else {
                subParts.add(accName)
            }
            subParts.add(Jalali.formatTime(t.ts))
            info.addView(txt(subParts.joinToString(" · "), 13f, NC.MUTED, 400))

            row.addView(
                info,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            val sign = if (t.type == "in") "+" else "-"
            val amtText = "$sign${Money.fmt(t.amount)}"
            val amtView = mono(amtText, 16f, NC.WHITE, t.type == "in")
            row.addView(amtView)

            row.setOnClickListener { act.showTxDialog(t, accName) }
            dayBox.addView(row)
        }
        c.addView(dayBox)
    }
}
