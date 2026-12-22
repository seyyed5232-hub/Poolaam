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
    val muted = Color.rgb(136,136,136)
    val white = Color.rgb(238,238,238)
    val header = LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        gravity=Gravity.CENTER_VERTICAL
    }
    header.addView(label(installment.title,23f,white,true),LinearLayout.LayoutParams(0,-2,1f))
    header.addView(label("پرداخت قسط",13f,muted))
    root.addView(header)
    val moneyRow=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        gravity=Gravity.BOTTOM
        setPadding(0,ipsDp(this@showInstallmentPaymentSheet,22f),0,ipsDp(this@showInstallmentPaymentSheet,4f))
    }
    moneyRow.addView(label(String.format(Locale.US,"%,d",installment.instAmount),46f,white,true).apply {
        typeface=android.graphics.Typeface.create(fontMono(),android.graphics.Typeface.BOLD)
        paint.isFakeBoldText=true
        layoutDirection=View.LAYOUT_DIRECTION_LTR
    })
    moneyRow.addView(label("تومان",14f,muted).apply {
        setPadding(ipsDp(this@showInstallmentPaymentSheet,8f),0,0,ipsDp(this@showInstallmentPaymentSheet,7f))
    })
    root.addView(moneyRow)
    var nextDue=installment.firstDueTs
    try { repeat(installment.paidCount.coerceIn(0,36)) { nextDue=advanceInstallmentDue(nextDue,30,installment.anchorDay) } } catch (_: Throwable) {}
    root.addView(label(installment.provider+" · سررسید "+Jalali.formatShort(nextDue),14f,muted).apply {
        setPadding(0,0,0,ipsDp(this@showInstallmentPaymentSheet,18f))
    })
    val details=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        background=ipsBackground(Color.rgb(22,22,22),24f,this@showInstallmentPaymentSheet)
        setPadding(ipsDp(this@showInstallmentPaymentSheet,18f),ipsDp(this@showInstallmentPaymentSheet,4f),
            ipsDp(this@showInstallmentPaymentSheet,18f),ipsDp(this@showInstallmentPaymentSheet,4f))
    }
    fun detail(title:String,value:String) {
        if(details.childCount>0) details.addView(View(this).apply { setBackgroundColor(Color.rgb(34,34,34)) },
            LinearLayout.LayoutParams(-1,ipsDp(this,1f)))
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(0,ipsDp(this@showInstallmentPaymentSheet,14f),0,ipsDp(this@showInstallmentPaymentSheet,14f))
        }
        row.addView(label(title,14f,muted),LinearLayout.LayoutParams(0,-2,1f))
        row.addView(label(value,15f,white))
        details.addView(row)
    }
    detail("قسط", "${installment.paidCount+1} از ${installment.totalCount}")
    val days=((nextDue-Jalali.todayStart())/86400000L).toInt()
    detail("سررسید",when { days==0 -> "امروز"; days>0 -> "$days روز دیگه"; else -> "${-days} روز معوق" })
    val remaining=saturatingMultiplyNonNegative(installment.instAmount,(installment.totalCount-installment.paidCount-1).coerceAtLeast(0).toLong())
    detail("مانده بعد از پرداخت",String.format(Locale.US,"%,d",remaining))
    root.addView(details)
    root.addView(label("فقط همین قسط پرداخت‌شده علامت می‌خوره و تراکنشی تو دفتر ثبت نمی‌شه.",13f,muted).apply {
        setPadding(0,ipsDp(this@showInstallmentPaymentSheet,12f),0,ipsDp(this@showInstallmentPaymentSheet,16f))
    })
    val actions=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
    }
    var submitted=false
    val confirm=label("تأیید پرداخت",15f,Color.BLACK,true).apply {
        gravity=Gravity.CENTER; background=ipsBackground(white,20f,this@showInstallmentPaymentSheet)
        setOnClickListener {
            if(!submitted) {
                submitted=true
                if(confirmPayment()) dialog.dismissSmoothSheet { onPaid() } else submitted=false
            }
        }
    }
    val cancel=label("انصراف",15f,white).apply {
        gravity=Gravity.CENTER; background=ipsBackground(Color.rgb(26,26,26),20f,this@showInstallmentPaymentSheet)
        setOnClickListener { dialog.dismissSmoothSheet() }
    }
    actions.addView(confirm,LinearLayout.LayoutParams(0,ipsDp(this,56f),1f).apply { marginEnd=ipsDp(this@showInstallmentPaymentSheet,5f) })
    actions.addView(cancel,LinearLayout.LayoutParams(0,ipsDp(this,56f),1f).apply { marginStart=ipsDp(this@showInstallmentPaymentSheet,5f) })
    root.addView(actions)
    root.onDismissRequest = { dialog.dismissSmoothSheet() }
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

internal fun MainActivity.showInstallmentDeleteSheet(inst: ExtraDb.Inst, onDeleted: () -> Unit) {
    val dlg=Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root=SwipeDismissSheetLayout(this).apply {
        orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        background=GradientDrawable().apply {
            setColor(0xFF0E0E0E.toInt())
            val r=ipsDp(this@showInstallmentDeleteSheet,24f).toFloat()
            cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
        }
        setPadding(ipsDp(this@showInstallmentDeleteSheet,18f),ipsDp(this@showInstallmentDeleteSheet,10f),ipsDp(this@showInstallmentDeleteSheet,18f),ipsDp(this@showInstallmentDeleteSheet,18f))
    }
    fun txt(v:String,size:Float,color:Int,weight:Int=400)=TextView(this).apply {
        text=v; textSize=size; setTextColor(color); typeface=fontText(weight); includeFontPadding=false
    }
    root.addView(View(this).apply { background=ipsBackground(0xFF333333.toInt(),2f,this@showInstallmentDeleteSheet) },
        LinearLayout.LayoutParams(ipsDp(this,36f),ipsDp(this,3f)).apply { gravity=Gravity.CENTER; bottomMargin=ipsDp(this@showInstallmentDeleteSheet,22f) })
    val head=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL }
    head.addView(txt(inst.title,23f,Color.WHITE,700),LinearLayout.LayoutParams(0,-2,1f))
    head.addView(txt("حذف قسط",13f,0xFF888888.toInt()))
    root.addView(head)
    val money=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ipsDp(this@showInstallmentDeleteSheet,22f),0,ipsDp(this@showInstallmentDeleteSheet,4f)) }
    val total=saturatingMultiplyNonNegative(inst.instAmount,inst.totalCount.toLong())
    val remaining=saturatingMultiplyNonNegative(inst.instAmount,(inst.totalCount-inst.paidCount).coerceAtLeast(0).toLong())
    money.addView(txt(String.format(Locale.US,"%,d",total),46f,Color.WHITE,700).apply { typeface=fontMono(); paint.isFakeBoldText=true; layoutDirection=View.LAYOUT_DIRECTION_LTR })
    money.addView(txt("تومان",14f,0xFFAAAAAA.toInt()).apply { setPadding(ipsDp(this@showInstallmentDeleteSheet,8f),0,0,0) })
    root.addView(money)
    root.addView(txt(inst.provider+" · "+inst.totalCount+" قسط",14f,0xFF888888.toInt()).apply { setPadding(0,0,0,ipsDp(this@showInstallmentDeleteSheet,18f)) })
    val card=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; background=ipsBackground(0xFF161616.toInt(),24f,this@showInstallmentDeleteSheet)
        setPadding(ipsDp(this@showInstallmentDeleteSheet,18f),ipsDp(this@showInstallmentDeleteSheet,4f),ipsDp(this@showInstallmentDeleteSheet,18f),ipsDp(this@showInstallmentDeleteSheet,4f))
    }
    fun row(label:String,value:String) {
        if(card.childCount>0) card.addView(View(this).apply { setBackgroundColor(0xFF222222.toInt()) },LinearLayout.LayoutParams(-1,ipsDp(this,1f)))
        val line=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ipsDp(this@showInstallmentDeleteSheet,14f),0,ipsDp(this@showInstallmentDeleteSheet,14f)) }
        line.addView(txt(label,14f,0xFF888888.toInt()),LinearLayout.LayoutParams(0,-2,1f))
        line.addView(txt(value,15f,Color.WHITE,500))
        card.addView(line)
    }
    row("پرداخت‌شده",inst.paidCount.toString()+" از "+inst.totalCount)
    row("مانده",String.format(Locale.US,"%,d",remaining))
    root.addView(card)
    root.addView(txt("با حذف، همه‌ی قسط‌ها و یادآورهای این خرید پاک می‌شن و برگشتی نداره.",13f,0xFF888888.toInt()).apply { setPadding(0,ipsDp(this@showInstallmentDeleteSheet,12f),0,ipsDp(this@showInstallmentDeleteSheet,16f)) })
    val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val cancel=txt("انصراف",15f,Color.BLACK,700).apply { gravity=Gravity.CENTER; background=ipsBackground(Color.WHITE,20f,this@showInstallmentDeleteSheet); setOnClickListener { dlg.dismissSmoothSheet() } }
    var busy=false
    val delete=txt("حذف قسط",15f,0xFFFF4752.toInt()).apply {
        gravity=Gravity.CENTER; background=ipsBackground(0xFF1A1A1A.toInt(),20f,this@showInstallmentDeleteSheet)
        setOnClickListener {
            if(!busy) {
                busy=true
                if(ExtraDb.deleteInst(this@showInstallmentDeleteSheet,inst.id)) dlg.dismissSmoothSheet { onDeleted() }
                else { busy=false; toast("حذف قسط انجام نشد") }
            }
        }
    }
    actions.addView(cancel,LinearLayout.LayoutParams(0,ipsDp(this,56f),1f).apply { marginEnd=ipsDp(this@showInstallmentDeleteSheet,5f) })
    actions.addView(delete,LinearLayout.LayoutParams(0,ipsDp(this,56f),1f).apply { marginStart=ipsDp(this@showInstallmentDeleteSheet,5f) })
    root.addView(actions)
    root.onDismissRequest={ dlg.dismissSmoothSheet() }
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=0.65f }
    }
    dlg.showSmoothSheet()
}
