package app.pool.money

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout

private fun accountSheetRoundBgTop(color: Int, radiusDp: Int): GradientDrawable {
    val radius = radiusDp * android.content.res.Resources.getSystem().displayMetrics.density
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
    }
}

internal fun MainActivity.buildMore(c: LinearLayout) {
    val act = this
    val prefs = getSharedPreferences(ACCOUNT_ORDER_PREFS, android.content.Context.MODE_PRIVATE)
    val accounts = Repo.accounts(this)
    val storedOrder = prefs.getString(ACCOUNT_ORDER_KEY, "").orEmpty()
        .split(",").mapNotNull { it.toLongOrNull() }
    val orderedAccounts = sortAccountsBySavedOrder(accounts, storedOrder)

    fun sectionTitle(title: String) {
        c.addView(txt(title, 11f, NC.MUTED, 500).apply {
            setPadding(0, dp(act, 17), 0, dp(act, 8))
        })
    }

    fun row(label: String, icon: String, detail: String = "", onClick: () -> Unit) {
        val line = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(act, 12), dp(act, 12), dp(act, 12), dp(act, 12))
            isClickable = true
            isFocusable = true
            background = tileBg()
            setOnClickListener { onClick() }
        }
        line.addView(IconView(act).apply { kind = icon; color = Color.parseColor("#BDBDBD") },
            LinearLayout.LayoutParams(dp(act, 22), dp(act, 22)).apply { marginEnd = dp(act, 10) })
        val labels = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        labels.addView(txt(label, 13f, NC.WHITE, 500))
        if (detail.isNotBlank()) labels.addView(txt(detail, 10f, NC.MUTED, 400).apply {
            setPadding(0, dp(act, 3), 0, 0)
        })
        line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(txt("‹", 22f, NC.MUTED, 300))
        c.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act, 5) })
    }

    fun saveOrder(ids: List<Long>) {
        prefs.edit().putString(ACCOUNT_ORDER_KEY, ids.joinToString(",")).apply()
    }

    // Account actions use the same bottom-sheet visual language as Report's account filter.
    fun showAccountManagementSheet(accountName: String, onSelect: (Int) -> Unit) {
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = SwipeDismissSheetLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = accountSheetRoundBgTop(ReportTokens.sheetBg, 26)
            setPadding(dp(act, 20), dp(act, 12), dp(act, 20), dp(act, 30))
        }
        root.addView(FrameLayout(act).apply {
            addView(View(act).apply { background = roundBg(Color.parseColor("#444444"), 0, 2) },
                FrameLayout.LayoutParams(dp(act, 32), dp(act, 3), Gravity.CENTER))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 14)))

        root.addView(txt("مدیریت حساب · $accountName", PoolTypography.BODY, ReportTokens.muted, 400).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(act, 10), 0, dp(act, 4))
        })

        val actions = listOf("تغییر نام حساب", "حذف حساب", "مرتب‌سازی", "انصراف")
        for ((idx, label) in actions.withIndex()) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, 0, 0, 0)
            }
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 60)
            )
            row.addView(txt(label, PoolTypography.TITLE - 2f,
                if (idx == 3) ReportTokens.muted else ReportTokens.text, 400).apply {
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(View(act).apply {
                background = roundBg(Color.TRANSPARENT, Color.parseColor("#555555"), 1)
            }, LinearLayout.LayoutParams(dp(act, 8), dp(act, 8)).apply {
                marginStart = dp(act, 12)
            })
            row.setOnClickListener {
                row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                dlg.dismissSmoothSheet { onSelect(idx) }
            }
            root.addView(row)
            if (idx < actions.lastIndex) {
                root.addView(View(act).apply { setBackgroundColor(Color.parseColor("#1E1E1E")) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 1)))
            }
        }
        root.onDismissRequest = { dlg.dismissSmoothSheet() }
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

    fun reorderAccount(accountId: Long) {
        val current = Repo.accounts(act)
        val order = sortAccountsBySavedOrder(current, storedOrder).toMutableList()
        val selected = order.indexOfFirst { it.id == accountId }
        if (selected < 0) return
        val choices = buildList {
            if (selected > 0) add("انتقال به بالاتر")
            if (selected < order.lastIndex) add("انتقال به پایین‌تر")
        }
        if (choices.isEmpty()) {
            toast("ترتیب حساب‌ها تغییری نمی‌کند")
            return
        }
        showNothingList("مرتب‌سازی · ${order[selected].name}", choices) { choice ->
            val target = if (selected > 0 && choice == 0) selected - 1 else selected + 1
            val item = order.removeAt(selected)
            order.add(target, item)
            saveOrder(order.map { it.id })
            toast("ترتیب حساب‌ها ذخیره شد")
            refresh(false)
        }
    }

    fun addAccountChoice() {
        val options = mutableListOf("افزودن حساب بانکی از پیامک‌ها")
        val hasCash = accounts.any { it.sender == "manual" }
        if (!hasCash) options.add("افزودن حساب نقدی")
        showNothingList("افزودن حساب", options) { choice ->
            if (choice == 0) {
                if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) pickBank()
                else showNothingConfirm("دسترسی پیامک", message = "برای شناسایی حساب بانکی، ابتدا اجازه خواندن پیامک لازم است.", positive = "فعال‌سازی") { askPerms() }
            } else if (!hasCash) {
                val id = Repo.addAccount(act, "نقد", "manual", "")
                if (id > 0L) {
                    toast("حساب نقدی اضافه شد")
                    refresh(false)
                } else toast("افزودن حساب انجام نشد")
            }
        }
    }

    // No page title: this tab follows the same headerless layout as the other tabs.
    sectionTitle("حساب‌ها")
    val accountCard = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = cardBg()
        setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8))
    }
    if (orderedAccounts.isEmpty()) {
        accountCard.addView(txt("هنوز حسابی ثبت نشده", 12f, NC.MUTED, 400).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(act, 18), 0, dp(act, 18))
        })
    } else {
        orderedAccounts.forEachIndexed { index, account ->
            val item = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(act, 4), dp(act, 9), dp(act, 4), dp(act, 9))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    showAccountManagementSheet(account.name) { action ->
                        when (action) {
                            0 -> showNothingInput("تغییر نام حساب", initial = account.name, hint = "نام جدید") { raw ->
                                val name = raw.trim()
                                if (name.isBlank()) toast("نام حساب نمی‌تواند خالی باشد")
                                else if (Repo.renameAccount(act, account.id, name)) {
                                    toast("نام حساب تغییر کرد")
                                    refresh(false)
                                } else toast("تغییر نام حساب انجام نشد")
                            }
                            1 -> {
                                if (Repo.deleteAccountIfEmpty(act, account.id)) {
                                    toast("حساب حذف شد")
                                    refresh(false)
                                } else {
                                    showNothingConfirm(
                                        "امکان حذف حساب نیست",
                                        message = "این حساب تراکنش دارد؛ برای حفظ سوابق مالی، حذف آن مجاز نیست.",
                                        positive = "متوجه شدم"
                                    ) {}
                                }
                            }
                            2 -> reorderAccount(account.id)
                        }
                    }
                }
            }
            item.addView(IconView(act).apply {
                kind = if (account.sender == "manual") "wallet" else "bank"
                color = NC.WHITE
            }, LinearLayout.LayoutParams(dp(act, 28), dp(act, 28)).apply { marginEnd = dp(act, 10) })
            val names = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            names.addView(txt(account.name, 13f, NC.WHITE, 500))
            names.addView(txt(if (account.sender == "manual") "ثبت دستی" else "خواندن پیامک فعال", 10f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 3), 0, 0)
            })
            item.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(mono("${Money.fmt(Repo.accountBalance(act, account.id))} تومان", 11f, NC.WHITE, false))
            accountCard.addView(item)
            if (index != orderedAccounts.lastIndex) accountCard.addView(View(act).apply {
                setBackgroundColor(Color.parseColor("#242424"))
            }, LinearLayout.LayoutParams(-1, dp(act, 1)))
        }
    }
    val accountActions = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(0, dp(act, 10), 0, dp(act, 2))
    }
    accountActions.addView(txt("+ افزودن حساب", 12f, NC.WHITE, 500).apply {
        setPadding(dp(act, 4), dp(act, 6), dp(act, 4), dp(act, 6))
        setOnClickListener { addAccountChoice() }
    }, LinearLayout.LayoutParams(0, -2, 1f))
    accountActions.addView(txt("↕ مرتب‌سازی", 11f, NC.MUTED, 500).apply {
        setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
        setOnClickListener {
            if (orderedAccounts.isEmpty()) toast("حسابی برای مرتب‌سازی وجود ندارد")
            else showNothingList("انتخاب حساب برای جابه‌جایی", orderedAccounts.map { it.name }) { i ->
                reorderAccount(orderedAccounts[i].id)
            }
        }
    })
    accountCard.addView(accountActions)
    c.addView(accountCard)

    sectionTitle("پیامک و دسترسی‌ها")

    fun permissionSwitchRow(
        label: String,
        description: String,
        icon: String,
        enabled: Boolean,
        onToggle: (Boolean) -> Unit
    ) {
        var checked = enabled
        val line = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(act, 12), dp(act, 11), dp(act, 12), dp(act, 11))
            background = tileBg()
        }
        line.addView(IconView(act).apply { kind = icon; color = Color.parseColor("#BDBDBD") },
            LinearLayout.LayoutParams(dp(act, 22), dp(act, 22)).apply { marginEnd = dp(act, 10) })
        val labels = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        labels.addView(txt(label, 13f, NC.WHITE, 500))
        labels.addView(txt(description, 10f, NC.MUTED, 400).apply {
            setPadding(0, dp(act, 3), 0, 0)
        })
        line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))

        val switch = android.widget.FrameLayout(act)
        val switchW = dp(act, 44)
        val knobW = dp(act, 18)
        val inset = dp(act, 4)
        val track = View(act).apply {
            background = android.graphics.drawable.GradientDrawable().apply { setColor(if (checked) Color.WHITE else Color.rgb(48, 48, 48)); cornerRadius = dp(act, 9).toFloat() }
        }
        val knob = View(act).apply {
            background = android.graphics.drawable.GradientDrawable().apply { setColor(if (checked) Color.BLACK else Color.rgb(130, 130, 130)); cornerRadius = dp(act, 6).toFloat() }
        }
        switch.addView(track, android.widget.FrameLayout.LayoutParams(switchW, dp(act, 26)))
        switch.addView(knob, android.widget.FrameLayout.LayoutParams(knobW, dp(act, 18),
            Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = inset })
        if (checked) knob.translationX = (switchW - knobW - inset - inset).toFloat()

        fun animateTo(value: Boolean) {
            checked = value
            val targetX = if (checked) (switchW - knobW - inset - inset).toFloat() else 0f
            android.animation.ValueAnimator.ofFloat(knob.translationX, targetX).apply {
                duration = 300L
                interpolator = android.view.animation.PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
                addUpdateListener { a -> knob.translationX = a.animatedValue as Float }
                start()
            }
            val from = if (checked) Color.rgb(48, 48, 48) else Color.WHITE
            val to = if (checked) Color.WHITE else Color.rgb(48, 48, 48)
            android.animation.ValueAnimator.ofObject(android.animation.ArgbEvaluator(), from, to).apply {
                duration = 300L
                addUpdateListener { a -> track.background = android.graphics.drawable.GradientDrawable().apply { setColor(a.animatedValue as Int); cornerRadius = dp(act, 9).toFloat() } }
                start()
            }
            knob.background = android.graphics.drawable.GradientDrawable().apply { setColor(if (checked) Color.BLACK else Color.rgb(130, 130, 130)); cornerRadius = dp(act, 6).toFloat() }
        }
        switch.isClickable = true
        switch.isFocusable = true
        switch.setOnClickListener {
            val requested = !checked
            animateTo(requested)
            onToggle(requested)
        }
        line.setOnClickListener { switch.performClick() }
        line.addView(switch, LinearLayout.LayoutParams(switchW, dp(act, 26)))
        c.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act, 5) })
    }

    val smsGranted = checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    val notificationGranted = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    row("بانک‌ها و فرستنده‌های ناشناس", "message", "شناسایی فرستنده‌های جدید از پیامک‌های دریافتی") { pickBank() }
    permissionSwitchRow("دسترسی پیامک", "خواندن پیامک‌ها و ثبت خودکار تراکنش‌ها", "message", smsGranted) { turnOn ->
        if (turnOn) {
            requestPermissions(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS), 1)
        } else {
            toast("برای غیرفعال‌کردن دسترسی پیامک، آن را از تنظیمات اندروید لغو کن")
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            })
        }
    }
    permissionSwitchRow("دسترسی اعلان‌ها", "نمایش یادآوری‌ها و اعلان‌های برنامه", "bell", notificationGranted) { turnOn ->
        if (Build.VERSION.SDK_INT < 33) return@permissionSwitchRow
        if (turnOn) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 703)
        } else {
            toast("برای غیرفعال‌کردن اعلان‌ها، آن‌ها را از تنظیمات اندروید خاموش کن")
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            })
        }
    }
    row("تنظیمات محدودشده اندروید", "lock", "برای فعال‌سازی، از تنظیمات اندروید اقدام کن") {
        toast("از صفحه اطلاعات برنامه، منوی تنظیمات محدودشده را باز کن")
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        })
    }

    sectionTitle("مدیریت داده‌ها")
    row("دسته‌ها و برچسب‌ها", "layers", "مدیریت دسته‌بندی‌های هزینه و درآمد") {
        showNothingList("مدیریت دسته‌ها", listOf("دسته‌های هزینه", "دسته‌های درآمد")) { index ->
            TransactionCategoryManagementSheet.show(act, if (index == 0) "out" else "in")
        }
    }
    val autoBackupState = if (AutomaticBackup.isEnabled(act)) "خودکار روشن" else "خودکار خاموش"
    val driveBackupState = if (AutomaticBackup.driveConnected(act)) "Google Drive متصل" else "Google Drive هنوز متصل نیست"
    row("پشتیبان‌گیری خودکار", "database", "$autoBackupState · $driveBackupState\n${AutomaticBackup.status(act)}") {
        val actions = listOf(
            "اتصال یا تغییر پوشه Google Drive",
            "اجرای پشتیبان‌گیری همین حالا",
            "بازیابی آخرین نسخه محلی",
            if (AutomaticBackup.isEnabled(act)) "خاموش‌کردن پشتیبان‌گیری خودکار" else "روشن‌کردن پشتیبان‌گیری خودکار"
        )
        showNothingList("پشتیبان‌گیری خودکار", actions) { choice ->
            when (choice) {
                0 -> chooseAutomaticBackupFolder()
                1 -> {
                    AutomaticBackup.runNow(act)
                    toast("پشتیبان‌گیری در پس‌زمینه آغاز شد")
                }
                2 -> restoreLatestAutomaticBackup()
                3 -> {
                    val enabled = !AutomaticBackup.isEnabled(act)
                    AutomaticBackup.setEnabled(act, enabled)
                    if (enabled) toast("پشتیبان‌گیری خودکار فعال شد")
                    else toast("پشتیبان‌گیری خودکار غیرفعال شد")
                    refresh(true)
                }
            }
        }
    }
    row("پشتیبان‌گیری و بازیابی دستی", "database", "ساخت فایل SQLite بدون رمز یا بازیابی از فایل انتخابی") {
        showNothingList("پشتیبان‌گیری و بازیابی دستی", listOf("ساخت نسخه پشتیبان", "بازیابی نسخه پشتیبان")) { choice ->
            if (choice == 0) chooseBackupDestination() else chooseBackupSource()
        }
    }
    row("خروجی اکسل", "download", "خروجی اطلاعات مالی در فایل Excel با امکان تعیین بازه تاریخ") {
        chooseExcelDestination()
    }

    sectionTitle("امنیت")
    row(
        "قفل برنامه با اثر انگشت",
        "fingerprint",
        if (AppLock.isEnabled(act)) "فعال؛ هنگام بازگشت به برنامه احراز هویت لازم است"
        else "برای محافظت از اطلاعات مالی برنامه را قفل کن"
    ) {
        act.configureAppLock()
    }

    sectionTitle("یادآورها")
    val activeInsts = ExtraDb.insts(act)
    val enabledReminders = activeInsts.count { it.remindBefore || it.remindDue || it.remindAfter }
    row("یادآور اقساط", "bell",
        if (activeInsts.isEmpty()) "قسط فعالی برای یادآوری وجود ندارد"
        else "$enabledReminders قسط با یادآور فعال از ${activeInsts.size} قسط فعال"
    ) {
        tab = 2
        refresh(true)
    }
}
