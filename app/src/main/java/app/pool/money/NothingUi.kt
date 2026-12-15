package app.pool.money

import android.content.Context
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
    val BG = Color.parseColor("#050505")
    val CARD = Color.parseColor("#0E0E0E")
    val CARD2 = Color.parseColor("#141414")
    val STROKE = Color.parseColor("#242424")
    val RED = Color.parseColor("#E51A1A")
    val WHITE = Color.WHITE
    val MUTED = Color.parseColor("#888888")
    val DIM = Color.parseColor("#3A3A3A")
}

fun dp(c: Context, v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

fun roundBg(bg: Int, stroke: Int = 0, radiusDp: Int = 16, strokeDp: Int = 1): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(bg)
    g.cornerRadius = radiusDp * 3f
    if (stroke != 0) g.setStroke(strokeDp * 3, stroke)
    return g
}

fun Context.tv(text: String, sp: Float, color: Int = NC.WHITE, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    t.typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
    return t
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
        val gapCols = 1
        val totalCols = chars.size * (5 + gapCols) - gapCols
        val step = minOf(w / totalCols, h / 7f)
        val dotR = step * 0.36f
        val startX = (w - (totalCols * step)) / 2f + step / 2f
        val startY = (h - (7 * step)) / 2f + step / 2f

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        for ((ci, ch) in chars.withIndex()) {
            val pat = patterns[ch] ?: continue
            val ox = startX + ci * (5 + gapCols) * step
            for (r in 0..6) {
                val row = pat[r]
                for (col in 0..4) {
                    if (row[col] == '1') {
                        canvas.drawCircle(ox + col * step, startY + r * step, dotR, p)
                    }
                }
            }
        }
    }
}

class SegBarView(c: Context) : View(c) {
    var count: Int = 6
    var active: Int = 4
    var redSet: Set<Int> = emptySet()
    var whiteSet: Set<Int> = emptySet()
    var activeColor: Int = Color.WHITE

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (count <= 0) return
        val gap = dp(context, 3).toFloat()
        val blockW = (width - gap * (count - 1)) / count
        val h = height.toFloat()
        val r = minOf(h / 2f, dp(context, 3).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        for (i in 0 until count) {
            p.color = when {
                redSet.contains(i) -> NC.RED
                whiteSet.contains(i) -> Color.WHITE
                i < active -> activeColor
                else -> Color.parseColor("#2A2A2A")
            }
            val left = i * (blockW + gap)
            val rect = RectF(left, 0f, left + blockW, h)
            canvas.drawRoundRect(rect, r, r, p)
        }
    }
}

class MiniBarChartView(c: Context) : View(c) {
    var values: List<Long> = emptyList()
    var highlightIndex: Int = -1
    var accent: Int = Color.WHITE

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val n = values.size
        val gap = dp(context, 3).toFloat()
        val bw = ((w - gap * (n - 1)) / n).coerceAtLeast(2f)
        val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val base = h - 2f
        for (i in 0 until n) {
            val v = values[i]
            val bh = if (v <= 0) 4f else ((v.toFloat() / max) * (h - 8f)).coerceAtLeast(6f)
            val left = i * (bw + gap)
            p.color = if (i == highlightIndex) NC.RED else accent
            val rect = RectF(left, base - bh, left + bw, base)
            canvas.drawRoundRect(rect, bw / 2f, bw / 2f, p)
        }
    }
}

class IconView(c: Context) : View(c) {
    var kind: String = "home"
    var color: Int = Color.WHITE
    var boxed: Boolean = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = this@IconView.color
            style = Paint.Style.STROKE
            strokeWidth = dp(context, 2).toFloat().coerceAtLeast(4f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) * 0.28f

        if (boxed) {
            val rect = RectF(2f, 2f, w - 2f, h - 2f)
            val g = roundBg(NC.CARD2, NC.STROKE, 12)
            g.setBounds(
                android.graphics.Rect(
                    rect.left.toInt(), rect.top.toInt(),
                    rect.right.toInt(), rect.bottom.toInt()
                )
            )
            g.draw(canvas)
        }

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
                val pts = arrayOf(
                    Pair(cx - s, cy + s * 0.5f),
                    Pair(cx - s * 0.35f, cy - s * 0.4f),
                    Pair(cx + s * 0.15f, cy + s * 0.35f),
                    Pair(cx + s, cy - s * 0.65f)
                )
                for (i in 0 until pts.size - 1) {
                    canvas.drawLine(pts[i].first, pts[i].second, pts[i + 1].first, pts[i + 1].second, p)
                }
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = this@IconView.color
                    style = Paint.Style.FILL
                }
                for (pt in pts) {
                    canvas.drawCircle(pt.first, pt.second, dp(context, 2).toFloat(), dot)
                }
            }
            "calendar" -> {
                val r = RectF(cx - s, cy - s * 0.8f, cx + s, cy + s)
                canvas.drawRoundRect(r, 4f, 4f, p)
                canvas.drawLine(cx - s, cy - s * 0.2f, cx + s, cy - s * 0.2f, p)
                canvas.drawLine(cx - s * 0.4f, cy - s * 1.2f, cx - s * 0.4f, cy - s * 0.6f, p)
                canvas.drawLine(cx + s * 0.4f, cy - s * 1.2f, cx + s * 0.4f, cy - s * 0.6f, p)
            }
            "wallet" -> {
                val r = RectF(cx - s, cy - s * 0.7f, cx + s, cy + s * 0.7f)
                canvas.drawRoundRect(r, 5f, 5f, p)
                canvas.drawLine(cx + s * 0.2f, cy, cx + s * 0.8f, cy, p)
            }
            "basket" -> {
                val r = RectF(cx - s, cy - s * 0.4f, cx + s, cy + s * 0.8f)
                canvas.drawRoundRect(r, 4f, 4f, p)
                canvas.drawLine(cx - s * 0.5f, cy - s * 0.4f, cx, cy - s, p)
                canvas.drawLine(cx + s * 0.5f, cy - s * 0.4f, cx, cy - s, p)
            }
            "car" -> {
                val r = RectF(cx - s, cy - s * 0.2f, cx + s, cy + s * 0.5f)
                canvas.drawRoundRect(r, 5f, 5f, p)
                canvas.drawCircle(cx - s * 0.6f, cy + s * 0.5f, s * 0.25f, p)
                canvas.drawCircle(cx + s * 0.6f, cy + s * 0.5f, s * 0.25f, p)
            }
            "arrow" -> {
                canvas.drawLine(cx - s * 0.7f, cy - s * 0.7f, cx + s * 0.7f, cy + s * 0.7f, p)
                canvas.drawLine(cx - s * 0.7f, cy - s * 0.7f, cx + s * 0.2f, cy - s * 0.7f, p)
            }
            "plus" -> {
                canvas.drawLine(cx - s * 0.7f, cy, cx + s * 0.7f, cy, p)
                canvas.drawLine(cx, cy - s * 0.7f, cx, cy + s * 0.7f, p)
            }
            "search" -> {
                canvas.drawCircle(cx - s * 0.2f, cy - s * 0.2f, s * 0.65f, p)
                canvas.drawLine(cx + s * 0.3f, cy + s * 0.3f, cx + s * 0.9f, cy + s * 0.9f, p)
            }
            "filter" -> {
                canvas.drawLine(cx - s, cy - s * 0.6f, cx + s, cy - s * 0.6f, p)
                canvas.drawLine(cx - s * 0.6f, cy, cx + s * 0.6f, cy, p)
                canvas.drawLine(cx - s * 0.2f, cy + s * 0.6f, cx + s * 0.2f, cy + s * 0.6f, p)
            }
            else -> {
                val r = RectF(cx - s * 0.8f, cy - s, cx + s * 0.8f, cy + s)
                canvas.drawRoundRect(r, 4f, 4f, p)
                canvas.drawLine(cx - s * 0.4f, cy - s * 0.3f, cx + s * 0.4f, cy - s * 0.3f, p)
                canvas.drawLine(cx - s * 0.4f, cy + s * 0.2f, cx + s * 0.4f, cy + s * 0.2f, p)
            }
        }
    }
}
