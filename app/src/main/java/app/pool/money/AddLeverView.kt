package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import android.view.Gravity
import kotlin.math.roundToInt
import kotlin.math.floor

/**
 * اهرم افزودن قسط/بدهی/طلب.
 * داخلش همه‌چیز از راست حساب می‌شود (Ltr).
 * - ریل 52dp با کادر 1dp #262626، پس‌زمینه #111111، شعاع 14dp
 * - دسته 44×44dp سفید با «+» مشکی (از دو خط)
 * - سه بخش: قسط / بدهی / طلب
 * - ریل نقطه‌ای: مربع‌های 2×2dp با گام cw/6، 4 خط عمودی مرز روی k=0,6,12,18
 * - کشیدن مستقیم؛ برگشت با 500ms NothingEase
 * - کپشن بالای اهرم هنگام کشیدن
 * - سه customAction برای TalkBack
 */
class AddLeverView(c: Context) : FrameLayout(c) {

    var onOpen: ((zone: Int) -> Unit)? = null

    private val ease = PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
    private val haptic = this

    private val names = arrayOf("قسط", "بدهی", "طلب")
    private val railH = dpf(52f)
    private val railRadius = dpf(14f)
    private val railStroke = dpf(1f)
    private val thumbSize = dpf(44f)
    private val thumbRadius = dpf(11f)
    private val thumbMargin = dpf(3f)
    private val zoneStart = dpf(50f)   // 50dp از لبه راست
    private val zoneEndGap = dpf(4f)   // 4dp مانده به لبه چپ
    private val dotGap = dpf(0f)

    private val innerW = { railW - railStroke * 2f }
    private var railW = 0f

    private val dragSlop = ViewConfiguration.get(c).scaledTouchSlop

    // رنگ‌ها
    private val railBg = Color.parseColor("#111111")
    private val railStrokeColor = Color.parseColor("#262626")
    private val thumbIdle = Color.parseColor("#EEEEEE")
    private val thumbActive = Color.parseColor("#E5202E")
    private val dotIdle = Color.parseColor("#2E2E2E")
    private val dotLit = Color.parseColor("#9A9A9A")
    private val lineIdle = Color.parseColor("#333333")
    private val lineLit = Color.parseColor("#DDDDDD")
    private val zoneColor = Color.parseColor("#E5202E")
    private val labelIdle = Color.parseColor("#6A6A6A")
    private val labelPast = Color.parseColor("#AAAAAA")
    private val labelActive = Color.parseColor("#FFFFFF")
    private val captionColor = Color.parseColor("#AAAAAA")

    // state
    private var xPos = 0f         // جابه‌جایی دسته به چپ (px)
    private var dragging = false
    private var downX = 0f
    private var startPos = 0f
    private var zone = -1
    private var lastZone = -1
    private var lastRailTick = Int.MIN_VALUE
    private var anim: ValueAnimator? = null
    private var nudgeAnim: ValueAnimator? = null
    private var colorAnim: ValueAnimator? = null
    private var thumbColor = thumbIdle
    private var labelAlpha = 1f
    private var captionAlpha = 0f
    private var activeZoneForColor = -1
    private var nudgeOffset = 0f

    // ویوهای فرزند
    private val dotRail: DotRailView
    private val thumb: FrameLayout
    private val plusIcon: PlusIconView
    private val caption: TextView
    private val labels = ArrayList<TextView>(3)

    init {
        clipChildren = false
        clipToPadding = false
        layoutDirection = LAYOUT_DIRECTION_LTR

        // ریل
        dotRail = DotRailView(c)
        addView(dotRail, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // برچسب‌ها
        for (i in 0..2) {
            val tv = TextView(c).apply {
                text = names[i]
                textSize = PoolTypography.BODY
                typeface = try { context.fontText(400) } catch (_: Throwable) { android.graphics.Typeface.DEFAULT }
                setTextColor(labelIdle)
                layoutDirection = LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER
            }
            labels.add(tv)
            addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }

        // دسته
        thumb = FrameLayout(c).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(thumbIdle)
                cornerRadius = thumbRadius
            }
        }
        plusIcon = PlusIconView(c)
        thumb.addView(plusIcon, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(thumb, LayoutParams(thumbSize.toInt(), thumbSize.toInt(), Gravity.RIGHT or Gravity.TOP))

        // کپشن بالای اهرم
        caption = TextView(c).apply {
            text = "بکش به چپ"
            textSize = PoolTypography.CAPTION
            typeface = try { context.fontText(400) } catch (_: Throwable) { android.graphics.Typeface.DEFAULT }
            setTextColor(captionColor)
            gravity = Gravity.CENTER
            alpha = 0f
        }
        addView(caption, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP))

        // دسترس‌پذیری: سه customAction
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "افزودن قسط، بدهی یا طلب"
    }

    private fun dpf(v: Float): Float = android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val capH = dpf(22f).toInt()
        val h = (railH + capH).toInt()
        setMeasuredDimension(w, h)
        railW = w.toFloat()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val w = width.toFloat()
        val h = height.toFloat()
        val capH = dpf(22f)

        // ریل
        val railTop = capH
        dotRail.layout(0, railTop.toInt(), w.toInt(), (railTop + railH).toInt())

        // دسته
        val thumbLeft = (w - thumbMargin - thumbSize - xPos - nudgeOffset).toInt()
        val thumbTop = (railTop + thumbMargin).toInt()
        // AddLeverView اندازه‌گیری فرزندان را سفارشی انجام می‌دهد؛
        // بنابراین دسته را صریحاً measure می‌کنیم تا PlusIconView هم اندازه بگیرد.
        val thumbPx = thumbSize.toInt()
        thumb.measure(
            MeasureSpec.makeMeasureSpec(thumbPx, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(thumbPx, MeasureSpec.EXACTLY)
        )
        thumb.layout(thumbLeft, thumbTop, thumbLeft + thumbPx, thumbTop + thumbPx)

        // محاسبه‌ی ابعاد برچسب‌ها و بخش‌ها
        val inner = w - railStroke * 2f
        val cw = (inner - zoneEndGap - zoneStart) / 3f
        for (i in 0..2) {
            val tv = labels.getOrNull(i) ?: continue
            tv.measure(
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            )
            val lw = tv.measuredWidth.toFloat()
            val lh = tv.measuredHeight.toFloat()
            val centerFromRight = railStroke + zoneStart + i * cw + cw / 2f
            val left = (w - centerFromRight - lw / 2f).toInt()
            val top = (railTop + railH * 0.36f - lh / 2f).toInt()
            tv.layout(left, top, left + lw.toInt(), top + lh.toInt())
        }

        // کپشن
        caption.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val capTop = 0
        caption.layout(0, capTop, w.toInt(), capTop + caption.measuredHeight)
    }

    private fun computeZone(x: Float): Int {
        val inner = railW - railStroke * 2f
        val cw = (inner - zoneEndGap - zoneStart) / 3f
        if (cw <= 0f || !cw.isFinite()) return -1
        val center = x + (zoneStart / 2f) // مرکز دسته نسبت به لبه راست ریل
        val raw = center
        if (raw < zoneStart) return -1
        return ((raw - zoneStart) / cw).toInt().coerceIn(0, 2)
    }

    private fun railTickIndex(position: Float): Int {
        val inner = railW - railStroke * 2f
        val cw = (inner - zoneEndGap - zoneStart) / 3f
        val tickStep = cw / 6f
        if (tickStep <= 0f || !tickStep.isFinite()) return Int.MIN_VALUE
        val thumbCenterFromRight = thumbMargin + thumbSize / 2f + position
        return floor((thumbCenterFromRight - zoneStart) / tickStep).toInt()
    }

    private fun moveThumbTo(newX: Float, fromTouch: Boolean) {
        xPos = newX
        requestLayout()
        if (fromTouch) {
            val tickIndex = railTickIndex(xPos)
            if (tickIndex != lastRailTick) {
                val isLongTick = tickIndex >= 0 && tickIndex <= 18 && tickIndex % 6 == 0
                haptic.performHapticFeedback(
                    if (isLongTick) HapticFeedbackConstants.LONG_PRESS
                    else HapticFeedbackConstants.CLOCK_TICK
                )
                lastRailTick = tickIndex
            }
        }
        val newZone = computeZone(xPos)
        if (newZone != lastZone) {
            lastZone = newZone
            // تغییر رنگ دسته و خطوط و برچسب‌ها با 200/150ms
            animateColors(newZone)
            updateCaption(newZone)
        }
    }

    private fun animateColors(newZone: Int) {
        activeZoneForColor = newZone
        val targetThumb = if (newZone >= 0) thumbActive else thumbIdle
        colorAnim?.cancel()
        colorAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            val start = thumbColor
            addUpdateListener {
                val p = it.animatedValue as Float
                thumbColor = blendColor(start, targetThumb, p)
                (thumb.background as? GradientDrawable)?.setColor(thumbColor)
                plusIcon.iconColor = if (newZone >= 0) Color.WHITE else Color.BLACK
            }
            start()
        }
        dotRail.setActiveZone(newZone)
        for (i in 0..2) {
            labels.getOrNull(i)?.setTextColor(
                when {
                    i == newZone -> labelActive
                    newZone >= 0 && i < newZone -> labelPast
                    else -> labelIdle
                }
            )
        }
    }

    private fun blendColor(a: Int, b: Int, f: Float): Int {
        val t = f.coerceIn(0f, 1f)
        val aa = (Color.alpha(a) * (1f - t) + Color.alpha(b) * t).toInt()
        val rr = (Color.red(a) * (1f - t) + Color.red(b) * t).toInt()
        val gg = (Color.green(a) * (1f - t) + Color.green(b) * t).toInt()
        val bb = (Color.blue(a) * (1f - t) + Color.blue(b) * t).toInt()
        return Color.argb(aa, rr, gg, bb)
    }

    private fun updateCaption(newZone: Int) {
        if (!dragging) return
        caption.text = if (newZone >= 0) "رها کن · ${names.getOrNull(newZone) ?: "بخش"} جدید" else "بکش به چپ"
        caption.animate().alpha(1f).setDuration(240).start()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                startPos = xPos
                lastRailTick = railTickIndex(xPos)
                dragging = false
                anim?.cancel()
                nudgeAnim?.cancel()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = downX - event.x // چپ = مثبت
                if (!dragging && kotlin.math.abs(dx) > dragSlop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    caption.animate().alpha(1f).setDuration(240).start()
                    updateCaption(lastZone)
                }
                if (dragging) {
                    val inner = railW - railStroke * 2f
                    val maxX = inner - zoneStart - thumbMargin // W - 50dp - 3dp
                    val newX = (startPos + dx).coerceIn(0f, maxX)
                    moveThumbTo(newX, true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                caption.animate().alpha(0f).setDuration(240).start()
                if (dragging) {
                    dragging = false
                    val z = computeZone(xPos)
                    if (z >= 0 && event.actionMasked != MotionEvent.ACTION_CANCEL) {
                        haptic.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onOpen?.invoke(z)
                    }
                    // برگشت با 500ms NothingEase
                    anim?.cancel()
                    anim = ValueAnimator.ofFloat(xPos, 0f).apply {
                        duration = 600
                        interpolator = ease
                        addUpdateListener {
                            xPos = it.animatedValue as Float
                            requestLayout()
                        }
                        start()
                    }
                } else {
                    // ضربه‌ی کوتاه: فقط اشاره
                    performNudge()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun performNudge() {
        nudgeAnim?.cancel()
        nudgeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800
            interpolator = PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
            addUpdateListener {
                val p = it.animatedValue as Float
                val goLeft = if (p < 0.5f) (p / 0.5f) else (1f - (p - 0.5f) / 0.5f)
                nudgeOffset = -dpf(24f) * goLeft
                requestLayout()
            }
            start()
        }
    }

    fun performInitialNudge() {
        postDelayed({ performNudge() }, 900)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(
            AccessibilityNodeInfo.ACTION_CLICK, "افزودن قسط جدید"))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(
            AccessibilityNodeInfo.ACTION_CLICK, "افزودن بدهی جدید"))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(
            AccessibilityNodeInfo.ACTION_CLICK, "افزودن طلب جدید"))
    }

    // ===== داخلی: ریل نقطه‌ای =====
    private inner class DotRailView(c: Context) : View(c) {
        private val railFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = railBg
            style = Paint.Style.FILL
        }
        private val railBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = railStrokeColor
            style = Paint.Style.STROKE
            strokeWidth = railStroke
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = dotIdle
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineIdle
            strokeWidth = dpf(1f).coerceAtLeast(1f)
        }
        private var activeZone = -1

        fun setActiveZone(z: Int) {
            activeZone = z
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val railRect = RectF(
                railStroke / 2f, railStroke / 2f,
                w - railStroke / 2f, h - railStroke / 2f
            )
            canvas.drawRoundRect(railRect, railRadius, railRadius, railFillPaint)
            canvas.drawRoundRect(railRect, railRadius, railRadius, railBorderPaint)
            val inner = w - railStroke * 2f
            val cw = (inner - zoneEndGap - zoneStart) / 3f
            if (cw <= 0f || !cw.isFinite()) return
            val p = cw / 6f
            val cy = h * 0.70f

            // محور از لبه راست داخلی
            val rightInner = w - railStroke

            // k = -2 .. 18
            for (k in -2..18) {
                val fromRight = zoneStart + k * p
                val cx = rightInner - fromRight
                if (cx < railStroke || cx > w - railStroke) continue
                val isBorder = (k == 0 || k == 6 || k == 12 || k == 18)
                // مرز بخش فعال
                val zoneOfPoint = when {
                    fromRight < zoneStart -> -1
                    else -> minOf(2, ((fromRight - zoneStart) / cw).toInt())
                }
                val inActive = activeZone >= 0 && zoneOfPoint == activeZone && fromRight >= zoneStart
                val lit = fromRight <= 47f + xPos  // xPos به px هست و 47dp → dpf(47f)

                if (isBorder) {
                    linePaint.color = when {
                        inActive -> zoneColor
                        lit -> lineLit
                        else -> lineIdle
                    }
                    linePaint.alpha = 255
                    canvas.drawLine(cx, cy - dpf(6f), cx, cy + dpf(6f), linePaint)
                } else {
                    dotPaint.color = when {
                        inActive -> zoneColor
                        lit -> dotLit
                        else -> dotIdle
                    }
                    dotPaint.alpha = 255
                    val side = dpf(2f)
                    canvas.drawRect(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f, dotPaint)
                }
            }
        }
    }

    // ===== داخلی: علامت + =====
    private inner class PlusIconView(c: Context) : View(c) {
        var iconColor: Int = Color.BLACK
            set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = dpf(2f).coerceAtLeast(2f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            p.color = iconColor
            val cx = w / 2f
            val cy = h / 2f
            val len = dpf(16f) / 2f
            canvas.drawLine(cx - len, cy, cx + len, cy, p)
            canvas.drawLine(cx, cy - len, cx, cy + len, p)
        }
    }
}
