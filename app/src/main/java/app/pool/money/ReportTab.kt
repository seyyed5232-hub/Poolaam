package app.pool.money

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

// ===== State =====
private object ReportState {
    var period: ReportPeriod = ReportPeriod.MONTH
    var offset: Int = 0
    var accountId: Long? = null
    var selectedCategory: Int = -1
    var selectedRow: Int = -1
    var sortByAmount: Boolean = false
    var compareOn: Boolean = false
}

// ===== Helper =====
private fun rdp(c: Context, v: Float): Int = dp(c, v.toInt())

private fun rdpf(c: Context, v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)

private fun rsp(c: Context, v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.resources.displayMetrics)

private fun faDigit(n: Long): String {
    val s = n.toString()
    val sb = StringBuilder(s.length)
    for (c in s) sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    return sb.toString()
}

private fun fmtNum(n: Long): String {
    return String.format(Locale.US, "%,d", n)
}

private fun isMotionOff(c: Context): Boolean {
    return try {
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Throwable) { false }
}

private fun getSavedAccountId(c: Context): Long? {
    val sp = c.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
    val v = sp.getLong("account_id", -1L)
    return if (v < 0) null else v
}

private fun saveAccountId(c: Context, id: Long?) {
    val sp = c.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
    sp.edit().putLong("account_id", id ?: -1L).apply()
}

// ===== Main entry =====
internal fun MainActivity.buildReport(c: LinearLayout) {
    val act = this
    val motionOff = isMotionOff(act)

    val savedAcc = getSavedAccountId(act)
    ReportState.accountId = savedAcc

    var data: ReportData = ReportRepo.loadReport(act, ReportState.period, ReportState.offset, ReportState.accountId)
    val accounts = Repo.accounts(act)

    // ===== Header =====
    val header = LinearLayout(act)
    header.orientation = LinearLayout.HORIZONTAL
    header.gravity = Gravity.CENTER_VERTICAL
    header.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val titleWrap = LinearLayout(act)
    titleWrap.orientation = LinearLayout.VERTICAL
    titleWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL
    titleWrap.gravity = Gravity.RIGHT

    val titleRow = LinearLayout(act)
    titleRow.orientation = LinearLayout.HORIZONTAL
    titleRow.gravity = Gravity.CENTER_VERTICAL
    titleRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    val titleTv = TextView(act).apply {
        text = "گزارش"
        setTextColor(ReportTokens.text)
        textSize = ReportTokens.titleSize
        typeface = act.fontText(600)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    titleRow.addView(titleTv)
    titleWrap.addView(titleRow)

    val accNameTv = TextView(act).apply {
        setTextColor(ReportTokens.muted)
        textSize = ReportTokens.subtitleSize
        typeface = act.fontText(400)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        height = rdp(act, 16f)
        gravity = Gravity.RIGHT
        text = if (ReportState.accountId != null) accounts.firstOrNull { it.id == ReportState.accountId }?.name.orEmpty() else ""
    }
    titleWrap.addView(accNameTv)

    header.addView(titleWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    val filterBtn = FrameLayout(act)
    filterBtn.background = roundBg(ReportTokens.card, 0, ReportTokens.filterBtnRadius)
    val filterIcon = FilterIconView(act)
    filterBtn.addView(filterIcon, FrameLayout.LayoutParams(rdp(act, ReportTokens.filterIconSize.toFloat()), rdp(act, ReportTokens.filterIconSize.toFloat()), Gravity.CENTER))
    val filterDot = View(act)
    filterDot.background = roundBg(ReportTokens.red, 0, 1)
    filterDot.visibility = if (ReportState.accountId != null) View.VISIBLE else View.GONE
    filterDot.scaleX = if (ReportState.accountId != null) 1f else 0f
    filterDot.scaleY = if (ReportState.accountId != null) 1f else 0f
    filterBtn.addView(filterDot, FrameLayout.LayoutParams(rdp(act, ReportTokens.filterDotSize.toFloat()), rdp(act, ReportTokens.filterDotSize.toFloat()), Gravity.TOP or Gravity.LEFT).apply {
        leftMargin = rdp(act, ReportTokens.filterDotOffset.toFloat())
        topMargin = rdp(act, ReportTokens.filterDotOffset.toFloat())
    })
    header.addView(filterBtn, LinearLayout.LayoutParams(rdp(act, ReportTokens.filterBtnSize.toFloat()), rdp(act, ReportTokens.filterBtnSize.toFloat())))

    c.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    // ===== Range row =====
    val rangeRow = LinearLayout(act)
    rangeRow.orientation = LinearLayout.HORIZONTAL
    rangeRow.gravity = Gravity.CENTER_VERTICAL
    rangeRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    rangeRow.setPadding(0, rdp(act, ReportTokens.periodRowTopMargin.toFloat()), 0, 0)

    val prevArrow = TextView(act).apply {
        text = "›"
        setTextColor(ReportTokens.muted)
        textSize = 18f
        typeface = act.fontMono()
        gravity = Gravity.CENTER
        setPadding(rdp(act, 10f), rdp(act, 4f), rdp(act, 10f), rdp(act, 4f))
        setOnClickListener {
            ReportState.offset += 1
            reload()
        }
    }
    val rangeTv = TextView(act).apply {
        setTextColor(ReportTokens.text)
        textSize = ReportTokens.periodRangeSize
        typeface = act.fontMono()
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }
    val nextArrow = TextView(act).apply {
        text = "‹"
        setTextColor(ReportTokens.muted)
        textSize = 18f
        typeface = act.fontMono()
        gravity = Gravity.CENTER
        setPadding(rdp(act, 10f), rdp(act, 4f), rdp(act, 10f), rdp(act, 4f))
        setOnClickListener {
            if (ReportState.offset > 0) {
                ReportState.offset -= 1
                reload()
            }
        }
    }
    rangeRow.addView(prevArrow)
    rangeRow.addView(rangeTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    rangeRow.addView(nextArrow)

    c.addView(rangeRow)

    // ===== Period selector =====
    val periodRow = LinearLayout(act)
    periodRow.orientation = LinearLayout.HORIZONTAL
    periodRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    periodRow.setPadding(0, rdp(act, 8f), 0, 0)
    val periodLabels = arrayOf("هفته", "ماه", "سال")
    val periodValues = arrayOf(ReportPeriod.WEEK, ReportPeriod.MONTH, ReportPeriod.YEAR)
    val periodTvs = ArrayList<TextView>()
    for (i in 0..2) {
        val tv = TextView(act).apply {
            text = periodLabels[i]
            textSize = ReportTokens.periodTabSize
            typeface = act.fontText(500)
            gravity = Gravity.CENTER
            setPadding(0, rdp(act, 8f), 0, rdp(act, 13f))
            setTextColor(if (periodValues[i] == ReportState.period) ReportTokens.text else ReportTokens.dim)
            setOnClickListener {
                if (ReportState.period != periodValues[i]) {
                    ReportState.period = periodValues[i]
                    ReportState.offset = 0
                    reload()
                }
            }
        }
        periodTvs.add(tv)
        periodRow.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    val indicator = View(act)
    indicator.background = roundBg(ReportTokens.red, 0, 2)
    val indicatorLp = LinearLayout.LayoutParams(rdp(act, ReportTokens.periodIndicatorW.toFloat()), rdp(act, ReportTokens.periodIndicatorH.toFloat()))
    indicator.layoutParams = indicatorLp

    c.addView(periodRow)

    // ===== Content host =====
    val contentHost = LinearLayout(act)
    contentHost.orientation = LinearLayout.VERTICAL
    contentHost.layoutDirection = View.LAYOUT_DIRECTION_RTL
    c.addView(contentHost)

    // ===== Holder =====
    val mainHolder = FrameLayout(act)
    c.addView(mainHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    // Current UI
    var currentContent: View? = null
    var currentRows: LinearLayout? = null
    var currentRowViews: ArrayList<RowViewHolder> = ArrayList()
    var currentHeroNum: TextView? = null
    var currentHeroLabel: TextView? = null
    var currentHeroSub: TextView? = null
    var currentStrip: ShareStripView? = null
    var currentLegend: LinearLayout? = null
    var currentStripHint: TextView? = null
    var currentSortBtn: TextView? = null
    var currentCompareBtn: TextView? = null
    var currentExpandTxs: LinearLayout? = null

    fun renderContent(animate: Boolean) {
        data = ReportRepo.loadReport(act, ReportState.period, ReportState.offset, ReportState.accountId)

        // Range text
        rangeTv.text = data.rangeText
        // Arrows enabled
        prevArrow.alpha = 1f
        nextArrow.alpha = if (ReportState.offset > 0) 1f else 0.35f

        // Account subtitle
        accNameTv.text = if (ReportState.accountId != null) accounts.firstOrNull { it.id == ReportState.accountId }?.name.orEmpty() else ""
        // Filter dot
        val hasFilter = ReportState.accountId != null
        val dotTarget = if (hasFilter) 1f else 0f
        if (motionOff) {
            filterDot.scaleX = dotTarget; filterDot.scaleY = dotTarget
        } else {
            filterDot.animate().scaleX(dotTarget).scaleY(dotTarget).setDuration(ReportTokens.filterDotIn.toLong()).start()
        }

        // Period tabs color
        for (i in 0..2) {
            periodTvs[i].setTextColor(if (periodValues[i] == ReportState.period) ReportTokens.text else ReportTokens.dim)
        }
        // Indicator position
        periodRow.post {
            val w = periodRow.width
            if (w > 0) {
                val tabW = w / 3f
                // RTL: index 0 at right
                val centerX = tabW * (2 - periodValues.indexOf(ReportState.period)) + tabW / 2f
                val target = centerX - indicator.width / 2f
                if (motionOff) {
                    indicator.translationX = target
                } else {
                    indicator.animate().translationX(target).setDuration(ReportTokens.periodIndicatorMove.toLong())
                        .setInterpolator(ReportTokens.curve).start()
                }
            }
        }

        // Build content
        val content = LinearLayout(act)
        content.orientation = LinearLayout.VERTICAL
        content.layoutDirection = View.LAYOUT_DIRECTION_RTL

        // ===== Hero =====
        val heroWrap = LinearLayout(act)
        heroWrap.orientation = LinearLayout.VERTICAL
        heroWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL
        heroWrap.gravity = Gravity.RIGHT
        heroWrap.setPadding(0, rdp(act, ReportTokens.heroTopMargin.toFloat()), 0, 0)

        val heroLbl = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.heroLabelSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            text = heroLabelText()
        }
        heroWrap.addView(heroLbl)

        val heroNum = TextView(act).apply {
            setTextColor(ReportTokens.text)
            textSize = ReportTokens.heroBigSize
            typeface = act.fontSpaceGroteskLight()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.RIGHT
            letterSpacing = ReportTokens.heroLetterSpacing
            includeFontPadding = false
            setLineSpacing(0f, ReportTokens.heroLineHeightMult)
            text = fmtNum(heroValue())
        }
        heroWrap.addView(heroNum)

        val heroSub = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.heroSubSize
            typeface = act.fontMono()
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            minHeight = rdp(act, 18f)
            text = heroSubText()
        }
        heroWrap.addView(heroSub)

        heroWrap.setOnClickListener {
            if (ReportState.selectedCategory >= 0 || ReportState.selectedRow >= 0) {
                ReportState.selectedCategory = -1
                ReportState.selectedRow = -1
                currentStrip?.setSelected(-1, true)
                currentLegend?.let { refreshLegend(it, data) }
                val sortIdx = data.categories.indexOfFirst { true } // no-op
                renderContent(false)
                // Need to rebuild rows without category filter
                rebuildRowsAndHero()
            }
        }

        content.addView(heroWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // ===== Strip =====
        val strip = ShareStripView(act)
        strip.onCategoryChanged = { idx ->
            ReportState.selectedCategory = idx
            ReportState.selectedRow = -1
            currentLegend?.let { refreshLegend(it, data) }
            refreshStripHint()
            rebuildRowsAndHero()
        }
        content.addView(strip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = rdp(act, ReportTokens.stripTopMargin.toFloat())
        })

        // ===== Strip hint =====
        val stripHint = TextView(act).apply {
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.stripHintSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            minHeight = rdp(act, 18f)
            setPadding(0, rdp(act, ReportTokens.stripHintTopMargin.toFloat()), 0, 0)
            text = stripHintText()
        }
        content.addView(stripHint)

        // ===== Legend =====
        val legend = LinearLayout(act)
        legend.orientation = LinearLayout.HORIZONTAL
        legend.layoutDirection = View.LAYOUT_DIRECTION_RTL
        legend.setPadding(0, rdp(act, ReportTokens.legendTopMargin.toFloat()), 0, 0)
        legend.gravity = Gravity.RIGHT
        // wrap via multiple rows? ساده‌سازی: فقط یک ردیف؛ اگه جا نشد، کوتاه می‌شه
        buildLegend(legend, data, strip, { idx ->
            ReportState.selectedCategory = idx
            ReportState.selectedRow = -1
            strip.setSelected(idx, true)
            refreshLegend(legend, data)
            refreshStripHint()
            rebuildRowsAndHero()
        }, motionOff)
        content.addView(legend)

        // ===== Chips =====
        val chipsRow = LinearLayout(act)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        chipsRow.gravity = Gravity.RIGHT
        chipsRow.setPadding(0, rdp(act, ReportTokens.chipsTopMargin.toFloat()), 0, 0)

        val sortBtn = TextView(act).apply {
            textSize = ReportTokens.chipSize
            typeface = act.fontText(400)
            setPadding(rdp(act, ReportTokens.chipPadH.toFloat()), rdp(act, ReportTokens.chipPadV.toFloat()),
                rdp(act, ReportTokens.chipPadH.toFloat()), rdp(act, ReportTokens.chipPadV.toFloat()))
            background = roundBg(ReportTokens.chip, 0, ReportTokens.chipRadius)
            setTextColor(ReportTokens.muted)
            text = if (ReportState.sortByAmount) "ترتیب: مبلغ" else "ترتیب: زمان"
            setOnClickListener {
                ReportState.sortByAmount = !ReportState.sortByAmount
                text = if (ReportState.sortByAmount) "ترتیب: مبلغ" else "ترتیب: زمان"
                rebuildRowsAndHero()
            }
        }
        chipsRow.addView(sortBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = rdp(act, 6f)
        })

        val compareBtn = TextView(act).apply {
            textSize = ReportTokens.chipSize
            typeface = act.fontText(400)
            setPadding(rdp(act, ReportTokens.chipPadH.toFloat()), rdp(act, ReportTokens.chipPadV.toFloat()),
                rdp(act, ReportTokens.chipPadH.toFloat()), rdp(act, ReportTokens.chipPadV.toFloat()))
            text = "مقایسه با دوره قبل"
            updateCompareBtn(this)
            setOnClickListener {
                if (data.prevHasData || data.prevTotal > 0 || data.total > 0) {
                    ReportState.compareOn = !ReportState.compareOn
                    updateCompareBtn(this)
                    rebuildRowsAndHero()
                }
            }
        }
        chipsRow.addView(compareBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = rdp(act, 6f)
        })
        content.addView(chipsRow)

        // ===== Rows =====
        val rowsCol = LinearLayout(act)
        rowsCol.orientation = LinearLayout.VERTICAL
        rowsCol.layoutDirection = View.LAYOUT_DIRECTION_RTL
        rowsCol.setPadding(0, rdp(act, 8f), 0, rdp(act, 16f))
        content.addView(rowsCol)

        currentContent = content
        currentHeroNum = heroNum
        currentHeroLabel = heroLbl
        currentHeroSub = heroSub
        currentStrip = strip
        currentLegend = legend
        currentStripHint = stripHint
        currentSortBtn = sortBtn
        currentCompareBtn = compareBtn
        currentRows = rowsCol
        currentRowViews = ArrayList()

        // ست کردن دسته‌ها در Strip
        strip.setCategories(data.categories, ReportState.selectedCategory)

        // انیمیشن ورود
        if (animate && !motionOff) {
            content.alpha = 0f
            content.translationY = rdp(act, ReportTokens.contentSlideIn.toFloat()).toFloat()
            content.animate().alpha(1f).translationY(0f).setDuration(ReportTokens.contentFadeIn.toLong())
                .setInterpolator(ReportTokens.curve).start()
        } else {
            content.alpha = 1f
            content.translationY = 0f
        }

        mainHolder.removeAllViews()
        mainHolder.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        // Populate rows
        rebuildRowsOnly()
        // Hero count anim
        animateHeroCount(heroNum, heroValue(), motionOff)
    }

    fun heroLabelText(): String {
        val base = when {
            ReportState.selectedCategory >= 0 && ReportState.selectedRow >= 0 ->
                "${data.categories.getOrNull(ReportState.selectedCategory)?.name.orEmpty()} · ${data.rows.getOrNull(ReportState.selectedRow)?.label.orEmpty()}"
            ReportState.selectedCategory >= 0 -> data.categories.getOrNull(ReportState.selectedCategory)?.name.orEmpty()
            ReportState.selectedRow >= 0 -> data.rows.getOrNull(ReportState.selectedRow)?.label.orEmpty()
            else -> data.heroLabel
        }
        return base
    }

    fun heroValue(): Long {
        if (ReportState.selectedCategory >= 0 && ReportState.selectedRow >= 0) {
            return data.rows.getOrNull(ReportState.selectedRow)?.amounts?.getOrNull(ReportState.selectedCategory) ?: 0L
        }
        if (ReportState.selectedCategory >= 0) {
            return data.categoryTotals.getOrNull(ReportState.selectedCategory) ?: 0L
        }
        if (ReportState.selectedRow >= 0) {
            return data.rows.getOrNull(ReportState.selectedRow)?.total ?: 0L
        }
        return data.total
    }

    fun heroSubText(): String {
        if (data.total == 0L) {
            return "هنوز خرجی ثبت نشده"
        }
        if (ReportState.selectedCategory >= 0 || ReportState.selectedRow >= 0) {
            val v = heroValue()
            val pct = if (data.total > 0) Math.round(v.toDouble() / data.total * 100).toInt() else 0
            return "${faDigit(pct.toLong())}٪ از ${data.heroPeriodWord}"
        }
        if (ReportState.compareOn) {
            if (data.prevTotal <= 0) return "دوره قبل خرجی نداشت"
            val pct = data.deltaPct
            val word = if (data.deltaSign > 0) "کمتر" else if (data.deltaSign < 0) "بیشتر" else "مثل"
            if (data.deltaSign == 0) return "مثل دوره قبل"
            return "${faDigit(Math.abs(pct).toLong())}٪ $word از دوره قبل"
        }
        if (data.total == 0L) return "هنوز خرجی ثبت نشده"
        val days = (data.rows.size * if (data.period == ReportPeriod.WEEK) 1 else if (data.period == ReportPeriod.MONTH) 5 else 30).coerceAtLeast(1)
        val avg = data.total / days
        return "میانگین ${data.unitWord} ${fmtNum(avg)}"
    }

    fun stripHintText(): String {
        if (data.total == 0L) return "هنوز خرجی ثبت نشده"
        if (ReportState.selectedCategory >= 0) {
            val c = data.categories.getOrNull(ReportState.selectedCategory) ?: return ""
            val pct = if (data.total > 0) Math.round(c.total.toDouble() / data.total * 100).toInt() else 0
            return "${c.name}  ${fmtNum(c.total)}  ${faDigit(pct.toLong())}٪"
        }
        return "روی خط بکش یا بزن تا دسته را فیلتر کنی"
    }

    fun refreshStripHint() {
        currentStripHint?.text = stripHintText()
    }

    fun refreshLegend(legend: LinearLayout, d: ReportData) {
        legend.removeAllViews()
        buildLegend(legend, d, currentStrip, { idx ->
            ReportState.selectedCategory = idx
            ReportState.selectedRow = -1
            currentStrip?.setSelected(idx, true)
            refreshLegend(legend, d)
            refreshStripHint()
            rebuildRowsAndHero()
        }, motionOff)
    }

    fun updateCompareBtn(btn: TextView) {
        val on = ReportState.compareOn
        val enabled = data.prevTotal > 0 || data.total > 0
        btn.isEnabled = enabled
        btn.alpha = if (enabled) 1f else 0.4f
        btn.background = if (on) roundBg(ReportTokens.chip, ReportTokens.red, ReportTokens.chipRadius)
        else roundBg(ReportTokens.chip, 0, ReportTokens.chipRadius)
        btn.setTextColor(if (on) ReportTokens.text else ReportTokens.muted)
    }

    fun rebuildRowsAndHero() {
        // بازسازی hero
        currentHeroLabel?.text = heroLabelText()
        currentHeroSub?.text = heroSubText()
        currentHeroNum?.let {
            animateHeroCount(it, heroValue(), motionOff)
        }
        // ترتیب ردیف‌ها و بازسازی
        rebuildRowsOnly()
        // انیمیشن‌های Strip همگام
        currentStrip?.let { s ->
            if (ReportState.selectedCategory >= 0) s.setSelected(ReportState.selectedCategory, true)
        }
    }

    fun rebuildRowsOnly() {
        val rowsCol = currentRows ?: return
        val d = data
        val prevTops = HashMap<Int, Int>()
        for (i in currentRowViews.indices) {
            val rv = currentRowViews[i]
            prevTops[rv.index] = rv.root.top
        }
        currentRowViews.clear()
        rowsCol.removeAllViews()

        if (d.total == 0L) {
            // حالت بدون داده: ردیف‌ها با «—»
            for ((idx, row) in d.rows.withIndex()) {
                val holder = buildRow(rowsCol, idx, row, d, motionOff, isDisabled = true)
                currentRowViews.add(holder)
            }
            return
        }

        val ordered: List<Pair<Int, ReportRow>> = if (ReportState.sortByAmount) {
            val base = if (ReportState.selectedCategory >= 0) {
                ReportCalc.sortRowsByAmount(d.rows, ReportState.selectedCategory)
            } else {
                ReportCalc.sortRowsByAmount(d.rows, null)
            }
            // نگاشت به ایندکس اصلی
            val indices = base.map { r -> d.rows.indexOf(r).coerceAtLeast(0) }
            base.mapIndexed { i, row -> indices[i] to row }
        } else {
            d.rows.mapIndexed { i, row -> i to row }
        }

        // محاسبه S (بزرگ‌ترین جمع ردیف‌ها یا دوره قبل)
        var sMax = 1L
        for (row in d.rows) {
            if (row.total > sMax) sMax = row.total
            if (ReportState.compareOn && row.prevTotal > sMax) sMax = row.prevTotal
        }

        // قبل از اضافه کردن، top قبلی‌ها را از روی index گرفته بودیم.
        // برای انیمیشن FLIP، از map قدیمی استفاده می‌کنیم.
        val holderByIndex = HashMap<Int, RowViewHolder>()

        for ((origIdx, row) in ordered) {
            val holder = buildRow(rowsCol, origIdx, row, d, motionOff, sMax)
            currentRowViews.add(holder)
            holderByIndex[origIdx] = holder
        }

        // FLIP animation
        if (!motionOff) {
            rowsCol.post {
                for ((origIdx, holder) in holderByIndex) {
                    val oldTop = prevTops[origIdx]
                    if (oldTop != null) {
                        val newTop = holder.root.top
                        val delta = (oldTop - newTop).toFloat()
                        if (Math.abs(delta) > 1f) {
                            holder.root.translationY = delta
                            holder.root.animate().translationY(0f)
                                .setDuration(ReportTokens.rowReorder.toLong())
                                .setInterpolator(ReportTokens.curve)
                                .start()
                        }
                    }
                }
            }
        }
    }

    // Holder for row
    class RowViewHolder(
        val index: Int,
        val root: LinearLayout,
        val label: TextView,
        val amount: TextView,
        val fillLine: View,
        val fillCat: View,
        val tick: View,
        val expandHost: FrameLayout
    )

    fun buildRow(
        parent: LinearLayout,
        index: Int,
        row: ReportRow,
        d: ReportData,
        motionOff: Boolean,
        sMax: Long = 1L,
        isDisabled: Boolean = false
    ): RowViewHolder {
        val rowWrap = LinearLayout(act)
        rowWrap.orientation = LinearLayout.VERTICAL
        rowWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val rowTop = LinearLayout(act)
        rowTop.orientation = LinearLayout.HORIZONTAL
        rowTop.gravity = Gravity.CENTER_VERTICAL
        rowTop.layoutDirection = View.LAYOUT_DIRECTION_RTL
        rowTop.setPadding(0, rdp(act, ReportTokens.rowTopMargin.toFloat()), 0, 0)

        val label = TextView(act).apply {
            text = row.label
            textSize = ReportTokens.rowLabelSize
            typeface = act.fontText(400)
            setTextColor(ReportTokens.muted)
            maxLines = 1
            width = rdp(act, ReportTokens.rowLabelW.toFloat())
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        rowTop.addView(label)

        // line container
        val lineWrap = FrameLayout(act)
        val track = View(act)
        track.background = roundBg(ReportTokens.lineTrack, 0, ReportTokens.rowLineRadius)
        lineWrap.addView(track, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, rdp(act, ReportTokens.rowLineH.toFloat()), Gravity.CENTER_VERTICAL))

        val fillLine = View(act)
        fillLine.background = roundBg(ReportTokens.text, 0, ReportTokens.rowLineRadius)
        lineWrap.addView(fillLine, FrameLayout.LayoutParams(0, rdp(act, ReportTokens.rowLineH.toFloat()), Gravity.CENTER_VERTICAL).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        })

        val fillCat = View(act)
        fillCat.background = roundBg(ReportTokens.red, 0, ReportTokens.rowLineRadius)
        lineWrap.addView(fillCat, FrameLayout.LayoutParams(0, rdp(act, ReportTokens.rowLineH.toFloat()), Gravity.CENTER_VERTICAL).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        })

        val tick = View(act)
        tick.background = roundBg(ReportTokens.compareTick, 0, 1)
        lineWrap.addView(tick, FrameLayout.LayoutParams(rdp(act, ReportTokens.rowTickW.toFloat()), rdp(act, ReportTokens.rowTickH.toFloat()), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply {
            translationY = -rdpf(act, ReportTokens.rowTickOffset.toFloat())
        })
        tick.alpha = if (ReportState.compareOn) 1f else 0f

        rowTop.addView(lineWrap, LinearLayout.LayoutParams(0, rdp(act, ReportTokens.rowLineH.toFloat()).coerceAtLeast(rdp(act, 12f)), 1f).apply {
            rightMargin = rdp(act, 8f)
            leftMargin = rdp(act, 8f)
        })

        val amt = TextView(act).apply {
            textSize = ReportTokens.rowAmountSize
            typeface = act.fontMono()
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.LEFT
            width = rdp(act, ReportTokens.rowAmountW.toFloat())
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
            if (ReportState.selectedRow == index) {
                ReportState.selectedRow = -1
            } else {
                ReportState.selectedRow = index
            }
            refreshRowSelection()
            rebuildRowsAndHero()
            currentHeroLabel?.text = heroLabelText()
            currentHeroSub?.text = heroSubText()
        }

        // کلیک تراکنش‌ها (توی expand) در refreshRowSelection ساخته می‌شه.

        // انیمیشن رشد خط
        rowsColPost {
            val w = lineWrap.width
            if (w <= 0) return@rowsColPost
            val denom = sMax.coerceAtLeast(1L).toFloat()
            val frac = (row.total.toFloat() / denom).coerceIn(0f, 1f)
            val fracCat = if (ReportState.selectedCategory >= 0)
                (row.amounts.getOrElse(ReportState.selectedCategory) { 0L }.toFloat() / denom).coerceIn(0f, 1f)
            else 0f
            val targetW = (w * frac).toInt()
            val targetCatW = (w * fracCat).toInt()

            if (motionOff) {
                (fillLine.layoutParams as FrameLayout.LayoutParams).width = targetW
                fillLine.requestLayout()
                (fillCat.layoutParams as FrameLayout.LayoutParams).width = targetCatW
                fillCat.requestLayout()
                if (ReportState.selectedCategory >= 0) {
                    fillLine.background = roundBg(ReportTokens.lineGrayFiltered, 0, ReportTokens.rowLineRadius)
                } else {
                    fillLine.background = roundBg(ReportTokens.text, 0, ReportTokens.rowLineRadius)
                }
            } else {
                val startW = 0
                val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = ReportTokens.rowGrow.toLong()
                    startDelay = (index * ReportTokens.rowDelay).toLong()
                    interpolator = ReportTokens.curve
                    addUpdateListener {
                        val p = it.animatedValue as Float
                        val lp = fillLine.layoutParams as FrameLayout.LayoutParams
                        lp.width = (targetW * p).toInt()
                        fillLine.layoutParams = lp
                        val lp2 = fillCat.layoutParams as FrameLayout.LayoutParams
                        lp2.width = (targetCatW * p).toInt()
                        fillCat.layoutParams = lp2
                    }
                    start()
                }
                if (ReportState.selectedCategory >= 0) {
                    fillLine.background = roundBg(ReportTokens.lineGrayFiltered, 0, ReportTokens.rowLineRadius)
                } else {
                    fillLine.background = roundBg(ReportTokens.text, 0, ReportTokens.rowLineRadius)
                }
            }

            // تیک مقایسه
            if (ReportState.compareOn && row.prevTotal > 0) {
                val prevFrac = (row.prevTotal.toFloat() / denom).coerceIn(0f, 1f)
                val prevX = w * prevFrac
                val target = (prevX - tick.width / 2f).coerceIn(0f, w - tick.width.toFloat())
                val lp = tick.layoutParams as FrameLayout.LayoutParams
                lp.leftMargin = 0
                lp.rightMargin = 0
                tick.translationX = -target // در RTL، tr از راست اندازه‌گیری می‌شه
                tick.alpha = if (motionOff) 1f else 0f
                if (!motionOff) tick.animate().alpha(1f).setDuration(ReportTokens.rowTickFade.toLong()).start()
            } else {
                tick.alpha = 0f
            }
        }

        parent.addView(rowWrap)
        return holder
    }

    fun rowsColPost(f: () -> Unit) {
        currentRows?.postDelayed(f, 60L)
    }

    fun refreshRowSelection() {
        // نمایش/عدم نمایش expand
        for (holder in currentRowViews) {
            val selected = (holder.index == ReportState.selectedRow)
            holder.label.setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
            holder.amount.setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
            holder.root.alpha = if (ReportState.selectedRow >= 0 && !selected) 0.45f else 1f
            holder.root.post {
                if (selected) {
                    val expanded = buildExpandedTx(holder.index)
                    holder.expandHost.removeAllViews()
                    holder.expandHost.addView(expanded)
                    if (!motionOff) {
                        holder.expandHost.alpha = 0f
                        holder.expandHost.animate().alpha(1f).setDuration(ReportTokens.rowExpand.toLong())
                            .setInterpolator(ReportTokens.curve).start()
                    }
                } else {
                    holder.expandHost.removeAllViews()
                }
            }
        }
    }

    fun buildExpandedTx(rowIndex: Int): View {
        val d = data
        val row = d.rows.getOrNull(rowIndex) ?: return View(act)
        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val catFilter = ReportState.selectedCategory
        val catsToShow = if (catFilter >= 0) listOf(catFilter) else d.categories.indices.toList()

        val allTx = ArrayList<Pair<Int, Tx>>()
        for (ci in catsToShow) {
            val txs = row.transactions.getOrNull(ci).orEmpty()
            for (tx in txs) allTx.add(ci to tx)
        }
        allTx.sortByDescending { it.second.amount }

        if (allTx.isEmpty()) {
            val emptyTv = TextView(act).apply {
                text = "تراکنشی نیست"
                setTextColor(ReportTokens.dim)
                textSize = ReportTokens.txTitleSize
                typeface = act.fontText(400)
                setPadding(0, rdp(act, ReportTokens.txTopMargin.toFloat()), 0, rdp(act, ReportTokens.txRowPaddingBottom.toFloat()))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            col.addView(emptyTv)
            return col
        }

        val maxShow = 4
        val shown = allTx.take(maxShow)
        for ((ci, tx) in shown) {
            val txRow = LinearLayout(act)
            txRow.orientation = LinearLayout.HORIZONTAL
            txRow.gravity = Gravity.CENTER_VERTICAL
            txRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
            txRow.setPadding(rdp(act, ReportTokens.txPadStart.toFloat()), rdp(act, ReportTokens.txTopMargin.toFloat()), 0, 0)

            val dot = View(act)
            dot.background = roundBg(d.categories[ci].color, 0, 1)
            txRow.addView(dot, LinearLayout.LayoutParams(rdp(act, ReportTokens.txDotSize.toFloat()), rdp(act, ReportTokens.txDotSize.toFloat())).apply {
                leftMargin = rdp(act, 8f)
            })

            val title = TextView(act).apply {
                text = ReportCalc.titleOf(tx)
                setTextColor(Color.parseColor("#B4B4B4"))
                textSize = ReportTokens.txTitleSize
                typeface = act.fontText(400)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            txRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = rdp(act, 8f)
                rightMargin = rdp(act, 8f)
            })

            val amt = TextView(act).apply {
                text = fmtNum(tx.amount)
                setTextColor(ReportTokens.muted)
                textSize = ReportTokens.txAmountSize
                typeface = act.fontMono()
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            txRow.addView(amt)

            txRow.setOnClickListener {
                act.showTxDetailsSheet(tx, tx.accountId.toString())
            }
            col.addView(txRow)
        }

        val rest = allTx.size - shown.size
        if (rest > 0) {
            val moreTv = TextView(act).apply {
                text = "${faDigit(rest.toLong())} مورد دیگر"
                setTextColor(ReportTokens.dim)
                textSize = ReportTokens.txAmountSize
                typeface = act.fontText(400)
                setPadding(rdp(act, ReportTokens.txPadStart.toFloat()), rdp(act, 8f), 0, 0)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            col.addView(moreTv)
        }

        return col
    }

    fun animateHeroCount(tv: TextView, target: Long, motionOff: Boolean) {
        if (motionOff) {
            tv.text = fmtNum(target)
            return
        }
        val currentText = tv.text?.toString()?.replace(",", "")?.toLongOrNull() ?: 0L
        val start = currentText
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ReportTokens.heroCount.toLong()
            interpolator = ReportTokens.easeOutCubic
            addUpdateListener {
                val p = it.animatedValue as Float
                val v = (start + (target - start) * p).toLong()
                tv.text = fmtNum(v)
            }
            start()
        }
    }

    fun reload() {
        renderContent(true)
    }

    // ===== Bottom sheet =====
    fun openAccountSheet() {
        val dlg = android.app.Dialog(act)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val root = LinearLayout(act)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.background = roundBgTop(ReportTokens.sheetBg, ReportTokens.sheetRadius)
        root.setPadding(rdp(act, ReportTokens.sheetPadH.toFloat()), rdp(act, ReportTokens.sheetPadTop.toFloat()),
            rdp(act, ReportTokens.sheetPadH.toFloat()), rdp(act, ReportTokens.sheetPadBottom.toFloat()))

        val handle = View(act)
        handle.background = roundBg(ReportTokens.handle, 0, 2)
        val handleWrap = FrameLayout(act)
        handleWrap.addView(handle, FrameLayout.LayoutParams(rdp(act, ReportTokens.sheetHandleW.toFloat()), rdp(act, ReportTokens.sheetHandleH.toFloat()), Gravity.CENTER))
        root.addView(handleWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rdp(act, 14f)))

        val title = TextView(act).apply {
            text = "حساب"
            setTextColor(ReportTokens.muted)
            textSize = ReportTokens.sheetTitleSize
            typeface = act.fontText(400)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, rdp(act, 8f), 0, rdp(act, 4f))
        }
        root.addView(title)

        // options: همه + accounts
        val options = ArrayList<Pair<Long?, String>>()
        options.add(Pair(null, "همه حساب‌ها"))
        for (a in accounts) options.add(Pair(a.id, a.name))

        for ((idx, opt) in options.withIndex()) {
            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            row.setPadding(0, rdp(act, ReportTokens.sheetRowPadV.toFloat()), 0, rdp(act, ReportTokens.sheetRowPadV.toFloat()))

            val name = TextView(act).apply {
                text = opt.second
                textSize = ReportTokens.sheetRowSize
                typeface = act.fontText(400)
                setTextColor(if (ReportState.accountId == opt.first) ReportTokens.text else ReportTokens.muted)
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val cb = FrameLayout(act)
            val selected = ReportState.accountId == opt.first
            cb.background = roundBg(if (selected) ReportTokens.red else Color.TRANSPARENT,
                if (selected) 0 else Color.parseColor("#444444"), 1)
            row.addView(cb, LinearLayout.LayoutParams(rdp(act, ReportTokens.sheetCheckbox.toFloat()), rdp(act, ReportTokens.sheetCheckbox.toFloat())).apply {
                leftMargin = rdp(act, 8f)
            })

            row.setOnClickListener {
                ReportState.accountId = opt.first
                ReportState.selectedCategory = -1
                ReportState.selectedRow = -1
                saveAccountId(act, opt.first)
                dlg.dismiss()
                reload()
            }
            root.addView(row)

            if (idx < options.size - 1) {
                val div = View(act)
                div.background = roundBg(ReportTokens.divider, 0, 0)
                root.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rdp(act, 1f)))
            }
        }

        dlg.setContentView(root)
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.62f }
        }
        dlg.setCanceledOnTouchOutside(true)
        dlg.show()
    }

    filterBtn.setOnClickListener { openAccountSheet() }

    // Initial render
    renderContent(false)
}

// ===== helpers UI =====
private fun buildLegend(
    parent: LinearLayout,
    d: ReportData,
    strip: ShareStripView?,
    onClick: (Int) -> Unit,
    motionOff: Boolean
) {
    val ctx = parent.context as MainActivity
    val act = ctx
    for ((i, c) in d.categories.withIndex()) {
        val selected = ReportState.selectedCategory == i
        val chip = LinearLayout(act)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.layoutDirection = View.LAYOUT_DIRECTION_RTL
        chip.setPadding(rdp(act, 9f), rdp(act, 5f), rdp(act, 9f), rdp(act, 5f))
        chip.background = roundBg(ReportTokens.chip,
            if (selected) Color.parseColor("#333333") else 0, ReportTokens.chipRadius)

        val swatch = View(act)
        swatch.background = roundBg(c.color, 0, 0)
        chip.addView(swatch, LinearLayout.LayoutParams(rdp(act, 7f), rdp(act, 7f)).apply {
            leftMargin = rdp(act, 6f)
            rightMargin = rdp(act, 6f)
        })

        val name = TextView(act).apply {
            text = c.name
            textSize = ReportTokens.legendSize
            typeface = act.fontText(400)
            setTextColor(if (selected) ReportTokens.text else ReportTokens.muted)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        chip.addView(name)

        val totalSum = d.categoryTotals.sum().coerceAtLeast(1L)
        val pct = Math.round(c.total.toDouble() / totalSum * 100).toInt()
        val pctTv = TextView(act).apply {
            text = "${faDigit(pct.toLong())}٪"
            textSize = ReportTokens.legendPctSize
            typeface = act.fontMono()
            setTextColor(ReportTokens.dim)
            setPadding(rdp(act, 6f), 0, 0, 0)
        }
        chip.addView(pctTv)

        chip.setOnClickListener {
            val newIdx = if (ReportState.selectedCategory == i) -1 else i
            onClick(newIdx)
        }
        parent.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = rdp(act, 3f)
            rightMargin = rdp(act, 3f)
        })
    }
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
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CFCFCF")
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = rdpf(c, 1.5f)
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val s = minOf(w, h) / 24f
        canvas.save()
        canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f)
        canvas.scale(s, s)
        // linear part
        canvas.drawLine(4f, 7f, 13f, 7f, p)
        canvas.drawLine(17f, 7f, 20f, 7f, p)
        canvas.drawLine(4f, 17f, 7f, 17f, p)
        canvas.drawLine(11f, 17f, 20f, 17f, p)
        // circles
        canvas.drawCircle(15f, 7f, 2f, p)
        canvas.drawCircle(9f, 17f, 2f, p)
        canvas.restore()
    }
}

// ===== Font helpers (بدون تغییر) =====
private fun MainActivity.fontMono(): android.graphics.Typeface {
    return try {
        android.graphics.Typeface.createFromAsset(assets, "space_mono_regular.ttf")
    } catch (_: Throwable) {
        android.graphics.Typeface.MONOSPACE
    }
}

private fun MainActivity.fontSpaceGroteskLight(): android.graphics.Typeface {
    return try {
        android.graphics.Typeface.createFromAsset(assets, "space_grotesk_light.ttf")
    } catch (_: Throwable) {
        android.graphics.Typeface.DEFAULT
    }
}
