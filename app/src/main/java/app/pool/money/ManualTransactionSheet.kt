package app.pool.money

import android.app.Dialog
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
import android.widget.TextView

internal object ManualTransactionSheet {
    private const val BG = "#121212"
    private const val DIVIDER = "#1E1E1E"
    private const val MUTED = "#7A7A7A"
    private const val RED = "#E5202A"

    fun show(act: MainActivity) {
        val accounts = Repo.accounts(act)
        if (accounts.isEmpty()) {
            act.toast("اول یک حساب بانکی اضافه کن")
            return
        }

        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        var accountIndex = -1
        var type = "out"
        var category = ""
        var categoryId: Long? = null
        var subcategoryId: Long? = null
        var stage = 0

        fun bg(color: Int, radius: Float): GradientDrawable =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = dpf(act, radius)
            }

        fun label(value: String, size: Float, color: Int, weight: Int = 400): TextView =
            act.txt(value, size, color, weight)

        fun render() {
            val root = SwipeDismissSheetLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(BG))
                    cornerRadii = floatArrayOf(dpf(act,26f),dpf(act,26f),dpf(act,26f),dpf(act,26f),0f,0f,0f,0f)
                }
                setPadding(dp(act,20), dp(act,12), dp(act,20), dp(act,30))
            }
            root.onDismissRequest = { dlg.dismissSmoothSheet() }
            root.addView(FrameLayout(act).apply {
                addView(View(act).apply {
                    background = bg(Color.parseColor("#444444"), 2f)
                }, FrameLayout.LayoutParams(dp(act,32), dp(act,3), Gravity.CENTER))
            }, LinearLayout.LayoutParams(-1, dp(act,14)))

            val headings = listOf("انتخاب حساب", "نوع تراکنش", "دسته‌بندی", "جزئیات تراکنش")
            val titleRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(act,10), 0, dp(act,4))
            }
            titleRow.addView(label(headings[stage], PoolTypography.BODY, Color.parseColor(MUTED)).apply {
                typeface = act.fontText(400)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (stage > 0) {
                titleRow.addView(label("بازگشت", PoolTypography.CAPTION, Color.parseColor("#9A9A9A"), 500).apply {
                    setPadding(dp(act,12), dp(act,8), dp(act,4), dp(act,8))
                    setOnClickListener { stage--; render() }
                })
            }
            root.addView(titleRow)

            val body = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val scroll = object : ScrollView(act) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val limit = (act.resources.displayMetrics.heightPixels * 0.62f).toInt()
                    val available = View.MeasureSpec.getSize(heightMeasureSpec)
                    val cap = if (View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED) limit else minOf(limit, available)
                    super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST))
                }
            }.apply {
                isFillViewport = false
                clipToPadding = false
                addView(body)
            }
            root.addView(scroll, LinearLayout.LayoutParams(-1, -2))
            root.gestureExclusionView = scroll

            fun addChoice(text: String, selected: Boolean, textOffsetY: Int = 0, onClick: () -> Unit) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(0, 0, 0, 0)
                    setOnClickListener {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        onClick()
                    }
                }
                row.addView(label(text, PoolTypography.TITLE - 2f,
                    if (selected) Color.parseColor("#F2F2F2") else Color.parseColor("#9A9A9A")
                ).apply {
                    gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                    if (textOffsetY != 0) translationY = dp(act, textOffsetY).toFloat()
                }, LinearLayout.LayoutParams(0, dp(act,60), 1f).apply {
                    gravity = Gravity.CENTER_VERTICAL
                })
                val marker = View(act).apply {
                    background = GradientDrawable().apply {
                        setColor(if (selected) Color.parseColor(RED) else Color.TRANSPARENT)
                        setStroke(dp(act,1), if (selected) Color.parseColor(RED) else Color.parseColor("#555555"))
                        cornerRadius = dpf(act, 2f)
                    }
                }
                row.addView(marker, LinearLayout.LayoutParams(dp(act,8), dp(act,8)).apply {
                    marginStart = dp(act,12)
                })
                body.addView(row)
                body.addView(View(act).apply { setBackgroundColor(Color.parseColor(DIVIDER)) },
                    LinearLayout.LayoutParams(-1, dp(act,1)))
            }

            when (stage) {
                0 -> accounts.forEachIndexed { index, account ->
                    val detail = account.hint.takeLast(4).takeIf { it.isNotBlank() } ?: account.sender
                    addChoice("${account.name} · $detail", index == accountIndex) {
                        accountIndex = index
                        stage = 1
                        render()
                    }
                }
                1 -> listOf("هزینه / برداشت", "درآمد / واریز").forEachIndexed { index, text ->
                    addChoice(text, (index == 0 && type == "out") || (index == 1 && type == "in")) {
                        type = if (index == 0) "out" else "in"
                        stage = 2
                        render()
                    }
                }
                2 -> {
                    addChoice(category.ifBlank { "انتخاب دسته‌بندی و زیردسته" }, categoryId != null) {
                        TransactionCategorySheet.choose(act, if (type == "in") "income" else "expense") { parent, child ->
                            categoryId = parent.id
                            subcategoryId = child?.id
                            category = parent.name + (child?.let { "  ›  ${it.name}" } ?: "")
                            stage = 3
                            render()
                        }
                    }
                }
                3 -> {
                    var selectedDateTs = System.currentTimeMillis()
                    val date = Jalali.formatIso(selectedDateTs).substringBefore(" ")
                    val time = Jalali.formatTime(selectedDateTs)
                    val edits = listOf(
                        field(act, "مبلغ به تومان", numeric = true),
                        field(act, "توضیحات (اختیاری)"),
                        field(act, "انتخاب تاریخ", date),
                        field(act, "ساعت ۲۴ ساعته", time)
                    )
                    val dateField = edits[2].apply {
                        // Dates are selected from the shared in-app Jalali calendar, never typed.
                        inputType = InputType.TYPE_NULL
                        isFocusable = false
                        isFocusableInTouchMode = false
                        showSoftInputOnFocus = false
                        isClickable = true
                        contentDescription = "انتخاب تاریخ تراکنش"
                        setOnClickListener {
                            act.showJalaliDatePicker(selectedDateTs) { selected ->
                                selectedDateTs = selected
                                setText(Jalali.formatIso(selected).substringBefore(" "))
                            }
                        }
                    }
                    edits.forEachIndexed { index, edit ->
                        body.addView(edit, LinearLayout.LayoutParams(-1, dp(act,52)).apply {
                            if (index > 0) topMargin = dp(act,8)
                        })
                    }
                    val submit = label("ثبت تراکنش", PoolTypography.BODY, Color.BLACK, 500).apply {
                        gravity = Gravity.CENTER
                        background = bg(Color.WHITE, 12f)
                        setPadding(0, dp(act,13), 0, dp(act,13))
                        setOnClickListener {
                            val amountText = edits[0].text.toString().map { ch ->
                                when (ch.code) {
                                    in 0x06F0..0x06F9 -> ('0'.code + ch.code - 0x06F0).toChar()
                                    in 0x0660..0x0669 -> ('0'.code + ch.code - 0x0660).toChar()
                                    else -> ch
                                }
                            }.joinToString("").replace(",", "").replace("٬", "").trim()
                            val amount = amountText.toLongOrNull()
                            val timestamp = Jalali.parseManualDateTime(
                                edits[2].text.toString().trim(), edits[3].text.toString().trim()
                            )
                            if (amount == null || amount <= 0L) {
                                act.toast("مبلغ باید بیشتر از صفر باشد")
                                return@setOnClickListener
                            }
                            if (timestamp == null) {
                                act.toast("تاریخ یا ساعت معتبر نیست")
                                return@setOnClickListener
                            }
                            val account = accounts.getOrNull(accountIndex) ?: return@setOnClickListener
                            val description = edits[1].text.toString().trim()
                            val note = if (description.isBlank()) "تراکنش دستی · $category" else "$description · $category"
                            val id = Repo.insertTx(act, Tx(
                                id = 0L, accountId = account.id, ts = timestamp, type = type,
                                amount = amount, balance = null, fee = 0L, groupId = null,
                                status = "saved", raw = "manual", note = note, smsKey = null
                            ))
                            if (id > 0L) {
                                categoryId?.let { TransactionCategoryRepo.assign(act, id, it, subcategoryId) }
                                dlg.dismissSmoothSheet {
                                    act.toast("تراکنش دستی ثبت شد")
                                    act.refresh(true)
                                }
                            } else act.toast("ثبت تراکنش انجام نشد؛ دوباره تلاش کن")
                        }
                    }
                    body.addView(submit, LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(act,16)
                    })
                }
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

        fun makeField(hint: String, initial: String = "", numeric: Boolean = false): EditText =
            EditText(act).apply {
                background = bg(Color.parseColor("#1E1E1E"), 12f)
                setText(initial)
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor(MUTED))
                this.hint = hint
                textSize = PoolTypography.BODY
                typeface = if (numeric) act.fontMono() else act.fontText(400)
                gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
                setPadding(dp(act,12), dp(act,10), dp(act,12), dp(act,10))
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
                isSingleLine = true
            }

        // Local wrapper keeps field creation aligned with the report sheet's spacing.
        render()
        dlg.setCanceledOnTouchOutside(true)
        dlg.showSmoothSheet()
    }

    private fun field(act: MainActivity, hint: String, initial: String = "", numeric: Boolean = false): EditText =
        EditText(act).apply {
            val shape = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1E1E"))
                cornerRadius = dpf(act,12f)
            }
            background = shape
            setText(initial)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor(MUTED))
            this.hint = hint
            textSize = PoolTypography.BODY
            typeface = if (numeric) act.fontMono() else act.fontText(400)
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            setPadding(dp(act,12), dp(act,10), dp(act,12), dp(act,10))
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }
}
