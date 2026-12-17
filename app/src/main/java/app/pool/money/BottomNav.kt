package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

private val NB_BG = NavTokens.bg
private val NB_OFF_SURF = NavTokens.offSurf
private val NB_ON_SURF = NavTokens.onSurf
private val NB_DIVIDER = NavTokens.divider
private val NB_TEXT = NavTokens.text
private val NB_MUTED = NavTokens.muted
private val NB_ICON_OFF = NavTokens.iconOff
private val NB_RED = NavTokens.red
private val NB_RED_SOFT = NavTokens.redSoft

private class AnimatedIconView(
    c: Context,
    private val kind: String,
    private val animating: Boolean
) : View(c) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_RED
        style = Paint.Style.STROKE
        strokeWidth = NavTokens.strokeActive
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_RED
        style = Paint.Style.FILL
    }
    private var t0 = 0L
    private var visible = true

    init {
        if (animating) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        t0 = SystemClock.uptimeMillis()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        visible = visibility == View.VISIBLE
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        visible = visibility == View.VISIBLE
    }

    private fun phaseSec(periodSec: Float): Float {
        val elapsed = (SystemClock.uptimeMillis() - t0) / 1000f
        return ((elapsed / periodSec) % 1f + 1f) % 1f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val scale = minOf(w, h) / 24f
        canvas.save()
        canvas.translate((w - 24f * scale) / 2f, (h - 24f * scale) / 2f)
        canvas.scale(scale, scale)

        when (kind) {
            "home" -> drawHome(canvas)
            "report" -> drawReport(canvas)
            "loan" -> drawLoan(canvas)
            "me" -> drawMe(canvas)
        }
        canvas.restore()

        if (animating && visible) postInvalidateOnAnimation()
    }

    private fun drawPath(canvas: Canvas, d: String, p: Paint) {
        val path = Path()
        when (d) {
            "M3.5 11 12 4l8.5 7" -> {
                path.moveTo(3.5f, 11f); path.lineTo(12f, 4f); path.lineTo(20.5f, 11f)
            }
            "M5.5 10v10h13V10" -> {
                path.moveTo(5.5f, 10f); path.lineTo(5.5f, 20f); path.lineTo(18.5f, 20f); path.lineTo(18.5f, 10f)
            }
            "M10 20v-5h4v5" -> {
                path.moveTo(10f, 20f); path.lineTo(10f, 15f); path.lineTo(14f, 15f); path.lineTo(14f, 20f)
            }
            "M19 2v3M17.5 3.5h3" -> {
                path.moveTo(19f, 2f); path.lineTo(19f, 5f)
                path.moveTo(17.5f, 3.5f); path.lineTo(20.5f, 3.5f)
            }
            "M6 20v-5" -> { path.moveTo(6f, 20f); path.lineTo(6f, 15f) }
            "M12 20v-8" -> { path.moveTo(12f, 20f); path.lineTo(12f, 12f) }
            "M18 20v-6" -> { path.moveTo(18f, 20f); path.lineTo(18f, 14f) }
            "M4 9l5-3 4 2 6-4" -> {
                path.moveTo(4f, 9f); path.lineTo(9f, 6f); path.lineTo(13f, 8f); path.lineTo(19f, 4f)
            }
            "M4 10h16" -> { path.moveTo(4f, 10f); path.lineTo(20f, 10f) }
            "M8 3v4" -> { path.moveTo(8f, 3f); path.lineTo(8f, 7f) }
            "M16 3v4" -> { path.moveTo(16f, 3f); path.lineTo(16f, 7f) }
            "M9.5 15l2 2 3.5-4" -> {
                path.moveTo(9.5f, 15f); path.lineTo(11.5f, 17f); path.lineTo(15f, 13f)
            }
            "M5.5 20c.7-3.7 3.4-5.6 6.5-5.6s5.8 1.9 6.5 5.6" -> {
                path.moveTo(5.5f, 20f)
                path.cubicTo(6.2f, 16.3f, 8.9f, 14.4f, 12f, 14.4f)
                path.cubicTo(15.1f, 14.4f, 17.8f, 16.3f, 18.5f, 20f)
            }
        }
        canvas.drawPath(path, p)
    }

    private fun drawHome(canvas: Canvas) {
        val sp = phaseSec(4.5f)
        val spLift = kotlin.math.sin(sp * 2 * Math.PI).toFloat() * -2.0f

        val roofP = Paint(stroke)
        canvas.save()
        canvas.translate(0f, spLift)
        drawPath(canvas, "M3.5 11 12 4l8.5 7", roofP)
        canvas.restore()

        val bodyP = Paint(stroke)
        val trim = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        bodyP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(50f * trim + 0.001f, 50f), 0f
        )
        drawPath(canvas, "M5.5 10v10h13V10", bodyP)

        val doorP = Paint(stroke)
        val doorScale = 1f - 0.45f * (0.5f + 0.5f * kotlin.math.sin(sp * 2 * Math.PI)).toFloat()
        canvas.save()
        canvas.scale(1f, doorScale, 12f, 20f)
        drawPath(canvas, "M10 20v-5h4v5", doorP)
        canvas.restore()

        val sparkPhase = phaseSec(4f)
        val sparkScale = 0.5f + 0.6f * (0.5f + 0.5f * kotlin.math.sin(sparkPhase * 2 * Math.PI)).toFloat()
        val sparkRot = sparkPhase * 90f
        val sparkAlpha = (0.3f + 0.7f * (0.5f + 0.5f * kotlin.math.sin(sparkPhase * 2 * Math.PI)).toFloat())
        val sparkP = Paint(stroke)
        sparkP.alpha = (sparkAlpha * 255).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.rotate(sparkRot, 19f, 3.5f)
        canvas.scale(sparkScale, sparkScale, 19f, 3.5f)
        drawPath(canvas, "M19 2v3M17.5 3.5h3", sparkP)
        canvas.restore()
    }

    private fun drawReport(canvas: Canvas) {
        val bars = listOf(
            Triple("M6 20v-5", 0f, 6f),
            Triple("M12 20v-8", 0.3f, 12f),
            Triple("M18 20v-6", 0.6f, 18f)
        )
        for ((d, delay, cx) in bars) {
            val ph = ((phaseSec(3.6f) - delay / 3.6f) % 1f + 1f) % 1f
            val sc = 1f - 0.65f * (0.5f + 0.5f * kotlin.math.sin(ph * 2 * Math.PI)).toFloat()
            canvas.save()
            canvas.scale(1f, sc, cx, 20f)
            drawPath(canvas, d, stroke)
            canvas.restore()
        }
        val trimP = Paint(stroke)
        val trimPhase = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        trimP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(60f * trimPhase + 0.001f, 60f), 0f
        )
        drawPath(canvas, "M4 9l5-3 4 2 6-4", trimP)

        val dotPhase = phaseSec(5f)
        val dotScale = when {
            dotPhase < 0.45f -> 0f
            dotPhase < 0.65f -> (dotPhase - 0.45f) / 0.20f * 1.5f
            dotPhase < 0.85f -> 1.5f - (dotPhase - 0.65f) / 0.20f * 0.5f
            else -> 1f
        }
        if (dotScale > 0.01f) {
            canvas.save()
            canvas.scale(dotScale, dotScale, 19f, 4f)
            canvas.drawCircle(19f, 4f, 1.3f, fill)
            canvas.restore()
        }
    }

    private fun drawLoan(canvas: Canvas) {
        val r = RectF(4f, 5f, 20f, 20f)
        canvas.drawRoundRect(r, 3f, 3f, stroke)
        canvas.drawLine(4f, 10f, 20f, 10f, stroke)
        val swing = kotlin.math.sin(phaseSec(4.2f) * 2 * Math.PI).toFloat() * 10f
        canvas.save()
        canvas.rotate(swing, 8f, 3f)
        canvas.drawLine(8f, 3f, 8f, 7f, stroke)
        canvas.restore()
        canvas.save()
        canvas.rotate(swing, 16f, 3f)
        canvas.drawLine(16f, 3f, 16f, 7f, stroke)
        canvas.restore()
        val trimP = Paint(stroke)
        val trimPhase = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        trimP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(30f * trimPhase + 0.001f, 30f), 0f
        )
        drawPath(canvas, "M9.5 15l2 2 3.5-4", trimP)
    }

    private fun drawMe(canvas: Canvas) {
        val bob = kotlin.math.sin(phaseSec(4.5f) * 2 * Math.PI).toFloat() * -1.5f
        canvas.save()
        canvas.translate(0f, bob)
        canvas.drawCircle(12f, 8.5f, 3.3f, stroke)
        canvas.restore()
        drawPath(canvas, "M5.5 20c.7-3.7 3.4-5.6 6.5-5.6s5.8 1.9 6.5 5.6", stroke)
        val dotPhase = phaseSec(3f)
        val dotScale = 0.6f + 0.7f * (0.5f + 0.5f * kotlin.math.sin(dotPhase * 2 * Math.PI)).toFloat()
        val dotAlpha = (0.4f + 0.6f * (0.5f + 0.5f * kotlin.math.sin(dotPhase * 2 * Math.PI)).toFloat())
        canvas.save()
        canvas.scale(dotScale, dotScale, 19f, 4.5f)
        val dotP = Paint(fill)
        dotP.alpha = (dotAlpha * 255).toInt().coerceIn(0, 255)
        canvas.drawCircle(19f, 4.5f, 1.2f, dotP)
        canvas.restore()
    }
}

private class AnimatedWidgetView(
    c: Context,
    private val kind: String,
    private val animating: Boolean
) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t0 = 0L
    private var visible = true

    init {
        if (animating) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        t0 = SystemClock.uptimeMillis()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        visible = visibility == View.VISIBLE
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        visible = visibility == View.VISIBLE
    }

    private fun phase(period: Float) = (((SystemClock.uptimeMillis() - t0) / 1000f) / period % 1f + 1f) % 1f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        when (kind) {
            "home" -> drawLedger(canvas, w, h)
            "report" -> drawEq(canvas, w, h)
            "loan" -> drawSquares(canvas, w, h)
            "me" -> drawCards(canvas, w, h)
        }
        if (animating && visible) postInvalidateOnAnimation()
    }

    private fun drawLedger(canvas: Canvas, w: Float, h: Float) {
        val lineH = dpf(context, 3f)
        val gap = dpf(context, 5f)
        val totalH = lineH * 3 + gap * 2
        val startY = (h - totalH) / 2f
        for (i in 0..2) {
            val delay = i * 0.5f
            val ph = (((phase(4.8f) - delay / 4.8f) % 1f) + 1f) % 1f
            val scaleX = when {
                ph < 0.35f -> ph / 0.35f
                ph < 0.70f -> 1f
                else -> 1f - (ph - 0.70f) / 0.30f
            }.coerceIn(0f, 1f)
            p.color = if (i == 0) NB_RED else Color.parseColor("#555555")
            val y = startY + i * (lineH + gap)
            canvas.save()
            canvas.scale(scaleX, 1f, w, y + lineH / 2f)
            canvas.drawRect(0f, y, w, y + lineH, p)
            canvas.restore()
        }
    }

    private fun drawEq(canvas: Canvas, w: Float, h: Float) {
        val bars = 5
        val barW = dpf(context, 4f)
        val totalW = barW * bars
        val gap = (w - totalW) / (bars - 1).coerceAtLeast(1)
        val r = dpf(context, 2f)
        for (i in 0 until bars) {
            val delay = i * 0.25f
            val ph = (((phase(3.2f) - delay / 3.2f) % 1f) + 1f) % 1f
            val scaleY = 0.35f + 0.65f * (0.5f + 0.5f * kotlin.math.sin(ph * 2 * Math.PI)).toFloat()
            val cx = i * (barW + gap) + barW / 2f
            p.color = NB_RED
            canvas.save()
            canvas.scale(1f, scaleY, cx, h)
            canvas.drawRoundRect(
                RectF(cx - barW / 2f, 0f, cx + barW / 2f, h), r, r, p
            )
            canvas.restore()
        }
    }

    private fun drawSquares(canvas: Canvas, w: Float, h: Float) {
        val side = dpf(context, 5f)
        val count = 5
        val gap = (w - side * count) / (count - 1).coerceAtLeast(1)
        val cy = h / 2f
        for (i in 0 until count) {
            val cx = i * (side + gap) + side / 2f
            val left = cx - side / 2f
            val top = cy - side / 2f
            when {
                i < 3 -> { p.color = NB_RED; p.alpha = 255 }
                i == 3 -> {
                    val ph = phase(2.8f)
                    p.color = NB_RED
                    p.alpha = (0.3f + 0.7f * (0.5f + 0.5f * kotlin.math.sin(ph * 2 * Math.PI)).toFloat())
                        .times(255).toInt().coerceIn(0, 255)
                }
                else -> { p.color = Color.parseColor("#333333"); p.alpha = 255 }
            }
            canvas.drawRect(left, top, left + side, top + side, p)
        }
    }

    private fun drawCards(canvas: Canvas, w: Float, h: Float) {
        val cardW = dpf(context, 20f)
        val cardH = dpf(context, 14f)
        val r = dpf(context, 4f)
        val strokeW = dpf(context, 1.4f)

        fun card(bx: Float, by: Float, color: Int, rot: Float) {
            val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = strokeW
            }
            val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = NB_ON_SURF
                style = Paint.Style.FILL
            }
            canvas.save()
            canvas.rotate(rot, bx + cardW, by + cardH)
            canvas.drawRoundRect(RectF(bx, by, bx + cardW, by + cardH), r, r, bgP)
            canvas.drawRoundRect(RectF(bx, by, bx + cardW, by + cardH), r, r, p1)
            canvas.restore()
        }

        val ph = phase(4.5f)
        val rot1 = -12f * (0.5f + 0.5f * kotlin.math.sin(ph * 2 * Math.PI)).toFloat()
        val ph2 = ((ph - 0.4f / 4.5f) % 1f + 1f) % 1f
        val rot2 = -12f * (0.5f + 0.5f * kotlin.math.sin(ph2 * 2 * Math.PI)).toFloat()

        val endPad = dpf(context, 6f)
        card(w - cardW - endPad - dpf(context, 6f), 0f, Color.parseColor("#7A1118"), rot2)
        card(w - cardW - endPad, dpf(context, 3f), NB_RED, rot1)
    }
}

private class IdleIconView(c: Context, kind: String) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_ICON_OFF
        style = Paint.Style.STROKE
        strokeWidth = NavTokens.strokeInactive
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val kind = kind

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val sc = minOf(w, h) / 24f
        canvas.save()
        canvas.translate((w - 24f * sc) / 2f, (h - 24f * sc) / 2f)
        canvas.scale(sc, sc)
        val path = Path()
        when (kind) {
            "home" -> {
                path.moveTo(3.5f, 11f); path.lineTo(12f, 4f); path.lineTo(20.5f, 11f)
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(5.5f, 10f); path.lineTo(5.5f, 20f); path.lineTo(18.5f, 20f); path.lineTo(18.5f, 10f)
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(10f, 20f); path.lineTo(10f, 15f); path.lineTo(14f, 15f); path.lineTo(14f, 20f)
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(19f, 2f); path.lineTo(19f, 5f); path.moveTo(17.5f, 3.5f); path.lineTo(20.5f, 3.5f)
                canvas.drawPath(path, p)
            }
            "report" -> {
                path.moveTo(6f, 20f); path.lineTo(6f, 15f)
                path.moveTo(12f, 20f); path.lineTo(12f, 12f)
                path.moveTo(18f, 20f); path.lineTo(18f, 14f)
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(4f, 9f); path.lineTo(9f, 6f); path.lineTo(13f, 8f); path.lineTo(19f, 4f)
                canvas.drawPath(path, p)
                val fp = Paint(p); fp.style = Paint.Style.FILL
                canvas.drawCircle(19f, 4f, 1.3f, fp)
            }
            "loan" -> {
                canvas.drawRoundRect(RectF(4f, 5f, 20f, 20f), 3f, 3f, p)
                canvas.drawLine(4f, 10f, 20f, 10f, p)
                canvas.drawLine(8f, 3f, 8f, 7f, p)
                canvas.drawLine(16f, 3f, 16f, 7f, p)
                path.moveTo(9.5f, 15f); path.lineTo(11.5f, 17f); path.lineTo(15f, 13f)
                canvas.drawPath(path, p)
            }
            "me" -> {
                canvas.drawCircle(12f, 8.5f, 3.3f, p)
                path.moveTo(5.5f, 20f)
                path.cubicTo(6.2f, 16.3f, 8.9f, 14.4f, 12f, 14.4f)
                path.cubicTo(15.1f, 14.4f, 17.8f, 16.3f, 18.5f, 20f)
                canvas.drawPath(path, p)
                val fp = Paint(p); fp.style = Paint.Style.FILL
                canvas.drawCircle(19f, 4.5f, 1.2f, fp)
            }
        }
        canvas.restore()
    }
}

private class DotPatternBgView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 20
    }
    private val sp = dpf(c, 9f)
    private val r = dpf(c, 0.5f).coerceAtLeast(0.5f)
    private var phase = 0f
    private var animating = false
    private var visible = true

    init {
        animating = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        if (animating) postInvalidateOnAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        visible = visibility == View.VISIBLE
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        visible = visibility == View.VISIBLE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val shift = (phase * sp) % sp
        var y = sp / 2f
        while (y < h) {
            var x = sp / 2f + shift - sp
            while (x < w + sp) {
                val fx = (x / w).coerceIn(0f, 1f)
                val a = ((1f - fx) / 0.65f).coerceIn(0f, 1f)
                val ra = 20 * a
                if (ra > 1f) {
                    p.alpha = ra.toInt().coerceIn(0, 255)
                    canvas.drawCircle(x, y, r, p)
                }
                x += sp
            }
            y += sp
        }
        if (animating && visible) {
            phase += 0.02f
            if (phase > 1f) phase -= 1f
            postInvalidateOnAnimation()
        }
    }
}

private class MessageTickerView(c: Context) : FrameLayout(c) {
    private val handler = Handler(Looper.getMainLooper())
    private var messages: List<String> = emptyList()
    private var index = 0
    private var running = false
    private var current: TextView? = null
    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f

    fun bind(msgs: List<String>) {
        messages = msgs
        index = 0
        removeAllViews()
        current = null
        if (msgs.isEmpty()) return
        showFirst()
        if (msgs.size > 1 && animEnabled) startRotation()
    }

    private fun showFirst() {
        val tv = makeTv(messages[0])
        tv.alpha = 0f
        tv.translationY = dpf(context, 6f)
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        tv.animate().alpha(1f).translationY(0f)
            .setStartDelay(NavTokens.msgStartDelay)
            .setDuration(NavTokens.msgFadeMs)
            .start()
        current = tv
    }

    private fun makeTv(text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(NB_MUTED)
            textSize = 11f
            typeface = context.fontText(400)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    private fun startRotation() {
        running = true
        handler.postDelayed({ rotate() }, NavTokens.msgHoldMs)
    }

    private fun rotate() {
        if (!running || messages.size <= 1) return
        index = (index + 1) % messages.size
        val old = current
        val n = makeTv(messages[index])
        n.alpha = 0f
        n.translationY = dpf(context, 6f)
        addView(n, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        n.animate().alpha(1f).translationY(0f).setDuration(NavTokens.msgFadeMs).start()
        old?.animate()?.alpha(0f)?.translationY(-dpf(context, 6f))?.setDuration(NavTokens.msgFadeMs)
            ?.withEndAction {
                if (old.parent === this) removeView(old)
            }?.start()
        current = n
        handler.postDelayed({ rotate() }, NavTokens.msgHoldMs)
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stop()
    }
}

class NavTabView(c: Context) : FrameLayout(c) {
    private var tab: NavTab? = null
    private var isActive = false
    private var idleIcon: View? = null
    private var activeContent: View? = null
    private var iconBox: FrameLayout? = null
    private var iconAnimated: AnimatedIconView? = null
    private var widget: View? = null
    private var ticker: MessageTickerView? = null
    private var progressLine: View? = null
    private var animRing = ValueAnimator.ofFloat(0f, 1f)
    private var animProgress = ValueAnimator.ofFloat(0f, 1f)
    private var ringView: View? = null
    private var glowLayer: View? = null
    private var glowWrap: FrameLayout? = null
    private var activeRow: View? = null

    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f

    init {
        clipChildren = false
        clipToPadding = false
    }

    private fun applySurface() {
        background = roundBg(if (isActive) NB_ON_SURF else NB_OFF_SURF, 0, NavTokens.activeRadius)
    }

    fun bind(tab: NavTab, active: Boolean) {
        removeAllViews()
        this.tab = tab
        this.isActive = active
        applySurface()
        buildIdleIcon()
        buildActiveContent()
        updateVisibility(animate = false)
        if (active) startActiveAnimations()
    }

    fun setActive(active: Boolean, animate: Boolean = true) {
        if (isActive == active) return
        isActive = active
        if (!active) {
            // محتوای تب قبلی اول محو شود
            activeContent?.animate()?.cancel()
            if (animEnabled && animate) {
                activeContent?.animate()?.alpha(0f)?.setDuration(NavTokens.contentOutDur.toLong())?.start()
            } else {
                activeContent?.alpha = 0f
            }
            stopActiveAnimations()
        }
        applySurface()
        updateVisibility(animate)
        if (active) startActiveAnimations()
    }

    private fun buildIdleIcon() {
        val t = tab ?: return
        val iv = IdleIconView(context, t.iconKind)
        addView(iv, LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER))
        idleIcon = iv
    }

    private fun buildActiveContent() {
        val t = tab ?: return
        val dotBg = DotPatternBgView(context)
        addView(dotBg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(context, NavTokens.innerPadH), 0, dp(context, NavTokens.innerPadH), 0)
        row.clipChildren = true
        row.clipToPadding = true

        val boxWrap = FrameLayout(context)
        val box = FrameLayout(context)
        box.background = roundBg(NB_RED_SOFT, 0, 12)
        boxWrap.addView(box, LayoutParams(dp(context, NavTokens.iconBoxW), dp(context, NavTokens.iconBoxH), Gravity.CENTER))
        val anim = AnimatedIconView(context, t.iconKind, true)
        box.addView(anim, LayoutParams(dp(context, NavTokens.iconSize), dp(context, NavTokens.iconSize), Gravity.CENTER))
        iconAnimated = anim
        iconBox = box

        val glow = View(context)
        glow.background = roundBg(NB_RED_SOFT, 0, 12)
        val gw = FrameLayout(context).apply {
            addView(glow, LayoutParams(dp(context, NavTokens.iconBoxW), dp(context, NavTokens.iconBoxH), Gravity.CENTER))
            addView(boxWrap, LayoutParams(dp(context, NavTokens.iconBoxW), dp(context, NavTokens.iconBoxH), Gravity.CENTER))
        }
        glowWrap = gw
        glowLayer = glow

        val ring = View(context)
        ring.background = roundBg(Color.TRANSPARENT, NB_RED, 12)
        gw.addView(ring, LayoutParams(dp(context, NavTokens.iconBoxW), dp(context, NavTokens.iconBoxH), Gravity.CENTER))
        ringView = ring

        val txtCol = LinearLayout(context)
        txtCol.orientation = LinearLayout.VERTICAL
        txtCol.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        txtCol.gravity = Gravity.RIGHT
        txtCol.clipChildren = true
        txtCol.clipToPadding = true

        val row1 = LinearLayout(context)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.gravity = Gravity.CENTER_VERTICAL
        row1.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        val nameTv = TextView(context).apply {
            text = t.title
            setTextColor(NB_TEXT)
            textSize = 15f
            typeface = context.fontText(500)
            maxLines = 1
        }
        row1.addView(nameTv)

        val chipTv = TextView(context).apply {
            text = t.chip
            textSize = 10f
            setTextColor(if (t.chipAttention) Color.BLACK else NB_RED)
            background = if (t.chipAttention) roundBg(NB_RED, 0, 6)
                else roundBg(Color.TRANSPARENT, Color.argb(115, 229, 32, 42), 6)
            setPadding(dp(context, 5), 0, dp(context, 5), 0)
            typeface = context.fontText(500)
            gravity = Gravity.CENTER
            minHeight = dp(context, 16)
            maxLines = 1
            maxWidth = dp(context, 64)
        }
        row1.addView(chipTv, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(context, 6) })
        txtCol.addView(row1)

        val tickerV = MessageTickerView(context)
        tickerV.bind(t.messages)
        tickerV.clipChildren = true
        tickerV.clipToPadding = true
        txtCol.addView(tickerV, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 28)
        ).apply { topMargin = dp(context, 3) })
        ticker = tickerV

        val widgetV = AnimatedWidgetView(context, t.widgetKind, true)
        widgetV.clipChildren = true
        widgetV.clipToPadding = true
        widget = widgetV

        val fixedActiveW = dp(context, 260)
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, NavTokens.rowHeight)
        )

        row.addView(gw, LinearLayout.LayoutParams(
            dp(context, NavTokens.iconBoxW),
            dp(context, NavTokens.iconBoxH)
        ))
        row.addView(txtCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(context, 8)
            rightMargin = dp(context, 8)
        })
        row.addView(widgetV, LinearLayout.LayoutParams(
            dp(context, NavTokens.widgetW),
            dp(context, NavTokens.widgetH)
        ))

        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(context, NavTokens.rowHeight), Gravity.CENTER_VERTICAL))
        activeContent = row
        activeRow = row

        val prog = View(context)
        prog.setBackgroundColor(NB_RED)
        prog.alpha = 0.8f
        prog.scaleX = 0f
        prog.layoutDirection = View.LAYOUT_DIRECTION_LTR
        addView(prog, LayoutParams(LayoutParams.MATCH_PARENT, dp(context, 2), Gravity.BOTTOM))
        prog.post { prog.pivotX = prog.width.toFloat() }
        progressLine = prog
    }

    private fun updateVisibility(animate: Boolean) {
        val idle = idleIcon ?: return
        val content = activeContent
        val anim = animEnabled && animate

        if (isActive) {
            idle.animate().cancel()
            if (anim) idle.animate().alpha(0f).setDuration(NavTokens.idleFade.toLong()).start() else idle.alpha = 0f
            content?.let {
                it.animate().cancel()
                it.alpha = 0f
                it.animate().alpha(1f)
                    .setStartDelay(NavTokens.contentInDelay.toLong())
                    .setDuration(NavTokens.contentInDur.toLong())
                    .start()
            }
        } else {
            idle.animate().cancel()
            if (anim) idle.animate().alpha(1f).setDuration(NavTokens.idleFade.toLong()).start() else idle.alpha = 1f
            content?.let {
                if (!anim) it.alpha = 0f
            }
        }
    }

    private fun startActiveAnimations() {
        if (!animEnabled) return
        ringView?.let { rv ->
            animRing.cancel()
            animRing = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = NavTokens.ringCycle.toLong()
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    val p = it.animatedValue as Float
                    val expand = p / 0.7f
                    if (p < 0.7f) {
                        rv.scaleX = 1f + expand * 0.4f
                        rv.scaleY = 1f + expand * 0.7f
                        rv.alpha = (0.55f * (1f - expand)).coerceIn(0f, 0.55f)
                    } else {
                        rv.alpha = 0f
                    }
                }
                start()
            }
        }
        progressLine?.let { pl ->
            val showProgress = (tab?.messages?.size ?: 0) > 1
            if (showProgress) {
                animProgress.cancel()
                animProgress = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = NavTokens.progressDur.toLong()
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = android.view.animation.LinearInterpolator()
                    startDelay = NavTokens.progressStartDelay.toLong()
                    addUpdateListener {
                        pl.scaleX = it.animatedValue as Float
                    }
                    start()
                }
                pl.visibility = View.VISIBLE
            } else {
                pl.visibility = View.GONE
            }
        }
    }

    private fun stopActiveAnimations() {
        animRing.cancel()
        animProgress.cancel()
        ticker?.stop()
        progressLine?.visibility = View.GONE
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopActiveAnimations()
    }
}

class BottomNavBar(c: Context) : LinearLayout(c) {
    var activeIndex: Int = 0
    var onTabSelected: ((Int) -> Unit)? = null
    private val tabs = arrayOfNulls<NavTabView>(4)
    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f
    private var layoutDone = false

    init {
        orientation = HORIZONTAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        setBackgroundColor(NB_BG)
        setPadding(
            dp(c, NavTokens.navPaddingH),
            dp(c, NavTokens.navPaddingTop),
            dp(c, NavTokens.navPaddingH),
            dp(c, NavTokens.navPaddingBottom)
        )
    }

    fun populate(tabData: Array<NavTab>, activeIdx: Int) {
        removeAllViews()
        activeIndex = activeIdx
        layoutDone = false

        val gap = dp(context, NavTokens.tabGap)
        for (i in 0..3) {
            val tv = NavTabView(context)
            tv.bind(tabData[i], active = i == activeIdx)
            tv.setOnClickListener {
                if (i != activeIndex) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    selectTab(i)
                    onTabSelected?.invoke(i)
                }
            }
            val lp = LayoutParams(
                dp(context, NavTokens.inactiveWidth),
                dp(context, NavTokens.rowHeight)
            ).apply {
                marginStart = if (i == 0) 0 else gap
            }
            addView(tv, lp)
            tabs[i] = tv
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (!layoutDone && width > 0) {
            layoutDone = true
            applyWidths(activeIndex, animate = false)
        }
    }

    private fun computeActiveWidth(): Int {
        val inactW = dp(context, NavTokens.inactiveWidth)
        val gap = dp(context, NavTokens.tabGap)
        val usable = width - paddingLeft - paddingRight - gap * 3
        return (usable - inactW * 3).coerceAtLeast(inactW)
    }

    private fun applyWidths(idx: Int, animate: Boolean) {
        val inactW = dp(context, NavTokens.inactiveWidth)
        val activeW = computeActiveWidth()
        if (!animate || !animEnabled) {
            for (i in 0..3) {
                val v = tabs[i] ?: continue
                val lp = v.layoutParams as LayoutParams
                lp.width = if (i == idx) activeW else inactW
                v.layoutParams = lp
            }
            return
        }
        val from = IntArray(4) { i -> (tabs[i]?.layoutParams as LayoutParams).width }
        val to = IntArray(4) { i -> if (i == idx) activeW else inactW }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = NavTokens.expandDuration.toLong()
            interpolator = PathInterpolator(0.3f, 0.8f, 0.2f, 1f)
            addUpdateListener { anim ->
                val p = anim.animatedValue as Float
                for (i in 0..3) {
                    val v = tabs[i] ?: continue
                    val lp = v.layoutParams as LayoutParams
                    lp.width = (from[i] + (to[i] - from[i]) * p).toInt()
                    v.layoutParams = lp
                }
            }
            start()
        }
    }

    fun selectTab(newIdx: Int) {
        if (newIdx == activeIndex) return
        val old = activeIndex
        activeIndex = newIdx
        tabs[old]?.setActive(false)
        tabs[newIdx]?.setActive(true)
        applyWidths(newIdx, animate = true)
    }
}
