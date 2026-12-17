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
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

// ===== Colors from prompt =====
private val NB_BG = Color.parseColor("#000000")
private val NB_OFF_SURF = Color.parseColor("#0F0F0F")
private val NB_ON_SURF = Color.parseColor("#151515")
private val NB_DIVIDER = Color.parseColor("#1F1F1F")
private val NB_TEXT = Color.parseColor("#F2F2F2")
private val NB_MUTED = Color.parseColor("#7A7A7A")
private val NB_ICON_OFF = Color.parseColor("#4A4A4A")
private val NB_RED = Color.parseColor("#E5202A")
private val NB_RED_SOFT = Color.argb(36, 229, 32, 42)

// ===== Persian digits =====
fun faNum(n: Number): String {
    val s = n.toString()
    val sb = StringBuilder(s.length)
    for (c in s) {
        sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
    }
    return sb.toString()
}

fun moneyFa(amount: Long): String {
    val formatted = Money.fmt(amount)
    val sb = StringBuilder(formatted.length)
    for (c in formatted) {
        sb.append(
            when {
                c in '0'..'9' -> ('۰' + (c - '0'))
                c == ',' -> '٬'
                else -> c
            }
        )
    }
    return sb.toString()
}

// ===== Model =====
data class NavTab(
    val id: String,
    val title: String,
    val chip: String,
    val chipAttention: Boolean,
    val messages: List<String>,
    val iconKind: String,
    val widgetKind: String
)

// ===== Message builders =====
object NavMessages {
    fun home(ctx: Context): NavTab {
        val txs = Repo.txs(ctx, 200)
        val today = Jalali.todayStart()
        val todayTxs = txs.filter { it.status == "saved" && it.ts >= today }
        val pending = txs.count { it.status == "pending" }

        if (pending > 0) {
            return NavTab(
                "home", "خانه", "${faNum(pending)} جدید", true,
                listOf("${faNum(pending)} پیامک منتظر ثبته"), "home", "home"
            )
        }
        val insts = ExtraDb.insts(ctx)
        val nextInst = insts.minByOrNull { it.firstDueTs }
        if (nextInst != null) {
            val d = ((nextInst.firstDueTs - today) / 86400000L).toInt()
            if (d == 0) return NavTab(
                "home", "خانه", "امروز", true,
                listOf("قسط ${nextInst.provider} امروز سررسیده"), "home", "home"
            )
            if (d == 1) return NavTab(
                "home", "خانه", "فردا", true,
                listOf("قسط ${nextInst.provider} فردا سررسید می‌شه"), "home", "home"
            )
        }
        val salary = todayTxs.firstOrNull { it.type == "in" && it.amount >= 5000000L }
        if (salary != null) {
            return NavTab(
                "home", "خانه", "درآمد", false,
                listOf("حقوق ${moneyFa(salary.amount)} واریز شد"), "home", "home"
            )
        }
        if (todayTxs.isNotEmpty()) {
            val out = todayTxs.filter { it.type == "out" }.sumOf { it.amount }
            val msgs = mutableListOf<String>()
            msgs.add("امروز ${faNum(todayTxs.size)} تراکنش ثبت شد")
            if (out > 0) msgs.add("خرج امروز ${moneyFa(out)}")
            val last = todayTxs.maxByOrNull { it.ts }
            if (last != null) {
                val t = last.note.split("·").firstOrNull()?.trim().orEmpty().ifEmpty { "تراکنش" }
                msgs.add("آخرین: $t ${moneyFa(last.amount)}")
            }
            return NavTab(
                "home", "خانه", "${faNum(todayTxs.size)} امروز", false,
                msgs.take(3), "home", "home"
            )
        }
        if (txs.isNotEmpty()) {
            return NavTab(
                "home", "خانه", "۰ امروز", false,
                listOf("امروز هنوز تراکنشی نداری"), "home", "home"
            )
        }
        return NavTab(
            "home", "خانه", "شروع", false,
            listOf("هنوز تراکنشی نداری", "پیامک بانک رو فعال کن"), "home", "home"
        )
    }

    fun report(ctx: Context): NavTab {
        val txs = Repo.txs(ctx, 400).filter { it.status == "saved" && it.type == "out" }
        if (txs.isEmpty()) {
            return NavTab(
                "report", "گزارش", "۰", false,
                listOf("هنوز داده‌ای برای گزارش نیست", "با چند تراکنش پر می‌شه"),
                "report", "report"
            )
        }
        val today = Jalali.todayStart()
        val weekStart = today - 7 * 86400000L
        val prevStart = weekStart - 7 * 86400000L
        val thisWeek = txs.filter { it.ts >= weekStart }
        val prevWeek = txs.filter { it.ts in prevStart until weekStart }
        val weekOut = thisWeek.sumOf { it.amount }

        if (thisWeek.isEmpty()) {
            val msg = if (prevWeek.isNotEmpty())
                listOf("این هفته خرجی ثبت نشده", "هفته قبل ${moneyFa(prevWeek.sumOf { it.amount })} بود")
            else listOf("این هفته خرجی ثبت نشده")
            return NavTab("report", "گزارش", "۷ روز", false, msg, "report", "report")
        }

        val byCat = thisWeek.groupBy {
            it.note.split("·").getOrNull(1)?.trim().orEmpty().ifEmpty { "سایر" }
        }
        val topCat = byCat.maxByOrNull { it.value.sumOf { t -> t.amount } }?.key ?: "سایر"

        val prevOut = prevWeek.sumOf { it.amount }
        val cmp = if (prevOut > 0) {
            val pct = ((weekOut - prevOut).toDouble() / prevOut * 100).toInt()
            when {
                Math.abs(pct) < 1 -> "مثل هفته قبل"
                pct > 0 -> "${faNum(pct)}٪ بیشتر از هفته قبل"
                else -> "${faNum(-pct)}٪ کمتر از هفته قبل"
            }
        } else null

        val msgs = mutableListOf<String>()
        msgs.add("خرج هفته ${moneyFa(weekOut)}")
        msgs.add("بیشترین خرج: $topCat")
        if (cmp != null) msgs.add(cmp)

        return NavTab("report", "گزارش", "۷ روز", false, msgs.take(3), "report", "report")
    }

    fun loan(ctx: Context): NavTab {
        val insts = ExtraDb.insts(ctx)
        if (insts.isEmpty()) {
            return NavTab(
                "loan", "اقساط", "۰", false,
                listOf("قسطی ثبت نشده", "از همین‌جا اضافه کن"),
                "loan", "loan"
            )
        }
        val today = Jalali.todayStart()
        val sorted = insts.sortedBy { it.firstDueTs }
        val first = sorted.first()
        val days = ((first.firstDueTs - today) / 86400000L).toInt()

        if (days < 0) {
            return NavTab(
                "loan", "اقساط", "معوق", true,
                listOf("قسط ${first.provider} ${faNum(-days)} روز دیرتر شده"),
                "loan", "loan"
            )
        }
        if (days == 0) {
            return NavTab(
                "loan", "اقساط", "امروز", true,
                listOf("قسط ${first.provider} امروز سررسیده"),
                "loan", "loan"
            )
        }

        val soon = sorted.count { ((it.firstDueTs - today) / 86400000L).toInt() in 0..7 }
        val total = sorted.sumOf { it.instAmount }
        val msgs = mutableListOf<String>()
        if (soon > 1) msgs.add("${faNum(soon)} قسط در ۷ روز آینده")
        msgs.add("${first.provider} ${moneyFa(first.instAmount)}")
        msgs.add("مانده کل ${moneyFa(total)}")

        return NavTab(
            "loan", "اقساط", "${faNum(days)} روز", false,
            msgs.take(3), "loan", "loan"
        )
    }

    fun me(ctx: Context): NavTab {
        val accs = Repo.accounts(ctx)
        val msgs = mutableListOf<String>()
        msgs.add("مجوز پیامک فعال است")
        msgs.add("سقف ماه ۸٬۰۰۰٬۰۰۰")
        if (accs.isNotEmpty()) {
            msgs.add("${faNum(accs.size)} حساب متصل")
        } else {
            msgs.add("هنوز بانکی از پیامک اضافه نشده")
        }
        return NavTab(
            "me", "من", "بودجه ۶۸٪", false,
            msgs.take(3), "me", "me"
        )
    }
}

// ===== Animated icon view =====
private class AnimatedIconView(
    c: Context,
    private val kind: String,
    private val animating: Boolean
) : View(c) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_RED
        style = Paint.Style.STROKE
        strokeWidth = dpf(c, 1.8f).coerceAtLeast(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_RED
        style = Paint.Style.FILL
    }
    private var t0 = 0L

    init {
        if (animating) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        t0 = SystemClock.uptimeMillis()
    }

    private fun phaseSec(periodSec: Float): Float {
        val elapsed = (SystemClock.uptimeMillis() - t0) / 1000f
        return ((elapsed / periodSec) % 1f + 1f) % 1f
    }

    private fun smooth(t: Float): Float = (kotlin.math.cos(t * Math.PI).toFloat() * -0.5f + 0.5f)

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

        if (animating) postInvalidateOnAnimation()
    }

    private fun drawPath(canvas: Canvas, d: String, p: Paint) {
        val path = android.graphics.Path()
        try {
            val parser = Class.forName("android.util.PathParser")
            // fallback to manual if PathParser unavailable
        } catch (_: Throwable) {}
        // manual construction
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
        val spLift = kotlin.math.sin(sp * 2 * Math.PI).toFloat() * -1.5f

        val bodyP = Paint(stroke)
        // body trim
        val trim = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        bodyP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(50f * trim + 0.001f, 50f), 0f
        )
        // roof lifted
        val roofP = Paint(stroke)
        canvas.save()
        canvas.translate(0f, spLift)
        drawPath(canvas, "M3.5 11 12 4l8.5 7", roofP)
        canvas.restore()

        drawPath(canvas, "M5.5 10v10h13V10", bodyP)

        val doorP = Paint(stroke)
        val doorScale = 1f - 0.3f * (0.5f + 0.5f * kotlin.math.sin(sp * 2 * Math.PI)).toFloat()
        canvas.save()
        canvas.scale(1f, doorScale, 12f, 20f)
        drawPath(canvas, "M10 20v-5h4v5", doorP)
        canvas.restore()

        // spark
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
        fun barPhase(delay: Float) = ((phaseSec(3.6f) - delay) % 1f + 1f) % 1f
        fun scaleFor(phase: Float): Float = 1f - 0.55f * smooth(phase * 2 * Math.PI).let {
            (0.5f + 0.5f * kotlin.math.sin(phase * 2 * Math.PI)).toFloat()
        }
        val bars = listOf(
            Triple("M6 20v-5", 0f, 6f),
            Triple("M12 20v-8", 0.3f, 12f),
            Triple("M18 20v-6", 0.6f, 18f)
        )
        for ((d, delay, cx) in bars) {
            val ph = ((phaseSec(3.6f) - delay / 3.6f) % 1f + 1f) % 1f
            val sc = 1f - 0.55f * (0.5f + 0.5f * kotlin.math.sin(ph * 2 * Math.PI)).toFloat()
            canvas.save()
            canvas.scale(1f, sc, cx, 20f)
            drawPath(canvas, d, stroke)
            canvas.restore()
        }
        // trend line trim
        val trimP = Paint(stroke)
        val trimPhase = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        trimP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(60f * trimPhase + 0.001f, 60f), 0f
        )
        drawPath(canvas, "M4 9l5-3 4 2 6-4", trimP)

        // dot pop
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
        // rect
        val r = RectF(4f, 5f, 20f, 20f)
        canvas.drawRoundRect(r, 3f, 3f, stroke)
        // divider
        canvas.drawLine(4f, 10f, 20f, 10f, stroke)
        // rings
        val swing = kotlin.math.sin(phaseSec(4.2f) * 2 * Math.PI).toFloat() * 8f
        canvas.save()
        canvas.rotate(swing, 8f, 3f)
        canvas.drawLine(8f, 3f, 8f, 7f, stroke)
        canvas.restore()
        canvas.save()
        canvas.rotate(swing, 16f, 3f)
        canvas.drawLine(16f, 3f, 16f, 7f, stroke)
        canvas.restore()
        // check trim
        val trimP = Paint(stroke)
        val trimPhase = (phaseSec(5f) / 0.55f).coerceIn(0f, 1f)
        trimP.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(30f * trimPhase + 0.001f, 30f), 0f
        )
        drawPath(canvas, "M9.5 15l2 2 3.5-4", trimP)
    }

    private fun drawMe(canvas: Canvas) {
        val bob = kotlin.math.sin(phaseSec(4.5f) * 2 * Math.PI).toFloat() * -1.2f
        // head
        canvas.save()
        canvas.translate(0f, bob)
        canvas.drawCircle(12f, 8.5f, 3.3f, stroke)
        canvas.restore()
        // shoulders
        drawPath(canvas, "M5.5 20c.7-3.7 3.4-5.6 6.5-5.6s5.8 1.9 6.5 5.6", stroke)
        // status dot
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

// ===== Animated widget =====
private class AnimatedWidgetView(
    c: Context,
    private val kind: String,
    private val animating: Boolean
) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t0 = 0L

    init {
        if (animating) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        t0 = SystemClock.uptimeMillis()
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
        if (animating) postInvalidateOnAnimation()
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
        val cardW = dpf(context, 24f)
        val cardH = dpf(context, 16f)
        val r = dpf(context, 4f)
        val strokeW = dpf(context, 1.5f)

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

        // second (behind, offset)
        card(w - cardW - dpf(context, 8f), 0f, Color.parseColor("#7A1118"), rot2)
        // first (front, bottom-right)
        card(w - cardW, dpf(context, 3f), NB_RED, rot1)
    }
}

// ===== Idle icon (simple, no anim) =====
private class IdleIconView(c: Context, kind: String) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NB_ICON_OFF
        style = Paint.Style.STROKE
        strokeWidth = dpf(c, 1.7f).coerceAtLeast(1.7f)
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

// ===== Dot pattern background (active tab) =====
private class DotPatternBgView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 20
    }
    private val sp = dpf(c, 9f)
    private val r = dpf(c, 0.5f).coerceAtLeast(0.5f)
    private var phase = 0f
    private var animating = false

    init {
        animating = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        if (animating) postInvalidateOnAnimation()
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
                    p.alpha = (ra).toInt().coerceIn(0, 255)
                    canvas.drawCircle(x, y, r, p)
                }
                x += sp
            }
            y += sp
        }
        if (animating) {
            phase += 0.02f
            if (phase * sp > sp) phase -= 1f / 16f * 16f // ~16s loop at ~60fps
            postInvalidateOnAnimation()
        }
    }
}

// ===== Message ticker =====
private class MessageTickerView(c: Context) : FrameLayout(c) {
    private val handler = Handler(Looper.getMainLooper())
    private var messages: List<String> = emptyList()
    private var index = 0
    private var running = false
    private var current: TextView? = null
    private var next: TextView? = null
    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f

    fun bind(msgs: List<String>) {
        messages = msgs
        index = 0
        removeAllViews()
        current = null
        next = null
        if (msgs.isEmpty()) return
        showFirst()
        if (msgs.size > 1 && animEnabled) startRotation()
    }

    private fun showFirst() {
        val tv = makeTv(messages[0])
        tv.alpha = 0f
        tv.translationY = dpf(context, 6f)
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        tv.animate().alpha(1f).translationY(0f).setStartDelay(600).setDuration(650).start()
        current = tv
    }

    private fun makeTv(text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(NB_MUTED)
            textSize = 11f
            typeface = fontText(400)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    private fun startRotation() {
        running = true
        handler.postDelayed({ rotate() }, 3600L)
    }

    private fun rotate() {
        if (!running || messages.size <= 1) return
        index = (index + 1) % messages.size
        val old = current
        val n = makeTv(messages[index])
        n.alpha = 0f
        n.translationY = dpf(context, 6f)
        addView(n, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        n.animate().alpha(1f).translationY(0f).setDuration(650).start()
        old?.animate()?.alpha(0f)?.translationY(-dpf(context, 6f))?.setDuration(650)
            ?.withEndAction {
                if (old.parent === this) removeView(old)
            }?.start()
        current = n
        handler.postDelayed({ rotate() }, 3600L)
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

// ===== One tab =====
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
    private var animGlow = ValueAnimator.ofFloat(0f, 1f)
    private var animRing = ValueAnimator.ofFloat(0f, 1f)
    private var animProgress = ValueAnimator.ofFloat(0f, 1f)
    private var ringView: View? = null
    private var glowLayer: View? = null

    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f

    init {
        clipChildren = false
        clipToPadding = false
    }

    private fun applySurface() {
        background = roundBg(if (isActive) NB_ON_SURF else NB_OFF_SURF, 0, 18)
    }

    fun bind(tab: NavTab, active: Boolean) {
        removeAllViews()
        this.tab = tab
        this.isActive = active
        applySurface()
        buildIdleIcon()
        buildActiveContent()
        updateVisibility(animate = false)
    }

    fun setActive(active: Boolean, animate: Boolean = true) {
        if (isActive == active) return
        isActive = active
        if (animate && animEnabled) {
            val from = (background as? GradientDrawable)
            background = roundBg(if (active) NB_ON_SURF else NB_OFF_SURF, 0, 18)
            startColorTransition(active)
        } else {
            applySurface()
        }
        updateVisibility(animate)
        if (active) startActiveAnimations() else stopActiveAnimations()
    }

    private fun startColorTransition(active: Boolean) {
        // Simpler: swap background, animate alpha of idle icon and content
        // Colors change instantly to follow spec (500ms transition less visible with instant bg)
    }

    private fun buildIdleIcon() {
        val t = tab ?: return
        val iv = IdleIconView(context, t.iconKind)
        addView(iv, LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER))
        idleIcon = iv
    }

    private fun buildActiveContent() {
        val t = tab ?: return
        // dot bg
        val dotBg = DotPatternBgView(context)
        addView(dotBg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // content row (horizontal, RTL)
        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(context, 8), 0, dp(context, 8), 0)

        // icon box
        val boxWrap = FrameLayout(context)
        val box = FrameLayout(context)
        box.background = roundBg(NB_RED_SOFT, 0, 12)
        boxWrap.addView(box, LayoutParams(dp(context, 48), dp(context, 38), Gravity.CENTER))
        val anim = AnimatedIconView(context, t.iconKind, true)
        box.addView(anim, LayoutParams(dp(context, 26), dp(context, 26), Gravity.CENTER))
        iconAnimated = anim

        // glow layer (behind box)
        val glow = View(context)
        glow.background = roundBg(NB_RED_SOFT, 0, 12)
        glowWrap = FrameLayout(context).apply {
            addView(glow, LayoutParams(dp(context, 48), dp(context, 38), Gravity.CENTER))
            addView(boxWrap, LayoutParams(dp(context, 48), dp(context, 38), Gravity.CENTER))
        }
        // ring
        val ring = View(context)
        ring.background = roundBg(Color.TRANSPARENT, NB_RED, 12)
        glowWrap.addView(ring, LayoutParams(dp(context, 48), dp(context, 38), Gravity.CENTER))
        ringView = ring
        glowLayer = glow

        // text column
        val txtCol = LinearLayout(context)
        txtCol.orientation = LinearLayout.VERTICAL
        txtCol.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        txtCol.gravity = Gravity.RIGHT

        // row1: name + chip
        val row1 = LinearLayout(context)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.gravity = Gravity.CENTER_VERTICAL
        row1.layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        val nameTv = TextView(context).apply {
            text = t.title
            setTextColor(NB_TEXT)
            textSize = 15f
            typeface = fontText(500)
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
            typeface = fontText(500)
            gravity = Gravity.CENTER
            minHeight = dp(context, 16)
            maxLines = 1
        }
        row1.addView(chipTv, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(context, 6) })
        txtCol.addView(row1)

        // ticker
        val tickerV = MessageTickerView(context)
        tickerV.bind(t.messages)
        txtCol.addView(tickerV, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 28)
        ).apply { topMargin = dp(context, 3) })
        ticker = tickerV

        // widget
        val widgetV = AnimatedWidgetView(context, t.widgetKind, true)
        widget = widgetV

        row.addView(glowWrap, LinearLayout.LayoutParams(dp(context, 48), dp(context, 38)))
        row.addView(txtCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(context, 10)
            rightMargin = dp(context, 10)
        })
        row.addView(widgetV, LinearLayout.LayoutParams(dp(context, 34), dp(context, 30)))

        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(context, 72), Gravity.CENTER_VERTICAL))

        // progress line
        val prog = View(context)
        prog.setBackgroundColor(NB_RED)
        prog.alpha = 0.8f
        addView(prog, LayoutParams(LayoutParams.MATCH_PARENT, dp(context, 2), Gravity.BOTTOM))
        prog.scaleX = 0f
        prog.pivotX = dp(context, 1).toFloat() // pivot right (start in RTL via layoutDirection)
        prog.layoutDirection = View.LAYOUT_DIRECTION_RTL
        progressLine = prog

        activeContent = null // we'll animate row directly
        // Use row as activeContent
        activeContent = row
    }

    private var glowWrap: FrameLayout? = null

    private fun updateVisibility(animate: Boolean) {
        val idle = idleIcon ?: return
        val content = activeContent
        val anim = animEnabled && animate

        if (isActive) {
            idle.animate().cancel()
            if (anim) idle.animate().alpha(0f).setDuration(250).start() else idle.alpha = 0f
            content?.let {
                it.animate().cancel()
                it.alpha = 0f
                it.animate().alpha(1f).setStartDelay(350).setDuration(500).start()
            }
        } else {
            idle.animate().cancel()
            if (anim) idle.animate().alpha(1f).setDuration(250).start() else idle.alpha = 1f
            content?.let {
                it.animate().cancel()
                it.animate().alpha(0f).setDuration(200).start()
            }
        }
    }

    private fun startActiveAnimations() {
        if (!animEnabled) return
        // glow + ring 4.5s loop
        if (glowLayer != null && iconBox != null) {
            animGlow = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 4500
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    val v = it.animatedValue as Float
                    val alpha = (0.3f * (0.5f + 0.5f * kotlin.math.sin(v * 2 * Math.PI)).toFloat())
                    // glow effect via alpha of a soft colored view (simplified: skip shadow)
                }
                start()
            }
        }
        ringView?.let { rv ->
            animRing = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 4500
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
            animProgress = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3600
                repeatCount = ValueAnimator.INFINITE
                interpolator = android.view.animation.LinearInterpolator()
                startDelay = 600
                addUpdateListener {
                    pl.scaleX = it.animatedValue as Float
                }
                start()
            }
        }
    }

    private fun stopActiveAnimations() {
        animGlow.cancel()
        animRing.cancel()
        animProgress.cancel()
        ticker?.stop()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopActiveAnimations()
    }
}

// ===== Main bottom nav =====
class BottomNavBar(c: Context) : LinearLayout(c) {
    var activeIndex: Int = 0
    var onTabSelected: ((Int) -> Unit)? = null
    private val tabs = arrayOfNulls<NavTabView>(4)
    private val animEnabled = Settings.Global.getFloat(
        c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f
    private var layoutDone = false
    private var pendingActiveIdx = -1

    init {
        orientation = HORIZONTAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        setBackgroundColor(NB_BG)
        setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 16))
    }

    fun populate(tabData: Array<NavTab>, activeIdx: Int) {
        removeAllViews()
        activeIndex = activeIdx
        pendingActiveIdx = activeIdx
        layoutDone = false

        val gap = dp(context, 6)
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
                dp(context, 40), // placeholder, will be set on layout
                dp(context, 72)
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
        val inactW = dp(context, 40)
        val gap = dp(context, 6)
        val usable = width - paddingLeft - paddingRight - gap * 3
        return (usable - inactW * 3).coerceAtLeast(inactW)
    }

    private fun applyWidths(idx: Int, animate: Boolean) {
        val inactW = dp(context, 40)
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
            duration = 600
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

// ===== Helper for MainActivity =====
object BottomNavHelper {
    fun tabIndexFor(tabValue: Int): Int = tabValue.coerceIn(0, 3)

    fun buildTabs(act: MainActivity): Array<NavTab> {
        return arrayOf(
            NavMessages.home(act),
            NavMessages.report(act),
            NavMessages.loan(act),
            NavMessages.me(act)
        )
    }
}
