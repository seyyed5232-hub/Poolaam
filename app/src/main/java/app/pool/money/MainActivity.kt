package app.pool.money

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {

    internal var tab = 0
    internal var reportMode = "ماه"
    internal var reportAccFilter: Long? = null
    internal var searchQuery = ""
    private lateinit var root: LinearLayout
    private lateinit var contentHost: FrameLayout
    private var bottomNav: BottomNavBar? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ExtraDb.ensure(this)
        Notifier.ensureChannel(this)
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
        val id = i?.getLongExtra("open_tx_id", -1L) ?: -1L
        if (id >= 0) {
            i?.removeExtra("open_tx_id")
            tab = 0
            refresh(false)
            updateNav(false)
            window.decorView.post { openTxById(id) }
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
            tab = idx
            refresh(true)
            updateNav(true)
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
    }

    internal fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    internal fun refresh(animate: Boolean = false, preserveScrollY: Int? = null) {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(NC.BG)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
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
        if (preserveScrollY != null) {
            scroll.post { scroll.scrollTo(0, preserveScrollY.coerceAtLeast(0)) }
        }

        updateNav(false)

        if (animate) {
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
        val knownProviders = listOf("اسنپ پی", "دیجی‌پی", "تارا")
        val existingProviders = ExtraDb.insts(this).map { it.provider }.filter { it.isNotBlank() }
        val providers = (knownProviders + existingProviders).distinct()
        val freeOption = "دسته‌بندی آزاد…"
        val choices = providers + freeOption

        showNothingList("دسته‌بندی اصلی", choices) { index ->
            val selected = choices.getOrNull(index) ?: return@showNothingList
            if (selected == freeOption) {
                showNothingInput(
                    "دسته‌بندی آزاد",
                    hint = "نام دسته‌بندی دلخواه"
                ) { customProvider ->
                    if (customProvider.isBlank()) {
                        toast("نام دسته‌بندی را وارد کن")
                    } else {
                        showInstDetailsDialog(customProvider)
                    }
                }
            } else {
                showInstDetailsDialog(selected)
            }
        }
    }

    private fun showInstDetailsDialog(provider: String) {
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
            if (amt <= 0L || cnt <= 0) {
                toast("مبلغ و تعداد اقساط باید بیشتر از صفر باشند")
            } else {
                ExtraDb.addInst(
                    this,
                    provider,
                    title,
                    amt,
                    cnt,
                    Jalali.todayStart() + 86400000L * 5
                )
                refresh(true)
            }
        }
    }

    internal fun editInstDialog(inst: ExtraDb.Inst) {
        showNothingMultiInput(
            "ویرایش قسط · " + inst.title,
            listOf(
                DialogField("دسته‌بندی اصلی", inst.provider),
                DialogField("زیرمجموعه / عنوان", inst.title),
                DialogField("مبلغ هر قسط (تومان)", inst.instAmount.toString(), numeric = true),
                DialogField("تعداد کل اقساط", inst.totalCount.toString(), numeric = true),
                DialogField("اقساط پرداخت‌شده", inst.paidCount.toString(), numeric = true),
                DialogField("تاریخ سررسید بعدی (شمسی: سال/ماه/روز)", Jalali.formatIso(inst.firstDueTs).substringBefore(" ")),
                DialogField("فاصله اقساط (روز)", inst.intervalDays.toString(), numeric = true)
            ),
            positiveLabel = "ذخیره تغییرات"
        ) { values ->
            val provider = values.getOrElse(0) { "" }.trim()
            val title = values.getOrElse(1) { "" }.trim()
            val amount = values.getOrElse(2) { "" }.replace(",", "").trim().toLongOrNull() ?: 0L
            val total = values.getOrElse(3) { "" }.trim().toIntOrNull() ?: 0
            val paid = values.getOrElse(4) { "" }.trim().toIntOrNull() ?: -1
            val due = Jalali.parseIso(values.getOrElse(5) { "" })
            val interval = values.getOrElse(6) { "" }.trim().toIntOrNull() ?: 0
            if (provider.isBlank() || title.isBlank()) {
                toast("دسته‌بندی و عنوان را وارد کن")
            } else if (amount <= 0L || total <= 0 || paid !in 0..total || due == null || interval <= 0) {
                toast("اطلاعات قسط معتبر نیست؛ تاریخ را به شکل سال/ماه/روز وارد کن")
            } else {
                val saved = ExtraDb.updateInst(this, inst.id, provider, title, amount, total, paid, due, interval)
                if (saved) { toast("تغییرات قسط ذخیره شد"); refresh(true) }
                else toast("ذخیره تغییرات انجام نشد")
            }
        }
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
                ExtraDb.addPerson(this, name, if (isClaim) amount else -amount)
                refresh(true)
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
            val k = vals.getOrElse(0) { "" }.ifEmpty { "سایر" }
            val a = vals.getOrElse(1) { "" }.toLongOrNull() ?: 0L
            if (a > 0) {
                ExtraDb.addAsset(this, k, a)
                refresh()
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
            val a = s.toLongOrNull() ?: 0L
            if (a > 0) {
                ExtraDb.setBudget(this, ym, a)
                refresh()
            }
        }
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
