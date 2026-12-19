package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.Settings
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.ceil
import kotlin.math.max

/**
 * جمله بالای گزارش: «خرج این [کلمه]»
 * ترتیب از راست به چپ (RTL): خرج ← این ← کلمه (با خط زیرش) ← مربع قرمز
 * همه‌چیز دستی از لبه راست رسم می‌شود، پس به layoutDirection وابسته نیست.
 */
class ReportPhraseView(c: Context) : View(c) {

    var preText: String = "خرج"
        set(v) { field = v; invalidate() }
    var inText: String = "این"
        set(v) { field = v; invalidate() }
    var wordText: String = "ماه"
        private set
    var showIn: Boolean = true
        set(v) { field = v; invalidate() }

    var onClickWord: (() -> Unit)? = null

    private val paintPre = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.text
        textSize = spf(24f)
        typeface = c.fontTextLocal(400)
    }
    private val paintWord = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.text
        textSize = spf(24f)
        typeface = c.fontTextLocal(700)
    }
    private val paintUnderline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7A7A7A")
        style = Paint.Style.FILL
    }
    private val paintSquare = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.red
        style = Paint.Style.FILL
    }

    private val gapWord = dpf(2f)          // خرج ↔ این
    private val gapAfterIn = dpf(10f)      // این ↔ کلمه
    private val gapSquare = dpf(10f)       // کلمه ↔ مربع
    private val squareSize = dpf(7f)
    private val underlineH = dpf(1.2f)
    private val underlineGap = dpf(4f)
    private val padTop = dpf(2f)
    private val padBottom = dpf(2f)
    private val minUnderline = dpf(18f)
    private val hitSlop = dpf(12f)
    private val squareCenterRatio = 0.30f

    private var baselineY = 0f
    private var descentMax = 0f

    private var underlineW = 0f
    private var underlineAnim: ValueAnimator? = null

    private var hitL = 0f
    private var hitR = 0f
    private var downOnWord = false

    private fun spf(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun Context.fontTextLocal(weight: Int): Typeface =
        try { fontText(weight) } catch (_: Throwable) { Typeface.DEFAULT }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val fp = paintPre.fontMetrics
        val fw = paintWord.fontMetrics
        val ascent = max(-fp.ascent, -fw.ascent)
        descentMax = max(fp.descent, fw.descent)
        baselineY = padTop + ascent
        val h = ceil(padTop + ascent + descentMax + underlineGap + underlineH + padBottom).toInt()
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    fun setWord(newWord: String, animate: Boolean) {
        wordText = newWord
        contentDescription = if (showIn) "$preText $inText $newWord" else "$preText $newWord"
        val target = max(paintWord.measureText(newWord), minUnderline)
        val animOk = animate && Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        underlineAnim?.cancel()
        if (animOk && underlineW > 0f) {
            underlineAnim = ValueAnimator.ofFloat(underlineW, target).apply {
                duration = 360
                interpolator = ReportTokens.curve
                addUpdateListener { underlineW = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            underlineW = target
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (underlineW <= 0f) underlineW = max(paintWord.measureText(wordText), minUnderline)

        var x = (width - paddingRight).toFloat()

        x -= paintPre.measureText(preText)
        canvas.drawText(preText, x, baselineY, paintPre)

        if (showIn && inText.isNotEmpty()) {
            x -= gapWord
            x -= paintPre.measureText(inText)
            canvas.drawText(inText, x, baselineY, paintPre)
        }

        x -= gapAfterIn
        val wordRight = x
        val wordLeft = wordRight - paintWord.measureText(wordText)
        canvas.drawText(wordText, wordLeft, baselineY, paintWord)

        val uTop = baselineY + descentMax + underlineGap
        canvas.drawRect(wordRight - underlineW, uTop, wordRight, uTop + underlineH, paintUnderline)

        val sqRight = wordRight - underlineW - gapSquare
        val sqCy = baselineY - paintPre.textSize * squareCenterRatio
        canvas.drawRect(sqRight - squareSize, sqCy - squareSize / 2f, sqRight, sqCy + squareSize / 2f, paintSquare)

        hitL = wordLeft - hitSlop
        hitR = wordRight + hitSlop
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downOnWord = event.x in hitL..hitR
                return downOnWord
            }
            MotionEvent.ACTION_UP -> {
                val ok = downOnWord && event.x in hitL..hitR
                downOnWord = false
                if (ok) { performClick(); onClickWord?.invoke() }
                return true
            }
            MotionEvent.ACTION_CANCEL -> { downOnWord = false; return true }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
