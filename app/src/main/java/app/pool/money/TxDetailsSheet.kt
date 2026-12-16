package app.pool.money

import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentValues
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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

private fun ensureMemoCol(c: android.content.Context) {
    try {
        val d = Db.get(c).writableDatabase
        d.execSQL("CREATE TABLE IF NOT EXISTS tx_meta (tx_id INTEGER PRIMARY KEY, category TEXT NOT NULL DEFAULT '', title TEXT NOT NULL DEFAULT '')")
        try {
            d.execSQL("ALTER TABLE tx_meta ADD COLUMN memo TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
    } catch (_: Exception) {}
}

private fun getMemo(c: android.content.Context, txId: Long): String {
    ensureMemoCol(c)
    Db.get(c).writableDatabase.rawQuery("SELECT memo FROM tx_meta WHERE tx_id=$txId", null).use {
        if (it.moveToFirst()) return it.getString(0) ?: ""
    }
    return ""
}

private fun setMemo(c: android.content.Context, txId: Long, memo: String) {
    ensureMemoCol(c)
    val d = Db.get(c).writableDatabase
    val cv = ContentValues().apply {
        put("tx_id", txId)
        put("memo", memo)
    }
    d.insertWithOnConflict("tx_meta", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
}

private fun catIconKind(cat: String): String {
    val c = cat.trim()
    return when {
        c.contains("خوراکی") || c.contains("سوپرمارکت") || c.contains("کافه") || c.contains("نان") -> "basket"
        c.contains("خانه") || c.contains("قبض") || c.contains("شارژ") -> "home"
        c.contains("حمل") || c.contains("اسنپ") || c.contains("تاکسی") -> "arrow"
        c.contains("درآمد") || c.contains("حقوق") || c.contains("واریز") -> "arrow"
        c.contains("انتقال") -> "wallet"
        else -> "tag"
    }
}

private fun splitParts(note: String): List<String> =
    if (note.isBlank()) emptyList() else note.split("·").map { it.trim() }

private fun replaceCategory(note: String, fallbackTitle: String, newCat: String): String {
    val parts = splitParts(note).toMutableList()
    return when {
        parts.isEmpty() -> "$fallbackTitle · $newCat"
        parts.size == 1 -> "${parts[0]} · $newCat"
        else -> {
            parts[1] = newCat
            parts.joinToString(" · ")
        }
    }
}

internal fun MainActivity.showTxDetailsSheet(t: Tx, accName: String) {
    val act = this
    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.layoutDirection = View.LAYOUT_DIRECTION_RTL
    root.background = bottomSheetBg(Color.parseColor("#0E0E0E"), 22)
    root.setPadding(dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 18))

    // Drag handle + swipe to dismiss area
    val handleWrap = FrameLayout(this)
    val handle = View(this)
    handle.background = roundBg(Color.parseColor("#333333"), 0, 2)
    handleWrap.addView(handle, FrameLayout.LayoutParams(dp(act, 36), dp(act, 3), Gravity.CENTER))
    root.addView(handleWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 20)))

    val scroll = ScrollView(this)
    scroll.isVerticalScrollBarEnabled = false
    scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val body = LinearLayout(this)
    body.orientation = LinearLayout.VERTICAL
    body.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val note = t.note.trim()
    val parts = splitParts(note)
    val accObj = Repo.accounts(this).firstOrNull { it.id == t.accountId }
    val accNameFull = accObj?.name ?: accName

    val title = when {
        t.groupId != null -> "انتقال بین حساب‌ها"
        parts.isNotEmpty() && parts[0].isNotBlank() -> parts[0]
        t.type == "in" -> "واریز"
        else -> accNameFull
    }
    val typeLabel = when {
        t.groupId != null && t.type == "out" -> "انتقال خروجی"
        t.groupId != null -> "انتقال ورودی"
        t.type == "in" -> "واریز"
        else -> "برداشت"
    }

    // Header: title right + type subtle left
    val headerRow = LinearLayout(this)
    headerRow.orientation = LinearLayout.HORIZONTAL
    headerRow.gravity = Gravity.CENTER_VERTICAL
    headerRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    headerRow.addView(txt(title, 18f, NC.WHITE, 500).apply { gravity = Gravity.RIGHT },
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    headerRow.addView(txt(typeLabel, 12f, NC.MUTED, 400))
    body.addView(headerRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(act, 6) })

    // Amount
    val amtRow = LinearLayout(this)
    amtRow.orientation = LinearLayout.HORIZONTAL
    amtRow.gravity = Gravity.CENTER_VERTICAL
    amtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    amtRow.setPadding(0, dp(act, 12), 0, dp(act, 4))

    val sign = if (t.type == "in") "+" else "-"
    amtRow.addView(mono("$sign${Money.fmt(t.amount)}", 30f, NC.WHITE, false).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_LTR
    })
    amtRow.addView(txt("تومان", 13f, NC.MUTED, 400).apply {
        setPadding(dp(act, 8), dp(act, 6), 0, 0)
    })
    body.addView(amtRow)

    // Date + time cleanly separated (no RTL scrambling)
    val dtRow = LinearLayout(this)
    dtRow.orientation = LinearLayout.HORIZONTAL
    dtRow.gravity = Gravity.CENTER_VERTICAL
    dtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    val jd = Jalali.fromMillis(t.ts)
    val dateStr = "${Jalali.weekdayFa(t.ts)} ${jd.jd} ${Jalali.monthName(jd.jm)} ${jd.jy}"
    dtRow.addView(txt(dateStr, 13f, NC.MUTED, 400))
    dtRow.addView(txt(" · ", 13f, NC.MUTED, 400))
    dtRow.addView(mono(Jalali.formatTime(t.ts), 13f, NC.MUTED, false).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        textDirection = View.TEXT_DIRECTION_LTR
    })
    body.addView(dtRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 14) })

    // Quick category chips (if not transfer)
    if (t.groupId == null) {
        val chipsRow = LinearLayout(this)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.gravity = Gravity.CENTER_VERTICAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val quickCats = listOf("خوراکی", "حمل‌ونقل", "خانه")
        val currentCat = parts.getOrNull(1) ?: if (t.type == "in") "درآمد" else ""
        for (cat in quickCats) {
            val selected = currentCat == cat
            val chip = txt(cat, 12f, if (selected) Color.BLACK else NC.WHITE, 500).apply {
                isSingleLine = true
                gravity = Gravity.CENTER
                background = if (selected) roundBg(NC.WHITE, 0, 10) else roundBg(Color.parseColor("#1A1A1A"), 0, 10)
                setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6))
                setOnClickListener {
                    val newNote = replaceCategory(t.note, title, cat)
                    val cv = ContentValues().apply { put("note", newNote) }
                    Db.get(act).writableDatabase.update("tx", cv, "id=?", arrayOf(t.id.toString()))
                    dlg.dismiss()
                    act.showTxDetailsSheet(t.copy(note = newNote), accName)
                    act.refresh(false)
                }
            }
            chipsRow.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(act, 5) })
        }
        body.addView(chipsRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(act, 14) })
    }

    // Info card
    val infoCard = LinearLayout(this)
    infoCard.orientation = LinearLayout.VERTICAL
    infoCard.layoutDirection = View.LAYOUT_DIRECTION_RTL
    infoCard.background = roundBg(Color.parseColor("#141414"), 0, 14)
    infoCard.setPadding(dp(act, 14), dp(act, 6), dp(act, 14), dp(act, 6))

    fun addDivider() {
        val v = View(act)
        v.setBackgroundColor(Color.parseColor("#1E1E1E"))
        infoCard.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 1)))
    }

    // Account row with chip + card/wallet icon
    val accRow = LinearLayout(this)
    accRow.orientation = LinearLayout.HORIZONTAL
    accRow.gravity = Gravity.CENTER_VERTICAL
    accRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    accRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
    accRow.addView(txt("حساب", 13f, NC.MUTED, 400))
    accRow.addView(View(act), LinearLayout.LayoutParams(0, dp(act, 1), 1f))

    val accChip = LinearLayout(this)
    accChip.orientation = LinearLayout.HORIZONTAL
    accChip.gravity = Gravity.CENTER_VERTICAL
    accChip.layoutDirection = View.LAYOUT_DIRECTION_RTL
    accChip.background = roundBg(Color.parseColor("#1A1A1A"), 0, 10)
    accChip.setPadding(dp(act, 10), dp(act, 5), dp(act, 10), dp(act, 5))
    val accIc = IconView(this).apply {
        kind = "wallet"
        color = NC.WHITE
    }
    accChip.addView(accIc, LinearLayout.LayoutParams(dp(act, 14), dp(act, 14)))
    accChip.addView(txt(accNameFull, 12f, NC.WHITE, 500).apply {
        setPadding(dp(act, 6), 0, 0, 0)
    })
    accRow.addView(accChip)
    infoCard.addView(accRow)

    // Transfer info if transfer
    if (t.groupId != null) {
        addDivider()
        val peer = Repo.txs(act, 500).firstOrNull { it.groupId == t.groupId && it.id != t.id }
        val peerAcc = peer?.let { p -> Repo.accounts(act).firstOrNull { it.id == p.accountId }?.name ?: "حساب" }
        val outTx = if (t.type == "out") t else peer
        val inTx = if (t.type == "in") t else peer
        val fromName = outTx?.let { o -> Repo.accounts(act).firstOrNull { it.id == o.accountId }?.name } ?: accNameFull
        val toName = inTx?.let { i -> Repo.accounts(act).firstOrNull { it.id == i.accountId }?.name } ?: peerAcc ?: "?"
        val trRow = LinearLayout(this)
        trRow.orientation = LinearLayout.HORIZONTAL
        trRow.gravity = Gravity.CENTER_VERTICAL
        trRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        trRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
        trRow.addView(txt("انتقال", 13f, NC.MUTED, 400))
        trRow.addView(txt("از $fromName به $toName", 13f, NC.WHITE, 500).apply { gravity = Gravity.LEFT },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        infoCard.addView(trRow)
    }

    // Balance after
    addDivider()
    val balRow = LinearLayout(this)
    balRow.orientation = LinearLayout.HORIZONTAL
    balRow.gravity = Gravity.CENTER_VERTICAL
    balRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    balRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
    balRow.addView(txt("موجودی بعد از تراکنش", 13f, NC.MUTED, 400))
    val balVal = t.balance?.let { "${Money.fmt(it)} تومان" } ?: "نامشخص"
    val balTv = if (t.balance != null) mono(balVal, 13f, NC.WHITE, false) else txt(balVal, 13f, NC.WHITE, 500)
    balTv.gravity = Gravity.LEFT
    balRow.addView(balTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    infoCard.addView(balRow)

    // Fee
    if (t.fee > 0) {
        addDivider()
        val feeRow = LinearLayout(this)
        feeRow.orientation = LinearLayout.HORIZONTAL
        feeRow.gravity = Gravity.CENTER_VERTICAL
        feeRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        feeRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
        feeRow.addView(txt("کارمزد", 13f, NC.MUTED, 400))
        feeRow.addView(mono("${Money.fmt(t.fee)} تومان", 13f, NC.WHITE, false).apply { gravity = Gravity.LEFT },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        infoCard.addView(feeRow)
    }

    // Category + icon (if not transfer)
    if (t.groupId == null) {
        addDivider()
        val catName = parts.getOrNull(1) ?: if (t.type == "in") "درآمد" else "سایر"
        val catRow = LinearLayout(this)
        catRow.orientation = LinearLayout.HORIZONTAL
        catRow.gravity = Gravity.CENTER_VERTICAL
        catRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        catRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
        catRow.addView(txt("دسته‌بندی", 13f, NC.MUTED, 400))
        val catRight = LinearLayout(this)
        catRight.orientation = LinearLayout.HORIZONTAL
        catRight.gravity = Gravity.CENTER_VERTICAL
        catRight.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val catIc = IconView(this).apply {
            kind = catIconKind(catName)
            color = NC.WHITE
        }
        catRight.addView(catIc, LinearLayout.LayoutParams(dp(act, 16), dp(act, 16)))
        catRight.addView(txt(catName, 13f, NC.WHITE, 500).apply {
            setPadding(dp(act, 6), 0, 0, 0)
        })
        catRow.addView(catRight, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        infoCard.addView(catRow)

        // Subcategories / split items
        val itemsRaw = parts.getOrNull(2) ?: ""
        if (itemsRaw.isNotBlank()) {
            addDivider()
            val subCol = LinearLayout(this)
            subCol.orientation = LinearLayout.VERTICAL
            subCol.layoutDirection = View.LAYOUT_DIRECTION_RTL
            subCol.setPadding(0, dp(act, 9), 0, dp(act, 9))
            subCol.addView(txt("جزئیات خرید", 13f, NC.MUTED, 400))

            val hs = HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            hs.layoutDirection = View.LAYOUT_DIRECTION_RTL
            val chips = LinearLayout(this)
            chips.orientation = LinearLayout.HORIZONTAL
            chips.layoutDirection = View.LAYOUT_DIRECTION_RTL
            chips.setPadding(0, dp(act, 8), 0, 0)
            val arr = itemsRaw.split("،", ",").map { it.trim() }.filter { it.isNotEmpty() }
            for (item in arr) {
                val c = txt(item, 12f, NC.WHITE, 400).apply {
                    isSingleLine = true
                    background = roundBg(Color.parseColor("#1A1A1A"), 0, 8)
                    setPadding(dp(act, 10), dp(act, 5), dp(act, 10), dp(act, 5))
                }
                chips.addView(c, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(act, 5) })
            }
            hs.addView(chips)
            subCol.addView(hs, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            infoCard.addView(subCol)
        }
    }

    body.addView(infoCard, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 14) })

    // Description / Memo box
    val memo = getMemo(act, t.id)
    body.addView(txt("توضیحات", 12f, NC.MUTED, 400).apply {
        setPadding(0, 0, 0, dp(act, 6))
    })
    val memoBox = LinearLayout(this)
    memoBox.orientation = LinearLayout.HORIZONTAL
    memoBox.gravity = Gravity.CENTER_VERTICAL
    memoBox.layoutDirection = View.LAYOUT_DIRECTION_RTL
    memoBox.background = roundBg(Color.parseColor("#141414"), 0, 12)
    memoBox.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))

    val memoText = if (memo.isBlank()) "افزودن توضیحات..." else memo
    val memoColor = if (memo.isBlank()) NC.MUTED else NC.WHITE
    memoBox.addView(txt(memoText, 13f, memoColor, 400).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        gravity = Gravity.RIGHT
    })
    memoBox.addView(txt("ویرایش", 12f, NC.WHITE, 500).apply {
        setPadding(dp(act, 8), 0, 0, 0)
    })
    memoBox.setOnClickListener {
        val et = EditText(act).apply {
            setText(memo)
            setTextColor(NC.WHITE)
            setHintTextColor(NC.MUTED)
            hint = "توضیحات تراکنش..."
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
        }
        AlertDialog.Builder(act)
            .setTitle("توضیحات تراکنش")
            .setView(et)
            .setPositiveButton("ذخیره") { _, _ ->
                setMemo(act, t.id, et.text.toString().trim())
                dlg.dismiss()
                act.showTxDetailsSheet(t, accName)
            }
            .setNegativeButton("لغو", null)
            .show()
    }
    body.addView(memoBox, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 16) })

    scroll.addView(body)
    root.addView(scroll, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    // Pending status / Register button
    if (t.status == "pending") {
        val pendingRow = LinearLayout(this)
        pendingRow.orientation = LinearLayout.HORIZONTAL
        pendingRow.gravity = Gravity.CENTER_VERTICAL
        pendingRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        pendingRow.setPadding(0, dp(act, 2), 0, dp(act, 10))
        val dot = View(act)
        dot.background = roundBg(NC.RED, 0, 3)
        pendingRow.addView(dot, LinearLayout.LayoutParams(dp(act, 6), dp(act, 6)))
        pendingRow.addView(txt("ثبت‌نشده", 12f, NC.MUTED, 400).apply {
            setPadding(dp(act, 6), 0, 0, 0)
        })
        val regBtn = txt("ثبت تراکنش", 13f, Color.BLACK, 500).apply {
            isSingleLine = true
            gravity = Gravity.CENTER
            background = roundBg(NC.WHITE, 0, 12)
            setPadding(dp(act, 18), dp(act, 9), dp(act, 18), dp(act, 9))
            setOnClickListener {
                Repo.setSaved(act, t.id)
                Notifier.cancel(act, t.id)
                dlg.dismiss()
                act.refresh(true)
            }
        }
        pendingRow.addView(regBtn)
        root.addView(pendingRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    // Edit + Delete row
    val actionsRow = LinearLayout(this)
    actionsRow.orientation = LinearLayout.HORIZONTAL
    actionsRow.gravity = Gravity.CENTER_VERTICAL
    actionsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val editBtn = txt("ویرایش دسته", 13f, NC.WHITE, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
        setPadding(0, dp(act, 11), 0, dp(act, 11))
        setOnClickListener {
            val et = EditText(act).apply {
                setText(t.note)
                setTextColor(NC.WHITE)
                setHintTextColor(NC.MUTED)
                hint = "عنوان · دسته · زیرمجموعه‌ها"
                inputType = InputType.TYPE_CLASS_TEXT
                setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
            }
            AlertDialog.Builder(act)
                .setTitle("ویرایش اطلاعات تراکنش")
                .setView(et)
                .setPositiveButton("ذخیره") { _, _ ->
                    val newNote = et.text.toString().trim()
                    val cv = ContentValues().apply { put("note", newNote) }
                    Db.get(act).writableDatabase.update("tx", cv, "id=?", arrayOf(t.id.toString()))
                    dlg.dismiss()
                    act.showTxDetailsSheet(t.copy(note = newNote), accName)
                    act.refresh(false)
                }
                .setNegativeButton("لغو", null)
                .show()
        }
    }
    actionsRow.addView(editBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        leftMargin = dp(act, 5)
    })

    val delBtn = txt("حذف تراکنش", 13f, NC.RED, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#141414"), 0, 12)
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

    root.addView(actionsRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 10) })

    // Main close button
    val closeBtn = txt("بستن", 14f, Color.BLACK, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(NC.WHITE, 0, 12)
        setPadding(0, dp(act, 12), 0, dp(act, 12))
        setOnClickListener { dlg.dismiss() }
    }
    root.addView(closeBtn, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    // Swipe down on handle/header to dismiss
    var downY = 0f
    var dragging = false
    val sheetH = resources.displayMetrics.heightPixels.toFloat()
    fun attachSwipe(v: View) {
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    dragging = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - downY
                    if (dy > 0) {
                        root.translationY = dy
                        root.alpha = (1f - dy / (sheetH * 0.45f)).coerceIn(0.15f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = ev.rawY - downY
                    if (dy > dp(act, 80)) {
                        root.animate().translationY(sheetH).alpha(0f).setDuration(180).withEndAction {
                            dlg.dismiss()
                        }.start()
                    } else {
                        root.animate().translationY(0f).alpha(1f).setDuration(150).start()
                    }
                    dragging = false
                    true
                }
                else -> true
            }
        }
    }
    attachSwipe(handleWrap)
    attachSwipe(headerRow)

    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.65f }
    }
    dlg.setCanceledOnTouchOutside(true)
    dlg.show()
}
