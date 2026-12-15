package app.pool.money

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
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
    private lateinit var navContainer: FrameLayout
    private lateinit var nav: LinearLayout
    private lateinit var navPill: View
    private val navItems = ArrayList<LinearLayout>()
    private val navIcons = ArrayList<IconView>()
    private val navTexts = ArrayList<android.widget.TextView>()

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
        root.addView(contentHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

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
        if (tab == 0) refresh(false)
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
        val pad = dp(this, 14)
        val navWrap = FrameLayout(this)
        navWrap.setPadding(pad, dp(this, 4), pad, dp(this, 14))

        navContainer = FrameLayout(this)
        navContainer.background = roundBg(Color.parseColor("#121212"), NC.STROKE, 28)
        val cPad = dp(this, 6)
        navContainer.setPadding(cPad, cPad, cPad, cPad)

        navPill = View(this)
        navPill.background = roundBg(Color.WHITE, 0, 22)
        val pillLp = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
        navContainer.addView(navPill, pillLp)

        nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.gravity = Gravity.CENTER_VERTICAL
        nav.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val labels = arrayOf("خانه", "گزارش", "اقساط", "دارایی")
        val icons = arrayOf("home", "chart", "calendar", "wallet")

        for (i in 0..3) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.HORIZONTAL
            item.gravity = Gravity.CENTER
            item.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)

            val ic = IconView(this)
            ic.kind = icons[i]
            item.addView(ic, LinearLayout.LayoutParams(dp(this, 28), dp(this, 28)))

            val tx = tv(labels[i], 13f, Color.BLACK, true)
            tx.setPadding(dp(this, 6), 0, 0, 0)
            item.addView(tx)

            item.setOnClickListener {
                if (tab != i) {
                    tab = i
                    refresh(true)
                    updateNav(true)
                }
            }
            nav.addView(item)
            navItems.add(item)
            navIcons.add(ic)
            navTexts.add(tx)
        }

        navContainer.addView(nav, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(this, 54)))
        navWrap.addView(navContainer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(this, 66)))
        root.addView(navWrap)

        navContainer.post { updateNav(false) }
    }

    internal fun updateNav(animate: Boolean) {
        if (navItems.isEmpty()) return
        for (i in navItems.indices) {
            val active = (i == tab)
            navIcons[i].color = if (active) Color.BLACK else NC.MUTED
            navTexts[i].visibility = if (active) View.VISIBLE else View.GONE
            navTexts[i].setTextColor(Color.BLACK)
            navIcons[i].invalidate()
        }
        val target = navItems[tab]
        if (target.width > 0) {
            val lp = navPill.layoutParams
            lp.width = target.width
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            navPill.layoutParams = lp
            if (animate) {
                navPill.animate().x(target.left.toFloat()).setDuration(180).start()
            } else {
                navPill.x = target.left.toFloat()
            }
        } else {
            navContainer.post { updateNav(false) }
        }
    }

    internal fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    internal fun refresh(animate: Boolean = false) {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(NC.BG)
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        val pad = dp(this, 16)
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
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        if (animate) {
            scroll.alpha = 0f
            scroll.translationY = dp(this, 14).toFloat()
            scroll.animate().alpha(1f).translationY(0f).setDuration(180).start()
        }
    }

    internal fun reportStatCard(title: String, value: Long): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.background = roundBg(NC.CARD, NC.STROKE, 18)
        box.setPadding(dp(this, 12), dp(this, 14), dp(this, 12), dp(this, 14))
        box.addView(tv(title, 11f, NC.MUTED))
        box.addView(tv(Money.fmt(value), 18f, NC.WHITE, true))
        return box
    }

    internal fun addInstDialog() {
        val etTitle = EditText(this).apply { hint = "عنوان (مثلا لپ‌تاپ)"; inputType = InputType.TYPE_CLASS_TEXT }
        val etAmt = EditText(this).apply { hint = "مبلغ هر قسط (تومان)"; inputType = InputType.TYPE_CLASS_NUMBER }
        val etCnt = EditText(this).apply { hint = "تعداد اقساط (مثلا 6)"; inputType = InputType.TYPE_CLASS_NUMBER }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 16), dp(this@MainActivity, 8), dp(this@MainActivity, 16), 0)
            addView(etTitle); addView(etAmt); addView(etCnt)
        }
        AlertDialog.Builder(this)
            .setTitle("قسط جدید (اسنپ پی/دیجی‌پی/تارا)")
            .setView(box)
            .setPositiveButton("ثبت") { _, _ ->
                val amt = etAmt.text.toString().toLongOrNull() ?: 0L
                val cnt = etCnt.text.toString().toIntOrNull() ?: 1
                val title = etTitle.text.toString().ifEmpty { "خرید اقساطی" }
                if (amt > 0 && cnt > 0) {
                    ExtraDb.addInst(this, "اقساط", title, amt, cnt, Jalali.todayStart() + 86400000L * 5)
                    refresh()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    internal fun addAssetDialog() {
        val etKind = EditText(this).apply { hint = "نوع (طلا / دلار / تتر)"; inputType = InputType.TYPE_CLASS_TEXT }
        val etAmt = EditText(this).apply { hint = "ارزش به تومان"; inputType = InputType.TYPE_CLASS_NUMBER }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 16), dp(this@MainActivity, 8), dp(this@MainActivity, 16), 0)
            addView(etKind); addView(etAmt)
        }
        AlertDialog.Builder(this)
            .setTitle("افزودن دارایی")
            .setView(box)
            .setPositiveButton("ثبت") { _, _ ->
                val k = etKind.text.toString().ifEmpty { "سایر" }
                val a = etAmt.text.toString().toLongOrNull() ?: 0L
                if (a > 0) {
                    ExtraDb.addAsset(this, k, a)
                    refresh()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    internal fun setBudgetDialog() {
        val jd = Jalali.today()
        val ym = jd.jy * 100 + jd.jm
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ExtraDb.budget(this@MainActivity, ym).toString())
        }
        AlertDialog.Builder(this)
            .setTitle("سقف بودجه ${Jalali.monthName(jd.jm)} (تومان)")
            .setView(et)
            .setPositiveButton("ذخیره") { _, _ ->
                val a = et.text.toString().toLongOrNull() ?: 0L
                if (a > 0) {
                    ExtraDb.setBudget(this, ym, a)
                    refresh()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    internal fun showTestSmsDialog() {
        val et = EditText(this)
        et.setTextColor(NC.WHITE)
        et.setHintTextColor(NC.MUTED)
        et.hint = "متن پیامک بانکی رو اینجا بچسبون"
        et.setText("برداشت: 611,000 ریال\nمانده: 1,258,260 ریال\n1405/09/24")
        AlertDialog.Builder(this)
            .setTitle("تست پیامک")
            .setView(et)
            .setPositiveButton("تحلیل و نوتیف") { _, _ ->
                testAcc("تست", "manual")
                Ingest.handle(this, "manual", et.text.toString())
                refresh()
            }
            .setNegativeButton("لغو", null)
            .show()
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
        val labels = found.map { "${it.sender} · ${it.count} تراکنش · ${it.sample}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("کدوم فرستنده بانکته؟")
            .setItems(labels) { _, i -> nameBank(found[i].sender) }
            .show()
    }

    internal fun nameBank(sender: String) {
        val et = EditText(this)
        et.setText(sender)
        et.inputType = InputType.TYPE_CLASS_TEXT
        AlertDialog.Builder(this)
            .setTitle("اسم این حساب")
            .setView(et)
            .setPositiveButton("افزودن") { _, _ ->
                val name = et.text.toString().trim().ifEmpty { sender }
                Repo.addAccount(this, name, sender, "")
                refresh()
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    internal fun showTxDialog(t: Tx, accName: String) {
        val kind = when {
            t.groupId != null && t.type == "out" -> "انتقال (خروجی)"
            t.groupId != null -> "انتقال (ورودی)"
            t.type == "in" -> "واریز"
            else -> "برداشت"
        }
        val sb = StringBuilder()
        sb.append("حساب: ").append(accName).append('\n')
        sb.append("نوع: ").append(kind).append('\n')
        sb.append("مبلغ: ").append(Money.fmt(t.amount)).append(" تومان\n")
        sb.append("زمان: ").append(Jalali.formatDateTime(t.ts)).append('\n')
        sb.append("موجودی بعد: ").append(t.balance?.let { Money.fmt(it) + " تومان" } ?: "نامشخص").append('\n')
        if (t.fee > 0) sb.append("کارمزد: ").append(Money.fmt(t.fee)).append(" تومان\n")
        sb.append("\n").append(t.raw)
        AlertDialog.Builder(this)
            .setTitle("جزئیات تراکنش")
            .setMessage(sb.toString())
            .setPositiveButton("باشه", null)
            .show()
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
