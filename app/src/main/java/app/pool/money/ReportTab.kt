package app.pool.money

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

internal object ReportState {
    var period: ReportPeriod = ReportPeriod.MONTH
    var offset: Int = 0
    var accountId: Long? = null
    var selectedCategory: Int = -1
    var selectedRow: Int = -1
    var sortByAmount: Boolean = false
    var compareOn: Boolean = false
}

private fun isMotionOff(c: Context): Boolean = try {
    Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Throwable) { false }

private fun fmtNum(n: Long): String = String.format(Locale.US, "%,d", n)

private fun faDigit(n: Long): String {
    val s = n.toString()
    val sb = StringBuilder(s.length)
    for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    return sb.toString()
}

private fun saveAccountId(c: Context, id: Long?) {
    val sp = c.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
    sp.edit().putLong("account_id", id ?: -1L).apply()
}

private fun getSavedAccountId(c: Context): Long? {
    val sp = c.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
    val v = sp.getLong("account_id", -1L)
    return if (v < 0) null else v
}

private fun roundBgTop(color: Int, radiusDp: Int): GradientDrawable {
    val d = android.content.res.Resources.getSystem().displayMetrics.density
    val r = radiusDp * d
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    return g
}

private class FilterIconView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CFCFCF")
        style = Paint.Style.STROKE
        strokeWidth = dpf(c, 1.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val s = minOf(w, h) / 24f
        canvas.save(); canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f); canvas.scale(s, s)
        canvas.drawLine(4f, 7f, 13f, 7f, p); canvas.drawLine(17f, 7f, 20f, 7f, p)
        canvas.drawLine(4f, 17f, 7f, 17f, p); canvas.drawLine(11f, 17f, 20f, 17f, p)
        canvas.drawCircle(15f, 7f, 2f, p); canvas.drawCircle(9f, 17f, 2f, p)
        canvas.restore()
    }
}

private fun MainActivity.fontSpaceMono(): Typeface {
    return try { Typeface.createFromAsset(assets, "space_mono_regular.ttf") } catch (_: Throwable) { Typeface.MONOSPACE }
}

private fun MainActivity.fontGroteskLight(): Typeface {
    return try { Typeface.createFromAsset(assets, "space_grotesk_light.ttf") } catch (_: Throwable) { Typeface.DEFAULT }
}

private class RowViewHolder(
    val index: Int,
    val root: LinearLayout,
    val label: TextView,
    val amount: TextView,
    val fillLine: View,
    val fillCat: View,
    val tick: View,
    val expandHost: FrameLayout
)

internal class ReportScreen(private val act: MainActivity) {

    private val motionOff = isMotionOff(act)
    private var data: ReportData = ReportRepo.loadReport(act, ReportState.period, ReportState.offset, ReportState.accountId)
    private val accounts = Repo.accounts(act)

    private var accNameTv: TextView? = null
    private var filterDot: View? = null
    private var mainHolder: FrameLayout? = null

    private val periodOrder = arrayOf(ReportPeriod.DAY, ReportPeriod.WEEK, ReportPeriod.MONTH, ReportPeriod.YEAR)
    private val periodWords = arrayOf("روز", "هفته", "ماه", "سال")

    private var phraseView: ReportPhraseView? = null
    private var periodDots: Array<View> = emptyArray()

    private var rangeTv: TextView? = null
    private var prevArrow: TextView? = null
    private var nextArrow: TextView? = null

    private var currentHeroNum: TextView? = null
    private var currentHeroLabel: TextView? = null
    private var currentHeroSub: TextView? = null
    private var currentStrip: ShareStripView? = null
    private var currentLegend: LinearLayout? = null
    private var currentStripHint: TextView? = null
    private var currentRows: LinearLayout? = null
    private var currentRowViews: ArrayList<RowViewHolder> = ArrayList()

    fun build(c: LinearLayout) {
        ReportState.accountId = getSavedAccountId(act)
        ReportState.offset = ReportState.offset.coerceIn(0, ReportCalc.maxOffset(ReportState.period))

        // ===== Header =====
        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val titleWrap = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
        }
        titleWrap.addView(TextView(act).apply {
            text = "گزارش"
            setTextColor(ReportTokens.text)
            textSize = ReportTokens.titleSize
            typeface = act.fontText(600)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        })
        accNameTv = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.subtitleSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            height = dp(act, 16)
            gravity = Gravity.RIGHT
        }
        titleWrap.addView(accNameTv)
        header.addView(titleWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val filterBtn = FrameLayout(act).apply {
            background = roundBg(ReportTokens.card, 0, ReportTokens.filterBtnRadius)
        }
        filterBtn.addView(FilterIconView(act), FrameLayout.LayoutParams(dp(act, 20), dp(act, 20), Gravity.CENTER))
        filterDot = View(act).apply { background = roundBg(ReportTokens.red, 0, 1) }
        filterBtn.addView(filterDot, FrameLayout.LayoutParams(dp(act, 6), dp(act, 6), Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = dp(act, 8); topMargin = dp(act, 8)
        })
        header.addView(filterBtn, LinearLayout.LayoutParams(dp(act, 40), dp(act, 40)))
        c.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ===== Phrase view: «خرج این [کلمه]» + خط + مربع قرمز، با Canvas =====
        val phraseWrap = FrameLayout(act).apply {
            setPadding(0, dp(act, 24), 0, 0)
        }
        val pv = ReportPhraseView(act).apply {
            preText = "خرج"
            inText = "این"
            wordText = periodWords[periodIndex(ReportState.period)]
            showIn = ReportState.offset == 0
            onClickWord = { cyclePeriod() }
        }
        phraseView = pv
        phraseWrap.addView(pv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        c.addView(phraseWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ===== نقطه‌ها =====
        val dotsRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 4), 0, 0)
        }
        val dots = ArrayList<View>()
        for (i in 0..3) {
            val dot = View(act).apply { background = roundBg(ReportTokens.dim, 0, 0) }
            dots.add(dot)
            dotsRow.addView(dot, LinearLayout.LayoutParams(dp(act, 5), dp(act, 5)).apply {
                marginStart = dp(act, 3); marginEnd = dp(act, 3)
            })
        }
        periodDots = dots.toTypedArray()
        c.addView(dotsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ===== ردیف بازه: راست‌چین، [فلش جلو (‹)] [متن] [فلش عقب (›)] =====
        val rangeRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(act, 8), 0, 0)
        }

        nextArrow = TextView(act).apply {
            text = "‹"
            textSize = 24f
            typeface = act.fontSpaceMono()
            gravity = Gravity.CENTER
            setPadding(dp(act, 8), dp(act, 8), 0, dp(act, 8))
            setOnClickListener {
                if (data.canGoPrev) { ReportState.offset += 1; reload() }
            }
        }
        prevArrow = TextView(act).apply {
            text = "›"
            textSize = 24f
            typeface = act.fontSpaceMono()
            gravity = Gravity.CENTER
            setPadding(0, dp(act, 8), dp(act, 8), dp(act, 8))
            setOnClickListener {
                if (ReportState.offset > 0) { ReportState.offset -= 1; reload() }
            }
        }
        rangeTv = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = 13f
            typeface = act.fontSpaceMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }

        rangeRow.addView(nextArrow)
        rangeRow.addView(rangeTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(act, 4); marginEnd = dp(act, 4)
        })
        rangeRow.addView(prevArrow)
        c.addView(rangeRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ===== Host =====
        mainHolder = FrameLayout(act)
        c.addView(mainHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        filterBtn.setOnClickListener { openAccountSheet() }
        renderContent(false)
    }

    private fun periodIndex(p: ReportPeriod): Int = periodOrder.indexOf(p).coerceAtLeast(0)

    private fun cyclePeriod() {
        val next = (periodIndex(ReportState.period) + 1) % 4
        ReportState.period = periodOrder[next]
        ReportState.offset = 0
        reload()
    }

    private fun reload() {
        ReportState.offset = ReportState.offset.coerceIn(0, ReportCalc.maxOffset(ReportState.period))
        renderContent(true)
    }

    private fun sanitizeSelection() {
        if (ReportState.selectedCategory >= data.categories.size) ReportState.selectedCategory = -1
        if (ReportState.selectedRow >= data.rows.size) ReportState.selectedRow = -1
    }

    private fun renderContent(animate: Boolean) {
        ReportState.offset = ReportState.offset.coerceIn(0, ReportCalc.maxOffset(ReportState.period))
        data = ReportRepo.loadReport(act, ReportState.period, ReportState.offset, ReportState.accountId)
        if (ReportState.offset != data.offset) ReportState.offset = data.offset
        sanitizeSelection()

        accNameTv?.text = if (ReportState.accountId != null)
            accounts.firstOrNull { it.id == ReportState.accountId }?.name.orEmpty() else ""

        val dotTarget = if (ReportState.accountId != null) 1f else 0f
        if (motionOff) { filterDot?.scaleX = dotTarget; filterDot?.scaleY = dotTarget }
        else filterDot?.animate()?.scaleX(dotTarget)?.scaleY(dotTarget)
            ?.setDuration(ReportTokens.filterDotIn.toLong())?.start()

        // آپدیت PhraseView
        phraseView?.let { pv ->
            pv.preText = "خرج"
            pv.inText = "این"
            pv.showIn = ReportState.offset == 0
            pv.setWord(periodWords[periodIndex(ReportState.period)], !motionOff)
        }

        for (i in 0..3) {
            val active = i == periodIndex(ReportState.period)
            periodDots.getOrNull(i)?.setBackgroundColor(if (active) ReportTokens.red else ReportTokens.dim)
        }

        rangeTv?.text = data.rangeText
        val prevEnabled = ReportState.offset > 0
        val nextEnabled = data.canGoPrev
        prevArrow?.alpha = if (prevEnabled) 1f else 0.35f
        prevArrow?.setTextColor(if (prevEnabled) ReportTokens.text else ReportTokens.dim)
        nextArrow?.alpha = if (nextEnabled) 1f else 0.35f
        nextArrow?.setTextColor(if (nextEnabled) ReportTokens.text else ReportTokens.dim)

        // ===== Content =====
        val content = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val heroLbl = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.heroLabelSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            text = heroLabelText()
            setPadding(0, dp(act, 18), 0, 0)
        }
        content.addView(heroLbl, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.RIGHT
        })

        val heroNum = TextView(act).apply {
            setTextColor(ReportTokens.text)
            textSize = ReportTokens.heroBigSize
            typeface = act.fontGroteskLight()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.RIGHT
            letterSpacing = ReportTokens.heroLetterSpacing
            includeFontPadding = false
            setLineSpacing(0f, ReportTokens.heroLineHeightMult)
            text = fmtNum(heroValue())
        }
        content.addView(heroNum, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val heroSub = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.heroSubSize
            typeface = act.fontSpaceMono()
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
            minHeight = dp(act, 18)
            text = heroSubText()
        }
        content.addView(heroSub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        currentHeroNum = heroNum
        currentHeroLabel = heroLbl
        currentHeroSub = heroSub

        val strip = ShareStripView(act)
        strip.onCategoryChanged = { idx ->
            ReportState.selectedCategory = idx
            ReportState.selectedRow = -1
            currentLegend?.let { refreshLegend(it) }
            refreshStripHint()
            rebuildRowsAndHero()
        }
        content.addView(strip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(act, 20)
        })

        val stripHint = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.stripHintSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
            minHeight = dp(act, 18)
            setPadding(0, dp(act, 10), 0, 0)
            text = stripHintText()
        }
        content.addView(stripHint, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val legend = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 12), 0, 0)
        }
        content.addView(legend, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val chipsRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 22), 0, 0)
        }
        val sortBtn = TextView(act).apply {
            textSize = ReportTokens.chipSize
            typeface = act.fontText(400)
            setPadding(dp(act, 11), dp(act, 6), dp(act, 11), dp(act, 6))
            background = roundBg(ReportTokens.chip, 0, 10)
            setTextColor(ReportTokens.muted)
            text = if (ReportState.sortByAmount) "ترتیب: مبلغ" else "ترتیب: زمان"
            setOnClickListener {
                ReportState.sortByAmount = !ReportState.sortByAmount
                text = if (ReportState.sortByAmount) "ترتیب: مبلغ" else "ترتیب: زمان"
                rebuildRowsAndHero()
            }
        }
        chipsRow.addView(sortBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(act, 6)
        })

        val compareBtn = TextView(act).apply {
            textSize = ReportTokens.chipSize
            typeface = act.fontText(400)
            setPadding(dp(act, 11), dp(act, 6), dp(act, 11), dp(act, 6))
            text = "مقایسه با دوره قبل"
            updateCompareBtn(this)
            setOnClickListener {
                ReportState.compareOn = !ReportState.compareOn
                updateCompareBtn(this)
                rebuildRowsAndHero()
            }
        }
        chipsRow.addView(compareBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(act, 6)
        })
        content.addView(chipsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val rowsCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(act, 8), 0, dp(act, 16))
        }
        content.addView(rowsCol, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        currentStrip = strip
        currentLegend = legend
        currentStripHint = stripHint
        currentRows = rowsCol
        currentRowViews = ArrayList()

        buildLegend(legend)
        strip.setCategories(data.categories, ReportState.selectedCategory)
        updateCompareBtn(compareBtn)

        if (animate && !motionOff) {
            content.alpha = 0f
            content.translationY = dpf(act, 8f)
            content.animate().alpha(1f).translationY(0f)
                .setDuration(ReportTokens.contentFadeIn.toLong())
                .setInterpolator(ReportTokens.curve).start()
        }

        mainHolder?.removeAllViews()
        mainHolder?.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        rebuildRowsOnly()
        animateHeroCount(heroNum, heroValue())
    }

    private fun heroLabelText(): String = when {
        ReportState.selectedCategory >= 0 && ReportState.selectedRow >= 0 ->
            "${data.categories.getOrNull(ReportState.selectedCategory)?.name.orEmpty()} · ${data.rows.getOrNull(ReportState.selectedRow)?.label.orEmpty()}"
        ReportState.selectedCategory >= 0 -> data.categories.getOrNull(ReportState.selectedCategory)?.name.orEmpty()
        ReportState.selectedRow >= 0 -> data.rows.getOrNull(ReportState.selectedRow)?.label.orEmpty()
        else -> when (data.period) {
            ReportPeriod.DAY -> if (ReportState.offset == 0) "خرج امروز" else "خرج آن روز"
            ReportPeriod.WEEK -> if (ReportState.offset == 0) "خرج ۷ روز اخیر" else "خرج هفته"
            ReportPeriod.MONTH -> if (ReportState.offset == 0) "خرج این ماه" else "خرج ماه"
            ReportPeriod.YEAR -> if (ReportState.offset == 0) "خرج امسال" else "خرج سال"
        }
    }

    private fun heroValue(): Long = when {
        ReportState.selectedCategory >= 0 && ReportState.selectedRow >= 0 ->
            data.rows.getOrNull(ReportState.selectedRow)?.amounts?.getOrNull(ReportState.selectedCategory) ?: 0L
        ReportState.selectedCategory >= 0 -> data.categoryTotals.getOrNull(ReportState.selectedCategory) ?: 0L
        ReportState.selectedRow >= 0 -> data.rows.getOrNull(ReportState.selectedRow)?.total ?: 0L
        else -> data.total
    }

    private fun heroSubText(): String {
        if (data.total == 0L) return "هنوز خرجی ثبت نشده"
        if (ReportState.selectedCategory >= 0 || ReportState.selectedRow >= 0) {
            val v = heroValue()
            val pct = if (data.total > 0) Math.round(v.toDouble() / data.total * 100).toInt() else 0
            return "${faDigit(pct.toLong())}٪ از ${data.heroPeriodWord}"
        }
        if (ReportState.compareOn) {
            if (data.prevTotal <= 0) return "دوره قبل خرجی نداشت"
            val sign = data.deltaSign
            if (sign == 0) return "مثل دوره قبل"
            val word = if (sign > 0) "کمتر" else "بیشتر"
            return "${faDigit(Math.abs(data.deltaPct).toLong())}٪ $word از دوره قبل"
        }
        val days = when (data.period) {
            ReportPeriod.DAY -> 1
            ReportPeriod.WEEK -> 7
            ReportPeriod.MONTH -> 30
            ReportPeriod.YEAR -> 12
        }
        val avg = data.total / days.coerceAtLeast(1)
        return "میانگین ${data.unitWord} ${fmtNum(avg)}"
    }

    private fun stripHintText(): String {
        if (data.total == 0L) return "هنوز خرجی ثبت نشده"
        if (ReportState.selectedCategory >= 0) {
            val c = data.categories.getOrNull(ReportState.selectedCategory) ?: return ""
            val pct = if (data.total > 0) Math.round(c.total.toDouble() / data.total * 100).toInt() else 0
            return "${c.name}  ${fmtNum(c.total)}  ${faDigit(pct.toLong())}٪"
        }
        return "روی خط بکش یا بزن تا دسته را فیلتر کنی"
    }

    private fun refreshStripHint() { currentStripHint?.text = stripHintText() }

    private fun buildLegend(parent: LinearLayout) {
        parent.removeAllViews()
        val sum = data.categoryTotals.sum().coerceAtLeast(1L)
        for ((i, c) in data.categories.withIndex()) {
            val selected = ReportState.selectedCategory == i
            val chip = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(act, 9), dp(act, 5), dp(act, 9), dp(act, 5))
                background = roundBg(ReportTokens.chip, if (selected) Color.parseColor("#333333") else 0, 10)
            }
            val swatch = View(act).apply { background = roundBg(c.color, 0, 0) }
            chip.addView(swatch, LinearLayout
