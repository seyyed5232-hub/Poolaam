package app.pool.money

import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.view.ViewGroup
import android.widget.EditText
import java.util.WeakHashMap

object NC {
    val BG = Color.parseColor("#000000")
    val CARD = Color.parseColor("#101010")
    val CARD2 = Color.parseColor("#111111")
    val CHIP = Color.parseColor("#1A1A1A")
    val STROKE = Color.parseColor("#151515")
    val RED = Color.parseColor("#D71921")
    val WHITE = Color.parseColor("#EDEDED")
    val MUTED = Color.parseColor("#7A7A7A")
    val TAB_OFF = Color.parseColor("#5D5D5D")
    val TRACK = Color.parseColor("#1A1A1A")
    val DIM = Color.parseColor("#333333")
}

fun dp(c: Context, v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

fun dpf(c: Context, v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)

fun roundBg(bg: Int, stroke: Int = 0, radiusDp: Int = 16): GradientDrawable {
    val d = Resources.getSystem().displayMetrics.density
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(bg)
    g.cornerRadius = radiusDp * d
    if (stroke != 0) g.setStroke(d.toInt().coerceAtLeast(1), stroke)
    return g
}

fun cardBg(): GradientDrawable = roundBg(NC.CARD, 0, 18)
fun tileBg(bg: Int = NC.CARD2): GradientDrawable = roundBg(bg, 0, 12)
fun chipBg(selected: Boolean): GradientDrawable =
    if (selected) roundBg(NC.WHITE, 0, 10) else roundBg(NC.CHIP, 0, 10)

private object Fonts {
    private var loadedVazir = false
    private var vazirLight: Typeface? = null
    private var vazirRegular: Typeface? = null
    private var vazirMedium: Typeface? = null
    private var loadedMono = false
    private var monoRegular: Typeface? = null
    private var monoBold: Typeface? = null
    private var loadedHero = false
    private var heroLight: Typeface? = null

    private fun find(c: Context, name: String): Typeface? {
        val id = c.resources.getIdentifier(name, "font", c.packageName)
        if (id != 0) {
            try {
                return c.resources.getFont(id)
            } catch (_: Exception) {}
        }
        return null
    }

    private fun loadVazir(c: Context) {
        if (loadedVazir) return
        loadedVazir = true
        vazirLight = find(c, "vazirmatn_light")
        vazirRegular = find(c, "vazirmatn_regular")
        vazirMedium = find(c, "vazirmatn_medium")
    }

    fun vazir(c: Context, weight: Int): Typeface? {
        loadVazir(c)
        return when {
            weight <= 300 -> vazirLight ?: vazirRegular
            weight >= 500 -> vazirMedium ?: vazirRegular
            else -> vazirRegular ?: vazirLight ?: vazirMedium
        }
    }

    fun mono(c: Context, bold: Boolean): Typeface? {
        if (!loadedMono) {
            loadedMono = true
            monoRegular = find(c, "space_mono_regular")
            monoBold = find(c, "space_mono_bold")
        }
        return if (bold) (monoBold ?: monoRegular) else (monoRegular ?: monoBold)
    }

    fun hero(c: Context): Typeface? {
        if (!loadedHero) {
            loadedHero = true
            heroLight = find(c, "space_grotesk_light") ?: find(c, "space_grotesk_regular")
        }
        return heroLight
    }
}

fun Context.fontText(weight: Int = 400): Typeface {
    val custom = Fonts.vazir(this, weight)
    if (custom != null) return custom
    val family = when {
        weight <= 300 -> "sans-serif-light"
        weight >= 500 -> "sans-serif-medium"
        else -> "sans-serif"
    }
    return Typeface.create(family, Typeface.NORMAL)
}

private class SpaceMonoDigitSpan(private val context: Context) : MetricAffectingSpan() {
    override fun updateMeasureState(textPaint: TextPaint) { textPaint.typeface = context.fontMono() }
    override fun updateDrawState(textPaint: TextPaint) { textPaint.typeface = context.fontMono() }
}

private val spaceMonoDigitWatchers = WeakHashMap<TextView, Boolean>()

private fun applySpaceMonoDigitSpans(view: TextView, text: Spannable) {
    text.getSpans(0, text.length, SpaceMonoDigitSpan::class.java).forEach { text.removeSpan(it) }
    val pattern = Regex("[0-9][0-9,٬٫.]*")
    for (match in pattern.findAll(text)) {
        text.setSpan(SpaceMonoDigitSpan(view.context), match.range.first, match.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

/** Applies the shared timeline Space Mono to English digits only, preserving all other fonts and sizes. */
internal interface NativeHeroDigits

internal fun applySpaceMonoDigits(root: View) {
    if (root is TextView && root !is NativeHeroDigits) {
        val shouldAttach = synchronized(spaceMonoDigitWatchers) {
            if (spaceMonoDigitWatchers.containsKey(root)) false
            else { spaceMonoDigitWatchers[root] = true; true }
        }
        val current = root.text
        val spannable = if (current is Spannable) current else SpannableString(current)
        applySpaceMonoDigitSpans(root, spannable)
        if (current !== spannable) {
            val selection = if (root is EditText) root.selectionStart else -1
            root.text = spannable
            if (root is EditText && selection >= 0) root.setSelection(selection.coerceAtMost(root.length()))
        }
        if (shouldAttach) {
            root.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    if (s != null) applySpaceMonoDigitSpans(root, s)
                }
            })
        }
    }
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) applySpaceMonoDigits(root.getChildAt(i))
    }
}

fun Context.fontMono(bold: Boolean = false): Typeface {
    val custom = Fonts.mono(this, bold)
    if (custom != null) return custom
    return Typeface.create("monospace", if (bold) Typeface.BOLD else Typeface.NORMAL)
}

fun Context.fontHero(): Typeface {
    val custom = Fonts.hero(this)
    if (custom != null) return custom
    return Typeface.create("sans-serif-light", Typeface.NORMAL)
}

fun Context.tv(text: String, sp: Float, color: Int = NC.WHITE, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    val weight = if (bold) 500 else 400
    val custom = Fonts.vazir(this, weight)
    t.typeface = if (custom != null) custom else {
        val base = fontText(weight)
        if (bold) Typeface.create(base, Typeface.BOLD) else base
    }
    return t
}

/** Text styled like the app's Persian UI font, excluded from the global Space Mono digit overlay. */
fun Context.nativeTxt(text: String, sp: Float, color: Int = NC.WHITE, weight: Int = 400): TextView {
    val t = object : TextView(this), NativeHeroDigits {}
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    val custom = Fonts.vazir(this, weight)
    t.typeface = if (custom != null) custom else {
        val base = fontText(weight)
        if (weight >= 600) Typeface.create(base, Typeface.BOLD) else base
    }
    return t
}

fun Context.txt(text: String, sp: Float, color: Int = NC.WHITE, weight: Int = 400): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    val custom = Fonts.vazir(this, weight)
    t.typeface = if (custom != null) custom else {
        val base = fontText(weight)
        if (weight >= 600) Typeface.create(base, Typeface.BOLD) else base
    }
    return t
}

fun Context.mono(text: String, sp: Float, color: Int = NC.WHITE, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    t.typeface = fontMono(bold)
    return t
}

fun Context.hero(text: String, sp: Float = 52f, color: Int = NC.WHITE): TextView {
    val t = object : TextView(this), NativeHeroDigits {}
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    t.typeface = fontHero()
    t.letterSpacing = -0.02f
    return t
}

class DottedBgView(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val spacing = dp(c, 9).toFloat().coerceAtLeast(6f)
    private val radius = dpf(c, 1.1f).coerceAtLeast(1.2f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        var y = spacing / 2f
        while (y < h) {
            paint.alpha = (18f * (1f - y / h)).toInt().coerceIn(0, 18)
            var x = spacing / 2f
            while (x < w) {
                canvas.drawCircle(x, y, radius, paint)
                x += spacing
            }
            y += spacing
        }
    }
}

class DotMatrixView(c: Context) : View(c) {
    var text: String = "0"
        set(v) {
            field = v
            invalidate()
        }
    var dotColor: Int = Color.WHITE

    private val patterns: Map<Char, Array<String>> = mapOf(
        '0' to arrayOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
        '1' to arrayOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
        '2' to arrayOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
        '3' to arrayOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
        '4' to arrayOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
        '5' to arrayOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
        '6' to arrayOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
        '7' to arrayOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
        '8' to arrayOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
        '9' to arrayOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
        ',' to arrayOf("00000", "00000", "00000", "00000", "00100", "00100", "01000"),
        '.' to arrayOf("00000", "00000", "00000", "00000", "00000", "00100", "00100"),
        '-' to arrayOf("00000", "00000", "00000", "11111", "00000", "00000", "00000"),
        '+' to arrayOf("00000", "00100", "00100", "11111", "00100", "00100", "00000")
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val chars = text.map { ch ->
            when (ch) {
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                else -> ch
            }
        }
        if (chars.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val total = chars.size * 6 - 1
        val step = minOf(w / total, h / 7f)
        val r = step * 0.36f
        val sx = (w - total * step) / 2f + step / 2f
        val sy = (h - 7 * step) / 2f + step / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        for ((ci, ch) in chars.withIndex()) {
            val pat = patterns[ch] ?: continue
            val ox = sx + ci * 6 * step
            for (row in 0..6) for (col in 0..4) {
                if (pat.getOrNull(row)?.getOrNull(col) == '1') canvas.drawCircle(ox + col * step, sy + row * step, r, p)
            }
        }
    }
}

class SegBarView(c: Context) : View(c) {
    var count: Int = 6
    var active: Int = 4
    var redSet: Set<Int> = emptySet()
    var whiteSet: Set<Int> = emptySet()
    var activeColor: Int = NC.WHITE

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (count <= 0) return
        val gap = dpf(context, 3f)
        val bw = (width - gap * (count - 1)) / count
        val h = height.toFloat()
        val r = minOf(h / 2f, dpf(context, 3f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until count) {
            p.color = when {
                redSet.contains(i) -> NC.RED
                whiteSet.contains(i) -> NC.WHITE
                i < active -> activeColor
                else -> NC.TRACK
            }
            val l = i * (bw + gap)
            canvas.drawRoundRect(RectF(l, 0f, l + bw, h), r, r, p)
        }
    }
}

class MiniBarChartView(c: Context) : View(c) {
    var values: List<Long> = emptyList()
    var highlightIndex: Int = -1
    var accent: Int = NC.WHITE

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val n = values.size
        val gap = dpf(context, 3f)
        val bw = minOf(((w - gap * (n - 1)) / n).coerceAtLeast(2f), dpf(context, 5f).coerceAtLeast(2f))
        val sx = (w - (n * bw + gap * (n - 1))) / 2f
        val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val base = h - dpf(context, 2f)
        for (i in 0 until n) {
            val v = values.getOrNull(i) ?: 0L
            val bh = if (v <= 0) dpf(context, 4f) else ((v.toFloat() / max) * (h - dpf(context, 8f))).coerceAtLeast(dpf(context, 6f))
            val l = sx + i * (bw + gap)
            p.color = if (i == highlightIndex) NC.RED else accent
            p.alpha = if (i == highlightIndex) 255 else 191
            canvas.drawRoundRect(RectF(l, base - bh, l + bw, base), dpf(context, 2f), dpf(context, 2f), p)
        }
    }
}

class IconView(c: Context) : View(c) {
    var kind: String = "home"
    var color: Int = NC.WHITE
    var boxed: Boolean = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (boxed) {
            val g = roundBg(NC.CARD2, 0, 12)
            g.setBounds(0, 0, width, height)
            g.draw(canvas)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = this@IconView.color
            style = Paint.Style.STROKE
            strokeWidth = dpf(context, 1.6f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val u = minOf(w, h) / 24f
        val ox = (w - 24f * u) / 2f
        val oy = (h - 24f * u) / 2f
        fun px(x: Float) = ox + x * u
        fun py(y: Float) = oy + y * u
        fun ln(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(px(x1), py(y1), px(x2), py(y2), p)
        fun rr(l: Float, t: Float, r: Float, b: Float, rad: Float = 2f) =
            canvas.drawRoundRect(RectF(px(l), py(t), px(r), py(b)), rad * u, rad * u, p)
        fun cr(cx: Float, cy: Float, rad: Float, fill: Boolean = false) {
            val pp = if (fill) Paint(p).apply { style = Paint.Style.FILL } else p
            canvas.drawCircle(px(cx), py(cy), rad * u, pp)
        }

        when (kind) {
            "home" -> {
                val path = Path()
                path.moveTo(px(5f), py(12f)); path.lineTo(px(3f), py(12f))
                path.lineTo(px(12f), py(3f)); path.lineTo(px(21f), py(12f))
                path.lineTo(px(19f), py(12f)); path.lineTo(px(19f), py(20f))
                path.lineTo(px(14f), py(20f)); path.lineTo(px(14f), py(15f))
                path.lineTo(px(10f), py(15f)); path.lineTo(px(10f), py(20f))
                path.lineTo(px(5f), py(20f)); path.close()
                canvas.drawPath(path, p)
            }
            "chart" -> {
                ln(3f, 20f, 21f, 20f)
                ln(7f, 20f, 7f, 15f)
                ln(12f, 20f, 12f, 9f)
                ln(17f, 20f, 17f, 5f)
            }
            "calendar" -> {
                rr(4f, 6f, 20f, 20f, 2f)
                ln(4f, 10f, 20f, 10f)
                ln(8f, 3f, 8f, 7f)
                ln(16f, 3f, 16f, 7f)
                ln(8f, 14f, 10f, 14f)
                ln(13f, 14f, 15f, 14f)
            }
            "wallet" -> {
                rr(3f, 7f, 21f, 20f, 2f)
                rr(15f, 11f, 21f, 16f, 1.5f)
                ln(5f, 7f, 17f, 4f)
                cr(17.5f, 13.5f, 0.8f, true)
            }
            "basket" -> {
                rr(5f, 10f, 19f, 20f, 1.5f)
                val path = Path()
                path.moveTo(px(9f), py(10f))
                path.quadTo(px(12f), py(3f), px(15f), py(10f))
                canvas.drawPath(path, p)
                ln(9f, 14f, 9f, 16f)
                ln(15f, 14f, 15f, 16f)
            }
            "car" -> {
                val path = Path()
                path.moveTo(px(5f), py(11f))
                path.lineTo(px(6.5f), py(6.5f))
                path.lineTo(px(8f), py(5.5f))
                path.lineTo(px(16f), py(5.5f))
                path.lineTo(px(17.5f), py(6.5f))
                path.lineTo(px(19f), py(11f))
                canvas.drawPath(path, p)
                rr(4f, 11f, 20f, 16f, 1.5f)
                cr(7.5f, 16f, 1.5f, true)
                cr(16.5f, 16f, 1.5f, true)
            }
            "arrow" -> {
                ln(7f, 17f, 17f, 7f)
                ln(8f, 7f, 17f, 7f)
                ln(17f, 7f, 17f, 16f)
            }
            "plus" -> {
                ln(12f, 5f, 12f, 19f)
                ln(5f, 12f, 19f, 12f)
            }
            "search" -> {
                cr(10f, 10f, 7f)
                ln(15f, 15f, 21f, 21f)
            }
            "history" -> {
                cr(12f, 12f, 8f)
                ln(12f, 7f, 12f, 12f)
                ln(12f, 12f, 16f, 14f)
                val path = Path().apply {
                    moveTo(px(5f), py(5f))
                    lineTo(px(3f), py(5f))
                    lineTo(px(3f), py(8f))
                }
                canvas.drawPath(path, p)
            }
            "filter" -> {
                ln(4f, 6f, 20f, 6f)
                ln(4f, 12f, 20f, 12f)
                ln(4f, 18f, 20f, 18f)
                ln(9f, 4f, 9f, 8f)
                ln(15f, 10f, 15f, 14f)
                ln(9f, 16f, 9f, 20f)
            }
            "bell" -> {
                val path = Path()
                path.moveTo(px(10f), py(5f))
                path.quadTo(px(10f), py(3f), px(12f), py(3f))
                path.quadTo(px(14f), py(3f), px(14f), py(5f))
                path.quadTo(px(19f), py(6f), px(19f), py(12f))
                path.lineTo(px(19f), py(16f))
                path.lineTo(px(21f), py(18f))
                path.lineTo(px(3f), py(18f))
                path.lineTo(px(5f), py(16f))
                path.lineTo(px(5f), py(12f))
                path.quadTo(px(5f), py(6f), px(10f), py(5f))
                path.close()
                canvas.drawPath(path, p)
                ln(10f, 21f, 14f, 21f)
            }
            "lock" -> {
                rr(5f, 11f, 19f, 20f, 2f)
                val path = Path()
                path.moveTo(px(8f), py(11f))
                path.lineTo(px(8f), py(7f))
                path.quadTo(px(8f), py(4f), px(12f), py(4f))
                path.quadTo(px(16f), py(4f), px(16f), py(7f))
                path.lineTo(px(16f), py(11f))
                canvas.drawPath(path, p)
                cr(12f, 15f, 1f, true)
                ln(12f, 15.5f, 12f, 18f)
            }
            "database" -> {
                canvas.drawOval(RectF(px(5f), py(4f), px(19f), py(8f)), p)
                ln(5f, 6f, 5f, 18f)
                ln(19f, 6f, 19f, 18f)
                canvas.drawArc(RectF(px(5f), py(8f), px(19f), py(12f)), 0f, 180f, false, p)
                canvas.drawArc(RectF(px(5f), py(14f), px(19f), py(18f)), 0f, 180f, false, p)
                canvas.drawArc(RectF(px(5f), py(16f), px(19f), py(20f)), 0f, 180f, false, p)
            }
            "tag" -> {
                val path = Path()
                path.moveTo(px(11f), py(3f))
                path.lineTo(px(20f), py(3f))
                path.lineTo(px(20f), py(12f))
                path.lineTo(px(12f), py(20f))
                path.lineTo(px(3f), py(11f))
                path.close()
                canvas.drawPath(path, p)
                cr(15.5f, 7.5f, 1.2f)
            }
            "message" -> {
                rr(3f, 5f, 21f, 17f, 2f)
                ln(8f, 17f, 7f, 21f)
                ln(7f, 21f, 12f, 17f)
            }
            "chevron" -> {
                ln(9f, 6f, 15f, 12f)
                ln(15f, 12f, 9f, 18f)
            }
            "download" -> {
                ln(12f, 4f, 12f, 16f)
                ln(8f, 12f, 12f, 16f)
                ln(12f, 16f, 16f, 12f)
                ln(4f, 20f, 20f, 20f)
            }
            "check" -> {
                ln(5f, 13f, 10f, 18f)
                ln(10f, 18f, 19f, 7f)
            }
            "layers" -> {
                val path = Path()
                path.moveTo(px(12f), py(3f)); path.lineTo(px(21f), py(8f))
                path.lineTo(px(12f), py(13f)); path.lineTo(px(3f), py(8f)); path.close()
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(px(3f), py(12f)); path.lineTo(px(12f), py(17f)); path.lineTo(px(21f), py(12f))
                canvas.drawPath(path, p)
                path.reset(); path.moveTo(px(3f), py(16f)); path.lineTo(px(12f), py(21f)); path.lineTo(px(21f), py(16f))
                canvas.drawPath(path, p)
            }
            "repeat" -> {
                ln(4f, 8f, 7f, 5f); ln(7f, 5f, 10f, 8f)
                ln(7f, 5f, 7f, 13f); ln(7f, 13f, 18f, 13f)
                ln(20f, 16f, 17f, 19f); ln(17f, 19f, 14f, 16f)
                ln(17f, 19f, 17f, 11f); ln(17f, 11f, 6f, 11f)
            }
            "trash" -> {
                rr(6f, 8f, 18f, 21f, 1.5f)
                ln(4f, 5f, 20f, 5f); ln(9f, 3f, 15f, 3f)
                ln(10f, 11f, 10f, 18f); ln(14f, 11f, 14f, 18f)
            }
            "pencil" -> {
                val path = Path()
                path.moveTo(px(4f), py(17f)); path.lineTo(px(15.5f), py(5.5f))
                path.quadTo(px(17.5f), py(3.5f), px(19.5f), py(5.5f))
                path.quadTo(px(21.5f), py(7.5f), px(19.5f), py(9.5f))
                path.lineTo(px(8f), py(21f)); path.lineTo(px(3f), py(22f)); path.close()
                canvas.drawPath(path, p)
                ln(4f, 17f, 8f, 21f)
            }
            "moon" -> {
                val path = Path()
                path.moveTo(px(18f), py(15f))
                path.quadTo(px(10f), py(16f), px(9f), py(7f))
                path.quadTo(px(6f), py(10f), px(6.5f), py(14f))
                path.quadTo(px(8f), py(20f), px(14f), py(20f))
                path.quadTo(px(17f), py(20f), px(18f), py(15f))
                path.close()
                canvas.drawPath(path, p)
            }
            "fingerprint" -> {
                canvas.drawArc(RectF(px(4f), py(4f), px(20f), py(20f)), 200f, 140f, false, p)
                canvas.drawArc(RectF(px(7f), py(7f), px(17f), py(17f)), 210f, 120f, false, p)
                canvas.drawArc(RectF(px(10f), py(10f), px(14f), py(14f)), 220f, 100f, false, p)
                ln(12f, 11f, 12f, 19f)
            }
            "help" -> {
                cr(12f, 12f, 9f)
                ln(9.5f, 9.5f, 12f, 9f)
                ln(12f, 9f, 14.5f, 10.5f)
                ln(14.5f, 10.5f, 12f, 13f)
                ln(12f, 13f, 12f, 15f)
                cr(12f, 17.5f, 0.8f, true)
            }
            else -> {
                rr(4f, 4f, 20f, 20f, 3f)
                ln(8f, 9f, 16f, 9f)
                ln(8f, 14f, 16f, 14f)
            }
        }
    }
}
