package app.pool.money

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Toast

class MainActivity : Activity() {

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
    private val savedTabScrollY = mutableMapOf<Int, Int>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ExtraDb.ensure(this)
        Notifier.ensureChannel(this)
        InstallmentReminderScheduler.ensureChannel(this)
        InstallmentReminderScheduler.scheduleAll(this)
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

        handleIntent(intent)
        refresh(false)
        requestNotificationPermissionIfNeeded()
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
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        handleIntent(intent)
        if (tab == 0) refresh(false) else updateNav(false)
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
        navBar.onTabSelected = { idx -> selectTab(idx, true) }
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

    private fun selectTab(index: Int, animate: Boolean) {
        val next = index.coerceIn(0, 3)
        if (next == tab) return
        if (next != 2) installmentsHistoryOpen = false
        tab = next
        refresh(animate)
    }

    private fun handleHorizontalSwipe(deltaX: Float) {
        // The navigation row is RTL: dragging left advances to the next tab.
        if (deltaX < 0f) selectTab(tab + 1, true)
        else selectTab(tab - 1, true)
    }

    private inner class TabSwipeScrollView : ScrollView {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var gestureTarget: View? = null
        private var trackingSwipe = false

        constructor(context: android.content.Context) : super(context)

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    gestureTarget = findTouchTarget(this, ev.x + scrollX, ev.y + scrollY)
                    trackingSwipe = !isTouchTargetInteractive(gestureTarget)
                    // Let ScrollView and its children establish their normal touch handling.
                    super.onInterceptTouchEvent(ev)
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (trackingSwipe) {
                        val dx = ev.x - downX
                        val dy = ev.y - downY
                        if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f) {
                            parent?.requestDisallowInterceptTouchEvent(true)
                            return true
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    trackingSwipe = false
                    gestureTarget = null
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_UP) {
                val dx = ev.x - downX
                if (trackingSwipe && kotlin.math.abs(dx) > touchSlop * 1.5f) {
                    trackingSwipe = false
                    handleHorizontalSwipe(dx)
                    return true
                }
            }
            if (ev.actionMasked == MotionEvent.ACTION_CANCEL) trackingSwipe = false
            return super.onTouchEvent(ev)
        }

        private fun findTouchTarget(view: View, x: Float, y: Float): View? {
            if (view !is ViewGroup) return view
            for (i in view.childCount - 1 downTo 0) {
                val child = view.getChildAt(i)
                val cx = x + view.scrollX - child.left
                val cy = y + view.scrollY - child.top
                if (cx >= 0f && cy >= 0f && cx < child.width && cy < child.height) {
                    return findTouchTarget(child, cx, cy) ?: child
                }
            }
            return view
        }

        private fun isTouchTargetInteractive(target: View?): Boolean {
            var current = target
            while (current != null && current !== this) {
                if (current is HorizontalScrollView || current is EditText || current is SeekBar ||
                    current.isClickable || current.isLongClickable || current.canScrollHorizontally(-1) || current.canScrollHorizontally(1)) {
                    return true
                }
                current = current.parent as? View
            }
            return false
        }
    }

    internal fun refresh(animate: Boolean = false, preserveScrollY: Int? = null) {
        // Rebuilding a tab replaces its ScrollView. Keep the current vertical
        // position for same-tab data updates (payments, edits, settlements),
        // but start at the top when the user actually switches tabs.
        val sameTabRefresh = lastRenderedTab == tab
        val previousScroll = contentHost.getChildAt(0) as? ScrollView
        if (previousScroll != null && lastRenderedTab != null) {
            savedTabScrollY[lastRenderedTab!!] = previousScroll.scrollY
        }
        val targetScrollY = preserveScrollY
            ?: if (sameTabRefresh) previousScroll?.scrollY else savedTabScrollY[tab] ?: 0
        val scroll = TabSwipeScrollView(this).apply {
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
            scroll.animate().alpha(1f).translationY(0f).setDuration(160).start()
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
        fun openCreateCategory() {
            showNothingInput("دسته‌بندی جدید", hint = "نام دسته‌بندی") { raw ->
                val name = raw.trim()
                if (name.isBlank()) toast("نام دسته‌بندی را وارد کن")
                else {
                    val id = ExtraDb.addInstallmentCategory(this, name)
                    if (id <= 0L) toast("ساخت دسته‌بندی انجام نشد")
                    else showInstDetailsDialog(name, id)
                }
            }
        }
        val categories = ExtraDb.installmentCategories(this)
        val choices = categories.map { it.name } + listOf("＋ دسته‌بندی جدید", "مدیریت دسته‌ها")
        showNothingList("دسته‌بندی قسط", choices) { index ->
            when (index) {
                in categories.indices -> {
                    val category = categories[index]
                    showInstDetailsDialog(category.name, category.id)
                }
                categories.size -> openCreateCategory()
                categories.size + 1 -> manageInstallmentCategories()
            }
        }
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

    private fun showInstDetailsDialog(provider: String, categoryId: Long? = null) {
        showNothingMultiInput(
            "قسط جدید · $provider",
            listOf(
                DialogField("زیرمجموعه / عنوان (مثلاً لپ‌تاپ)"),
                DialogField("مبلغ هر قسط (تومان)", numeric = true),
                DialogField("تعداد اقساط", numeric = true)
            )
        ) { vals ->
            val title = vals.getOrElse(0) { "" }.trim().ifEmpty { "خرید اقساطی" }
            val amt = vals.getOrElse(1) { "" }.replace(",", "").trim().toLongOrNull() ?: 0L
            val cnt = vals.getOrElse(2) { "" }.trim().toIntOrNull() ?: 0
            if (amt <= 0L || cnt !in 1..36 || amt > Long.MAX_VALUE / cnt.toLong()) {
                toast("مبلغ باید مثبت باشد و تعداد اقساط بین ۱ تا ۳۶ باشد")
            } else {
                val id = ExtraDb.addInst(
                    this,
                    provider,
                    title,
                    amt,
                    cnt,
                    advanceInstallmentDue(Jalali.todayStart(), 5),
                    categoryId = categoryId
                )
                if (id > 0L) refresh(true) else toast("ثبت قسط انجام نشد؛ دوباره تلاش کن")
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

    internal fun nameBank(sender: String) {
        this.showNothingInput(
            "اسم این حساب",
            initial = sender,
            hint = "اسم حساب"
        ) { s ->
            val name = s.ifEmpty { sender }
            Repo.addAccount(this, name, sender, "")
            refresh()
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
