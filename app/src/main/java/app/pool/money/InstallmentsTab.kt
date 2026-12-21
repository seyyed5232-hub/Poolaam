package app.pool.money

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

private val INST_EASE = PathInterpolator(0.3f, 0.8f, 0.3f, 1f)

private fun iDp(c: android.content.Context, v: Float): Int =
    android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()

private fun iDpf(c: android.content.Context, v: Float): Float =
    android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)

private fun iFmt(n: Long): String = String.format(Locale.US, "%,d", n)

private fun iNumericText(value: String, typeface: Typeface): CharSequence {
    val result = SpannableString(value)
    val pattern = Regex("[0-9۰-۹٠-٩][0-9۰-۹٠-٩,٬٫]*")
    for (match in pattern.findAll(value)) {
        val span = object : MetricAffectingSpan() {
            override fun updateMeasureState(textPaint: TextPaint) {
                textPaint.typeface = typeface
            }
            override fun updateDrawState(textPaint: TextPaint) {
                textPaint.typeface = typeface
            }
        }
        result.setSpan(span, match.range.first, match.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return result
}

private fun iFa(n: Number): String {
    val s = n.toString()
    val sb = StringBuilder(s.length)
    for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    return sb.toString()
}

private fun ExtraDb.Inst.remainingAmount(): Long =
    saturatingMultiplyNonNegative((totalCount - paidCount).coerceAtLeast(0).toLong(), instAmount)

internal fun installmentDueDate(ts: Long): Jalali.JDate? {
    if (ts <= 0L) return null
    return try { Jalali.fromMillis(ts) } catch (_: IllegalArgumentException) { null }
}

internal fun isInstallmentScheduleValid(inst: ExtraDb.Inst): Boolean =
    inst.totalCount in 1..36 && inst.paidCount in 0..inst.totalCount &&
        inst.totalAmount > 0L && inst.instAmount > 0L && inst.firstDueTs > 0L && inst.intervalDays > 0 &&
        installmentDueDate(inst.firstDueTs) != null

internal fun MainActivity.buildInstallments(c: LinearLayout) {
    try {
        buildInstallmentsInner(c)
    } catch (t: Throwable) {
        android.util.Log.e("INST_BUILD", "Failed to build installments tab", t)
        val frames = t.stackTrace.take(5).joinToString("\n") {
            "${it.className.substringAfterLast('.') }:${it.lineNumber}"
        }
        val tv = TextView(this).apply {
            text = "خطا در تب اقساط:\n${t.javaClass.simpleName}: ${t.message}\n$frames"
            setTextColor(Color.RED)
            textSize = 12f
            typeface = fontText(400)
            setPadding(20, 20, 20, 20)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        c.addView(tv)
    }
}

private fun MainActivity.buildInstallmentsInner(c: LinearLayout) {
    val act = this
    c.setBackgroundColor(Color.BLACK)
    val all = ExtraDb.insts(act)
    val people = ExtraDb.people(act)

    // ===== Header: date only, title removed =====
    val header = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, 0, 0, iDp(act, 20f))
    }

    val todayTv = TextView(act).apply {
        val jd = Jalali.fromMillis(System.currentTimeMillis())
        text = iNumericText("امروز ${iFa(jd.jd)} ${Jalali.monthName(jd.jm)}", act.fontMono())
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.LEFT
    }
    header.addView(todayTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    c.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    // ===== کارت‌های سرویس =====
    val providerMap = LinkedHashMap<String, MutableList<ExtraDb.Inst>>()
    for (i in all) {
        val key = (i.provider ?: "").ifBlank { "قسط" }
        providerMap.getOrPut(key) { ArrayList() }.add(i)
    }

    val providerCol = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    for ((providerName, items) in providerMap) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(ReportTokens.card, 0, 12)
        }
        card.clipChildren = true
        card.clipToPadding = true

        // هدر کارت
        val head = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(iDp(act, 14f), iDp(act, 16f), iDp(act, 14f), iDp(act, 14f))
        }
        val row1 = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val providerTitleRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        providerTitleRow.addView(View(act).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(ReportTokens.red)
            }
        }, LinearLayout.LayoutParams(iDp(act, 8f), iDp(act, 8f)).apply {
            marginEnd = iDp(act, 8f)
        })
        providerTitleRow.addView(TextView(act).apply {
            text = providerName
            setTextColor(ReportTokens.text)
            textSize = 16f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        })

        row1.addView(providerTitleRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val totalRemain = items.fold(0L) { total, inst -> saturatingAdd(total, inst.remainingAmount()) }
        row1.addView(TextView(act).apply {
            text = iFmt(totalRemain)
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 12f
            typeface = act.fontMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.LEFT
        })
        head.addView(row1)

        // ردیف دوم (تعداد باقی‌مانده واقعی)
        val row2 = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, iDp(act, 10f), 0, 0)
        }
        // تعداد واقعی اقساط پرداخت‌نشده، نه تعداد قراردادهای فعال
        val remainingCount = items.filter(::isInstallmentScheduleValid).sumOf {
            (it.totalCount - it.paidCount).coerceAtLeast(0).toLong()
        }
        row2.addView(TextView(act).apply {
            text = iNumericText(if (remainingCount == 0L) "تسویه شد" else "باقی‌مانده · ${iFa(remainingCount)} قسط", act.fontMono())
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val validItems = items.filter(::isInstallmentScheduleValid)
        val unpaidItems = validItems.filter { it.paidCount < it.totalCount }
        val hasInvalidItems = items.any { !isInstallmentScheduleValid(it) }
        val nextDue = unpaidItems.minByOrNull { it.firstDueTs }
        row2.addView(TextView(act).apply {
            text = when {
                nextDue != null -> installmentDueDate(nextDue.firstDueTs)?.let { jd ->
                    iNumericText("بعدی ${iFa(jd.jd)} ${Jalali.monthName(jd.jm)}", act.fontMono())
                } ?: "سررسید نامعتبر"
                unpaidItems.isNotEmpty() || hasInvalidItems -> "اطلاعات قسط نامعتبر"
                else -> "تسویه شد"
            }
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        })
        head.addView(row2)

        card.addView(head)

        // کارت‌های قسط
        val body = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(iDp(act, 14f), 0, iDp(act, 14f), iDp(act, 4f))
        }
        for (inst in items.sortedBy { it.firstDueTs }) {
            body.addView(buildInstallmentCard(inst, providerName, act) { _ ->
                try {
                    val changed = ExtraDb.markPaid(act, inst.id)
                    if (!changed) act.toast("این قسط قبلاً پرداخت شده یا دیگر قابل پرداخت نیست")
                    changed
                } catch (t: Throwable) {
                    android.util.Log.e("INST_CRASH", "markPaid error", t)
                    act.toast("ثبت پرداخت ناموفق بود")
                    false
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = iDp(act, 10f) })
        }
        card.addView(body)

        head.setOnClickListener {
            act.refresh(true)
        }
        providerCol.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = iDp(act, 10f) })
    }
    if (all.isEmpty()) {
        c.addView(buildInstallmentsEmptyState(act), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            iDp(act, 370f)
        ))
    } else {
        c.addView(providerCol, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    // ===== تراز شخصی =====
    var debtSum = 0L
    var claimSum = 0L
    for (p in people) {
        if (p.amount > 0) claimSum = saturatingAdd(claimSum, p.amount)
        else debtSum = saturatingAdd(debtSum, safeMagnitude(p.amount))
    }
    if (debtSum > 0 || claimSum > 0) {
        c.addView(TextView(act).apply {
            text = "تراز شخصی"
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, iDp(act, 22f), 0, iDp(act, 4f))
        })
        val bar = BalanceBarView(act).apply {
            this.debt = debtSum
            this.claim = claimSum
        }
        c.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            iDp(act, 22f)
        ).apply {
            topMargin = iDp(act, 14f)
            bottomMargin = iDp(act, 8f)
        })

        val numsRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, 0, iDp(act, 10f))
        }
        // سمت راست: بدهی
        numsRow.addView(TextView(act).apply {
            text = iNumericText("بدهی ${iFmt(debtSum)}", act.fontMono())
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.RIGHT })

        // وسط: خالص
        val net = saturatingAdd(claimSum, -debtSum)
        numsRow.addView(TextView(act).apply {
            text = (if (net >= 0) "+" else "−") + iFmt(Math.abs(net))
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        })

        // سمت چپ: طلب کاملاً چسبیده به لبه چپ
        numsRow.addView(TextView(act).apply {
            text = iNumericText("طلب ${iFmt(claimSum)}", act.fontMono())
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.LEFT
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.LEFT })
        c.addView(numsRow)

        // کارت‌های بدهی/طلب؛ لمس هر کارت، گزینه‌های تسویه را باز می‌کند.
        for (p in people) {
            val type = if (p.amount > 0) "طلب" else "بدهی"
            val amountAbs = safeMagnitude(p.amount)
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = roundBg(ReportTokens.card, 0, 12)
                setPadding(iDp(act, 14f), iDp(act, 14f), iDp(act, 14f), iDp(act, 14f))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val personName = (p.name ?: "").ifBlank { "شخص" }
                    act.showNothingList(
                        "$personName · $type",
                        listOf("تسویه کامل · ${iFmt(amountAbs)} تومان", "تسویه بخشی", "بستن")
                    ) { action ->
                        when (action) {
                            0 -> {
                                if (p.amount == Long.MIN_VALUE) {
                                    act.toast("مبلغ از محدوده قابل ثبت بیشتر است؛ تسویه کامل ممکن نیست")
                                } else if (amountAbs > 0L) {
                                    val remaining = ExtraDb.settlePerson(act, p.id, amountAbs)
                                    if (remaining == 0L) act.toast("تسویه کامل ثبت شد")
                                    else act.toast("تسویه کامل انجام نشد")
                                    act.refresh(true)
                                }
                            }
                            1 -> act.showNothingInput(
                                "مبلغ تسویه · $personName",
                                hint = "مبلغ به تومان",
                                numeric = true,
                                positiveLabel = "ثبت تسویه"
                            ) { raw ->
                                val amount = raw.replace(",", "").trim().toLongOrNull() ?: 0L
                                if (amount <= 0L) {
                                    act.toast("مبلغ معتبر وارد کن")
                                } else {
                                    val remaining = ExtraDb.settlePerson(act, p.id, amount)
                                    if (remaining == null) act.toast("این مورد پیدا نشد")
                                    else {
                                        act.toast(if (remaining == 0L) "تسویه کامل شد" else "تسویه جزئی ثبت شد · مانده ${iFmt(safeMagnitude(remaining))}")
                                        act.refresh(true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val r1 = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            r1.addView(TextView(act).apply {
                text = (p.name ?: "").ifBlank { "شخص" }
                setTextColor(ReportTokens.text)
                textSize = 16f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r1.addView(TextView(act).apply {
                text = iFmt(amountAbs)
                setTextColor(ReportTokens.text)
                textSize = 15f
                typeface = act.fontMono()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.LEFT
            })
            row.addView(r1)
            row.addView(TextView(act).apply {
                text = "تراز شخصی · $type · برای تسویه لمس کن"
                setTextColor(Color.parseColor("#777777"))
                textSize = 12f
                typeface = act.fontText(400)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, iDp(act, 6f), 0, 0)
            })
            c.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = iDp(act, 10f) })
        }
    }

    // ===== دکمه شناور (AddLever) =====
    val lever = AddLeverView(act).apply {
        onOpen = { zone ->
            when (zone) {
                0 -> act.addInstDialog()
                1 -> act.addDebtClaimDialog(false)
                2 -> act.addDebtClaimDialog(true)
            }
        }
    }
    c.post {
        try {
            var host: FrameLayout? = null
            var p = c.parent
            while (p != null) {
                // ScrollView خودش از FrameLayout ارث می‌برد، اما فقط یک فرزند می‌پذیرد؛
                // باید از آن عبور کنیم و لِوِر را روی contentHost قرار دهیم.
                if (p is FrameLayout && p !is ScrollView) { host = p; break }
                p = p.parent
            }
            if (host == null && c is FrameLayout) host = c
            if (host != null) {
                for (i in host.childCount - 1 downTo 0) {
                    if (host.getChildAt(i).tag == "add_lever") host.removeViewAt(i)
                }
                // A transparent host prevents the old full-height black slab.
                // The fade is a 16dp strip aligned exactly with the rail's top edge
                // (AddLeverView reserves 22dp above its 52dp rail for its caption).
                val railWrap = FrameLayout(act).apply {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setBackgroundColor(Color.TRANSPARENT)
                    tag = "add_lever"
                    clipChildren = false
                    clipToPadding = false
                    setPadding(iDp(act, 18f), 0, iDp(act, 18f), iDp(act, 12f))
                }
                val fade = View(act).apply {
                    isClickable = false
                    background = android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(
                            Color.TRANSPARENT,
                            Color.parseColor("#33000000"),
                            Color.parseColor("#99000000"),
                            Color.BLACK
                        )
                    )
                }
                railWrap.addView(fade, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, iDp(act, 16f),
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply { topMargin = iDp(act, 6f) })
                lever.elevation = iDp(act, 8f).toFloat()
                railWrap.addView(lever, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP
                ))
                host.addView(railWrap, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ))
                railWrap.bringToFront()
                lever.performInitialNudge()
            }
        } catch (_: Throwable) {}
    }
}

private fun buildInstallmentCard(
    inst: ExtraDb.Inst,
    providerName: String,
    act: MainActivity,
    onPay: (isFinalPayment: Boolean) -> Boolean
): LinearLayout {
    val card = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = roundBg(ReportTokens.card, 0, 12)
        setPadding(iDp(act, 14f), iDp(act, 14f), iDp(act, 14f), iDp(act, 14f))
    }

    val row1 = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val titleCol = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val purchaseTitleRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    purchaseTitleRow.addView(TextView(act).apply {
        text = (inst.title ?: "").ifBlank { "قسط" }
        setTextColor(ReportTokens.text)
        textSize = 16f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    })
    val editInstallmentButton = FrameLayout(act).apply {
        background = roundBg(NC.CHIP, 0, 8)
        isClickable = true
        isFocusable = true
        contentDescription = "ویرایش ${inst.title ?: "قسط"}"
        addView(IconView(act).apply {
            kind = "pencil"
            color = Color.WHITE
            boxed = false
        }, FrameLayout.LayoutParams(iDp(act, 16f), iDp(act, 16f), Gravity.CENTER))
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            act.showInstallmentEditSheet(inst)
        }
    }
    purchaseTitleRow.addView(editInstallmentButton, LinearLayout.LayoutParams(iDp(act, 30f), iDp(act, 30f)).apply {
        marginStart = iDp(act, 8f)
    })
    titleCol.addView(purchaseTitleRow)
    titleCol.addView(TextView(act).apply {
        text = "$providerName · قسط"
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    })
    row1.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    row1.addView(TextView(act).apply {
        text = iFmt(inst.instAmount)
        setTextColor(ReportTokens.text)
        textSize = 15f
        typeface = act.fontMono()
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.LEFT
    })
    card.addView(row1)

    // نوار قطعه‌ای
    val seg = SegmentBarView(act).apply {
        total = inst.totalCount.coerceAtLeast(0)
        paid = inst.paidCount.coerceAtLeast(0)
    }
    card.addView(seg, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        iDp(act, 10f)
    ).apply {
        topMargin = iDp(act, 12f)
        bottomMargin = iDp(act, 10f)
    })

    // ردیف آخر
    val row2 = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val progress = StringBuilder()
    val scheduleValid = isInstallmentScheduleValid(inst)
    if (!scheduleValid) {
        progress.append("اطلاعات قسط نامعتبر")
    } else {
        progress.append("${iFa(inst.paidCount)} از ${iFa(inst.totalCount)}")
        if (inst.paidCount < inst.totalCount) {
            val dueDate = installmentDueDate(inst.firstDueTs)
            if (dueDate != null) {
                progress.append(" · بعدی ${iFa(dueDate.jd)} ${Jalali.monthName(dueDate.jm)}")
            }
        }
    }
    row2.addView(TextView(act).apply {
        text = iNumericText(progress.toString(), act.fontMono())
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    if (scheduleValid && inst.paidCount < inst.totalCount) {
        row2.addView(TextView(act).apply {
            text = "پرداخت قسط"
            setTextColor(Color.parseColor("#DDDDDD"))
            textSize = 12f
            typeface = act.fontText(400)
            setPadding(iDp(act, 12f), iDp(act, 5f), iDp(act, 12f), iDp(act, 5f))
            background = roundBg(Color.TRANSPARENT, Color.parseColor("#333333"), 8)
            setOnClickListener {
                try {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    val isFinalPayment = inst.paidCount + 1 >= inst.totalCount
                    if (onPay(isFinalPayment)) {
                        var scrollY = 0
                        var parent: android.view.ViewParent? = card.parent
                        while (parent != null) {
                            if (parent is ScrollView) { scrollY = parent.scrollY; break }
                            parent = parent.parent
                        }
                        if (isFinalPayment) {
                            row2.removeView(this)
                            card.addView(TextView(act).apply {
                                text = "این قسط کامل تسویه شد"
                                setTextColor(Color.parseColor("#999999"))
                                textSize = 12f
                                typeface = act.fontText(400)
                                layoutDirection = View.LAYOUT_DIRECTION_RTL
                                setPadding(0, iDp(act, 8f), 0, 0)
                            })
                            Handler(Looper.getMainLooper()).postDelayed({
                                card.animate().alpha(0f).setDuration(180).withEndAction {
                                    act.refresh(true, scrollY)
                                }.start()
                            }, 3000)
                        } else {
                            act.refresh(true, scrollY)
                        }
                    }
                } catch (t: Throwable) {
                    android.util.Log.e("INST_CRASH", "payment click error", t)
                }
            }
        })
    } else if (scheduleValid) {
        // جمله «قسط تسویه شد» زیر نوار، با محو شدن بعد از ۳ ثانیه
        val tvDone = TextView(act).apply {
            text = "قسط تسویه شد"
            setTextColor(Color.parseColor("#777777"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, iDp(act, 6f), 0, 0)
            alpha = 1f
        }
        card.addView(tvDone)
        val h = Handler(Looper.getMainLooper())
        h.postDelayed({
            try {
                tvDone.animate().alpha(0f).setDuration(400).start()
            } catch (_: Throwable) {}
        }, 3000)
    } else {
        card.addView(TextView(act).apply {
            text = "اطلاعات قسط نامعتبر است"
            setTextColor(Color.parseColor("#999999"))
            textSize = 12f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, iDp(act, 6f), 0, 0)
        })
    }
    card.addView(row2)

    card.isLongClickable = false

    return card
}

private class SegmentBarView(private val c: android.content.Context) : View(c) {
    var total = 0
    var paid = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = iDpf(c, 2f)
    private val gap = iDpf(c, 4f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (total <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val segW = ((w - gap * (total - 1)) / total).coerceAtLeast(0f)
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

private class BalanceBarView(private val c: android.content.Context) : View(c) {
    var debt = 0L
    var claim = 0L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = iDpf(c, 2f)
    private val midW = iDpf(c, 2f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val maxV = maxOf(debt, claim)
        if (maxV <= 0L) return
        val halfW = w / 2f
        val cy = h / 2f
        val halfH = iDpf(c, 7f)
        // پر کردن کامل از چپ تا راست: نیمه راست برای بدهی (در RTL سمت راست بدهی است)
        val debtW = (debt.toFloat() / maxV * halfW).coerceIn(0f, halfW)
        val claimW = (claim.toFloat() / maxV * halfW).coerceIn(0f, halfW)

        // نیمه راست: بدهی (سفید)
        p.color = Color.parseColor("#EEEEEE")
        canvas.drawRoundRect(RectF(halfW, cy - halfH, halfW + debtW, cy + halfH), r, r, p)
        // نیمه چپ: طلب (خاکستری)
        p.color = Color.parseColor("#666666")
        canvas.drawRoundRect(RectF(halfW - claimW, cy - halfH, halfW, cy + halfH), r, r, p)

        // خط وسط قرمز
        p.color = Color.parseColor("#E5202E")
        canvas.drawRect(halfW - midW / 2f, cy - halfH - iDpf(c, 4f), halfW + midW / 2f, cy + halfH + iDpf(c, 4f), p)
    }
}


/**
 * Lightweight empty state: composed only from standard Views so an empty
 * installment list never touches installment-card or database rendering code.
 */
private fun buildInstallmentsEmptyState(act: MainActivity): LinearLayout {
    val root = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 26f), 0, 0)
    }

    val artwork = FrameLayout(act)
    val backCard = View(act).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.parseColor("#101010"))
            setStroke(iDp(act, 1f), Color.parseColor("#292929"))
            cornerRadius = iDp(act, 8f).toFloat()
        }
    }
    artwork.addView(backCard, FrameLayout.LayoutParams(iDp(act, 56f), iDp(act, 68f), Gravity.CENTER).apply {
        leftMargin = iDp(act, 9f)
        topMargin = iDp(act, 8f)
    })
    val frontCard = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(iDp(act, 12f), iDp(act, 13f), iDp(act, 12f), 0)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.parseColor("#151515"))
            setStroke(iDp(act, 1f), Color.parseColor("#414141"))
            cornerRadius = iDp(act, 8f).toFloat()
        }
    }
    repeat(3) { index ->
        frontCard.addView(View(act).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (index == 0) Color.parseColor("#555555") else Color.parseColor("#363636"))
                cornerRadius = iDp(act, 2f).toFloat()
            }
        }, LinearLayout.LayoutParams(iDp(act, if (index == 1) 30f else 22f), iDp(act, 2f)).apply {
            bottomMargin = iDp(act, 8f)
        })
    }
    artwork.addView(frontCard, FrameLayout.LayoutParams(iDp(act, 56f), iDp(act, 68f), Gravity.CENTER).apply {
        rightMargin = iDp(act, 8f)
        bottomMargin = iDp(act, 5f)
    })
    val redDot = View(act).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(ReportTokens.red)
        }
    }
    artwork.addView(redDot, FrameLayout.LayoutParams(iDp(act, 9f), iDp(act, 9f), Gravity.TOP or Gravity.LEFT).apply {
        leftMargin = iDp(act, 76f)
        topMargin = iDp(act, 20f)
    })
    root.addView(artwork, LinearLayout.LayoutParams(iDp(act, 112f), iDp(act, 112f)))

    // A soft pulse on the red marker; cancel it as soon as the state leaves the window.
    var pulse: android.animation.ValueAnimator? = null
    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            if (pulse?.isRunning == true) return
            pulse = android.animation.ValueAnimator.ofFloat(0.45f, 1f).apply {
                duration = 1100L
                repeatCount = android.animation.ValueAnimator.INFINITE
                repeatMode = android.animation.ValueAnimator.REVERSE
                addUpdateListener { redDot.alpha = it.animatedValue as Float }
                start()
            }
        }
        override fun onViewDetachedFromWindow(v: View) {
            pulse?.cancel()
            pulse = null
        }
    })

    val headlineRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 18f), 0, 0)
    }
    fun headlinePart(value: String, color: Int) = TextView(act).apply {
        text = value
        setTextColor(color)
        textSize = 19f
        typeface = act.fontText(400)
        gravity = Gravity.CENTER
        includeFontPadding = false
    }
    headlineRow.addView(headlinePart("فعلاً خبری از ", Color.parseColor("#EEEEEE")))
    headlineRow.addView(headlinePart("قسط", ReportTokens.red))
    headlineRow.addView(headlinePart(" نیست", Color.parseColor("#EEEEEE")))
    root.addView(headlineRow)

    root.addView(TextView(act).apply {
        text = "اولین قسطت رو از همین‌جا اضافه کن."
        setTextColor(Color.parseColor("#777777"))
        textSize = 12f
        typeface = act.fontText(400)
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 8f), 0, 0)
    })

    root.addView(View(act).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(ReportTokens.red)
            cornerRadius = iDp(act, 2f).toFloat()
        }
        alpha = 0.9f
    }, LinearLayout.LayoutParams(iDp(act, 24f), iDp(act, 2f)).apply {
        topMargin = iDp(act, 18f)
    })

    return root
}
