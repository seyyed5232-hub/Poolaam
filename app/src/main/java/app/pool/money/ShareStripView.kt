package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

class ShareStripView(c: Context) : View(c) {

    var onCategoryChanged: ((Int) -> Unit)? = null

    private var categories: List<ReportCategory> = emptyList()
    private var selectedIndex: Int = -1

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ReportTokens.red
    }

    // انیمیشن‌ها
    private var growProgress = 1f
    private var growAnim: ValueAnimator? = null
    private val itemHeightFractions = HashMap<Int, Float>()
    private val itemAlphaFractions = HashMap<Int, Float>()
    private val heightAnims = HashMap<Int, ValueAnimator>()
    private val alphaAnims = HashMap<Int, ValueAnimator>()

    // لمس
    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downCategory = -1
    private var dragging = false
    private var moved = false

    // برای محاسبه‌ی مرزها
    private var bounds = ArrayList<FloatArray>()

    private val animEnabled: Boolean =
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f

    fun setCategories(cats: List<ReportCategory>, selected: Int) {
        categories = cats
        selectedIndex = selected
        bounds = ArrayList()
        itemHeightFractions.clear()
        itemAlphaFractions.clear()
        cancelAllAnims()

        if (!animEnabled) {
            growProgress = 1f
            for (i in cats.indices) {
                itemHeightFractions[i] = if (i == selected) 1f else 0f
                itemAlphaFractions[i] = if (i == selected) 1f else 0f
            }
            invalidate()
            return
        }

        growProgress = 0f
        growAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ReportTokens.stripGrow.toLong()
            interpolator = ReportTokens.curve
            addUpdateListener {
                growProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        for (i in cats.indices) {
            val targetH = if (i == selected) 1f else 0f
            val targetA = if (i == selected) 1f else 0f
            itemHeightFractions[i] = targetH
            itemAlphaFractions[i] = targetA
        }
    }

    fun setSelected(index: Int, animate: Boolean = true) {
        if (selectedIndex == index) return
        val old = selectedIndex
        selectedIndex = index
        if (!animEnabled || !animate) {
            itemHeightFractions[index] = 1f
            itemAlphaFractions[index] = 1f
            if (old >= 0) {
                itemHeightFractions[old] = 0f
                itemAlphaFractions[old] = 0f
            }
            invalidate()
            return
        }
        animateItem(old, 0f, 0f)
        animateItem(index, 1f, 1f)
    }

    private fun animateItem(idx: Int, targetH: Float, targetA: Float) {
        if (idx < 0) return
        val startH = itemHeightFractions[idx] ?: 0f
        val startA = itemAlphaFractions[idx] ?: 0f
        heightAnims[idx]?.cancel()
        alphaAnims[idx]?.cancel()
        heightAnims[idx] = ValueAnimator.ofFloat(startH, targetH).apply {
            duration = ReportTokens.stripSelectHeight.toLong()
            interpolator = ReportTokens.curve
            addUpdateListener {
                itemHeightFractions[idx] = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        alphaAnims[idx] = ValueAnimator.ofFloat(startA, targetA).apply {
            duration = ReportTokens.stripSelectHeight.toLong()
            interpolator = ReportTokens.curve
            addUpdateListener {
                itemAlphaFractions[idx] = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun cancelAllAnims() {
        growAnim?.cancel()
        growAnim = null
        heightAnims.values.forEach { it.cancel() }
        alphaAnims.values.forEach { it.cancel() }
        heightAnims.clear()
        alphaAnims.clear()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = dp(context, ReportTokens.stripHeightSelected)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (categories.isEmpty()) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val gap = dpf(context, ReportTokens.stripGap.toFloat())
        val totalGap = gap * (categories.size - 1).coerceAtLeast(0)
        val usableW = (w - totalGap).coerceAtLeast(1f)

        val total = categories.fold(0L) { total, category -> saturatingAdd(total, category.total) }.coerceAtLeast(1L)
        val weights = FloatArray(categories.size) { i ->
            categories[i].total.toFloat() / total.toFloat()
        }

        // عرض‌ها با growProgress
        val widths = FloatArray(categories.size) { i ->
            usableW * weights[i] * growProgress
        }

        bounds.clear()

        // RTL: قطعه اول سمت راست
        var x = w
        val radius = dpf(context, ReportTokens.stripCorner.toFloat())
        val baseH = dpf(context, ReportTokens.stripHeightNormal.toFloat())
        val selectedH = dpf(context, ReportTokens.stripHeightSelected.toFloat())

        for (i in categories.indices) {
            val itemW = widths[i]
            if (itemW <= 0.5f) {
                bounds.add(floatArrayOf(x, x))
                continue
            }
            val left = x - itemW
            val right = x
            bounds.add(floatArrayOf(left, right))

            val hFraction = itemHeightFractions[i] ?: 0f
            val aFraction = itemAlphaFractions[i] ?: 0f
            val itemH = baseH + (selectedH - baseH) * hFraction
            val top = (h - itemH) / 2f
            val bottom = top + itemH

            val isSelected = selectedIndex == i
            val isOtherDimmed = selectedIndex >= 0 && selectedIndex != i

            val paint = if (isSelected) redPaint else bgPaint
            if (!isSelected) {
                paint.color = categories[i].color
            }
            val alpha = if (isOtherDimmed) 0.35f else 1f
            paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)

            val rect = RectF(left, top, right, bottom)
            canvas.drawRoundRect(rect, radius, radius, paint)

            x -= (itemW + gap)
        }
    }

    private fun categoryAtX(x: Float): Int {
        if (bounds.isEmpty()) return -1
        for (i in bounds.indices) {
            val b = bounds[i]
            if (x >= b[0] && x <= b[1]) return i
        }
        // بیرون از لبه: نزدیک‌ترین
        var nearest = -1
        var bestDist = Float.MAX_VALUE
        for (i in bounds.indices) {
            val b = bounds[i]
            val mid = (b[0] + b[1]) / 2f
            val d = Math.abs(x - mid)
            if (d < bestDist) {
                bestDist = d
                nearest = i
            }
        }
        return nearest
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (categories.isEmpty()) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                dragging = false
                moved = false
                downCategory = categoryAtX(ev.x)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging || moved) {
                    val c = categoryAtX(ev.x)
                    if (c >= 0 && c != selectedIndex) {
                        setSelected(c, true)
                        onCategoryChanged?.invoke(c)
                        performHaptic()
                    }
                    moved = Math.abs(dx) > touchSlop
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!dragging && !moved && downCategory >= 0) {
                    if (selectedIndex == downCategory) {
                        // لمس دوباره روی همون دسته => برداشتن فیلتر
                        selectedIndex = -1
                        if (animEnabled) {
                            animateItem(downCategory, 0f, 0f)
                        } else {
                            itemHeightFractions[downCategory] = 0f
                            itemAlphaFractions[downCategory] = 0f
                            invalidate()
                        }
                        onCategoryChanged?.invoke(-1)
                        performHaptic()
                    } else {
                        setSelected(downCategory, true)
                        onCategoryChanged?.invoke(downCategory)
                        performHaptic()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun performHaptic() {
        try {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (_: Throwable) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }
}
