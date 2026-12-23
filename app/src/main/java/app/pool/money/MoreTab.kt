package app.pool.money

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

private const val MORE_ORDER_PREFS = "poolaam_me_tab"
private const val MORE_ORDER_KEY = "account_order"

internal fun MainActivity.buildMore(c: LinearLayout) {
    val act = this
    val prefs = getSharedPreferences(MORE_ORDER_PREFS, android.content.Context.MODE_PRIVATE)
    val accounts = Repo.accounts(this)
    val storedOrder = prefs.getString(MORE_ORDER_KEY, "").orEmpty()
        .split(",").mapNotNull { it.toLongOrNull() }
    val orderedAccounts = accounts.sortedBy { account ->
        val index = storedOrder.indexOf(account.id)
        if (index < 0) Int.MAX_VALUE else index
    }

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
        prefs.edit().putString(MORE_ORDER_KEY, ids.joinToString(",")).apply()
    }

    fun reorderAccount(accountId: Long) {
        val current = Repo.accounts(act)
        val order = current.sortedBy { a ->
            val idx = storedOrder.indexOf(a.id)
            if (idx < 0) Int.MAX_VALUE else idx
        }.toMutableList()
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
                setOnClickListener { reorderAccount(account.id) }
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
    val smsGranted = checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    val receiveGranted = checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    val notificationGranted = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    row("بانک‌ها و فرستنده‌های ناشناس", "message", "شناسایی فرستنده‌های جدید از پیامک‌های دریافتی") { pickBank() }
    row("دسترسی پیامک و اعلان‌ها", "check",
        "پیامک: ${if (smsGranted && receiveGranted) "فعال" else "غیرفعال"}  ·  اعلان: ${if (notificationGranted) "فعال" else "غیرفعال"}"
    ) { askPerms() }
    row("تنظیمات محدودشده اندروید", "lock", "Allow restricted settings") {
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
    row("پشتیبان‌گیری و بازیابی", "database", "در حال آماده‌سازی") {
        toast("این قابلیت هنوز پیاده‌سازی نشده است")
    }
    row("خروجی اکسل", "download", "در حال آماده‌سازی") {
        toast("این قابلیت هنوز پیاده‌سازی نشده است")
    }

    sectionTitle("امنیت")
    row("قفل برنامه با اثر انگشت", "fingerprint", "در حال آماده‌سازی") {
        toast("قفل برنامه هنوز پیاده‌سازی نشده است")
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
