package app.pool.money

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.roundToInt

private var selectedAccId: Long? = null
private var smsCatState: String? = null
private var smsAnimateNext = false
private val pendingOrder = ArrayList<Long>()
private var pendingIndex = 0
private var allSavedUntil = 0L
private var lastRailIndex = 0
private var homeSearchQuery = ""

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
    private val baseR = dpf(c, 1.25f).coerceAtLeast(1.25f)

    private var phase = 0f
    private var waveTime = 0f
    private var energy = 0f
    private var scrubbing = false
    private var lastFrameMs = 0L

    fun setPhase(pos: Float) {
        if (Math.abs(pos - phase) > 0.003f) {
            phase = pos
            invalidate()
        }
    }

    fun setScrubbing(active: Boolean) {
        scrubbing = active
        energy = if (active) maxOf(energy, 0.85f) else maxOf(energy, 0.95f)
        invalidate()
    }

    fun kick(amount: Float = 0.26f) {
        energy = (energy + amount).coerceAtMost(1.15f)
        invalidate()
    }

    fun kickSettle() {
        energy = maxOf(energy, 0.95f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val nowMs = SystemClock.uptimeMillis()
        if (lastFrameMs == 0L) lastFrameMs = nowMs
        val dt = ((nowMs - lastFrameMs).coerceIn(0L, 48L)) / 1000f
        lastFrameMs = nowMs

        if (energy > 0.01f) {
            waveTime += dt * 6.4f
            if (!scrubbing) {
                energy = (energy - dt * 0.82f).coerceAtLeast(0f)
            }
            postInvalidateOnAnimation()
        }

        val active = energy > 0.01f
        val xShift = (((phase * sp * 0.42f) % sp) + sp) % sp
        val yShift = (((phase * sp * 0.15f) % sp) + sp) % sp
        val baseAlpha = 68f

        var y = sp / 2f + yShift - sp
        while (y < h + sp) {
            val fy = (1f - y / h).coerceIn(0f, 1f)
            var x = sp / 2f + xShift - sp
            while (x < w + sp) {
                val fx = (1f - x / w).coerceIn(0f, 1f)
                val spatial = (0.20f + 0.80f * fx) * (0.25f + 0.75f * fy)
                if (active) {
                    val band1 = kotlin.math.sin(waveTime * 1.15f - x * 0.050f + y * 0.028f)
                    val band2 = kotlin.math.sin(waveTime * 0.80f + x * 0.032f - y * 0.040f)
                    val wave = 1f + energy * (0.20f * band1 + 0.10f * band2)
                    p.alpha = (baseAlpha * spatial * wave).toInt().coerceIn(0, 104)
                    val dx = energy * dpf(context, 1.1f) * kotlin.math.sin(waveTime * 0.85f + y * 0.045f)
                    val dy = energy * dpf(context, 1.4f) * kotlin.math.sin(waveTime * 1.05f + x * 0.052f)
                    val radius = baseR * (1f + energy * 0.26f * (0.5f + 0.5f * band1))
                    canvas.drawCircle(x + dx, y + dy, radius, p)
                } else {
                    p.alpha = (baseAlpha * spatial).toInt().coerceIn(0, 86)
                    canvas.drawCircle(x, y, baseR, p)
                }
                x += sp
            }
            y += sp
        }
    }
}

private class PendingSwipeFrameLayout(c: Context) : FrameLayout(c) {
    var onSwipe: ((Int) -> Unit)? = null
    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var horizontalSwipe = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                horizontalSwipe = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.15f) {
                    horizontalSwipe = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_UP -> {
                if (horizontalSwipe) {
                    val dx = ev.x - downX
                    if (kotlin.math.abs(dx) >= dp(context, 44)) {
                        // In RTL layouts, a left swipe advances to the next unread item.
                        onSwipe?.invoke(if (dx < 0f) 1 else -1)
                    }
                }
                horizontalSwipe = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                horizontalSwipe = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return horizontalSwipe || super.onTouchEvent(ev)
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
    var fillTransaction = false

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
            if (fillTransaction) {
                val center = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ring.color
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(cx, cy, dpf(context, 4.5f), center)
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
    var initialSelected: Int = 0
    var onStart: (() -> Unit)? = null
    var onScrub: ((Float) -> Unit)? = null
    var onSelect: ((Int) -> Unit)? = null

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
    private var currentPos = 0f
    private var overscroll = 0f
    private var overscrollAnim: ValueAnimator? = null
    private var pulseAnim: ValueAnimator? = null
    private var pulseIndex = -1
    private var pulseT = 1f
    private var lastDetent = -1
    private var lastHapticTick = Int.MIN_VALUE
    private var initialized = false
    private var velocityTracker: VelocityTracker? = null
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
        if (stopX.isEmpty()) return 0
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

    private fun xFromPos(pos: Float): Float {
        val n = stopX.size
        if (n == 0) return 0f
        if (n == 1) return stopX[0]
        val p = pos.coerceIn(0f, (n - 1).toFloat())
        val i = p.toInt().coerceIn(0, n - 1)
        val f = p - i
        if (i >= n - 1) return stopX[n - 1]
        return stopX[i] + (stopX[i + 1] - stopX[i]) * f
    }

    fun setPos(pos: Float, fromTouch: Boolean = false) {
        val maxIdx = (labels.size - 1).coerceAtLeast(0)
        val clamped = pos.coerceIn(0f, maxIdx.toFloat())
        if (Math.abs(clamped - currentPos) < 0.0002f) return
        val previousPos = currentPos
        currentPos = clamped
        val nearest = Math.round(currentPos).coerceIn(0, maxIdx)
        var crossedMajor = false
        if (fromTouch && previousPos != clamped) {
            crossedMajor = (0..maxIdx).any { mark ->
                (previousPos < mark && clamped >= mark) ||
                    (previousPos > mark && clamped <= mark)
            }
        }
        if (nearest != lastDetent && Math.abs(currentPos - nearest) < 0.22f) {
            lastDetent = nearest
            triggerPulse(nearest)
        }
        if (fromTouch) {
            val tickStep = dpf(context, 8f).coerceAtLeast(6f)
            val tickIndex = (xFromPos(currentPos) / tickStep).toInt()
            if (tickIndex != lastHapticTick) {
                performHapticFeedback(
                    if (crossedMajor) HapticFeedbackConstants.LONG_PRESS
                    else HapticFeedbackConstants.CLOCK_TICK
                )
                lastHapticTick = tickIndex
            } else if (crossedMajor) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
        invalidate()
    }

    private fun triggerPulse(idx: Int) {
        pulseIndex = idx
        pulseAnim?.cancel()
        pulseT = 0f
        pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pulseT = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateOverscrollToZero() {
        overscrollAnim?.cancel()
        if (Math.abs(overscroll) < 0.5f) {
            overscroll = 0f
            return
        }
        overscrollAnim = ValueAnimator.ofFloat(overscroll, 0f).apply {
            duration = 260
            interpolator = PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
            addUpdateListener {
                overscroll = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeStops(w.toFloat())
        if (!initialized) {
            initialized = true
            val maxIdx = (labels.size - 1).coerceAtLeast(0)
            val init = initialSelected.coerceIn(0, maxIdx)
            currentPos = init.toFloat()
            lastDetent = init
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (labels.isEmpty() || w <= 0 || stopX.isEmpty()) return
        val m = computeMargin(w)
        val left = m.coerceAtMost(w / 2f)
        val right = (w - m).coerceAtLeast(w / 2f)

        canvas.save()
        canvas.translate(overscroll * 0.28f, 0f)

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
            val highlight = (1f - Math.abs(currentPos - i)).coerceIn(0f, 1f)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = blendColor(majorColorBase, NC.WHITE, highlight * 0.65f)
                strokeWidth = dpf(context, 1.2f).coerceAtLeast(1.2f)
            }
            val half = dpf(context, 8.5f) + highlight * dpf(context, 1.5f)
            canvas.drawLine(sx, lineY - half, sx, lineY + half, mp)
        }

        val indX = xFromPos(currentPos) + overscroll
        val half = dpf(context, 12.5f)
        canvas.drawLine(indX, lineY - half, indX, lineY + half, indicatorPaint)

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
            val factor = (1f - Math.abs(currentPos - i)).coerceIn(0f, 1f)
            val paint = Paint(if (factor > 0.5f) labelActive else labelInactive).apply {
                color = blendColor(inactiveColor, activeColor, factor)
            }
            val text = ellipsize(labels[i], paint, maxW)
            canvas.drawText(text, tx, labelBaselineY, paint)
        }
        canvas.restore()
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
                onStart?.invoke()
                downX = ev.x
                downY = ev.y
                dragging = false
                committed = false
                startSelected = Math.round(currentPos)
                lastDetent = Math.round(currentPos)
                lastHapticTick = (xFromPos(currentPos) / dpf(context, 8f).coerceAtLeast(6f)).roundToInt()
                overscrollAnim?.cancel()
                overscroll = 0f
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(ev)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true
                }
                if (dragging && stopX.isNotEmpty()) {
                    val rightEdge = stopX.first()
                    val leftEdge = stopX.last()
                    val rawX = ev.x
                    overscroll = when {
                        rawX > rightEdge -> ((rawX - rightEdge) * 0.28f).coerceAtMost(dpf(context, 22f))
                        rawX < leftEdge -> ((rawX - leftEdge) * 0.28f).coerceAtLeast(-dpf(context, 22f))
                        else -> 0f
                    }
                    val pos = posFromX(rawX)
                    setPos(pos, true)
                    onScrub?.invoke(pos)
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
                val maxIdx = (labels.size - 1).coerceAtLeast(0)
                if (ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    dragging = false
                    animateOverscrollToZero()
                    onSelect?.invoke(startSelected.coerceIn(0, maxIdx))
                    return true
                }
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                val flingMin = dpf(context, 360f)
                val biased = when {
                    dragging && vx < -flingMin -> currentPos + 0.45f
                    dragging && vx > flingMin -> currentPos - 0.45f
                    else -> currentPos
                }
                val target = (if (dragging) Math.round(biased) else nearestStop(ev.x))
                    .coerceIn(0, maxIdx)
                dragging = false
                animateOverscrollToZero()
                if (target != Math.round(currentPos)) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                if (Math.abs(currentPos - target) < 0.01f) triggerPulse(target)
                onSelect?.invoke(target)
                return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        overscrollAnim?.cancel()
        overscrollAnim = null
        pulseAnim?.cancel()
        pulseAnim = null
        velocityTracker?.recycle()
        velocityTracker = null
    }
}

internal fun MainActivity.buildHome(c: LinearLayout) {
    // Ensure the category schema once per home render, not once for every transaction row.
    TransactionCategoryRepo.ensure(this)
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
    val accountOrderPrefs = getSharedPreferences(ACCOUNT_ORDER_PREFS, Context.MODE_PRIVATE)
    val storedAccountOrder = accountOrderPrefs.getString(ACCOUNT_ORDER_KEY, "").orEmpty()
        .split(",").mapNotNull { it.toLongOrNull() }
    val railAccounts = sortAccountsBySavedOrder(rawAccounts.filterNot {
        it.name.startsWith("تست A") || it.name.startsWith("تست B")
    }, storedAccountOrder)
    val allTxs = Repo.txs(this, 400)
    val transactionIdsForHome = allTxs.map { it.id }
    val categorySelectionsForHome = TransactionCategoryRepo.selectionsForTransactions(this, transactionIdsForHome)
    val transactionTitlesForHome = Repo.transactionTitles(this, transactionIdsForHome)
    val splitTransactionIdsForHome = TransactionCategoryRepo.splitTransactionIds(this, transactionIdsForHome)
    val validTransferGroupsForHome = Repo.validTransferGroupIdsForTransactions(this, allTxs)
    val validRailIds = railAccounts.map { it.id }.toSet()
    if (selectedAccId != null && railAccounts.none { it.id == selectedAccId }) selectedAccId = null

    val accBal = LinkedHashMap<Long, Long>()
    for (a in railAccounts) {
        accBal[a.id] = Repo.accountBalance(this, a.id)
    }

    fun persianDigits(value: String): String = value.map { ch ->
        if (ch in '0'..'9') ('۰'.code + (ch.code - '0'.code)).toChar() else ch
    }.joinToString("")

    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fontText(500)
        textSize = spf(act, PoolTypography.BODY)
    }
    var maxDueW = 0f
    for (d in 1..7) {
        val w = labelPaint.measureText("${persianDigits(d.toString())} روز دیگر")
        if (w > maxDueW) maxDueW = w
    }
    val todayW = labelPaint.measureText("امروز")
    if (todayW > maxDueW) maxDueW = todayW
    val fixedDueW = maxOf(maxDueW, dp(act, 50).toFloat()).toInt()

    fun formatDueLabel(days: Int): String {
        if (days <= 0) return "امروز"
        val prefix = "${persianDigits(days.toString())} روز دیگ"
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
        val heroBal = if (selAcc == null) accBal.values.fold(0L, ::saturatingAdd) else (accBal[selAcc.id] ?: 0L)

        val heroWrap = LinearLayout(act)
        heroWrap.orientation = LinearLayout.VERTICAL
        heroWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL
        heroWrap.gravity = Gravity.RIGHT
        heroWrap.setPadding(dp(act, 10), dp(act, 10), dp(act, 10), dp(act, 6))

        val line1 = txt("الان توی $heroName", PoolTypography.CARD, NC.MUTED, 300).apply {
            gravity = Gravity.RIGHT
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        heroWrap.addView(line1, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        heroWrap.addView(hero(Money.fmt(heroBal), PoolTypography.HERO, NC.WHITE).apply {
            gravity = Gravity.RIGHT
            setPadding(0, dp(act, 2), 0, dp(act, 2))
        })
        heroWrap.addView(txt("تومان داری", PoolTypography.CARD, NC.WHITE, 300).apply {
            gravity = Gravity.RIGHT
        })
        return heroWrap
    }

    fun catOf(t: Tx): String {
        if (t.id in splitTransactionIdsForHome) return "تقسیم‌شده"
        val parts = t.note.split("·").map { it.trim() }
        val cat = categorySelectionsForHome[t.id]?.displayName ?: parts.getOrNull(1).orEmpty()
        if (cat.isNotBlank()) {
            val itemsRaw = parts.getOrNull(2).orEmpty()
            val itemsFmt = if (itemsRaw.isNotBlank()) {
                val arr = itemsRaw.split(Regex("[،,]|\\s+و\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
                if (arr.size > 2) "${arr.take(2).joinToString("، ")} و ${arr.size - 2} مورد دیگه"
                else itemsRaw
            } else ""
            return if (itemsFmt.isNotBlank()) "$cat · $itemsFmt" else cat
        }
        return when {
            t.type == "in" -> "درآمد"
            t.groupId != null && t.groupId in validTransferGroupsForHome -> "انتقال"
            else -> ""
        }
    }

    fun titleOf(t: Tx): String {
        transactionTitlesForHome[t.id]?.let { return it }
        return transactionDefaultTitle(t, t.groupId != null && t.groupId in validTransferGroupsForHome)
    }

    fun buildTimelineFor(accId: Long?): LinearLayout {
        val timelineCol = LinearLayout(act)
        timelineCol.orientation = LinearLayout.VERTICAL
        timelineCol.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val query = homeSearchQuery.trim().lowercase()
            .replace("ي", "ی").replace("ك", "ک")
            .replace("۰", "0").replace("۱", "1").replace("۲", "2").replace("۳", "3")
            .replace("۴", "4").replace("۵", "5").replace("۶", "6").replace("۷", "7")
            .replace("۸", "8").replace("۹", "9")
        var saved = allTxs.filter {
            it.status == "saved" &&
                it.accountId in validRailIds &&
                (accId == null || it.accountId == accId) &&
                (query.isBlank() || listOf(
                    titleOf(it), it.note, Money.fmt(it.amount),
                    Jalali.formatShort(it.ts), Jalali.formatTime(it.ts),
                    rawAccounts.firstOrNull { a -> a.id == it.accountId }?.name.orEmpty(),
                    catOf(it), if (it.type == "in") "درآمد واریز" else "هزینه برداشت"
                ).joinToString(" ").lowercase()
                    .replace("ي", "ی").replace("ك", "ک").contains(query))
        }

        if (accId == null) {
            saved = timelineTransferRows(saved, validTransferGroupsForHome)
        }

        val todayStart = Jalali.todayStart()
        val earliestTs = saved.minOfOrNull { it.ts }
        var startDay = shiftLocalDays(todayStart, -6)
        if (earliestTs != null) {
            val d = Jalali.fromMillis(earliestTs)
            val eStart = Jalali.toMillis(d.jy, d.jm, d.jd)
            if (eStart < startDay) startDay = eStart
        }
        startDay = maxOf(startDay, shiftLocalDays(todayStart, -30))

        val days = ArrayList<Long>()
        var dd = todayStart
        while (dd >= startDay) {
            days.add(dd)
            dd = shiftLocalDays(dd, -1)
        }

        val rows = ArrayList<Pair<Long, Tx?>>()
        for (day in days) {
            val nextDay = shiftLocalDays(day, 1)
            val dayTxs = saved.filter { it.ts in day until nextDay }
                .sortedWith(compareByDescending<Tx> { it.ts }.thenByDescending { it.id })
            if (dayTxs.isEmpty()) rows.add(day to null)
            else for (t in dayTxs) rows.add(day to t)
        }

        var lastDay = -1L
        for ((idx, pair) in rows.withIndex()) {
            val (day, tx) = pair
            val firstTransactionOfDay = day != lastDay && tx != null
            if (day != lastDay) {
                lastDay = day
                val dayTitle = when (day) {
                    todayStart -> "امروز"
                    shiftLocalDays(todayStart, -1) -> "دیروز"
                    else -> {
                        val d = Jalali.fromMillis(day)
                        "${Jalali.weekdayFa(day)} ${d.jd} ${Jalali.monthName(d.jm)}"
                    }
                }
                timelineCol.addView(act.nativeTxt(dayTitle, PoolTypography.BODY, NC.MUTED, 400).apply {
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
                fillTransaction = firstTransactionOfDay
            }
            row.addView(rail, LinearLayout.LayoutParams(dp(act, 24), LinearLayout.LayoutParams.MATCH_PARENT))

            if (tx == null) {
                val emptyTv = txt("بدون تراکنش", PoolTypography.BODY, NC.MUTED, 400).apply {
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

                val titleTv = txt(titleOf(tx), PoolTypography.CARD, NC.WHITE, 500).apply { gravity = Gravity.RIGHT }
                topLine.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (tx.id in splitTransactionIdsForHome) {
                    topLine.addView(SplitTransactionIconView(act), LinearLayout.LayoutParams(dp(act,18), dp(act,18)).apply {
                        marginStart = dp(act,7)
                    })
                }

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

                val time = Jalali.formatTime(tx.ts).map { ch ->
                    if (ch in '0'..'9') ('۰'.code + (ch - '0')).toChar() else ch
                }.joinToString("")
                val accName = rawAccounts.firstOrNull { it.id == tx.accountId }?.name ?: "حساب"
                val sub = if (tx.groupId != null && tx.groupId in validTransferGroupsForHome) {
                    val peer = Repo.transferPeer(act, tx.groupId, tx.id)
                    if (peer == null) {
                        listOf("گروه انتقال نامعتبر", time).joinToString(" · ")
                    } else {
                        val outTx = if (tx.type == "out") tx else peer
                        val inTx = if (tx.type == "in") tx else peer
                        val fromName = rawAccounts.firstOrNull { it.id == outTx.accountId }?.name ?: accName
                        val toName = rawAccounts.firstOrNull { it.id == inTx.accountId }?.name ?: "?"
                        listOf("از $fromName به $toName", time).joinToString(" · ")
                    }
                } else if (tx.groupId != null) {
                    listOf("گروه انتقال نامعتبر", time).joinToString(" · ")
                } else {
                    val cat = catOf(tx)
                    if (accId == null) {
                        listOf(cat, accName, time).filter { it.isNotBlank() }.joinToString(" · ")
                    } else {
                        listOf(cat, time).filter { it.isNotBlank() }.joinToString(" · ")
                    }
                }
                val subTv = txt(sub, PoolTypography.CAPTION, NC.MUTED, 400).apply { gravity = Gravity.RIGHT }
                textCol.addView(subTv, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(act, 3) })

                row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                // Keep one click target for the whole row. Making every nested
                // TextView/container clickable creates competing touch targets and
                // can route taps inconsistently when today's rows are rebuilt.
                fun clearNestedClickTargets(view: View) {
                    if (view !== row) {
                        view.setOnClickListener(null)
                        view.isClickable = false
                        view.isFocusable = false
                    }
                    if (view is android.view.ViewGroup) {
                        for (childIndex in 0 until view.childCount) {
                            clearNestedClickTargets(view.getChildAt(childIndex))
                        }
                    }
                }
                clearNestedClickTargets(row)
                row.isClickable = true
                row.isFocusable = true
                row.setOnClickListener {
                    act.showTxDialog(
                        tx,
                        rawAccounts.firstOrNull { it.id == tx.accountId }?.name ?: "حساب"
                    )
                }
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
    dateCol.addView(nativeTxt("${Jalali.weekdayFa(now)} ${jd.jd} ${Jalali.monthName(jd.jm)}", PoolTypography.BODY, NC.MUTED, 400).apply {
        gravity = Gravity.RIGHT
    })
    dateCol.addView(txt(greeting, PoolTypography.LARGE_TITLE, NC.WHITE, 300).apply {
        gravity = Gravity.RIGHT
        setPadding(0, dp(act, 2), 0, 0)
    })
    header.addView(dateCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

    val addTile = FrameLayout(this).apply {
        background = tileBg()
        setOnClickListener { act.addManualTransactionDialog() }
    }
    val addIc = IconView(this).apply { kind = "plus"; color = NC.WHITE }
    addTile.addView(addIc, FrameLayout.LayoutParams(dp(act, 22), dp(act, 22), Gravity.CENTER))
    header.addView(addTile, LinearLayout.LayoutParams(dp(act, 44), dp(act, 44)).apply {
        leftMargin = dp(act, 8)
    })
    val searchTile = FrameLayout(this).apply {
        background = tileBg()
        clipToOutline = true
    }
    val searchIc = IconView(this).apply { kind = "search"; color = NC.WHITE }
    searchTile.addView(searchIc, FrameLayout.LayoutParams(dp(act, 22), dp(act, 22), Gravity.CENTER))
    header.addView(searchTile, LinearLayout.LayoutParams(dp(act, 44), dp(act, 44)))

    pageCol.addView(header)
    var homeSearchExpanded = false
    var searchFieldAnimator: ValueAnimator? = null
    val homeSearchInput = android.widget.EditText(act).apply {
        hint = "جست‌وجوی تراکنش‌ها"
        setHintTextColor(NC.MUTED)
        setTextColor(NC.WHITE)
        textSize = 14f
        typeface = act.fontText(400)
        setSingleLine(true)
        background = roundBg(NC.CARD2, NC.STROKE, 14)
        setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 10))
        setText(homeSearchQuery)
        visibility = View.GONE
    }
    pageCol.addView(homeSearchInput, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 48)
    ).apply { topMargin = dp(act, 10); bottomMargin = dp(act, 4) })
    fun animateHomeSearchField(expanded: Boolean, targetHeight: Int) {
        val params = homeSearchInput.layoutParams
        val wasVisible = homeSearchInput.visibility == View.VISIBLE
        searchFieldAnimator?.cancel()
        if (expanded && !wasVisible) {
            params.height = 0
            homeSearchInput.layoutParams = params
            homeSearchInput.alpha = 0f
            homeSearchInput.translationY = -dp(act, 8).toFloat()
            homeSearchInput.visibility = View.VISIBLE
        }
        val startHeight = params.height.coerceAtLeast(0)
        val endHeight = if (expanded) targetHeight else 0
        val startAlpha = homeSearchInput.alpha
        val endAlpha = if (expanded) 1f else 0f
        val startTranslation = homeSearchInput.translationY
        val endTranslation = if (expanded) 0f else -dp(act, 8).toFloat()
        searchFieldAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (expanded) 440L else 300L
            interpolator = PathInterpolator(0.16f, 1f, 0.3f, 1f)
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                params.height = (startHeight + (endHeight - startHeight) * fraction).toInt()
                homeSearchInput.layoutParams = params
                homeSearchInput.alpha = startAlpha + (endAlpha - startAlpha) * fraction
                homeSearchInput.translationY = startTranslation + (endTranslation - startTranslation) * fraction
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (searchFieldAnimator === animation) {
                        params.height = if (expanded) targetHeight else 0
                        homeSearchInput.layoutParams = params
                        homeSearchInput.alpha = if (expanded) 1f else 0f
                        homeSearchInput.translationY = endTranslation
                        if (!expanded) homeSearchInput.visibility = View.GONE
                        searchFieldAnimator = null
                    }
                }
            })
            start()
        }
    }
    searchTile.setOnClickListener {
        homeSearchExpanded = !homeSearchExpanded
        animateHomeSearchField(homeSearchExpanded, dp(act, 48))
        if (homeSearchExpanded) {
            homeSearchInput.requestFocus()
            val imm = act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(homeSearchInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }
    homeSearchInput.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
            actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
            homeSearchQuery = homeSearchInput.text?.toString().orEmpty()
            act.refresh(true)
            true
        } else false
    }

    val heroHost = FrameLayout(this)
    heroHost.clipChildren = true
    heroHost.clipToPadding = true
    pageCol.addView(heroHost, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(act, 10) })

    val rawPending = Repo.pendingTxs(this)
    // Collapse only structurally valid two-row transfer groups. Malformed legacy
    // groups remain visible row-by-row instead of silently hiding extra members.
    val pendingList = pendingTransferDisplayRows(rawPending)
    val pendingIds = pendingList.map { it.id }
    pendingOrder.removeAll { it !in pendingIds }
    for (id in pendingIds) if (id !in pendingOrder) pendingOrder.add(id)
    if (pendingIndex >= pendingOrder.size) pendingIndex = 0

    val curPending = pendingOrder.getOrNull(pendingIndex)?.let { id ->
        pendingList.firstOrNull { it.id == id }
    }
    val M = pendingOrder.size
    val N = pendingIndex + 1

    if (curPending != null) {
        val accName = rawAccounts.firstOrNull { it.id == curPending.accountId }?.name ?: "بانک"
        val transferPeer = curPending.groupId?.let {
            Repo.transferPeer(act, it, curPending.id)
        }
        val isTransfer = transferPeer != null
        val stackWrap = PendingSwipeFrameLayout(this).apply {
            onSwipe = { direction ->
                if (pendingOrder.size > 1) {
                    smsCatState = null
                    pendingIndex = (pendingIndex + direction + pendingOrder.size) % pendingOrder.size
                    smsAnimateNext = true
                    act.refresh(false)
                }
            }
        }
        stackWrap.clipChildren = false
        stackWrap.clipToPadding = false

        if (M > 2) {
            val layer2 = View(this)
            layer2.background = roundBg(Color.parseColor("#0a0a0a"), 0, 18)
            stackWrap.addView(layer2, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ).apply {
                leftMargin = dp(act, 20)
                rightMargin = dp(act, 20)
                topMargin = dp(act, 16)
            })
        }
        if (M > 1) {
            val layer1 = View(this)
            layer1.background = roundBg(Color.parseColor("#0d0d0d"), 0, 18)
            stackWrap.addView(layer1, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ).apply {
                leftMargin = dp(act, 10)
                rightMargin = dp(act, 10)
                topMargin = dp(act, 8)
            })
        }

        val smsCard = LinearLayout(this)
        smsCard.orientation = LinearLayout.VERTICAL
        smsCard.layoutDirection = View.LAYOUT_DIRECTION_RTL
        smsCard.background = cardBg()
        smsCard.setPadding(dp(act, 16), dp(act, 14), dp(act, 16), dp(act, 14))
        smsCard.setOnClickListener {
            act.showTxDetailsSheet(curPending, accName)
        }

        val smsTop = LinearLayout(this)
        smsTop.orientation = LinearLayout.HORIZONTAL
        smsTop.gravity = Gravity.CENTER_VERTICAL
        smsTop.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val titleWrap = LinearLayout(this)
        titleWrap.orientation = LinearLayout.HORIZONTAL
        titleWrap.gravity = Gravity.CENTER_VERTICAL
        titleWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val redSquare = View(this)
        redSquare.background = roundBg(NC.RED, 0, 1)
        titleWrap.addView(redSquare, LinearLayout.LayoutParams(dp(act, 7), dp(act, 7)).apply {
            leftMargin = dp(act, 8)
        })
        val headText = if (isTransfer) "انتقال جدید بین حساب‌ها" else "پیامک جدید از $accName"
        titleWrap.addView(txt(headText, PoolTypography.BODY, NC.MUTED, 400))

        smsTop.addView(titleWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (M > 1) {
            val counterText = mono("$N از $M", 12f, NC.MUTED, false).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            smsTop.addView(counterText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(act, 10) })
        }
        smsCard.addView(smsTop)

        val amtRow = LinearLayout(this)
        amtRow.orientation = LinearLayout.HORIZONTAL
        amtRow.gravity = Gravity.CENTER_VERTICAL
        amtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        amtRow.setPadding(0, dp(act, 10), 0, dp(act, 8))

        val sign = if (curPending.type == "in") "+" else "-"
        amtRow.addView(mono("$sign${Money.fmt(curPending.amount)}", 26f, NC.WHITE, false).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
        })
        val balText = if (curPending.balance != null) "مانده ${Money.fmt(curPending.balance)}" else ""
        amtRow.addView(mono(balText, 12f, NC.MUTED, false).apply {
            gravity = Gravity.LEFT
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(act, 8)
            }
        })
        smsCard.addView(amtRow)

        val chipsRow = LinearLayout(this)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.gravity = Gravity.CENTER_VERTICAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

        if (!isTransfer) {
            val cats = listOf("خوراکی", "حمل‌ونقل")
            for (cat in cats) {
                val selected = (smsCatState == cat)
                val chip = txt(cat, PoolTypography.CAPTION, if (selected) Color.BLACK else NC.WHITE, 500).apply {
                    isSingleLine = true
                    gravity = Gravity.CENTER
                    background = if (selected) roundBg(NC.WHITE, 0, 10) else roundBg(Color.parseColor("#1a1a1a"), 0, 10)
                    setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
                    setOnClickListener {
                        smsCatState = cat
                        act.refresh(false)
                    }
                }
                chipsRow.addView(chip, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(act, 5) })
            }
        }

        val regBtn = txt(if (!isTransfer && smsCatState == null) "ثبت، بدون اعمال دسته‌بندی" else "ثبت", PoolTypography.CAPTION, Color.BLACK, 500).apply {
            isSingleLine = true
            gravity = Gravity.CENTER
            background = roundBg(NC.WHITE, 0, 12)
            setPadding(dp(act, 16), dp(act, 7), dp(act, 16), dp(act, 7))
            setOnClickListener {
                val categoryNote = if (!isTransfer && curPending.note.isBlank()) smsCatState else null
                val saved = Repo.setSaved(act, curPending.id, categoryNote)
                if (saved) {
                    smsCatState = null
                    Notifier.cancel(act, curPending.id)
                    Repo.transferPeerForTransaction(act, curPending.id)?.let {
                        Notifier.cancel(act, it.id)
                        pendingOrder.remove(it.id)
                    }
                    pendingOrder.remove(curPending.id)
                    if (pendingOrder.isEmpty()) {
                        allSavedUntil = System.currentTimeMillis() + 1500
                        pendingIndex = 0
                    } else if (pendingIndex >= pendingOrder.size) {
                        pendingIndex = 0
                    }
                    smsAnimateNext = true
                }
                act.refresh(false)
            }
        }
        chipsRow.addView(regBtn, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply { leftMargin = dp(act, 5) })

        smsCard.addView(chipsRow)

        smsCard.setOnLongClickListener {
            act.showNothingConfirm(
                "نادیده گرفتن پیامک",
                message = "این مورد حذف بشه؟",
                positive = "بله"
            ) {
                // Delete through Repo so linked transfer rows and their tx_meta
                // records are removed atomically in one database transaction.
                val deleted = Repo.deleteTx(act, curPending.id)
                if (deleted) {
                    Notifier.cancel(act, curPending.id)
                    transferPeer?.let {
                        Notifier.cancel(act, it.id)
                        pendingOrder.remove(it.id)
                    }
                    pendingOrder.remove(curPending.id)
                    if (pendingOrder.isEmpty()) {
                        allSavedUntil = System.currentTimeMillis() + 1500
                        pendingIndex = 0
                    } else if (pendingIndex >= pendingOrder.size) {
                        pendingIndex = 0
                    }
                    smsAnimateNext = true
                }
                act.refresh(false)
            }
            true
        }

        stackWrap.addView(smsCard, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = if (M > 1) dp(act, 16) else 0 })

        if (smsAnimateNext) {
            smsAnimateNext = false
            stackWrap.alpha = 0f
            stackWrap.translationX = dp(act, 60).toFloat()
            stackWrap.animate().alpha(1f).translationX(0f).setDuration(320).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start()
        }

        pageCol.addView(stackWrap, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) })
    } else if (System.currentTimeMillis() < allSavedUntil) {
        val remain = (allSavedUntil - System.currentTimeMillis()).coerceAtLeast(0L)
        val doneRow = LinearLayout(this)
        doneRow.orientation = LinearLayout.HORIZONTAL
        doneRow.gravity = Gravity.CENTER
        doneRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        doneRow.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))

        val check = CheckView(this)
        doneRow.addView(check, LinearLayout.LayoutParams(dp(act, 18), dp(act, 18)))
        doneRow.addView(txt("همه‌ی پیامک‌ها ثبت شد", PoolTypography.BODY, NC.MUTED, 400).apply {
            setPadding(dp(act, 8), 0, 0, 0)
        })

        pageCol.addView(doneRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) })

        pageCol.postDelayed({ act.refresh(false) }, remain + 50)
    }

    val insts = ExtraDb.insts(this)
    val nextInst = insts.firstOrNull()
    if (nextInst != null) {
        val dueDays = daysBetweenLocal(Jalali.todayStart(), nextInst.firstDueTs)
        if (dueDays <= 7) {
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
            insInfo.addView(txt("قسط بعدی", PoolTypography.BODY, NC.MUTED, 400).apply { gravity = Gravity.RIGHT })
            insInfo.addView(txt(nextInst.provider, PoolTypography.CARD, NC.WHITE, 500).apply {
                gravity = Gravity.RIGHT
                setPadding(0, dp(act, 4), 0, 0)
            })
            insInfo.addView(txt(Money.fmt(nextInst.instAmount), PoolTypography.CARD, NC.WHITE, 500).apply {
                gravity = Gravity.RIGHT
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setSingleLine(false)
            })
            insCard.addView(insInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val daysCol = LinearLayout(this)
            daysCol.orientation = LinearLayout.VERTICAL
            daysCol.gravity = Gravity.LEFT
            val dueLabel = formatDueLabel(dueDays)
            val dueTv = txt(dueLabel, PoolTypography.BODY, if (dueDays <= 3) NC.RED else NC.MUTED, 500).apply {
                gravity = Gravity.LEFT
                isSingleLine = true
            }
            daysCol.addView(dueTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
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
            daysCol.addView(dots, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(act, 14)
            ).apply { topMargin = dp(act, 10) })
            insCard.addView(daysCol, LinearLayout.LayoutParams(
                fixedDueW,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            pageCol.addView(insCard, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(act, 18) })
        }
    }

    val timelineHost = FrameLayout(this)
    pageCol.addView(timelineHost, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    pageWrap.addView(pageCol, FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.WRAP_CONTENT
    ))
    c.addView(pageWrap, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))
    c.addView(View(this), LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        dp(act, 140)
    ))

    val railLabels = ArrayList<String>()
    railLabels.add("همه")
    for (a in railAccounts) railLabels.add(a.name)

    var committedIdx = if (selectedAccId == null) 0 else {
        val i = railAccounts.indexOfFirst { it.id == selectedAccId }
        if (i >= 0) i + 1 else 0
    }
    lastRailIndex = committedIdx

    val accCache = HashMap<Int, Pair<View, View>>()

    fun getHeroAndTimeline(idx: Int): Pair<View, View> {
        accCache[idx]?.let { return it }
        val safeIdx = idx.coerceIn(0, (railLabels.size - 1).coerceAtLeast(0))
        val id = if (safeIdx == 0) null else railAccounts[safeIdx - 1].id
        val h = buildHeroFor(id)
        val t = buildTimelineFor(id)
        val pair = Pair(h, t)
        accCache[safeIdx] = pair
        return pair
    }

    var railView: AccountsRailView? = null
    var settleAnimator: ValueAnimator? = null
    var visualPos = committedIdx.toFloat()
    var lastDotDetent = committedIdx

    fun syncPair(host: FrameLayout, v1: View, v2: View) {
        if (v1.parent != host) {
            host.addView(v1, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        if (v2 !== v1 && v2.parent != host) {
            host.addView(v2, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        var i = host.childCount - 1
        while (i >= 0) {
            val ch = host.getChildAt(i)
            if (ch !== v1 && ch !== v2) host.removeViewAt(i)
            i--
        }
    }

    fun renderContent(pos: Float) {
        if (railLabels.isEmpty()) return
        val maxIdx = railLabels.size - 1
        val clamped = pos.coerceIn(0f, maxIdx.toFloat())
        val p0 = clamped.toInt().coerceIn(0, maxIdx)
        val p1 = if (p0 < maxIdx) p0 + 1 else p0
        val frac = if (p1 == p0) 0f else (clamped - p0).coerceIn(0f, 1f)

        val (heroF, timeF) = getHeroAndTimeline(p0)
        val (heroC, timeC) = getHeroAndTimeline(p1)
        syncPair(heroHost, heroF, heroC)
        syncPair(timelineHost, timeF, timeC)

        var rollH = maxOf(heroF.height, heroC.height)
        if (rollH <= 0) rollH = dp(act, 132)
        if (heroF === heroC) {
            heroF.translationY = 0f
            heroF.alpha = 1f
        } else {
            heroF.translationY = -frac * rollH
            heroF.alpha = 1f
            heroC.translationY = (1f - frac) * rollH
            heroC.alpha = 1f
        }

        if (timeF === timeC) {
            timeF.translationX = 0f
            timeF.translationY = 0f
            timeF.alpha = 1f
            timeF.scaleX = 1f
            timeF.scaleY = 1f
        } else {
            val smooth = frac * frac * (3f - 2f * frac)
            val slide = dpf(act, 38f)
            timeF.translationX = -frac * slide
            timeF.translationY = -frac * dpf(act, 6f)
            timeF.alpha = (1f - smooth).coerceIn(0f, 1f)
            timeF.scaleX = 1f - 0.03f * frac
            timeF.scaleY = 1f - 0.03f * frac
            timeC.translationX = (1f - frac) * slide
            timeC.translationY = (1f - frac) * dpf(act, 10f)
            timeC.alpha = smooth.coerceIn(0f, 1f)
            timeC.scaleX = 0.97f + 0.03f * frac
            timeC.scaleY = 0.97f + 0.03f * frac
            // The two account timelines overlap during the rail transition.
            // Keep the visually dominant timeline above the fading one so its
            // transaction rows receive taps; transparent views still intercept touch.
            if (frac < 0.5f) timeF.bringToFront() else timeC.bringToFront()
        }
    }

    fun applyVisualPos(pos: Float) {
        val maxIdx = (railLabels.size - 1).coerceAtLeast(0)
        val clamped = pos.coerceIn(0f, maxIdx.toFloat())
        visualPos = clamped
        dotBg.setPhase(clamped)
        railView?.setPos(clamped, false)
        renderContent(clamped)
    }

    fun prepareNeighbors(center: Int) {
        for (d in listOf(-1, 1)) {
            val ni = center + d
            if (ni in railLabels.indices) getHeroAndTimeline(ni)
        }
    }

    fun animateToPos(targetIdx: Int) {
        val maxIdx = (railLabels.size - 1).coerceAtLeast(0)
        val target = targetIdx.coerceIn(0, maxIdx)
        settleAnimator?.cancel()
        settleAnimator = null
        val start = visualPos
        if (Math.abs(start - target) < 0.001f) {
            selectedAccId = if (target == 0) null else railAccounts[target - 1].id
            committedIdx = target
            lastRailIndex = target
            applyVisualPos(target.toFloat())
            prepareNeighbors(target)
            return
        }
        val dist = Math.abs(target - start)
        val dur = (230f + dist * 85f).toInt().coerceIn(240, 450)
        var cancelled = false
        val anim = ValueAnimator.ofFloat(start, target.toFloat())
        anim.duration = dur.toLong()
        anim.interpolator = PathInterpolator(0.16f, 1f, 0.3f, 1f)
        anim.addUpdateListener { applyVisualPos(it.animatedValue as Float) }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }
            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled) {
                    selectedAccId = if (target == 0) null else railAccounts[target - 1].id
                    committedIdx = target
                    lastRailIndex = target
                    applyVisualPos(target.toFloat())
                    pageCol.postDelayed({ prepareNeighbors(target) }, 120)
                }
            }
        })
        settleAnimator = anim
        anim.start()
    }

    val initialRail = lastRailIndex.coerceIn(0, (railLabels.size - 1).coerceAtLeast(0))
    val rv = AccountsRailView(this).apply {
        labels = railLabels
        initialSelected = initialRail
        onStart = {
            settleAnimator?.cancel()
            settleAnimator = null
            lastDotDetent = Math.round(visualPos)
            dotBg.setScrubbing(true)
        }
        onScrub = { pos ->
            dotBg.setScrubbing(true)
            val detent = Math.round(pos).coerceIn(0, (railLabels.size - 1).coerceAtLeast(0))
            if (detent != lastDotDetent) {
                lastDotDetent = detent
                dotBg.kick(0.24f)
            }
            applyVisualPos(pos)
        }
        onSelect = { idx ->
            dotBg.setScrubbing(false)
            dotBg.kickSettle()
            animateToPos(idx)
        }
    }
    railView = rv

    val railWrap = LinearLayout(this)
    railWrap.orientation = LinearLayout.VERTICAL
    railWrap.setBackgroundColor(Color.TRANSPARENT)
    railWrap.tag = "acc_rail"

    val fade = View(this)
    val gd = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(
            Color.TRANSPARENT,
            Color.parseColor("#99000000"),
            Color.parseColor("#E6000000"),
            Color.BLACK
        )
    )
    fade.background = gd
    railWrap.addView(fade, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        dp(act, 40)
    ))

    val railInner = LinearLayout(this)
    railInner.orientation = LinearLayout.VERTICAL
    railInner.setBackgroundColor(Color.BLACK)
    railInner.addView(
        rv,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 66))
    )
    railWrap.addView(railInner, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    c.post {
        val scroll = c.parent as? ScrollView ?: return@post
        val host = scroll.parent as? FrameLayout ?: return@post
        for (i in host.childCount - 1 downTo 0) {
            if (host.getChildAt(i).tag == "acc_rail") host.removeViewAt(i)
        }
        host.addView(
            railWrap,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
    }

    applyVisualPos(committedIdx.toFloat())
    heroHost.post { renderContent(visualPos) }
    pageCol.postDelayed({ prepareNeighbors(committedIdx) }, 200)
}
