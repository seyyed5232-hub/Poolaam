package app.pool.money

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Mechanical odometer-style number display. Each digit rolls independently;
 * separators remain stationary and the whole number never counts through
 * intermediate monetary values.
 */
internal class MechanicalNumberView(
    context: Context,
    initialValue: Long,
    private val numberSizeSp: Float,
    private val numberColor: Int,
    private val numberTypeface: Typeface,
    private val numberLetterSpacing: Float = 0f,
    animateOnFirstDisplay: Boolean = false
) : FrameLayout(context) {
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }
    private var currentValue = 0L
    private var initialized = false
    private var displayedText = ""
    private var activeAnimators = ArrayList<ValueAnimator>()
    private val wheelHeight: Int
    private val wheelWidth: Int

    init {
        clipChildren = true
        clipToPadding = true
        val probe = TextView(context).apply {
            text = "0"
            textSize = numberSizeSp
            typeface = numberTypeface
            includeFontPadding = false
            letterSpacing = numberLetterSpacing
        }
        probe.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        wheelHeight = (probe.paint.fontMetricsInt.descent - probe.paint.fontMetricsInt.ascent).coerceAtLeast(probe.measuredHeight).coerceAtLeast(1)
        wheelWidth = probe.measuredWidth.coerceAtLeast((numberSizeSp * resources.displayMetrics.density * 0.48f).toInt())
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, wheelHeight, Gravity.RIGHT or Gravity.CENTER_VERTICAL))
        setNumber(initialValue, animate = false)
        if (animateOnFirstDisplay && initialValue != 0L && !motionDisabled()) {
            val paddedZero = format(0L).padStart(format(initialValue).length, '0')
            buildStatic(paddedZero)
            displayedText = paddedZero
            currentValue = 0L
            initialized = true
            addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, left: Int, top: Int, right: Int, bottom: Int, oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
                    if (right > left) {
                        removeOnLayoutChangeListener(this)
                        setNumber(initialValue, animate = true)
                    }
                }
            })
        }
    }

    fun setNumber(value: Long, animate: Boolean) {
        val target = value.coerceAtLeast(0L)
        if (initialized && target == currentValue) return
        val oldValue = currentValue
        val oldText = displayedText.ifEmpty { format(oldValue) }
        val newText = format(target)
        val canAnimate = animate && initialized && oldText.length == newText.length &&
            width > 0 && !motionDisabled()
        activeAnimators.forEach { it.cancel() }
        activeAnimators.clear()
        if (!canAnimate) {
            buildStatic(newText)
            displayedText = newText
            currentValue = target
            initialized = true
            return
        }
        if (row.childCount != newText.length) buildStatic(oldText)
        val increasing = target >= oldValue
        for (index in newText.indices) {
            val ch = newText[index]
            val oldCh = oldText.getOrNull(index) ?: ch
            val child = row.getChildAt(index)
            if (ch !in '0'..'9' || oldCh !in '0'..'9') {
                if (child is TextView) child.text = ch.toString()
                continue
            }
            val oldDigit = oldCh - '0'
            val newDigit = ch - '0'
            if (oldDigit == newDigit) continue
            val slot = child as? FrameLayout ?: continue
            val strip = slot.getChildAt(0) as? TextView ?: continue
            val delta = if (increasing) (newDigit - oldDigit + 10) % 10 else -((oldDigit - newDigit + 10) % 10)
            val startIndex = 10 + oldDigit
            val endIndex = (startIndex + delta).coerceIn(0, 20)
            val lineHeight = wheelHeight.toFloat()
            strip.translationY = -startIndex * lineHeight
            ValueAnimator.ofFloat(startIndex.toFloat(), endIndex.toFloat()).apply {
                duration = (260L + abs(delta) * 38L).coerceIn(300L, 620L)
                interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                addUpdateListener { strip.translationY = -(it.animatedValue as Float) * lineHeight }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        strip.translationY = -((10 + newDigit) * lineHeight)
                    }
                })
                activeAnimators.add(this)
                start()
            }
        }
        displayedText = newText
        currentValue = target
        initialized = true
    }

    private fun buildStatic(value: String) {
        row.removeAllViews()
        value.forEach { ch ->
            if (ch in '0'..'9') {
                val slot = FrameLayout(context).apply {
                    clipChildren = true
                    clipToPadding = true
                }
                val strip = TextView(context).apply {
                    text = (0..9).joinToString("\n") + "\n" + (0..9).joinToString("\n") + "\n" + (0..9).joinToString("\n")
                    textSize = numberSizeSp
                    typeface = numberTypeface
                    setTextColor(numberColor)
                    includeFontPadding = false
                    letterSpacing = numberLetterSpacing
                    setLineSpacing(0f, 1f)
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                }
                slot.addView(strip, LayoutParams(LayoutParams.WRAP_CONTENT, wheelHeight * 30, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                strip.translationY = -(10 + (ch - '0')) * wheelHeight.toFloat()
                row.addView(slot, LinearLayout.LayoutParams(wheelWidth, wheelHeight))
            } else {
                row.addView(TextView(context).apply {
                    text = ch.toString()
                    textSize = numberSizeSp
                    typeface = numberTypeface
                    setTextColor(numberColor)
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, wheelHeight))
            }
        }
    }

    private fun format(value: Long): String {
        val digits = value.toString()
        val sign = if (digits.startsWith("-")) "-" else ""
        val unsigned = digits.removePrefix("-")
        return sign + unsigned.reversed().chunked(3).joinToString(",").reversed()
    }

    private fun motionDisabled(): Boolean = try {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
    } catch (_: Throwable) { false }

    override fun onDetachedFromWindow() {
        activeAnimators.forEach { it.cancel() }
        activeAnimators.clear()
        super.onDetachedFromWindow()
    }
}
