package app.pool.money

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout

data class DialogField(
    val hint: String,
    val initial: String = "",
    val numeric: Boolean = false,
    val password: Boolean = false,
    val jalaliDatePicker: Boolean = false
)

private fun dialogBg(c: Context): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(Color.parseColor("#0E0E0E"))
    val r = dpf(c, 22f)
    g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    return g
}

private fun fieldBg(c: Context): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(Color.parseColor("#1E1E1E"))
    g.cornerRadius = dpf(c, 12f)
    return g
}

private fun btnPrimaryBg(c: Context): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(NC.WHITE)
    g.cornerRadius = dpf(c, 12f)
    return g
}

private fun btnSecondaryBg(c: Context): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(Color.parseColor("#1A1A1A"))
    g.cornerRadius = dpf(c, 12f)
    return g
}

private fun makeField(
    ctx: Context,
    hint: String,
    initial: String = "",
    numeric: Boolean = false,
    multiline: Boolean = false,
    password: Boolean = false
): EditText {
    val et = EditText(ctx)
    et.background = fieldBg(ctx)
    et.setText(initial)
    et.setTextColor(NC.WHITE)
    et.setHintTextColor(NC.MUTED)
    et.hint = hint
    et.textSize = 14f
    et.typeface = if (numeric) ctx.fontMono() else ctx.fontText(400)
    et.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
    et.gravity = if (multiline) (Gravity.TOP or Gravity.RIGHT) else (Gravity.CENTER_VERTICAL or Gravity.RIGHT)
    et.inputType = when {
        numeric -> InputType.TYPE_CLASS_NUMBER
        password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        else -> InputType.TYPE_CLASS_TEXT
    }
    if (multiline) {
        et.isSingleLine = false
        et.minLines = 3
        et.maxLines = 6
    } else {
        et.isSingleLine = true
    }
    return et
}

private fun addDialogButtons(
    ctx: Context,
    buttons: LinearLayout,
    dlg: Dialog,
    positiveLabel: String,
    negativeLabel: String?,
    onNegative: (() -> Unit)? = null,
    onPositive: () -> Unit
) {
    val pos = ctx.txt(positiveLabel, 13f, Color.BLACK, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = btnPrimaryBg(ctx)
        setPadding(0, dp(ctx, 11), 0, dp(ctx, 11))
        setOnClickListener {
            dlg.dismissSmoothSheet { onPositive() }
        }
    }
    buttons.addView(pos, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        leftMargin = dp(ctx, 5)
    })
    if (negativeLabel != null) {
        val neg = ctx.txt(negativeLabel, 13f, NC.WHITE, 500).apply {
            isSingleLine = true
            gravity = Gravity.CENTER
            background = btnSecondaryBg(ctx)
            setPadding(0, dp(ctx, 11), 0, dp(ctx, 11))
            setOnClickListener { dlg.dismissSmoothSheet { onNegative?.invoke() } }
        }
        buttons.addView(neg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(ctx, 5)
        })
    }
}

private fun Context.buildNothingDialog(title: String, swipeDismiss: Boolean = true): Triple<Dialog, LinearLayout, LinearLayout> {
    val ctx = this
    val dlg = Dialog(ctx)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root: LinearLayout = if (swipeDismiss) SwipeDismissSheetLayout(ctx) else LinearLayout(ctx)
    if (root is SwipeDismissSheetLayout) {
        root.onDismissRequest = { dlg.dismissSmoothSheet() }
    }
    root.orientation = LinearLayout.VERTICAL
    root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
    root.background = dialogBg(ctx)
    root.setPadding(dp(ctx, 18), dp(ctx, 10), dp(ctx, 18), dp(ctx, 18))

    root.addView(android.widget.FrameLayout(ctx).apply {
        addView(android.view.View(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.parseColor("#333333"))
                cornerRadius = dpf(ctx, 2f)
            }
        }, android.widget.FrameLayout.LayoutParams(dp(ctx, 36), dp(ctx, 3), Gravity.CENTER))
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 20)))

    root.addView(ctx.txt(title, 16f, NC.WHITE, 500).apply { gravity = Gravity.RIGHT })

    val fields = LinearLayout(ctx)
    fields.orientation = LinearLayout.VERTICAL
    fields.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
    root.addView(fields, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(ctx, 12) })

    val buttons = LinearLayout(ctx)
    buttons.orientation = LinearLayout.HORIZONTAL
    buttons.gravity = Gravity.CENTER_VERTICAL
    buttons.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
    root.addView(buttons, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(ctx, 16) })

    applySpaceMonoDigits(root)
    dlg.setContentView(root)
    dlg.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        setGravity(Gravity.BOTTOM)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        attributes = attributes.apply { dimAmount = 0.65f }
    }
    return Triple(dlg, fields, buttons)
}

fun Context.showNothingConfirm(
    title: String,
    message: String? = null,
    positive: String = "تایید",
    negative: String? = "لغو",
    onNegative: (() -> Unit)? = null,
    swipeDismiss: Boolean = true,
    onPositive: () -> Unit
) {
    val ctx = this
    val (dlg, fields, buttons) = ctx.buildNothingDialog(title, swipeDismiss)
    if (!message.isNullOrBlank()) {
        fields.addView(ctx.txt(message, 13f, NC.MUTED, 400).apply {
            gravity = Gravity.RIGHT
            setLineSpacing(dpf(ctx, 4f), 1f)
        })
    }
    addDialogButtons(ctx, buttons, dlg, positive, negative, onNegative) { onPositive() }
    if (onNegative != null) dlg.setOnCancelListener { onNegative.invoke() }
    dlg.showSmoothSheet()
}

fun Context.showNothingInput(
    title: String,
    initial: String = "",
    hint: String = "",
    multiline: Boolean = false,
    numeric: Boolean = false,
    positiveLabel: String = "ذخیره",
    negativeLabel: String? = "لغو",
    message: String? = null,
    password: Boolean = false,
    onSave: (String) -> Unit
) {
    val ctx = this
    val (dlg, fields, buttons) = ctx.buildNothingDialog(title, swipeDismiss = !multiline)
    if (!message.isNullOrBlank()) {
        fields.addView(ctx.txt(message, 13f, NC.MUTED, 400).apply {
            gravity = Gravity.RIGHT
            setLineSpacing(dpf(ctx, 4f), 1f)
        })
    }
    val et = makeField(ctx, hint, initial, numeric, multiline, password)
    fields.addView(et, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        if (multiline) dp(ctx, 130) else LinearLayout.LayoutParams.WRAP_CONTENT
    ))
    addDialogButtons(ctx, buttons, dlg, positiveLabel, negativeLabel) {
        onSave(et.text.toString().trim())
    }
    dlg.showSmoothSheet()
    et.requestFocus()
}

fun Context.showNothingMultiInput(
    title: String,
    fieldList: List<DialogField>,
    positiveLabel: String = "ثبت",
    negativeLabel: String? = "لغو",
    message: String? = null,
    onSave: (List<String>) -> Unit
) {
    val ctx = this
    val (dlg, fields, buttons) = ctx.buildNothingDialog(title)
    if (!message.isNullOrBlank()) {
        fields.addView(ctx.txt(message, 13f, NC.MUTED, 400).apply {
            gravity = Gravity.RIGHT
            setLineSpacing(dpf(ctx, 4f), 1f)
        })
    }
    val edits = ArrayList<EditText>()
    for ((idx, f) in fieldList.withIndex()) {
        val et = makeField(ctx, f.hint, f.initial, f.numeric, false, f.password)
        if (f.jalaliDatePicker && ctx is MainActivity) {
            et.inputType = InputType.TYPE_NULL
            et.isFocusable = false
            et.isFocusableInTouchMode = false
            et.showSoftInputOnFocus = false
            et.isClickable = true
            et.contentDescription = "انتخاب تاریخ با تقویم شمسی"
            et.setOnClickListener {
                val initialTs = System.currentTimeMillis()
                ctx.showJalaliDatePicker(initialTs) { selected ->
                    et.setText(Jalali.formatIso(selected).substringBefore(" "))
                }
            }
        }
        fields.addView(et, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { if (idx > 0) topMargin = dp(ctx, 8) })
        edits.add(et)
    }
    addDialogButtons(ctx, buttons, dlg, positiveLabel, negativeLabel) {
        onSave(edits.map { it.text.toString().trim() })
    }
    dlg.showSmoothSheet()
    edits.firstOrNull()?.requestFocus()
}

fun Context.showNothingList(
    title: String,
    items: List<String>,
    onSelect: (Int) -> Unit
) {
    val ctx = this
    val (dlg, fields, buttons) = ctx.buildNothingDialog(title)
    val col = LinearLayout(ctx)
    col.orientation = LinearLayout.VERTICAL
    col.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
    for ((idx, label) in items.withIndex()) {
        val row = ctx.txt(label, 14f, NC.WHITE, 400).apply {
            gravity = Gravity.RIGHT
            setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12))
            background = fieldBg(ctx)
            setOnClickListener {
                dlg.dismissSmoothSheet { onSelect(idx) }
            }
        }
        col.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { if (idx > 0) topMargin = dp(ctx, 6) })
    }
    fields.addView(col)
    val close = ctx.txt("بستن", 13f, NC.WHITE, 500).apply {
        isSingleLine = true
        gravity = Gravity.CENTER
        background = btnSecondaryBg(ctx)
        setPadding(0, dp(ctx, 11), 0, dp(ctx, 11))
        setOnClickListener { dlg.dismissSmoothSheet() }
    }
    buttons.addView(close, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ))
    dlg.showSmoothSheet()
}
