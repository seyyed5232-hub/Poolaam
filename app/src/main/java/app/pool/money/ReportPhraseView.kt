package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

class ReportPhraseView(c: Context) : View(c) {

    var preText: String = "خرج"
    var inText: String = "این"
    var wordText: String = "ماه"
    var showIn: Boolean = true

    var onClickWord: (() -> Unit)? = null

    private val paintPre = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.text
        textSize = spfLocal(24f)
        typeface = c.fontTextLocal(400)
    }
    private val paintWord = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.text
        textSize = spfLocal(24f)
        typeface = c.fontTextLocal(700)
    }
    private val paintUnderline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.dim
        strokeWidth = dpfLocal(1f)
        style = Paint.Style.FILL
    }
    private val paintSquare = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ReportTokens.red
        style = Paint.Style.FILL
    }

    private val gapWord = dpfLocal(2f)
    private val gapAfterIn = dpfLocal(10f)
    private val gapBeforeSquare = dpfLocal(6f)
    private val squareSize = dpfLocal(7f)
    private val underlineH = dpfLocal(1.2f)
    private val underlineGap = dpfLocal(4f)

    private var underlineW = 0f
    private var underlineTargetW = 0f
    private var underlineAnim: ValueAnimator? = null

    private var wordLeft = 0f
    private var wordRight = 0f
    private var baselineY = 0f

    private fun spfLocal(v: Float): Float =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics
        )
    private fun dpfLocal(v: Float): Float =
        android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
        )
    private fun Context.fontTextLocal(weight: Int): Typeface =
        try { fontText(weight) } catch (_: Throwable) { Typeface.DEFAULT }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val fm = paintWord.fontMetrics
        val h = (fm.descent - fm.ascent + underlineGap + underlineH + dpfLocal(2f)).toInt()
            .coerceAtLeast(dpfLocal(34f).toInt())
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val fm = paintWord.fontMetrics
        val contentH = fm.descent - fm.ascent
        // baselineY: فاصله از بالا تا خط پایه‌ی متن
        baselineY = (h - (underlineGap + underlineH + dpfLocal(2f))) - fm.descent
            .coerceAtLeast(-fm.ascent + 2f)
        underlineTargetW = paintWord.measureText(wordText).coerceAtLeast(dpfLocal(18f))
        underlineW = underlineTargetW
        invalidate()
    }

    fun setWord(newWord: String, animate: Boolean) {
        wordText = newWord
        val newW = paintWord.measureText(wordText).coerceAtLeast(dpfLocal(18f))
        if (animate && android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            ) > 0f
        ) {
            underlineAnim?.cancel()
            underlineTargetW = newW
            underlineAnim = ValueAnimator.ofFloat(underlineW, newW).apply {
                duration = 360
                interpolator = ReportTokens.curve
                addUpdateListener {
                    underlineW = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            underlineTargetW = newW
            underlineW = newW
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        // چیدمان RTL از راست به چپ:
        // [word]  [gapAfterIn]  [این]  [gapWord]  [خرج]  [gapBeforeSquare]  [■]
        var x = width.toFloat() // از راست شروع می‌کنیم

        // word
        val wordW = paintWord.measureText(wordText)
        wordRight = x
        wordLeft = x - wordW
        canvas.drawText(wordText, wordLeft, baselineY, paintWord)

        // underline زیر کلمه
        val uy = baselineY + underlineGap
        val ulLeft = wordRight - underlineW
        canvas.drawRect(RectF(ulLeft, uy, wordRight, uy + underlineH), paintUnderline)

        x = wordLeft - gapAfterIn

        // «این» (اختیاری)
        if (showIn && inText.isNotEmpty()) {
            val wIn = paintPre.measureText(inText)
            x -= wIn
            canvas.drawText(inText, x, baselineY, paintPre)
            x -= gapWord
        }

        // «خرج»
        val wPre = paintPre.measureText(preText)
        x -= wPre
        canvas.drawText(preText, x, baselineY, paintPre)

        // مربع قرمز سمت چپ «خرج»
        x -= gapBeforeSquare
        val sqTop = baselineY + paintPre.fontMetrics.ascent / 2f - squareSize / 2f
        // مربع رو در مرکز عمودی متن قرار می‌دیم
        val sqCenterY = baselineY + (paintPre.fontMetrics.ascent + paintPre.fontMetrics.descent) / 2f
        canvas.drawRect(
            RectF(x - squareSize, sqCenterY - squareSize / 2f, x, sqCenterY + squareSize / 2f),
            paintSquare
        )

        // ذخیره‌ی ناحیه‌ی لمسی کلمه (نسبت به لبه‌ی راست ویو)
        hitWordLeft = wordLeft
        hitWordRight = wordRight
    }

    private var hitWordLeft = 0f
    private var hitWordRight = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                if (event.x in hitWordLeft..hitWordRight) {
                    onClickWord?.invoke()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
