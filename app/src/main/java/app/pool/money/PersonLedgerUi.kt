package app.pool.money

import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.Locale

private fun ledgerDp(c: android.content.Context, v: Float): Int =
    (v * c.resources.displayMetrics.density + 0.5f).toInt()

private const val LEDGER_CARD = 0xFF111111.toInt()
private const val LEDGER_MUTED = 0xFF929292.toInt()
private const val LEDGER_RED = 0xFFFF4752.toInt()

private fun ledgerRound(c: android.content.Context, color: Int, radius: Float, stroke: Int = Color.TRANSPARENT) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = ledgerDp(c, radius).toFloat()
        if (stroke != Color.TRANSPARENT) setStroke(ledgerDp(c, 1f), stroke)
    }

private fun ledgerStart(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun ledgerDayNumber(ts: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = ts }
    val utcDate = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.US).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
    }
    return utcDate.timeInMillis / 86400000L
}

private fun ledgerDays(a: Long, b: Long): Int =
    (ledgerDayNumber(b) - ledgerDayNumber(a)).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

private fun ledgerFa(value: Int): String = value.toString().map {
    if (it in '0'..'9') ('۰' + (it - '0')) else it
}.joinToString("")

private fun ledgerDate(ts: Long): String = try { Jalali.formatShort(ts) } catch (_: Throwable) { "—" }


private fun formatPersonLedgerHeroAmount(field: EditText) {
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

private fun ledgerAmount(raw: String): Long {
    val s = raw.map {
        when (it.code) {
            in 0x06F0..0x06F9 -> ('0'.code + it.code - 0x06F0).toChar()
            in 0x0660..0x0669 -> ('0'.code + it.code - 0x0660).toChar()
            else -> it
        }
    }.joinToString("").replace(",", "").replace("٬", "").trim()
    return s.toLongOrNull() ?: 0L
}

private fun MainActivity.ledgerText(value: String, size: Float, color: Int, weight: Int = 400) =
    TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        typeface = fontText(weight); includeFontPadding = false
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

private fun MainActivity.ledgerMoney(value: Long, size: Float, color: Int = Color.WHITE) =
    TextView(this).apply {
        text = String.format(Locale.US, "%,d", value); textSize = size
        setTextColor(color); typeface = fontMono(); includeFontPadding = false
        gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

private class LedgerRuler(context: android.content.Context, private val due: Map<Int, Int>) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val slot = width.toFloat() / 38f
        for (i in 0 until 38) {
            val day = i - 7
            val count = due[day] ?: 0
            val h = when {
                count > 0 -> ledgerDp(context, 34f).toFloat()
                day == 0 -> ledgerDp(context, 30f).toFloat()
                day % 7 == 0 -> ledgerDp(context, 16f).toFloat()
                else -> ledgerDp(context, 9f).toFloat()
            }
            p.color = when {
                count > 0 -> 0xFFE11D2A.toInt()
                day == 0 -> Color.WHITE
                day % 7 == 0 -> 0xFF555555.toInt()
                else -> 0xFF2A2A2A.toInt()
            }
            val x = width - (i + .5f) * slot
            val halfWidth = ledgerDp(context, if (count > 1) (1f + (count - 1).coerceAtMost(4) * .55f) else 1f)
            canvas.drawRoundRect(x - halfWidth, (height-h)/2f,
                x + halfWidth, (height+h)/2f, ledgerDp(context, 2f).toFloat(),
                ledgerDp(context, 2f).toFloat(), p)
        }
    }
}

/** A real date axis: registration on the right, due date when present, and actual settlements. */
private class LedgerTimeline(
    context: android.content.Context,
    private val created: Long,
    private val due: Long?,
    private val settlements: List<ExtraDb.PersonSettlement>
) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val center = h / 2f
        val today = ledgerDayNumber(System.currentTimeMillis())
        val start = ledgerDayNumber(created)
        val dueDay = due?.let { ledgerDayNumber(it) }
        val lastSettlement = settlements.maxOfOrNull { ledgerDayNumber(it.settledAt) }
        val end = maxOf(start + 1L, today, dueDay ?: today, lastSettlement ?: today)
        val span = (end - start).coerceAtLeast(1L).toFloat()
        fun xFor(day: Long): Float =
            w - ((day - start).coerceIn(0L, end - start).toFloat() / span) * w

        val trackHeight = ledgerDp(context, 5f).toFloat()
        val track = android.graphics.RectF(0f, center-trackHeight/2f, w, center+trackHeight/2f)
        p.color = 0xFF292929.toInt()
        canvas.drawRoundRect(track, trackHeight/2f, trackHeight/2f, p)

        val todayX = xFor(today)
        val dueIsPast = dueDay != null && dueDay < today
        val whiteStart = if (dueIsPast) xFor(dueDay!!) else todayX
        p.color = 0xFFBDBDBD.toInt()
        canvas.drawRoundRect(
            android.graphics.RectF(whiteStart, track.top, w, track.bottom),
            trackHeight/2f, trackHeight/2f, p
        )

        if (dueDay != null && dueIsPast) {
            val dueX = xFor(dueDay)
            p.color = LEDGER_RED
            canvas.drawRect(todayX, track.top, dueX, track.bottom, p)
        }

        if (dueDay != null) {
            val dueX = xFor(dueDay)
            p.color = LEDGER_RED
            p.strokeWidth = ledgerDp(context, 2f).toFloat()
            canvas.drawLine(dueX, center-ledgerDp(context, 5f), dueX, center+ledgerDp(context, 5f), p)
        }

        p.color = Color.WHITE
        p.strokeWidth = ledgerDp(context, 1.5f).toFloat()
        canvas.drawLine(todayX, center-ledgerDp(context, 5f), todayX, center+ledgerDp(context, 5f), p)

        settlements.map { ledgerDayNumber(it.settledAt) }.distinct().forEach { day ->
            val x = xFor(day)
            p.color = 0xFF111111.toInt()
            canvas.drawCircle(x, center, ledgerDp(context, 4f).toFloat(), p)
            p.color = Color.WHITE
            canvas.drawCircle(x, center, ledgerDp(context, 2.5f).toFloat(), p)
        }
    }
}


/** Empty state styled to match the animated installment empty state. */
private fun MainActivity.buildPersonLedgerEmptyState(isClaim: Boolean): LinearLayout {
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0,ledgerDp(this@buildPersonLedgerEmptyState,26f),0,0)
    }
    val artwork = FrameLayout(this)
    fun paper(color: Int, stroke: Int) = View(this).apply {
        background = GradientDrawable().apply {
            setColor(color)
            setStroke(ledgerDp(this@buildPersonLedgerEmptyState,1f),stroke)
            cornerRadius = ledgerDp(this@buildPersonLedgerEmptyState,8f).toFloat()
        }
    }
    artwork.addView(paper(0xFF101010.toInt(),0xFF292929.toInt()),
        FrameLayout.LayoutParams(ledgerDp(this,56f),ledgerDp(this,68f),Gravity.CENTER).apply {
            leftMargin=ledgerDp(this@buildPersonLedgerEmptyState,9f)
            topMargin=ledgerDp(this@buildPersonLedgerEmptyState,8f)
        })
    val front = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(ledgerDp(this@buildPersonLedgerEmptyState,12f),ledgerDp(this@buildPersonLedgerEmptyState,13f),ledgerDp(this@buildPersonLedgerEmptyState,12f),0)
        background=ledgerRound(this@buildPersonLedgerEmptyState,0xFF151515.toInt(),8f,0xFF414141.toInt())
    }
    repeat(3) { index ->
        front.addView(View(this).apply {
            background=ledgerRound(this@buildPersonLedgerEmptyState,if(index==0) 0xFF555555.toInt() else 0xFF363636.toInt(),2f)
        },LinearLayout.LayoutParams(ledgerDp(this,if(index==1) 30f else 22f),ledgerDp(this,2f)).apply {
            bottomMargin=ledgerDp(this@buildPersonLedgerEmptyState,8f)
        })
    }
    artwork.addView(front,FrameLayout.LayoutParams(ledgerDp(this,56f),ledgerDp(this,68f),Gravity.CENTER).apply {
        rightMargin=ledgerDp(this@buildPersonLedgerEmptyState,8f)
        bottomMargin=ledgerDp(this@buildPersonLedgerEmptyState,5f)
    })
    val marker = TextView(this).apply {
        text=if(isClaim) "+" else "−"
        textSize=PoolTypography.TITLE
        setTextColor(Color.WHITE)
        typeface=fontMono()
        gravity=Gravity.CENTER
        includeFontPadding=false
        background=GradientDrawable().apply {
            shape=GradientDrawable.OVAL
            setColor(0xFFE5202A.toInt())
            setStroke(ledgerDp(this@buildPersonLedgerEmptyState,2f),0xFF151515.toInt())
        }
        elevation=ledgerDp(this@buildPersonLedgerEmptyState,3f).toFloat()
    }
    artwork.addView(marker,FrameLayout.LayoutParams(ledgerDp(this,28f),ledgerDp(this,28f),Gravity.TOP or Gravity.LEFT).apply {
        leftMargin=ledgerDp(this@buildPersonLedgerEmptyState,70f)
        topMargin=ledgerDp(this@buildPersonLedgerEmptyState,14f)
    })
    root.addView(artwork,LinearLayout.LayoutParams(ledgerDp(this,112f),ledgerDp(this,112f)))

    var pulse: android.animation.ValueAnimator? = null
    root.addOnAttachStateChangeListener(object: View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            if(pulse?.isRunning==true) return
            val animationsOff=try {
                android.provider.Settings.Global.getFloat(contentResolver,android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)==0f
            } catch (_: Throwable) { false }
            if(animationsOff) return
            pulse=android.animation.ValueAnimator.ofFloat(0.88f,1f).apply {
                duration=1100L
                repeatCount=android.animation.ValueAnimator.INFINITE
                repeatMode=android.animation.ValueAnimator.REVERSE
                addUpdateListener {
                    val scale=it.animatedValue as Float
                    marker.scaleX=scale
                    marker.scaleY=scale
                    marker.alpha=0.65f+(scale-0.88f)/0.12f*0.35f
                }
                start()
            }
        }
        override fun onViewDetachedFromWindow(v: View) {
            pulse?.cancel()
            pulse=null
        }
    })

    val headline=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        setPadding(0,ledgerDp(this@buildPersonLedgerEmptyState,18f),0,0)
    }
    fun part(value: String,color: Int)=TextView(this).apply {
        text=value
        setTextColor(color)
        textSize=PoolTypography.TITLE
        typeface=fontText(400)
        gravity=Gravity.CENTER
        includeFontPadding=false
    }
    headline.addView(part("فعلاً خبری از ",0xFFEEEEEE.toInt()))
    headline.addView(part(if(isClaim) "طلب" else "بدهی",0xFFE5202A.toInt()))
    headline.addView(part(" نیست",0xFFEEEEEE.toInt()))
    root.addView(headline)
    root.addView(TextView(this).apply {
        text=if(isClaim) "اولین طلبت رو از همین‌جا اضافه کن." else "اولین بدهی‌ات رو از همین‌جا اضافه کن."
        setTextColor(0xFF777777.toInt())
        textSize=PoolTypography.CAPTION
        typeface=fontText(400)
        gravity=Gravity.CENTER
        textAlignment=View.TEXT_ALIGNMENT_CENTER
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        setPadding(0,ledgerDp(this@buildPersonLedgerEmptyState,8f),0,0)
    })
    root.addView(View(this).apply {
        background=ledgerRound(this@buildPersonLedgerEmptyState,0xFFE5202A.toInt(),2f)
        alpha=0.9f
    },LinearLayout.LayoutParams(ledgerDp(this,24f),ledgerDp(this,2f)).apply {
        topMargin=ledgerDp(this@buildPersonLedgerEmptyState,18f)
    })
    return root
}

internal fun MainActivity.buildDebtClaimSection(target: LinearLayout, isClaim: Boolean, query: String = "") {
    target.removeAllViews()
    target.setPadding(0,0,0,ledgerDp(this,100f))
    val entries = ExtraDb.personEntries(this).filter { it.direction == (if (isClaim) "claim" else "debt") }
    val open = entries.filter { it.remainingAmount > 0L }
    val visible = open.filter { query.isBlank() || it.personName.contains(query.trim(),true) || it.note.contains(query.trim(),true) }
    val total = open.fold(0L) { a,e -> saturatingAdd(a,e.remainingAmount) }
    val people = open.map { it.personId }.distinct().size
    val today = ledgerStart(System.currentTimeMillis())
    val dueDays = open.mapNotNull { e -> e.dueAt?.let { ledgerDays(today,it) }?.takeIf { it in -7..30 } }
        .groupingBy { it }.eachCount()

    val heroBlock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0,ledgerDp(this@buildDebtClaimSection,10f),0,ledgerDp(this@buildDebtClaimSection,15f))
    }
    heroBlock.addView(ledgerText(if (isClaim) "جمع طلب‌هات" else "جمع بدهی‌هات", PoolTypography.BODY,LEDGER_MUTED))
    heroBlock.addView(hero(String.format(Locale.US,"%,d",total),50f,Color.WHITE).apply {
        gravity = Gravity.RIGHT
        setPadding(0,ledgerDp(this@buildDebtClaimSection,3f),0,0)
    })
    heroBlock.addView(ledgerText("تومان · " + ledgerFa(people) + " نفر " + if (isClaim) "بدهکارت" else "طلبکارت", PoolTypography.BODY,LEDGER_MUTED))
    target.addView(heroBlock)

    target.addView(ledgerText("سررسیدها · ۷ روز گذشته تا ۳۰ روز آینده" + if (dueDays.isEmpty()) " · بدون مورد" else " · " + ledgerFa(dueDays.values.sum()) + " مورد", PoolTypography.CAPTION,LEDGER_MUTED).apply {
        setPadding(0,ledgerDp(this@buildDebtClaimSection,9f),0,ledgerDp(this@buildDebtClaimSection,5f))
    })
    target.addView(LedgerRuler(this,dueDays),LinearLayout.LayoutParams(-1,ledgerDp(this,42f)))
    val labels = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
    val future = Calendar.getInstance().apply { timeInMillis=today; add(Calendar.DAY_OF_YEAR,30) }.timeInMillis
    val past = Calendar.getInstance().apply { timeInMillis=today; add(Calendar.DAY_OF_YEAR,-7) }.timeInMillis
    listOf(ledgerDate(future),"امروز",ledgerDate(past)).forEachIndexed { index,s ->
        labels.addView(ledgerText(s, PoolTypography.CAPTION,LEDGER_MUTED).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = if(index==0) Gravity.LEFT else if(index==1) Gravity.CENTER else Gravity.RIGHT
        },LinearLayout.LayoutParams(0,-2,1f))
    }
    labels.post {
        labels.getChildAt(1)?.translationX = labels.width * (30.5f / 38f - 0.5f)
    }
    target.addView(labels,LinearLayout.LayoutParams(-1,-2).apply {
        topMargin=ledgerDp(this@buildDebtClaimSection,3f); bottomMargin=ledgerDp(this@buildDebtClaimSection,17f)
    })

    if (visible.isEmpty()) {
        if (query.isNotBlank()) {
            target.addView(ledgerText("موردی پیدا نشد.", PoolTypography.BODY,LEDGER_MUTED).apply {
                gravity=Gravity.CENTER
                setPadding(0,ledgerDp(this@buildDebtClaimSection,32f),0,ledgerDp(this@buildDebtClaimSection,32f))
            })
        } else if (open.isEmpty()) {
            target.addView(buildPersonLedgerEmptyState(isClaim))
        }
    }
    visible.forEach { e -> target.addView(personEntryCard(e,isClaim,false),LinearLayout.LayoutParams(-1,-2).apply {
        bottomMargin=ledgerDp(this@buildDebtClaimSection,12f)
    }) }

    val debtTotal=ExtraDb.personEntries(this).filter { it.direction=="debt" && it.remainingAmount>0 }.fold(0L){a,e->saturatingAdd(a,e.remainingAmount)}
    val claimTotal=ExtraDb.personEntries(this).filter { it.direction=="claim" && it.remainingAmount>0 }.fold(0L){a,e->saturatingAdd(a,e.remainingAmount)}
    val net=saturatingAdd(claimTotal,-debtTotal)
    val netRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ledgerDp(this@buildDebtClaimSection,18f),0,ledgerDp(this@buildDebtClaimSection,10f)) }
    netRow.addView(ledgerText("خالص (طلب − بدهی)", PoolTypography.CAPTION,LEDGER_MUTED),LinearLayout.LayoutParams(0,-2,1f))
    val magnitude=if(net==Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(net)
    netRow.addView(ledgerMoney(magnitude, PoolTypography.CARD,if(net<0) LEDGER_RED else Color.WHITE).apply {
        text=(if(net>0) "+" else if(net<0) "−" else "")+String.format(Locale.US,"%,d",magnitude)
    })
    target.addView(netRow)
}

private fun MainActivity.personEntryCard(e: ExtraDb.PersonEntry, isClaim: Boolean, settled: Boolean): LinearLayout {
    val late=e.dueAt!=null && ledgerStart(e.dueAt)<ledgerStart(System.currentTimeMillis()) && !settled
    val card=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        background=ledgerRound(this@personEntryCard,if(settled) 0xFF0D0D0D.toInt() else LEDGER_CARD,28f)
        setPadding(ledgerDp(this@personEntryCard,17f),ledgerDp(this@personEntryCard,16f),ledgerDp(this@personEntryCard,17f),ledgerDp(this@personEntryCard,15f))
        setOnClickListener { showPersonEntryDetail(e.id) }
    }
    val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val identity=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    val nameRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    nameRow.addView(View(this).apply { background=GradientDrawable().apply { shape=GradientDrawable.OVAL; setColor(if(settled) 0xFF444444.toInt() else 0xFFE5202A.toInt()) } },
        LinearLayout.LayoutParams(ledgerDp(this,7f),ledgerDp(this,7f)).apply { marginEnd=ledgerDp(this@personEntryCard,7f) })
    nameRow.addView(ledgerText(e.personName, PoolTypography.TITLE,if(settled) LEDGER_MUTED else 0xFFEEEEEE.toInt(),500))
    identity.addView(nameRow)
    if(e.note.isNotBlank()) identity.addView(ledgerText(e.note, PoolTypography.CAPTION,LEDGER_MUTED).apply { setPadding(0,ledgerDp(this@personEntryCard,5f),0,0) })
    top.addView(identity,LinearLayout.LayoutParams(0,-2,1f))
    if(!settled) {
        val edit=FrameLayout(this).apply {
            background=ledgerRound(this@personEntryCard,0xFF1A1A1A.toInt(),14f)
            contentDescription="ویرایش"
            addView(IconView(this@personEntryCard).apply { kind="pencil"; color=Color.WHITE },
                FrameLayout.LayoutParams(ledgerDp(this@personEntryCard,20f),ledgerDp(this@personEntryCard,20f),Gravity.CENTER))
            setOnClickListener { showPersonEntryForm(e.direction=="claim",e) }
        }
        top.addView(edit,LinearLayout.LayoutParams(ledgerDp(this,44f),ledgerDp(this,44f)))
    }
    card.addView(top)
    val amountRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_LTR; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ledgerDp(this@personEntryCard,11f),0,ledgerDp(this@personEntryCard,10f)) }
    amountRow.addView(ledgerMoney(if(settled) e.originalAmount else e.remainingAmount, PoolTypography.LARGE_TITLE,if(settled) LEDGER_MUTED else Color.WHITE).apply { text=(if(isClaim) "+" else "−")+String.format(Locale.US,"%,d",if(settled) e.originalAmount else e.remainingAmount) })
    amountRow.addView(ledgerText("تومان", PoolTypography.CAPTION,LEDGER_MUTED).apply { setPadding(ledgerDp(this@personEntryCard,6f),0,0,0) })
    card.addView(amountRow)
    val settlementHistory = ExtraDb.personSettlements(this,e.id)
    val timelineBlock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(LedgerTimeline(this@personEntryCard,e.createdAt,if(settled) null else e.dueAt,settlementHistory),
            LinearLayout.LayoutParams(-1,ledgerDp(this@personEntryCard,14f)))
        val timelineLabels = LinearLayout(this@personEntryCard).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val leftLabel = if (!settled && e.dueAt != null && ledgerDayNumber(e.dueAt) > ledgerDayNumber(System.currentTimeMillis()))
            "سررسید · " + ledgerDate(e.dueAt)
        else "امروز"
        val settlementLabel = if (settlementHistory.isEmpty()) "" else
            ledgerFa(settlementHistory.size) + if (isClaim) " دریافت" else " پرداخت"
        timelineLabels.addView(ledgerText(leftLabel,PoolTypography.CAPTION,LEDGER_MUTED).apply {
            gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        },LinearLayout.LayoutParams(0,-2,1f))
        timelineLabels.addView(ledgerText(settlementLabel,PoolTypography.CAPTION,LEDGER_MUTED).apply {
            gravity = Gravity.CENTER
        },LinearLayout.LayoutParams(0,-2,1f))
        timelineLabels.addView(ledgerText("ثبت · " + ledgerDate(e.createdAt),PoolTypography.CAPTION,LEDGER_MUTED).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        },LinearLayout.LayoutParams(0,-2,1f))
        addView(timelineLabels,LinearLayout.LayoutParams(-1,-2).apply {
            topMargin = ledgerDp(this@personEntryCard,3f)
        })
    }
    card.addView(timelineBlock,LinearLayout.LayoutParams(-1,-2).apply {
        bottomMargin=ledgerDp(this@personEntryCard,10f)
    })
    val status=when {
        settled -> "تسویه‌شده"
        e.dueAt==null -> "بدون سررسید · "+ledgerFa(ledgerDays(e.createdAt,System.currentTimeMillis()).coerceAtLeast(0))+" روز پیش"
        late -> ledgerFa(ledgerDays(e.dueAt,System.currentTimeMillis()).coerceAtLeast(0))+" روز معوق · سررسید "+ledgerDate(e.dueAt)
        ledgerStart(e.dueAt)==ledgerStart(System.currentTimeMillis()) -> "سررسید امروز"
        else -> "سررسید "+ledgerDate(e.dueAt)+" · "+ledgerFa(ledgerDays(System.currentTimeMillis(),e.dueAt))+" روز دیگه"
    }
    val bottom=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    bottom.addView(ledgerText(status, PoolTypography.CAPTION,if(late) LEDGER_RED else LEDGER_MUTED),LinearLayout.LayoutParams(0,-2,1f))
    if(!settled) bottom.addView(ledgerText(if(isClaim) "دریافت شد" else "پرداخت کردم", PoolTypography.CAPTION,Color.WHITE,500).apply {
        gravity=Gravity.CENTER
        background=ledgerRound(this@personEntryCard,Color.TRANSPARENT,13f,0xFF444444.toInt())
        setPadding(ledgerDp(this@personEntryCard,14f),ledgerDp(this@personEntryCard,15f),ledgerDp(this@personEntryCard,14f),ledgerDp(this@personEntryCard,15f))
        setOnClickListener { confirmPersonSettlement(e.id,e.remainingAmount,isClaim,e.personName) }
    })
    card.addView(bottom)
    return card
}

internal fun MainActivity.showPersonEntryDetail(id: Long) {
    val e=ExtraDb.personEntries(this).firstOrNull { it.id==id } ?: return
    val claim=e.direction=="claim"
    val dlg=Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

    // Keep the transaction-details sheet as the visual reference:
    // near-black surface, top-only rounded corners, centered handle and bottom anchoring.
    val root=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
        background=GradientDrawable().apply {
            shape=GradientDrawable.RECTANGLE
            setColor(0xFF0E0E0E.toInt())
            val r=ledgerDp(this@showPersonEntryDetail,22f).toFloat()
            cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
        }
        setPadding(
            ledgerDp(this@showPersonEntryDetail,18f),
            ledgerDp(this@showPersonEntryDetail,10f),
            ledgerDp(this@showPersonEntryDetail,18f),
            ledgerDp(this@showPersonEntryDetail,18f)
        )
    }

    root.addView(FrameLayout(this).apply {
        addView(View(this@showPersonEntryDetail).apply {
            background=ledgerRound(this@showPersonEntryDetail,0xFF333333.toInt(),2f)
        },FrameLayout.LayoutParams(
            ledgerDp(this@showPersonEntryDetail,36f),
            ledgerDp(this@showPersonEntryDetail,3f),
            Gravity.CENTER
        ))
    },LinearLayout.LayoutParams(-1,ledgerDp(this,20f)))

    val scroll=ScrollView(this).apply {
        isVerticalScrollBarEnabled=false
        clipToPadding=false
    }
    val body=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_RTL
    }
    scroll.addView(body)

    body.addView(ledgerText(e.personName, PoolTypography.TITLE,Color.WHITE,500))
    body.addView(ledgerMoney(e.remainingAmount, PoolTypography.HERO).apply {
        setPadding(0,ledgerDp(this@showPersonEntryDetail,12f),0,0)
    })
    body.addView(ledgerText("تومان · مبلغ اولیه "+Money.fmt(e.originalAmount), PoolTypography.CAPTION,LEDGER_MUTED))
    body.addView(ledgerText("بابت  "+e.note.ifBlank { "—" }, PoolTypography.BODY,0xFFDDDDDD.toInt()).apply {
        setPadding(0,ledgerDp(this@showPersonEntryDetail,18f),0,ledgerDp(this@showPersonEntryDetail,8f))
    })
    body.addView(ledgerText("تاریخ ثبت  "+ledgerDate(e.createdAt), PoolTypography.CAPTION,LEDGER_MUTED))
    body.addView(ledgerText("سررسید  "+(e.dueAt?.let { ledgerDate(it) } ?: "بدون سررسید"), PoolTypography.CAPTION,LEDGER_MUTED).apply {
        setPadding(0,ledgerDp(this@showPersonEntryDetail,8f),0,ledgerDp(this@showPersonEntryDetail,12f))
    })
    body.addView(ledgerText("تاریخچه تسویه", PoolTypography.BODY,Color.WHITE,500).apply {
        setPadding(0,ledgerDp(this@showPersonEntryDetail,8f),0,ledgerDp(this@showPersonEntryDetail,8f))
    })
    val history=ExtraDb.personSettlements(this,e.id)
    if(history.isEmpty()) body.addView(ledgerText("هنوز تسویه‌ای ثبت نشده.", PoolTypography.CAPTION,LEDGER_MUTED))
    history.forEach { h ->
        body.addView(ledgerText(ledgerDate(h.settledAt)+" · "+Money.fmt(h.amount)+" تومان", PoolTypography.CAPTION,LEDGER_MUTED))
    }
    if(e.remainingAmount>0) {
        body.addView(ledgerAction("ویرایش",true) { dlg.dismiss(); showPersonEntryForm(claim,e) })
        body.addView(ledgerAction(if(claim) "دریافت شد" else "پرداخت کردم",false) {
            dlg.dismiss()
            confirmPersonSettlement(e.id,e.remainingAmount,claim,e.personName)
        })
    }
    body.addView(ledgerAction("بستن",false) { dlg.dismiss() })
    root.addView(scroll,LinearLayout.LayoutParams(-1,-2))

    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=.65f; softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
    }
    dlg.setCanceledOnTouchOutside(true)
    dlg.showSmoothSheet()
    root.post {
        val maxHeight=(resources.displayMetrics.heightPixels*.78f).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
        )
        dlg.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,root.measuredHeight.coerceAtMost(maxHeight))
    }
}

private fun MainActivity.ledgerAction(label: String, primary: Boolean, action: () -> Unit)=ledgerText(label, PoolTypography.BODY,if(primary) Color.BLACK else Color.WHITE,500).apply {
    gravity=Gravity.CENTER
    background=ledgerRound(this@ledgerAction,if(primary) Color.WHITE else 0xFF1A1A1A.toInt(),14f)
    setPadding(0,ledgerDp(this@ledgerAction,13f),0,ledgerDp(this@ledgerAction,13f))
    setOnClickListener { action() }
    layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=ledgerDp(this@ledgerAction,8f) }
}

private fun MainActivity.confirmPersonSettlement(id: Long, amount: Long, claim: Boolean, person: String) {
    val e=ExtraDb.personEntries(this).firstOrNull { it.id==id } ?: return
    val dlg=Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root=SwipeDismissSheetLayout(this).apply {
        orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        background=GradientDrawable().apply {
            setColor(0xFF0E0E0E.toInt())
            val r=ledgerDp(this@confirmPersonSettlement,24f).toFloat()
            cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
        }
        setPadding(ledgerDp(this@confirmPersonSettlement,18f),ledgerDp(this@confirmPersonSettlement,10f),ledgerDp(this@confirmPersonSettlement,18f),ledgerDp(this@confirmPersonSettlement,18f))
    }
    root.addView(View(this).apply { background=ledgerRound(this@confirmPersonSettlement,0xFF333333.toInt(),2f) },
        LinearLayout.LayoutParams(ledgerDp(this,36f),ledgerDp(this,3f)).apply { gravity=Gravity.CENTER; bottomMargin=ledgerDp(this@confirmPersonSettlement,22f) })
    val head=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL }
    head.addView(ledgerText(person,23f,Color.WHITE,700),LinearLayout.LayoutParams(0,-2,1f))
    head.addView(ledgerText(if(claim) "دریافت طلب" else "پرداخت بدهی",13f,LEDGER_MUTED))
    root.addView(head)
    val money=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ledgerDp(this@confirmPersonSettlement,22f),0,ledgerDp(this@confirmPersonSettlement,4f)) }
    money.addView(ledgerMoney(amount,46f).apply {
        text=(if(claim) "+" else "−")+String.format(Locale.US,"%,d",amount)
        typeface=android.graphics.Typeface.create(fontMono(),android.graphics.Typeface.BOLD); paint.isFakeBoldText=true
    })
    money.addView(ledgerText("تومان",14f,LEDGER_MUTED).apply { setPadding(ledgerDp(this@confirmPersonSettlement,8f),0,0,0) })
    root.addView(money)
    val late=e.dueAt?.let { ledgerStart(it)<ledgerStart(System.currentTimeMillis()) } ?: false
    val meta=ledgerText(e.note.ifBlank { "بدون توضیح" }+(e.dueAt?.let { " · سررسید "+ledgerDate(it) } ?: "")+(if(late) " · معوق" else ""),14f,if(late) LEDGER_RED else LEDGER_MUTED)
    meta.setPadding(0,0,0,ledgerDp(this,18f)); root.addView(meta)
    val card=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; background=ledgerRound(this@confirmPersonSettlement,0xFF161616.toInt(),24f)
        setPadding(ledgerDp(this@confirmPersonSettlement,18f),ledgerDp(this@confirmPersonSettlement,4f),ledgerDp(this@confirmPersonSettlement,18f),ledgerDp(this@confirmPersonSettlement,4f))
    }
    fun row(label:String,value:String) {
        if(card.childCount>0) card.addView(View(this).apply { setBackgroundColor(0xFF222222.toInt()) },LinearLayout.LayoutParams(-1,ledgerDp(this@confirmPersonSettlement,1f)))
        val line=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,ledgerDp(this@confirmPersonSettlement,14f),0,ledgerDp(this@confirmPersonSettlement,14f)) }
        line.addView(ledgerText(label,14f,LEDGER_MUTED),LinearLayout.LayoutParams(0,-2,1f))
        line.addView(ledgerText(value,15f,Color.WHITE,500)); card.addView(line)
    }
    row("بابت",e.note.ifBlank { "—" })
    row("ثبت‌شده",ledgerDate(e.createdAt))
    row(if(claim) "بعد از دریافت" else "بعد از پرداخت","تسویه می‌شه")
    root.addView(card)
    val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,ledgerDp(this@confirmPersonSettlement,16f),0,0) }
    var busy=false
    val ok=ledgerText(if(claim) "دریافت شد" else "پرداخت شد",15f,Color.BLACK,700).apply {
        gravity=Gravity.CENTER; background=ledgerRound(this@confirmPersonSettlement,Color.WHITE,20f)
        setOnClickListener {
            if(!busy) {
                busy=true
                if(ExtraDb.settlePersonEntry(this@confirmPersonSettlement,id,amount)==0L) dlg.dismissSmoothSheet { toast("تسویه ثبت شد"); refresh(true) }
                else { busy=false; toast("ثبت تسویه انجام نشد") }
            }
        }
    }
    val cancel=ledgerText("انصراف",15f,Color.WHITE).apply {
        gravity=Gravity.CENTER; background=ledgerRound(this@confirmPersonSettlement,0xFF1A1A1A.toInt(),20f)
        setOnClickListener { dlg.dismissSmoothSheet() }
    }
    actions.addView(ok,LinearLayout.LayoutParams(0,ledgerDp(this,56f),1f).apply { marginEnd=ledgerDp(this@confirmPersonSettlement,5f) })
    actions.addView(cancel,LinearLayout.LayoutParams(0,ledgerDp(this,56f),1f).apply { marginStart=ledgerDp(this@confirmPersonSettlement,5f) })
    root.addView(actions); root.onDismissRequest={ dlg.dismissSmoothSheet() }
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=.65f }
    }
    dlg.showSmoothSheet()
}

private fun MainActivity.showPersonEntryForm(claim: Boolean, entry: ExtraDb.PersonEntry? = null) {
    val ctx = this
    var isClaim = claim
    var selectedPersonId: Long? = entry?.personId
    var personPrompt: TextView? = null
    var saveButton: TextView? = null
    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = GradientDrawable().apply {
            setColor(0xFF0E0E0E.toInt())
            cornerRadii = floatArrayOf(ledgerDp(ctx,22f).toFloat(),
                ledgerDp(ctx,22f).toFloat(),
                ledgerDp(ctx,22f).toFloat(),
                ledgerDp(ctx,22f).toFloat(),0f,0f,0f,0f)
        }
        setPadding(ledgerDp(ctx,18f),ledgerDp(ctx,10f),
            ledgerDp(ctx,18f),ledgerDp(ctx,18f))
    }
    root.addView(View(this).apply { background=ledgerRound(ctx,0xFF555555.toInt(),4f) },
        LinearLayout.LayoutParams(ledgerDp(ctx,36f),ledgerDp(ctx,3f)).apply {
            gravity=Gravity.CENTER; bottomMargin=ledgerDp(ctx,12f)
        })
    val scroll=ScrollView(this)
    val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
    scroll.addView(body)
    val header=LinearLayout(ctx).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; gravity=Gravity.CENTER_VERTICAL }
    header.addView(ledgerText(entry?.personName ?: "مورد جدید",23f,Color.WHITE,700),LinearLayout.LayoutParams(0,-2,1f))
    header.addView(ledgerText(if(entry==null) "ثبت بدهی / طلب" else if(claim) "طلب" else "بدهی",13f,LEDGER_MUTED))
    body.addView(header)

    val switch=LinearLayout(this).apply {
        orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        background=ledgerRound(ctx,0xFF1A1A1A.toInt(),20f)
        setPadding(ledgerDp(ctx,4f),ledgerDp(ctx,4f),
            ledgerDp(ctx,4f),ledgerDp(ctx,4f))
    }
    val debt=ledgerText("بدهی", PoolTypography.BODY,Color.WHITE,500).apply { gravity=Gravity.CENTER }
    val claimView=ledgerText("طلب", PoolTypography.BODY,Color.WHITE,500).apply { gravity=Gravity.CENTER }
    fun paintSwitch() {
        debt.background=ledgerRound(ctx,if(!isClaim) Color.WHITE else Color.TRANSPARENT,16f)
        claimView.background=ledgerRound(ctx,if(isClaim) Color.WHITE else Color.TRANSPARENT,16f)
        debt.setTextColor(if(!isClaim) Color.BLACK else LEDGER_MUTED)
        claimView.setTextColor(if(isClaim) Color.BLACK else LEDGER_MUTED)
    }
    fun selectPersonDirection(nextClaim: Boolean) {
        if (isClaim == nextClaim) return
        isClaim = nextClaim
        paintSwitch()
        val ease = android.view.animation.PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
        listOf(debt, claimView).forEach { button ->
            button.animate().cancel()
            button.alpha = 1f
            button.scaleX = 1f
            button.scaleY = 1f
        }
        val selected = if (isClaim) claimView else debt
        selected.alpha = 0.78f
        selected.scaleX = 0.98f
        selected.scaleY = 0.98f
        selected.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(380L).setInterpolator(ease).start()
        personPrompt?.let { prompt ->
            prompt.animate().cancel()
            prompt.text = if (isClaim) "کی بدهکاره؟" else "به کی بدهکاری؟"
            prompt.alpha = 0f
            prompt.translationY = ledgerDp(ctx, 4f).toFloat()
            prompt.animate().alpha(1f).translationY(0f)
                .setDuration(440L).setInterpolator(ease).start()
        }
        saveButton?.text = if (isClaim) "ثبت طلب" else "ثبت بدهی"
    }
    debt.setOnClickListener { selectPersonDirection(false) }
    claimView.setOnClickListener { selectPersonDirection(true) }
    switch.addView(debt,LinearLayout.LayoutParams(0,ledgerDp(ctx,42f),1f))
    switch.addView(claimView,LinearLayout.LayoutParams(0,ledgerDp(ctx,42f),1f))

    paintSwitch()

    fun editField(hintText:String, initial:String="", numeric:Boolean=false): EditText =
        EditText(this).apply {
            hint=hintText; setHintTextColor(0xFF666666.toInt()); setTextColor(Color.WHITE)
            textSize=if(numeric) 30f else 14f
            typeface=if(numeric) hero("0", PoolTypography.FEATURE,Color.WHITE).typeface else fontText(400)
            inputType=if(numeric) android.text.InputType.TYPE_CLASS_NUMBER else android.text.InputType.TYPE_CLASS_TEXT
            setSingleLine(true); gravity=Gravity.RIGHT
            background=ledgerRound(ctx,0xFF181818.toInt(),14f)
            setPadding(ledgerDp(ctx,14f),ledgerDp(ctx,12f),
                ledgerDp(ctx,14f),ledgerDp(ctx,12f))
            setText(initial)
        }

    val amount=editField("مبلغ به تومان",entry?.originalAmount?.toString().orEmpty(),true)
    amount.background=null
    amount.setPadding(0,0,0,0)
    amount.textSize=46f
    amount.typeface=android.graphics.Typeface.create(fontMono(),android.graphics.Typeface.BOLD)
    amount.paint.isFakeBoldText=true
    amount.hint="0"
    // Keep the amount compact and right-aligned; the currency sits immediately to its left.
    amount.gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    amount.textDirection=View.TEXT_DIRECTION_LTR
    amount.minWidth=0
    val moneyRow=LinearLayout(ctx).apply {
        orientation=LinearLayout.HORIZONTAL
        layoutDirection=View.LAYOUT_DIRECTION_LTR
        gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    }
    moneyRow.addView(ledgerText("تومان",14f,LEDGER_MUTED),LinearLayout.LayoutParams(-2,-2).apply {
        marginEnd=ledgerDp(ctx,7f)
    })
    moneyRow.addView(amount,LinearLayout.LayoutParams(-2,ledgerDp(ctx,64f)))
    body.addView(moneyRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ledgerDp(ctx,16f) })
    formatPersonLedgerHeroAmount(amount)
    if(entry==null) body.addView(ledgerText("مبلغ",13f,LEDGER_MUTED))
    else body.addView(ledgerText("ثبت "+ledgerDate(entry.createdAt),13f,LEDGER_MUTED))
    body.addView(switch,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ledgerDp(ctx,14f); bottomMargin=ledgerDp(ctx,12f) })

    personPrompt=ledgerText(if(isClaim) "کی بدهکاره؟" else "به کی بدهکاری؟", PoolTypography.BODY,Color.WHITE,500).apply {
        setPadding(0,ledgerDp(ctx,12f),0,ledgerDp(ctx,6f))
    }
    val fields=LinearLayout(ctx).apply {
        orientation=LinearLayout.VERTICAL
        background=ledgerRound(ctx,0xFF161616.toInt(),24f)
        setPadding(ledgerDp(ctx,18f),0,ledgerDp(ctx,18f),0)
    }
    fun fieldRow(caption:TextView, value:View):LinearLayout = LinearLayout(ctx).apply {
        orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=ledgerDp(ctx,48f)
        addView(caption,LinearLayout.LayoutParams(0,-2,1f))
        // Values occupy the left column and stay left-aligned even after editing.
        if (value is TextView) {
            value.gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
            value.textDirection = View.TEXT_DIRECTION_RTL
        }
        addView(value,LinearLayout.LayoutParams(0,-2,1.3f))
    }
    fun fieldDivider() { fields.addView(View(ctx).apply { setBackgroundColor(0xFF222222.toInt()) },LinearLayout.LayoutParams(-1,ledgerDp(ctx,1f))) }
    val person=editField("نام شخص",entry?.personName.orEmpty())
    person.visibility=View.GONE
    val personValue=ledgerText(entry?.personName ?: "انتخاب شخص ‹",15f,if(entry==null) LEDGER_MUTED else Color.WHITE,500)
    personPrompt=ledgerText(if(isClaim) "کی بدهکاره؟" else "به کی بدهکاری؟",14f,LEDGER_MUTED)
    val personRow=fieldRow(personPrompt!!,personValue)
    fun choosePerson() {
        val picker=Dialog(ctx)
        picker.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel=SwipeDismissSheetLayout(ctx).apply {
            orientation=LinearLayout.VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            background=GradientDrawable().apply {
                setColor(0xFF121212.toInt())
                val rad=ledgerDp(ctx,26f).toFloat()
                cornerRadii=floatArrayOf(rad,rad,rad,rad,0f,0f,0f,0f)
            }
            setPadding(ledgerDp(ctx,20f),ledgerDp(ctx,12f),ledgerDp(ctx,20f),ledgerDp(ctx,30f))
            onDismissRequest={ picker.dismissSmoothSheet() }
        }
        panel.addView(FrameLayout(ctx).apply {
            addView(View(ctx).apply {
                background=ledgerRound(ctx,0xFF444444.toInt(),2f)
            },FrameLayout.LayoutParams(ledgerDp(ctx,32f),ledgerDp(ctx,3f),Gravity.CENTER))
        },LinearLayout.LayoutParams(-1,ledgerDp(ctx,14f)))
        panel.addView(ledgerText("شخص",PoolTypography.BODY,LEDGER_MUTED).apply {
            typeface=fontText(400)
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(0,ledgerDp(ctx,10f),0,ledgerDp(ctx,4f))
        })
        val list=LinearLayout(ctx).apply {
            orientation=LinearLayout.VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
        }
        val sc=ScrollView(ctx).apply {
            isFillViewport=false
            clipToPadding=false
            addView(list)
        }
        fun pick(name:String,id:Long?) {
            person.setText(name); selectedPersonId=id; personValue.text=name+" ‹"
            personValue.setTextColor(Color.WHITE); picker.dismissSmoothSheet()
        }
        val people=ExtraDb.people(ctx)
        people.forEachIndexed { index, personItem ->
            val selected=selectedPersonId==personItem.id
            val row=LinearLayout(ctx).apply {
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                layoutDirection=View.LAYOUT_DIRECTION_RTL
                addView(ledgerText(personItem.name,PoolTypography.TITLE-2f,
                    if(selected) Color.WHITE else LEDGER_MUTED).apply {
                    typeface=fontText(400)
                    layoutDirection=View.LAYOUT_DIRECTION_RTL
                },LinearLayout.LayoutParams(0,ledgerDp(ctx,60f),1f))
                addView(View(ctx).apply {
                    background=GradientDrawable().apply {
                        setColor(if(selected) LEDGER_RED else Color.TRANSPARENT)
                        setStroke(ledgerDp(ctx,1f),if(selected) LEDGER_RED else 0xFF555555.toInt())
                        cornerRadius=ledgerDp(ctx,1f).toFloat()
                    }
                },LinearLayout.LayoutParams(ledgerDp(ctx,8f),ledgerDp(ctx,8f)).apply {
                    marginStart=ledgerDp(ctx,12f)
                })
                setOnClickListener {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    pick(personItem.name,personItem.id)
                }
            }
            list.addView(row)
            if(index<people.lastIndex) {
                list.addView(View(ctx).apply { setBackgroundColor(0xFF1E1E1E.toInt()) },
                    LinearLayout.LayoutParams(-1,ledgerDp(ctx,1f)))
            }
        }
        val addPersonRow=LinearLayout(ctx).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            addView(ledgerText("شخص جدید",PoolTypography.TITLE-2f,Color.WHITE,500).apply {
                typeface=fontText(400)
            },LinearLayout.LayoutParams(0,ledgerDp(ctx,60f),1f))
            addView(ledgerText("+",20f,Color.WHITE,400),LinearLayout.LayoutParams(-2,-2))
            setOnClickListener {
                picker.dismissSmoothSheet {
                    showNothingInput("شخص جدید",hint="نام شخص",positiveLabel="انتخاب") { raw ->
                        val name=raw.trim()
                        if(name.isNotBlank()) {
                            val found=ExtraDb.people(ctx).firstOrNull { it.name.equals(name,true) }
                            person.setText(found?.name ?: name); selectedPersonId=found?.id
                            personValue.text=(found?.name ?: name)+" ‹"; personValue.setTextColor(Color.WHITE)
                        }
                    }
                }
            }
        }
        list.addView(addPersonRow)
        panel.addView(sc,LinearLayout.LayoutParams(-1,-2))
        picker.setContentView(panel)
        picker.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { dimAmount=.65f }
        }
        picker.setCanceledOnTouchOutside(true)
        picker.showSmoothSheet()
    }
    personRow.setOnClickListener { choosePerson() }
    fields.addView(personRow); fieldDivider()
    body.addView(person,LinearLayout.LayoutParams(0,0))
    val note=editField("مثلاً سهم کرایه ویلا",entry?.note.orEmpty()).apply {
        background=null; setPadding(0,0,0,0); textSize=15f
    }
    fields.addView(fieldRow(ledgerText("بابت",14f,LEDGER_MUTED),note)); fieldDivider()
    var due:Long?=entry?.dueAt
    val dueButton=ledgerText(due?.let { ledgerDate(it) } ?: "اختیاری",15f,LEDGER_MUTED).apply {
        setOnClickListener {
            showJalaliDatePicker(due ?: System.currentTimeMillis()) { ts ->
                due=ts; text=ledgerDate(ts); setTextColor(Color.WHITE)
            }
        }
    }
    val dueRow=fieldRow(ledgerText("سررسید",14f,LEDGER_MUTED),dueButton)
    fields.addView(dueRow)
    body.addView(fields,LinearLayout.LayoutParams(-1,-2))
    if(entry!=null) body.addView(ledgerText("پاک کردن سررسید",12f,LEDGER_MUTED).apply {
        setOnClickListener { due=null; dueButton.text="اختیاری" }
    })
    val save=ledgerText(if(isClaim) "ثبت طلب" else "ثبت بدهی", PoolTypography.BODY,Color.BLACK,600).apply {
        gravity=Gravity.CENTER; background=ledgerRound(ctx,Color.WHITE,16f)
        setPadding(0,ledgerDp(ctx,15f),0,ledgerDp(ctx,15f))
        setOnClickListener {
            val name=person.text.toString().trim()
            val amountValue=ledgerAmount(amount.text.toString())
            when {
                name.isBlank() -> toast("نام شخص را وارد کن")
                amountValue<=0L -> toast("مبلغ باید بیشتر از صفر باشد")
                entry==null -> {
                    val chosenId=selectedPersonId?.takeIf { id -> ExtraDb.people(ctx).firstOrNull { it.id==id }?.name?.equals(name,true)==true }
                    val id=ExtraDb.addPersonEntry(ctx,chosenId,name,if(isClaim) "claim" else "debt",amountValue,due,note.text.toString())
                    if(id>0L) { dlg.dismiss(); toast("ثبت شد"); refresh(true) } else toast("ثبت انجام نشد")
                }
                else -> {
                    val chosenId=selectedPersonId?.takeIf { id -> ExtraDb.people(ctx).firstOrNull { it.id==id }?.name?.equals(name,true)==true } ?: if(entry.personName.equals(name,true)) entry.personId else null
                    val ok=ExtraDb.updatePersonEntry(ctx,entry.id,chosenId,name,amountValue,due,note.text.toString(),if(isClaim) "claim" else "debt")
                    if(ok) { dlg.dismiss(); toast("تغییرات ذخیره شد"); refresh(true) }
                    else toast("مبلغ جدید نمی‌تواند از مجموع تسویه‌های قبلی کمتر باشد")
                }
            }
        }
    }
    saveButton=save

    val deleteAction=if(entry!=null) ledgerText("حذف مورد", 15f,LEDGER_RED).apply {
        gravity=Gravity.CENTER; setPadding(0,ledgerDp(ctx,16f),0,ledgerDp(ctx,8f))
        setOnClickListener {
            showNothingConfirm("حذف مورد","این مورد و تاریخچه تسویه‌های آن برای همیشه حذف می‌شوند. ادامه می‌دهی؟",
                positive="حذف",negative="انصراف") {
                if(ExtraDb.deletePersonEntry(ctx,entry.id)) { dlg.dismiss(); toast("مورد حذف شد"); refresh(true) }
                else toast("حذف انجام نشد")
            }
        }
    } else null
    root.addView(scroll,LinearLayout.LayoutParams(-1,-2))
    val footer=LinearLayout(ctx).apply { orientation=LinearLayout.HORIZONTAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,ledgerDp(ctx,14f),0,0) }
    footer.addView(save,LinearLayout.LayoutParams(0,ledgerDp(ctx,54f),1.5f).apply { if(deleteAction!=null) marginEnd=ledgerDp(ctx,10f) })
    if(deleteAction!=null) { deleteAction.background=ledgerRound(ctx,0xFF1A1A1A.toInt(),20f); footer.addView(deleteAction,LinearLayout.LayoutParams(0,ledgerDp(ctx,54f),1f)) }
    root.addView(footer)
    // Size the sheet before showing it: the first frame uses natural content height,
    // and only the body becomes scrollable when the reference layout exceeds the screen.
    val screenWidth=resources.displayMetrics.widthPixels
    val maxSheetHeight=(resources.displayMetrics.heightPixels*.88f).toInt()
    val contentWidth=(screenWidth-root.paddingLeft-root.paddingRight).coerceAtLeast(1)
    body.measure(
        View.MeasureSpec.makeMeasureSpec(contentWidth,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
    )
    val fixedHeight=root.paddingTop+root.paddingBottom+ledgerDp(ctx,15f)+ledgerDp(ctx,68f)
    val maxBodyHeight=(maxSheetHeight-fixedHeight).coerceAtLeast(ledgerDp(ctx,120f))
    scroll.layoutParams=LinearLayout.LayoutParams(-1,body.measuredHeight.coerceAtMost(maxBodyHeight))
    root.measure(
        View.MeasureSpec.makeMeasureSpec(screenWidth,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
    )
    val sheetHeight=root.measuredHeight.coerceAtMost(maxSheetHeight)
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT,sheetHeight)
        setGravity(Gravity.BOTTOM); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes=attributes.apply { dimAmount=.65f; softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
    }
    dlg.showSmoothSheet()
}

internal fun MainActivity.showPersonEntryForm(isClaim: Boolean) {
    showPersonEntryForm(isClaim,null)
}
