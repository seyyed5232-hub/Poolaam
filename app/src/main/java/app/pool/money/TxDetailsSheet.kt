package app.pool.money

import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentValues
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

private fun bottomSheetBg(bg: Int, radiusDp: Int = 22): GradientDrawable {
    val d = android.content.res.Resources.getSystem().displayMetrics.density
    val r = radiusDp * d
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(bg)
    g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    return g
}

internal fun MainActivity.showTxDetailsSheet(t: Tx, accName: String) {
    val act = this
    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.layoutDirection = View.LAYOUT_DIRECTION_RTL
    root.background = bottomSheetBg(Color.parseColor("#0E0E0E"), 22)
    root.setPadding(dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 20))

    // Drag handle
    val handleWrap = FrameLayout(this)
    val handle = View(this)
    handle.background = roundBg(Color.parseColor("#333333"), 0, 2)
    handleWrap.addView(
        handle,
        FrameLayout.LayoutParams(dp(act, 36), dp(act, 3), Gravity.CENTER)
    )
    root.addView(
        handleWrap,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 18))
    )

    val scroll = ScrollView(this)
    scroll.isVerticalScrollBarEnabled = false
    scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val body = LinearLayout(this)
    body.orientation = LinearLayout.VERTICAL
    body.layoutDirection = View.LAYOUT_DIRECTION_RTL

    // Parse note parts
    val note = t.note.trim()
    val parts = if (note.isNotBlank()) note.split("·").map { it.trim() } else emptyList()

    val title = when {
        t.groupId != null -> "انتقال بین حساب‌ها"
        parts.isNotEmpty() && parts[0].isNotBlank() -> parts[0]
        t.type == "in" -> "واریز"
        else -> accName
    }
    val typeLabel = when {
        t.groupId != null && t.type == "out" -> "انتقال (خروجی)"
        t.groupId != null -> "انتقال (ورودی)"
        t.type == "in" -> "واریز"
        else -> "برداشت"
    }

    // Header row: title right + type chip left
    val headerRow = LinearLayout(this)
    headerRow.orientation = LinearLayout.HORIZONTAL
    headerRow.gravity = Gravity.CENTER_VERTICAL
    headerRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val titleTv = txt(title, 18f, NC.WHITE, 500).apply {
        gravity = Gravity.RIGHT
    }
    headerRow.addView(
        titleTv,
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    )

    val typeChip = txt(typeLabel, 11f, NC.MUTED, 400).apply {
        isSingleLine = true
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 10)
        setPadding(dp(act, 10), dp(act, 5), dp(act, 10), dp(act, 5))
    }
    headerRow.addView(typeChip)
    body.addView(
        headerRow,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(act, 6) }
    )

    // Amount + Toman
    val amtRow = LinearLayout(this)
    amtRow.orientation = LinearLayout.HORIZONTAL
    amtRow.gravity = Gravity.CENTER_VERTICAL
    amtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    amtRow.setPadding(0, dp(act, 12), 0, dp(act, 4))

    val sign = if (t.type == "in") "+" else "-"
    val amtTv = mono("$sign${Money.fmt(t.amount)}", 30f, NC.WHITE, false).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_LTR
    }
    amtRow.addView(amtTv)
    amtRow.addView(
        txt("تومان", 13f, NC.MUTED, 400).apply {
            setPadding(dp(act, 8), dp(act, 6), 0, 0)
        }
    )
    body.addView(amtRow)

    // Date & time row
    val dtRow = LinearLayout(this)
    dtRow.orientation = LinearLayout.HORIZONTAL
    dtRow.gravity = Gravity.CENTER_VERTICAL
    dtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    val dtText = "${Jalali.formatShort(t.ts)} · ${Jalali.formatTime(t.ts)}"
    val dtView = mono(dtText, 13f, NC.MUTED, false).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_LTR
    }
    dtRow.addView(dtView)
    body.addView(
        dtRow,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) }
    )

    // Info card
    val infoCard = LinearLayout(this)
    infoCard.orientation = LinearLayout.VERTICAL
    infoCard.layoutDirection = View.LAYOUT_DIRECTION_RTL
    infoCard.background = roundBg(Color.parseColor("#141414"), 0, 14)
    infoCard.setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 10))

    fun infoRow(label: String, value: String, monoValue: Boolean = false, valueColor: Int = NC.WHITE): LinearLayout {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.layoutDirection = View.LAYOUT_DIRECTION_RTL
        r.setPadding(0, dp(act, 8), 0, dp(act, 8))

        r.addView(txt(label, 13f, NC.MUTED, 400))
        val v = if (monoValue) mono(value, 13f, valueColor, false) else txt(value, 13f, valueColor, 500)
        v.gravity = Gravity.LEFT
        r.addView(
            v,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        return r
    }

    // Account row
    val accRow = LinearLayout(this)
    accRow.orientation = LinearLayout.HORIZONTAL
    accRow.gravity = Gravity.CENTER_VERTICAL
    accRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    accRow.setPadding(0, dp(act, 8), 0, dp(act, 8))

    val badge = txt(accName.take(1), 12f, NC.WHITE, 500).apply {
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#222222"), 0, 8)
    }
    accRow.addView(badge, LinearLayout.LayoutParams(dp(act, 28), dp(act, 28)))
    accRow.addView(
        txt("حساب", 13f, NC.MUTED, 400).apply {
            setPadding(dp(act, 8), 0, 0, 0)
        }
    )
    accRow.addView(
        txt(accName, 13f, NC.WHITE, 500).apply {
            gravity = Gravity.LEFT
        },
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    )
    infoCard.addView(accRow)

    fun divider() {
        val v = View(act)
        v.setBackgroundColor(Color.parseColor("#1E1E1E"))
        infoCard.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 1)))
    }

    divider()
    val balVal = t.balance?.let { "${Money.fmt(it)} تومان" } ?: "نامشخص"
    infoCard.addView(infoRow("موجودی بعد از تراکنش", balVal, monoValue = t.balance != null))

    if (t.fee > 0) {
        divider()
        infoCard.addView(infoRow("کارمزد", "${Money.fmt(t.fee)} تومان", monoValue = true))
    }

    // Category / split info
    if (parts.size >= 2) {
        divider()
        val cat = parts[1]
        val items = if (parts.size >= 3) parts[2] else ""
        infoCard.addView(infoRow("دسته‌بندی", cat))
        if (items.isNotBlank()) {
            infoCard.addView(infoRow("جزئیات خرید", items))
        }
    } else if (t.type == "in") {
        divider()
        infoCard.addView(infoRow("دسته‌بندی", "درآمد"))
    }

    body.addView(
        infoCard,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) }
    )

    // Raw SMS box
    if (t.raw.isNotBlank()) {
        body.addView(
            txt("متن پیامک", 12f, NC.MUTED, 400).apply {
                setPadding(0, 0, 0, dp(act, 6))
            }
        )
        val rawBox = txt(t.raw, 12f, Color.parseColor("#AAAAAA"), 400).apply {
            background = roundBg(Color.parseColor("#141414"), 0, 12)
            setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
            setLineSpacing(dpf(act, 4f), 1f)
        }
        body.addView(
            rawBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(act, 16) }
        )
    }

    scroll.addView(body)
    root.addView(
        scroll,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    )

    // Action buttons row: Edit + Delete
    val actionsRow = LinearLayout(this)
    actionsRow.orientation = LinearLayout.HORIZONTAL
    actionsRow.gravity = Gravity.CENTER_VERTICAL
    actionsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val editBtn = txt("ویرایش", 13f, NC.WHITE, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
        setPadding(0, dp(act, 11), 0, dp(act, 11))
        setOnClickListener {
            val et = EditText(act).apply {
                setText(t.note)
                setTextColor(NC.WHITE)
                setHintTextColor(NC.MUTED)
                hint = "دسته · زیردسته یا یادداشت (مثلاً خوراکی · پنیر، نان)"
                inputType = InputType.TYPE_CLASS_TEXT
                setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
            }
            AlertDialog.Builder(act)
                .setTitle("ویرایش توضیحات تراکنش")
                .setView(et)
                .setPositiveButton("ذخیره") { _, _ ->
                    val cv = ContentValues().apply { put("note", et.text.toString().trim()) }
                    Db.get(act).writableDatabase.update("tx", cv, "id=?", arrayOf(t.id.toString()))
                    dlg.dismiss()
                    act.refresh(true)
                }
                .setNegativeButton("لغو", null)
                .show()
        }
    }
    actionsRow.addView(editBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        leftMargin = dp(act, 5)
    })

    val delBtn = txt("حذف", 13f, NC.RED, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
        setPadding(0, dp(act, 11), 0, dp(act, 11))
        setOnClickListener {
            AlertDialog.Builder(act)
                .setTitle("حذف تراکنش")
                .setMessage("این تراکنش حذف بشه؟")
                .setPositiveButton("حذف") { _, _ ->
                    Db.get(act).writableDatabase.delete("tx", "id=?", arrayOf(t.id.toString()))
                    Notifier.cancel(act, t.id)
                    dlg.dismiss()
                    act.refresh(true)
                }
                .setNegativeButton("لغو", null)
                .show()
        }
    }
    actionsRow.addView(delBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        rightMargin = dp(act, 5)
    })

    root.addView(
        actionsRow,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(act, 4); bottomMargin = dp(act, 10) }
    )

    // Main close button
    val closeBtn = txt("بستن", 14f, Color.BLACK, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(NC.WHITE, 0, 12)
        setPadding(0, dp(act, 12), 0, dp(act, 12))
        setOnClickListener { dlg.dismiss() }
    }
    root.addView(
        closeBtn,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    )

    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.65f }
    }
    dlg.show()
}
