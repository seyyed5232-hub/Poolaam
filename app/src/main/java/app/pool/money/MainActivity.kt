package app.pool.money

import android.Manifest
import androidx.fragment.app.FragmentActivity
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : FragmentActivity() {

    internal var tab = 0
    internal var installmentsMode = "قسط"
    internal var installmentsHistoryOpen = false
    internal var installmentsHistoryFilter = "همه"
    internal var reportMode = "ماه"
    internal var reportAccFilter: Long? = null
    internal var searchQuery = ""
    internal var personLedgerFilter = "همه"
    private lateinit var root: LinearLayout
    private lateinit var contentHost: FrameLayout
    private var bottomNav: BottomNavBar? = null
    private var lastRenderedTab: Int? = null
    private var backupOperationRunning = false
    private var excelFromTs: Long? = null
    private var excelToTsExclusive: Long? = null
    private var appUnlocked = false
    private var authPromptActive = false
    private var lockCover: View? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        AutomaticBackup.ensureScheduled(this)
        DatabaseBackup.clearAbandonedPreparedRestore(this)
        ExtraDb.ensure(this)
        Notifier.ensureChannel(this)
        InstallmentReminderScheduler.ensureChannel(this)
        val restoreResult = DatabaseBackup.consumeRestoreResult(this)
        if (restoreResult?.status == "success") {
            restoreResult.oldInstallmentIds.forEach { InstallmentReminderScheduler.cancelFor(this, it) }
        }
        InstallmentReminderScheduler.scheduleAll(this)
        when (restoreResult?.status) {
            "success" -> Toast.makeText(this, "بازیابی اطلاعات با موفقیت انجام شد", Toast.LENGTH_LONG).show()
            "failed" -> Toast.makeText(this, "بازیابی انجام نشد؛ اطلاعات قبلی حفظ شده‌اند", Toast.LENGTH_LONG).show()
        }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(NC.BG)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        contentHost = FrameLayout(this)
        root.addView(
            contentHost,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        buildNavBar()
        setContentView(root)
        appUnlocked = !AppLock.isEnabled(this)

        if (!AppLock.isEnabled(this)) handleIntent(intent)
        refresh(false)
        if (AppLock.isEnabled(this)) showLockCover()
        else requestNotificationPermissionIfNeeded()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab == 2 && installmentsHistoryOpen) {
            installmentsHistoryOpen = false
            refresh(true)
        } else {
            super.onBackPressed()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!AppLock.isEnabled(this) || appUnlocked) handleIntent(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            8104 -> {
                try {
                    AutomaticBackup.saveDriveFolder(applicationContext, uri, data?.flags ?: 0)
                    toast("پوشه Google Drive متصل شد؛ پشتیبان‌گیری خودکار آغاز می‌شود")
                } catch (_: Exception) {
                    toast("اتصال پوشه انجام نشد؛ دوباره تلاش کن")
                }
            }
            8101 -> {
                if (backupOperationRunning) {
                    toast("عملیات دیگری در حال اجراست؛ کمی بعد دوباره تلاش کن")
                    return
                }
                backupOperationRunning = true
                Thread {
                    val success = try {
                        DatabaseBackup.writeBackup(applicationContext, uri)
                        true
                    } catch (_: Exception) {
                        false
                    }
                    runOnUiThread {
                        backupOperationRunning = false
                        if (success) toast("نسخه پشتیبان ذخیره و سلامت آن بررسی شد")
                        else toast("ساخت یا بررسی نسخه پشتیبان ناموفق بود؛ فایل را قابل اعتماد فرض نکن")
                    }
                }.start()
            }
            8102 -> {
                if (backupOperationRunning) {
                    toast("عملیات دیگری در حال اجراست")
                    return
                }
                backupOperationRunning = true
                toast("در حال بررسی نسخه پشتیبان…")
                Thread {
                    val staged = try {
                        DatabaseBackup.stageRestore(applicationContext, uri)
                    } catch (_: Exception) {
                        DatabaseBackup.cancelPendingRestore(applicationContext)
                        false
                    }
                    runOnUiThread {
                        backupOperationRunning = false
                        if (!staged) {
                            toast("فایل پشتیبان خراب، رمزگذاری‌شده یا ناسازگار است؛ اطلاعات فعلی تغییری نکرد")
                        } else {
                            showNothingConfirm(
                                title = "تأیید نهایی بازیابی",
                                message = "سلامت فایل و جدول‌های ضروری بررسی شد. با تأیید، اطلاعات فعلی با اطلاعات این نسخه جایگزین می‌شوند. تا پایان بررسی، نسخه فعلی حفظ می‌شود.",
                                positive = "بستن و بازیابی",
                                negative = "انصراف",
                                onNegative = { DatabaseBackup.cancelPendingRestore(this) },
                                swipeDismiss = false
                            ) {
                                if (backupOperationRunning) return@showNothingConfirm
                                backupOperationRunning = true
                                Thread {
                                    val committed = try {
                                        DatabaseBackup.commitPreparedRestore(applicationContext)
                                        true
                                    } catch (_: Exception) {
                                        DatabaseBackup.cancelPendingRestore(applicationContext)
                                        false
                                    }
                                    runOnUiThread {
                                        backupOperationRunning = false
                                        if (committed) {
                                            finishAffinity()
                                            android.os.Process.killProcess(android.os.Process.myPid())
                                        } else {
                                            toast("آماده‌سازی بازیابی کامل نشد؛ اطلاعات فعلی دست‌نخورده ماند")
                                        }
                                    }
                                }.start()
                            }
                        }
                    }
                }.start()
            }
            8103 -> {
                try {
                    ExcelExport.write(this, uri, excelFromTs, excelToTsExclusive)
                    toast("فایل اکسل با موفقیت ذخیره شد")
                } catch (_: Exception) {
                    toast("ساخت فایل اکسل انجام نشد")
                }
            }
        }
    }

    internal fun chooseAutomaticBackupFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 8104)
    }

    internal fun restoreLatestAutomaticBackup() {
        if (backupOperationRunning) {
            toast("عملیات دیگری در حال اجراست")
            return
        }
        val backup = AutomaticBackup.latestLocalBackup(this)
        if (backup == null) {
            toast("هنوز نسخه پشتیبان محلی ساخته نشده است")
            return
        }
        backupOperationRunning = true
        toast("در حال بررسی نسخه پشتیبان محلی…")
        Thread {
            val staged = try {
                DatabaseBackup.stageRestore(applicationContext, Uri.fromFile(backup))
            } catch (_: Exception) {
                DatabaseBackup.cancelPendingRestore(applicationContext)
                false
            }
            runOnUiThread {
                backupOperationRunning = false
                if (!staged) {
                    toast("نسخه محلی خراب یا ناسازگار است؛ اطلاعات فعلی تغییری نکرد")
                } else {
                    showNothingConfirm(
                        title = "بازیابی نسخه محلی",
                        message = "سلامت آخرین نسخه پشتیبان محلی بررسی شد. با تأیید، اطلاعات فعلی جایگزین می‌شوند. نسخه فعلی تا پایان بررسی حفظ می‌شود.",
                        positive = "بستن و بازیابی",
                        negative = "انصراف",
                        onNegative = { DatabaseBackup.cancelPendingRestore(this) },
                        swipeDismiss = false
                    ) {
                        if (backupOperationRunning) return@showNothingConfirm
                        backupOperationRunning = true
                        Thread {
                            val committed = try {
                                DatabaseBackup.commitPreparedRestore(applicationContext)
                                true
                            } catch (_: Exception) {
                                DatabaseBackup.cancelPendingRestore(applicationContext)
                                false
                            }
                            runOnUiThread {
                                backupOperationRunning = false
                                if (committed) {
                                    finishAffinity()
                                    android.os.Process.killProcess(android.os.Process.myPid())
                                } else toast("بازیابی کامل نشد؛ اطلاعات فعلی حفظ شدند")
                            }
                        }.start()
                    }
                }
            }
        }.start()
    }

    internal fun chooseBackupDestination() {
        if (backupOperationRunning) {
            toast("عملیات دیگری در حال اجراست")
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.sqlite3"
            putExtra(Intent.EXTRA_TITLE, "Poolaam_Backup.db")
        }
        startActivityForResult(intent, 8101)
    }

    internal fun chooseBackupSource() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, 8102)
    }

    internal fun chooseExcelDestination() {
        showNothingMultiInput(
            "بازه تاریخ خروجی اکسل",
            listOf(
                DialogField("از تاریخ شمسی (اختیاری)", jalaliDatePicker = true),
                DialogField("تا تاریخ شمسی (اختیاری)", jalaliDatePicker = true)
            )
        ) { values ->
            fun parseDate(raw: String): Long? {
                val normalized = raw.trim().map { ch ->
                    when (ch) {
                        in '\u06F0'..'\u06F9' -> ('0'.code + ch.code - '\u06F0'.code).toChar()
                        in '\u0660'..'\u0669' -> ('0'.code + ch.code - '\u0660'.code).toChar()
                        else -> ch
                    }
                }.joinToString("")
                val parts = normalized.split('/')
                if (parts.size != 3) return null
                val year = parts[0].toIntOrNull() ?: return null
                val month = parts[1].toIntOrNull() ?: return null
                val day = parts[2].toIntOrNull() ?: return null
                return try { Jalali.toMillis(year, month, day) } catch (_: Exception) { null }
            }
            val fromText = values.getOrElse(0) { "" }.trim()
            val toText = values.getOrElse(1) { "" }.trim()
            val from = if (fromText.isBlank()) null else parseDate(fromText)
            val toStart = if (toText.isBlank()) null else parseDate(toText)
            if ((fromText.isNotBlank() && from == null) || (toText.isNotBlank() && toStart == null)) {
                toast("تاریخ را به شکل سال/ماه/روز شمسی وارد کن؛ مثال: ۱۴۰۵/۰۹/۰۱")
                return@showNothingMultiInput
            }
            if (from != null && toStart != null && from > toStart) {
                toast("تاریخ شروع نباید بعد از تاریخ پایان باشد")
                return@showNothingMultiInput
            }
            excelFromTs = from
            excelToTsExclusive = toStart?.let { start ->
                java.util.Calendar.getInstance().apply { timeInMillis = start; add(java.util.Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            }
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                putExtra(Intent.EXTRA_TITLE, "Poolaam_Export.xlsx")
            }
            startActivityForResult(intent, 8103)
        }
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.isEnabled(this) && !appUnlocked) {
            showLockCover()
            if (!authPromptActive) authenticateToUnlock()
            return
        }
        handleIntent(intent)
        if (tab == 0 || tab >= 3) refresh(false) else updateNav(false)
    }

    override fun onStop() {
        if (AppLock.isEnabled(this)) {
            appUnlocked = false
            showLockCover()
        }
        super.onStop()
    }

    private fun showLockCover() {
        if (lockCover != null || !::contentHost.isInitialized) return
        val cover = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(this@MainActivity, 28), dp(this@MainActivity, 24),
                dp(this@MainActivity, 28), dp(this@MainActivity, 24))
        }
        panel.addView(IconView(this).apply {
            kind = "fingerprint"
            color = Color.WHITE
        }, LinearLayout.LayoutParams(dp(this, 64), dp(this, 64)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(this@MainActivity, 22)
        })
        panel.addView(txt("Poolaam قفل است", 18f, NC.WHITE, 600).apply {
            gravity = Gravity.CENTER
        })
        panel.addView(txt("برای مشاهده اطلاعات مالی، هویت خود را تأیید کن", 12f, NC.MUTED, 400).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(this@MainActivity, 10), 0, dp(this@MainActivity, 22))
        })
        panel.addView(txt("باز کردن قفل", 14f, Color.BLACK, 600).apply {
            gravity = Gravity.CENTER
            setPadding(dp(this@MainActivity, 28), dp(this@MainActivity, 12),
                dp(this@MainActivity, 28), dp(this@MainActivity, 12))
            background = roundBg(Color.WHITE, 0, 24)
            isClickable = true
            isFocusable = true
            setOnClickListener { authenticateToUnlock() }
        })
        cover.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        contentHost.addView(cover, FrameLayout.LayoutParams(-1, -1))
        lockCover = cover
        bottomNav?.visibility = View.INVISIBLE
    }

    private fun hideLockCover() {
        lockCover?.let { contentHost.removeView(it) }
        lockCover = null
        bottomNav?.visibility = View.VISIBLE
    }

    private fun authenticateToUnlock() {
        if (authPromptActive || appUnlocked || !AppLock.isEnabled(this)) return
        authPromptActive = true
        AppLock.authenticate(
            this,
            onSuccess = {
                authPromptActive = false
                appUnlocked = true
                hideLockCover()
                handleIntent(intent)
                if (tab == 0 || tab >= 3) refresh(false) else updateNav(false)
                requestNotificationPermissionIfNeeded()
            },
            onError = { message ->
                authPromptActive = false
                if (message != "لغو شد") toast(message)
            }
        )
    }

    internal fun configureAppLock() {
        val enable = !AppLock.isEnabled(this)
        if (enable) {
            when (AppLock.biometricStatus(this)) {
                androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS -> Unit
                androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                    showNothingConfirm(
                        "ثبت اثر انگشت",
                        message = "برای فعال‌کردن قفل Poolaam، ابتدا در تنظیمات گوشی اثر انگشت ثبت کن.",
                        positive = "رفتن به تنظیمات"
                    ) {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                startActivity(Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                                    androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
                                ))
                            } else {
                                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                            }
                        } catch (_: Exception) {
                            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        }
                    }
                    return
                }
                androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                    toast("این گوشی حسگر اثر انگشت سازگار ندارد")
                    return
                }
                else -> {
                    toast("حسگر اثر انگشت فعلاً در دسترس نیست")
                    return
                }
            }
        }
        AppLock.authenticate(
            this,
            onSuccess = {
                AppLock.setEnabled(this, enable)
                appUnlocked = true
                if (!enable) hideLockCover()
                toast(if (enable) "قفل برنامه فعال شد" else "قفل برنامه غیرفعال شد")
                refresh(false)
            },
            onError = { message ->
                if (message != "لغو شد") toast(message)
            }
        )
    }

    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra("open_installments", false) == true) {
            i.removeExtra("open_installments")
            tab = 2
            refresh(false)
            updateNav(false)
            return
        }
        val id = i?.getLongExtra("open_tx_id", -1L) ?: -1L
        if (id >= 0) {
            i?.removeExtra("open_tx_id")
            tab = 0
            refresh(false)
            updateNav(false)
            window.decorView.post { openTxById(id) }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) return
        val prefs = getSharedPreferences("poolaam_permissions", MODE_PRIVATE)
        if (!prefs.getBoolean("notification_permission_requested", false)) {
            prefs.edit().putBoolean("notification_permission_requested", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 703)
        }
    }

    private fun openTxById(id: Long) {
        val list = Repo.txs(this, 500)
        val t = list.firstOrNull { it.id == id } ?: list.firstOrNull { it.groupId == id }
        if (t != null) {
            val accName = Repo.accounts(this).firstOrNull { it.id == t.accountId }?.name ?: "حساب"
            showTxDialog(t, accName)
        }
    }

    private fun buildNavBar() {
        val divider = View(this)
        divider.setBackgroundColor(Color.parseColor("#1F1F1F"))
        root.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1))
        )

        val navBar = BottomNavBar(this)
        val navTabs = BottomNavHelper.buildTabs(this)
        navBar.populate(navTabs, tab.coerceIn(0, 3))
        navBar.onTabSelected = { idx ->
            if (idx != 2) installmentsHistoryOpen = false
            tab = idx
            refresh(true)
        }
        root.addView(
            navBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        bottomNav = navBar
    }

    internal fun updateNav(animate: Boolean) {
        val nb = bottomNav ?: return
        if (nb.activeIndex != tab) {
            nb.selectTab(tab.coerceIn(0, 3))
        }
        nb.updateTabs(BottomNavHelper.buildTabs(this))
    }

    internal fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    internal fun refresh(animate: Boolean = false, preserveScrollY: Int? = null) {
        // Rebuilding a tab replaces its ScrollView. Keep the current vertical
        // position for same-tab data updates (payments, edits, settlements),
        // but start at the top when the user actually switches tabs.
        val sameTabRefresh = lastRenderedTab == tab
        val previousScroll = contentHost.getChildAt(0) as? ScrollView
        val targetScrollY = preserveScrollY
            ?: if (sameTabRefresh) previousScroll?.scrollY else 0
        val scroll = ScrollView(this).apply {
            setBackgroundColor(NC.BG)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isSmoothScrollingEnabled = false
        }
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val pad = dp(this, 18)
        content.setPadding(pad, dp(this, 14), pad, dp(this, 24))

        when (tab) {
            0 -> buildHome(content)
            1 -> buildReport(content)
            2 -> buildInstallments(content)
            else -> buildMore(content)
        }

        applySpaceMonoDigits(content)

        // padding پایین برای اینکه محتوا زیر نوار جدید نره (ارتفاع نوار ~100dp)
        content.addView(View(this), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(this, 110)
        ))

        scroll.addView(content)
        contentHost.removeAllViews()
        contentHost.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        // Restore before the replacement view's first draw, avoiding even
        // a one-frame flash at scroll position zero.
        if (targetScrollY != null && targetScrollY > 0) {
            val observer = scroll.viewTreeObserver
            observer.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (scroll.viewTreeObserver.isAlive) {
                        scroll.viewTreeObserver.removeOnPreDrawListener(this)
                    }
                    scroll.scrollTo(0, targetScrollY.coerceAtLeast(0))
                    return true
                }
            })
        }

        lastRenderedTab = tab
        updateNav(false)

        // Keep the tab transition, but never animate same-tab refreshes:
        // they are data updates and should feel like the existing page simply
        // updated in place, without a fade/slide hiccup.
        if (animate && !sameTabRefresh) {
            scroll.alpha = 0f
            scroll.translationY = dp(this, 10).toFloat()
            scroll.animate().alpha(1f).translationY(0f)
                .setDuration(340L)
                .setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
                .start()
        }
    }

    internal fun reportStatCard(title: String, value: Long): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.background = cardBg()
        box.setPadding(dp(this, 12), dp(this, 14), dp(this, 12), dp(this, 14))
        box.addView(txt(title, 12f, NC.MUTED, 400))
        box.addView(mono(Money.fmt(value), 19f, NC.WHITE, false).apply {
            setPadding(0, dp(this@MainActivity, 6), 0, 0)
        })
        return box
    }

    internal fun addInstDialog() {
        // افزودن و ویرایش از یک فرم واحد استفاده می‌کنند؛ دسته‌بندی داخل همان فرم انتخاب می‌شود.
        showInstallmentEditSheet()
    }

    internal fun manageInstallmentCategories() {
        val categories = ExtraDb.installmentCategories(this)
        val labels = categories.map { it.name } + "＋ دسته جدید"
        showNothingList("مدیریت دسته‌بندی‌ها", labels) { index ->
            val selected = categories.getOrNull(index)
            if (selected == null) {
                showNothingInput("دسته‌بندی جدید", hint = "نام دسته‌بندی") { raw ->
                    val name = raw.trim()
                    if (name.isBlank()) toast("نام دسته‌بندی را وارد کن")
                    else if (ExtraDb.addInstallmentCategory(this, name) > 0L) {
                        toast("دسته‌بندی اضافه شد")
                        refresh(true)
                    } else toast("ساخت دسته‌بندی انجام نشد")
                }
            } else {
                showNothingList("دسته‌بندی · ${selected.name}", listOf("تغییر نام", "حذف دسته‌بندی", "بازگشت")) { action ->
                    when (action) {
                        0 -> showNothingInput("تغییر نام دسته‌بندی", initial = selected.name, hint = "نام جدید") { raw ->
                            val name = raw.trim()
                            if (name.isBlank()) toast("نام دسته‌بندی نمی‌تواند خالی باشد")
                            else if (ExtraDb.renameInstallmentCategory(this, selected.id, name)) {
                                toast("نام دسته‌بندی تغییر کرد")
                                refresh(true)
                            } else toast("تغییر نام انجام نشد؛ شاید این نام قبلاً وجود دارد")
                        }
                        1 -> showNothingList("حذف دسته‌بندی", listOf("حذف دسته‌بندی و نگه‌داشتن اقساط بدون دسته", "انصراف")) { confirm ->
                            if (confirm == 0) {
                                if (ExtraDb.deleteInstallmentCategory(this, selected.id)) {
                                    toast("دسته‌بندی حذف شد؛ اقساط باقی مانده‌اند")
                                    refresh(true)
                                } else toast("حذف دسته‌بندی انجام نشد")
                            }
                        }
                    }
                }
            }
        }
    }

    internal fun editInstDialog(inst: ExtraDb.Inst) {
        showInstallmentEditSheet(inst)
    }

    internal fun addDebtClaimDialog(isClaim: Boolean) {
        val title = if (isClaim) "طلب جدید" else "بدهی جدید"
        this.showNothingMultiInput(
            title,
            listOf(
                DialogField("نام شخص"),
                DialogField("مبلغ به تومان", numeric = true)
            )
        ) { vals ->
            val name = vals.getOrElse(0) { "" }.trim()
            val amount = vals.getOrElse(1) { "" }.replace(",", "").trim().toLongOrNull() ?: 0L
            if (name.isBlank()) {
                toast("نام شخص را وارد کن")
            } else if (amount <= 0L) {
                toast("مبلغ باید بیشتر از صفر باشد")
            } else {
                val id = ExtraDb.addPerson(this, name, if (isClaim) amount else -amount)
                if (id > 0L) refresh(true) else toast("ثبت اطلاعات انجام نشد؛ دوباره تلاش کن")
            }
        }
    }

    internal fun addAssetDialog() {
        this.showNothingMultiInput(
            "افزودن دارایی",
            listOf(
                DialogField("نوع (طلا / دلار / تتر)"),
                DialogField("ارزش به تومان", numeric = true)
            )
        ) { vals ->
            val k = vals.getOrElse(0) { "" }.trim().ifEmpty { "سایر" }
            val a = vals.getOrElse(1) { "" }.replace(",", "").trim().toLongOrNull() ?: 0L
            if (a > 0L) {
                val id = ExtraDb.addAsset(this, k, a)
                if (id > 0L) refresh() else toast("ثبت دارایی انجام نشد؛ دوباره تلاش کن")
            } else {
                toast("ارزش دارایی باید بیشتر از صفر باشد")
            }
        }
    }

    internal fun setBudgetDialog() {
        val jd = Jalali.today()
        val ym = jd.jy * 100 + jd.jm
        this.showNothingInput(
            "سقف بودجه ${Jalali.monthName(jd.jm)} (تومان)",
            initial = ExtraDb.budget(this, ym).toString(),
            hint = "مبلغ به تومان",
            numeric = true
        ) { s ->
            val a = s.replace(",", "").trim().toLongOrNull() ?: 0L
            if (a > 0L) {
                if (ExtraDb.setBudget(this, ym, a)) refresh()
                else toast("ذخیره سقف بودجه انجام نشد؛ دوباره تلاش کن")
            } else {
                toast("مبلغ بودجه باید بیشتر از صفر باشد")
            }
        }
    }

    internal fun addManualTransactionDialog() {
        ManualTransactionSheet.show(this)
    }

    internal fun showTestSmsDialog() {
        this.showNothingInput(
            "تست پیامک",
            initial = "برداشت: 611,000 ریال\nمانده: 1,258,260 ریال\n1405/09/24",
            hint = "متن پیامک بانکی رو اینجا بچسبون",
            multiline = true,
            positiveLabel = "تحلیل و نوتیف"
        ) { s ->
            testAcc("تست", "manual")
            Ingest.handle(this, "manual", s)
            refresh()
        }
    }

    internal fun testAcc(name: String, sender: String): Long {
        val ex = Repo.accounts(this).firstOrNull { it.sender == sender }
        return ex?.id ?: Repo.addAccount(this, name, sender, "")
    }

    internal fun askPerms() {
        val perms = arrayListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    internal fun pickBank() {
        if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            toast("اول اجازه‌ها رو بده")
            return
        }
        val have = Repo.accounts(this).map { it.sender }.toSet()
        val found = InboxScan.scan(this).filter { it.sender !in have }
        if (found.isEmpty()) {
            toast("پیامک بانکیِ جدیدی پیدا نشد")
            return
        }
        val labels = found.map { "${it.sender} · ${it.count} تراکنش · ${it.sample}" }
        this.showNothingList("کدوم فرستنده بانکته؟", labels) { i ->
            nameBank(found[i].sender)
        }
    }

    private fun suggestedBalanceFromSms(sender: String): Long? {
        if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.ADDRESS}=?",
                arrayOf(sender),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val bodyColumn = cursor.getColumnIndex(Telephony.Sms.BODY)
                while (cursor.moveToNext()) {
                    if (bodyColumn < 0) break
                    val parsed = SmsParser.parse(cursor.getString(bodyColumn) ?: "")
                    if (parsed?.balance != null) return@use parsed.balance
                }
                null
            }
        } catch (_: Exception) { null }
    }

    internal fun nameBank(sender: String) {
        this.showNothingInput(
            "اسم این حساب",
            initial = sender,
            hint = "اسم حساب"
        ) { rawName ->
            val name = rawName.trim().ifEmpty { sender }
            val suggested = suggestedBalanceFromSms(sender)
            this.showNothingInput(
                "موجودی فعلی حساب",
                message = if (suggested != null)
                    "آخرین موجودی پیدا شده در پیامک‌های این فرستنده: ${Money.fmt(suggested)} تومان\nاگر با موجودی فعلی کارت فرق دارد، اصلاحش کن."
                else "موجودی فعلی کارت را به تومان وارد کن. این مبلغ درآمد محسوب نمی‌شود.",
                initial = suggested?.toString() ?: "",
                hint = "موجودی به تومان",
                numeric = true,
                positiveLabel = "ثبت حساب"
            ) { rawBalance ->
                val openingBalance = rawBalance.replace(",", "").replace("٬", "").trim().toLongOrNull()
                if (openingBalance == null || openingBalance < 0L) {
                    toast("موجودی معتبر و غیرمنفی وارد کن")
                } else {
                    val id = Repo.addAccount(
                        this, name, sender, "", openingBalance, System.currentTimeMillis()
                    )
                    if (id > 0L) {
                        toast("حساب با موجودی اولیه ثبت شد")
                        refresh()
                    } else toast("ثبت حساب انجام نشد؛ دوباره تلاش کن")
                }
            }
        }
    }

    internal fun showTxDialog(t: Tx, accName: String) {
        showTxDetailsSheet(t, accName)
    }

    internal fun shortMoney(n: Long): String {
        val abs = Math.abs(n)
        return when {
            abs >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", abs / 1_000_000.0)
            abs >= 1_000 -> (abs / 1000).toString() + "K"
            else -> abs.toString()
        }
    }
}
