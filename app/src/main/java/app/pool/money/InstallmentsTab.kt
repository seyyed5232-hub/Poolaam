package app.pool.money

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

private val IN_EASE = PathInterpolator(0.3f, 0.8f, 0.3f, 1f)

private fun inDp(c: Context, v: Float): Int =
    android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()

private fun inDpf(c: Context, v: Float): Float =
    android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)

private fun inFmt(n: Long): String = String.format(Locale.US, "%,d", n)

private fun inFaDigit(n: Long): String {
    val s = n.toString()
    val sb = StringBuilder(s.length)
    for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    return sb.toString()
}

internal fun MainActivity.buildInstallments(c: LinearLayout) {
    val act = this
    val all = ExtraDb.insts(act)

    // هدر: مربع قرمز + «اقساط» + تاریخ امروز سمت چپ
    val header = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.BOTTOM
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, 0, 0, inDp(act, 20f))
    }

    val redSq = View(act).apply { background = roundBg(ReportTokens.red, 0, 0) }
    header.addView(redSq, LinearLayout.LayoutParams(inDp(act, 8f), inDp(act, 8f)).apply {
        marginEnd = inDp(act, 8f)
    })

    // «اقساط» بولد
    val title = TextView(act).apply {
        text = "اقساط"
        setTextColor(ReportTokens.text)
        textSize = 26f
        setTypeface(act.fontText(400), Typeface.BOLD)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    header.addView(title)

    // تاریخ امروز
    val today = TextView(act).apply {
        val now = System.currentTimeMillis()
        val jd = Jalali.fromMillis(now)
        text = "امروز ${inFaDigit(jd.jd.toLong())} ${Jalali.monthName(jd.jm)}"
        setTextColor(Color.parseColor("#777777"))
        textSize = 13f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    header.addView(today, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        gravity = Gravity.LEFT
    })

    c.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    // گروه‌بندی سرویس‌ها
    val providerMap = LinkedHashMap<String, MutableList<ExtraDb.Inst>>()
    val personal = ArrayList<ExtraDb.Inst>()
    for (i in all) {
        if (i.type == "بدهی" || i.type == "طلب") {
            personal.add(i)
        } else {
            val key = i.provider.ifBlank { "قسط" }
            providerMap.getOrPut(key) { ArrayList() }.add(i)
        }
    }

    var expandedId: String? = providerMap.keys.firstOrNull()

    // کارت‌های سرویس
    val providerCol = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    fun buildServiceCards() {
        providerCol.removeAllViews()
        for ((providerName, items) in providerMap) {
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = roundBg(ReportTokens.card, 0, 12)
            }
            card.clipChildren = true
            card.clipToPadding = true
            // header
            val head = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(inDp(act, 14f), inDp(act, 16f), inDp(act, 14f), inDp(act, 14f))
            }

            val row1 = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameTv = TextView(act).apply {
                text = providerName
                setTextColor(ReportTokens.text)
                textSize = 20f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            row1.addView(nameTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val remainTotal = items.sumOf { it.remaining() }
            val remainTv = TextView(act).apply {
                text = inFmt(remainTotal)
                setTextColor(Color.parseColor("#AAAAAA"))
                textSize = 12f
                typeface = act.fontSpaceMonoReport()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.LEFT
            }
            row1.addView(remainTv)

            head.addView(row1)

            // row2: «باقی‌مانده · ۲ قسط» راست، «بعدی ۲۹ آذر» یا «تسویه شد» چپ
            val row2 = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, inDp(act, 10f), 0, 0)
            }
            val activeCount = items.count { it.paid < it.count }
            val activeTxt = if (activeCount == 0) "تسویه شد" else "باقی‌مانده · ${inFaDigit(activeCount.toLong())} قسط"
            val leftTv = TextView(act).apply {
                text = activeTxt
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            row2.addView(leftTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val nextDue = items.filter { it.paid < it.count }.minByOrNull { it.firstDueTs }
            val rightTxt = if (nextDue != null) {
                val jd = Jalali.fromMillis(nextDue.firstDueTs)
                "بعدی ${inFaDigit(jd.jd.toLong())} ${Jalali.monthName(jd.jm)}"
            } else "تسویه شد"
            val rightTv = TextView(act).apply {
                text = rightTxt
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            row2.addView(rightTv)

            head.addView(row2)

            card.addView(head)

            // body (accordion)
            val bodyHost = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(inDp(act, 14f), 0, inDp(act, 14f), inDp(act, 4f))
            }

            for (inst in items) {
                bodyHost.addView(buildInstallmentCard(inst, providerName) {
                    // پرداخت
                    ExtraDb.markPaid(act, inst.id)
                    act.refresh(true)
                }, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = inDp(act, 10f) })
            }

            card.addView(bodyHost)

            if (expandedId != providerName) {
                bodyHost.visibility = View.GONE
            }

            head.setOnClickListener {
                val nowExpanded = if (expandedId == providerName) null else providerName
                expandedId = nowExpanded
                act.refresh(true)
            }
            card.setOnClickListener {
                head.performClick()
            }

            providerCol.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = inDp(act, 10f) })
        }
    }

    buildServiceCards()
    c.addView(providerCol, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    // ===== تراز شخصی =====
    if (personal.isNotEmpty()) {
        val debtSum = personal.filter { it.type == "بدهی" }.sumOf { it.remaining() }
        val claimSum = personal.filter { it.type == "طلب" }.sumOf { it.remaining() }
        if (debtSum > 0 || claimSum > 0) {
            val secTitle = TextView(act).apply {
                text = "تراز شخصی"
                setTextColor(Color.parseColor("#777777"))
                textSize = 13f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, inDp(act, 22f), 0, inDp(act, 4f))
            }
            c.addView(secTitle)

            val bar = BalanceBarView(act).apply {
                this.debt = debtSum
                this.claim = claimSum
            }
            c.addView(bar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                inDp(act, 14f) + 2 * inDp(act, 4f)
            ).apply {
                topMargin = inDp(act, 14f)
                bottomMargin = inDp(act, 8f)
            })

            val numsRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, inDp(act, 10f))
            }
            val debtTv = TextView(act).apply {
                text = "بدهی ${inFmt(debtSum)}"
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            numsRow.addView(debtTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.RIGHT })

            val net = claimSum - debtSum
            val netTv = TextView(act).apply {
                val sign = if (net >= 0) "+" else "−"
                text = "$sign${inFmt(Math.abs(net))}"
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontSpaceMonoReport()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER
            }
            numsRow.addView(netTv)

            val claimTv = TextView(act).apply {
                text = "طلب ${inFmt(claimSum)}"
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            numsRow.addView(claimTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.LEFT })

            c.addView(numsRow)

            // کارت‌های بدهی و طلب شخصی
            val personalCol = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            for (inst in personal) {
                personalCol.addView(buildInstallmentCard(inst, inst.title) {
                    ExtraDb.markPaid(act, inst.id)
                    act.refresh(true)
                }, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = inDp(act, 10f) })
            }
            c.addView(personalCol)
        }
    }

    // ===== اهرم افزودن (AddLever) =====
    // در ScrollView نمی‌گذاریم؛ روی FrameLayout بیرونی (host) قرار می‌گیرد
    val lever = AddLeverView(act).apply {
        onOpen = { zone ->
            // ۰ = قسط، ۱ = بدهی، ۲ = طلب
            act.addInstDialog()
        }
    }
    c.post {
        val scroll = c.parent as? ScrollView ?: return@post
        val host = scroll.parent as? FrameLayout ?: return@post
        for (i in host.childCount - 1 downTo 0) {
            if (host.getChildAt(i).tag == "add_lever") host.removeViewAt(i)
        }
        lever.tag = "add_lever"
        host.addView(lever, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            leftMargin = inDp(act, 18f)
            rightMargin = inDp(act, 18f)
            bottomMargin = inDp(act, 80f) // بالای منوی پایین + 14dp
        })
        lever.performInitialNudge()
    }
}

private fun ExtraDb.Inst.remaining(): Long = (count - paid) * amount

private fun MainActivity.fontSpaceMonoReport(): Typeface {
    return try { Typeface.createFromAsset(assets, "space_mono_regular.ttf") }
    catch (_: Throwable) { Typeface.MONOSPACE }
}

private fun buildInstallmentCard(
    inst: ExtraDb.Inst,
    providerName: String,
    onPay: () -> Unit
): LinearLayout {
    val ctx = inst.ctx
    val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = roundBg(ReportTokens.card, 0, 12)
        setPadding(inDp(ctx, 14f), inDp(ctx, 14f), inDp(ctx, 14f), inDp(ctx, 14f))
    }

    val row1 = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
    }
    val titleCol = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val titleTv = TextView(ctx).apply {
        text = inst.title.ifBlank { "قسط" }
        setTextColor(ReportTokens.text)
        textSize = 16f
        typeface = ctx.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    titleCol.addView(titleTv)
    val sub = TextView(ctx).apply {
        text = "$providerName · ${inst.type.ifBlank { "قسط" }}"
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = ctx.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    titleCol.addView(sub)
    row1.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    val amtTv = TextView(ctx).apply {
        text = inFmt(inst.amount)
        setTextColor(ReportTokens.text)
        textSize = 15f
        typeface = ctx.fontSpaceMonoReport()
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.LEFT
    }
    row1.addView(amtTv)
    card.addView(row1)

    // نوار قطعه‌ای
    val bar = SegmentBarView(ctx).apply {
        total = inst.count
        paid = inst.paid
    }
    card.addView(bar, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        inDp(ctx, 10f)
    ).apply {
        topMargin = inDp(ctx, 12f)
        bottomMargin = inDp(ctx, 10f)
    })

    // ردیف آخر
    val row2 = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
    }
    val progressTv = TextView(ctx).apply {
        val paid = inFaDigit(inst.paid.toLong())
        val total = inFaDigit(inst.count.toLong())
        val dueTxt = if (inst.paid < inst.count) {
            val jd = Jalali.fromMillis(inst.firstDueTs)
            " · بعدی ${inFaDigit(jd.jd.toLong())} ${Jalali.monthName(jd.jm)}"
        } else ""
        text = "$paid از $total$dueTxt"
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = ctx.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    row2.addView(progressTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        gravity = Gravity.RIGHT
    })

    if (inst.paid < inst.count) {
        val payLabel = when (inst.type) {
            "بدهی" -> "ثبت پرداخت"
            "طلب" -> "دریافت شد"
            else -> "پرداخت قسط"
        }
        val btn = TextView(ctx).apply {
            text = payLabel
            setTextColor(Color.parseColor("#DDDDDD"))
            textSize = 12f
            typeface = ctx.fontText(400)
            setPadding(inDp(ctx, 12f), inDp(ctx, 5f), inDp(ctx, 12f), inDp(ctx, 5f))
            background = roundBg(Color.TRANSPARENT, Color.parseColor("#333333"), 8)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onPay()
            }
        }
        row2.addView(btn)
    } else {
        val done = TextView(ctx).apply {
            text = "تسویه شد"
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = ctx.fontText(400)
        }
        row2.addView(done)
    }
    card.addView(row2)

    return card
}

// نوار قطعه‌ای: به تعداد total، قطعه‌ی paid پرداخت‌شده (#EEEEEE)، next قرمز، بقیه #2E2E2E
private class SegmentBarView(c: Context) : View(c) {
    var total = 0
    var paid = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = inDpf(c, 2f)
    private val gap = inDpf(c, 4f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (total <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val segW = (w - gap * (total - 1)) / total
        var x = 0f
        for (j in 0 until total) {
            p.color = when {
                j < paid -> Color.parseColor("#EEEEEE")
                j == paid -> Color.parseColor("#E5202E")
                else -> Color.parseColor("#2E2E2E")
            }
            canvas.drawRoundRect(RectF(x, 0f, x + segW, h), r, r, p)
            x += segW + gap
        }
    }
}

// نوار تراز دوطرفه با خط قرمز وسط
private class BalanceBarView(c: Context) : View(c) {
    var debt = 0L
    var claim = 0L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = inDpf(c, 2f)
    private val midW = inDpf(c, 2f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val maxV = maxOf(debt, claim)
        if (maxV <= 0L) return
        val halfW = w / 2f
        val cy = h / 2f
        val halfH = inDpf(c, 7f)
        val debtW = (debt.toFloat() / maxV * halfW).coerceIn(0f, halfW)
        val claimW = (claim.toFloat() / maxV * halfW).coerceIn(0f, halfW)

        p.color = Color.parseColor("#EEEEEE")
        canvas.drawRoundRect(RectF(halfW, cy - halfH, halfW + debtW, cy + halfH), r, r, p)
        p.color = Color.parseColor("#666666")
        canvas.drawRoundRect(RectF(halfW - claimW, cy - halfH, halfW, cy + halfH), r, r, p)

        p.color = Color.parseColor("#E5202E")
        canvas.drawRect(halfW - midW / 2f, cy - halfH - inDpf(c, 4f), halfW + midW / 2f, cy + halfH + inDpf(c, 4f), p)
    }
}
