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

/** Lightweight category maintenance, opened from the category picker. */
internal object TransactionCategoryManagementSheet {
    private const val BG = "#121212"
    private const val CARD = "#1A1A1A"
    private const val MUTED = "#858585"

    fun show(act: MainActivity, kind: String) {
        TransactionCategoryRepo.ensure(act)
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        var query = ""
        var editing: TransactionCategory? = null
        var draftName = ""
        var selectedIcon = "shapes"
        var movingSubcategory: TransactionCategory? = null

        fun bg(color: Int, radius: Float = 12f) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dpf(act, radius)
        }
        fun label(value: String, size: Float, color: Int = Color.WHITE, weight: Int = 400) =
            act.txt(value, size, color, weight)
        fun action(text: String, onClick: () -> Unit) = label(text, 11f, Color.parseColor("#BDBDBD"), 500).apply {
            gravity = Gravity.CENTER
            setPadding(dp(act, 8), dp(act, 7), dp(act, 8), dp(act, 7))
            background = bg(Color.parseColor("#292929"), 8f)
            setOnClickListener { onClick() }
        }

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

            val title = when {
                editing != null -> "ویرایش دسته‌بندی"
                movingSubcategory != null -> "انتقال زیردسته"
                else -> "مدیریت دسته‌ها"
            }
            root.addView(label(title, 17f, Color.WHITE, 600).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(act,7), 0, dp(act,12))
            })

            val scroll = ScrollView(act).apply { isFillViewport = false }
            val body = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            scroll.addView(body)
            root.addView(scroll, LinearLayout.LayoutParams(-1, dp(act,440)))

            if (editing != null) {
                val current = editing!!
                val name = EditText(act).apply {
                    hint = "نام دسته‌بندی"
                    setText(draftName)
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.parseColor(MUTED))
                    textSize = 14f
                    inputType = InputType.TYPE_CLASS_TEXT
                    background = bg(Color.parseColor(CARD))
                    setPadding(dp(act,14), dp(act,12), dp(act,14), dp(act,12))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draftName = s?.toString().orEmpty() }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }
                body.addView(name, LinearLayout.LayoutParams(-1, dp(act,50)).apply { bottomMargin = dp(act,12) })
                body.addView(label("آیکون", 12f, Color.parseColor(MUTED), 500).apply {
                    setPadding(0, 0, 0, dp(act,8))
                })
                // Reuse the category name field as the icon suggestion query.
                val iconGrid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
                body.addView(iconGrid, LinearLayout.LayoutParams(-1, -2))
                val parentContext = current.parentId?.let { parentId ->
                    TransactionCategoryRepo.categories(act, kind).firstOrNull { it.id == parentId }?.name
                }.orEmpty()
                val iconSearchHandler = android.os.Handler(android.os.Looper.getMainLooper())
                var iconSearchRunnable: Runnable? = null
                fun renderIconGrid(query: String) {
                    iconGrid.removeAllViews()
                    CategoryIconCatalog.rank(query, current.name + " " + parentContext).chunked(6).forEachIndexed { rowIndex, group ->
                        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR }
                        group.forEach { key ->
                            val cell = FrameLayout(act).apply {
                                background = bg(Color.parseColor(if (selectedIcon == key) "#343434" else CARD), 9f)
                                isClickable = true; isFocusable = true
                                alpha = if (rowIndex < 3) 0.82f else 1f
                                setOnClickListener { selectedIcon = key; render() }
                                addView(CategoryIconView(act, key), FrameLayout.LayoutParams(dp(act,22), dp(act,22), Gravity.CENTER))
                            }
                            row.addView(cell, LinearLayout.LayoutParams(0, dp(act,42), 1f).apply { leftMargin = dp(act,3); rightMargin = dp(act,3); bottomMargin = dp(act,6) })
                            if (rowIndex < 3) cell.animate().alpha(1f).setDuration(110L).start()
                        }
                        repeat(6 - group.size) { row.addView(View(act), LinearLayout.LayoutParams(0, dp(act,42), 1f)) }
                        iconGrid.addView(row)
                    }
                }
                name.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        draftName = s?.toString().orEmpty()
                        iconSearchRunnable?.let(iconSearchHandler::removeCallbacks)
                        val pending = Runnable { renderIconGrid(draftName) }
                        iconSearchRunnable = pending
                        iconSearchHandler.postDelayed(pending, 90L)
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
                renderIconGrid(draftName)
                body.addView(label("ذخیره", 14f, Color.BLACK, 600).apply {
                    gravity = Gravity.CENTER
                    background = bg(Color.WHITE)
                    setPadding(0, dp(act,13), 0, dp(act,13))
                    setOnClickListener {
                        if (TransactionCategoryRepo.updateCategory(act, current.id, draftName, selectedIcon)) {
                            editing = null
                            act.toast("تغییرات ذخیره شد")
                            render()
                        } else act.toast("نام تکراری است یا ذخیره انجام نشد")
                    }
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act,10) })
                body.addView(label("انصراف", 12f, Color.parseColor(MUTED), 500).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(act,12), 0, dp(act,5))
                    setOnClickListener { editing = null; render() }
                })
            } else if (movingSubcategory != null) {
                val child = movingSubcategory!!
                body.addView(label("انتقال «${child.name}» به دستهٔ دیگر", 13f, Color.parseColor(MUTED), 400)
                    .apply { setPadding(0, 0, 0, dp(act,10)) })
                TransactionCategoryRepo.categories(act, kind).filter { it.id != child.parentId }.forEach { parent ->
                    body.addView(label(parent.name, 14f, Color.WHITE, 500).apply {
                        background = bg(Color.parseColor(CARD))
                        setPadding(dp(act,12), dp(act,13), dp(act,12), dp(act,13))
                        setOnClickListener {
                            if (TransactionCategoryRepo.moveSubcategory(act, child.id, parent.id)) {
                                movingSubcategory = null
                                act.toast("زیردسته منتقل شد")
                                render()
                            } else act.toast("انتقال انجام نشد؛ احتمالاً نام تکراری است")
                        }
                    }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,7) })
                }
                body.addView(label("بازگشت", 12f, Color.parseColor(MUTED), 500).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(act,12), 0, dp(act,5))
                    setOnClickListener { movingSubcategory = null; render() }
                })
            } else {
                val searchableGroups = ArrayList<Triple<View, String, List<Pair<View, String>>>>()
                val emptyResult = label("موردی پیدا نشد", 13f, Color.parseColor(MUTED), 400).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(act,24), 0, dp(act,24))
                    visibility = View.GONE
                }
                fun applySearch(value: String) {
                    val q = value.trim()
                    var anyVisible = false
                    searchableGroups.forEach { (parentView, parentName, children) ->
                        val parentMatches = q.isBlank() || parentName.contains(q, true)
                        val childMatches = children.any { it.second.contains(q, true) }
                        parentView.visibility = if (parentMatches || childMatches) View.VISIBLE else View.GONE
                        if (parentView.visibility == View.VISIBLE) anyVisible = true
                        children.forEach { (childView, childName) ->
                            childView.visibility = if (parentMatches || childName.contains(q, true)) View.VISIBLE else View.GONE
                        }
                    }
                    emptyResult.visibility = if (anyVisible) View.GONE else View.VISIBLE
                }
                val search = EditText(act).apply {
                    hint = "جست‌وجوی دسته و زیردسته"
                    setText(query)
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.parseColor(MUTED))
                    textSize = 13f
                    isSingleLine = true
                    background = bg(Color.parseColor(CARD))
                    setPadding(dp(act,12), dp(act,9), dp(act,12), dp(act,9))
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            query = s?.toString().orEmpty()
                            applySearch(query)
                        }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }
                body.addView(search, LinearLayout.LayoutParams(-1, dp(act,44)).apply { bottomMargin = dp(act,12) })

                TransactionCategoryRepo.categories(act, kind).forEach { parent ->
                    val parentRow = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutDirection = View.LAYOUT_DIRECTION_RTL
                        background = bg(Color.parseColor(CARD))
                        setPadding(dp(act,10), dp(act,8), dp(act,10), dp(act,8))
                    }
                    parentRow.addView(label(parent.name, 13f, Color.WHITE, 600),
                        LinearLayout.LayoutParams(0, -2, 1f))
                    parentRow.addView(CategoryIconView(act, parent.iconKey), LinearLayout.LayoutParams(dp(act,22), dp(act,22)))
                    parentRow.addView(action("ویرایش") {
                        editing = parent; draftName = parent.name; selectedIcon = parent.iconKey; render()
                    }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(act,6) })
                    parentRow.addView(action("بایگانی") {
                        act.showNothingConfirm("بایگانی دسته", message = "دستهٔ «${parent.name}» بایگانی شود؟") {
                            if (TransactionCategoryRepo.archiveCategory(act, parent.id)) {
                                act.toast("دسته بایگانی شد")
                                render()
                            } else act.toast("ابتدا زیردسته‌های فعال را بایگانی کن")
                        }
                    }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(act,5) })
                    body.addView(parentRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,5) })

                    val childRows = ArrayList<Pair<View, String>>()
                    TransactionCategoryRepo.subcategories(act, parent.id).forEach { child ->
                        val row = LinearLayout(act).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutDirection = View.LAYOUT_DIRECTION_RTL
                            setPadding(dp(act,22), dp(act,6), dp(act,8), dp(act,6))
                        }
                        row.addView(label(child.name, 12f, Color.parseColor("#D0D0D0"), 400),
                            LinearLayout.LayoutParams(0, -2, 1f))
                        row.addView(action("ویرایش") {
                            editing = child; draftName = child.name; selectedIcon = child.iconKey; render()
                        })
                        row.addView(action("انتقال") {
                            movingSubcategory = child; render()
                        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(act,5) })
                        row.addView(action("بایگانی") {
                            act.showNothingConfirm("بایگانی زیردسته", message = "زیردستهٔ «${child.name}» بایگانی شود؟") {
                                if (TransactionCategoryRepo.archiveCategory(act, child.id)) {
                                    act.toast("زیردسته بایگانی شد")
                                    render()
                                } else act.toast("بایگانی انجام نشد")
                            }
                        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(act,5) })
                        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act,3) })
                        childRows.add(row to child.name)
                    }
                    searchableGroups.add(Triple(parentRow, parent.name, childRows))
                }
                body.addView(emptyResult, LinearLayout.LayoutParams(-1, -2))
                applySearch(query)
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
