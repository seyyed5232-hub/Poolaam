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
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = GradientDrawable().apply {
            setColor(Color.rgb(17, 17, 17))
            cornerRadii = floatArrayOf(ipsDp(this@showInstallmentPaymentSheet, 28f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 28f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 28f).toFloat(),
                ipsDp(this@showInstallmentPaymentSheet, 28f).toFloat(), 0f, 0f, 0f, 0f)
        }
        setPadding(ipsDp(this@showInstallmentPaymentSheet, 20f), ipsDp(this@showInstallmentPaymentSheet, 8f),
            ipsDp(this@showInstallmentPaymentSheet, 20f), ipsDp(this@showInstallmentPaymentSheet, 18f))
    }
    root.addView(View(this).apply {
        background = ipsBackground(Color.rgb(75, 75, 75), 3f, this@showInstallmentPaymentSheet)
    }, LinearLayout.LayoutParams(ipsDp(this, 40f), ipsDp(this, 4f)).apply {
        gravity = Gravity.CENTER
        bottomMargin = ipsDp(this@showInstallmentPaymentSheet, 28f)
    })
    fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = this@showInstallmentPaymentSheet.fontText(if (bold) 700 else 400)
            includeFontPadding = false
        }
    root.addView(label("پرداخت قسط ${installment.paidCount + 1} از ${installment.totalCount}", 13f, Color.rgb(145,145,145)))
    root.addView(label("${installment.provider} · ${installment.title}", 22f, Color.WHITE, true).apply {
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 12f), 0, ipsDp(this@showInstallmentPaymentSheet, 24f))
    })
    root.addView(label(String.format(Locale.US, "%,d", installment.instAmount), 48f, Color.WHITE).apply {
        typeface = this@showInstallmentPaymentSheet.fontMono()
        gravity = Gravity.RIGHT
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    })
    root.addView(label("تومان", 16f, Color.WHITE).apply {
        gravity = Gravity.RIGHT
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 4f), 0, ipsDp(this@showInstallmentPaymentSheet, 22f))
    })
    val divider = View(this).apply { setBackgroundColor(Color.rgb(42,42,42)) }
    root.addView(divider, LinearLayout.LayoutParams(-1, ipsDp(this, 1f)))
    fun detail(title: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 17f), 0, ipsDp(this@showInstallmentPaymentSheet, 17f))
        }
        row.addView(label(title, 14f, Color.rgb(135,135,135)), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(value, 15f, Color.WHITE))
        root.addView(row)
    }
    detail("سررسید", Jalali.formatIso(installment.firstDueTs).substringBefore(" "))
    detail("باقی‌مانده بعد از پرداخت", "${installment.totalCount - installment.paidCount - 1} قسط")
    root.addView(View(this).apply { setBackgroundColor(Color.rgb(42,42,42)) },
        LinearLayout.LayoutParams(-1, ipsDp(this, 1f)))
    root.addView(label("□  این پرداخت در دفتر تراکنش‌ها ثبت نمی‌شود", 12f, Color.rgb(145,145,145)).apply {
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 18f), 0, ipsDp(this@showInstallmentPaymentSheet, 22f))
    })
    val confirm = label("تأیید پرداخت", 16f, Color.BLACK, true).apply {
        gravity = Gravity.CENTER
        background = ipsBackground(Color.WHITE, 18f, this@showInstallmentPaymentSheet)
        isClickable = true
        isFocusable = true
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 19f), 0, ipsDp(this@showInstallmentPaymentSheet, 19f))
        setOnClickListener {
            if (confirmPayment()) {
                dialog.dismiss()
                onPaid()
            }
        }
    }
    root.addView(confirm, LinearLayout.LayoutParams(-1, -2))
    root.addView(label("انصراف", 14f, Color.rgb(145,145,145)).apply {
        gravity = Gravity.CENTER
        setPadding(0, ipsDp(this@showInstallmentPaymentSheet, 18f), 0, ipsDp(this@showInstallmentPaymentSheet, 8f))
        isClickable = true
        setOnClickListener { dialog.dismiss() }
    })
    dialog.setContentView(root)
    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, (this@showInstallmentPaymentSheet.resources.displayMetrics.heightPixels * 0.88f).toInt())
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.72f }
    }
    dialog.show()
    dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.88f).toInt())
}
