package app.pool.money

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout

internal fun MainActivity.buildMore(c: LinearLayout) {
    val head = LinearLayout(this)
    head.orientation = LinearLayout.HORIZONTAL
    head.gravity = Gravity.CENTER_VERTICAL
    val tCol = LinearLayout(this)
    tCol.orientation = LinearLayout.VERTICAL
    tCol.addView(tv("دارایی و تنظیمات", 20f, NC.WHITE, true))
    tCol.addView(tv("ASSETS & SETTINGS", 10f, NC.MUTED))
    head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    c.addView(head)

    val etSearch = EditText(this)
    etSearch.hint = "جستجو در تراکنش‌ها (مبلغ، حساب یا متن پیامک)..."
    etSearch.setText(searchQuery)
    etSearch.setTextColor(NC.WHITE)
    etSearch.setHintTextColor(NC.MUTED)
    etSearch.setBackground(roundBg(NC.CARD, NC.STROKE, 14))
    etSearch.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10))
    etSearch.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            searchQuery = s?.toString() ?: ""
        }
    })
    val lpSearch = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    lpSearch.topMargin = dp(this, 12); lpSearch.bottomMargin = dp(this, 8)
    c.addView(etSearch, lpSearch)

    val searchBtn = tv("جستجو کن", 13f, Color.BLACK, true).apply {
        gravity = Gravity.CENTER
        background = roundBg(Color.WHITE, 0, 12)
        setPadding(0, dp(this@MainActivity, 9), 0, dp(this@MainActivity, 9))
        setOnClickListener { refresh() }
    }
    c.addView(searchBtn)

    if (searchQuery.isNotBlank()) {
        val q = searchQuery.trim()
        val all = Repo.txs(this, 500)
        val accs = Repo.accounts(this).associateBy { it.id }
        val found = all.filter { t ->
            (accs[t.accountId]?.name ?: "").contains(q, true) ||
                t.raw.contains(q, true) ||
                Money.fmt(t.amount).contains(q) ||
                t.amount.toString().contains(q)
        }
        val resBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(NC.CARD, NC.STROKE, 16)
            setPadding(dp(this@MainActivity, 12), dp(this@MainActivity, 10), dp(this@MainActivity, 12), dp(this@MainActivity, 10))
        }
        resBox.addView(tv("نتیجه جستجو: ${found.size} مورد", 11f, NC.MUTED))
        for (t in found.take(10)) {
            val accName = accs[t.accountId]?.name ?: "حساب"
            val sign = if (t.type == "in") "+" else "-"
            val row = tv("$sign${Money.fmt(t.amount)} · $accName", 13f, NC.WHITE, true)
            row.setPadding(0, dp(this, 8), 0, dp(this, 8))
            row.setOnClickListener { showTxDialog(t, accName) }
            resBox.addView(row)
        }
        val lpRes = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpRes.topMargin = dp(this, 8); lpRes.bottomMargin = dp(this, 8)
        c.addView(resBox, lpRes)
    }

    val assets = ExtraDb.assets(this)
    val assetBox = LinearLayout(this)
    assetBox.orientation = LinearLayout.VERTICAL
    assetBox.background = roundBg(NC.CARD, NC.STROKE, 18)
    assetBox.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))
    val aTop = LinearLayout(this)
    aTop.orientation = LinearLayout.HORIZONTAL
    aTop.addView(tv("دارایی‌ها (طلا، دلار و...)", 12f, NC.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    aTop.addView(tv("+ افزودن", 12f, NC.WHITE, true).apply {
        setOnClickListener { addAssetDialog() }
    })
    assetBox.addView(aTop)
    if (assets.isEmpty()) {
        assetBox.addView(tv("دارایی ثبت نشده", 12f, NC.MUTED).apply {
            setPadding(0, dp(this@MainActivity, 8), 0, 0)
        })
    } else {
        for (a in assets) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.setPadding(0, dp(this, 8), 0, 0)
            r.addView(tv(a.kind, 14f, NC.WHITE, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(tv(Money.fmt(a.amount) + " تومان", 13f, NC.WHITE))
            assetBox.addView(r)
        }
    }
    val lpAsset = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    lpAsset.topMargin = dp(this, 12); lpAsset.bottomMargin = dp(this, 10)
    c.addView(assetBox, lpAsset)

    val tools = LinearLayout(this)
    tools.orientation = LinearLayout.VERTICAL
    tools.background = roundBg(NC.CARD, NC.STROKE, 18)
    tools.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10))

    fun addTool(label: String, action: () -> Unit) {
        val b = tv(label, 13f, NC.WHITE, true).apply {
            background = roundBg(NC.CARD2, NC.STROKE, 12)
            setPadding(dp(this@MainActivity, 12), dp(this@MainActivity, 10), dp(this@MainActivity, 12), dp(this@MainActivity, 10))
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(this@MainActivity, 6); lp.bottomMargin = dp(this@MainActivity, 6)
        tools.addView(b, lp)
    }

    addTool("1) دادن اجازه‌ها (پیامک و نوتیفیکیشن)") { askPerms() }
    addTool("2) تنظیمات اپ (Allow restricted settings)") {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        i.data = Uri.parse("package:$packageName")
        startActivity(i)
    }
    addTool("3) افزودن بانک از پیامک‌ها") { pickBank() }
    addTool("تست پیامک نمونه و نوتیف") { showTestSmsDialog() }
    addTool("تست انتقال بین دو حساب") {
        testAcc("تست A", "test-a")
        testAcc("تست B", "test-b")
        Ingest.handle(this, "test-a", "برداشت: 611,000 ریال\nمانده: 1,258,260 ریال")
        Ingest.handle(this, "test-b", "+600,000\nمانده: 9,344,520")
        refresh()
    }
    addTool("بارگذاری داده‌های نمونه (اقساط/اشخاص/دارایی)") {
        ExtraDb.seedDemo(this)
        refresh()
    }
    addTool("تنظیم سقف بودجه ماهانه") { setBudgetDialog() }
    addTool("پاک‌کردن همه تراکنش‌ها") {
        AlertDialog.Builder(this)
            .setMessage("همه تراکنش‌ها پاک بشن؟ حساب‌ها می‌مونن.")
            .setPositiveButton("پاک کن") { _, _ ->
                Repo.deleteAllTx(this)
                refresh()
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    val lpTools = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    lpTools.bottomMargin = dp(this, 12)
    c.addView(tools, lpTools)
}
