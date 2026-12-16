package app.pool.money

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    internal var tab = 0
    internal var reportMode = "ماه"
    internal var reportAccFilter: Long? = null
    internal var searchQuery = ""
    private lateinit var root: LinearLayout
    private lateinit var contentHost: FrameLayout
    private val navItems = ArrayList<LinearLayout>()
    private val navIcons = ArrayList<IconView>()
    private val navTexts = ArrayList<TextView>()
    private val navLines = ArrayList<View>()
    private var navBadge: View? = null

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
        divider.setBackgroundColor(NC.STROKE)
        root.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1))
        )

        val navWrap = LinearLayout(this)
        navWrap.orientation = LinearLayout.HORIZONTAL
        navWrap.gravity = Gravity.CENTER_VERTICAL
        navWrap.layoutDirection = View.LAYOUT_DIRECTION_RTL
        navWrap.setBackgroundColor(NC.BG)
        navWrap.setPadding(dp(this, 6), dp(this, 8), dp(this, 6), dp(this, 14))

        val labels = arrayOf("خانه", "گزارش", "اقساط", "کیف")
        val icons = arrayOf("home", "chart", "calendar", "wallet")

        for (i in 0..3) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

            val line = View(this)
            line.setBackgroundColor(NC.RED)
            item.addView(
                line,
                LinearLayout.LayoutParams(dp(this, 16), dp(this, 2)).apply {
                    bottomMargin = dp(this@MainActivity, 8)
                }
            )

            val iconWrap = FrameLayout(this)
            val ic = IconView(this)
            ic.kind = icons[i]
            iconWrap.addView(ic, FrameLayout.LayoutParams(dp(this, 22), dp(this, 22), Gravity.CENTER))

            if (i == 0) {
                val badge = View(this)
                badge.background = roundBg(NC.RED, 0, 3)
                badge.visibility = View.GONE
                val lpBadge = FrameLayout.LayoutParams(dp(this, 6), dp(this, 6)).apply {
                    gravity = Gravity.TOP or Gravity.RIGHT
                }
                iconWrap.addView(badge, lpBadge)
                navBadge = badge
            }

            item.addView(iconWrap, LinearLayout.LayoutParams(dp(this, 28), dp(this, 28)))

            val tx = txt(labels[i], 11f, NC.WHITE, 400)
            tx.gravity = Gravity.CENTER
            item.addView(
                tx,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(this@MainActivity, 4) }
            )

            item.setOnClickListener {
                if (tab != i) {
                    tab = i
                    refresh(true)
                    updateNav(true)
                }
            }

            navWrap.addView(item)
            navItems.add(item)
            navIcons.add(ic)
            navTexts.add(tx)
            navLines.add(line)
        }

        root.addView(
            navWrap,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        navWrap.post { updateNav(false) }
    }

    internal fun updateNav(animate: Boolean) {
        if (navItems.isEmpty()) return
        for (i in navItems.indices) {
            val active = (i == tab)
            navLines[i].visibility = if (active) View.VISIBLE else View.INVISIBLE
            navIcons[i].color = if (active) NC.WHITE else NC.TAB_OFF
            navIcons[i].invalidate()
            navTexts[i].setTextColor(if (active) NC.WHITE else NC.TAB_OFF)
        }
        val hasPending = Repo.txs(this, 50).any { it.status == "pending" }
        navBadge?.visibility = if (tab != 0 && hasPending) View.VISIBLE else View.GONE
    }

    internal fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    internal fun refresh(animate: Boolean = false) {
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

        scroll.addView(content)
        contentHost.removeAllViews()
        contentHost.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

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
        this.showNothingMultiInput(
            "قسط جدید",
            listOf(
                DialogField("عنوان (مثلا لپ‌تاپ)"),
                DialogField("مبلغ هر قسط (تومان)", numeric = true),
                DialogField("تعداد اقساط (مثلا 6)", numeric = true)
            )
        ) { vals ->
            val title = vals.getOrElse(0) { "" }.ifEmpty { "خرید اقساطی" }
            val amt = vals.getOrElse(1) { "" }.toLongOrNull() ?: 0L
            val cnt = vals.getOrElse(2) { "" }.toIntOrNull() ?: 1
            if (amt > 0 && cnt > 0) {
                ExtraDb.addInst(this, "اقساط", title, amt, cnt, Jalali.todayStart() + 86400000L * 5)
                refresh()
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
