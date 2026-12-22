package app.pool.money

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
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

private fun installmentDaysUntil(ts: Long): Int {
    val due = java.util.Calendar.getInstance().apply { timeInMillis = ts }
    val today = java.util.Calendar.getInstance()
    fun startOfDay(cal: java.util.Calendar): Long {
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
    return kotlin.math.floor((startOfDay(due) - startOfDay(today)) / 86400000.0).toInt()
}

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
            setTextColor(ReportTokens.red)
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
    val forecast = forecastInstallments(all, System.currentTimeMillis())
    val totalRemaining = all.filter(::isInstallmentScheduleValid).fold(0L) { total, inst ->
        saturatingAdd(total, inst.remainingAmount())
    }
    val remainingInstallmentCount = all.filter(::isInstallmentScheduleValid).sumOf {
        (it.totalCount - it.paidCount).coerceAtLeast(0).toLong()
    }
    val planCount = all.count(::isInstallmentScheduleValid)

    // ===== Main header and quick actions =====
    val top = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 12f), 0, iDp(act, 16f))
    }
    val heading = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val today = Jalali.fromMillis(System.currentTimeMillis())
    heading.addView(TextView(act).apply {
        text = iNumericText("امروز ${iFa(today.jd)} ${Jalali.monthName(today.jm)}", act.fontMono())
        setTextColor(Color.parseColor("#8C8C8C"))
        textSize = 18f
        typeface = act.fontText(400)
        gravity = Gravity.RIGHT
    })
    top.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
    val search = FrameLayout(act).apply {
        background = roundBg(ReportTokens.card, 0, 12)
        isClickable = true
        isFocusable = true
        addView(IconView(act).apply {
            kind = "search"
            color = Color.WHITE
        }, FrameLayout.LayoutParams(iDp(act, 22f), iDp(act, 22f), Gravity.CENTER))
    }
    val add = FrameLayout(act).apply {
        background = roundBg(ReportTokens.card, 0, 12)
        isClickable = true
        isFocusable = true
        addView(IconView(act).apply {
            kind = "plus"
            color = Color.WHITE
        }, FrameLayout.LayoutParams(iDp(act, 22f), iDp(act, 22f), Gravity.CENTER))
    }
    top.addView(add, LinearLayout.LayoutParams(iDp(act, 46f), iDp(act, 46f)).apply { marginEnd = iDp(act, 8f) })
    top.addView(search, LinearLayout.LayoutParams(iDp(act, 46f), iDp(act, 46f)))
    add.setOnClickListener { act.addInstDialog() }
    c.addView(top)

    val searchInput = android.widget.EditText(act).apply {
        hint = "جست‌وجوی عنوان یا دسته‌بندی"
        setHintTextColor(Color.parseColor("#777777"))
        setTextColor(ReportTokens.text)
        textSize = 13f
        setSingleLine(true)
        background = roundBg(ReportTokens.card, 0, 12)
        setPadding(iDp(act, 14f), iDp(act, 10f), iDp(act, 14f), iDp(act, 10f))
        visibility = View.GONE
    }
    c.addView(searchInput, LinearLayout.LayoutParams(-1, iDp(act, 44f)).apply { bottomMargin = iDp(act, 12f) })
    search.setOnClickListener {
        searchInput.visibility = if (searchInput.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (searchInput.visibility == View.VISIBLE) searchInput.requestFocus()
    }

    // ===== Upcoming six-month summary and forecast =====
    val summaryCard = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = android.graphics.drawable.ColorDrawable(Color.BLACK)
        setPadding(0, iDp(act, 10f), 0, iDp(act, 6f))
    }
    summaryCard.addView(TextView(act).apply {
        text = "مانده‌ی کل اقساط"
        setTextColor(Color.parseColor("#888888"))
        textSize = 12f
        typeface = act.fontText(400)
    })
    summaryCard.addView(TextView(act).apply {
        text = iFmt(totalRemaining)
        setTextColor(ReportTokens.text)
        textSize = 50f
        typeface = act.fontMono()
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.RIGHT
        setPadding(0, iDp(act, 5f), 0, 0)
    })
    summaryCard.addView(TextView(act).apply {
        val caption = "تومان · ${iFa(remainingInstallmentCount)} قسط در ${iFa(planCount)} طرح"
        text = SpannableString(caption).apply {
            setSpan(ForegroundColorSpan(Color.WHITE), 0, "تومان".length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        setTextColor(Color.parseColor("#888888"))
        textSize = 14f
        typeface = act.fontText(400)
        setPadding(0, iDp(act, 3f), 0, iDp(act, 8f))
    })
    summaryCard.addView(TextView(act).apply {
        text = "بار ماه‌های آینده"
        setTextColor(Color.parseColor("#888888"))
        textSize = 11f
        typeface = act.fontText(400)
        setPadding(0, iDp(act, 8f), 0, 0)
    })
    val forecastView = InstallmentForecastView(act, forecast)
    summaryCard.addView(forecastView, LinearLayout.LayoutParams(-1, iDp(act, 180f)))
    c.addView(summaryCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = iDp(act, 6f) })

    val nextInstallment = all.filter { it.active && isInstallmentScheduleValid(it) && it.paidCount < it.totalCount }
        .minByOrNull { it.firstDueTs }
    var nextDueCard: View? = null
    if (nextInstallment != null) {
        val nextCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(ReportTokens.card, 0, 16)
            setPadding(iDp(act, 16f), iDp(act, 14f), iDp(act, 16f), iDp(act, 14f))
        }
        val nextRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        nextRow.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(TextView(act).apply {
                text = "قسط بعدی"
                setTextColor(Color.parseColor("#8C8C8C")); textSize = 13f
                typeface = act.fontText(400)
            })
            addView(TextView(act).apply {
                text = "${nextInstallment.provider} · ${nextInstallment.title}"
                setTextColor(ReportTokens.text); textSize = 19f
                typeface = act.fontText(600)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val days = installmentDueDate(nextInstallment.firstDueTs)?.let {
            val now = Jalali.fromMillis(System.currentTimeMillis())
            val dueCal = java.util.Calendar.getInstance().apply { timeInMillis = nextInstallment.firstDueTs }
            val nowCal = java.util.Calendar.getInstance()
            fun midnight(cal: java.util.Calendar): Long {
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
                return cal.timeInMillis
            }
            kotlin.math.round((midnight(dueCal) - midnight(nowCal)) / 86400000.0).toInt()
        }
        // The next-due indicator is neutral by default and turns red only
        // during the five days leading up to (and including) the due date.
        val isUrgent = days != null && days in 0..5
        val indicatorColor = if (isUrgent) Color.parseColor("#D71921") else Color.WHITE
        nextRow.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.LEFT
            addView(TextView(act).apply {
                text = days?.let { iFa(kotlin.math.abs(it.toLong())) } ?: "—"
                textSize = 46f
                typeface = act.fontText(600)
                setTextColor(indicatorColor)
                includeFontPadding = false
                setLineSpacing(0f, 1f)
                gravity = Gravity.LEFT
            }, LinearLayout.LayoutParams(-1, -2))
            addView(TextView(act).apply {
                text = when { days == null -> "سررسید"; days < 0 -> "روز گذشته"; days == 0 -> "امروز"; else -> "روز دیگر" }
                textSize = 16f; setTextColor(indicatorColor); typeface = act.fontText(400)
                gravity = Gravity.LEFT
            }, LinearLayout.LayoutParams(-1, -2))
        })
        nextCard.addView(nextRow)
        val amountRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, iDp(act, 12f), 0, iDp(act, 10f))
        }
        val count = 5
        repeat(count) { index ->
            amountRow.addView(View(act).apply {
                background = roundBg(
                    if (isUrgent && index < (days ?: 0).coerceIn(0, 5))
                        Color.parseColor("#D71921")
                    else Color.WHITE,
                    0, 2
                )
            }, LinearLayout.LayoutParams(iDp(act, 9f), iDp(act, 9f)).apply { marginEnd = iDp(act, 4f) })
        }
        amountRow.addView(TextView(act).apply {
            text = iFmt(nextInstallment.instAmount); textSize = 26f; typeface = act.fontMono()
            setTextColor(ReportTokens.text); gravity = Gravity.RIGHT
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }, LinearLayout.LayoutParams(0, -2, 1f))
        nextCard.addView(amountRow)
        nextCard.addView(TextView(act).apply {
            text = "پرداخت قسط"; textSize = 16f; typeface = act.fontText(600)
            gravity = Gravity.CENTER; setTextColor(Color.BLACK)
            background = roundBg(Color.WHITE, 0, 20)
        }, LinearLayout.LayoutParams(-1, iDp(act, 48f)))
        nextCard.setOnClickListener {
            act.showInstallmentPaymentSheet(
                nextInstallment,
                confirmPayment = {
                    try {
                        val changed = ExtraDb.markPaid(act, nextInstallment.id)
                        if (!changed) act.toast("این قسط قبلاً پرداخت شده یا دیگر قابل پرداخت نیست")
                        changed
                    } catch (t: Throwable) {
                        android.util.Log.e("INST_CRASH", "next installment payment error", t)
                        act.toast("ثبت پرداخت ناموفق بود")
                        false
                    }
                },
                onPaid = {
                    act.toast("پرداخت قسط ثبت شد")
                    act.refresh(true)
                }
            )
        }
        nextDueCard = nextCard
        c.addView(nextCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = iDp(act, 18f)
        })
    }

    // ===== Header: date =====
    val header = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, 0, 0, iDp(act, 20f))
    }

    header.visibility = View.GONE
    c.addView(header, LinearLayout.LayoutParams(-1, 0))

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
    val providerCards = ArrayList<Pair<String, LinearLayout>>()
    val providerRemainingLabels = ArrayList<View>()
    val itemViews = ArrayList<Pair<ExtraDb.Inst, View>>()
    val monthFilterers = ArrayList<((Int?, Int?) -> Boolean)>()
    var selectedMonth: Int? = null
    var selectedCategoryId: Long? = null

    for ((providerName, items) in providerMap) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(Color.BLACK, 0, 12)
        }
        card.clipChildren = true
        card.clipToPadding = true

        // هدر گروه: نام سرویس در راست، مانده در چپ و جداکننده‌ی ظریف
        val head = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(iDp(act, 14f), iDp(act, 8f), iDp(act, 14f), 0)
        }
        val providerRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        providerRow.addView(TextView(act).apply {
            text = providerName
            setTextColor(ReportTokens.text)
            textSize = 18f
            typeface = act.fontText(600)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }, LinearLayout.LayoutParams(0, -2, 1f))

        val totalRemain = items.fold(0L) { total, inst ->
            saturatingAdd(total, inst.remainingAmount())
        }
        val remainingLabel = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        remainingLabel.addView(TextView(act).apply {
            text = "مانده"
            setTextColor(Color.parseColor("#8C8C8C"))
            textSize = 13f
            typeface = act.fontText(400)
        })
        remainingLabel.addView(TextView(act).apply {
            text = iFmt(totalRemain)
            setTextColor(Color.parseColor("#8C8C8C"))
            textSize = 15f
            typeface = act.fontMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = iDp(act, 5f) })
        providerRow.addView(remainingLabel)
        providerRemainingLabels.add(remainingLabel)
        head.addView(providerRow)
        head.addView(View(act).apply {
            setBackgroundColor(Color.parseColor("#242424"))
        }, LinearLayout.LayoutParams(-1, iDp(act, 1f)).apply {
            topMargin = iDp(act, 10f)
        })
        card.addView(head)

        // کارت‌های قسط
        val body = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(iDp(act, 14f), iDp(act, 22f), iDp(act, 14f), iDp(act, 4f))
        }
        for (inst in items.sortedBy { it.firstDueTs }) {
            val itemView = buildInstallmentCard(inst, providerName, act, onMonthFilterReady = { filter ->
                monthFilterers.add(filter)
            }) { _ ->
                try {
                    val changed = ExtraDb.markPaid(act, inst.id)
                    if (!changed) act.toast("این قسط قبلاً پرداخت شده یا دیگر قابل پرداخت نیست")
                    changed
                } catch (t: Throwable) {
                    android.util.Log.e("INST_CRASH", "markPaid error", t)
                    act.toast("ثبت پرداخت ناموفق بود")
                    false
                }
            }
            itemViews.add(inst to itemView)
            body.addView(itemView, LinearLayout.LayoutParams(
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
        providerCards.add(providerName to card)
    }
    fun applyPlanFilters() {
        val q = searchInput.text?.toString()?.trim().orEmpty()
        val selected = selectedMonth?.let { forecast.getOrNull(it) }
        providerRemainingLabels.forEach { it.visibility = if (selected == null) View.VISIBLE else View.GONE }
        itemViews.forEachIndexed { index, (inst, item) ->
            val name = (inst.provider ?: "").ifBlank { "قسط" }
            val monthMatches = monthFilterers.getOrNull(index)?.invoke(selected?.year, selected?.month) ?: (selected == null)
            item.visibility = if ((selectedCategoryId == null || inst.categoryId == selectedCategoryId) &&
                (q.isBlank() || name.contains(q, true) || inst.title.contains(q, true)) && monthMatches) View.VISIBLE else View.GONE
        }
        providerCards.forEach { (name, view) ->
            view.visibility = if (itemViews.any { (inst, item) ->
                (inst.provider ?: "").ifBlank { "قسط" } == name && item.visibility == View.VISIBLE
            }) View.VISIBLE else View.GONE
        }
    }
    forecastView.onMonth = { index ->
        selectedMonth = if (selectedMonth == index) null else index
        forecastView.selected = selectedMonth
        forecastView.invalidate()
        applyPlanFilters()
    }
    applyPlanFilters()
    searchInput.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            applyPlanFilters()
        }
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })

    // Persistent category filters; selecting one never changes installment data.
    val categoryTitle = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 2f), 0, iDp(act, 8f))
        addView(TextView(act).apply {
            text = "دسته‌ها"
            setTextColor(Color.parseColor("#777777"))
            textSize = 11f
            typeface = act.fontText(400)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(act).apply {
            text = "مدیریت دسته‌ها  ›"
            setTextColor(ReportTokens.text)
            textSize = 11f
            typeface = act.fontText(400)
            isClickable = true
            setOnClickListener { act.manageInstallmentCategories() }
        })
    }
    c.addView(categoryTitle)
    val categoryScroll = android.widget.HorizontalScrollView(act).apply {
        isHorizontalScrollBarEnabled = false
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val categoryRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val categoryViews = ArrayList<Pair<Long?, TextView>>()
    fun addCategoryChip(id: Long?, name: String) {
        val chip = TextView(act).apply {
            text = if (id == null) "■  همه  ${iFa(all.size)}" else "$name  ${iFa(all.count { it.categoryId == id })}"
            textSize = 12f
            typeface = act.fontText(400)
            gravity = Gravity.CENTER
            setPadding(iDp(act, 14f), iDp(act, 9f), iDp(act, 14f), iDp(act, 9f))
            background = roundBg(if (id == null) Color.WHITE else Color.TRANSPARENT,
                if (id == null) Color.WHITE else Color.rgb(55,55,55), 20)
            setTextColor(if (id == null) Color.BLACK else ReportTokens.text)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                selectedCategoryId = id
                categoryViews.forEach { (chipId, view) ->
                    val selected = chipId == id
                    view.background = roundBg(if (selected) Color.WHITE else Color.TRANSPARENT,
                        if (selected) Color.WHITE else Color.rgb(55,55,55), 20)
                    view.setTextColor(if (selected) Color.BLACK else ReportTokens.text)
                }
                applyPlanFilters()
            }
        }
        categoryViews.add(id to chip)
        categoryRow.addView(chip, LinearLayout.LayoutParams(-2, iDp(act, 38f)).apply {
            marginEnd = iDp(act, 7f)
        })
    }
    addCategoryChip(null, "همه")
    ExtraDb.installmentCategories(act).forEach { addCategoryChip(it.id, it.name) }
    categoryScroll.addView(categoryRow)
    c.addView(categoryScroll, LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = iDp(act, 14f)
    })
    val installmentSection = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val personalSection = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        visibility = View.GONE
    }
    val modeBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = roundBg(ReportTokens.card, 0, 14)
        setPadding(iDp(act, 4f), iDp(act, 4f), iDp(act, 4f), iDp(act, 4f))
    }
    val modeButtons = ArrayList<Pair<String, TextView>>()
    fun selectMode(mode: String) {
        modeButtons.forEach { (key, button) ->
            val selected = key == mode
            button.background = roundBg(if (selected) Color.WHITE else Color.TRANSPARENT, 0, 11)
            button.setTextColor(if (selected) Color.BLACK else ReportTokens.muted)
        }
        val installmentsMode = mode == "قسط"
        installmentSection.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        personalSection.visibility = if (installmentsMode) View.GONE else View.VISIBLE
        summaryCard.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        searchInput.visibility = if (installmentsMode && searchInput.text.isNotBlank()) View.VISIBLE else View.GONE
        header.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        categoryTitle.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        categoryScroll.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        nextDueCard?.visibility = if (installmentsMode) View.VISIBLE else View.GONE
        personalSection.childrenForMode(mode)
    }
    listOf("قسط", "بدهی", "طلب").forEach { mode ->
        val button = TextView(act).apply {
            text = mode
            gravity = Gravity.CENTER
            textSize = 13f
            typeface = act.fontText(500)
            setPadding(0, iDp(act, 10f), 0, iDp(act, 10f))
            setOnClickListener { selectMode(mode) }
        }
        modeButtons.add(mode to button)
        modeBar.addView(button, LinearLayout.LayoutParams(0, iDp(act, 40f), 1f))
    }
    c.addView(modeBar, LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = iDp(act, 8f)
    })
    // Keep the segmented mode selector directly below the header, as in the reference.
    c.removeView(modeBar)
    c.addView(modeBar, 2)
    val cardForFit = nextDueCard
    if (cardForFit != null) {
        c.post {
            val scroll = c.parent as? ScrollView
            scroll?.post {
                val overflow = (cardForFit.bottom - scroll.height).coerceAtLeast(0)
                if (overflow > 0) {
                    val halfOverflow = (overflow + 1) / 2
                    val firstGapReduction = minOf(halfOverflow, iDp(act, 18f))
                    val secondGapReduction = minOf(halfOverflow, iDp(act, 12f))
                    val modeReduction = (firstGapReduction + 1) / 2
                    val summaryTopReduction = firstGapReduction / 2
                    val summaryBottomReduction = (secondGapReduction + 1) / 2
                    val summaryMarginReduction = secondGapReduction / 2
                    val modeParams = modeBar.layoutParams as? LinearLayout.LayoutParams
                    if (modeParams != null) {
                        modeParams.bottomMargin = (iDp(act, 8f) - modeReduction).coerceAtLeast(0)
                        modeBar.layoutParams = modeParams
                    }
                    summaryCard.setPadding(
                        0,
                        (iDp(act, 10f) - summaryTopReduction).coerceAtLeast(0),
                        0,
                        (iDp(act, 6f) - summaryBottomReduction).coerceAtLeast(0)
                    )
                    val summaryParams = summaryCard.layoutParams as? LinearLayout.LayoutParams
                    if (summaryParams != null) {
                        summaryParams.bottomMargin = (iDp(act, 6f) - summaryMarginReduction).coerceAtLeast(0)
                        summaryCard.layoutParams = summaryParams
                    }
                }
            }
        }
    }
    if (all.isEmpty()) {
        installmentSection.addView(buildInstallmentsEmptyState(act), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            iDp(act, 370f)
        ))
    } else {
        installmentSection.addView(providerCol, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }
    installmentSection.setPadding(0, 0, 0, iDp(act, 100f))
    c.addView(installmentSection)

    // ===== تراز شخصی =====
    var debtSum = 0L
    var claimSum = 0L
    for (p in people.filter { it.amount != 0L }) {
        if (p.amount > 0) claimSum = saturatingAdd(claimSum, p.amount)
        else debtSum = saturatingAdd(debtSum, safeMagnitude(p.amount))
    }
    if (debtSum > 0 || claimSum > 0) {
        personalSection.addView(TextView(act).apply {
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
        personalSection.addView(bar, LinearLayout.LayoutParams(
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
        personalSection.addView(numsRow)

        // کارت‌های بدهی/طلب؛ لمس هر کارت، گزینه‌های تسویه را باز می‌کند.
        for (p in people.filter { it.amount != 0L }) {
            val type = if (p.amount > 0) "طلب" else "بدهی"
            val amountAbs = safeMagnitude(p.amount)
            val row = LinearLayout(act).apply {
                tag = if (p.amount > 0) "claim" else "debt"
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
                                    if (remaining == null) {
                                        act.toast("ثبت تسویه انجام نشد؛ دوباره تلاش کن")
                                    } else {
                                        if (remaining == 0L) act.toast("تسویه کامل ثبت شد")
                                        else act.toast("تسویه کامل انجام نشد")
                                        act.refresh(true)
                                    }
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
                                    if (remaining == null) act.toast("ثبت تسویه انجام نشد؛ دوباره تلاش کن")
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
            personalSection.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = iDp(act, 10f) })
        }
    }

    if (people.none { it.amount != 0L }) {
        personalSection.addView(TextView(act).apply {
            text = "هنوز بدهی یا طلبی ثبت نکرده‌ای"
            setTextColor(Color.parseColor("#777777"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, iDp(act, 36f), 0, iDp(act, 36f))
        })
    }
    c.addView(personalSection)
    selectMode("قسط")

    // ===== دکمه شناور (AddLever) =====

}

private fun buildInstallmentCard(
    inst: ExtraDb.Inst,
    providerName: String,
    act: MainActivity,
    onMonthFilterReady: (((Int?, Int?) -> Boolean) -> Unit)? = null,
    onPay: (isFinalPayment: Boolean) -> Boolean
): LinearLayout {
    val card = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
    }
    val valid = isInstallmentScheduleValid(inst)
    val hasRemaining = valid && inst.paidCount < inst.totalCount
    val daysUntilNext = if (hasRemaining) installmentDaysUntil(inst.firstDueTs) else Int.MAX_VALUE
    val urgent = hasRemaining && daysUntilNext <= 3
    val nextDate = if (valid) installmentDueDate(inst.firstDueTs) else null
    val remainingCount = (inst.totalCount - inst.paidCount).coerceAtLeast(0)

    // عنوان خرید در راست، نشانگر وضعیت و دکمه ویرایش در چپ.
    val titleRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val titleGroup = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    if (urgent) {
        titleGroup.addView(FrameLayout(act).apply {
            addView(View(act).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(Color.parseColor("#FF2D3A"))
                }
            }, FrameLayout.LayoutParams(iDp(act, 10f), iDp(act, 10f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(iDp(act, 16f), iDp(act, 16f)).apply {
            marginEnd = iDp(act, 4f)
        })
    }
    titleGroup.addView(TextView(act).apply {
        text = inst.title.ifBlank { "قسط" }
        setTextColor(ReportTokens.text)
        textSize = 19f
        typeface = act.fontText(600)
        includeFontPadding = false
    }, LinearLayout.LayoutParams(0, -2, 1f))
    titleRow.addView(titleGroup, LinearLayout.LayoutParams(0, -2, 1f))

    val editButton = FrameLayout(act).apply {
        background = roundBg(NC.CHIP, 0, 12)
        contentDescription = "ویرایش ${inst.title}"
        isClickable = true
        isFocusable = true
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
    titleRow.addView(editButton, LinearLayout.LayoutParams(iDp(act, 32f), iDp(act, 32f)).apply {
        marginStart = iDp(act, 8f)
    })
    card.addView(titleRow)
    var subtitleView: View? = null

    // توضیح سررسید، زیر عنوان و کاملاً راست‌چین.
    if (valid) {
        val subtitle = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, iDp(act, 12f), 0, 0)
        }
        subtitle.addView(TextView(act).apply {
            text = "بعدی"
            setTextColor(Color.parseColor("#8C8C8C"))
            textSize = 14f
            typeface = act.fontText(400)
        })
        if (nextDate != null) {
            subtitle.addView(TextView(act).apply {
                text = "${iFa(nextDate.jd)} ${Jalali.monthName(nextDate.jm)}"
                setTextColor(Color.parseColor("#8C8C8C"))
                textSize = 14f
                typeface = act.fontText(400)
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = iDp(act, 5f) })
        }
        subtitle.addView(TextView(act).apply {
            text = "${iFa(remainingCount)} قسط مانده"
            setTextColor(Color.parseColor("#8C8C8C"))
            textSize = 14f
            typeface = act.fontText(400)
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = iDp(act, 10f) })
        card.addView(subtitle)
        subtitleView = subtitle
    }

    // مبلغ و خط‌کش در یک ردیف: مبلغ چپ، تیک‌ها راست.
    val amountAndRuler = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.BOTTOM
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, iDp(act, 30f), 0, 0)
    }
    val ruler = SegmentBarView(act).apply {
        total = if (valid) inst.totalCount else 0
        paid = if (valid) inst.paidCount else 0
        this.daysUntilNext = daysUntilNext
    }
    amountAndRuler.addView(ruler, LinearLayout.LayoutParams(iDp(act, 112f), iDp(act, 30f)))
    val amountColumn = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.LEFT
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }
    amountColumn.addView(TextView(act).apply {
        text = iFmt(inst.instAmount)
        setTextColor(ReportTokens.text)
        textSize = 18f
        typeface = act.fontMono()
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        includeFontPadding = false
    })
    amountColumn.addView(TextView(act).apply {
        text = if (valid) "${iFa(inst.paidCount)} از ${iFa(inst.totalCount)} پرداخت‌شده" else "اطلاعات قسط نامعتبر"
        setTextColor(Color.parseColor("#8C8C8C"))
        textSize = 12f
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        includeFontPadding = false
        setPadding(0, iDp(act, 7f), 0, 0)
    })
    amountAndRuler.addView(amountColumn, LinearLayout.LayoutParams(0, -2, 1f).apply {
        marginStart = iDp(act, 8f)
    })
    card.addView(amountAndRuler)
    var detailsView: View? = null
    var toggleView: View? = null
    val rowMonthKeys = ArrayList<Pair<Int, Int>?>()
    val rowPaidStates = ArrayList<Boolean>()
    val rowViews = ArrayList<View>()

    if (hasRemaining) {
        // firstDueTs همیشه تاریخ قسط بعدیِ پرداخت‌نشده است؛ برای تاریخچه،
        // به تعداد اقساط پرداخت‌شده به عقب برمی‌گردیم.
        var firstDue = inst.firstDueTs
        repeat(inst.paidCount) {
            firstDue = try {
                advanceInstallmentDue(firstDue, -inst.intervalDays, inst.anchorDay)
            } catch (_: IllegalArgumentException) {
                firstDue
            }
        }

        val details = FrameLayout(act).apply {
            visibility = View.VISIBLE
            setPadding(0, iDp(act, 28f), 0, 0)
        }
        val timelineRows = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        var dueForRow = firstDue
        for (index in 0 until inst.totalCount) {
            val date = installmentDueDate(dueForRow) ?: break
            val isPaid = index < inst.paidCount
            val isNext = index == inst.paidCount
            val daysLeft = installmentDaysUntil(dueForRow)
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, iDp(act, 9f), 0, iDp(act, 9f))
                isClickable = isNext
                isFocusable = isNext
                contentDescription = if (isNext) "برای پرداخت قسط بعدی لمس کن" else null
            }
            val marker = FrameLayout(act)
            val markerShape = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                if (isPaid) {
                    setColor(Color.parseColor("#777777"))
                } else {
                    setColor(Color.BLACK)
                    setStroke(
                        iDp(act, 1.5f),
                        if (isNext) Color.parseColor("#FF2D3A") else Color.parseColor("#8C8C8C")
                    )
                }
            }
            marker.addView(View(act).apply { background = markerShape },
                FrameLayout.LayoutParams(iDp(act, 14f), iDp(act, 14f), Gravity.CENTER))
            row.addView(marker, LinearLayout.LayoutParams(iDp(act, 16f), iDp(act, 44f)))

            val info = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            info.addView(TextView(act).apply {
                text = "${iFa(date.jd)} ${Jalali.monthName(date.jm)} ${iFa(date.jy)}"
                setTextColor(ReportTokens.text)
                textSize = 16f
                typeface = act.fontText(600)
                gravity = Gravity.RIGHT
                includeFontPadding = false
            })
            val meta = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, iDp(act, 4f), 0, 0)
            }
            meta.addView(TextView(act).apply {
                text = "قسط ${iFa(index + 1)} از ${iFa(inst.totalCount)}"
                setTextColor(Color.parseColor("#8C8C8C"))
                textSize = 12f
                typeface = act.fontText(400)
                includeFontPadding = false
            })
            val statusText = when {
                isPaid -> "پرداخت‌شده"
                daysLeft < 0 -> "${iFa(kotlin.math.abs(daysLeft))} روز معوق"
                daysLeft == 0 -> "امروز"
                else -> "${iFa(daysLeft)} روز مانده"
            }
            meta.addView(TextView(act).apply {
                text = statusText
                setTextColor(
                    if (!isPaid && daysLeft <= 3) Color.parseColor("#FF2D3A")
                    else Color.parseColor("#8C8C8C")
                )
                textSize = 12f
                typeface = act.fontText(400)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = iDp(act, 8f) })
            info.addView(meta)
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = iDp(act, 32f)
            })
            row.addView(TextView(act).apply {
                text = iFmt(inst.instAmount)
                setTextColor(if (isPaid) Color.parseColor("#777777") else ReportTokens.text)
                textSize = 16f
                typeface = act.fontMono()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
            })

            if (isNext) {
                row.setOnClickListener {
                    row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    val finalPayment = inst.paidCount + 1 >= inst.totalCount
                    act.showInstallmentPaymentSheet(
                        inst,
                        confirmPayment = { onPay(finalPayment) },
                        onPaid = {
                            act.toast("پرداخت قسط ثبت شد")
                            act.refresh(true)
                        }
                    )
                }
            }
            timelineRows.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = iDp(act, 5f)
            })
            rowViews.add(row)
            rowMonthKeys.add(date.jy to date.jm)
            rowPaidStates.add(isPaid)
            if (index < inst.totalCount - 1) {
                dueForRow = try {
                    advanceInstallmentDue(dueForRow, inst.intervalDays, inst.anchorDay)
                } catch (_: IllegalArgumentException) {
                    break
                }
            }
        }

        val rail = View(act).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#333333"), Color.parseColor("#333333"), Color.TRANSPARENT)
            )
        }
        details.addView(rail, FrameLayout.LayoutParams(iDp(act, 1f), -1, Gravity.RIGHT).apply {
            rightMargin = iDp(act, 7f)
            topMargin = iDp(act, 31f)
        })
        details.addView(timelineRows, FrameLayout.LayoutParams(-1, -2))

        val initiallyVisible = 2
        rowViews.forEachIndexed { index, view ->
            if (index >= initiallyVisible) view.visibility = View.GONE
        }
        card.addView(details)
        detailsView = details

        if (rowViews.size > initiallyVisible) {
            val toggle = TextView(act).apply {
                text = "نمایش همه‌ی ${iFa(inst.totalCount)} قسط ↓"
                textSize = 12f
                setTextColor(Color.parseColor("#8C8C8C"))
                typeface = act.fontText(400)
                setPadding(0, iDp(act, 7f), 0, iDp(act, 8f))
                setOnClickListener {
                    val expand = rowViews.any { it.visibility == View.GONE }
                    rowViews.forEachIndexed { index, view ->
                        view.visibility = if (expand || index < initiallyVisible) View.VISIBLE else View.GONE
                    }
                    text = if (expand) "نمایش دو قسط ↑" else "نمایش همه‌ی ${iFa(inst.totalCount)} قسط ↓"
                }
            }
            card.addView(toggle)
            toggleView = toggle
        }
    } else {
        card.addView(TextView(act).apply {
            text = if (valid) "تمام اقساط پرداخت شده" else "اطلاعات قسط نامعتبر است"
            setTextColor(Color.parseColor("#8C8C8C"))
            textSize = 12f
            typeface = act.fontText(400)
            setPadding(0, iDp(act, 16f), 0, 0)
        })
    }

    onMonthFilterReady?.invoke { year, month ->
        if (year == null || month == null) {
            titleRow.visibility = View.VISIBLE
            subtitleView?.visibility = View.VISIBLE
            amountAndRuler.visibility = View.VISIBLE
            detailsView?.visibility = View.VISIBLE
            toggleView?.visibility = View.VISIBLE
            rowViews.forEachIndexed { index, view ->
                view.visibility = if (index < 2) View.VISIBLE else View.GONE
            }
            true
        } else {
            titleRow.visibility = View.GONE
            subtitleView?.visibility = View.GONE
            amountAndRuler.visibility = View.GONE
            detailsView?.visibility = if (rowViews.isEmpty()) View.GONE else View.VISIBLE
            toggleView?.visibility = View.GONE
            val current = Jalali.fromMillis(System.currentTimeMillis())
            val currentIndex = current?.let { it.jy * 12 + it.jm - 1 } ?: Int.MIN_VALUE
            val targetIndex = year * 12 + month - 1
            var found = false
            rowViews.forEachIndexed { index, view ->
                val key = rowMonthKeys.getOrNull(index)
                val dueIndex = key?.let { it.first * 12 + it.second - 1 }
                val projectedIndex = dueIndex?.let { maxOf(currentIndex, it) }
                val visible = rowPaidStates.getOrNull(index) == false && projectedIndex == targetIndex
                view.visibility = if (visible) View.VISIBLE else View.GONE
                if (visible) found = true
            }
            found
        }
    }
    return card
}

private fun LinearLayout.childrenForMode(mode: String) {
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        val tag = child.tag as? String
        child.visibility = if (tag == null || tag == mode) View.VISIBLE else View.GONE
    }
}

private class InstallmentForecastView(
    context: android.content.Context,
    private val months: List<InstallmentForecastMonth>
) : View(context) {
    var onMonth: ((Int) -> Unit)? = null
    var selected: Int? = null
    init {
        isClickable = true
        isFocusable = true
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = iDpf(context, 11f)
        typeface = context.fontText(400)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = iDpf(context, 15f)
        typeface = context.fontMono()
    }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = iDpf(context, 12f)
        typeface = context.fontText(400)
    }
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragged = false
    private var scrollOffset = 0f
    private var snapAnimator: ValueAnimator? = null
    private var growAnimator: ValueAnimator? = null
    private var hasStartedGrow = false
    private var growElapsedMs = 0f
    private val monthStep get() = iDpf(context, 56f)
    private val horizontalPadding get() = iDpf(context, 8f)
    private val contentWidth: Float
        get() = if (months.size > 6) maxOf(width.toFloat(), horizontalPadding * 2f + monthStep * months.size) else width.toFloat()
    private val maxScroll: Float get() = (contentWidth - width).coerceAtLeast(0f)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scrollOffset = maxScroll
        if (w > 0 && h > 0 && !hasStartedGrow) {
            hasStartedGrow = true
            val motionOff = try {
                android.provider.Settings.Global.getFloat(
                    context.contentResolver,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) == 0f
            } catch (_: Throwable) { false }
            if (motionOff || months.isEmpty()) {
                growElapsedMs = Float.MAX_VALUE
            } else {
                val staggerMs = 35L
                val columnDurationMs = 420L
                val totalDuration = columnDurationMs + (months.size - 1).coerceAtLeast(0) * staggerMs
                growElapsedMs = 0f
                growAnimator?.cancel()
                growAnimator = ValueAnimator.ofFloat(0f, totalDuration.toFloat()).apply {
                    duration = totalDuration
                    interpolator = android.view.animation.LinearInterpolator()
                    addUpdateListener {
                        growElapsedMs = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        growAnimator?.cancel()
        snapAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun snapToNearestMonth() {
        if (maxScroll <= 0f || months.size <= 6) {
            scrollOffset = 0f
            invalidate()
            return
        }
        val step = monthStep
        val monthShift = ((maxScroll - scrollOffset) / step).toInt()
        val nearest = kotlin.math.round((maxScroll - scrollOffset) / step).toInt()
            .coerceIn(0, months.lastIndex)
        val target = (maxScroll - nearest * step).coerceIn(0f, maxScroll)
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(scrollOffset, target).apply {
            duration = 180L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { scrollOffset = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (months.isEmpty()) return false
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                snapAnimator?.cancel()
                downX = event.x; lastX = event.x; downY = event.y; dragged = false
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                if (kotlin.math.abs(event.x - downX) > iDpf(context, 8f) &&
                    kotlin.math.abs(event.x - downX) > kotlin.math.abs(event.y - downY)) dragged = true
                if (dragged && maxScroll > 0f) {
                    // Month zero (current month) stays on the right; dragging right reveals later months.
                    scrollOffset = (scrollOffset - dx).coerceIn(0f, maxScroll)
                    invalidate()
                }
                lastX = event.x
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                if (dragged) {
                    snapToNearestMonth()
                } else {
                    val pad = horizontalPadding
                    val slot = if (months.size > 6) monthStep else (width - pad * 2f) / months.size.coerceAtLeast(1)
                    val virtualX = event.x + scrollOffset
                    val index = ((contentWidth - pad - virtualX) / slot).toInt().coerceIn(0, months.lastIndex)
                    performClick()
                    onMonth?.invoke(index)
                }
                return true
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                if (dragged) snapToNearestMonth()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (months.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = horizontalPadding
        val headerY = iDpf(context, 17f)
        val plotTop = iDpf(context, 35f)
        val labelBase = h - iDpf(context, 17f)
        val bottom = labelBase - iDpf(context, 20f)
        // Keep a little breathing room above the tallest marker so endpoint circles
        // remain fully visible, while scaling every column down consistently.
        val plotHeight = ((bottom - plotTop) - iDpf(context, 16f)).coerceAtLeast(iDpf(context, 35f))
        val selectedIndex = (selected ?: 0).coerceIn(0, months.lastIndex)
        val chosen = months[selectedIndex]
        headerPaint.textAlign = Paint.Align.RIGHT
        headerPaint.color = Color.rgb(145,145,145)
        canvas.drawText(Jalali.monthName(chosen.month), w - pad, headerY, headerPaint)
        valuePaint.textAlign = Paint.Align.LEFT
        valuePaint.color = Color.WHITE
        canvas.drawText(iFmt(chosen.amount), pad, headerY + iDpf(context, 1f), valuePaint)

        // Fixed dotted texture; only the month columns and labels move horizontally.
        val spacing = iDpf(context, 9f)
        dotPaint.alpha = 42
        var dy = plotTop
        while (dy <= bottom) {
            var dx = pad
            while (dx <= w - pad) {
                canvas.drawCircle(dx, dy, iDpf(context, 1.1f), dotPaint)
                dx += spacing
            }
            dy += spacing
        }

        val maxAmount = months.maxOfOrNull { it.amount }?.coerceAtLeast(1L) ?: 1L
        val slot = if (months.size > 6) monthStep else (w - pad * 2f) / months.size
        canvas.save()
        canvas.clipRect(0f, plotTop - iDpf(context, 8f), w, h)
        canvas.translate(-scrollOffset, 0f)
        months.forEachIndexed { index, month ->
            val x = contentWidth - pad - slot * (index + 0.5f)
            val amount = month.amount.coerceAtLeast(0L)
            val targetY = if (amount == 0L) bottom else bottom - plotHeight *
                (amount.toDouble() / maxAmount.toDouble()).toFloat().coerceIn(0f, 1f)
            // Each column grows from the baseline with a subtle stagger. The
            // endpoint marker follows the line so it never pops in separately.
            val columnProgress = if (growElapsedMs == Float.MAX_VALUE) 1f else {
                val raw = ((growElapsedMs - index * 35f) / 420f).coerceIn(0f, 1f)
                1f - (1f - raw) * (1f - raw) * (1f - raw)
            }
            val y = bottom + (targetY - bottom) * columnProgress
            val isSelected = selected != null && index == selectedIndex
            val isCurrentMonth = index == 0
            linePaint.style = Paint.Style.STROKE
            linePaint.strokeWidth = iDpf(context, 3f)
            linePaint.strokeCap = Paint.Cap.ROUND
            linePaint.color = when {
                isCurrentMonth && !isSelected -> Color.parseColor("#FF2D3A")
                isSelected -> Color.WHITE
                else -> Color.argb(153, 255, 255, 255)
            }
            if (amount > 0L) canvas.drawLine(x, bottom, x, y, linePaint)
            linePaint.style = Paint.Style.FILL
            linePaint.color = when {
                isSelected -> Color.WHITE
                isCurrentMonth && !isSelected -> Color.parseColor("#FF2D3A")
                amount == 0L -> Color.rgb(105,105,105)
                else -> Color.argb(153,255,255,255)
            }
            canvas.drawCircle(x, y, iDpf(context, 7f), linePaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = if (isSelected) Color.WHITE else Color.rgb(135,135,135)
            val monthName = Jalali.monthName(month.month).let {
                if (it == "اردیبهشت" && slot < textPaint.measureText(it) + iDpf(context, 5f)) "اردیـ" else it
            }
            canvas.drawText(monthName, x, labelBase, textPaint)
            if (index == 0) {
                textPaint.textSize = iDpf(context, 9f)
                canvas.drawText("این ماه", x, labelBase + iDpf(context, 12f), textPaint)
                textPaint.textSize = iDpf(context, 11f)
            }
        }
        canvas.restore()
        // The dotted field itself provides the baseline texture; no extra ruler is drawn.
    }
}

private class SegmentBarView(private val c: android.content.Context) : View(c) {
    var total = 0
    var paid = 0
    var daysUntilNext = Int.MAX_VALUE
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radius = iDpf(c, 1.2f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (total <= 0 || width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = iDpf(c, if (total >= 24) 1.5f else 8f)
        val tickWidth = minOf(iDpf(c, 3f), (w - gap * (total - 1)) / total).coerceAtLeast(iDpf(c, 1.2f))
        val shortHeight = iDpf(c, 8f).coerceAtMost(h)
        val longHeight = iDpf(c, 27f).coerceAtMost(h)

        for (index in 0 until total) {
            val isPaid = index < paid
            val isNext = index == paid
            val overdue = isNext && daysUntilNext < 0
            val urgent = isNext && daysUntilNext in 0..3
            val markHeight = if (isNext) longHeight else shortHeight
            val right = w - index * (tickWidth + gap)
            val rect = RectF(right - tickWidth, h - markHeight, right, h)
            p.style = Paint.Style.FILL
            p.color = when {
                isPaid -> Color.WHITE
                overdue || urgent -> Color.parseColor("#FF2D3A")
                isNext -> Color.WHITE
                else -> Color.parseColor("#555555")
            }
            canvas.drawRoundRect(rect, radius, radius, p)
            if (overdue) {
                canvas.save()
                canvas.clipRect(rect)
                p.color = Color.parseColor("#FF2D3A")
                p.alpha = 170
                p.strokeWidth = iDpf(c, 1f)
                var x = rect.left - markHeight
                while (x < rect.right + markHeight) {
                    canvas.drawLine(x, rect.bottom, x + markHeight, rect.top, p)
                    x += iDpf(c, 3f)
                }
                p.alpha = 255
                canvas.restore()
            }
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
        p.color = ReportTokens.red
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
