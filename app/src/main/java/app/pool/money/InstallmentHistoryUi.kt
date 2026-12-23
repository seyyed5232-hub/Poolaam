package app.pool.money

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

private data class PoolaamHistoryEvent(
    val id: Long,
    val type: String,
    val title: String,
    val subtitle: String,
    val amount: Long,
    val timestamp: Long?
)

private fun historyDp(c: android.content.Context, value: Float): Int =
    android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_DIP, value, c.resources.displayMetrics
    ).toInt()

private fun historyFa(value: Int): String = value.toString().map { ch ->
    if (ch in '0'..'9') ('۰' + (ch - '0')) else ch
}.joinToString("")

private fun historyAmount(value: Long): String = String.format(Locale.US, "%,d", value)

private fun MainActivity.historyGrotesk(): Typeface = hero("0", PoolTypography.HERO, Color.WHITE).typeface

private fun historyBackground(color: Int, radius: Float, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (stroke != null) setStroke(1, stroke)
    }

private class HistoryTimelineFrame(context: android.content.Context) : FrameLayout(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(48, 48, 48)
        strokeWidth = historyDp(context, 1f).toFloat()
    }
    var showLine = true

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showLine) return
        val x = width - historyDp(context, 4f).toFloat()
        canvas.drawLine(x, historyDp(context, 7f).toFloat(), x, height.toFloat() - historyDp(context, 10f).toFloat(), linePaint)
    }
}

internal fun MainActivity.buildInstallmentHistory(c: LinearLayout) {
    c.removeAllViews()
    c.setBackgroundColor(Color.BLACK)

    val events = ArrayList<PoolaamHistoryEvent>()

    // Installment payments are stored as immutable snapshots so later edits or
    // deletion of a plan cannot rewrite the history that has already happened.
    ExtraDb.installmentPayments(this).forEach { payment ->
        val subtitle = if (payment.isLegacy) {
            "${payment.provider} · ${historyFa(payment.installmentNumber)} قسط پرداخت‌شده · تاریخ دقیق ثبت نشده"
        } else if (payment.installmentNumber >= payment.totalCount) {
            "${payment.provider} · قسط آخر پرداخت شد"
        } else {
            "${payment.provider} · قسط پرداخت شد"
        }
        events.add(
            PoolaamHistoryEvent(
                payment.id, "اقساط", payment.title, subtitle, payment.amount,
                if (payment.isLegacy) null else payment.paidAt
            )
        )
    }

    // Every recorded settlement is a separate timeline event.
    ExtraDb.personEntries(this).forEach { entry ->
        val settlements = ExtraDb.personSettlements(this, entry.id)
            .sortedWith(compareBy<ExtraDb.PersonSettlement> { it.settledAt }.thenBy { it.id })
        val finalSettlementId = if (entry.remainingAmount == 0L) settlements.lastOrNull()?.id else null
        settlements.forEach { settlement ->
            val isFinal = if (settlement.remainingAfter >= 0L) {
                settlement.remainingAfter == 0L
            } else {
                settlement.id == finalSettlementId
            }
            val isDebt = (settlement.direction.ifBlank { entry.direction }) == "debt"
            val personName = settlement.personName.ifBlank { entry.personName }
            val title = if (isDebt) "تسویه بدهی با $personName" else "دریافت از $personName"
            val typeLabel = if (isDebt) "بدهی" else "طلب"
            val stateLabel = if (isFinal) "تسویه کامل" else "تسویه جزئی"
            events.add(
                PoolaamHistoryEvent(
                    settlement.id,
                    if (isDebt) "بدهی" else "طلب",
                    title,
                    "$typeLabel · $stateLabel",
                    settlement.amount,
                    settlement.settledAt
                )
            )
        }
    }

    var newestFirst = true
    val total = events.fold(0L) { sum, event ->
        if (event.amount > Long.MAX_VALUE - sum) Long.MAX_VALUE else sum + event.amount
    }

    fun label(value: String, size: Float, color: Int, weight: Int = 400) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = this@buildInstallmentHistory.fontText(weight)
        includeFontPadding = false
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, historyDp(this@buildInstallmentHistory, 4f), 0, historyDp(this@buildInstallmentHistory, 20f))
    }
    val heading = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        addView(TextView(this@buildInstallmentHistory).apply {
            text = "سوابق"
            textSize = PoolTypography.TITLE
            setTextColor(Color.rgb(238, 238, 238))
            typeface = this@buildInstallmentHistory.fontText(500)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            includeFontPadding = false
        })
    }
    top.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
    val back = FrameLayout(this).apply {
        background = historyBackground(Color.rgb(21, 21, 21), historyDp(this@buildInstallmentHistory, 12f).toFloat())
        isClickable = true
        isFocusable = true
        contentDescription = "بازگشت"
        addView(TextView(this@buildInstallmentHistory).apply {
            text = "‹"
            textSize = PoolTypography.FEATURE
            setTextColor(Color.rgb(221, 221, 221))
            gravity = Gravity.CENTER
            includeFontPadding = false
        }, FrameLayout.LayoutParams(historyDp(this@buildInstallmentHistory, 38f), historyDp(this@buildInstallmentHistory, 38f)))
        setOnClickListener {
            installmentsHistoryOpen = false
            refresh(true)
        }
    }
    top.addView(back, LinearLayout.LayoutParams(historyDp(this@buildInstallmentHistory, 38f), historyDp(this@buildInstallmentHistory, 38f)))
    c.addView(top)

    val summary = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = historyBackground(Color.rgb(16, 16, 16), historyDp(this@buildInstallmentHistory, 17f).toFloat())
        setPadding(
            historyDp(this@buildInstallmentHistory, 16f), historyDp(this@buildInstallmentHistory, 16f),
            historyDp(this@buildInstallmentHistory, 16f), historyDp(this@buildInstallmentHistory, 16f)
        )
    }
    summary.addView(label("مجموع پرداخت‌شده در تاریخچه", PoolTypography.CAPTION, Color.rgb(136, 136, 136)))
    summary.addView(hero(historyAmount(total), PoolTypography.HERO, Color.rgb(238, 238, 238)).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.RIGHT
        textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        setPadding(0, historyDp(this@buildInstallmentHistory, 4f), 0, 0)
    })
    summary.addView(label("تومان · ${historyFa(events.size)} رویداد ثبت‌شده", PoolTypography.CAPTION, Color.rgb(119, 119, 119)).apply {
        setPadding(0, historyDp(this@buildInstallmentHistory, 4f), 0, 0)
    })
    c.addView(summary, LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = historyDp(this@buildInstallmentHistory, 17f)
    })

    val filterRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val filterNames = listOf("همه", "اقساط", "بدهی", "طلب")
    val timeline = HistoryTimelineFrame(this)
    fun renderTimeline() {
        val selected = installmentsHistoryFilter
        filterRow.removeAllViews()
        filterNames.forEachIndexed { index, name ->
            val active = selected == name
            val chip = TextView(this).apply {
                text = name
                textSize = PoolTypography.CAPTION
                typeface = this@buildInstallmentHistory.fontText(500)
                setTextColor(if (active) Color.BLACK else Color.rgb(153, 153, 153))
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(historyDp(this@buildInstallmentHistory, 12f), historyDp(this@buildInstallmentHistory, 7f),
                    historyDp(this@buildInstallmentHistory, 12f), historyDp(this@buildInstallmentHistory, 7f))
                background = historyBackground(
                    if (active) Color.rgb(238, 238, 238) else Color.rgb(17, 17, 17),
                    historyDp(this@buildInstallmentHistory, 10f).toFloat(),
                    if (active) Color.rgb(238, 238, 238) else Color.rgb(41, 41, 41)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    installmentsHistoryFilter = name
                    renderTimeline()
                }
            }
            filterRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                if (index > 0) marginEnd = historyDp(this@buildInstallmentHistory, 7f)
            })
        }

        val sortedEvents = events.sortedWith(
            compareBy<PoolaamHistoryEvent> { it.timestamp == null }
                .thenBy { if (newestFirst) -(it.timestamp ?: 0L) else (it.timestamp ?: 0L) }
                .thenBy { if (newestFirst) -it.id else it.id }
        )
        val visible = if (selected == "همه") sortedEvents else sortedEvents.filter { it.type == selected }
        timeline.showLine = false
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            clipChildren = false
        }

        // Keep the existing event order, but split the visual timeline into
        // independent month segments so each month has its own vertical line.
        val monthGroups = LinkedHashMap<String, MutableList<PoolaamHistoryEvent>>()
        visible.forEach { event ->
            val key = event.timestamp?.let { ts ->
                try {
                    val date = Jalali.fromMillis(ts)
                    "${date.jy}/${date.jm}"
                } catch (_: IllegalArgumentException) { "unknown" }
            } ?: "unknown"
            monthGroups.getOrPut(key) { ArrayList() }.add(event)
        }

        if (visible.isEmpty()) {
            content.addView(label(
                if (events.isEmpty()) "هنوز رویدادی در تاریخچه ثبت نشده." else "در این دسته رویدادی ثبت نشده.",
                12f, Color.rgb(119, 119, 119)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, historyDp(this@buildInstallmentHistory, 30f), 0, historyDp(this@buildInstallmentHistory, 24f))
            })
        } else {
            monthGroups.entries.forEachIndexed { monthIndex, (monthKey, monthEvents) ->
                val monthFrame = HistoryTimelineFrame(this).apply { showLine = true }
                val monthContent = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    clipChildren = false
                    setPadding(0, 0, historyDp(this@buildInstallmentHistory, 17f), 0)
                }

                val dayGroups = LinkedHashMap<String, MutableList<PoolaamHistoryEvent>>()
                monthEvents.forEach { event ->
                    val dayKey = event.timestamp?.let { ts ->
                        try {
                            val date = Jalali.fromMillis(ts)
                            "${date.jy}/${date.jm}/${date.jd}"
                        } catch (_: IllegalArgumentException) { "unknown" }
                    } ?: "unknown"
                    dayGroups.getOrPut(dayKey) { ArrayList() }.add(event)
                }

                dayGroups.forEach { (dayKey, dayEvents) ->
                    val dateTitle = if (dayKey == "unknown") {
                        "سوابق قدیمی · تاریخ نامشخص"
                    } else {
                        val first = dayEvents.first()
                        val date = Jalali.fromMillis(first.timestamp!!)
                        val today = Jalali.fromMillis(System.currentTimeMillis())
                        val prefix = when {
                            date.jy == today.jy && date.jm == today.jm && date.jd == today.jd -> "امروز · "
                            else -> ""
                        }
                        "$prefix${historyFa(date.jd)} ${Jalali.monthName(date.jm)} ${historyFa(date.jy)}"
                    }
                    val dayRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutDirection = View.LAYOUT_DIRECTION_RTL
                        clipChildren = false
                        setPadding(0, historyDp(this@buildInstallmentHistory, 14f), 0, historyDp(this@buildInstallmentHistory, 8f))
                    }
                    dayRow.addView(View(this).apply {
                        background = historyBackground(Color.rgb(102, 102, 102), 100f)
                        translationX = historyDp(this@buildInstallmentHistory, 14f).toFloat()
                    }, LinearLayout.LayoutParams(historyDp(this@buildInstallmentHistory, 7f), historyDp(this@buildInstallmentHistory, 7f)).apply {
                        marginEnd = historyDp(this@buildInstallmentHistory, 8f)
                    })
                    dayRow.addView(label(dateTitle, PoolTypography.CAPTION, Color.rgb(136, 136, 136)))
                    monthContent.addView(dayRow)

                    dayEvents.forEach { event ->
                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutDirection = View.LAYOUT_DIRECTION_RTL
                            background = historyBackground(Color.rgb(16, 16, 16), historyDp(this@buildInstallmentHistory, 14f).toFloat())
                            setPadding(
                                historyDp(this@buildInstallmentHistory, 13f), historyDp(this@buildInstallmentHistory, 13f),
                                historyDp(this@buildInstallmentHistory, 13f), historyDp(this@buildInstallmentHistory, 13f)
                            )
                        }
                        card.addView(View(this).apply {
                            background = historyBackground(Color.parseColor("#E5202A"), 100f)
                        }, LinearLayout.LayoutParams(historyDp(this@buildInstallmentHistory, 8f), historyDp(this@buildInstallmentHistory, 8f)).apply {
                            marginEnd = historyDp(this@buildInstallmentHistory, 11f)
                        })
                        val main = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutDirection = View.LAYOUT_DIRECTION_RTL
                        }
                        main.addView(label(event.title, PoolTypography.BODY, Color.rgb(238, 238, 238), 500))
                        main.addView(label(event.subtitle, PoolTypography.CAPTION, Color.rgb(119, 119, 119)).apply {
                            setPadding(0, historyDp(this@buildInstallmentHistory, 3f), 0, 0)
                        })
                        card.addView(main, LinearLayout.LayoutParams(0, -2, 1f))
                        card.addView(TextView(this).apply {
                            text = historyAmount(event.amount)
                            textSize = PoolTypography.CARD
                            typeface = this@buildInstallmentHistory.fontMono()
                            setTextColor(Color.rgb(238, 238, 238))
                            layoutDirection = View.LAYOUT_DIRECTION_LTR
                            gravity = Gravity.CENTER_VERTICAL or Gravity.LEFT
                            includeFontPadding = false
                        }, LinearLayout.LayoutParams(-2, -2).apply {
                            marginStart = historyDp(this@buildInstallmentHistory, 8f)
                        })
                        monthContent.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                            bottomMargin = historyDp(this@buildInstallmentHistory, 8f)
                        })
                    }
                }

                monthFrame.addView(monthContent, FrameLayout.LayoutParams(-1, -2))
                content.addView(monthFrame, LinearLayout.LayoutParams(-1, -2).apply {
                    if (monthIndex > 0) topMargin = historyDp(this@buildInstallmentHistory, 12f)
                })
            }
        }

        timeline.removeAllViews()
        timeline.addView(content, FrameLayout.LayoutParams(-1, -2))
    }

    c.addView(filterRow, LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = historyDp(this@buildInstallmentHistory, 2f)
    })
    val sortIndicator = View(this).apply {
        background = historyBackground(Color.parseColor("#E5202A"), 100f)
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val sortButton = TextView(this).apply {
        text = "↓"
        textSize = PoolTypography.LARGE_TITLE
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(221, 221, 221))
        background = historyBackground(Color.rgb(21, 21, 21), historyDp(this@buildInstallmentHistory, 9f).toFloat())
        contentDescription = "جدیدترین ابتدا؛ تغییر به قدیمی‌ترین ابتدا"
        isClickable = true
        isFocusable = true
        setOnClickListener {
            sortIndicator.visibility = View.VISIBLE
            newestFirst = !newestFirst
            text = if (newestFirst) "↓" else "↑"
            contentDescription = if (newestFirst) "جدیدترین ابتدا؛ تغییر به قدیمی‌ترین ابتدا" else "قدیمی‌ترین ابتدا؛ تغییر به جدیدترین ابتدا"
            renderTimeline()
        }
    }
    val sectionHead = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(historyDp(this@buildInstallmentHistory, 1f), historyDp(this@buildInstallmentHistory, 18f), 0, historyDp(this@buildInstallmentHistory, 2f))
        addView(label("رویدادها", PoolTypography.BODY, Color.rgb(238, 238, 238), 500), LinearLayout.LayoutParams(0, -2, 1f))
        val sortContainer = FrameLayout(this@buildInstallmentHistory).apply {
            clipChildren = false
            clipToPadding = false
            addView(sortButton, FrameLayout.LayoutParams(-1, -1))
            addView(sortIndicator, FrameLayout.LayoutParams(
                historyDp(this@buildInstallmentHistory, 7f), historyDp(this@buildInstallmentHistory, 7f),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = -historyDp(this@buildInstallmentHistory, 4f) })
        }
        addView(sortContainer, LinearLayout.LayoutParams(historyDp(this@buildInstallmentHistory, 36f), historyDp(this@buildInstallmentHistory, 32f)))
    }
    c.addView(sectionHead)
    // The filter row is interactive; only the timeline contents are replaced on selection.
    c.addView(timeline, LinearLayout.LayoutParams(-1, -2))
    renderTimeline()
}
