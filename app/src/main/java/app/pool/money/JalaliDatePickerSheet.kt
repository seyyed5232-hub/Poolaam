package app.pool.money

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/** Shared Jalali calendar sheet. It only returns a timestamp; storage semantics stay unchanged. */
internal fun MainActivity.showJalaliDatePicker(initialTs: Long, onSelected: (Long) -> Unit) {
    val ctx = this
    val date = Jalali.fromMillis(initialTs)
    var year = date.jy
    var month = date.jm
    var selectedDay = date.jd
    val dialog = object : Dialog(this) {
        override fun cancel() {
            // Outside-tap cancellation should use the same fade/slide exit as the sheet.
            dismissSmoothSheet()
        }
    }
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

    fun dp(v: Float) = (v * resources.displayMetrics.density + .5f).toInt()
    fun rounded(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1f), stroke)
        }
    fun label(value: String, size: Float, color: Int, weight: Int = 400) =
        TextView(ctx).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = ctx.fontText(weight)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

    val root = SwipeDismissSheetLayout(ctx).apply {
        onDismissRequest = { dialog.dismissSmoothSheet() }
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = GradientDrawable().apply {
            setColor(Color.rgb(14,14,14))
            cornerRadii = floatArrayOf(dp(22f).toFloat(),dp(22f).toFloat(),dp(22f).toFloat(),dp(22f).toFloat(),0f,0f,0f,0f)
        }
        setPadding(dp(18f),dp(10f),dp(18f),dp(18f))
    }
    root.addView(View(ctx).apply { background=rounded(Color.rgb(65,65,65),3f) },
        LinearLayout.LayoutParams(dp(36f),dp(3f)).apply { gravity=Gravity.CENTER; bottomMargin=dp(16f) })
    root.addView(label("انتخاب تاریخ",PoolTypography.TITLE.toFloat(),Color.WHITE,600),
        LinearLayout.LayoutParams(-1,dp(34f)))

    val monthHeader = LinearLayout(ctx).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER
        layoutDirection=View.LAYOUT_DIRECTION_LTR
    }
    val calendar = GridLayout(ctx).apply { columnCount=7; layoutDirection=View.LAYOUT_DIRECTION_LTR }
    val dayNames = listOf("ش","ی","د","س","چ","پ","ج")
    val actions = LinearLayout(ctx).apply {
        orientation=LinearLayout.HORIZONTAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
    }
    val monthTitle = label("",16f,Color.WHITE,600)
    var renderCalendar: () -> Unit = {}
    fun navButton(symbol: String, onClick: () -> Unit) = label(symbol,22f,Color.WHITE,500).apply {
        background=rounded(Color.rgb(28,28,28),12f)
        isClickable=true
        setOnClickListener { onClick() }
    }
    val previous = navButton("‹") {
        if (month == 1) { month=12; year-- } else month--
        selectedDay=selectedDay.coerceAtMost(Jalali.daysInMonth(year,month))
        renderCalendar()
    }
    val next = navButton("›") {
        if (month == 12) { month=1; year++ } else month++
        selectedDay=selectedDay.coerceAtMost(Jalali.daysInMonth(year,month))
        renderCalendar()
    }
    monthHeader.addView(previous,LinearLayout.LayoutParams(dp(42f),dp(40f)))
    monthHeader.addView(monthTitle,LinearLayout.LayoutParams(0,dp(40f),1f))
    monthHeader.addView(next,LinearLayout.LayoutParams(dp(42f),dp(40f)))
    root.addView(monthHeader,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12f) })

    val week = LinearLayout(ctx).apply {
        orientation=LinearLayout.HORIZONTAL
        layoutDirection=View.LAYOUT_DIRECTION_LTR
    }
    dayNames.forEach { day ->
        week.addView(label(day,12f,0xFF888888.toInt()),LinearLayout.LayoutParams(0,dp(36f),1f))
    }
    root.addView(week)
    root.addView(calendar,LinearLayout.LayoutParams(-1,-2))

    renderCalendar = {
        monthTitle.text = "${Jalali.monthName(month)}  $year"
        calendar.removeAllViews()
        val firstTs = Jalali.toMillis(year,month,1)
        val cal = Calendar.getInstance().apply { timeInMillis=firstTs }
        // Jalali weeks start on Saturday; Calendar.SATURDAY is 0 in this mapping.
        val offset = cal.get(Calendar.DAY_OF_WEEK) % 7
        val days = Jalali.daysInMonth(year,month)
        val cells = ((offset + days + 6) / 7) * 7
        for (index in 0 until cells) {
            val day = index-offset+1
            val cell = if (day in 1..days) {
                val chosen = day==selectedDay
                label(day.toString(),14f,if(chosen) Color.BLACK else Color.WHITE,if(chosen) 700 else 400).apply {
                    background=if(chosen) rounded(0xFFEDEDED.toInt(),12f) else rounded(Color.TRANSPARENT,12f)
                    isClickable=true
                    contentDescription="روز $day"
                    setOnClickListener { selectedDay=day; renderCalendar() }
                }
            } else label("",14f,Color.TRANSPARENT)
            val lp=GridLayout.LayoutParams().apply {
                width=0; height=dp(42f); columnSpec=GridLayout.spec(index%7,1f)
                rowSpec=GridLayout.spec(index/7)
                setMargins(dp(2f),dp(2f),dp(2f),dp(2f))
            }
            calendar.addView(cell,lp)
        }
    }
    renderCalendar()

    val cancel = label("انصراف",PoolTypography.BODY.toFloat(),Color.WHITE,500).apply {
        background=rounded(Color.rgb(28,28,28),16f)
        isClickable=true
        setOnClickListener { dialog.dismissSmoothSheet() }
    }
    val confirm = label("انتخاب تاریخ",PoolTypography.BODY.toFloat(),Color.BLACK,700).apply {
        background=rounded(0xFFEDEDED.toInt(),16f)
        isClickable=true
        setOnClickListener {
            val ts=Jalali.toMillis(year,month,selectedDay)
            dialog.dismissSmoothSheet { onSelected(ts) }
        }
    }
    actions.addView(confirm,LinearLayout.LayoutParams(0,dp(52f),1.3f).apply { marginEnd=dp(5f) })
    actions.addView(cancel,LinearLayout.LayoutParams(0,dp(52f),1f).apply { marginStart=dp(5f) })
    root.addView(actions,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(14f) })

    dialog.setCanceledOnTouchOutside(true)
    dialog.setOnKeyListener { _, keyCode, event ->
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            dialog.dismissSmoothSheet()
            true
        } else false
    }
    dialog.setContentView(root)
    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=.65f }
    }
    dialog.showSmoothSheet()
    dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
}
