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
            } catch (_: Exception) {
            }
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
            heroLight = find(c, "space_grotesk_light")
                ?: find(c, "space_grotesk_regular")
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
    t.typeface = if (custom != null) {
        custom
    } else {
        val base = fontText(weight)
        if (bold) Typeface.create(base, Typeface.BOLD) else base
    }
    return t
}

fun Context.txt(text: String, sp: Float, color: Int = NC.WHITE, weight: Int = 400): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    val custom = Fonts.vazir(this, weight)
    t.typeface = if (custom != null) {
        custom
    } else {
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
    val t = TextView(this)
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
                if (pat[row][col] == '1') canvas.drawCircle(ox + col * step, sy + row * step, r, p)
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
            val v = values[i]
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
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) * 0.28f

        when (kind) {
            "home" -> {
                val path = Path()
                path.moveTo(cx, cy - s)
                path.lineTo(cx + s, cy)
                path.lineTo(cx + s * 0.7f, cy)
                path.lineTo(cx + s * 0.7f, cy + s * 0.8f)
                path.lineTo(cx - s * 0.7f, cy + s * 0.8f)
                path.lineTo(cx - s * 0.7f, cy)
                path.lineTo(cx - s, cy)
                path.close()
                canvas.drawPath(path, p)
            }
            "chart" -> {
                val b = cy + s * 0.8f
                canvas.drawLine(cx - s * 0.7f, b, cx + s * 0.7f, b, p)
                canvas.drawLine(cx - s * 0.5f, b, cx - s * 0.5f, cy + s * 0.1f, p)
                canvas.drawLine(cx, b, cx, cy - s * 0.7f, p)
                canvas.drawLine(cx + s * 0.5f, b, cx + s * 0.5f, cy - s * 0.1f, p)
            }
            "calendar" -> {
                canvas.drawRoundRect(RectF(cx - s, cy - s * 0.7f, cx + s, cy + s * 0.8f), dpf(context, 3f), dpf(context, 3f), p)
                canvas.drawLine(cx - s, cy - s * 0.2f, cx + s, cy - s * 0.2f, p)
                canvas.drawLine(cx - s * 0.4f, cy - s * 1.1f, cx - s * 0.4f, cy - s * 0.5f, p)
                canvas.drawLine(cx + s * 0.4f, cy - s * 1.1f, cx + s * 0.4f, cy - s * 0.5f, p)
            }
            "wallet" -> {
                canvas.drawRoundRect(RectF(cx - s, cy - s * 0.7f, cx + s, cy + s * 0.7f), dpf(context, 4f), dpf(context, 4f), p)
                canvas.drawLine(cx + s * 0.1f, cy, cx + s, cy, p)
            }
            "basket" -> {
                canvas.drawRoundRect(RectF(cx - s, cy - s * 0.3f, cx + s, cy + s * 0.8f), dpf(context, 3f), dpf(context, 3f), p)
                canvas.drawLine(cx - s * 0.5f, cy - s * 0.3f, cx - s * 0.1f, cy - s * 0.85f, p)
                canvas.drawLine(cx + s * 0.5f, cy - s * 0.3f, cx + s * 0.1f, cy - s * 0.85f, p)
            }
            "arrow" -> {
                canvas.drawLine(cx - s * 0.6f, cy + s * 0.6f, cx + s * 0.6f, cy - s * 0.6f, p)
                canvas.drawLine(cx + s * 0.6f, cy - s * 0.6f, cx + s * 0.1f, cy - s * 0.6f, p)
                canvas.drawLine(cx + s * 0.6f, cy - s * 0.6f, cx + s * 0.6f, cy - s * 0.1f, p)
            }
            "plus" -> {
                canvas.drawLine(cx - s * 0.7f, cy, cx + s * 0.7f, cy, p)
                canvas.drawLine(cx, cy - s * 0.7f, cx, cy + s * 0.7f, p)
            }
            "search" -> {
                canvas.drawCircle(cx - s * 0.15f, cy - s * 0.15f, s * 0.55f, p)
                canvas.drawLine(cx + s * 0.25f, cy + s * 0.25f, cx + s * 0.8f, cy + s * 0.8f, p)
            }
            "filter" -> {
                val y1 = cy - s * 0.55f
                val y2 = cy
                val y3 = cy + s * 0.55f
                canvas.drawLine(cx - s, y1, cx + s, y1, p)
                canvas.drawLine(cx - s, y2, cx + s, y2, p)
                canvas.drawLine(cx - s, y3, cx + s, y3, p)
            }
            "bell" -> {
                val path = Path()
                path.moveTo(cx - s * 0.55f, cy + s * 0.45f)
                path.lineTo(cx - s * 0.55f, cy)
                path.quadTo(cx - s * 0.55f, cy - s * 0.8f, cx, cy - s * 0.8f)
                path.quadTo(cx + s * 0.55f, cy - s * 0.8f, cx + s * 0.55f, cy)
                path.lineTo(cx + s * 0.55f, cy + s * 0.45f)
                path.lineTo(cx + s * 0.8f, cy + s * 0.65f)
                path.lineTo(cx - s * 0.8f, cy + s * 0.65f)
                path.close()
                canvas.drawPath(path, p)
            }
            "lock" -> {
                canvas.drawRoundRect(RectF(cx - s * 0.65f, cy - s * 0.05f, cx + s * 0.65f, cy + s * 0.8f), dpf(context, 3f), dpf(context, 3f), p)
                canvas.drawArc(RectF(cx - s * 0.42f, cy - s * 0.75f, cx + s * 0.42f, cy + s * 0.1f), 180f, 180f, false, p)
            }
            "database" -> {
                canvas.drawOval(RectF(cx - s, cy - s * 0.8f, cx + s, cy - s * 0.35f), p)
                canvas.drawLine(cx - s, cy - s * 0.575f, cx - s, cy + s * 0.55f, p)
                canvas.drawLine(cx + s, cy - s * 0.575f, cx + s, cy + s * 0.55f, p)
                canvas.drawArc(RectF(cx - s, cy - s * 0.1f, cx + s, cy + s * 0.35f), 0f, 180f, false, p)
            }
            "tag" -> {
                val path = Path()
                path.moveTo(cx - s * 0.7f, cy - s * 0.7f)
                path.lineTo(cx + s * 0.1f, cy - s * 0.7f)
                path.lineTo(cx + s * 0.8f, cy)
                path.lineTo(cx + s * 0.1f, cy + s * 0.7f)
                path.lineTo(cx - s * 0.7f, cy + s * 0.7f)
                path.close()
                canvas.drawPath(path, p)
            }
            "message" -> {
                canvas.drawRoundRect(RectF(cx - s * 0.8f, cy - s * 0.65f, cx + s * 0.8f, cy + s * 0.45f), dpf(context, 4f), dpf(context, 4f), p)
            }
            "chevron" -> {
                canvas.drawLine(cx - s * 0.3f, cy - s * 0.6f, cx + s * 0.3f, cy, p)
                canvas.drawLine(cx + s * 0.3f, cy, cx - s * 0.3f, cy + s * 0.6f, p)
            }
            else -> {
                canvas.drawRoundRect(RectF(cx - s * 0.8f, cy - s, cx + s * 0.8f, cy + s), dpf(context, 3f), dpf(context, 3f), p)
                canvas.drawLine(cx - s * 0.4f, cy - s * 0.3f, cx + s * 0.4f, cy - s * 0.3f, p)
                canvas.drawLine(cx - s * 0.4f, cy + s * 0.2f, cx + s * 0.4f, cy + s * 0.2f, p)
            }
        }
    }
}
