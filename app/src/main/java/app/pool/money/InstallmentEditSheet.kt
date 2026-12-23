package app.pool.money

import android.app.Dialog
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private fun esDp(c: android.content.Context, n: Int) = (n * c.resources.displayMetrics.density + 0.5f).toInt()
private fun esDp(c: android.content.Context, n: Float) = (n * c.resources.displayMetrics.density + 0.5f).toInt() // fractional dp for vector stroke widths
private fun esBg(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }
private fun esText(c: android.content.Context, value: String, size: Float, color: Int, bold: Boolean = false) =
    TextView(c).apply { text=value; textSize=size; setTextColor(color); typeface=try { c.fontText(400) } catch (_: Throwable) { Typeface.create("sans-serif", Typeface.NORMAL) }; includeFontPadding=false; gravity=Gravity.CENTER_VERTICAL }

private fun esNumericText(c: android.content.Context, value: String): CharSequence {
    val result = SpannableString(value)
    val pattern = Regex("[0-9۰-۹٠-٩][0-9۰-۹٠-٩,٬٫]*")
    for (match in pattern.findAll(value)) {
        val span = object : MetricAffectingSpan() {
            override fun updateMeasureState(textPaint: TextPaint) { textPaint.typeface = c.fontMono() }
            override fun updateDrawState(textPaint: TextPaint) { textPaint.typeface = c.fontMono() }
        }
        result.setSpan(span, match.range.first, match.range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return result
}

private class InstallmentGlyph(c: android.content.Context, private val kind: String, private val tint: Int) : View(c) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = tint; style = android.graphics.Paint.Style.STROKE; strokeWidth = esDp(c, 1.25f).toFloat(); strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        canvas.save(); canvas.translate((width - 24*d)/2f, (height - 24*d)/2f); canvas.scale(d,d)
        val path = android.graphics.Path()
        when(kind) {
            "bag" -> { canvas.drawRoundRect(4f,8f,20f,21f,2f,2f,p); path.moveTo(8f,8f); path.cubicTo(8f,1f,16f,1f,16f,8f); canvas.drawPath(path,p) }
            "layers" -> { path.moveTo(12f,3f); path.lineTo(21f,8f); path.lineTo(12f,13f); path.lineTo(3f,8f); path.close(); canvas.drawPath(path,p); path.reset(); path.moveTo(3f,12f); path.lineTo(12f,17f); path.lineTo(21f,12f); canvas.drawPath(path,p); path.reset(); path.moveTo(3f,16f); path.lineTo(12f,21f); path.lineTo(21f,16f); canvas.drawPath(path,p) }
            "check" -> { path.moveTo(3f,12f); path.lineTo(9f,18f); path.lineTo(21f,5f); canvas.drawPath(path,p); canvas.drawLine(3f,5f,6f,8f,p) }
            "calendar" -> { canvas.drawRoundRect(3f,5f,21f,21f,2f,2f,p); canvas.drawLine(3f,9f,21f,9f,p); canvas.drawLine(8f,3f,8f,7f,p); canvas.drawLine(16f,3f,16f,7f,p); canvas.drawPoint(8f,14f,p); canvas.drawPoint(13f,14f,p) }
            "repeat" -> { path.moveTo(4f,8f); path.lineTo(7f,5f); path.lineTo(10f,8f); canvas.drawPath(path,p); canvas.drawLine(7f,5f,7f,13f,p); canvas.drawLine(7f,13f,18f,13f,p); path.reset(); path.moveTo(20f,16f); path.lineTo(17f,19f); path.lineTo(14f,16f); canvas.drawPath(path,p); canvas.drawLine(17f,19f,17f,11f,p); canvas.drawLine(17f,11f,6f,11f,p) }
            "card" -> { canvas.drawRoundRect(2.5f,5f,21.5f,19f,2.5f,2.5f,p); canvas.drawLine(3f,10f,21f,10f,p); canvas.drawLine(7f,15f,11f,15f,p) }
            "bell" -> { path.moveTo(5f,17f); path.quadTo(7f,14f,7f,10f); path.cubicTo(7f,3f,17f,3f,17f,10f); path.quadTo(17f,14f,19f,17f); path.close(); canvas.drawPath(path,p); canvas.drawLine(4f,18f,20f,18f,p); canvas.drawArc(9f,18f,15f,22f,0f,180f,false,p) }
            "message" -> { path.moveTo(4f,4f); path.lineTo(20f,4f); path.lineTo(20f,17f); path.lineTo(10f,17f); path.lineTo(6f,21f); path.lineTo(6f,17f); path.lineTo(4f,17f); path.close(); canvas.drawPath(path,p); canvas.drawLine(8f,9f,16f,9f,p); canvas.drawLine(8f,13f,14f,13f,p) }
            "trash" -> { canvas.drawRoundRect(6f,8f,18f,21f,1.5f,1.5f,p); canvas.drawLine(4f,5f,20f,5f,p); canvas.drawLine(9f,3f,15f,3f,p); canvas.drawLine(10f,11f,10f,18f,p); canvas.drawLine(14f,11f,14f,18f,p) }
            "pencil" -> { path.moveTo(4f,17f); path.lineTo(15.5f,5.5f); path.quadTo(17.5f,3.5f,19.5f,5.5f); path.quadTo(21.5f,7.5f,19.5f,9.5f); path.lineTo(8f,21f); path.lineTo(3f,22f); path.close(); canvas.drawPath(path,p) }
        }
        canvas.restore()
    }
}
private fun esGlyph(c: android.content.Context, kind: String, color: Int, size: Int = 20): View =
    FrameLayout(c).apply {
        background = esBg(NC.CHIP, esDp(c, 10))
        addView(IconView(c).apply {
            this.kind = when(kind) { "bag" -> "basket"; "layers" -> "layers"; "check" -> "check"; "calendar" -> "calendar"; "repeat" -> "repeat"; "bell" -> "bell"; "message" -> "message"; "trash" -> "trash"; else -> kind }
            this.color = color
            boxed = false
        }, FrameLayout.LayoutParams(esDp(c,size),esDp(c,size),Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(esDp(c,40),esDp(c,40))
    }

private fun formatInstallmentHeroAmount(field: EditText) {
    var formatting = false
    field.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) {
            if (formatting) return
            val raw = s?.toString().orEmpty()
            val digits = raw.filter { it in '0'..'9' }
            val formatted = digits.reversed().chunked(3).joinToString(",").reversed()
            if (raw == formatted) return
            val cursor = field.selectionStart.coerceAtLeast(0).coerceAtMost(raw.length)
            val digitsBeforeCursor = raw.take(cursor).count { it in '0'..'9' }
            formatting = true
            field.setText(formatted)
            var newCursor = 0
            var seen = 0
            while (newCursor < formatted.length && seen < digitsBeforeCursor) {
                if (formatted[newCursor] in '0'..'9') seen++
                newCursor++
            }
            field.setSelection(newCursor.coerceIn(0, formatted.length))
            formatting = false
        }
    })
    val initial = field.text.toString()
    val digits = initial.filter { it in '0'..'9' }
    val formatted = digits.reversed().chunked(3).joinToString(",").reversed()
    if (initial != formatted) field.setText(formatted)
}

internal fun MainActivity.showInstallmentEditSheet(
    inst: ExtraDb.Inst? = null,
    initialProvider: String = "",
    initialCategoryId: Long? = null
) {

    val act=this
    val isNew = inst == null
    val initialDueTs = inst?.firstDueTs ?: (Jalali.todayStart() + 5L * 86400000L)
    fun faDigits(value:String):String = value.map { ch ->
        if(ch in '0'..'9') ('۰'.code + (ch-'0')).toChar() else ch
    }.joinToString("")
    fun faDateWithoutYear(ts:Long):String {
        val d=Jalali.fromMillis(ts)
        return faDigits("${d.jd} ${Jalali.monthName(d.jm)}")
    }
    fun faDateWithYear(ts:Long):String = faDigits(Jalali.formatShort(ts))
    val initialDueText = faDateWithYear(initialDueTs)
    var dueTs=initialDueTs
    val dlg=Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val white=ReportTokens.text; val muted=ReportTokens.muted
    val dark=Color.parseColor("#0E0E0E"); val group=ReportTokens.card; val chip=NC.CHIP
    val red=ReportTokens.red
    val sheetBg=GradientDrawable().apply { setColor(dark); cornerRadii=floatArrayOf(esDp(act,22).toFloat(),esDp(act,22).toFloat(),esDp(act,22).toFloat(),esDp(act,22).toFloat(),0f,0f,0f,0f) }
    val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; background=sheetBg; setPadding(esDp(act,18),esDp(act,10),esDp(act,18),esDp(act,18)); clipToOutline=true }
    val handleArea=FrameLayout(this)
    val handle=View(this).apply { background=esBg(ReportTokens.handle,esDp(act,2)) }
    handleArea.addView(handle,FrameLayout.LayoutParams(esDp(act,36),esDp(act,3),Gravity.CENTER))
    root.addView(handleArea,LinearLayout.LayoutParams(-1,esDp(act,20)))

    var provider=inst?.provider ?: initialProvider
    var categoryId=inst?.categoryId ?: initialCategoryId ?: ExtraDb.installmentCategories(act).firstOrNull { it.name.equals(provider, true) }?.id
    var total=inst?.totalCount?.coerceIn(1,36) ?: 1
    var paid=inst?.paidCount?.coerceIn(0,total) ?: 0
    var saved=false
    var remindBefore=inst?.remindBefore ?: true
    var remindDue=inst?.remindDue ?: true
    var remindAfter=inst?.remindAfter ?: true
    var editProgressLabel: TextView? = null
    var paidRowCaption: TextView? = null

    val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false; clipToPadding=false }
    val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,esDp(act,8),0,esDp(act,18)) }
    val header=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val headerText=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val providerTitle=esText(act,if(isNew) "قسط تازه" else inst!!.title,22f,white,true)
    headerText.addView(providerTitle)
    headerText.addView(esText(act,if(isNew) "افزودن قسط جدید" else "ویرایش قسط",12f,muted).apply { setPadding(0,esDp(act,4),0,0) })
    header.addView(headerText,LinearLayout.LayoutParams(-1,-2))
    body.addView(header)

    val amountRow=LinearLayout(act).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL; setPadding(0,esDp(act,18),0,0) }
    val amount=EditText(this).apply {
        setText(inst?.instAmount?.toString() ?: "")
        setTextColor(white)
        setHintTextColor(muted)
        hint=if(isNew) "0" else "مبلغ را وارد کن"
        textSize=PoolTypography.HERO
        typeface=act.fontMono()
        inputType=InputType.TYPE_CLASS_NUMBER
        setSingleLine(true)
        background=null
        gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
        textDirection=View.TEXT_DIRECTION_LTR
        includeFontPadding=true
        minWidth=0
        isFocusable=true
        isFocusableInTouchMode=true
        showSoftInputOnFocus=true
        setPadding(0,esDp(act,3),0,esDp(act,8))
    }
    val currencyText=esText(act,"تومان",13f,muted).apply { gravity=Gravity.CENTER }
    val dateSeparator=esText(act,"·",13f,muted).apply { gravity=Gravity.CENTER }
    val dueDateText=esText(act,faDateWithoutYear(dueTs),13f,muted).apply { gravity=Gravity.CENTER }
    val currencyMetaRow=LinearLayout(act).apply {
        orientation=LinearLayout.HORIZONTAL
        layoutDirection=View.LAYOUT_DIRECTION_LTR
        gravity=Gravity.CENTER_VERTICAL
        // In the edit card, show only the currency beside the amount; the due date
        // remains in its dedicated "سررسید بعدی" row below.
        if(isNew) {
            addView(dueDateText,LinearLayout.LayoutParams(-2,-1))
            addView(dateSeparator,LinearLayout.LayoutParams(-2,-1).apply {
                marginStart=esDp(act,6); marginEnd=esDp(act,6)
            })
        }
        if(isNew) addView(currencyText,LinearLayout.LayoutParams(-2,-1))
    }
    val amountInputArea=LinearLayout(act).apply {
        orientation=LinearLayout.VERTICAL
        gravity=Gravity.CENTER_VERTICAL
        // Width is content-driven so the currency label can sit directly beside the value.
        isClickable=true
        setOnClickListener {
            amount.requestFocus()
            val imm=act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(amount,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }
    // Keep the currency adjacent to the amount, matching the inline HTML composition.
    currencyMetaRow.setPadding(0,0,esDp(act,7),0)
    amount.minWidth=esDp(act,88)
    amountInputArea.minimumWidth=esDp(act,88)
    amountInputArea.addView(amount,LinearLayout.LayoutParams(-2,0,1f))
    // RTL parent: amount is the first (rightmost) child; metadata follows immediately to its left.
    // The metadata row remains LTR so its visual order is date · separator · تومان,
    // leaving تومان directly beside the amount exactly like the new-installment composition.
    amountRow.addView(amountInputArea,LinearLayout.LayoutParams(-2,esDp(act,if(isNew) 64 else 78)))
    if(isNew) amountRow.addView(currencyMetaRow,LinearLayout.LayoutParams(-2,esDp(act,64)))
    // Match actual text baselines rather than relying on bottom gravity or visual offsets.
    amountRow.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
        if (amount.baseline >= 0) {
            // Align تومان, separator and due date to the exact same amount baseline.
            val referenceBaseline=(amount.top+amount.baseline).toFloat()-esDp(act,7)
            listOf(currencyText,dateSeparator,dueDateText).forEach { label ->
                if(label.baseline>=0) label.translationY=referenceBaseline-label.top-label.baseline
            }
        }
    }
    val amountLabel=esText(act,"مبلغ هر قسط",12f,muted).apply {
        setPadding(0,esDp(act,16),0,0)
        if(!isNew) visibility=View.GONE
    }
    body.addView(amountLabel)
    body.addView(amountRow)
    val summaryLabel=esText(act,"",12f,muted).apply { typeface=act.fontText(400); gravity=Gravity.RIGHT }
    val summaryValue=esText(act,"",13f,white).apply { typeface=act.fontMono(); gravity=Gravity.LEFT }
    val summary=LinearLayout(act).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(esDp(act,4),esDp(act,12),esDp(act,4),esDp(act,12)); addView(summaryLabel,LinearLayout.LayoutParams(0,-2,1f)); addView(summaryValue,LinearLayout.LayoutParams(-2,-2)) }
    var updateMonths: () -> Unit = {}
    fun updateProgress() {
        total=total.coerceIn(1,36); paid=paid.coerceIn(0,total)
        val remaining=(total-paid).coerceAtLeast(0)
        val currentAmount=(amount.text.toString().replace(",","").toLongOrNull() ?: (inst?.instAmount ?: 0L)).coerceAtLeast(0L)
        val totalValue=saturatingMultiplyNonNegative(currentAmount,total.toLong())
        val remainingValue=saturatingMultiplyNonNegative(currentAmount,remaining.toLong())
        var lastDue=dueTs
        try { repeat((total-1).coerceAtLeast(0)) { lastDue=advanceInstallmentDue(lastDue,30,inst?.anchorDay ?: 0) } } catch (_: Throwable) { lastDue=dueTs }
        summaryLabel.text=if(isNew) "آخرین قسط · تا "+Jalali.formatShort(lastDue) else "مانده"
        summaryValue.text=esNumericText(act,String.format("%,d",if(isNew) totalValue else remainingValue))
        paidRowCaption?.text="از "+total+" قسط"
        editProgressLabel?.text=faDigits("قسط "+(paid+1).coerceAtMost(total).toString()+" از "+total.toString())
        updateMonths()
    }
    updateProgress()
    amount.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s:CharSequence?, start:Int, count:Int, after:Int) {}
        override fun onTextChanged(s:CharSequence?, start:Int, before:Int, count:Int) {}
        override fun afterTextChanged(s:android.text.Editable?) { updateProgress() }
    })
    formatInstallmentHeroAmount(amount)

    body.addView(esText(act,"سرویس",12f,muted).apply { setPadding(0,esDp(act,16),0,esDp(act,8)) })
    val providerRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val availableCategories=ExtraDb.installmentCategories(act)
    val providerViews=mutableListOf<Pair<ExtraDb.InstallmentCategory,LinearLayout>>()
    fun updateProviders() {
        providerViews.forEach { pair ->
            val selected=categoryId==pair.first.id
            pair.second.background=esBg(if(selected) white else chip,esDp(act,11))
            for(i in 0 until pair.second.childCount) {
                val child=pair.second.getChildAt(i)
                if(child is TextView) child.setTextColor(if(selected) Color.BLACK else white)
            }
        }
    }
    fun addCategoryChip(category: ExtraDb.InstallmentCategory) {
        if(providerViews.any { it.first.id==category.id }) return
        val v=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(esDp(act,9),esDp(act,10),esDp(act,9),esDp(act,10))
            isClickable=true
            isFocusable=true
            addView(esText(act,category.name,14f,white,true).apply { gravity=Gravity.CENTER })
            setOnClickListener {
                categoryId=category.id
                provider=category.name
                updateProviders()
            }
        }
        providerViews.add(category to v)
        providerRow.addView(v,LinearLayout.LayoutParams(-2,esDp(act,44)).apply {
            if(providerViews.size>1) marginStart=esDp(act,8)
        })
    }
    availableCategories.forEach { addCategoryChip(it) }
    val addCategory=esText(act,"＋ دسته جدید",11f,muted).apply {
        gravity=Gravity.CENTER
        setPadding(esDp(act,10),esDp(act,8),esDp(act,10),esDp(act,8))
        isClickable=true
        setOnClickListener {
            act.showNothingInput("دسته‌بندی جدید",hint="نام دسته‌بندی") { raw ->
                val name=raw.trim()
                val newId=ExtraDb.addInstallmentCategory(act,name)
                if(newId>0L) {
                    val category=ExtraDb.installmentCategories(act).firstOrNull { it.id==newId }
                    if(category!=null) {
                        addCategoryChip(category)
                        categoryId=newId
                        provider=category.name
                        updateProviders()
                    }
                    act.toast("دسته‌بندی اضافه شد")
                } else act.toast("نام دسته‌بندی معتبر نیست یا قبلاً وجود دارد")
            }
        }
    }
    providerRow.addView(addCategory,LinearLayout.LayoutParams(-2,esDp(act,40)).apply { marginStart=esDp(act,6) })
    updateProviders()
    val providerScroll=android.widget.HorizontalScrollView(act).apply {
        isHorizontalScrollBarEnabled=false
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        addView(providerRow)
    }
    body.addView(providerScroll)
    body.addView(esText(act,"مدیریت دسته‌ها",11f,muted).apply {
        gravity=Gravity.LEFT
        setPadding(0,esDp(act,8),0,0)
        isClickable=true
        setOnClickListener { act.manageInstallmentCategories() }
    })

    val fields=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; background=esBg(group,esDp(act,18)); setPadding(esDp(act,14),esDp(act,6),esDp(act,14),esDp(act,6)) }
    fun label(s:String, glyph:String):View = esText(act,s,14f,muted)
    fun divider()=fields.addView(View(act).apply { setBackgroundColor(Color.rgb(42,42,42)) },LinearLayout.LayoutParams(-1,esDp(act,1)))
    val titleEdit=EditText(this).apply { setText(inst?.title ?: ""); setTextColor(white); setHintTextColor(muted); textSize=PoolTypography.CARD; typeface=act.fontText(400); hint="مثلاً هدفون"; setSingleLine(true); background=null; gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL; inputType=InputType.TYPE_CLASS_TEXT }
    val titleWrap=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,esDp(act,9),0,esDp(act,9)); addView(label("عنوان خرید","bag"),LinearLayout.LayoutParams(0,-2,1f)); titleEdit.gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL; titleEdit.setPadding(esDp(act,4),0,0,0); addView(titleEdit,LinearLayout.LayoutParams(0,esDp(act,42),1f)) }
    fields.addView(titleWrap); divider()

    val totalVal=esText(act,total.toString(),if(isNew) 18f else 16f,white).apply { gravity=Gravity.CENTER; typeface=act.fontMono() }
    val paidVal=esText(act,paid.toString(),if(isNew) 18f else 16f,white).apply { gravity=Gravity.CENTER; typeface=act.fontMono() }
    fun stepper(value:TextView,minus:()->Unit,plus:()->Unit):View {
        // Compact, high-contrast counter matching the reference sheet rather than the old plain row.
        val row=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER
            background=if(isNew) null else esBg(Color.rgb(25,25,25),esDp(act,13))
            setPadding(0,0,0,0)
        }
        fun btn(t:String,cb:()->Unit)=esText(act,t,if(isNew) 18f else 20f,white).apply {
            gravity=Gravity.CENTER
            // Solid, uniform gray button: no contrasting outline.
            background=esBg(Color.rgb(39,39,39),esDp(act,10))
            isClickable=true
            isFocusable=true
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); cb() }
        }
        row.addView(btn("−",minus),LinearLayout.LayoutParams(esDp(act,if(isNew) 40 else 34),esDp(act,if(isNew) 40 else 34)))
        row.addView(value,LinearLayout.LayoutParams(esDp(act,if(isNew) 30 else 42),esDp(act,if(isNew) 30 else 34)))
        row.addView(btn("+",plus),LinearLayout.LayoutParams(esDp(act,if(isNew) 40 else 34),esDp(act,if(isNew) 40 else 34)))
        return row
    }
    val totalRow=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        addView(label(if(isNew) "تعداد قسط" else "تعداد اقساط","layers"),LinearLayout.LayoutParams(0,-2,1f))
        val totalStepper=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            addView(stepper(totalVal,
                { total=(total-1).coerceAtLeast(1); paid=paid.coerceAtMost(total); totalVal.text=total.toString(); paidVal.text=paid.toString(); updateProgress() },
                { total=(total+1).coerceAtMost(36); totalVal.text=total.toString(); updateProgress() }))
        }
        addView(totalStepper,LinearLayout.LayoutParams(esDp(act,120),-2))
        setPadding(0,esDp(act,14),0,esDp(act,14))
    }
    fields.addView(totalRow); divider()
    val paidRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; addView(label("تعداد اقساط پرداخت‌شده","check"),LinearLayout.LayoutParams(0,-2,1f)); addView(stepper(paidVal,{paid=(paid-1).coerceAtLeast(0);paidVal.text=paid.toString();updateProgress()},{paid=(paid+1).coerceAtMost(total);paidVal.text=paid.toString();updateProgress()})); setPadding(0,esDp(act,10),0,esDp(act,10)) }

    val due=esText(act,initialDueText,14f,white).apply {
        typeface=act.fontText(400)
        gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL
        isClickable=true
        setOnClickListener {
            act.showJalaliDatePicker(dueTs) { selected ->
                dueTs=selected
                text=faDateWithYear(selected)
                updateProgress()
            }
        }
    }
    val dueRow=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        setPadding(0,esDp(act,10),0,esDp(act,10))
        addView(label(if(isNew) "سررسید بعدی" else "سررسید بعدی","calendar"),LinearLayout.LayoutParams(0,-2,1f))
        due.gravity=if(isNew) Gravity.CENTER else Gravity.LEFT or Gravity.TOP
        due.background=GradientDrawable().apply {
            setColor(Color.rgb(25,25,25))
            cornerRadius=esDp(act,12).toFloat()
            setStroke(esDp(act,1),Color.rgb(58,58,58))
        }
        due.setPadding(esDp(act,13),0,esDp(act,13),0)
        if(!isNew) addView(due,LinearLayout.LayoutParams(0,esDp(act,42),1f))
        isClickable=true
        setOnClickListener { due.performClick() }
    }
    val newDueRow=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        setPadding(0,esDp(act,10),0,esDp(act,10))
        addView(esText(act,"اولین سررسید",13f,muted),LinearLayout.LayoutParams(0,-2,1f))
        val dateButton=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            background=GradientDrawable().apply {
                setColor(Color.rgb(39,39,39))
                cornerRadius=esDp(act,14).toFloat()
            }
            setPadding(0,0,0,0)
            // Date button follows the reference: date only.
            if(isNew) addView(due,LinearLayout.LayoutParams(-1,esDp(act,42)))
            isClickable=true
            setOnClickListener { due.performClick() }
        }
        due.background=null
        due.setPadding(0,0,0,0)
        val dateSlot=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_LTR
            addView(dateButton,LinearLayout.LayoutParams(-1,esDp(act,44)))
        }
        addView(dateSlot,LinearLayout.LayoutParams(esDp(act,110),esDp(act,44)))
    }
    fields.addView(dueRow)
    divider()

    if(isNew) {
        fields.background=null
        fields.setPadding(0,0,0,0)
        titleWrap.removeAllViews()
        titleWrap.orientation=LinearLayout.VERTICAL
        titleWrap.setPadding(0,0,0,0)
        titleWrap.addView(esText(act,"چی خریدی؟",13f,muted).apply {
            setPadding(0,0,0,esDp(act,6))
        })
        titleEdit.background=esBg(chip,esDp(act,14))
        titleEdit.setPadding(esDp(act,14),0,esDp(act,14),0)
        titleWrap.addView(titleEdit,LinearLayout.LayoutParams(-1,esDp(act,48)))
        for(index in 0 until fields.childCount) {
            if(index%2==1) fields.getChildAt(index).visibility=View.GONE
        }
        totalRow.setPadding(0,esDp(act,12),0,esDp(act,12))
    }

    // The form hierarchy is assembled below in separate new/edit layouts.

    val monthSection=LinearLayout(act).apply { orientation=LinearLayout.VERTICAL; visibility=if(isNew) View.GONE else View.VISIBLE }
    val monthGrid=android.widget.GridLayout(act).apply { columnCount=3; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    monthSection.addView(monthGrid,LinearLayout.LayoutParams(-1,-2))
    updateMonths = {
        monthGrid.removeAllViews()
        val columns=3
        monthGrid.columnCount=columns
        for(index in 0 until total) {
            var ts=dueTs
            try { repeat(index) { ts=advanceInstallmentDue(ts,30,inst?.anchorDay ?: 0) } }
            catch (_: Throwable) { ts=dueTs + index*30L*86400000L }
            val jd=Jalali.fromMillis(ts)
            val paidMonth=index<paid
            val overdue=!paidMonth && ts<Jalali.todayStart()
            val nextMonth=!paidMonth && !overdue && index==paid
            val cell=LinearLayout(act).apply {
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER
                setPadding(esDp(act,4),esDp(act,6),esDp(act,4),esDp(act,6))
                background=when {
                    paidMonth -> esBg(white,esDp(act,10))
                    overdue -> esBg(Color.rgb(65,12,17),esDp(act,10))
                    nextMonth -> GradientDrawable().apply { setColor(Color.rgb(42,13,16)); cornerRadius=esDp(act,10).toFloat(); setStroke(esDp(act,1),red) }
                    else -> esBg(Color.rgb(24,24,24),esDp(act,10))
                }
            }
            val monthColor=if(paidMonth) Color.BLACK else white
            cell.addView(esText(act,Jalali.monthName(jd.jm),15f,monthColor,true).apply { gravity=Gravity.CENTER })
            val status=when {
                paidMonth -> "✓ پرداخت‌شده"
                overdue -> "! معوق"
                nextMonth -> {
                    val days=((ts-Jalali.todayStart())/86400000L).toInt().coerceAtLeast(0)
                    if(days==0) "امروز" else faDigits("$days روز دیگه")
                }
                else -> "در انتظار"
            }
            cell.addView(esText(act,status,12f,if(paidMonth) Color.BLACK else if(overdue || nextMonth) 0xFFFF8A91.toInt() else muted).apply { gravity=Gravity.CENTER })
            val lp=android.widget.GridLayout.LayoutParams().apply {
                width=0; height=esDp(act,64)
                columnSpec=android.widget.GridLayout.spec(index%columns,1f)
                rowSpec=android.widget.GridLayout.spec(index/columns)
                setMargins(esDp(act,3),esDp(act,3),esDp(act,3),esDp(act,3))
            }
            monthGrid.addView(cell,lp)
        }
    }
    updateMonths()


    val paidTitle=esText(act,"تعداد اقساط پرداخت‌شده",13f,muted).apply { setPadding(esDp(act,4),esDp(act,20),esDp(act,4),esDp(act,8)) }
    body.addView(paidTitle)
    val paidCard=LinearLayout(act).apply { orientation=LinearLayout.VERTICAL; background=esBg(group,esDp(act,18)); setPadding(esDp(act,14),esDp(act,4),esDp(act,14),esDp(act,4)) }
    paidCard.addView(paidRow)
    paidCard.addView(esText(act,"با تغییر این عدد، ماه‌های پرداخت‌شده‌ی بالا هم به‌روز می‌شوند.",11f,muted).apply { setPadding(0,0,0,esDp(act,8)) })
    body.addView(paidCard)

    val reminderTitle=esText(act,"یادآورهای قسط",13f,muted).apply { setPadding(esDp(act,4),esDp(act,20),esDp(act,4),esDp(act,8)) }
    body.addView(reminderTitle)
    val reminders=LinearLayout(act).apply { orientation=LinearLayout.VERTICAL; background=esBg(group,esDp(act,18)); setPadding(esDp(act,14),esDp(act,4),esDp(act,14),esDp(act,4)) }
    fun reminderRow(text:String, glyph:String, initial:Boolean, enabled:Boolean=true, changed:(Boolean)->Unit) {
        var checked=initial
        val row=LinearLayout(act).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,esDp(act,10),0,esDp(act,10)) }
        row.addView(esGlyph(act,glyph,muted,20))
        row.addView(esText(act,text,12f,white),LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=esDp(act,12); marginEnd=esDp(act,8) })
        val switch=FrameLayout(act)
        val track=View(act).apply { background=esBg(if(checked) white else Color.rgb(48,48,48),esDp(act,9)) }
        val knob=View(act).apply { background=esBg(if(checked) Color.BLACK else Color.rgb(130,130,130),esDp(act,6)) }
        val switchW=esDp(act,44); val knobW=esDp(act,18); val inset=esDp(act,4)
        switch.addView(track,FrameLayout.LayoutParams(switchW,esDp(act,26)))
        switch.addView(knob,FrameLayout.LayoutParams(knobW,esDp(act,18),Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin=inset })
        if(checked) knob.translationX=(switchW-knobW-inset-inset).toFloat()
        switch.isClickable=true
        switch.setOnClickListener {
            checked=!checked
            val targetX=if(checked) (switchW-knobW-inset-inset).toFloat() else 0f
            val startX=knob.translationX
            android.animation.ValueAnimator.ofFloat(startX,targetX).apply {
                duration=300L
                interpolator=android.view.animation.PathInterpolator(0.18f,0.88f,0.24f,1f)
                addUpdateListener { a -> knob.translationX=a.animatedValue as Float }
                start()
            }
            val from=if(checked) Color.rgb(48,48,48) else white
            val to=if(checked) white else Color.rgb(48,48,48)
            android.animation.ValueAnimator.ofObject(android.animation.ArgbEvaluator(),from,to).apply {
                duration=300L
                addUpdateListener { a -> track.background=esBg(a.animatedValue as Int,esDp(act,9)) }
                start()
            }
            knob.background=esBg(if(checked) Color.BLACK else Color.rgb(130,130,130),esDp(act,6))
            changed(checked)
        }
        if(!enabled) {
            row.alpha=0.42f
            switch.isClickable=false
            switch.isFocusable=false
        }
        row.addView(switch,LinearLayout.LayoutParams(esDp(act,44),esDp(act,26)))
        reminders.addView(row)
        reminders.addView(View(act).apply { setBackgroundColor(Color.rgb(42,42,42)) },LinearLayout.LayoutParams(-1,esDp(act,1)))
    }
    reminderRow("۳ روز قبل از سررسید","bell",remindBefore){remindBefore=it}
    reminderRow("روز سررسید","bell",remindDue){remindDue=it}
    reminderRow("یک روز بعد، اگر پرداخت نشده","bell",remindAfter){remindAfter=it}
    body.addView(reminders)

    // Rebuild the visible hierarchy to follow the supplied HTML reference.
    body.removeAllViews()
    fields.removeAllViews()
    providerRow.removeView(addCategory)
    if (isNew) {
        // New installment: reference layout, not the edit form's card layout.
        header.removeAllViews()
        headerText.removeAllViews()
        headerText.addView(esText(act,"قسط تازه",22f,white,true).apply {
            gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
            typeface=act.fontText(700)
            paint.isFakeBoldText=true
        })
        header.addView(headerText,LinearLayout.LayoutParams(-1,-2))
        // Every major section uses the same explicit 16dp vertical gap.
        fun addEvenlySpacedSection(view:View) {
            if(body.childCount>0) body.addView(View(act),LinearLayout.LayoutParams(1,esDp(act,16)))
            body.addView(view)
        }
        addEvenlySpacedSection(header)
        amountLabel.textSize=13f
        amountLabel.setTextColor(Color.rgb(190,190,190))
        amountLabel.setPadding(0,0,0,esDp(act,26))
        amount.textSize=44f
        amount.setHintTextColor(Color.rgb(90,90,90))
        amount.typeface=android.graphics.Typeface.create(act.fontMono(),android.graphics.Typeface.BOLD)
        amount.paint.isFakeBoldText=true
        currencyText.textSize=13f
        dateSeparator.textSize=13f
        dueDateText.textSize=13f
        amountRow.setPadding(0,0,0,0)
        amountRow.translationY=0f
        val amountBlock=LinearLayout(act).apply {
            orientation=LinearLayout.VERTICAL
            addView(amountLabel,LinearLayout.LayoutParams(-1,-2))
            addView(amountRow,LinearLayout.LayoutParams(-1,-2))
        }
        addEvenlySpacedSection(amountBlock)
        // Horizontal service chips directly below the amount, without an extra heading.
        addEvenlySpacedSection(providerScroll.apply {
            layoutParams=LinearLayout.LayoutParams(-1,esDp(act,44))
        })
        titleWrap.removeAllViews()
        titleWrap.orientation=LinearLayout.VERTICAL
        titleWrap.gravity=Gravity.RIGHT
        titleWrap.setPadding(0,0,0,0)
        titleWrap.addView(esText(act,"چی خریدی؟",13f,muted).apply {
            gravity=Gravity.RIGHT
            setPadding(0,0,0,esDp(act,6))
        })
        titleEdit.gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
        titleEdit.background=esBg(chip,esDp(act,14))
        titleEdit.setPadding(esDp(act,14),0,esDp(act,14),0)
        titleWrap.addView(titleEdit,LinearLayout.LayoutParams(-1,esDp(act,48)))
        addEvenlySpacedSection(titleWrap)
        fields.removeView(totalRow)
        (totalRow.getChildAt(0) as? TextView)?.setTextColor(white)
        (newDueRow.getChildAt(0) as? TextView)?.setTextColor(white)
        totalRow.background=null
        totalRow.setPadding(0,0,0,0)
        addEvenlySpacedSection(totalRow)
        newDueRow.background=null
        newDueRow.setPadding(0,0,0,0)
        addEvenlySpacedSection(newDueRow)
        summary.background=null
        summary.setPadding(0,esDp(act,12),0,0)
    } else {
        header.removeAllViews()
        headerText.removeAllViews()
        header.addView(esText(act,inst!!.title,22f,white,true).apply {
            typeface=act.fontText(700)
            paint.isFakeBoldText=true
        },LinearLayout.LayoutParams(0,-2,1f))
        body.addView(header)
        val editSubline=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(0,esDp(act,5),0,0)
            addView(esText(act,provider,13f,muted),LinearLayout.LayoutParams(-2,-2))
            addView(esText(act,"·",12f,muted).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(-2,-2).apply {
                marginStart=esDp(act,6)
                marginEnd=esDp(act,6)
            })
            val progress=esText(act,faDigits("قسط "+(paid+1).coerceAtMost(total).toString()+" از "+total.toString()),13f,muted)
            editProgressLabel=progress
            addView(progress)
        }
        body.addView(editSubline)
        body.addView(amountRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=esDp(act,12) })
        due.setOnClickListener {
            act.showJalaliDatePicker(dueTs) { selected ->
                dueTs=selected
                due.text=faDateWithYear(selected)
                dueDateText.text=faDateWithoutYear(selected)
                updateProgress()
            }
        }
        body.addView(monthSection,LinearLayout.LayoutParams(-1,-2).apply { topMargin=esDp(act,4) })
        summary.background=esBg(group,esDp(act,14))
        summary.setPadding(esDp(act,14),esDp(act,13),esDp(act,14),esDp(act,13))
        body.addView(summary,LinearLayout.LayoutParams(-1,-2).apply {
            topMargin=esDp(act,10)
            bottomMargin=esDp(act,2)
        })
        fields.background=esBg(group,esDp(act,18))
        fields.setPadding(esDp(act,14),esDp(act,6),esDp(act,14),esDp(act,6))
        fields.addView(titleWrap); divider()
        val providerValue=esText(act,provider.ifBlank { "انتخاب سرویس" },15f,white).apply { gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL }
        val providerField=LinearLayout(act).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(0,esDp(act,9),0,esDp(act,9))
            addView(esText(act,"سرویس",14f,muted),LinearLayout.LayoutParams(0,-2,1f))
            addView(providerValue,LinearLayout.LayoutParams(0,esDp(act,42),1f))
            addView(esText(act,"‹",22f,white).apply { gravity=Gravity.CENTER },
                LinearLayout.LayoutParams(-2,-2).apply { marginStart=esDp(act,4) })
            isClickable=true
            setOnClickListener {
                val cats=availableCategories
                if(cats.isEmpty()) return@setOnClickListener

                // Match the Report tab account picker: right-aligned label, left selection square,
                // 60dp rows, thin separators, and the same bottom-sheet frame.
                val picker=Dialog(act)
                picker.requestWindowFeature(Window.FEATURE_NO_TITLE)
                val pickerRoot=SwipeDismissSheetLayout(act).apply {
                    orientation=LinearLayout.VERTICAL
                    layoutDirection=View.LAYOUT_DIRECTION_RTL
                    background=GradientDrawable().apply {
                        setColor(ReportTokens.sheetBg)
                        cornerRadii=floatArrayOf(
                            esDp(act,26).toFloat(),esDp(act,26).toFloat(),
                            esDp(act,26).toFloat(),esDp(act,26).toFloat(),
                            0f,0f,0f,0f
                        )
                    }
                    setPadding(esDp(act,20),esDp(act,12),esDp(act,20),esDp(act,30))
                    onDismissRequest={ picker.dismissSmoothSheet() }
                }
                pickerRoot.addView(FrameLayout(act).apply {
                    addView(View(act).apply {
                        background=esBg(Color.parseColor("#444444"),esDp(act,2))
                    },FrameLayout.LayoutParams(esDp(act,32),esDp(act,3),Gravity.CENTER))
                },LinearLayout.LayoutParams(-1,esDp(act,14)))
                pickerRoot.addView(esText(act,"سرویس",PoolTypography.BODY,ReportTokens.muted).apply {
                    typeface=act.fontText(400)
                    layoutDirection=View.LAYOUT_DIRECTION_RTL
                    setPadding(0,esDp(act,10),0,esDp(act,4))
                })

                cats.forEachIndexed { index, category ->
                    val selected=categoryId==category.id
                    val row=LinearLayout(act).apply {
                        orientation=LinearLayout.HORIZONTAL
                        gravity=Gravity.CENTER_VERTICAL
                        layoutDirection=View.LAYOUT_DIRECTION_RTL
                    }
                    row.layoutParams=LinearLayout.LayoutParams(-1,esDp(act,60))
                    row.addView(esText(act,category.name,PoolTypography.TITLE - 2f,
                        if(selected) ReportTokens.text else Color.parseColor("#9A9A9A")).apply {
                        typeface=act.fontText(400)
                        layoutDirection=View.LAYOUT_DIRECTION_RTL
                    },LinearLayout.LayoutParams(0,-2,1f))

                    val indicator=View(act).apply {
                        background=GradientDrawable().apply {
                            setColor(if(selected) ReportTokens.red else Color.TRANSPARENT)
                            setStroke(esDp(act,1),if(selected) ReportTokens.red else Color.parseColor("#555555"))
                        }
                    }
                    row.addView(indicator,LinearLayout.LayoutParams(esDp(act,8),esDp(act,8)).apply {
                        marginStart=esDp(act,12)
                    })
                    row.setOnClickListener {
                        categoryId=category.id
                        provider=category.name
                        providerValue.text=category.name
                        editSubline.getChildAt(0).let { if(it is TextView) it.text=category.name }
                        row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        picker.dismissSmoothSheet()
                    }
                    pickerRoot.addView(row)
                    if(index<cats.lastIndex) {
                        pickerRoot.addView(View(act).apply { setBackgroundColor(Color.parseColor("#1E1E1E")) },
                            LinearLayout.LayoutParams(-1,esDp(act,1)))
                    }
                }
                picker.setContentView(pickerRoot)
                picker.window?.apply {
                    setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                    setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
                    setGravity(Gravity.BOTTOM)
                    addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    attributes=attributes.apply { dimAmount=0.65f }
                }
                picker.setCanceledOnTouchOutside(true)
                picker.showSmoothSheet()
            }
        }
        fields.addView(providerField); divider()
        fields.addView(totalRow); divider()
        fields.addView(dueRow)
        body.addView(fields,LinearLayout.LayoutParams(-1,-2).apply { topMargin=esDp(act,14) })
        body.addView(paidTitle)
        body.addView(paidCard)
        body.addView(reminderTitle)
        body.addView(reminders)
    }
    if(isNew) {
        paidCard.background=null
        paidCard.setPadding(0,0,0,0)
        if(paidCard.childCount>1) paidCard.removeViewAt(1)
        paidTitle.visibility=View.GONE
        paidRow.setPadding(0,esDp(act,16),0,0)
        paidRow.removeAllViews()
        (paidVal.parent as? android.view.ViewGroup)?.removeView(paidVal)
        val paidCaption=LinearLayout(act).apply {
            orientation=LinearLayout.VERTICAL
            addView(esText(act,"تعداد اقساط پرداخت‌شده",14f,white))
            addView(esText(act,"از "+total+" قسط",13f,muted))
        }
        paidRowCaption=paidCaption.getChildAt(1) as TextView
        paidRow.addView(paidCaption,LinearLayout.LayoutParams(0,-2,1f))
        paidRow.addView(stepper(paidVal,{paid=(paid-1).coerceAtLeast(0);paidVal.text=paid.toString();updateProgress()},{paid=(paid+1).coerceAtMost(total);paidVal.text=paid.toString();updateProgress()}))
        reminders.background=null
        reminders.setPadding(0,0,0,0)
        body.addView(paidTitle)
        body.addView(paidCard)
        body.addView(reminderTitle)
        body.addView(reminders)
    }
    scroll.addView(body)
    root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))

    val footer=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,esDp(act,10),0,esDp(act,4)) }
    val save=esText(act,"ذخیره تغییرات",16f,Color.BLACK,true).apply { gravity=Gravity.CENTER; background=esBg(white,esDp(act,15)); typeface=act.fontText(700) }
    val delete=LinearLayout(act).apply {
        orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER; background=esBg(chip,esDp(act,15))
        addView(esGlyph(act,"trash",red,16),LinearLayout.LayoutParams(esDp(act,40),esDp(act,40)))
        addView(esText(act,"حذف قسط",12f,red).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(-2,-2).apply { marginStart=esDp(act,8) })
    }
    save.text = if(isNew) "ثبت قسط" else "ذخیره تغییرات"
    delete.visibility = if(isNew) View.GONE else View.VISIBLE
    footer.addView(save,LinearLayout.LayoutParams(0,esDp(act,54),1f).apply { marginEnd=esDp(act,6) })
    footer.addView(delete,LinearLayout.LayoutParams(0,esDp(act,54),1f).apply { marginStart=esDp(act,6) })
    root.addView(footer)

    fun dirty(): Boolean = if(isNew) {
        provider.isNotBlank() || titleEdit.text.toString().isNotBlank() ||
            amount.text.toString().isNotBlank() || total != 1 || paid != 0 ||
            dueTs != initialDueTs || !remindBefore || !remindDue || !remindAfter ||
            categoryId != initialCategoryId
    } else {
        provider != inst!!.provider || titleEdit.text.toString().trim() != inst!!.title ||
            amount.text.toString().replace(",","").trim().toLongOrNull() != inst!!.instAmount ||
            total != inst!!.totalCount || paid != inst!!.paidCount ||
            dueTs != inst!!.firstDueTs ||
            remindBefore != inst!!.remindBefore || remindDue != inst!!.remindDue ||
            remindAfter != inst!!.remindAfter || categoryId != inst!!.categoryId
    }
    var isDismissing=false
    var sheetShown=false
    fun animateDismiss() {
        if(isDismissing || !sheetShown) return
        isDismissing=true
        val h=root.height.coerceAtLeast(esDp(act,400)).toFloat()
        root.animate().cancel()
        root.animate().translationY(h).alpha(0f).setDuration(300L)
            .setInterpolator(PathInterpolator(0.18f,0.88f,0.24f,1f))
            .withEndAction { dlg.dismiss() }.start()
        ValueAnimator.ofFloat(dlg.window?.attributes?.dimAmount ?: 0.65f,0f).apply {
            duration=300L
            addUpdateListener { a ->
                dlg.window?.let { w ->
                    val lp=w.attributes
                    lp.dimAmount=a.animatedValue as Float
                    w.attributes=lp
                }
            }
            start()
        }
    }
    fun restoreSheet() {
        root.animate().translationY(0f).alpha(1f).setDuration(260L)
            .setInterpolator(PathInterpolator(0.18f,0.88f,0.24f,1f)).start()
        ValueAnimator.ofFloat(dlg.window?.attributes?.dimAmount ?: 0f,0.65f).apply {
            duration=260L
            addUpdateListener { a ->
                dlg.window?.let { w ->
                    val lp=w.attributes
                    lp.dimAmount=a.animatedValue as Float
                    w.attributes=lp
                }
            }
            start()
        }
    }
    fun closeSheet(force:Boolean=false) {
        if(isDismissing) return
        if(!force && dirty() && !saved) {
            act.showNothingConfirm(
                "تغییرات ذخیره نشده",
                message = "اگر خارج شوی، تغییرات انجام‌شده از بین می‌روند.",
                positive = "دور ریختن",
                negative = "ادامه ویرایش",
                onNegative = { restoreSheet() }
            ) { animateDismiss() }
        } else animateDismiss()
    }
    save.setOnClickListener {
        val name=titleEdit.text.toString().trim()
        val amt=amount.text.toString().replace(",","").trim().toLongOrNull() ?: 0L
        val selectedDueTs=dueTs
        if(provider.isBlank() || name.isBlank() || amt<=0L || amt>Long.MAX_VALUE/total.toLong() || total !in 1..36 || paid !in 0..total || selectedDueTs<=0L) {
            toast("اطلاعات قسط کامل یا معتبر نیست"); return@setOnClickListener
        }
        val stored = if(isNew) {
            ExtraDb.addInst(act,provider,name,amt,total,selectedDueTs,30,categoryId,remindBefore,remindDue,remindAfter,paid) > 0L
        } else {
            ExtraDb.updateInst(act,inst!!.id,provider,name,amt,total,paid,selectedDueTs,30,
                inst!!.paymentAccount,remindBefore,remindDue,remindAfter,categoryId)
        }
        if(stored) {
            saved=true
            animateDismiss()
            toast(if(isNew) "قسط جدید اضافه شد" else "تغییرات قسط ذخیره شد")
            refresh(true)
        } else toast(if(isNew) "ثبت قسط انجام نشد" else "ذخیره تغییرات انجام نشد")
    }
    delete.setOnClickListener {
        if(isNew) return@setOnClickListener
        act.showInstallmentDeleteSheet(inst!!) {
            animateDismiss()
            toast("قسط حذف شد")
            refresh(true)
        }
    }

    var downY=0f
    var dragDy=0f
    var velocityTracker:VelocityTracker?=null
    var dragging=false
    val touchSlop=ViewConfiguration.get(act).scaledTouchSlop
    handleArea.setOnTouchListener { v,e ->
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if(isDismissing) return@setOnTouchListener true
                downY=e.rawY
                dragDy=0f
                dragging=false
                velocityTracker=VelocityTracker.obtain().also { it.addMovement(e) }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(e)
                val dy=e.rawY-downY
                if(!dragging && dy>touchSlop) {
                    dragging=true
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                if(dragging && dy>0f) {
                    dragDy=dy
                    val h=root.height.coerceAtLeast(1).toFloat()
                    val progress=(dy/h).coerceIn(0f,1f)
                    root.translationY=dy
                    root.alpha=1f-progress
                    val w=dlg.window
                    if(w!=null) {
                        val lp=w.attributes
                        lp.dimAmount=0.65f*(1f-progress)
                        w.attributes=lp
                    }
                }
                true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(e)
                velocityTracker?.computeCurrentVelocity(1000)
                val velocityY=velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker=null
                if(dragging) {
                    val h=root.height.coerceAtLeast(1).toFloat()
                    val shouldDismiss=dragDy>=h*0.25f || velocityY>900f
                    dragging=false
                    if(shouldDismiss) closeSheet()
                    else {
                        root.animate().translationY(0f).alpha(1f).setDuration(260L)
                            .setInterpolator(PathInterpolator(0.18f,0.88f,0.24f,1f)).start()
                        ValueAnimator.ofFloat(dlg.window?.attributes?.dimAmount ?: 0f,0.65f).apply {
                            duration=260L
                            addUpdateListener { a ->
                                dlg.window?.let { w ->
                                    val lp=w.attributes
                                    lp.dimAmount=a.animatedValue as Float
                                    w.attributes=lp
                                }
                            }
                            start()
                        }
                    }
                    true
                } else true
            }
            else -> true
        }
    }
    dlg.setOnKeyListener { _,key,event ->
        if(key==android.view.KeyEvent.KEYCODE_BACK && event.action==android.view.KeyEvent.ACTION_UP) { closeSheet(); true } else false
    }
    applySpaceMonoDigits(root)
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,(act.resources.displayMetrics.heightPixels*(if(isNew) 0.66f else 0.92f)).toInt())
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=0.65f }
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    dlg.setCancelable(false)
    dlg.show()
    dlg.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,(act.resources.displayMetrics.heightPixels*(if(isNew) 0.66f else 0.92f)).toInt())
    root.post {
        if(!dlg.isShowing) return@post
        if(isNew) {
            // Size the initial sheet to end just after the complete paid-installments row.
            // This keeps the reminder heading and its controls below the initial viewport.
            val desiredHeight = root.paddingTop + scroll.top + paidCard.bottom +
                footer.measuredHeight + root.paddingBottom
            val maxHeight = (act.resources.displayMetrics.heightPixels * 0.90f).toInt()
            val targetHeight = desiredHeight.coerceAtMost(maxHeight).coerceAtLeast(esDp(act,400))
            dlg.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,targetHeight)
        }
        root.post {
        if(!dlg.isShowing) return@post
        sheetShown=true
        val h=root.height.coerceAtLeast(esDp(act,400)).toFloat()
        root.translationY=h
        root.alpha=0f
        dlg.window?.let { w ->
            val lp=w.attributes
            lp.dimAmount=0f
            w.attributes=lp
        }
        root.animate().translationY(0f).alpha(1f).setDuration(360L)
            .setInterpolator(PathInterpolator(0.18f,0.88f,0.24f,1f)).start()
        ValueAnimator.ofFloat(0f,0.65f).apply {
            duration=360L
            addUpdateListener { a ->
                dlg.window?.let { w ->
                    val lp=w.attributes
                    lp.dimAmount=a.animatedValue as Float
                    w.attributes=lp
                }
            }
            start()
        }
        }
    }
}
