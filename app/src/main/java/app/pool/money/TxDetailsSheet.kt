package app.pool.money

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

private fun bottomSheetBg(bg: Int, radiusDp: Int = 22): GradientDrawable {
    val d = android.content.res.Resources.getSystem().displayMetrics.density
    val r = radiusDp * d
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(bg)
    g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    return g
}

private fun ensureMemoCol(c: Context) {
    // tx_meta schema and its migrations are owned by ExtraDb; do not hide
    // migration failures behind broad exception catches in the details sheet.
    ExtraDb.ensure(c)
}

private fun getMemo(c: Context, txId: Long): String {
    ensureMemoCol(c)
    Db.get(c).writableDatabase.rawQuery(
        "SELECT memo FROM tx_meta WHERE tx_id=?",
        arrayOf(txId.toString())
    ).use {
        if (it.moveToFirst()) return it.getString(0) ?: ""
    }
    return ""
}

@Synchronized
private fun setMemo(c: Context, txId: Long, memo: String) {
    ensureMemoCol(c)
    val d = Db.get(c).writableDatabase
    d.beginTransaction()
    try {
        val transactionExists = d.rawQuery(
            "SELECT 1 FROM tx WHERE id=?",
            arrayOf(txId.toString())
        ).use { it.moveToFirst() }
        if (!transactionExists) return

        // Update only memo so category/title metadata already stored for this
        // transaction is never reset by an INSERT OR REPLACE operation.
        val update = ContentValues().apply { put("memo", memo) }
        val changed = d.update("tx_meta", update, "tx_id=?", arrayOf(txId.toString()))
        if (changed == 0) {
            val metadataExists = d.rawQuery(
                "SELECT 1 FROM tx_meta WHERE tx_id=?",
                arrayOf(txId.toString())
            ).use { it.moveToFirst() }
            if (!metadataExists) {
                val insert = ContentValues().apply {
                    put("tx_id", txId)
                    put("memo", memo)
                }
                d.insertOrThrow("tx_meta", null, insert)
            }
        }
        d.setTransactionSuccessful()
    } finally {
        d.endTransaction()
    }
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

private class CardIconView(c: Context) : View(c) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NC.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dpf(c, 1.5f).coerceAtLeast(2f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NC.WHITE
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = w * 0.12f
        val cardH = h * 0.66f
        val top = (h - cardH) / 2f
        val rect = RectF(pad, top, w - pad, top + cardH)
        val r = dpf(context, 2.5f)
        canvas.drawRoundRect(rect, r, r, stroke)
        val stripeY = top + cardH * 0.32f
        canvas.drawLine(pad, stripeY, w - pad, stripeY, stroke)
        canvas.drawCircle(pad + cardH * 0.28f, top + cardH * 0.65f, cardH * 0.09f, fill)
    }
}

private class SwipeSheetLayout(c: Context) : LinearLayout(c) {
    var scrollRef: ScrollView? = null
    var onDismissRequest: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
    private var downY = 0f
    private var downX = 0f
    private var dragging = false
    private var dragDy = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.rawY
                downX = ev.rawX
                dragging = false
                dragDy = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.rawY - downY
                val dx = ev.rawX - downX
                val atTop = (scrollRef?.scrollY ?: 0) <= 0
                if (!dragging && dy > touchSlop && dy > Math.abs(dx) && atTop) dragging = true
                if (dragging) {
                    dragDy = dy.coerceAtLeast(0f)
                    translationY = dragDy
                    val h = height.coerceAtLeast(1).toFloat()
                    alpha = (1f - dragDy / (h * 0.5f)).coerceIn(0.2f, 1f)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    if (dragDy > dp(context, 80)) {
                        val h = height.coerceAtLeast(1).toFloat()
                        animate().translationY(h).alpha(0f).setDuration(300).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).withEndAction {
                            onDismissRequest?.invoke()
                        }.start()
                    } else {
                        animate().translationY(0f).alpha(1f).setDuration(260).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start()
                    }
                    dragging = false
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

internal fun MainActivity.showTxDetailsSheet(t: Tx, accName: String) {
    TransactionCategoryRepo.ensure(this)
    val act = this
    val transferPeer = t.groupId?.let { Repo.transferPeer(act, it, t.id) }
    val isValidTransfer = transferPeer != null
    val existingSplitParts = if (!isValidTransfer) TransactionCategoryRepo.splitPartsForTransaction(act, t.id) else emptyList()
    val hasSplit = existingSplitParts.isNotEmpty()
    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

    val root = SwipeSheetLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.layoutDirection = View.LAYOUT_DIRECTION_RTL
    root.background = bottomSheetBg(Color.parseColor("#0E0E0E"), 22)
    root.setPadding(dp(act, 18), dp(act, 10), dp(act, 18), dp(act, 18))

    val handleWrap = FrameLayout(this)
    val handle = View(this)
    handle.background = roundBg(Color.parseColor("#333333"), 0, 2)
    handleWrap.addView(handle, FrameLayout.LayoutParams(dp(act, 36), dp(act, 3), Gravity.CENTER))
    root.addView(handleWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 20)))

    val scroll = ScrollView(this)
    scroll.isVerticalScrollBarEnabled = false
    scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
    root.scrollRef = scroll

    val body = LinearLayout(this)
    body.orientation = LinearLayout.VERTICAL
    body.layoutDirection = View.LAYOUT_DIRECTION_RTL

    var currentNote = t.note.trim()
    var currentParts = splitParts(currentNote)
    val accObj = Repo.accounts(this).firstOrNull { it.id == t.accountId }
    val accNameFull = accObj?.name ?: accName

    val savedTitle = Repo.transactionTitles(this, listOf(t.id))[t.id]
    val suggestedTitle = Repo.suggestedTransactionTitle(this, t)
    val title = savedTitle ?: transactionDefaultTitle(t, isValidTransfer)
    val typeLabel = when {
        isValidTransfer && t.type == "out" -> "انتقال خروجی"
        isValidTransfer -> "انتقال ورودی"
        t.type == "in" -> "واریز"
        else -> "برداشت"
    }

    val headerRow = LinearLayout(this)
    headerRow.orientation = LinearLayout.HORIZONTAL
    headerRow.gravity = Gravity.CENTER_VERTICAL
    headerRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    val headerTitleTv = txt(title, PoolTypography.TITLE, NC.WHITE, 500).apply { gravity = Gravity.RIGHT }
    headerRow.addView(headerTitleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    val editTitleButton = txt("ویرایش", PoolTypography.CAPTION, NC.MUTED, 500).apply {
        isSingleLine = true
        setPadding(dp(act, 8), dp(act, 5), dp(act, 8), dp(act, 5))
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 9)
    }
    headerRow.addView(editTitleButton)
    headerRow.addView(txt(typeLabel, PoolTypography.CAPTION, NC.MUTED, 400))
    body.addView(headerRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(act, 6) })

    val titleEditRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = roundBg(Color.parseColor("#141414"), 0, 11)
        setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4))
        visibility = View.GONE
    }
    val titleEdit = EditText(this).apply {
        background = null
        setText(title)
        setTextColor(NC.WHITE)
        setHintTextColor(NC.MUTED)
        hint = "عنوان تراکنش"
        textSize = PoolTypography.BODY
        typeface = fontText(400)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
        setPadding(0, dp(act, 7), 0, dp(act, 7))
    }
    titleEditRow.addView(titleEdit, LinearLayout.LayoutParams(0, dp(act, 40), 1f))
    val saveTitleButton = txt("ذخیره", PoolTypography.CAPTION, Color.BLACK, 500).apply {
        gravity = Gravity.CENTER
        background = roundBg(NC.WHITE, 0, 9)
        setPadding(dp(act, 12), dp(act, 7), dp(act, 12), dp(act, 7))
    }
    titleEditRow.addView(saveTitleButton)
    val suggestionButton = suggestedTitle?.let { suggestion ->
        txt("پیشنهاد قبلی: $suggestion", PoolTypography.CAPTION, NC.MUTED, 400).apply {
            setPadding(dp(act, 8), dp(act, 7), dp(act, 8), dp(act, 7))
            setOnClickListener { titleEdit.setText(suggestion); titleEdit.setSelection(titleEdit.text.length) }
        }
    }
    suggestionButton?.let { titleEditRow.addView(it) }
    body.addView(titleEditRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(act, 8); bottomMargin = dp(act, 4) })

    fun hideTitleKeyboard() {
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(titleEdit.windowToken, 0)
    }
    editTitleButton.setOnClickListener {
        titleEditRow.visibility = View.VISIBLE
        titleEdit.setText(headerTitleTv.text)
        titleEdit.requestFocus()
        titleEdit.setSelection(titleEdit.text.length)
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(titleEdit, InputMethodManager.SHOW_IMPLICIT)
    }
    saveTitleButton.setOnClickListener {
        val entered = titleEdit.text.toString().trim()
        if (!Repo.setTransactionTitle(act, t.id, entered)) {
            act.toast("ذخیره عنوان انجام نشد")
            return@setOnClickListener
        }
        headerTitleTv.text = entered.ifBlank { transactionDefaultTitle(t, isValidTransfer, accNameFull) }
        titleEditRow.visibility = View.GONE
        hideTitleKeyboard()
    }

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
    amtRow.addView(txt("تومان", PoolTypography.BODY, NC.MUTED, 400).apply {
        setPadding(dp(act, 8), dp(act, 6), 0, 0)
    })
    body.addView(amtRow)

    val jd = Jalali.fromMillis(t.ts)
    val dateText = "${Jalali.weekdayFa(t.ts)} ${jd.jd} ${Jalali.monthName(jd.jm)} ${jd.jy}"
    val timeText = Jalali.formatTime(t.ts)
    val dtRow = LinearLayout(this)
    dtRow.orientation = LinearLayout.HORIZONTAL
    dtRow.gravity = Gravity.CENTER_VERTICAL
    dtRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
    fun dateTimePart(value: String) = nativeTxt(value, PoolTypography.BODY, NC.MUTED, 400).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
    }
    dtRow.addView(dateTimePart(dateText))
    dtRow.addView(dateTimePart(" · ").apply {
        setPadding(dp(act, 3), 0, dp(act, 3), 0)
    })
    dtRow.addView(dateTimePart(timeText))
    body.addView(dtRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 14) })

    var catValueTv: TextView? = null
    var catIconView: CategoryIconView? = null
    var catIconHost: LinearLayout? = null
    var suggestionRowView: View? = null
    fun updateCategoryIcon(iconKey: String) {
        val host = catIconHost ?: return
        catIconView?.let { old ->
            val index = host.indexOfChild(old).coerceAtLeast(0)
            host.removeView(old)
            val next = CategoryIconView(act, iconKey)
            host.addView(next, index, LinearLayout.LayoutParams(dp(act,18), dp(act,18)).apply {
                leftMargin = dp(act,6)
            })
            catIconView = next
        }
    }

    // Quick category shortcuts are intentionally hidden for split transactions:
    // assigning a single category would clear their analytical allocations.
    if (!isValidTransfer && !hasSplit) {
        val chipsRow = LinearLayout(this)
        chipsRow.orientation = LinearLayout.HORIZONTAL
        chipsRow.gravity = Gravity.CENTER_VERTICAL
        chipsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val quickCats = listOf("خوراکی", "حمل‌ونقل", "خانه")
        val currentCat = currentParts.getOrNull(1) ?: if (t.type == "in") "درآمد" else ""
        val chipMap = LinkedHashMap<String, TextView>()

        fun styleChip(v: TextView, selected: Boolean) {
            v.setTextColor(if (selected) Color.BLACK else NC.WHITE)
            v.background = if (selected) roundBg(NC.WHITE, 0, 10)
            else roundBg(Color.parseColor("#1A1A1A"), 0, 10)
        }

        for (cat in quickCats) {
            val chip = txt(cat, PoolTypography.CAPTION, NC.WHITE, 500).apply {
                isSingleLine = true
                gravity = Gravity.CENTER
                setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6))
                styleChip(this, currentCat == cat)
                setOnClickListener {
                    val kind = if (t.type == "in") "income" else "expense"
                    val target = TransactionCategoryRepo.categories(act, kind).firstOrNull { it.name == cat }
                        ?: return@setOnClickListener
                    if (!TransactionCategoryRepo.assign(act, t.id, target.id)) return@setOnClickListener
                    val updatedNote = Repo.txById(act, t.id)?.note ?: return@setOnClickListener
                    currentNote = updatedNote
                    currentParts = splitParts(updatedNote)
                    for ((cName, v) in chipMap) {
                        styleChip(v, cName == cat)
                        v.alpha = 0.78f
                        v.animate().alpha(1f).setDuration(180).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start()
                    }
                    catValueTv?.text = cat
                    updateCategoryIcon(TransactionCategoryRepo.categoryIconKey(act, target.id) ?: "shapes")
                }
            }
            chipMap[cat] = chip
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

    fun valueRow(
        label: String,
        valueText: String,
        monoValue: Boolean = false,
        chip: Boolean = false
    ): LinearLayout {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.layoutDirection = View.LAYOUT_DIRECTION_RTL
        r.setPadding(0, dp(act, 9), 0, dp(act, 9))
        r.addView(txt(label, PoolTypography.BODY, NC.MUTED, 400))
        r.addView(View(act), LinearLayout.LayoutParams(0, dp(act, 1), 1f))
        if (chip) {
            val chipWrap = LinearLayout(act)
            chipWrap.orientation = LinearLayout.HORIZONTAL
            chipWrap.gravity = Gravity.CENTER_VERTICAL
            chipWrap.layoutDirection = View.LAYOUT_DIRECTION_LTR
            chipWrap.background = roundBg(Color.parseColor("#1A1A1A"), 0, 10)
            chipWrap.setPadding(dp(act, 10), dp(act, 5), dp(act, 10), dp(act, 5))
            chipWrap.addView(CardIconView(act), LinearLayout.LayoutParams(dp(act, 18), dp(act, 14)))
            chipWrap.addView(txt(valueText, PoolTypography.CAPTION, NC.WHITE, 500).apply {
                setPadding(dp(act, 6), 0, 0, 0)
            })
            r.addView(chipWrap)
        } else {
            val valueWrap = LinearLayout(act)
            valueWrap.orientation = LinearLayout.HORIZONTAL
            valueWrap.gravity = Gravity.CENTER_VERTICAL
            valueWrap.layoutDirection = View.LAYOUT_DIRECTION_LTR
            val tv = if (monoValue) mono(valueText, 13f, NC.WHITE, false)
            else txt(valueText, PoolTypography.BODY, NC.WHITE, 500)
            valueWrap.addView(tv)
            r.addView(valueWrap)
        }
        return r
    }

    infoCard.addView(valueRow("حساب", accNameFull, chip = true))

    if (isValidTransfer) {
        addDivider()
        val peer = transferPeer
        val outTx = if (t.type == "out") t else peer
        val inTx = if (t.type == "in") t else peer
        val fromName = outTx?.let { o -> Repo.accounts(act).firstOrNull { it.id == o.accountId }?.name } ?: accNameFull
        val toName = inTx?.let { i -> Repo.accounts(act).firstOrNull { it.id == i.accountId }?.name }
            ?: peer?.let { p -> Repo.accounts(act).firstOrNull { it.id == p.accountId }?.name } ?: "?"
        infoCard.addView(valueRow("انتقال", "از $fromName به $toName"))
    } else if (t.groupId != null) {
        addDivider()
        infoCard.addView(valueRow("وضعیت گروه", "گروه انتقال نامعتبر"))
    }

    addDivider()
    val balVal = t.balance?.let { "${Money.fmt(it)} تومان" } ?: "نامشخص"
    infoCard.addView(valueRow("موجودی بعد از تراکنش", balVal, monoValue = t.balance != null))

    if (t.fee > 0) {
        addDivider()
        infoCard.addView(valueRow("کارمزد", "${Money.fmt(t.fee)} تومان", monoValue = true))
    }

    if (!isValidTransfer) {
        addDivider()
        if (!hasSplit) {
        val savedCategory = TransactionCategoryRepo.selectionForTransaction(act, t.id)
        val initialCat = savedCategory?.displayName ?: (currentParts.getOrNull(1) ?: if (t.type == "in") "درآمد" else "سایر")
        val catRow = LinearLayout(this)
        catRow.orientation = LinearLayout.HORIZONTAL
        catRow.gravity = Gravity.CENTER_VERTICAL
        catRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        catRow.setPadding(0, dp(act, 9), 0, dp(act, 9))
        catRow.addView(txt("دسته‌بندی", PoolTypography.BODY, NC.MUTED, 400))
        catRow.addView(View(act), LinearLayout.LayoutParams(0, dp(act, 1), 1f))

        val valueWrap = LinearLayout(this)
        valueWrap.orientation = LinearLayout.HORIZONTAL
        valueWrap.gravity = Gravity.CENTER_VERTICAL
        valueWrap.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val tv = txt(initialCat, PoolTypography.BODY, NC.WHITE, 500).apply { gravity = Gravity.CENTER_VERTICAL }
        val initialIconKey = savedCategory?.subcategoryId?.let { TransactionCategoryRepo.categoryIconKey(act, it) }
            ?: savedCategory?.categoryIconKey ?: "shapes"
        val ic = CategoryIconView(act, initialIconKey)
        valueWrap.addView(tv)
        valueWrap.addView(ic, LinearLayout.LayoutParams(dp(act, 18), dp(act, 18)).apply {
            leftMargin = dp(act, 6)
        })
        catValueTv = tv
        catIconView = ic
        catIconHost = valueWrap
        catRow.addView(valueWrap)
        catRow.isClickable = true
        catRow.isFocusable = true
        catRow.setOnClickListener {
            TransactionCategorySheet.choose(act, if (t.type == "in") "income" else "expense") { category, subcategory ->
                if (!TransactionCategoryRepo.assign(act, t.id, category.id, subcategory?.id)) {
                    act.toast("ذخیره دسته‌بندی انجام نشد")
                    return@choose
                }
                val updated = Repo.txById(act, t.id) ?: t
                currentNote = updated.note
                currentParts = splitParts(updated.note)
                catValueTv?.text = category.name + (subcategory?.let { "  ›  ${it.name}" } ?: "")
                updateCategoryIcon(subcategory?.let { TransactionCategoryRepo.categoryIconKey(act, it.id) } ?: category.iconKey)
            }
        }
        infoCard.addView(catRow)
        }

        val itemsRaw = currentParts.getOrNull(2) ?: ""
        if (itemsRaw.isNotBlank()) {
            addDivider()
            val subCol = LinearLayout(this)
            subCol.orientation = LinearLayout.VERTICAL
            subCol.layoutDirection = View.LAYOUT_DIRECTION_RTL
            subCol.setPadding(0, dp(act, 9), 0, dp(act, 9))
            subCol.addView(txt("جزئیات خرید", PoolTypography.BODY, NC.MUTED, 400))

            val hs = HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            hs.layoutDirection = View.LAYOUT_DIRECTION_RTL
            val chips = LinearLayout(this)
            chips.orientation = LinearLayout.HORIZONTAL
            chips.layoutDirection = View.LAYOUT_DIRECTION_RTL
            chips.setPadding(0, dp(act, 8), 0, 0)
            val arr = itemsRaw.split(Regex("[،,]|\\s+و\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
            for (item in arr) {
                val c = txt(item, PoolTypography.CAPTION, NC.WHITE, 400).apply {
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

    var savedMemo = getMemo(act, t.id)
    body.addView(txt("توضیحات", PoolTypography.CAPTION, NC.MUTED, 400).apply {
        setPadding(0, 0, 0, dp(act, 6))
    })

    val memoBox = LinearLayout(this)
    memoBox.orientation = LinearLayout.HORIZONTAL
    memoBox.gravity = Gravity.CENTER_VERTICAL
    memoBox.layoutDirection = View.LAYOUT_DIRECTION_RTL
    memoBox.background = roundBg(Color.parseColor("#141414"), 0, 12)
    memoBox.setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6))

    val memoEdit = EditText(this)
    memoEdit.background = null
    memoEdit.setText(savedMemo)
    memoEdit.setTextColor(NC.WHITE)
    memoEdit.setHintTextColor(NC.MUTED)
    memoEdit.hint = "افزودن توضیحات..."
    memoEdit.textSize = PoolTypography.BODY
    memoEdit.typeface = fontText(400)
    memoEdit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    memoEdit.gravity = Gravity.TOP or Gravity.RIGHT
    memoEdit.isSingleLine = false
    memoEdit.maxLines = 4
    memoEdit.setPadding(0, dp(act, 8), 0, dp(act, 4))
    memoEdit.layoutParams = LinearLayout.LayoutParams(0, dp(act, 36), 1f)

    val confirmMemoBtn = txt("تایید", PoolTypography.CAPTION, Color.BLACK, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(NC.WHITE, 0, 10)
        setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6))
        visibility = View.GONE
        alpha = 0f
    }

    val editHint = txt("ویرایش", PoolTypography.CAPTION, NC.WHITE, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 10)
        setPadding(dp(act, 10), dp(act, 5), dp(act, 10), dp(act, 5))
        visibility = if (savedMemo.isNotBlank()) View.VISIBLE else View.GONE
    }

    memoBox.addView(memoEdit)
    memoBox.addView(confirmMemoBtn, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { rightMargin = dp(act, 8) })
    memoBox.addView(editHint, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { rightMargin = dp(act, 8) })

    body.addView(memoBox, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, 16) })

    var memoExpanded = false
    fun expandMemo(expand: Boolean) {
        if (memoExpanded == expand) return
        memoExpanded = expand
        val from = memoEdit.layoutParams.height
        val to = dp(act, if (expand) 86 else 36)
        ValueAnimator.ofInt(from, to).apply {
            duration = 240
            interpolator = PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
            addUpdateListener { anim ->
                val lp = memoEdit.layoutParams
                lp.height = anim.animatedValue as Int
                memoEdit.layoutParams = lp
            }
            start()
        }
    }

    var memoDirty = false

    fun showConfirm(show: Boolean) {
        if (show) {
            editHint.visibility = View.GONE
            if (confirmMemoBtn.visibility != View.VISIBLE) {
                confirmMemoBtn.visibility = View.VISIBLE
                confirmMemoBtn.alpha = 0f
            }
            if (confirmMemoBtn.alpha < 1f) {
                confirmMemoBtn.animate().alpha(1f).setDuration(200).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).start()
            }
        } else {
            if (confirmMemoBtn.visibility == View.VISIBLE) {
                confirmMemoBtn.animate().alpha(0f).setDuration(180).setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f)).withEndAction {
                    confirmMemoBtn.visibility = View.GONE
                    if (savedMemo.isNotBlank()) editHint.visibility = View.VISIBLE
                }.start()
            } else {
                editHint.visibility = if (savedMemo.isNotBlank()) View.VISIBLE else View.GONE
            }
        }
    }

    fun hideKeyboard() {
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(memoEdit.windowToken, 0)
    }

    confirmMemoBtn.setOnClickListener {
        val text = memoEdit.text.toString().trim()
        setMemo(act, t.id, text)
        savedMemo = text
        memoDirty = false
        memoEdit.clearFocus()
        hideKeyboard()
        expandMemo(false)
        showConfirm(false)
        editHint.visibility = if (text.isNotBlank()) View.VISIBLE else View.GONE
    }

    memoEdit.setOnFocusChangeListener { _, hasFocus ->
        if (hasFocus) {
            expandMemo(true)
            editHint.visibility = View.GONE
            val currentText = memoEdit.text.toString().trim()
            showConfirm(memoDirty && currentText.isNotBlank())
        } else {
            expandMemo(false)
            val currentText = memoEdit.text.toString().trim()
            if (memoDirty) {
                // A user must be able to confirm an empty value to clear a memo.
                showConfirm(true)
            } else {
                showConfirm(false)
                editHint.visibility = if (savedMemo.isNotBlank()) View.VISIBLE else View.GONE
            }
        }
    }

    memoEdit.setOnClickListener {
        memoEdit.requestFocus()
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(memoEdit, InputMethodManager.SHOW_IMPLICIT)
    }

    memoBox.setOnClickListener {
        memoEdit.requestFocus()
        memoEdit.setSelection(memoEdit.text.length)
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(memoEdit, InputMethodManager.SHOW_IMPLICIT)
    }

    editHint.setOnClickListener {
        memoEdit.requestFocus()
        memoEdit.setSelection(memoEdit.text.length)
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(memoEdit, InputMethodManager.SHOW_IMPLICIT)
    }

    memoEdit.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            val current = s?.toString()?.trim() ?: ""
            memoDirty = current != savedMemo
            if (memoDirty && memoEdit.hasFocus()) {
                // Keep the save action visible even when the edited memo is blank.
                showConfirm(true)
            } else {
                if (current.isBlank()) editHint.visibility = View.GONE
                showConfirm(false)
            }
        }
    })

    if (hasSplit) {
        val splitSummary = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(Color.parseColor("#171717"), 0, 14)
            setPadding(dp(act,12), dp(act,11), dp(act,12), dp(act,11))
        }
        splitSummary.addView(txt("تقسیم‌بندی تراکنش", PoolTypography.CAPTION, NC.MUTED, 500))
        existingSplitParts.forEachIndexed { index, part ->
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(act,8), 0, dp(act,5))
            }
            val detail = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val partIconKey = TransactionCategoryRepo.categoryIconKey(
                act, part.subcategoryId ?: part.categoryId
            ) ?: "shapes"
            row.addView(CategoryIconView(act, partIconKey), LinearLayout.LayoutParams(
                dp(act, 18), dp(act, 18)
            ).apply { marginStart = dp(act, 8) })
            detail.addView(txt(
                part.categoryName + (part.subcategoryName?.let { "  ›  $it" } ?: ""),
                PoolTypography.BODY, NC.WHITE, 500
            ))
            if (part.note.isNotBlank()) detail.addView(txt(part.note, PoolTypography.CAPTION, NC.MUTED, 400))
            row.addView(detail, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(txt(Money.fmt(part.amount) + " تومان", PoolTypography.BODY, NC.WHITE, 500))
            splitSummary.addView(row)
        }
        body.addView(splitSummary, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(act,8); bottomMargin = dp(act,8)
        })
    }

    scroll.addView(body)
    root.addView(scroll, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))

    if (t.status == "pending") {
        val pendingRow = LinearLayout(this)
        pendingRow.orientation = LinearLayout.HORIZONTAL
        pendingRow.gravity = Gravity.CENTER_VERTICAL
        pendingRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        pendingRow.setPadding(0, dp(act, 2), 0, dp(act, 10))
        val dot = View(act)
        dot.background = roundBg(NC.RED, 0, 1)
        pendingRow.addView(dot, LinearLayout.LayoutParams(dp(act, 6), dp(act, 6)))
        pendingRow.addView(txt("ثبت‌نشده", PoolTypography.CAPTION, NC.MUTED, 400), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(act, 8) })
        root.addView(pendingRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    if (t.status == "saved" && !isValidTransfer && !hasSplit) {
        val suggestion = TransactionCategoryRepo.suggestCategory(act, t)
        val currentSelection = TransactionCategoryRepo.selectionForTransaction(act, t.id)
        if (suggestion != null && (
                currentSelection?.categoryId != suggestion.categoryId ||
                    currentSelection?.subcategoryId != suggestion.subcategoryId
            )) {
            val suggestionRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
                setPadding(dp(act,12), dp(act,10), dp(act,12), dp(act,10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (TransactionCategoryRepo.assign(act, t.id, suggestion.categoryId, suggestion.subcategoryId)) {
                        val updated = Repo.txById(act, t.id) ?: t
                        currentNote = updated.note
                        currentParts = splitParts(updated.note)
                        val selected = TransactionCategoryRepo.selectionForTransaction(act, t.id)
                        catValueTv?.text = selected?.displayName ?: suggestion.categoryName
                        val iconKey = selected?.subcategoryId?.let { TransactionCategoryRepo.categoryIconKey(act, it) }
                            ?: selected?.categoryIconKey ?: "shapes"
                        updateCategoryIcon(iconKey)
                        suggestionRowView?.visibility = View.GONE
                    }
                }
            }
            suggestionRowView = suggestionRow
            val description = txt(
                "پیشنهاد دسته‌بندی: " + suggestion.categoryName +
                    (suggestion.subcategoryName?.let { "  ›  $it" } ?: ""),
                PoolTypography.BODY, NC.WHITE, 500
            )
            suggestionRow.addView(description, LinearLayout.LayoutParams(0, -2, 1f))
            suggestionRow.addView(CategoryIconView(act, "sparkles"), LinearLayout.LayoutParams(dp(act,22), dp(act,22)))
            root.addView(suggestionRow, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(act,8)
            })
        }
    }

    val actionsRow = LinearLayout(this)
    actionsRow.orientation = LinearLayout.HORIZONTAL
    actionsRow.gravity = Gravity.CENTER_VERTICAL
    actionsRow.layoutDirection = View.LAYOUT_DIRECTION_RTL

    val delBtn = txt("حذف تراکنش", PoolTypography.BODY, NC.RED, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
        setPadding(0, dp(act, 11), 0, dp(act, 11))
        setOnClickListener {
            act.showNothingConfirm(
                "حذف تراکنش",
                message = "این تراکنش حذف بشه؟",
                positive = "حذف"
            ) {
                val deleted = Repo.deleteTx(act, t.id)
                if (deleted) {
                    Notifier.cancel(act, t.id)
                    transferPeer?.let { Notifier.cancel(act, it.id) }
                    dlg.dismissSmoothSheet { act.refresh(true) }
                } else {
                    Toast.makeText(act, "حذف تراکنش انجام نشد؛ دوباره تلاش کن.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    actionsRow.addView(delBtn, LinearLayout.LayoutParams(
        if (!isValidTransfer) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        if (!isValidTransfer) 1f else 0f
    ).apply {
        if (!isValidTransfer) rightMargin = dp(act, 5)
    })

    root.addView(actionsRow, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(act, if (t.status == "pending") 10 else 4) })

    if (t.status == "saved" && !isValidTransfer) {
        val splitAction = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(Color.parseColor("#1A1A1A"), 0, 12)
            setPadding(0, dp(act,11), 0, dp(act,11))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                SplitTransactionSheet.show(act, t) {
                    val updated = Repo.txById(act, t.id) ?: t
                    dlg.dismissSmoothSheet {
                        act.showTxDetailsSheet(updated, accName)
                    }
                }
            }
        }
        splitAction.addView(txt(
            if (hasSplit) "مدیریت تقسیم‌بندی" else "تقسیم تراکنش",
            PoolTypography.BODY, NC.WHITE, 500
        ))
        splitAction.addView(SplitTransactionIconView(act), LinearLayout.LayoutParams(dp(act,18), dp(act,18)).apply {
            marginStart = dp(act,8)
        })
        root.addView(splitAction, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,8) })
    }

    if (t.status == "pending") {
        val regBtn = txt("ثبت تراکنش", PoolTypography.BODY, Color.BLACK, 500).apply {
            isSingleLine = true
            gravity = Gravity.CENTER
            background = roundBg(NC.WHITE, 0, 12)
            setPadding(0, dp(act, 12), 0, dp(act, 12))
            setOnClickListener {
                if (Repo.setSaved(act, t.id)) {
                    Notifier.cancel(act, t.id)
                    Repo.transferPeerForTransaction(act, t.id)?.let { Notifier.cancel(act, it.id) }
                    dlg.dismissSmoothSheet { act.refresh(true) }
                } else {
                    Toast.makeText(act, "ثبت تراکنش انجام نشد؛ دوباره تلاش کن.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        root.addView(regBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    dlg.setOnDismissListener {
        act.refresh(false)
    }

    root.onDismissRequest = { dlg.dismissSmoothSheet() }
    applySpaceMonoDigits(root)

    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.65f }
    }
    dlg.setCanceledOnTouchOutside(true)
    dlg.showSmoothSheet()
}
