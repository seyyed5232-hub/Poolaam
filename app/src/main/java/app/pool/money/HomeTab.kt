package app.pool.money

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

private var heroPageState = 0
private var smsCatState = "خوراکی"

private class TimelineRailView(c: android.content.Context) : View(c) {
    var isFirst = false
    var isLast = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = dp(context, 17).toFloat()

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#262626")
            strokeWidth = dp(context, 1).toFloat().coerceAtLeast(1.5f)
        }
        if (!isFirst) canvas.drawLine(cx, 0f, cx, cy, linePaint)
        if (!isLast) canvas.drawLine(cx, cy, cx, height.toFloat(), linePaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#666666")
            style = Paint.Style.STROKE
            strokeWidth = dpf(context, 1.5f).coerceAtLeast(2f)
        }
        canvas.drawCircle(cx, cy, dpf(context, 4.5f).coerceAtLeast(4f), ringPaint)
    }
}

private class ProgressDotsView(c: android.content.Context) : View(c) {
    var total = 5
    var active = 0
    var activeColor: Int = NC.RED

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
            p.color = if (i < active) activeColor else Color.parseColor("#333333")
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

    // Header
    val header = LinearLayout(this)
    header.orientation = LinearLayout.HORIZONTAL
    header.gravity = Gravity.CENTER_VERTICAL
    header.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val dateCol = LinearLayout(this)
    dateCol.orientation = LinearLayout.VERTICAL
    dateCol.gravity = Gravity.RIGHT
    val weekFa = Jalali.weekdayFa(now)
    dateCol.addView(txt("$weekFa ${jd.jd} ${Jalali.monthName(jd.jm)}", 14f, NC.MUTED, 400).apply {
        gravity = Gravity.RIGHT
    })
    dateCol.addView(txt(greeting, 24f, NC.WHITE, 300).apply {
        gravity = Gravity.RIGHT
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

    val heroPagesCount = if (accounts.isEmpty()) 1 else accounts.size
    if (heroPageState < 0 || heroPageState >= heroPagesCount) heroPageState = 0

    // Hero swipeable container
    val heroHost = FrameLayout(this).apply { isClickable = true }
    val heroLp = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        dp(act, 136)
    ).apply { topMargin = dp(act, 12) }
    topContent.addView(heroHost, heroLp)

    // Dots row
    val dotsRow = LinearLayout(this)
    dotsRow.orientation = LinearLayout.HORIZONTAL
    dotsRow.gravity = Gravity.CENTER

    for (i in 0 until heroPagesCount) {
        val d = View(this)
        val lp = LinearLayout.LayoutParams(
            dp(act, if (i == heroPageState) 18 else 4),
            dp(act, 4)
        ).apply {
            leftMargin = dp(act, 3)
            rightMargin = dp(act, 3)
        }
        d.background = roundBg(
            if (i == heroPageState) NC.WHITE else Color.parseColor("#333333"),
            0,
            2
        )
        dotsRow.addView(d, lp)
    }

    fun updateDots() {
        for (j in 0 until heroPagesCount) {
            val v = dotsRow.getChildAt(j) ?: continue
            val params = v.layoutParams as LinearLayout.LayoutParams
            params.width = dp(act, if (j == heroPageState) 18 else 4)
            v.layoutParams = params
            v.background = roundBg(
                if (j == heroPageState) NC.WHITE else Color.parseColor("#333333"),
                0,
                2
            )
        }
    }

    fun makeHeroPage(index: Int): LinearLayout {
        val acc = accounts.getOrNull(index)
        val rawName = acc?.name ?: "کیف"
        val shortName = rawName.removePrefix("بانک ").trim().ifEmpty { rawName }
        val bal = acc?.let { accBal[it.id] } ?: 0L
        val line1 = if (acc == null) "هنوز حسابی ثبت نشده" else "الان توی $shortName"
        val big = Money.fmt(bal)
        val line2 = "تومان داری"
        val sub = when {
            acc == null -> "از تب کیف حساب اضافه کن"
            acc.hint.isNotBlank() -> "کارت ${acc.hint}"
            accounts.size > 1 -> "حساب ${index + 1} از ${accounts.size}"
            else -> "حساب اصلی"
        }

        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.gravity = Gravity.RIGHT
        box.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 6))

        box.addView(txt(line1, 16f, NC.MUTED, 300).apply { gravity = Gravity.RIGHT })
        box.addView(hero(big, 46f, NC.WHITE).apply {
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 2), 0, dp(act, 2))
        })
        box.addView(txt(line2, 16f, NC.WHITE, 300).apply { gravity = Gravity.RIGHT })
        box.addView(txt(sub, 13f, NC.MUTED, 400).apply {
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 4), 0, 0)
        })
        return box
    }

    fun showHeroPage(newIndex: Int, animate: Boolean) {
        val target = ((newIndex % heroPagesCount) + heroPagesCount) % heroPagesCount
        if (animate && target == heroPageState && heroHost.childCount > 0) return
        heroPageState = target
        heroHost.removeAllViews()
        heroHost.addView(
            makeHeroPage(heroPageState),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        updateDots()
        if (animate) {
            heroHost.alpha = 0.35f
            heroHost.animate().alpha(1f).setDuration(140).start()
        }
    }

    for (i in 0 until heroPagesCount) {
        dotsRow.getChildAt(i)?.setOnClickListener {
            showHeroPage(i, true)
        }
    }

    showHeroPage(heroPageState, false)

    // Swipe detection with parent intercept blocked
    var downX = 0f
    var downY = 0f
    heroHost.setOnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                heroHost.parent?.requestDisallowInterceptTouchEvent(true)
                true
            }
            MotionEvent.ACTION_MOVE -> true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val threshold = dp(act, 20).toFloat()
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) >= threshold) {
                    if (dx < 0) {
                        showHeroPage(heroPageState - 1, true)
                    } else {
                        showHeroPage(heroPageState + 1, true)
                    }
                }
                heroHost.parent?.requestDisallowInterceptTouchEvent(false)
                true
            }
            else -> true
        }
    }

    topContent.addView(
        dotsRow,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 14)).apply {
            topMargin = dp(act, 4)
        }
    )

    topWrap.addView(
        topContent,
        FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
    )
    c.addView(topWrap)

    // Pending SMS card: #101010 background, only 7dp dot red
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
        smsTop.layoutDirection = View.LAYOUT_DIRECTION_RTL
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
        amtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        amtRow.setPadding(0, dp(act, 10), 0, dp(act, 8))

        val sign = if (pending.type == "in") "+" else "-"
        val pendingAmt = mono("$sign${Money.fmt(pending.amount)}", 26f, NC.WHITE, false).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
        }
        amtRow.addView(pendingAmt)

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

        // Chips: selected gray, unselected #1a1a1a, register white
        val chipsRow = LinearLayout(this)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.gravity = Gravity.CENTER_VERTICAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val cats = listOf("خوراکی", "حمل‌ونقل", "خانه")
        for (cat in cats) {
            val selected = (smsCatState == cat)
            val chip = txt(cat, 12f, NC.WHITE, 500).apply {
                isSingleLine = true
                gravity = Gravity.CENTER
                background = if (selected) roundBg(Color.parseColor("#333333"), 0, 10)
                else roundBg(Color.parseColor("#1A1A1A"), 0, 10)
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
                    val cv = android.content.ContentValues().apply { put("note", smsCatState) }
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

    // Next installment card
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
        insInfo.addView(txt("قسط بعدی", 13f, NC.MUTED, 400).apply { gravity = Gravity.RIGHT })
        insInfo.addView(
            txt("${nextInst.provider} · ${Money.fmt(nextInst.instAmount)}", 16f, NC.WHITE, 500).apply {
                gravity = Gravity.RIGHT
                setPadding(0, dp(act, 4), 0, 0)
            }
        )
        insCard.addView(insInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val dueDays = ((nextInst.firstDueTs - Jalali.todayStart()) / 86400000L).toInt()
        val daysCol = LinearLayout(this)
        daysCol.orientation = LinearLayout.VERTICAL
        daysCol.gravity = Gravity.LEFT
        val dueLabel = when {
            dueDays <= 0 -> "امروز"
            else -> "$dueDays روز دیگر"
        }
        daysCol.addView(
            txt(dueLabel, 13f, if (dueDays <= 3) NC.RED else NC.WHITE, 500).apply {
                gravity = Gravity.LEFT
            }
        )
        val redCount = when {
            dueDays <= 0 -> 5
            dueDays >= 5 -> 5
            else -> dueDays
        }
        val dots = ProgressDotsView(this).apply {
            total = 5
            active = redCount
            activeColor = NC.RED
        }
        daysCol.addView(dots, LinearLayout.LayoutParams(dp(act, 70), dp(act, 14)).apply {
            topMargin = dp(act, 10)
        })
        insCard.addView(daysCol)

        c.addView(insCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 18) })
    }

    // Timeline transactions
    val savedTxs = txs.filter { it.status == "saved" }
    if (savedTxs.isEmpty()) {
        c.addView(
            txt("هنوز تراکنشی ثبت نشده. از تب «کیف» داده نمونه یا پیامک تست بزن.", 13f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 16), 0, dp(act, 16))
            }
        )
        val spacerEmpty = View(this)
        c.addView(spacerEmpty, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 96)))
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
                gravity = Gravity.RIGHT
                setPadding(0, dp(act, 10), 0, dp(act, 8))
            }
        )
        val dayBox = LinearLayout(this)
        dayBox.orientation = LinearLayout.VERTICAL
        dayBox.layoutDirection = View.LAYOUT_DIRECTION_RTL

        for ((idx, t) in list.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.TOP
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL

            val rail = TimelineRailView(this).apply {
                isFirst = (idx == 0)
                isLast = (idx == list.size - 1)
            }
            row.addView(
                rail,
                LinearLayout.LayoutParams(dp(act, 24), LinearLayout.LayoutParams.MATCH_PARENT)
            )

            val textCol = LinearLayout(this)
            textCol.orientation = LinearLayout.VERTICAL
            textCol.layoutDirection = View.LAYOUT_DIRECTION_RTL
            textCol.setPadding(dp(act, 6), dp(act, 8), dp(act, 4), dp(act, 8))

            val accName = accounts.firstOrNull { it.id == t.accountId }?.name ?: "حساب"
            val note = t.note.trim()
            val parts = if (note.isNotBlank()) note.split("·").map { it.trim() } else emptyList()

            val title: String
            val subtitle: String
            val timeStr = Jalali.formatTime(t.ts)

            if (parts.size >= 2) {
                title = parts[0]
                val cat = parts[1]
                val itemsRaw = if (parts.size >= 3) parts[2] else ""
                val itemsFormatted = if (itemsRaw.isNotBlank()) {
                    val arr = itemsRaw.split("،").map { it.trim() }.filter { it.isNotEmpty() }
                    if (arr.size > 2) "${arr.take(2).joinToString("، ")} و ${arr.size - 2} مورد دیگه"
                    else itemsRaw
                } else ""
                val subList = ArrayList<String>()
                subList.add(cat)
                if (itemsFormatted.isNotBlank()) subList.add(itemsFormatted)
                subList.add(timeStr)
                subtitle = subList.joinToString(" · ")
            } else {
                if (t.type == "in") {
                    title = if (note.isNotBlank()) note else "واریز"
                    subtitle = "درآمد · $timeStr"
                } else if (t.groupId != null) {
                    title = "انتقال · $accName"
                    subtitle = "انتقال · $timeStr"
                } else {
                    title = if (note.isNotBlank()) note else accName
                    subtitle = "$accName · $timeStr"
                }
            }

            val topLine = LinearLayout(this)
            topLine.orientation = LinearLayout.HORIZONTAL
            topLine.gravity = Gravity.CENTER_VERTICAL
            topLine.layoutDirection = View.LAYOUT_DIRECTION_RTL

            val titleTv = txt(title, 16f, NC.WHITE, 500).apply {
                gravity = Gravity.RIGHT
            }
            topLine.addView(
                titleTv,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            val sign = if (t.type == "in") "+" else "-"
            val amtView = mono("$sign${Money.fmt(t.amount)}", 16f, NC.WHITE, t.type == "in").apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                textDirection = View.TEXT_DIRECTION_LTR
            }
            topLine.addView(amtView)

            textCol.addView(
                topLine,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )

            val subTv = txt(subtitle, 13f, NC.MUTED, 400).apply {
                gravity = Gravity.RIGHT
            }
            textCol.addView(
                subTv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(act, 4) }
            )

            row.addView(
                textCol,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            row.setOnClickListener { act.showTxDialog(t, accName) }
            dayBox.addView(row)
        }
        c.addView(dayBox)
    }

    // Bottom spacer so last item doesn't go under navigation
    val spacer = View(this)
    c.addView(spacer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 96)))
}
