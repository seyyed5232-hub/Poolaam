package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.roundToInt

class RulerRailView(c: Context) : View(c) {

    var periodIndex: Int = 1
        set(v) {
            field = v
            offset = 0
            translateX = 0f
            anim?.cancel()
            lastTickIndex = Int.MIN_VALUE
            invalidate()
        }
    var offset: Int = 0
        private set

    var onOffsetChanged: ((Int) -> Unit)? = null

    private val stepsDp = floatArrayOf(22f, 30f, 38f, 50f)
    private val maxOffsets = intArrayOf(60, 12, 8, 2)

    private val ease = PathInterpolator(0.3f, 0.8f, 0.3f, 1f)
    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop

    private val tickMajorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7A7A7A")
        strokeWidth = dpf(1f).coerceAtLeast(1f)
    }
    private val tickMinorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3D3D3D")
        strokeWidth = dpf(1f).coerceAtLeast(1f)
    }
    private val centerTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E5202E")
        strokeWidth = dpf(2f).coerceAtLeast(2f)
    }
    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val scrimLayer = Paint()

    private var translateX = 0f
    private var anim: ValueAnimator? = null
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var dragging = false
    private var downPos = 0f

    // Tracks every small/major tick crossed while dragging.
    private var lastTickIndex = Int.MIN_VALUE

    fun setOffsetFromOutside(newOffset: Int, animate: Boolean = false) {
        val maxOff = maxOffsets[periodIndex.coerceIn(0, 3)]
        val clamped = newOffset.coerceIn(0, maxOff)
        offset = clamped
        lastTickIndex = (clamped * 4f).roundToInt()
        val target = clamped * stepPx()
        snapTo(target, animate)
    }

    private fun dpf(v: Float): Float =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
        )

    private fun stepPx(): Float = dpf(stepsDp[periodIndex.coerceIn(0, 3)])

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = dpf(46f).toInt()
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        translateX = offset * stepPx()
        val fadeW = w * 0.14f
        fadePaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, fadeW / w, 1f - fadeW / w, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun snapTo(target: Float, animate: Boolean) {
        anim?.cancel()
        if (!animate || android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            ) == 0f
        ) {
            translateX = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(translateX, target).apply {
            duration = 300
            interpolator = ease
            addUpdateListener {
                translateX = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val cx = w / 2f
        val baseY = h - dpf(8f)
        val stepPx = stepPx()
        val minor = stepPx / 4f

        val first = ((translateX - cx) / minor).toInt() - 2
        val last = ((translateX + cx) / minor).toInt() + 2

        val layerId = canvas.saveLayer(0f, 0f, w, h, scrimLayer)

        for (k in first..last) {
            val x = cx + k * minor - translateX
            val major = k % 4 == 0
            val tickH = if (major) dpf(15f) else dpf(8f)
            val paint = if (major) tickMajorPaint else tickMinorPaint
            paint.alpha = if (x < cx) 102 else 255
            canvas.drawLine(x, baseY, x, baseY - tickH, paint)
        }

        canvas.drawLine(cx, baseY, cx, baseY - dpf(28f), centerTickPaint)

        canvas.drawRect(0f, 0f, w, h, fadePaint)
        canvas.restoreToCount(layerId)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anim?.cancel()
                downX = event.x
                downPos = translateX
                dragging = false
                lastTickIndex = (translateX / (stepPx() / 4f)).roundToInt()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(event)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.x - downX
                if (!dragging && abs(dx) > touchSlop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val stepPx = stepPx()
                    val maxOff = maxOffsets[periodIndex.coerceIn(0, 3)]
                    val newPos = (downPos - dx).coerceIn(0f, maxOff * stepPx)
                    translateX = newPos
                    invalidate()
                    val minorStep = stepPx / 4f
                    val tickIndex = (newPos / minorStep).roundToInt()
                    if (tickIndex != lastTickIndex) {
                        val isLongTick = tickIndex % 4 == 0
                        performHapticFeedback(
                            if (isLongTick) HapticFeedbackConstants.LONG_PRESS
                            else HapticFeedbackConstants.CLOCK_TICK
                        )
                        lastTickIndex = tickIndex
                    }
                    val newOff = (newPos / stepPx).roundToInt()
                    if (newOff != offset) {
                        offset = newOff
                        onOffsetChanged?.invoke(newOff)
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                velocityTracker?.recycle()
                velocityTracker = null
                if (dragging) {
                    dragging = false
                    snapTo(offset * stepPx(), true)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        anim?.cancel()
        anim = null
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
