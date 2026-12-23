package app.pool.money

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextWatcher
import android.text.Editable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal object TransactionCategorySheet {
    private const val BG = "#121212"
    private const val CARD = "#1A1A1A"
    private const val MUTED = "#858585"
    private const val WHITE = "#FFFFFF"
    private const val DIVIDER = "#262626"

    fun choose(
        act: MainActivity,
        kind: String,
        onPicked: (TransactionCategory, TransactionCategory?) -> Unit
    ) {
        TransactionCategoryRepo.ensure(act)
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        var createParent: TransactionCategory? = null
        var createMode = false
        var selectedIcon = "shapes"
        var selectedParent: TransactionCategory? = null
        var draftName = ""

        fun bg(color: Int, radius: Float = 12f) = GradientDrawable().apply {
            setColor(color); cornerRadius = dpf(act, radius)
        }
        fun label(value: String, size: Float, color: Int = Color.WHITE, weight: Int = 400) =
            act.txt(value, size, color, weight)
        fun finish(parent: TransactionCategory, child: TransactionCategory?) {
            dlg.dismiss()
            try {
                onPicked(parent, child)
            } catch (t: Throwable) {
                android.util.Log.e("CATEGORY_PICKER", "Applying selected category failed", t)
                val frame = t.stackTrace.firstOrNull { it.className.startsWith("app.pool.money.") }
                val detail = t.message?.take(90) ?: "بدون توضیح"
                val location = frame?.let { "${it.className.substringAfterLast('.') }.${it.methodName}:${it.lineNumber}" } ?: "محل نامشخص"
                act.toast("خطا: ${t.javaClass.simpleName}\n${detail}\n${location}")
            }
        }

        fun render() {
            val root = SwipeDismissSheetLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(BG))
                    cornerRadii = floatArrayOf(dpf(act,24f),dpf(act,24f),dpf(act,24f),dpf(act,24f),0f,0f,0f,0f)
                }
                setPadding(dp(act,20), dp(act,12), dp(act,20), dp(act,28))
            }
            root.onDismissRequest = { dlg.dismiss() }
            root.addView(FrameLayout(act).apply {
                addView(View(act).apply { background = bg(Color.parseColor("#444444"), 2f) },
                    FrameLayout.LayoutParams(dp(act,32), dp(act,3), Gravity.CENTER))
            }, LinearLayout.LayoutParams(-1, dp(act,14)))

            val title = when {
                createMode && createParent != null -> "افزودن زیردسته"
                createMode -> "افزودن دسته‌بندی"
                selectedParent != null -> "انتخاب زیردسته"
                else -> "انتخاب دسته‌بندی"
            }
            root.addView(label(title, 17f, Color.WHITE, 600).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(act,7), 0, dp(act,14))
            })

            val scroll = ScrollView(act).apply { isFillViewport = false }
            root.gestureExclusionView = scroll
            val body = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            scroll.addView(body)
            root.addView(scroll, LinearLayout.LayoutParams(-1, dp(act,420)))

            fun line() = View(act).apply { setBackgroundColor(Color.parseColor(DIVIDER)) }
            fun actionRow(text: String, iconKey: String, onClick: () -> Unit) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(dp(act,10), dp(act,9), dp(act,10), dp(act,9))
                    background = bg(Color.parseColor(CARD), 12f)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onClick() }
                }
                row.addView(label(text, 14f, Color.WHITE, 500), LinearLayout.LayoutParams(0, -2, 1f))
                val iconBox = FrameLayout(act).apply {
                    background = bg(Color.parseColor("#292929"), 9f)
                    addView(CategoryIconView(act, iconKey), FrameLayout.LayoutParams(dp(act,22), dp(act,22), Gravity.CENTER))
                }
                row.addView(iconBox, LinearLayout.LayoutParams(dp(act,40), dp(act,40)))
                body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,7) })
            }

            if (createMode) {
                val name = EditText(act).apply {
                    hint = if (createParent == null) "نام دسته‌بندی" else "نام زیردسته"
                    setTextColor(Color.WHITE); setHintTextColor(Color.parseColor(MUTED))
                    textSize = 14f; inputType = InputType.TYPE_CLASS_TEXT
                    setText(draftName)
                    background = bg(Color.parseColor(CARD), 12f)
                    setPadding(dp(act,14), dp(act,12), dp(act,14), dp(act,12))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draftName = s?.toString().orEmpty() }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }
                body.addView(name, LinearLayout.LayoutParams(-1, dp(act,50)).apply { bottomMargin = dp(act,12) })
                body.addView(label("انتخاب آیکون", 12f, Color.parseColor(MUTED), 500).apply {
                    setPadding(0, 0, 0, dp(act,9))
                })
                val iconSearch = EditText(act).apply {
                    hint = "جستجوی آیکون‌ها"
                    setTextColor(Color.WHITE); setHintTextColor(Color.parseColor(MUTED))
                    textSize = 12f; inputType = InputType.TYPE_CLASS_TEXT
                    background = bg(Color.parseColor(CARD), 10f)
                    setPadding(dp(act,12), dp(act,9), dp(act,12), dp(act,9))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                body.addView(iconSearch, LinearLayout.LayoutParams(-1, dp(act,42)).apply { bottomMargin = dp(act,9) })
                val iconGrid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
                body.addView(iconGrid, LinearLayout.LayoutParams(-1, -2))
                fun renderIconGrid(query: String) {
                    iconGrid.removeAllViews()
                    CategoryIconCatalog.rank(query, createParent?.name.orEmpty()).chunked(6).forEach { group ->
                        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
                        group.forEach { key ->
                            val cell = FrameLayout(act).apply {
                                background = bg(Color.parseColor(if (selectedIcon == key) "#343434" else CARD), 9f)
                                isClickable = true; isFocusable = true
                                alpha = 0.65f; translationY = dp(act,3).toFloat()
                                setOnClickListener { selectedIcon = key; render() }
                                addView(CategoryIconView(act, key), FrameLayout.LayoutParams(dp(act,22), dp(act,22), Gravity.CENTER))
                            }
                            row.addView(cell, LinearLayout.LayoutParams(0, dp(act,44), 1f).apply { leftMargin = dp(act,3); rightMargin = dp(act,3); bottomMargin = dp(act,6) })
                            cell.animate().alpha(1f).translationY(0f).setDuration(150L).start()
                        }
                        repeat(6 - group.size) { row.addView(View(act), LinearLayout.LayoutParams(0, dp(act,44), 1f)) }
                        iconGrid.addView(row)
                    }
                }
                iconSearch.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderIconGrid(s?.toString().orEmpty()) }
                    override fun afterTextChanged(s: Editable?) {}
                })
                renderIconGrid("")
                val save = label("ذخیره", 14f, Color.BLACK, 600).apply {
                    gravity = Gravity.CENTER
                    background = bg(Color.WHITE, 12f)
                    setPadding(0, dp(act,13), 0, dp(act,13))
                    setOnClickListener {
                        val value = draftName.trim()
                        if (value.isBlank()) { act.toast("نام را وارد کن"); return@setOnClickListener }
                        val id = if (createParent == null)
                            TransactionCategoryRepo.addCategory(act, value, selectedIcon, kind)
                        else TransactionCategoryRepo.addSubcategory(act, createParent!!.id, value, selectedIcon)
                        if (id <= 0L) { act.toast("این نام قبلاً استفاده شده یا ذخیره نشد"); return@setOnClickListener }
                        if (createParent == null) {
                            val parent = TransactionCategoryRepo.categories(act, kind).firstOrNull { it.id == id }
                            if (parent != null) finish(parent, null) else render()
                        } else {
                            val parent = createParent!!
                            val child = TransactionCategoryRepo.subcategories(act, parent.id).firstOrNull { it.id == id }
                            if (child != null) finish(parent, child) else render()
                        }
                    }
                }
                body.addView(save, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act,12) })
                val cancel = label("بازگشت", 13f, Color.parseColor(MUTED), 500).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(act,12), 0, dp(act,5))
                    setOnClickListener { createMode = false; render() }
                }
                body.addView(cancel)
            } else if (selectedParent != null) {
                val parent = selectedParent!!
                actionRow("بدون زیردسته", parent.iconKey) { finish(parent, null) }
                TransactionCategoryRepo.subcategories(act, parent.id).forEach { child ->
                    actionRow(child.name, child.iconKey) { finish(parent, child) }
                }
                actionRow("افزودن زیردسته", "plus") {
                    createParent = parent; createMode = true; selectedIcon = "shapes"; draftName = ""; render()
                }
                label("انتخاب دسته دیگر", 12f, Color.parseColor(MUTED), 500).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(act,13), 0, dp(act,8))
                    setOnClickListener { selectedParent = null; render() }
                }.also { body.addView(it, LinearLayout.LayoutParams(-1, -2)) }
            } else {
                TransactionCategoryRepo.categories(act, kind).forEach { category ->
                    actionRow(category.name, category.iconKey) {
                        try {
                            // Always open the subcategory screen, even when this parent
                            // has no children yet. Otherwise the user cannot reach the
                            // "Add subcategory" action to create the first one.
                            selectedParent = category
                            render()
                        } catch (t: Throwable) {
                            android.util.Log.e("CATEGORY_PICKER", "Loading subcategories failed", t)
                            act.toast("خطا در بازکردن دسته: ${t.javaClass.simpleName}")
                        }
                    }
                }
                actionRow("افزودن دسته‌بندی", "plus") {
                    createParent = null; createMode = true; selectedIcon = "shapes"; draftName = ""; render()
                }
                actionRow("مدیریت دسته‌ها", "shapes") {
                    dlg.dismiss()
                    TransactionCategoryManagementSheet.show(act, kind)
                }
            }

            dlg.setContentView(root)
            dlg.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
                setGravity(Gravity.BOTTOM)
                setWindowAnimations(0)
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                attributes = attributes.apply { dimAmount = 0.65f }
            }
        }

        dlg.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_UP) {
                when {
                    createMode -> {
                        createMode = false
                        createParent = null
                        draftName = ""
                        render()
                    }
                    selectedParent != null -> {
                        selectedParent = null
                        render()
                    }
                    else -> dlg.dismiss()
                }
                true
            } else false
        }

        render()
        dlg.show()
    }
}
