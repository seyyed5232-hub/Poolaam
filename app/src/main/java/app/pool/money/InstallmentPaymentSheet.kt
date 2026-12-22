package app.pool.money

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

private fun ipsDp(c: android.content.Context, value: Float): Int =
    (value * c.resources.displayMetrics.density + 0.5f).toInt()

private fun ipsBackground(color: Int, radius: Float, c: android.content.Context) =
    GradientDrawable().apply { setColor(color); cornerRadius = ipsDp(c, radius).toFloat() }

internal fun MainActivity.showInstallmentPaymentSheet(
    installment: ExtraDb.Inst,
    confirmPayment: () -> Boolean,
    onPaid: () -> Unit
) {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root = SwipeDismissSheetLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#0E0E0E"))
            cornerRadii = floatArrayOf(ipsDp(this@showInstallmentPaymentSheet, 22f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 22f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 22f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 22f).toFloat(), 0f, 0f, 0f, 0f)
        }
        setPadding(ipsDp(this@showInstallmentPaymentSheet, 18f), ipsDp(this@showInstallmentPaymentSheet, 10f),
            ipsDp(this@showInstallmentPaymentSheet, 18f), ipsDp(this@showInstallmentPaymentSheet, 18f))
    }
    root.addView(android.widget.FrameLayout(this).apply {
        addView(View(this@showInstallmentPaymentSheet).apply {
            background = ipsBackground(Color.rgb(51, 51, 51), 2f, this@showInstallmentPaymentSheet)
        }, android.widget.FrameLayout.LayoutParams(
            ipsDp(this@showInstallmentPaymentSheet, 36f),
            ipsDp(this@showInstallmentPaymentSheet, 3f),
            Gravity.CENTER
        ))
    }, LinearLayout.LayoutParams(-1, ipsDp(this, 20f)))
    fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = this@showInstallmentPaymentSheet.fontText(if (bold) 700 else 400)
            includeFontPadding = false
        }
    root.addView(label("پرداخت قسط ${installment.paidCount + 1} از ${installment.totalCount}", PoolTypography.BODY, Color.rgb(145,145,145)))
    root.addView(label("${installment.provider} · ${installment.title}", PoolTypography.LARGE_TITLE, Color.WHITE, true).apply {
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 12f), 0, ipsDp(this@showInstallmentPaymentSheet, 18f))
    })
    root.addView(label(String.format(Locale.US, "%,d", installment.instAmount), 48f, Color.WHITE).apply {
        typeface = this@showInstallmentPaymentSheet.fontMono()
        gravity = Gravity.RIGHT
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    })
    root.addView(label("تومان", PoolTypography.CARD, Color.WHITE).apply {
        gravity = Gravity.RIGHT
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 4f), 0, ipsDp(this@showInstallmentPaymentSheet, 18f))
    })
    val divider = View(this).apply { setBackgroundColor(Color.rgb(42,42,42)) }
    root.addView(divider, LinearLayout.LayoutParams(-1, ipsDp(this, 1f)))
    fun detail(title: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 12f), 0, ipsDp(this@showInstallmentPaymentSheet, 12f))
        }
        row.addView(label(title, PoolTypography.BODY, Color.rgb(135,135,135)), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(value, PoolTypography.CARD, Color.WHITE))
        root.addView(row)
    }
    detail("سررسید", Jalali.formatIso(installment.firstDueTs).substringBefore(" "))
    detail("باقی‌مانده بعد از پرداخت", "${installment.totalCount - installment.paidCount - 1} قسط")
    root.addView(View(this).apply { setBackgroundColor(Color.rgb(42,42,42)) },
        LinearLayout.LayoutParams(-1, ipsDp(this, 1f)))
    root.addView(label("□  این پرداخت در دفتر تراکنش‌ها ثبت نمی‌شود", PoolTypography.CAPTION, Color.rgb(145,145,145)).apply {
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 16f), 0, ipsDp(this@showInstallmentPaymentSheet, 18f))
    })
    // Swipe right-to-left to confirm; accessibility services can activate directly.
    val swipe = android.widget.FrameLayout(this).apply {
        background = ipsBackground(Color.rgb(27,27,27), 22f, this@showInstallmentPaymentSheet)
        contentDescription = "بکش برای تأیید پرداخت"
        isFocusable = true
    }
    val prompt = label("بکش برای تأیید پرداخت", PoolTypography.CARD, Color.rgb(145,145,145)).apply {
        gravity = Gravity.CENTER
    }
    swipe.addView(prompt, android.widget.FrameLayout.LayoutParams(-1,-1))
    val thumb = label("‹", 32f, Color.BLACK, true).apply {
        gravity = Gravity.CENTER
        background = ipsBackground(Color.WHITE, 17f, this@showInstallmentPaymentSheet)
    }
    val inset = ipsDp(this, 6f)
    swipe.addView(thumb, android.widget.FrameLayout.LayoutParams(ipsDp(this,52f), ipsDp(this,52f), Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply { rightMargin = inset })
    var submitted = false
    fun finishPayment() {
        if (submitted) return
        submitted = true
        if (confirmPayment()) { dialog.dismissSmoothSheet { onPaid() } }
        else { submitted = false; thumb.animate().translationX(0f).setDuration(260L)
                    .setInterpolator(android.view.animation.PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start() }
    }
    swipe.setOnClickListener {
        // Explicit accessibility activation is supported without requiring a drag.
        run {
            val manager = getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            if (manager.isTouchExplorationEnabled) finishPayment()
        }
    }
    var downX = 0f
    swipe.setOnTouchListener { _, event ->
        val distance = (swipe.width - thumb.width - 2 * inset).coerceAtLeast(1).toFloat()
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = event.rawX; true }
            android.view.MotionEvent.ACTION_MOVE -> {
                thumb.translationX = (event.rawX - downX).coerceIn(-distance, 0f); true
            }
            android.view.MotionEvent.ACTION_UP -> {
                if (-thumb.translationX >= distance * 0.8f) finishPayment()
                else thumb.animate().translationX(0f).setDuration(260L)
                    .setInterpolator(android.view.animation.PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start()
                true
            }
            android.view.MotionEvent.ACTION_CANCEL -> { thumb.animate().translationX(0f).setDuration(260L)
                    .setInterpolator(android.view.animation.PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start(); true }
            else -> false
        }
    }
    root.addView(swipe, LinearLayout.LayoutParams(-1, ipsDp(this,64f)))
    root.addView(label("انصراف", PoolTypography.BODY, Color.rgb(145,145,145)).apply {
        gravity = Gravity.CENTER
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 14f), 0, ipsDp(this@showInstallmentPaymentSheet, 6f))
        isClickable = true
        setOnClickListener { dialog.dismissSmoothSheet() }
    })
    root.gestureExclusionView = swipe
    root.onDismissRequest = { dialog.dismissSmoothSheet() }
    dialog.setContentView(root)
    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.65f }
    }
    dialog.showSmoothSheet()
}
