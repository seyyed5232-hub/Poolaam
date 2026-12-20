package app.pool.money

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private fun esDp(c: android.content.Context, n: Int) = (n * c.resources.displayMetrics.density + 0.5f).toInt()
private fun esBg(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }
private fun esText(c: android.content.Context, value: String, size: Float, color: Int, bold: Boolean = false) =
    TextView(c).apply { text=value; textSize=size; setTextColor(color); typeface=Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL); includeFontPadding=false; gravity=Gravity.CENTER_VERTICAL }

internal fun MainActivity.showInstallmentEditSheet(inst: ExtraDb.Inst) {
    val act=this
    val dlg=Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val white=Color.rgb(237,237,237); val muted=Color.rgb(138,138,138)
    val dark=Color.rgb(17,17,17); val group=Color.rgb(23,23,23); val chip=Color.rgb(26,26,26)
    val red=Color.rgb(215,25,33)
    val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setBackgroundColor(dark); setPadding(esDp(act,18),esDp(act,7),esDp(act,18),esDp(act,12)) }
    val handleArea=FrameLayout(this)
    val handle=View(this).apply { background=esBg(Color.rgb(58,58,58),esDp(act,2)) }
    handleArea.addView(handle,FrameLayout.LayoutParams(esDp(act,38),esDp(act,4),Gravity.CENTER))
    root.addView(handleArea,LinearLayout.LayoutParams(-1,esDp(act,26)))

    var provider=inst.provider
    var interval=inst.intervalDays.coerceIn(1,365)
    var total=inst.totalCount.coerceIn(1,36)
    var paid=inst.paidCount.coerceIn(0,total)
    var saved=false

    val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false; clipToPadding=false }
    val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,esDp(act,8),0,esDp(act,18)) }
    val header=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val headerText=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val providerTitle=esText(act,provider,22f,white,true)
    headerText.addView(providerTitle)
    headerText.addView(esText(act,inst.title,13f,muted).apply { setPadding(0,esDp(act,4),0,0) })
    header.addView(headerText,LinearLayout.LayoutParams(0,-2,1f))
    header.addView(esText(act,"ویرایش قسط",13f,muted))
    body.addView(header)

    body.addView(esText(act,"مبلغ هر قسط · تومان",12f,muted).apply { setPadding(0,esDp(act,22),0,esDp(act,4)) })
    val amount=EditText(this).apply { setText(inst.instAmount.toString()); setTextColor(white); setHintTextColor(muted); textSize=30f; typeface=Typeface.create("sans-serif-light",0); inputType=InputType.TYPE_CLASS_NUMBER; setSingleLine(true); background=null; gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL; setPadding(0,0,0,esDp(act,4)) }
    body.addView(amount,LinearLayout.LayoutParams(-1,esDp(act,50)))
    val summary=esText(act,"",12f,muted).apply { typeface=Typeface.MONOSPACE; gravity=Gravity.RIGHT; setPadding(0,esDp(act,5),0,esDp(act,9)) }
    body.addView(summary)
    val progress=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_LTR }
    body.addView(progress,LinearLayout.LayoutParams(-1,esDp(act,5)).apply { bottomMargin=esDp(act,20) })
    fun updateProgress() {
        total=total.coerceIn(1,36); paid=paid.coerceIn(0,total)
        summary.text=paid.toString()+" پرداخت‌شده  ·  "+(total-paid)+" باقی‌مانده از "+total
        progress.removeAllViews()
        for(i in 0 until total) progress.addView(View(act).apply { background=esBg(if(i<paid) white else Color.rgb(38,38,38),esDp(act,2)) },LinearLayout.LayoutParams(0,-1,1f).apply { if(i>0) leftMargin=esDp(act,3) })
    }
    updateProgress()

    body.addView(esText(act,"سرویس / فروشنده",12f,muted).apply { setPadding(0,0,0,esDp(act,8)) })
    val providerRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val providerNames=listOf("اسنپ‌پی","دیجی‌پی","تارا","سایر")
    val providerViews=mutableListOf<Pair<String,TextView>>()
    fun updateProviders() {
        providerViews.forEach { pair ->
            val selected=provider==pair.first || (pair.first=="سایر" && provider !in listOf("اسنپ‌پی","اسنپ پی","دیجی‌پی","دیجی پی","تارا"))
            pair.second.setTextColor(if(selected) Color.BLACK else white)
            pair.second.background=esBg(if(selected) white else chip,esDp(act,11))
        }
    }
    providerNames.forEach { name ->
        val v=esText(act,name,12f,white,true).apply { gravity=Gravity.CENTER; setPadding(esDp(act,8),esDp(act,10),esDp(act,8),esDp(act,10)); setOnClickListener {
            provider=if(name=="سایر") "سایر" else name
            providerTitle.text=provider
            updateProviders()
        } }
        providerViews.add(name to v)
        providerRow.addView(v,LinearLayout.LayoutParams(0,esDp(act,40),1f).apply { if(name!="اسنپ‌پی") marginStart=esDp(act,6) })
    }
    updateProviders()
    body.addView(providerRow)

    val fields=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; background=esBg(group,esDp(act,18)); setPadding(esDp(act,14),esDp(act,6),esDp(act,14),esDp(act,6)) }
    fun label(s:String)=esText(act,s,12f,muted)
    fun divider()=fields.addView(View(act).apply { setBackgroundColor(Color.rgb(42,42,42)) },LinearLayout.LayoutParams(-1,esDp(act,1)))
    val titleEdit=EditText(this).apply { setText(inst.title); setTextColor(white); setHintTextColor(muted); textSize=14f; hint="مثلاً هدفون"; setSingleLine(true); background=null; gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL; inputType=InputType.TYPE_CLASS_TEXT }
    val titleWrap=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,esDp(act,9),0,esDp(act,9)); addView(label("عنوان خرید")); addView(titleEdit,LinearLayout.LayoutParams(-1,esDp(act,38))) }
    fields.addView(titleWrap); divider()

    val totalVal=esText(act,total.toString(),16f,white).apply { gravity=Gravity.CENTER }
    val paidVal=esText(act,paid.toString(),16f,white).apply { gravity=Gravity.CENTER }
    fun stepper(value:TextView,minus:()->Unit,plus:()->Unit):View {
        val row=LinearLayout(act).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
        fun btn(t:String,cb:()->Unit)=esText(act,t,20f,white).apply { gravity=Gravity.CENTER; background=esBg(chip,esDp(act,9)); setOnClickListener { cb() } }
        row.addView(btn("−",minus),LinearLayout.LayoutParams(esDp(act,34),esDp(act,34)))
        row.addView(value,LinearLayout.LayoutParams(esDp(act,42),-1))
        row.addView(btn("+",plus),LinearLayout.LayoutParams(esDp(act,34),esDp(act,34)))
        return row
    }
    val totalRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; addView(label("تعداد کل اقساط"),LinearLayout.LayoutParams(0,-2,1f)); addView(stepper(totalVal,{total=(total-1).coerceAtLeast(1);paid=paid.coerceAtMost(total);totalVal.text=total.toString();paidVal.text=paid.toString();updateProgress()},{total=(total+1).coerceAtMost(36);totalVal.text=total.toString();updateProgress()})); setPadding(0,esDp(act,10),0,esDp(act,10)) }
    fields.addView(totalRow); divider()
    val paidRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; addView(label("اقساط پرداخت‌شده"),LinearLayout.LayoutParams(0,-2,1f)); addView(stepper(paidVal,{paid=(paid-1).coerceAtLeast(0);paidVal.text=paid.toString();updateProgress()},{paid=(paid+1).coerceAtMost(total);paidVal.text=paid.toString();updateProgress()})); setPadding(0,esDp(act,10),0,esDp(act,10)) }
    fields.addView(paidRow); divider()

    val due=EditText(this).apply { setText(Jalali.formatIso(inst.firstDueTs).substringBefore(" ")); setTextColor(white); setHintTextColor(muted); textSize=14f; hint="۱۴۰۵/۰۹/۲۴"; setSingleLine(true); background=null; inputType=InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE; gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL }
    fields.addView(LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,esDp(act,10),0,esDp(act,10)); addView(label("تاریخ سررسید بعدی · شمسی")); addView(due,LinearLayout.LayoutParams(-1,esDp(act,38))) })
    divider()

    val intervalWrap=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,esDp(act,10),0,esDp(act,10)); addView(label("فاصله‌ی اقساط")) }
    val intervalRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val intervalViews=mutableListOf<Pair<Int,TextView>>()
    fun updateIntervals() {
        intervalViews.forEach { p -> val selected=interval==p.first || (p.first==0 && interval !in listOf(7,14,30)); p.second.setTextColor(if(selected) Color.BLACK else white); p.second.background=esBg(if(selected) white else chip,esDp(act,9)) }
    }
    listOf("هفتگی" to 7,"دو هفته" to 14,"ماهانه" to 30,"دلخواه" to 0).forEach { pair ->
        val v=esText(act,pair.first,11f,white).apply { gravity=Gravity.CENTER; setPadding(esDp(act,6),esDp(act,9),esDp(act,6),esDp(act,9)); setOnClickListener {
            if(pair.second==0) {
                val input=EditText(act).apply { inputType=InputType.TYPE_CLASS_NUMBER; setText(interval.toString()) }
                AlertDialog.Builder(act).setTitle("فاصله به روز").setView(input).setPositiveButton("تأیید") { _,_ -> interval=input.text.toString().toIntOrNull()?.coerceIn(1,365) ?: interval; updateIntervals() }.setNegativeButton("انصراف",null).show()
            } else interval=pair.second
            updateIntervals()
        } }
        intervalViews.add(pair.second to v)
        intervalRow.addView(v,LinearLayout.LayoutParams(0,esDp(act,38),1f).apply { if(pair.second!=7) marginStart=esDp(act,5) })
    }
    updateIntervals(); intervalWrap.addView(intervalRow); fields.addView(intervalWrap)
    body.addView(fields,LinearLayout.LayoutParams(-1,-2).apply { topMargin=esDp(act,18) })
    scroll.addView(body)
    root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))

    val footer=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,esDp(act,10),0,esDp(act,4)) }
    val save=esText(act,"ذخیره تغییرات",14f,Color.BLACK,true).apply { gravity=Gravity.CENTER; background=esBg(white,esDp(act,15)) }
    val delete=esText(act,"حذف قسط",14f,red,true).apply { gravity=Gravity.CENTER; background=esBg(chip,esDp(act,15)) }
    footer.addView(save,LinearLayout.LayoutParams(0,esDp(act,50),1f).apply { marginEnd=esDp(act,6) })
    footer.addView(delete,LinearLayout.LayoutParams(0,esDp(act,50),1f).apply { marginStart=esDp(act,6) })
    root.addView(footer)

    fun dirty()=provider!=inst.provider || titleEdit.text.toString().trim()!=inst.title ||
        amount.text.toString().replace(",","").trim().toLongOrNull()!=inst.instAmount ||
        total!=inst.totalCount || paid!=inst.paidCount ||
        due.text.toString().trim()!=Jalali.formatIso(inst.firstDueTs).substringBefore(" ") || interval!=inst.intervalDays
    fun closeSheet(force:Boolean=false) {
        if(!force && dirty() && !saved) AlertDialog.Builder(act).setTitle("تغییرات ذخیره نشده")
            .setMessage("اگر خارج شوی، تغییرات انجام‌شده از بین می‌روند.")
            .setNegativeButton("ادامه ویرایش",null).setPositiveButton("دور ریختن") { _,_ -> dlg.dismiss() }.show()
        else dlg.dismiss()
    }
    save.setOnClickListener {
        val name=titleEdit.text.toString().trim()
        val amt=amount.text.toString().replace(",","").trim().toLongOrNull() ?: 0L
        val dueTs=Jalali.parseIso(due.text.toString().trim())
        if(provider.isBlank() || name.isBlank() || amt<=0L || total !in 1..36 || paid !in 0..total || dueTs==null || interval !in 1..365) {
            toast("اطلاعات قسط کامل یا معتبر نیست"); return@setOnClickListener
        }
        if(ExtraDb.updateInst(act,inst.id,provider,name,amt,total,paid,dueTs,interval)) {
            saved=true; dlg.dismiss(); toast("تغییرات قسط ذخیره شد"); refresh(true)
        } else toast("ذخیره تغییرات انجام نشد")
    }
    delete.setOnClickListener {
        AlertDialog.Builder(act).setTitle("حذف قسط").setMessage("«"+inst.title+"» از فهرست اقساط حذف شود؟ این کار قابل بازگشت نیست.")
            .setNegativeButton("انصراف",null).setPositiveButton("حذف") { _,_ ->
                if(ExtraDb.deleteInst(act,inst.id)) { dlg.dismiss(); toast("قسط حذف شد"); refresh(true) } else toast("حذف قسط انجام نشد")
            }.show()
    }

    var downY=0f
    handleArea.setOnTouchListener { _,e ->
        when(e.action) {
            MotionEvent.ACTION_DOWN -> { downY=e.rawY; true }
            MotionEvent.ACTION_UP -> { if(e.rawY-downY>esDp(act,70)) closeSheet(); true }
            else -> true
        }
    }
    dlg.setOnKeyListener { _,key,event ->
        if(key==android.view.KeyEvent.KEYCODE_BACK && event.action==android.view.KeyEvent.ACTION_UP) { closeSheet(); true } else false
    }
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,(act.resources.displayMetrics.heightPixels*0.92f).toInt())
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=0.60f }
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    dlg.setCancelable(false)
    dlg.show()
    dlg.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,(act.resources.displayMetrics.heightPixels*0.92f).toInt())
}

