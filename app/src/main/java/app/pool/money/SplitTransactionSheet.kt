package app.pool.money

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.math.BigDecimal
import java.math.RoundingMode

internal object SplitTransactionSheet {
    private const val BG = "#121212"
    private const val CARD = "#1A1A1A"
    private const val MUTED = "#858585"

    private data class Draft(
        var amountText: String,
        var categoryId: Long? = null,
        var categoryName: String = "",
        var categoryIconKey: String = "shapes",
        var subcategoryId: Long? = null,
        var subcategoryName: String? = null,
        var note: String = ""
    )

    fun show(act: MainActivity, tx: Tx, onChanged: () -> Unit = {}) {
        if (tx.status != "saved" || tx.groupId != null) {
            act.toast("این تراکنش قابل تقسیم نیست")
            return
        }
        if (tx.amount < 2L) {
            act.toast("برای تقسیم، مبلغ تراکنش باید حداقل ۲ تومان باشد")
            return
        }
        TransactionCategoryRepo.ensure(act)
        var percentMode = false
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val oldParts = TransactionCategoryRepo.splitPartsForTransaction(act, tx.id)
        val drafts = oldParts.map {
            Draft(it.amount.toString(), it.categoryId, it.categoryName,
                TransactionCategoryRepo.categoryIconKey(act, it.categoryId) ?: "shapes",
                it.subcategoryId, it.subcategoryName, it.note)
        }.toMutableList()
        if (drafts.isEmpty()) {
            val initial = TransactionCategoryRepo.splitEvenly(tx.amount, 2)
                ?: listOf(tx.amount / 2L, tx.amount - tx.amount / 2L)
            drafts.addAll(initial.map { Draft(it.toString()) })
        }

        fun bg(color: Int, radius: Float = 12f) = GradientDrawable().apply {
            setColor(color); cornerRadius = dpf(act, radius)
        }
        fun parseAmount(raw: String): Long? {
            val normalized = raw.map { ch ->
                when (ch) {
                    in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                    in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                    else -> ch
                }
            }.joinToString("").replace(",", "").replace("٬", "").replace(" ", "")
            return normalized.toLongOrNull()?.takeIf { it > 0L }
        }
        fun parsePercentBps(raw: String): Int? {
            val normalized = raw.map { ch ->
                when (ch) {
                    in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                    in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                    else -> ch
                }
            }.joinToString("").replace(",", ".").replace("٫", ".").trim()
            val value = normalized.toBigDecimalOrNull() ?: return null
            return try {
                value.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).intValueExact()
                    .takeIf { it in 1..10000 }
            } catch (_: ArithmeticException) { null }
        }
        fun formatPercent(bps: Int): String {
            val whole = bps / 100
            val fraction = bps % 100
            return if (fraction == 0) faNumS(whole) else faNumS(whole) + "." + faNumS(fraction).padStart(2, '۰')
        }
        fun currentSum(): Long? {
            var sum = 0L
            drafts.forEach { draft ->
                val value = parseAmount(draft.amountText) ?: return@forEach
                if (Long.MAX_VALUE - sum < value) return null
                sum += value
            }
            return sum
        }
        fun label(value: String, size: Float, color: Int = Color.WHITE, weight: Int = 400) =
            act.txt(value, size, color, weight)

        fun render() {
            val root = SwipeDismissSheetLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(BG))
                    cornerRadii = floatArrayOf(dpf(act,24f),dpf(act,24f),dpf(act,24f),dpf(act,24f),0f,0f,0f,0f)
                }
                setPadding(dp(act,20), dp(act,12), dp(act,20), dp(act,24))
            }
            root.onDismissRequest = { dlg.dismissSmoothSheet() }
            root.addView(FrameLayout(act).apply {
                addView(View(act).apply { background = bg(Color.parseColor("#444444"), 2f) },
                    FrameLayout.LayoutParams(dp(act,32), dp(act,3), Gravity.CENTER))
            }, LinearLayout.LayoutParams(-1, dp(act,14)))
            val splitTitle = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            splitTitle.addView(label("تقسیم تراکنش", 17f, Color.WHITE, 600))
            splitTitle.addView(SplitTransactionIconView(act), LinearLayout.LayoutParams(dp(act,20), dp(act,20)).apply { marginStart = dp(act,8) })
            root.addView(splitTitle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act,7); bottomMargin = dp(act,8) })
            root.addView(label("مبلغ کل  ${Money.fmt(tx.amount)} تومان", 13f, Color.parseColor(MUTED), 500).apply {
                gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(act,12))
            })

            val scroll = ScrollView(act)
            root.gestureExclusionView = scroll
            val body = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            scroll.addView(body)
            root.addView(scroll, LinearLayout.LayoutParams(-1, dp(act,400)))

            val remainingLabel = label("", 13f, Color.WHITE, 600).apply {
                gravity = Gravity.CENTER
                background = bg(Color.parseColor(CARD), 10f)
                setPadding(dp(act,10), dp(act,11), dp(act,10), dp(act,11))
            }

            fun updateRemaining() {
                if (!percentMode) {
                    val sum = currentSum()
                    if (sum == null) {
                        remainingLabel.text = "مجموع مبالغ بیش از حد مجاز است"
                        remainingLabel.setTextColor(Color.parseColor("#E56A6A"))
                    } else {
                        val remaining = tx.amount - sum
                        remainingLabel.text = "باقی‌مانده: " + Money.fmt(remaining) + " تومان"
                        remainingLabel.setTextColor(Color.parseColor(
                            if (remaining == 0L) "#62C995" else if (remaining < 0L) "#E56A6A" else "#FFFFFF"
                        ))
                    }
                } else {
                    val entered = drafts.map { parsePercentBps(it.amountText) ?: 0 }.sum()
                    val remaining = 10000 - entered
                    remainingLabel.text = "درصد باقی‌مانده: " + (if (remaining < 0) "-" + formatPercent(-remaining) else formatPercent(remaining)) + "%"
                    remainingLabel.setTextColor(Color.parseColor(
                        if (remaining == 0) "#62C995" else if (remaining < 0) "#E56A6A" else "#FFFFFF"
                    ))
                }
            }

            drafts.forEachIndexed { index, draft ->
                val card = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    background = bg(Color.parseColor(CARD), 12f)
                    setPadding(dp(act,12), dp(act,10), dp(act,12), dp(act,10))
                }
                val top = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                top.addView(label("بخش ${faNumS(index + 1)}", 12f, Color.parseColor(MUTED), 500),
                    LinearLayout.LayoutParams(0, -2, 1f))
                if (drafts.size > 2) {
                    top.addView(label("حذف", 12f, Color.parseColor("#E56A6A"), 500).apply {
                        setPadding(dp(act,8), dp(act,4), dp(act,8), dp(act,4))
                        setOnClickListener { drafts.removeAt(index); render() }
                    })
                }
                card.addView(top)

                val amount = EditText(act).apply {
                    hint = if (percentMode) "درصد این بخش" else "مبلغ این بخش (تومان)"
                    setText(draft.amountText)
                    setTextColor(Color.WHITE); setHintTextColor(Color.parseColor(MUTED))
                    textSize = 14f
                    inputType = if (percentMode) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_NUMBER
                    background = bg(Color.parseColor("#242424"), 9f)
                    setPadding(dp(act,12), dp(act,9), dp(act,12), dp(act,9))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            draft.amountText = s?.toString().orEmpty()
                            updateRemaining()
                        }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }
                card.addView(amount, LinearLayout.LayoutParams(-1, dp(act,48)).apply {
                    topMargin = dp(act,9)
                })
                val note = EditText(act).apply {
                    hint = "توضیح این بخش (اختیاری)"
                    setText(draft.note)
                    setTextColor(Color.WHITE); setHintTextColor(Color.parseColor(MUTED))
                    textSize = 12f
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    background = bg(Color.parseColor("#242424"), 9f)
                    setPadding(dp(act,12), dp(act,8), dp(act,12), dp(act,8))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            draft.note = s?.toString().orEmpty()
                        }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }
                card.addView(note, LinearLayout.LayoutParams(-1, dp(act,42)).apply {
                    topMargin = dp(act,7)
                })

                val categoryText = draft.categoryName.ifBlank { "انتخاب دسته و زیردسته" } +
                    (draft.subcategoryName?.let { "  ←  $it" } ?: "")
                lateinit var categoryLabel: TextView
                lateinit var categoryIcon: CategoryIconView
                lateinit var categoryRow: LinearLayout
                categoryRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    background = bg(Color.parseColor("#242424"), 9f)
                    setPadding(dp(act,10), dp(act,9), dp(act,10), dp(act,9))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        TransactionCategorySheet.choose(act, if (tx.type == "in") "income" else "expense") { parent, child ->
                            draft.categoryId = parent.id
                            draft.categoryName = parent.name
                            draft.categoryIconKey = parent.iconKey
                            draft.subcategoryId = child?.id
                            draft.subcategoryName = child?.name
                            categoryLabel.text = parent.name + (child?.let { "  ←  ${it.name}" } ?: "")
                            categoryRow.removeView(categoryIcon)
                            categoryIcon = CategoryIconView(act, parent.iconKey)
                            categoryRow.addView(categoryIcon, LinearLayout.LayoutParams(dp(act,22), dp(act,22)))
                        }
                    }
                }
                categoryLabel = label(categoryText, 13f, Color.WHITE, 500)
                categoryRow.addView(categoryLabel, LinearLayout.LayoutParams(0, -2, 1f))
                categoryIcon = CategoryIconView(act, draft.categoryIconKey)
                categoryRow.addView(categoryIcon, LinearLayout.LayoutParams(dp(act,22), dp(act,22)))
                card.addView(categoryRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act,8) })
                body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,8) })
            }

            val modeRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            fun modeButton(text: String, isPercent: Boolean) = label(text, 12f, Color.WHITE, 500).apply {
                gravity = Gravity.CENTER
                background = bg(Color.parseColor(if (percentMode == isPercent) "#343434" else CARD), 9f)
                setPadding(0, dp(act,9), 0, dp(act,9))
                setOnClickListener {
                    if (percentMode != isPercent) {
                        if (isPercent) {
                            val amounts = drafts.map { parseAmount(it.amountText) ?: 0L }
                            if (!isValidSplitAmountTotal(tx.amount, amounts)) {
                                act.toast("ابتدا همه مبالغ را مثبت و مجموع را برابر مبلغ کل کن")
                                return@setOnClickListener
                            }
                            var used = 0
                            amounts.dropLast(1).forEachIndexed { index, amount ->
                                val bp = BigDecimal.valueOf(amount).multiply(BigDecimal(10000))
                                    .divide(BigDecimal.valueOf(tx.amount), 0, RoundingMode.DOWN).intValueExact()
                                drafts[index].amountText = formatPercent(bp)
                                used += bp
                            }
                            drafts.last().amountText = formatPercent(10000 - used)
                        } else {
                            val bps = drafts.map { parsePercentBps(it.amountText) ?: 0 }
                            val amounts = TransactionCategoryRepo.splitByBasisPoints(tx.amount, bps)
                            if (amounts == null) { act.toast("درصدها باید مجموعاً دقیقاً ۱۰۰٪ شوند"); return@setOnClickListener }
                            amounts.forEachIndexed { index, amount -> drafts[index].amountText = amount.toString() }
                        }
                        percentMode = isPercent
                        render()
                    }
                }
            }
            modeRow.addView(modeButton("مبلغی", false), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(act,4) })
            modeRow.addView(modeButton("درصدی", true), LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(act,4) })
            body.addView(modeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,8) })

            val controls = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
            }
            val add = label("+ افزودن بخش", 12f, Color.WHITE, 500).apply {
                gravity = Gravity.CENTER
                background = bg(Color.parseColor(CARD), 10f)
                setPadding(dp(act,8), dp(act,11), dp(act,8), dp(act,11))
                setOnClickListener {
                    if (drafts.size >= 30) { act.toast("حداکثر ۳۰ بخش مجاز است"); return@setOnClickListener }
                    drafts.add(Draft("0"))
                    render()
                }
            }
            val equal = label("تقسیم مساوی", 12f, Color.WHITE, 500).apply {
                gravity = Gravity.CENTER
                background = bg(Color.parseColor(CARD), 10f)
                setPadding(dp(act,8), dp(act,11), dp(act,8), dp(act,11))
                setOnClickListener {
                    val amounts = TransactionCategoryRepo.splitEvenly(
                        if (percentMode) 10000L else tx.amount, drafts.size
                    )
                    if (amounts == null) { act.toast("مبلغ برای این تعداد بخش کافی نیست"); return@setOnClickListener }
                    amounts.forEachIndexed { i, amount ->
                        drafts[i].amountText = if (percentMode) formatPercent(amount.toInt()) else amount.toString()
                    }
                    render()
                }
            }
            controls.addView(add, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(act,5) })
            controls.addView(equal, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(act,5) })
            body.addView(controls, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,8) })
            body.addView(remainingLabel, LinearLayout.LayoutParams(-1, -2))
            updateRemaining()

            val save = label("ذخیره تقسیم‌بندی", 14f, Color.BLACK, 600).apply {
                gravity = Gravity.CENTER
                background = bg(Color.WHITE, 12f)
                setPadding(0, dp(act,13), 0, dp(act,13))
                setOnClickListener {
                    val resolvedAmounts = if (percentMode) {
                        val bps = drafts.map { draft ->
                            parsePercentBps(draft.amountText) ?: run {
                                act.toast("درصد هر بخش را درست وارد کن")
                                return@setOnClickListener
                            }
                        }
                        TransactionCategoryRepo.splitByBasisPoints(tx.amount, bps) ?: run {
                            act.toast("مجموع درصدها باید دقیقاً ۱۰۰٪ باشد")
                            return@setOnClickListener
                        }
                    } else {
                        drafts.map { draft ->
                            parseAmount(draft.amountText) ?: run {
                                act.toast("مبلغ همه بخش‌ها را وارد کن")
                                return@setOnClickListener
                            }
                        }
                    }
                    val parts = drafts.mapIndexed { index, draft ->
                        if (draft.categoryId == null) null
                        else TransactionCategoryRepo.NewSplitPart(
                            resolvedAmounts[index], draft.categoryId!!, draft.subcategoryId, draft.note
                        )
                    }
                    if (parts.any { it == null }) { act.toast("مبلغ و دسته‌بندی همه بخش‌ها را کامل کن"); return@setOnClickListener }
                    val validParts = parts.filterNotNull()
                    var sum = 0L
                    for (part in validParts) {
                        if (Long.MAX_VALUE - sum < part.amount) { act.toast("مجموع مبالغ بیش از حد مجاز است"); return@setOnClickListener }
                        sum += part.amount
                    }
                    if (validParts.size < 2 || sum != tx.amount) {
                        act.toast("مجموع بخش‌ها باید دقیقاً برابر مبلغ تراکنش باشد")
                        return@setOnClickListener
                    }
                    val saved = try {
                        TransactionCategoryRepo.setSplit(act, tx.id, validParts)
                    } catch (t: Throwable) {
                        android.util.Log.e("SPLIT_SAVE", "Persisting split failed", t)
                        act.toast("خطا در ذخیره تقسیم‌بندی: ${t.javaClass.simpleName}")
                        return@setOnClickListener
                    }
                    if (!saved) {
                        act.toast("تقسیم‌بندی ذخیره نشد؛ اطلاعات را بررسی کن")
                        return@setOnClickListener
                    }
                    dlg.dismissSmoothSheet { onChanged() }
                }
            }
            root.addView(save, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act,10) })

            if (oldParts.isNotEmpty()) {
                root.addView(label("حذف تقسیم‌بندی", 12f, Color.parseColor("#E56A6A"), 500).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(act,12), 0, 0)
                    setOnClickListener {
                        if (TransactionCategoryRepo.removeSplit(act, tx.id)) {
                            dlg.dismissSmoothSheet { onChanged() }
                        } else act.toast("حذف تقسیم‌بندی انجام نشد")
                    }
                })
            }

            dlg.setContentView(root)
            dlg.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
                setGravity(Gravity.BOTTOM)
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                attributes = attributes.apply { dimAmount = 0.65f }
            }
        }

        render()
        dlg.showSmoothSheet()
    }
}
