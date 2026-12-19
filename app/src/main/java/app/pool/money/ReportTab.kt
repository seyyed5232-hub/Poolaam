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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.PathInterpolator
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

// عنوان چرخان: TextView با انیمیشن slide عمودی
private class RollingWordView(c: Context) : FrameLayout(c) {
    private val ease = PathInterpolator(0.3f, 0.8f, 0.3f, 1f)
    private val words = arrayOf("روز", "هفته", "ماه", "سال")
    private var index = 1
    private var tv: TextView
    private var animating = false

    init {
        clipChildren = true
        clipToPadding = true
        tv = TextView(c).apply {
            setTextColor(ReportTokens.text)
            textSize = 44f
            setTypeface(fontTextLocal(c, 700))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            text = words[index]
        }
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun fontTextLocal(ctx: Context, w: Int): Typeface =
        try { ctx.fontText(w) } catch (_: Throwable) { Typeface.DEFAULT_BOLD }

    fun setIndex(newIdx: Int, animate: Boolean) {
        val target = ((newIdx % 4) + 4) % 4
        if (target == index) return
        val up = target > index || (index == 3 && target == 0)
        index = target
        if (!animate || isMotionOff(context)) {
            tv.text = words[index]
            return
        }
        if (animating) {
            tv.text = words[index]
            return
        }
        animating = true
        val old = tv
        val newTv = TextView(context).apply {
            setTextColor(ReportTokens.text)
            textSize = 44f
            setTypeface(fontTextLocal(context, 700))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            text = words[index]
        }
        addView(newTv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val h = height.coerceAtLeast(1).toFloat()
        newTv.translationY = if (up) h else -h
        old.translationY = 0f
        val startOld = old.translationY
        val startNew = newTv.translationY
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 350
            interpolator = ease
            addUpdateListener {
                val p = it.animatedValue as Float
                old.translationY = startOld + (if (up) -h else h) * p
                newTv.translationY = startNew + (0f - startNew) * p
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    removeView(old)
                    tv = newTv
                    animating = false
                }
            })
            start()
        }
    }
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

    private var rollingWord: RollingWordView? = null
    private var rulerRail: RulerRailView? = null
    private var rangeTv: TextView? = null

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
        // طبق پرامپت: وزن 700
        titleWrap.addView(TextView(act).apply {
            text = "گزارش"
            setTextColor(ReportTokens.text)
            textSize = ReportTokens.titleSize
            setTypeface(act.fontText(400), Typeface.BOLD)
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

        // ===== ردیف عنوان: مربع قرمز + کلمه چرخان + ▲▼ + متن بازه =====
        // ترتیب RTL: [■] [کلمه] [▲▼] [متن بازه]
        // padding فقط از سمت راست 18dp؛ سمت چپ صفر
        val titleRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(act, 18), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(act, 60)
            )
        }

        // مربع قرمز 8×8
        val redSq = View(act).apply { background = roundBg(ReportTokens.red, 0, 0) }
        titleRow.addView(redSq, LinearLayout.LayoutParams(dp(act, 8), dp(act, 8)).apply {
            marginEnd = dp(act, 8)
        })

        // کلمه چرخان
        val rw = RollingWordView(act)
        rollingWord = rw
        // خط زیر کلمه 1dp رنگ #262626
        val wordWrap = FrameLayout(act).apply {
            clipChildren = true
            clipToPadding = true
        }
        wordWrap.addView(rw, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            dp(act, 58),
            Gravity.CENTER_VERTICAL or Gravity.RIGHT
        ))
        val underline = View(act).apply { background = roundBg(Color.parseColor("#262626"), 0, 0) }
        wordWrap.addView(underline, FrameLayout.LayoutParams(
            dp(act, 44),
            dp(act, 1),
            Gravity.BOTTOM or Gravity.RIGHT
        ))
        titleRow.addView(wordWrap, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(act, 60)
        ))
        // تپ یا کشیدن روی کلمه
        rw.setOnClickListener { cyclePeriod() }
        // (کشیدن عمودی روی کلمه: ساده‌سازی فعلاً تپ‌محور، بعداً اضافه می‌شود)

        // فلش‌های ▲▼
        val arrowsCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(act, 12), 0, 0, 0)
        }
        val upArrow = TextView(act).apply {
            text = "▲"
            textSize = 11f
            typeface = act.fontSpaceMono()
            setTextColor(ReportTokens.red)
        }
        val downArrow = TextView(act).apply {
            text = "▼"
            textSize = 11f
            typeface = act.fontSpaceMono()
            setTextColor(ReportTokens.muted)
        }
        arrowsCol.addView(upArrow)
        arrowsCol.addView(downArrow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(act, 3)
        })
        titleRow.addView(arrowsCol, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // متن بازه‌ی تاریخ
        rangeTv = TextView(act).apply {
            setTextColor(Color.parseColor("#E8E8E8"))
            textSize = 21f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleRow.addView(rangeTv, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))

        c.addView(titleRow)

        // ===== ریل خط‌کش =====
        val rail = RulerRailView(act).apply {
            periodIndex = periodIndex(ReportState.period)
            offset = ReportState.offset
            onOffsetChanged = { newOff ->
                if (newOff != ReportState.offset) {
                    ReportState.offset = newOff.coerceIn(0, ReportCalc.maxOffset(ReportState.period))
                    reloadFromRail()
                }
            }
        }
        rulerRail = rail
        c.addView(rail, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(act, 8)
            bottomMargin = dp(act, 22)
            marginStart = dp(act, 18)
            marginEnd = dp(act, 18)
        })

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
        rollingWord?.setIndex(next, !motionOff)
        rulerRail?.periodIndex = next
        rulerRail?.offset = 0
        // لرزش سبک
        rulerRail?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        reload()
    }

    private fun reload() {
        ReportState.offset = ReportState.offset.coerceIn(0, ReportCalc.maxOffset(ReportState.period))
        renderContent(true)
    }

    private fun reloadFromRail() {
        // بدون انیمیشن ورود محتوا (چون ریل خودش انیمیشن دارد)
        renderContent(false)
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

        // به‌روزرسانی کلمه چرخان و ریل
        rollingWord?.setIndex(periodIndex(ReportState.period), !motionOff)
        rulerRail?.periodIndex = periodIndex(ReportState.period)
        rulerRail?.offset = ReportState.offset

        // متن بازه
        rangeTv?.text = data.rangeText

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

        // مبلغ: طبق پرامپت، Space Mono Regular
        val heroNum = TextView(act).apply {
            setTextColor(ReportTokens.text)
            textSize = ReportTokens.heroBigSize
            typeface = act.fontSpaceMono()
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
        else -> data.heroLabel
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
            chip.addView(swatch, LinearLayout.LayoutParams(dp(act, 7), dp(act, 7)).apply {
                marginStart = dp(act, 6); marginEnd = dp(act, 6)
            })
            val name = TextView(act).apply {
                text = c.name
                textSize = ReportTokens.legendSize
                typeface = act.fontText(400)
                setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            chip.addView(name)
            val pct = Math.round(c.total.toDouble() / sum * 100).toInt()
            val pctTv = TextView(act).apply {
                text = "${faDigit(pct.toLong())}٪"
                textSize = ReportTokens.legendPctSize
                typeface = act.fontSpaceMono()
                setTextColor(ReportTokens.dim)
                setPadding(dp(act, 6), 0, 0, 0)
            }
            chip.addView(pctTv)
            chip.setOnClickListener {
                val newIdx = if (ReportState.selectedCategory == i) -1 else i
                ReportState.selectedCategory = newIdx
                ReportState.selectedRow = -1
                currentStrip?.setSelected(newIdx, true)
                refreshLegend(parent)
                refreshStripHint()
                rebuildRowsAndHero()
            }
            parent.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(act, 3); marginEnd = dp(act, 3)
            })
        }
    }

    private fun refreshLegend(parent: LinearLayout) = buildLegend(parent)

    private fun updateCompareBtn(btn: TextView) {
        val on = ReportState.compareOn
        val enabled = data.prevTotal > 0 || data.total > 0
        btn.isEnabled = enabled
        btn.alpha = if (enabled) 1f else 0.4f
        btn.background = if (on) roundBg(ReportTokens.chip, ReportTokens.red, 10)
        else roundBg(ReportTokens.chip, 0, 10)
        btn.setTextColor(if (on) ReportTokens.text else ReportTokens.muted)
    }

    private fun rebuildRowsAndHero() {
        sanitizeSelection()
        currentHeroLabel?.text = heroLabelText()
        currentHeroSub?.text = heroSubText()
        currentHeroNum?.let { animateHeroCount(it, heroValue()) }
        rebuildRowsOnly()
    }

    private fun rebuildRowsOnly() {
        val rowsCol = currentRows ?: return
        val d = data
        val prevTops = HashMap<Int, Int>()
        for (rv in currentRowViews) prevTops[rv.index] = rv.root.top
        currentRowViews.clear()
        rowsCol.removeAllViews()

        if (d.total == 0L) {
            for ((idx, row) in d.rows.withIndex()) {
                currentRowViews.add(buildRow(rowsCol, idx, row, d, sMax = 1L, isDisabled = true))
            }
            return
        }

        val ordered: List<Pair<Int, ReportRow>> = if (ReportState.sortByAmount) {
            val base = if (ReportState.selectedCategory >= 0)
                ReportCalc.sortRowsByAmount(d.rows, ReportState.selectedCategory)
            else ReportCalc.sortRowsByAmount(d.rows, null)
            base.map { row -> d.rows.indexOf(row).coerceAtLeast(0) to row }
        } else {
            d.rows.mapIndexed { i, row -> i to row }
        }

        var sMax = 1L
        for (row in d.rows) {
            if (row.total > sMax) sMax = row.total
            if (ReportState.compareOn && row.prevTotal > sMax) sMax = row.prevTotal
        }

        val holderByIdx = HashMap<Int, RowViewHolder>()
        for ((origIdx, row) in ordered) {
            val holder = buildRow(rowsCol, origIdx, row, d, sMax = sMax)
            currentRowViews.add(holder)
            holderByIdx[origIdx] = holder
        }

        if (!motionOff) {
            rowsCol.post {
                for ((origIdx, holder) in holderByIdx) {
                    val oldTop = prevTops[origIdx] ?: continue
                    val newTop = holder.root.top
                    val delta = (oldTop - newTop).toFloat()
                    if (Math.abs(delta) > 1f) {
                        holder.root.translationY = delta
                        holder.root.animate().translationY(0f)
                            .setDuration(ReportTokens.rowReorder.toLong())
                            .setInterpolator(ReportTokens.curve).start()
                    }
                }
            }
        }
    }

    private fun buildRow(
        parent: LinearLayout,
        index: Int,
        row: ReportRow,
        d: ReportData,
        sMax: Long,
        isDisabled: Boolean = false
    ): RowViewHolder {
        val rowWrap = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val rowTop = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(act, 15), 0, 0)
        }
        val label = TextView(act).apply {
            text = row.label
            textSize = ReportTokens.rowLabelSize
            typeface = act.fontText(400)
            setTextColor(ReportTokens.muted)
            maxLines = 1
            width = dp(act, 58)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        rowTop.addView(label)

        val lineWrap = FrameLayout(act)
        val track = View(act).apply { background = roundBg(ReportTokens.lineTrack, 0, 2) }
        lineWrap.addView(track, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(act, 3), Gravity.CENTER_VERTICAL))

        val fillLine = View(act).apply { background = roundBg(ReportTokens.text, 0, 2) }
        lineWrap.addView(fillLine, FrameLayout.LayoutParams(0, dp(act, 3), Gravity.RIGHT or Gravity.CENTER_VERTICAL))

        val fillCat = View(act).apply { background = roundBg(ReportTokens.red, 0, 2) }
        lineWrap.addView(fillCat, FrameLayout.LayoutParams(0, dp(act, 3), Gravity.RIGHT or Gravity.CENTER_VERTICAL))

        val tick = View(act).apply { background = roundBg(ReportTokens.compareTick, 0, 1) }
        lineWrap.addView(tick, FrameLayout.LayoutParams(dp(act, 2), dp(act, 9), Gravity.RIGHT or Gravity.CENTER_VERTICAL))
        tick.translationY = -dpf(act, 3f)
        tick.alpha = if (ReportState.compareOn) 1f else 0f

        rowTop.addView(lineWrap, LinearLayout.LayoutParams(0, dp(act, 12), 1f).apply {
            marginStart = dp(act, 8); marginEnd = dp(act, 8)
        })

        val amt = TextView(act).apply {
            textSize = ReportTokens.rowAmountSize
            typeface = act.fontSpaceMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.LEFT
            width = dp(act, 74)
            text = if (isDisabled || row.total == 0L) "—" else fmtNum(row.total)
            setTextColor(if (isDisabled || row.total == 0L) ReportTokens.dim else ReportTokens.muted)
        }
        rowTop.addView(amt)
        rowWrap.addView(rowTop)

        val expandHost = FrameLayout(act)
        rowWrap.addView(expandHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val holder = RowViewHolder(index, rowWrap, label, amt, fillLine, fillCat, tick, expandHost)

        rowTop.setOnClickListener {
            if (isDisabled) return@setOnClickListener
            ReportState.selectedRow = if (ReportState.selectedRow == index) -1 else index
            refreshRowSelection()
            rebuildRowsAndHero()
        }

        rowWrap.post {
            val w = lineWrap.width
            if (w <= 0) return@post
            val denom = sMax.coerceAtLeast(1L).toFloat()
            val frac = (row.total.toFloat() / denom).coerceIn(0f, 1f)
            val fracCat = if (ReportState.selectedCategory >= 0)
                (row.amounts.getOrElse(ReportState.selectedCategory) { 0L }.toFloat() / denom).coerceIn(0f, 1f)
            else 0f
            val targetW = (w * frac).toInt()
            val targetCatW = (w * fracCat).toInt()

            fillLine.background = roundBg(
                if (ReportState.selectedCategory >= 0) ReportTokens.lineGrayFiltered else ReportTokens.text,
                0, 2
            )
            if (motionOff) {
                setWidth(fillLine, targetW); setWidth(fillCat, targetCatW)
            } else {
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = ReportTokens.rowGrow.toLong()
                    startDelay = (index * ReportTokens.rowDelay).toLong()
                    interpolator = ReportTokens.curve
                    addUpdateListener {
                        val p = it.animatedValue as Float
                        setWidth(fillLine, (targetW * p).toInt())
                        setWidth(fillCat, (targetCatW * p).toInt())
                    }
                    start()
                }
            }

            if (ReportState.compareOn && row.prevTotal > 0) {
                val prevFrac = (row.prevTotal.toFloat() / denom).coerceIn(0f, 1f)
                val targetTx = w * prevFrac
                val tickW = tick.width
                val target = (targetTx - tickW / 2f).coerceIn(0f, w - tickW.toFloat())
                tick.translationX = -target
                if (!motionOff) { tick.alpha = 0f; tick.animate().alpha(1f).setDuration(ReportTokens.rowTickFade.toLong()).start() }
                else tick.alpha = 1f
            } else tick.alpha = 0f
        }
        parent.addView(rowWrap)
        return holder
    }

    private fun setWidth(v: View, w: Int) { val lp = v.layoutParams; lp.width = w; v.layoutParams = lp }

    private fun refreshRowSelection() {
        for (holder in currentRowViews) {
            val selected = (holder.index == ReportState.selectedRow)
            holder.label.setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
            holder.amount.setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
            holder.root.alpha = if (ReportState.selectedRow >= 0 && !selected) 0.45f else 1f
            if (selected) {
                val expanded = buildExpandedTx(holder.index)
                holder.expandHost.removeAllViews()
                holder.expandHost.addView(expanded)
                if (!motionOff) {
                    holder.expandHost.alpha = 0f
                    holder.expandHost.animate().alpha(1f)
                        .setDuration(ReportTokens.rowExpand.toLong())
                        .setInterpolator(ReportTokens.curve).start()
                }
            } else holder.expandHost.removeAllViews()
        }
    }

    private fun buildExpandedTx(rowIndex: Int): View {
        val d = data
        val row = d.rows.getOrNull(rowIndex) ?: return View(act)
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val catFilter = ReportState.selectedCategory
        val catsToShow = if (catFilter >= 0 && catFilter < d.categories.size) listOf(catFilter)
        else d.categories.indices.toList()
        val allTx = ArrayList<Pair<Int, Tx>>()
        for (ci in catsToShow) for (tx in row.transactions.getOrNull(ci).orEmpty()) allTx.add(ci to tx)
        allTx.sortByDescending { it.second.amount }

        if (allTx.isEmpty()) {
            col.addView(TextView(act).apply {
                text = "تراکنشی نیست"
                setTextColor(ReportTokens.dim)
                textSize = ReportTokens.txTitleSize
                typeface = act.fontText(400)
                setPadding(0, dp(act, 10), 0, dp(act, 4))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            })
            return col
        }

        val shown = allTx.take(4)
        for ((ci, tx) in shown) {
            val txRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(act, 68), dp(act, 10), 0, 0)
            }
            txRow.addView(View(act).apply { background = roundBg(d.categories[ci].color, 0, 0) },
                LinearLayout.LayoutParams(dp(act, 6), dp(act, 6)).apply { marginStart = dp(act, 8) })
            txRow.addView(TextView(act).apply {
                text = ReportCalc.titleOf(tx)
                setTextColor(Color.parseColor("#B4B4B4"))
                textSize = ReportTokens.txTitleSize
                typeface = act.fontText(400)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(act, 8); marginEnd = dp(act, 8)
            })
            txRow.addView(TextView(act).apply {
                text = fmtNum(tx.amount)
                setTextColor(ReportTokens.muted)
                textSize = ReportTokens.txAmountSize
                typeface = act.fontSpaceMono()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            })
            txRow.setOnClickListener { act.showTxDetailsSheet(tx, tx.accountId.toString()) }
            col.addView(txRow)
        }

        val rest = allTx.size - shown.size
        if (rest > 0) {
            col.addView(TextView(act).apply {
                text = "${faDigit(rest.toLong())} مورد دیگر"
                setTextColor(ReportTokens.dim)
                textSize = ReportTokens.txAmountSize
                typeface = act.fontText(400)
                setPadding(dp(act, 68), dp(act, 8), 0, 0)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            })
        }
        return col
    }

    private fun animateHeroCount(tv: TextView, target: Long) {
        if (motionOff) { tv.text = fmtNum(target); return }
        val startText = tv.text?.toString()?.replace(",", "")?.toLongOrNull() ?: 0L
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ReportTokens.heroCount.toLong()
            interpolator = ReportTokens.easeOutCubic
            addUpdateListener {
                val p = it.animatedValue as Float
                val v = (startText + (target - startText) * p).toLong()
                tv.text = fmtNum(v)
            }
            start()
        }
    }

    private fun openAccountSheet() {
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            // طبق پرامپت: گوشه 26dp
            background = roundBgTop(ReportTokens.sheetBg, 26)
            setPadding(dp(act, 20), dp(act, 12), dp(act, 20), dp(act, 30))
        }
        // دستگیره 32×3dp #444444
        root.addView(FrameLayout(act).apply {
            addView(View(act).apply { background = roundBg(Color.parseColor("#444444"), 0, 2) },
                FrameLayout.LayoutParams(dp(act, 32), dp(act, 3), Gravity.CENTER))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 14)))

        // عنوان «حساب» 14sp #777777
        root.addView(TextView(act).apply {
            text = "حساب"
            setTextColor(ReportTokens.muted)
            textSize = 14f
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(act, 10), 0, dp(act, 4))
        })

        val options = ArrayList<Pair<Long?, String>>()
        options.add(Pair(null, "همه حساب‌ها"))
        for (a in accounts) options.add(Pair(a.id, a.name))

        for ((idx, opt) in options.withIndex()) {
            val selected = ReportState.accountId == opt.first
            // هر ردیف: ارتفاع 60dp، متن 20sp
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(act, 60)
            )
            row.addView(TextView(act).apply {
                text = opt.second
                textSize = 20f
                typeface = act.fontText(400)
                setTextColor(if (selected) ReportTokens.text else Color.parseColor("#9A9A9A"))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            // مربع 8×8 سمت چپ ردیف (در RTL: end = چپ)
            val cb = View(act)
            cb.background = roundBg(
                if (selected) ReportTokens.red else Color.TRANSPARENT,
                if (selected) 0 else Color.parseColor("#555555"), 1
            )
            row.addView(cb, LinearLayout.LayoutParams(dp(act, 8), dp(act, 8)).apply {
                marginStart = dp(act, 12)
            })

            row.setOnClickListener {
                if (ReportState.accountId != opt.first) {
                    ReportState.accountId = opt.first
                    ReportState.selectedCategory = -1
                    ReportState.selectedRow = -1
                    saveAccountId(act, opt.first)
                    row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    // 220ms بعد شیت بسته شود
                    row.postDelayed({
                        dlg.dismiss()
                        reload()
                    }, 220)
                } else {
                    dlg.dismiss()
                }
            }
            root.addView(row)
            if (idx < options.size - 1) {
                // خط 1dp #1E1E1E (ردیف آخر بدون خط)
                root.addView(View(act).apply { setBackgroundColor(Color.parseColor("#1E1E1E")) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 1)))
            }
        }
        dlg.setContentView(root)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            // طبق پرامپت: 0.72
            attributes = attributes.apply { dimAmount = 0.72f }
        }
        dlg.setCanceledOnTouchOutside(true)
        dlg.show()
    }
}

internal fun MainActivity.buildReport(c: LinearLayout) {
    ReportScreen(this).build(c)
}
