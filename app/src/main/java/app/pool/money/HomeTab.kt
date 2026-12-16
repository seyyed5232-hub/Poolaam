package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

private var selectedAccId: Long? = null
private var smsCatState = "خوراکی"
private var smsAnimateNext = false
private val pendingOrder = ArrayList<Long>()
private var pendingIndex = 0
private var allSavedUntil = 0L
private var lastRailIndex = 0

private fun spf(c: Context, v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.resources.displayMetrics)

private fun blendColor(c1: Int, c2: Int, f: Float): Int {
    val t = f.coerceIn(0f, 1f)
    val a = (Color.alpha(c1) * (1f - t) + Color.alpha(c2) * t).toInt()
    val r = (Color.red(c1) * (1f - t) + Color.red(c2) * t).toInt()
    val g = (Color.green(c1) * (1f - t) + Color.green(c2) * t).toInt()
    val b = (Color.blue(c1) * (1f - t) + Color.blue(c2) * t).toInt()
    return Color.argb(a, r, g, b)
}

private class HeroDottedBgView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val sp = dp(c, 9).toFloat().coerceAtLeast(6f)
    private val r = dpf(c, 1.2f).coerceAtLeast(1.2f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        var y = sp / 2f
        while (y < h) {
            val fy = (1f - y / h).coerceIn(0f, 1f)
            var x = sp / 2f
            while (x < w) {
                val fx = (1f - x / w).coerceIn(0f, 1f)
                val factor = (0.20f + 0.80f * fx) * (0.25f + 0.75f * fy)
                p.alpha = (46f * factor).toInt().coerceIn(0, 64)
                canvas.drawCircle(x, y, r, p)
                x += sp
            }
            y += sp
        }
    }
}

private class CheckView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NC.MUTED
        style = Paint.Style.STROKE
        strokeWidth = dpf(c, 1.8f).coerceAtLeast(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val path = Path()
        path.moveTo(w * 0.18f, h * 0.52f)
        path.lineTo(w * 0.42f, h * 0.76f)
        path.lineTo(w * 0.84f, h * 0.26f)
        canvas.drawPath(path, p)
    }
}

private class TimelineRailView(c: Context) : View(c) {
    var isFirst = false
    var isLast = false
    var filled = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = dpf(context, 17f)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            strokeWidth = dpf(context, 1f).coerceAtLeast(1.5f)
        }
        if (!isFirst) canvas.drawLine(cx, 0f, cx, cy, linePaint)
        if (!isLast) canvas.drawLine(cx, cy, cx, height.toFloat(), linePaint)
        if (filled) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#333333")
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, dpf(context, 2.5f), p)
        } else {
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#666666")
                style = Paint.Style.STROKE
                strokeWidth = dpf(context, 1.5f).coerceAtLeast(2f)
            }
            canvas.drawCircle(cx, cy, dpf(context, 4.5f), ring)
        }
    }
}

private class ProgressDotsView(c: Context) : View(c) {
    var total = 5
    var active = 0
    var activeColor: Int = NC.RED

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (total <= 0) return
        val gap = dpf(context, 5f)
        val side = dpf(context, 6f).coerceAtLeast(5f)
        var x = 0f
        val top = (height - side) / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until total) {
            p.color = if (i < active) activeColor else Color.parseColor("#2a2a2a")
            canvas.drawRect(x, top, x + side, top + side, p)
            x += side + gap
        }
    }
}

private class AccountsRailView(c: Context) : View(c) {
    var labels: List<String> = emptyList()
    var selected: Int = 0
    var initialSelected: Int = 0
    var onScrub: ((Float) -> Unit)? = null
    var onSelect: ((Int) -> Unit)? = null
    var onCancel: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var committed = false
    private var startSelected = 0

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2a2a2a")
        strokeWidth = dpf(c, 1f).coerceAtLeast(1f)
    }
    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#555555")
        strokeWidth = dpf(c, 1f).coerceAtLeast(1f)
    }
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NC.RED
        strokeWidth = dpf(c, 2f).coerceAtLeast(2f)
    }
    private val labelActive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NC.WHITE
        textSize = spf(c, 13f)
        textAlign = Paint.Align.CENTER
        typeface = c.fontText(500)
    }
    private val labelInactive = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5d5d5d")
        textSize = spf(c, 13f)
        textAlign = Paint.Align.CENTER
        typeface = c.fontText(400)
    }

    private var stopX = FloatArray(0)
    private var indicatorX = 0f
    private var hoverPos = 0f
    private var animator: ValueAnimator? = null
    private var pulseAnim: ValueAnimator? = null
    private var pulseIndex = -1
    private var pulseT = 1f
    private var lastPassedStop = -1
    private var animated = false

    private val lineY = dpf(c, 14f)
    private val labelBaselineY = dpf(c, 48f)

    private fun computeMargin(w: Float): Float {
        var maxHalf = 0f
        for (i in labels.indices) {
            val half = labelActive.measureText(labels[i]) / 2f
            if (half > maxHalf) maxHalf = half
        }
        val desired = maxHalf + dpf(context, 8f)
        return maxOf(dpf(context, 18f), desired).coerceAtMost(w / 2f - 1f).coerceAtLeast(0f)
    }

    private fun computeStops(w: Float) {
        val n = labels.size
        if (n == 0) { stopX = FloatArray(0); return }
        val m = computeMargin(w)
        val usable = (w - 2 * m).coerceAtLeast(1f)
        stopX = FloatArray(n) { i ->
            if (n == 1) w - m else w - m - i * usable / (n - 1)
        }
    }

    private fun nearestStop(x: Float): Int {
        if (stopX.isEmpty()) return selected
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in stopX.indices) {
            val d = Math.abs(stopX[i] - x)
            if (d < bestDist) { bestDist = d; best = i }
        }
        return best
    }

    private fun posFromX(x: Float): Float {
        val n = stopX.size
        if (n == 0) return 0f
        if (n == 1) return 0f
        if (x >= stopX[0]) return 0f
        if (x <= stopX[n - 1]) return (n - 1).toFloat()
        var i = 0
        while (i < n - 1 && x < stopX[i + 1]) i++
        val span = (stopX[i] - stopX[i + 1]).coerceAtLeast(1f)
        val t = ((stopX[i] - x) / span).coerceIn(0f, 1f)
        return i + t
    }

    private fun triggerPulse(idx: Int) {
        pulseIndex = idx
        pulseAnim?.cancel()
        pulseT = 0f
        pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pulseT = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateIndicatorTo(targetX: Float, targetPos: Float) {
        animator?.cancel()
        val startX = indicatorX
        val startPos = hoverPos
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                indicatorX = startX + (targetX - startX) * t
                hoverPos = startPos + (targetPos - startPos) * t
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeStops(w.toFloat())
        val init = initialSelected.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
        selected = init
        hoverPos = init.toFloat()
        indicatorX = stopX.getOrElse(init) { w / 2f }
        if (!animated && selected != init && stopX.isNotEmpty()) {
            animated = true
            val target = stopX.getOrElse(selected) { indicatorX }
            animateIndicatorTo(target, selected.toFloat())
        } else if (stopX.isNotEmpty()) {
            indicatorX = stopX.getOrElse(selected) { indicatorX }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (labels.isEmpty() || w <= 0) return
        val m = computeMargin(w)
        val left = m.coerceAtMost(w / 2f)
        val right = (w - m).coerceAtLeast(w / 2f)

        val tickStep = dpf(context, 8f).coerceAtLeast(6f)
        var x = left
        while (x <= right + 0.5f) {
            val nearMajor = stopX.any { Math.abs(it - x) < tickStep / 2.5f }
            if (!nearMajor) {
                val half = dpf(context, 4f)
                canvas.drawLine(x, lineY - half, x, lineY + half, tickPaint)
            }
            x += tickStep
        }

        val majorColorBase = Color.parseColor("#555555")
        for (i in stopX.indices) {
            val sx = stopX[i]
            val highlight = (1f - Math.abs(hoverPos - i)).coerceIn(0f, 1f)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = blendColor(majorColorBase, NC.WHITE, highlight * 0.65f)
                strokeWidth = dpf(context, 1.2f).coerceAtLeast(1.2f)
            }
            val half = dpf(context, 8.5f) + highlight * dpf(context, 1.5f)
            canvas.drawLine(sx, lineY - half, sx, lineY + half, mp)
        }

        if (stopX.isNotEmpty()) {
            val indX = indicatorX.coerceIn(left, right)
            val half = dpf(context, 12.5f)
            canvas.drawLine(indX, lineY - half, indX, lineY + half, indicatorPaint)
        }

        if (pulseIndex >= 0 && pulseT < 1f && pulseIndex < stopX.size) {
            val px = stopX[pulseIndex]
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = NC.RED
                style = Paint.Style.STROKE
                strokeWidth = dpf(context, 1.5f)
                alpha = ((1f - pulseT) * 150f).toInt().coerceIn(0, 255)
            }
            canvas.drawCircle(px, lineY, dpf(context, 4f) + pulseT * dpf(context, 11f), halo)
            val flashHalf = dpf(context, 8.5f) + (1f - pulseT) * dpf(context, 4f)
            val flash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = blendColor(Color.parseColor("#555555"), NC.WHITE, 1f - pulseT)
                strokeWidth = dpf(context, 1.5f)
            }
            canvas.drawLine(px, lineY - flashHalf, px, lineY + flashHalf, flash)
        }

        val activeColor = NC.WHITE
        val inactiveColor = Color.parseColor("#5d5d5d")
        val spacing = if (labels.size > 1) (right - left) / (labels.size - 1) else (right - left)
        val maxW = (spacing * 0.88f).coerceAtLeast(dpf(context, 36f))
        for (i in labels.indices) {
            val tx = stopX.getOrElse(i) { w / 2f }
            val factor = (1f - Math.abs(hoverPos - i)).coerceIn(0f, 1f)
            val paint = Paint(if (factor > 0.5f) labelActive else labelInactive).apply {
                color = blendColor(inactiveColor, activeColor, factor)
            }
            val text = ellipsize(labels[i], paint, maxW)
            canvas.drawText(text, tx, labelBaselineY, paint)
        }
    }

    private fun ellipsize(s: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(s) <= maxWidth) return s
        var t = s
        while (t.length > 1 && paint.measureText("$t…") > maxWidth) t = t.dropLast(1)
        return "$t…"
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                dragging = false
                committed = false
                startSelected = selected
                lastPassedStop = selected
                hoverPos = selected.toFloat()
                indicatorX = stopX.getOrElse(selected) { ev.x }
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true
                }
                if (dragging && stopX.isNotEmpty()) {
                    val left = stopX.last()
                    val right = stopX.first()
                    indicatorX = ev.x.coerceIn(left, right)
                    hoverPos = posFromX(indicatorX)
                    val nearest = Math.round(hoverPos).coerceIn(0, stopX.size - 1)
                    if (nearest != lastPassedStop && Math.abs(hoverPos - nearest) < 0.18f) {
                        lastPassedStop = nearest
                        triggerPulse(nearest)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    invalidate()
                    onScrub?.invoke(hoverPos)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (committed) return true
                committed = true
                if (stopX.isEmpty()) {
                    dragging = false
                    return true
                }
                if (ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    dragging = false
                    selected = startSelected
                    animateIndicatorTo(stopX.getOrElse(startSelected) { indicatorX }, startSelected.toFloat())
                    triggerPulse(startSelected)
                    onCancel?.invoke()
                    return true
                }
                if (dragging) {
                    val target = Math.round(hoverPos).coerceIn(0, stopX.size - 1)
                    selected = target
                    animateIndicatorTo(stopX.getOrElse(target) { indicatorX }, target.toFloat())
                    triggerPulse(target)
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    dragging = false
                    Handler(Looper.getMainLooper()).post { onSelect?.invoke(target) }
                } else {
                    val target = nearestStop(ev.x)
                    if (target != selected) {
                        selected = target
                        animateIndicatorTo(stopX.getOrElse(target) { indicatorX }, target.toFloat())
                        triggerPulse(target)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        Handler(Looper.getMainLooper()).post { onSelect?.invoke(target) }
                    } else {
                        triggerPulse(target)
                    }
                }
                return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
        pulseAnim?.cancel()
        pulseAnim = null
    }
}

internal fun MainActivity.buildHome(c: LinearLayout) {
    val act = this
    val jd = Jalali.today()
    val now = System.currentTimeMillis()
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour < 12 -> "صبح بخیر"
        hour < 18 -> "عصر بخیر"
        else -> "شب بخیر"
    }

    val rawAccounts = Repo.accounts(this)
    val railAccounts = rawAccounts.filterNot {
        it.name.startsWith("تست A") || it.name.startsWith("تست B")
    }
    val allTxs = Repo.txs(this, 400)
    val validRailIds = railAccounts.map { it.id }.toSet()
    if (selectedAccId != null && railAccounts.none { it.id == selectedAccId }) selectedAccId = null

    val accBal = LinkedHashMap<Long, Long>()
    for (a in railAccounts) {
        val latest = allTxs.firstOrNull { it.accountId == a.id && it.balance != null }?.balance
        val bal: Long = latest ?: allTxs.filter { it.accountId == a.id && it.status == "saved" }
            .sumOf { if (it.type == "in") it.amount else -it.amount }
        accBal[a.id] = bal
    }

    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fontText(500)
        textSize = spf(act, 13f)
    }
    var maxDueW = 0f
    for (d in 1..7) {
        val w = labelPaint.measureText("$d روز دیگر")
        if (w > maxDueW) maxDueW = w
    }
    val todayW = labelPaint.measureText("امروز")
    if (todayW > maxDueW) maxDueW = todayW
    val fixedDueW = maxOf(maxDueW, dp(act, 50).toFloat()).toInt()

    fun formatDueLabel(days: Int): String {
        if (days <= 0) return "امروز"
        val prefix = "$days روز دیگ"
        var best = prefix + "ر"
        var bestDiff = kotlin.math.abs(labelPaint.measureText(best) - maxDueW)
        var count = 0
        while (count < 8) {
            count++
            val cand = prefix + "ـ".repeat(count) + "ر"
            val diff = kotlin.math.abs(labelPaint.measureText(cand) - maxDueW)
            if (diff < bestDiff) {
                bestDiff = diff
                best = cand
            }
            if (labelPaint.measureText(cand) >= maxDueW) break
        }
        return best
    }

    fun buildHeroFor(accId: Long?): LinearLayout {
        val selAcc = if (accId == null) null else railAccounts.firstOrNull { it.id == accId }
        val heroName = if (selAcc == null) "کیفت" else selAcc.name.removePrefix("بانک ").trim().ifEmpty { selAcc.name }
        val heroBal = if (selAcc == null) accBal.values.sum() else (accBal[selAcc.id] ?: 0L)

        val heroWrap = LinearLayout(act)
        heroWrap.orientation = LinearLayout.VERTICAL
        heroWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL
        heroWrap.gravity = Gravity.RIGHT
        heroWrap.setPadding(dp(act, 10), dp(act, 10), dp(act, 10), dp(act, 6))

        val line1 = txt("الان توی $heroName", 16f, NC.MUTED, 300).apply {
            gravity = Gravity.RIGHT
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        heroWrap.addView(line1, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        heroWrap.addView(hero(Money.fmt(heroBal), 52f, NC.WHITE).apply {
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 2), 0, dp(act, 2))
        })
        heroWrap.addView(txt("تومان داری", 16f, NC.WHITE, 300).apply {
            gravity = Gravity.RIGHT
        })
        return heroWrap
    }

    fun catOf(t: Tx): String {
        val parts = t.note.split("·").map { it.trim() }
        if (parts.size >= 2) {
            val cat = parts[1]
            val itemsRaw = if (parts.size >= 3) parts[2] else ""
            val itemsFmt = if (itemsRaw.isNotBlank()) {
                val arr = itemsRaw.split(Regex("[،,]|\\s+و\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
                if (arr.size > 2) "${arr.take(2).joinToString("، ")} و ${arr.size - 2} مورد دیگه"
                else itemsRaw
            } else ""
            return if (itemsFmt.isNotBlank()) "$cat · $itemsFmt" else cat
        }
        return when {
            t.type == "in" -> "درآمد"
            t.groupId != null -> "انتقال"
            else -> ""
        }
    }

    fun titleOf(t: Tx): String {
        if (t.groupId != null) return "انتقال"
        val parts = t.note.split("·").map { it.trim() }
        if (parts.isNotEmpty() && parts[0].isNotBlank()) return parts[0]
        return when {
            t.type == "in" -> "واریز"
            else -> rawAccounts.firstOrNull { it.id == t.accountId }?.name ?: "تراکنش"
        }
    }

    fun buildTimelineFor(accId: Long?): LinearLayout {
        val timelineCol = LinearLayout(act)
        timelineCol.orientation = LinearLayout.VERTICAL
        timelineCol.layoutDirection = View.LAYOUT_DIRECTION_RTL

        var saved = allTxs.filter {
            it.status == "saved" &&
                it.accountId in validRailIds &&
                (accId == null || it.accountId == accId)
        }

        if (accId == null) {
            val transferOutGroups = saved.filter { it.groupId != null && it.type == "out" }
                .mapNotNull { it.groupId }.toSet()
            saved = saved.filter { t ->
                t.groupId == null || t.type == "out" || t.groupId !in transferOutGroups
            }
        }

        val todayStart = Jalali.todayStart()
        val earliestTs = saved.minOfOrNull { it.ts }
        var startDay = todayStart - 6 * 86400000L
        if (earliestTs != null) {
            val d = Jalali.fromMillis(earliestTs)
            val eStart = Jalali.toMillis(d.jy, d.jm, d.jd)
            if (eStart < startDay) startDay = eStart
        }
        startDay = Math.max(startDay, todayStart - 30 * 86400000L)

        val days = ArrayList<Long>()
        var dd = todayStart
        while (dd >= startDay) {
            days.add(dd)
            dd -= 86400000L
        }

        val rows = ArrayList<Pair<Long, Tx?>>()
        for (day in days) {
            val dayTxs = saved.filter { it.ts in day until (day + 86400000L) }.sortedByDescending { it.ts }
            if (dayTxs.isEmpty()) rows.add(day to null)
            else for (t in dayTxs) rows.add(day to t)
        }

        var lastDay = -1L
        for ((idx, pair) in rows.withIndex()) {
            val (day, tx) = pair
            if (day != lastDay) {
                lastDay = day
                val dayTitle = when (day) {
                    todayStart -> "امروز"
                    todayStart - 86400000L -> "دیروز"
                    else -> {
                        val d = Jalali.fromMillis(day)
                        "${Jalali.weekdayFa(day)} ${d.jd} ${Jalali.monthName(d.jm)}"
                    }
                }
                timelineCol.addView(txt(dayTitle, 13f, NC.MUTED, 400).apply {
                    gravity = Gravity.RIGHT
                    setPadding(0, dp(act, 10), 0, dp(act, 8))
                })
            }

            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.TOP
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            row.minimumHeight = dp(act, if (tx == null) 36 else 46)

            val rail = TimelineRailView(act).apply {
                isFirst = (idx == 0)
                isLast = (idx == rows.size - 1)
                filled = (tx == null)
            }
            row.addView(rail, LinearLayout.LayoutParams(dp(act, 24), LinearLayout.LayoutParams.MATCH_PARENT))

            if (tx == null) {
                val emptyTv = txt("بدون تراکنش", 13f, NC.MUTED, 400).apply {
                    gravity = Gravity.RIGHT
                    setPadding(dp(act, 6), dp(act, 8), dp(act, 4), dp(act, 8))
                }
                row.addView(emptyTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                val textCol = LinearLayout(act)
                textCol.orientation = LinearLayout.VERTICAL
                textCol.layoutDirection = View.LAYOUT_DIRECTION_RTL
                textCol.setPadding(dp(act, 6), dp(act, 8), dp(act, 4), dp(act, 8))

                val topLine = LinearLayout(act)
                topLine.orientation = LinearLayout.HORIZONTAL
                topLine.gravity = Gravity.CENTER_VERTICAL
                topLine.layoutDirection = View.LAYOUT_DIRECTION_RTL

                val titleTv = txt(titleOf(tx), 15f, NC.WHITE, 500).apply { gravity = Gravity.RIGHT }
                topLine.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val sign = if (tx.type == "in") "+" else "-"
                val amtView = mono("$sign${Money.fmt(tx.amount)}", 15f, NC.WHITE, tx.type == "in").apply {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    textDirection = View.TEXT_DIRECTION_LTR
                }
                topLine.addView(amtView)

                textCol.addView(topLine, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))

                val time = Jalali.formatTime(tx.ts)
                val accName = rawAccounts.firstOrNull { it.id == tx.accountId }?.name ?: "حساب"
                val sub = if (tx.groupId != null) {
                    val peer = allTxs.firstOrNull { it.groupId == tx.groupId && it.id != tx.id }
                    val outTx = if (tx.type == "out") tx else peer
                    val inTx = if (tx.type == "in") tx else peer
                    val fromName = rawAccounts.firstOrNull { it.id == outTx?.accountId }?.name ?: accName
                    val toName = rawAccounts.firstOrNull { it.id == inTx?.accountId }?.name
                        ?: rawAccounts.firstOrNull { it.id == peer?.accountId }?.name ?: "?"
                    listOf("از $fromName به $toName", time).joinToString(" · ")
                } else {
                    val cat = catOf(tx)
                    if (accId == null) {
                        listOf(cat, accName, time).filter { it.isNotBlank() }.joinToString(" · ")
                    } else {
                        listOf(cat, time).filter { it.isNotBlank() }.joinToString(" · ")
                    }
                }
                val subTv = txt(sub, 12f, NC.MUTED, 400).apply { gravity = Gravity.RIGHT }
                textCol.addView(subTv, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(act, 3) })

                row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val accForDialog = rawAccounts.firstOrNull { it.id == tx.accountId }?.name ?: "حساب"
                row.setOnClickListener { act.showTxDialog(tx, accForDialog) }
            }
            timelineCol.addView(row)
        }
        return timelineCol
    }

    val pageWrap = FrameLayout(this)
    val dotBg = HeroDottedBgView(this)
    pageWrap.addView(
        dotBg,
        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(act, 240), Gravity.TOP)
    )

    val pageCol = LinearLayout(this)
    pageCol.orientation = LinearLayout.VERTICAL
    pageCol.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val header = LinearLayout(this)
    header.orientation = LinearLayout.HORIZONTAL
    header.gravity = Gravity.CENTER_VERTICAL
    header.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val dateCol = LinearLayout(this)
    dateCol.orientation = LinearLayout.VERTICAL
    dateCol.gravity = Gravity.RIGHT
    dateCol.addView(txt("${Jalali.weekdayFa(now)} ${jd.jd} ${Jalali.monthName(jd.jm)}", 13f, NC.MUTED, 400).apply {
        gravity = Gravity.RIGHT
    })
    dateCol.addView(txt(greeting, 22f, NC.WHITE, 300).apply {
        gravity = Gravity.RIGHT
        setPadding(0, dp(act, 2), 0, 0)
    })
    header.addView(dateCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    val searchTile = FrameLayout(this).apply {
        background = tileBg()
        setOnClickListener {
            tab = 3
            act.refresh(true)
            act.updateNav(true)
        }
    }
    val searchIc = IconView(this).apply { kind = "search"; color = NC.WHITE }
    searchTile.addView(searchIc, FrameLayout.LayoutParams(dp(act, 22), dp(act, 22), Gravity.CENTER))
    header.addView(searchTile, LinearLayout.LayoutParams(dp(act, 44), dp(act, 44)))
    pageCol.addView(header)

    val heroHost = FrameLayout(this)
    pageCol.addView(heroHost
