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
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {

    private var tab = 0
    private var reportMode = "ماه"
    private var reportAccFilter: Long? = null
    private var searchQuery = ""
    private lateinit var root: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ExtraDb.ensure(this)
        Notifier.ensureChannel(this)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun refresh() {
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(NC.BG)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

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
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom Navigation
        val navWrap = FrameLayout(this)
        navWrap.setPadding(pad, dp(this, 4), pad, dp(this, 12))
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.gravity = Gravity.CENTER_VERTICAL
        nav.background = roundBg(Color.parseColor("#111111"), NC.STROKE, 24)
        nav.setPadding(dp(this, 6), dp(this, 6), dp(this, 6), dp(this, 6))

        val labels = arrayOf("خانه", "گزارش", "اقساط", "دارایی")
        val icons = arrayOf("home", "chart", "calendar", "wallet")

        for (i in 0..3) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.HORIZONTAL
            item.gravity = Gravity.CENTER
            val active = (i == tab)
            if (active) {
                item.background = roundBg(Color.WHITE, 0, 18)
                item.setPadding(dp(this, 14), dp(this, 8), dp(this, 14), dp(this, 8))
                item.layoutParams = LinearLayout.LayoutParams(0, dp(this, 44), 1.6f)
            } else {
                item.setPadding(dp(this, 8), dp(this, 8), dp(this, 8), dp(this, 8))
                item.layoutParams = LinearLayout.LayoutParams(0, dp(this, 44), 1f)
            }

            val ic = IconView(this)
            ic.kind = icons[i]
            ic.color = if (active) Color.BLACK else NC.MUTED
            item.addView(ic, LinearLayout.LayoutParams(dp(this, 22), dp(this, 22)))

            if (active) {
                val tv = tv(labels[i], 12f, Color.BLACK, true)
                tv.setPadding(dp(this, 6), 0, 0, 0)
                item.addView(tv)
            }

            item.setOnClickListener {
                tab = i
                refresh()
            }
            nav.addView(item)
        }
        navWrap.addView(nav, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(this, 52)))
        root.addView(navWrap)

        setContentView(root)
    }

    // ==================== TAB 0: HOME ====================
    private fun buildHome(c: LinearLayout) {
        val now = System.currentTimeMillis()
        val jd = Jalali.today()
        val dim = Jalali.daysInMonth(jd.jy, jd.jm)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL

        val dateCol = LinearLayout(this)
        dateCol.orientation = LinearLayout.VERTICAL
        dateCol.addView(tv("${jd.jd} ${Jalali.monthName(jd.jm)} ${jd.jy}", 18f, NC.WHITE, true))
        dateCol.addView(tv("${Jalali.weekdayShort(now)} · DAY ${jd.jd}/$dim", 11f, NC.MUTED))
        header.addView(dateCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val searchBtn = IconView(this).apply {
            kind = "search"; color = NC.WHITE; boxed = true
        }
        searchBtn.setOnClickListener { tab = 3; refresh() }
        header.addView(searchBtn, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))
        c.addView(header)

        val dayBar = SegBarView(this).apply {
            count = dim
            active = jd.jd
            activeColor = Color.WHITE
        }
        val lpBar = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 8))
        lpBar.topMargin = dp(this, 12); lpBar.bottomMargin = dp(this, 14)
        c.addView(dayBar, lpBar)

        val txs = Repo.txs(this, 300)
        val accounts = Repo.accounts(this)
        val accBal = LinkedHashMap<Long, Long>()
        for (a in accounts) {
            var bal: Long? = txs.firstOrNull { it.accountId == a.id && it.balance != null }?.balance
            if (bal == null) {
                bal = txs.filter { it.accountId == a.id && it.status == "saved" }
                    .sumOf { if (it.type == "in") it.amount else -it.amount }
            }
            accBal[a.id] = bal
        }
        val totalBal = accBal.values.sum()

        val balCard = LinearLayout(this)
        balCard.orientation = LinearLayout.VERTICAL
        balCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        balCard.setPadding(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14))

        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.addView(tv("BAL / 01", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(tv("موجودی کل", 12f, NC.MUTED))
        balCard.addView(topRow)

        val dots = DotMatrixView(this)
        dots.text = Money.fmt(totalBal)
        balCard.addView(dots, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 58)))

        val pillsRow = LinearLayout(this)
        pillsRow.orientation = LinearLayout.HORIZONTAL
        pillsRow.gravity = Gravity.CENTER
        if (accounts.isEmpty()) {
            pillsRow.addView(tv("نقد 0", 11f, NC.MUTED))
        } else {
            for (a in accounts.take(3)) {
                val b = accBal[a.id] ?: 0L
                val pill = tv("${a.name} ${shortMoney(b)}", 11f, NC.WHITE)
                pill.background = roundBg(NC.CARD2, NC.STROKE, 12)
                pill.setPadding(dp(this, 10), dp(this, 5), dp(this, 10), dp(this, 5))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.leftMargin = dp(this, 4); lp.rightMargin = dp(this, 4)
                pillsRow.addView(pill, lp)
            }
        }
        balCard.addView(pillsRow)
        val lpBal = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpBal.bottomMargin = dp(this, 12)
        c.addView(balCard, lpBal)

        // Middle Row
        val midRow = LinearLayout(this)
        midRow.orientation = LinearLayout.HORIZONTAL

        val pending = txs.firstOrNull { it.status == "pending" }
        val smsCard = LinearLayout(this)
        smsCard.orientation = LinearLayout.VERTICAL
        smsCard.background = roundBg(NC.RED, 0, 20)
        smsCard.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))

        val smsTop = LinearLayout(this)
        smsTop.orientation = LinearLayout.HORIZONTAL
        smsTop.addView(tv("NEW", 10f, Color.parseColor("#FFD0D0")), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        smsTop.addView(tv("• پیامک جدید", 11f, NC.WHITE, true))
        smsCard.addView(smsTop)

        if (pending != null) {
            val sign = if (pending.type == "in") "+" else "-"
            smsCard.addView(tv(sign + Money.fmt(pending.amount), 18f, NC.WHITE, true))
            smsCard.addView(tv("مانده " + (pending.balance?.let { Money.fmt(it) } ?: "—"), 11f, Color.parseColor("#FFD0D0")))

            val btns = LinearLayout(this)
            btns.orientation = LinearLayout.HORIZONTAL
            val btnReg = tv("ثبت", 12f, NC.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = roundBg(Color.parseColor("#B51010"), Color.parseColor("#FF8080"), 12)
                setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
                setOnClickListener {
                    Repo.setSaved(this@MainActivity, pending.id)
                    Notifier.cancel(this@MainActivity, pending.id)
                    refresh()
                }
            }
            val btnRej = tv("رد", 12f, NC.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = roundBg(Color.TRANSPARENT, Color.parseColor("#FF8080"), 12)
                setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
                setOnClickListener {
                    Db.get(this@MainActivity).writableDatabase.delete("tx", "id=?", arrayOf(pending.id.toString()))
                    Notifier.cancel(this@MainActivity, pending.id)
                    refresh()
                }
            }
            val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp1.leftMargin = dp(this, 4); lp1.topMargin = dp(this, 10)
            val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp2.rightMargin = dp(this, 4); lp2.topMargin = dp(this, 10)
            btns.addView(btnReg, lp1)
            btns.addView(btnRej, lp2)
            smsCard.addView(btns)
        } else {
            smsCard.addView(tv("پیامک در انتظار نیست", 13f, NC.WHITE, true))
            smsCard.addView(tv("در پس‌زمینه گوش می‌ده", 11f, Color.parseColor("#FFD0D0")))
        }
        val lpSms = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpSms.leftMargin = dp(this, 5)
        midRow.addView(smsCard, lpSms)

        val monthLo = Jalali.toMillis(jd.jy, jd.jm, 1)
        val monthHi = Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
        val (_, expMonth) = Repo.totals(this, monthLo, monthHi, null)
        val bLimit = ExtraDb.budget(this, jd.jy * 100 + jd.jm)
        val pct = if (bLimit > 0) ((expMonth * 100) / bLimit).toInt() else 0

        val bdgCard = LinearLayout(this)
        bdgCard.orientation = LinearLayout.VERTICAL
        bdgCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        bdgCard.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))

        val bdgTop = LinearLayout(this)
        bdgTop.orientation = LinearLayout.HORIZONTAL
        bdgTop.addView(tv("BDG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bdgTop.addView(tv("خرج ${Jalali.monthName(jd.jm)}", 11f, NC.MUTED))
        bdgCard.addView(bdgTop)

        bdgCard.addView(tv(Money.fmt(expMonth), 18f, NC.WHITE, true))
        val bSeg = SegBarView(this).apply {
            count = 7
            active = (pct / 15).coerceIn(0, 7)
        }
        val lpBs = LinearLayout.LayoutParams(dp(this, 90), dp(this, 7))
        lpBs.topMargin = dp(this, 8)
        bdgCard.addView(bSeg, lpBs)
        bdgCard.addView(tv("$pct% بودجه", 11f, NC.MUTED))

        val lpBdg = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpBdg.rightMargin = dp(this, 5)
        midRow.addView(bdgCard, lpBdg)
        c.addView(midRow)

        // Next Installment
        val insts = ExtraDb.insts(this)
        val nextInst = insts.firstOrNull()
        val insCard = LinearLayout(this)
        insCard.orientation = LinearLayout.VERTICAL
        insCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        insCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12))
        insCard.setOnClickListener { tab = 2; refresh() }

        val insTop = LinearLayout(this)
        insTop.orientation = LinearLayout.HORIZONTAL
        insTop.addView(tv("INS / 02", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val dueDays = if (nextInst != null) ((nextInst.firstDueTs - Jalali.todayStart()) / 86400000L).toInt() else 0
        insTop.addView(tv(if (nextInst != null) "قسط بعدی · $dueDays روز دیگر" else "قسط فعالی نیست", 11f, NC.MUTED))
        insCard.addView(insTop)

        if (nextInst != null) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(tv("${nextInst.paidCount} از ${nextInst.totalCount}", 12f, NC.MUTED))
            row.addView(tv("${nextInst.provider} · ${Money.fmt(nextInst.instAmount)}", 15f, NC.WHITE, true).apply {
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            insCard.addView(row)

            val seg = SegBarView(this).apply {
                count = nextInst.totalCount
                active = nextInst.paidCount
            }
            val lpS = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 7))
            lpS.topMargin = dp(this, 8)
            insCard.addView(seg, lpS)
        }
        val lpIns = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpIns.topMargin = dp(this, 10); lpIns.bottomMargin = dp(this, 10)
        c.addView(insCard, lpIns)

        // Log
        val logCard = LinearLayout(this)
        logCard.orientation = LinearLayout.VERTICAL
        logCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        logCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 8))

        val logTop = LinearLayout(this)
        logTop.orientation = LinearLayout.HORIZONTAL
        logTop.addView(tv("LOG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        logTop.addView(tv("آخرین تراکنش‌ها", 11f, NC.MUTED))
        logCard.addView(logTop)

        if (txs.isEmpty()) {
            logCard.addView(tv("هنوز تراکنشی ثبت نشده. از تب «دارایی» می‌تونی داده نمونه یا پیامک تست بزنی.", 12f, NC.MUTED).apply {
                setPadding(0, dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12))
            })
        } else {
            for ((idx, t) in txs.take(4).withIndex()) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(this, 10), 0, dp(this, 10))

                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                val accName = accounts.firstOrNull { it.id == t.accountId }?.name ?: "حساب"
                val title = if (t.groupId != null) "انتقال · $accName" else accName
                info.addView(tv(title, 14f, NC.WHITE, true))
                val sub = if (t.type == "in") "درآمد / واریز" else "برداشت / خرید"
                info.addView(tv(sub, 11f, NC.MUTED))
                row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val sign = if (t.type == "in") "+" else "-"
                val amtColor = if (t.type == "in") NC.RED else NC.WHITE
                row.addView(tv(sign + Money.fmt(t.amount), 14f, amtColor, true))

                val icKind = if (t.type == "in") "arrow" else "basket"
                val ic = IconView(this).apply {
                    kind = icKind; color = NC.WHITE; boxed = true
                }
                val lpIc = LinearLayout.LayoutParams(dp(this, 38), dp(this, 38))
                lpIc.leftMargin = dp(this, 10)
                row.addView(ic, lpIc)

                row.setOnClickListener { showTxDialog(t, accName) }
                logCard.addView(row)

                if (idx < minOf(3, txs.size - 1)) {
                    val div = View(this)
                    div.setBackgroundColor(NC.STROKE)
                    logCard.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1)))
                }
            }
        }
        c.addView(logCard)
    }

    // ==================== TAB 1: REPORT ====================
    private fun buildReport(c: LinearLayout) {
        val jd = Jalali.today()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val tCol = LinearLayout(this)
        tCol.orientation = LinearLayout.VERTICAL
        tCol.addView(tv("گزارش", 20f, NC.WHITE, true))
        tCol.addView(tv("REPORT", 10f, NC.MUTED))
        head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val flt = IconView(this).apply { kind = "filter"; color = NC.WHITE; boxed = true }
        flt.setOnClickListener {
            val accs = Repo.accounts(this@MainActivity)
            val names = arrayOf("همه حساب‌ها") + accs.map { it.name }.toTypedArray()
            AlertDialog.Builder(this@MainActivity)
                .setTitle("فیلتر حساب")
                .setItems(names) { _, i ->
                    reportAccFilter = if (i == 0) null else accs[i - 1].id
                    refresh()
                }.show()
        }
        head.addView(flt, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))
        c.addView(head)

        val segWrap = LinearLayout(this)
        segWrap.orientation = LinearLayout.HORIZONTAL
        segWrap.background = roundBg(NC.CARD, NC.STROKE, 14)
        segWrap.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4))
        for (m in listOf("هفته", "ماه", "سال")) {
            val active = reportMode == m
            val b = tv(m, 12f, if (active) Color.BLACK else NC.MUTED, active).apply {
                gravity = Gravity.CENTER
                if (active) background = roundBg(Color.WHITE, 0, 10)
                setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
                setOnClickListener { reportMode = m; refresh() }
            }
            segWrap.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val lpSeg = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpSeg.topMargin = dp(this, 12); lpSeg.bottomMargin = dp(this, 10)
        c.addView(segWrap, lpSeg)

        val dim = Jalali.daysInMonth(jd.jy, jd.jm)
        val (lo, hi) = when (reportMode) {
            "هفته" -> Pair(System.currentTimeMillis() - 7 * 86400000L, System.currentTimeMillis())
            "سال" -> Pair(
                Jalali.toMillis(jd.jy, 1, 1),
                Jalali.toMillis(jd.jy, 12, Jalali.daysInMonth(jd.jy, 12), 23, 59) + 59999
            )
            else -> Pair(
                Jalali.toMillis(jd.jy, jd.jm, 1),
                Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
            )
        }

        val accs = Repo.accounts(this)
        val filteredAcc = reportAccFilter?.let { listOf(it) }
        val (inc, exp) = al lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp1.leftMargin = dp(this, 4); lp1.topMargin = dp(this, 10)
            val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp2.rightMargin = dp(this, 4); lp2.topMargin = dp(this, 10)
            btns.addView(btnReg, lp1)
            btns.addView(btnRej, lp2)
            smsCard.addView(btns)
        } else {
            smsCard.addView(tv("پیامک در انتظار نیست", 13f, NC.WHITE, true))
            smsCard.addView(tv("در پس‌زمینه گوش می‌ده", 11f, Color.parseColor("#FFD0D0")))
        }
        val lpSms = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpSms.leftMargin = dp(this, 5)
        midRow.addView(smsCard, lpSms)

        val monthLo = Jalali.toMillis(jd.jy, jd.jm, 1)
        val monthHi = Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
        val (_, expMonth) = Repo.totals(this, monthLo, monthHi, null)
        val bLimit = ExtraDb.budget(this, jd.jy * 100 + jd.jm)
        val pct = if (bLimit > 0) ((expMonth * 100) / bLimit).toInt() else 0

        val bdgCard = LinearLayout(this)
        bdgCard.orientation = LinearLayout.VERTICAL
        bdgCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        bdgCard.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))

        val bdgTop = LinearLayout(this)
        bdgTop.orientation = LinearLayout.HORIZONTAL
        bdgTop.addView(tv("BDG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bdgTop.addView(tv("خرج ${Jalali.monthName(jd.jm)}", 11f, NC.MUTED))
        bdgCard.addView(bdgTop)

        bdgCard.addView(tv(Money.fmt(expMonth), 18f, NC.WHITE, true))
        val bSeg = SegBarView(this).apply {
            count = 7
            active = (pct / 15).coerceIn(0, 7)
        }
        val lpBs = LinearLayout.LayoutParams(dp(this, 90), dp(this, 7))
        lpBs.topMargin = dp(this, 8)
        bdgCard.addView(bSeg, lpBs)
        bdgCard.addView(tv("$pct% بودجه", 11f, NC.MUTED))

        val lpBdg = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpBdg.rightMargin = dp(this, 5)
        midRow.addView(bdgCard, lpBdg)
        c.addView(midRow)

        // Next Installment
        val insts = ExtraDb.insts(this)
        val nextInst = insts.firstOrNull()
        val insCard = LinearLayout(this)
        insCard.orientation = LinearLayout.VERTICAL
        insCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        insCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12))
        insCard.setOnClickListener { tab = 2; refresh() }

        val insTop = LinearLayout(this)
        insTop.orientation = LinearLayout.HORIZONTAL
        insTop.addView(tv("INS / 02", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val dueDays = if (nextInst != null) ((nextInst.firstDueTs - Jalali.todayStart()) / 86400000L).toInt() else 0
        insTop.addView(tv(if (nextInst != null) "قسط بعدی · $dueDays روز دیگر" else "قسط فعالی نیست", 11f, NC.MUTED))
        insCard.addView(insTop)

        if (nextInst != null) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(tv("${nextInst.paidCount} از ${nextInst.totalCount}", 12f, NC.MUTED))
            row.addView(tv("${nextInst.provider} · ${Money.fmt(nextInst.instAmount)}", 15f, NC.WHITE, true).apply {
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            insCard.addView(row)

            val seg = SegBarView(this).apply {
                count = nextInst.totalCount
                active = nextInst.paidCount
            }
            val lpS = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 7))
            lpS.topMargin = dp(this, 8)
            insCard.addView(seg, lpS)
        }
        val lpIns = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpIns.topMargin = dp(this, 10); lpIns.bottomMargin = dp(this, 10)
        c.addView(insCard, lpIns)

        // Log
        val logCard = LinearLayout(this)
        logCard.orientation = LinearLayout.VERTICAL
        logCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        logCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 8))

        val logTop = LinearLayout(this)
        logTop.orientation = LinearLayout.HORIZONTAL
        logTop.addView(tv("LOG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        logTop.addView(tv("آخرین تراکنش‌ها", 11f, NC.MUTED))
        logCard.addView(logTop)

        if (txs.isEmpty()) {
            logCard.addView(tv("هنوز تراکنشی ثبت نشده. از تب «دارایی» می‌تونی داده نمونه یا پیامک تست بزنی.", 12f, NC.MUTED).apply {
                setPadding(0, dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12))
            })
        } else {
            for ((idx, t) in txs.take(4).withIndex()) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(this, 10), 0, dp(this, 10))

                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                val accName = accounts.firstOrNull { it.id == t.accountId }?.name ?: "حساب"
                val title = if (t.groupId != null) "انتقال · $accName" else accName
                info.addView(tv(title, 14f, NC.WHITE, true))
                val sub = if (t.type == "in") "درآمد / واریز" else "برداشت / خرید"
                info.addView(tv(sub, 11f, NC.MUTED))
                row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val sign = if (t.type == "in") "+" else "-"
                val amtColor = if (t.type == "in") NC.RED else NC.WHITE
                row.addView(tv(sign + Money.fmt(t.amount), 14f, amtColor, true))

                val icKind = if (t.type == "in") "arrow" else "basket"
                val ic = IconView(this).apply {
                    kind = icKind; color = NC.WHITE; boxed = true
                }
                val lpIc = LinearLayout.LayoutParams(dp(this, 38), dp(this, 38))
                lpIc.leftMargin = dp(this, 10)
                row.addView(ic, lpIc)

                row.setOnClickListener { showTxDialog(t, accName) }
                logCard.addView(row)

                if (idx < minOf(3, txs.size - 1)) {
                    val div = View(this)
                    div.setBackgroundColor(NC.STROKE)
                    logCard.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1)))
                }
            }
        }
        c.addView(logCard)
    }

    // ==================== TAB 1: REPORT ====================
    private fun buildReport(c: LinearLayout) {
        val jd = Jalali.today()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val tCol = LinearLayout(this)
        tCol.orientation = LinearLayout.VERTICAL
        tCol.addView(tv("گزارش", 20f, NC.WHITE, true))
        tCol.addView(tv("REPORT", 10f, NC.MUTED))
        head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val flt = IconView(this).apply { kind = "filter"; color = NC.WHITE; boxed = true }
        flt.setOnClickListener {
            val accs = Repo.accounts(this)
            val names = arrayOf("همه حساب‌ها") + accs.map { it.name }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("فیلتر حساب")
                .setItems(names) { _, i ->
                    reportAccFilter = if (i == 0) null else accs[i - 1].id
                    refresh()
                }.show()
        }
        head.addView(flt, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))
        c.addView(head)

        val segWrap = LinearLayout(this)
        segWrap.orientation = LinearLayout.HORIZONTAL
        segWrap.background = roundBg(NC.CARD, NC.STROKE, 14)
        segWrap.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4))
        for (m in listOf("هفته", "ماه", "سال")) {
            val active = reportMode == m
            val b = tv(m, 12f, if (active) Color.BLACK else NC.MUTED, active).apply {
                gravity = Gravity.CENTER
                if (active) background = roundBg(Color.WHITE, 0, 10)
                setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
                setOnClickListener { reportMode = m; refresh() }
            }
            segWrap.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val lpSeg = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpSeg.topMargin = dp(this, 12); lpSeg.bottomMargin = dp(this, 10)
        c.addView(segWrap, lpSeg)

        val dim = Jalali.daysInMonth(jd.jy, jd.jm)
        val (lo, hi) = when (reportMode) {
            "هفته" -> Pair(System.currentTimeMillis() - 7 * 86400000L, System.currentTimeMillis())
            "سال" -> Pair(
                Jalali.toMillis(jd.jy, 1, 1),
                Jalali.toMillis(jd.jy, 12, Jalali.daysInMonth(jd.jy, 12), 23, 59) + 59999
            )
            else -> Pair(
                Jalali.toMillis(jd.jy, jd.jm, 1),
                Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
            )
        }

        val accs = Repo.accounts(this)
        val filteredAcc = reportAccFilter?.let { listOf(it) }
        val (inc, exp) = Repo.totals(this, lo, hi, setOnClickListener {
                    Db.get(this@MainActivity).writableDatabase.delete("tx", "id=?", arrayOf(pending.id.toString()))
                    Notifier.cancel(this@MainActivity, pending.id)
                    refresh()
                }
            }
            val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp1.leftMargin = dp(this, 4); lp1.topMargin = dp(this, 10)
            val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp2.rightMargin = dp(this, 4); lp2.topMargin = dp(this, 10)
            btns.addView(btnReg, lp1)
            btns.addView(btnRej, lp2)
            smsCard.addView(btns)
        } else {
            smsCard.addView(tv("پیامک در انتظار نیست", 13f, NC.WHITE, true))
            smsCard.addView(tv("در پس‌زمینه گوش می‌ده", 11f, Color.parseColor("#FFD0D0")))
        }
        val lpSms = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpSms.leftMargin = dp(this, 5)
        midRow.addView(smsCard, lpSms)

        // Budget Card
        val monthLo = Jalali.toMillis(jd.jy, jd.jm, 1)
        val monthHi = Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
        val (_, expMonth) = Repo.totals(this, monthLo, monthHi, null)
        val bLimit = ExtraDb.budget(this, jd.jy * 100 + jd.jm)
        val pct = if (bLimit > 0) ((expMonth * 100) / bLimit).toInt() else 0

        val bdgCard = LinearLayout(this)
        bdgCard.orientation = LinearLayout.VERTICAL
        bdgCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        bdgCard.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))

        val bdgTop = LinearLayout(this)
        bdgTop.orientation = LinearLayout.HORIZONTAL
        bdgTop.addView(tv("BDG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bdgTop.addView(tv("خرج ${Jalali.monthName(jd.jm)}", 11f, NC.MUTED))
        bdgCard.addView(bdgTop)

        bdgCard.addView(tv(Money.fmt(expMonth), 18f, NC.WHITE, true))
        val bSeg = SegBarView(this).apply {
            count = 7
            active = (pct / 15).coerceIn(0, 7)
        }
        val lpBs = LinearLayout.LayoutParams(dp(this, 90), dp(this, 7))
        lpBs.topMargin = dp(this, 8)
        bdgCard.addView(bSeg, lpBs)
        bdgCard.addView(tv("$pct% بودجه", 11f, NC.MUTED))

        val lpBdg = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpBdg.rightMargin = dp(this, 5)
        midRow.addView(bdgCard, lpBdg)

        c.addView(midRow)

        // Next Installment Card
        val insts = ExtraDb.insts(this)
        val nextInst = insts.firstOrNull()
        val insCard = LinearLayout(this)
        insCard.orientation = LinearLayout.VERTICAL
        insCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        insCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12))
        insCard.setOnClickListener { tab = 2; refresh() }

        val insTop = LinearLayout(this)
        insTop.orientation = LinearLayout.HORIZONTAL
        insTop.addView(tv("INS / 02", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val dueDays = if (nextInst != null) ((nextInst.firstDueTs - Jalali.todayStart()) / 86400000L).toInt() else 0
        insTop.addView(tv(if (nextInst != null) "قسط بعدی · $dueDays روز دیگر" else "قسط فعالی نیست", 11f, NC.MUTED))
        insCard.addView(insTop)

        if (nextInst != null) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(tv("${nextInst.paidCount} از ${nextInst.totalCount}", 12f, NC.MUTED))
            row.addView(tv("${nextInst.provider} · ${Money.fmt(nextInst.instAmount)}", 15f, NC.WHITE, true).apply {
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            insCard.addView(row)

            val seg = SegBarView(this).apply {
                count = nextInst.totalCount
                active = nextInst.paidCount
            }
            val lpS = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 7))
            lpS.topMargin = dp(this, 8)
            insCard.addView(seg, lpS)
        }
        val lpIns = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpIns.topMargin = dp(this, 10); lpIns.bottomMargin = dp(this, 10)
        c.addView(insCard, lpIns)

        // Log Card
        val logCard = LinearLayout(this)
        logCard.orientation = LinearLayout.VERTICAL
        logCard.background = roundBg(NC.CARD, NC.STROKE, 20)
        logCard.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 8))

        val logTop = LinearLayout(this)
        logTop.orientation = LinearLayout.HORIZONTAL
        logTop.addView(tv("LOG", 10f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        logTop.addView(tv("آخرین تراکنش‌ها", 11f, NC.MUTED))
        logCard.addView(logTop)

        if (txs.isEmpty()) {
            logCard.addView(tv("هنوز تراکنشی ثبت نشده. از تب «دارایی» می‌تونی داده نمونه یا پیامک تست بزنی.", 12f, NC.MUTED).apply {
                setPadding(0, dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12))
            })
        } else {
            for ((idx, t) in txs.take(4).withIndex()) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(this, 10), 0, dp(this, 10))

                val info = LinearLayout(this)
                info.orientation = LinearLayout.VERTICAL
                val accName = accounts.firstOrNull { it.id == t.accountId }?.name ?: "حساب"
                val title = if (t.groupId != null) "انتقال · $accName" else accName
                info.addView(tv(title, 14f, NC.WHITE, true))
                val sub = if (t.type == "in") "درآمد / واریز" else "برداشت / خرید"
                info.addView(tv(sub, 11f, NC.MUTED))
                row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val sign = if (t.type == "in") "+" else "-"
                val amtColor = if (t.type == "in") NC.RED else NC.WHITE
                row.addView(tv(sign + Money.fmt(t.amount), 14f, amtColor, true))

                val icKind = when {
                    t.type == "in" -> "arrow"
                    else -> "basket"
                }
                val ic = IconView(this).apply {
                    kind = icKind; color = NC.WHITE; boxed = true
                }
                val lpIc = LinearLayout.LayoutParams(dp(this, 38), dp(this, 38))
                lpIc.leftMargin = dp(this, 10)
                row.addView(ic, lpIc)

                row.setOnClickListener { showTxDialog(t, accName) }
                logCard.addView(row)

                if (idx < minOf(3, txs.size - 1)) {
                    val div = View(this)
                    div.setBackgroundColor(NC.STROKE)
                    logCard.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this, 1)))
                }
            }
        }
        c.addView(logCard)
    }

    // ==================== TAB 1: REPORT ====================
    private fun buildReport(c: LinearLayout) {
        val jd = Jalali.today()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val tCol = LinearLayout(this)
        tCol.orientation = LinearLayout.VERTICAL
        tCol.addView(tv("گزارش", 20f, NC.WHITE, true))
        tCol.addView(tv("REPORT", 10f, NC.MUTED))
        head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val flt = IconView(this).apply { kind = "filter"; color = NC.WHITE; boxed = true }
        head.addView(flt, LinearLayout.LayoutParams(dp(this, 40), dp(this, 40)))
        c.addView(head)

        // Period segmented
        val segWrap = LinearLayout(this)
        segWrap.orientation = LinearLayout.HORIZONTAL
        segWrap.background = roundBg(NC.CARD, NC.STROKE, 14)
        segWrap.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4))
        for (m in listOf("هفته", "ماه", "سال")) {
            val active = reportMode == m
            val b = tv(m, 12f, if (active) Color.BLACK else NC.MUTED, active).apply {
                gravity = Gravity.CENTER
                if (active) background = roundBg(Color.WHITE, 0, 10)
                setPadding(0, dp(this@MainActivity, 7), 0, dp(this@MainActivity, 7))
                setOnClickListener { reportMode = m; refresh() }
            }
            segWrap.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val lpSeg = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpSeg.topMargin = dp(this, 12); lpSeg.bottomMargin = dp(this, 10)
        c.addView(segWrap, lpSeg)

        // Compute range
        val dim = Jalali.daysInMonth(jd.jy, jd.jm)
        val (lo, hi) = when (reportMode) {
            "هفته" -> Pair(System.currentTimeMillis() - 7 * 86400000L, System.currentTimeMillis())
            "سال" -> Pair(
                Jalali.toMillis(jd.jy, 1, 1),
                Jalali.toMillis(jd.jy, 12, Jalali.daysInMonth(jd.jy, 12), 23, 59) + 59999
            )
            else -> Pair(
                Jalali.toMillis(jd.jy, jd.jm, 1),
                Jalali.toMillis(jd.jy, jd.jm, dim, 23, 59) + 59999
            )
        }

        val accs = Repo.accounts(this)
        val filteredAcc = reportAccFilter?.let { listOf(it) }
        val (inc, exp) = Repo.totals(this,
