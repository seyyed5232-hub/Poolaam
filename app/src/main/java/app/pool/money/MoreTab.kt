package app.pool.money

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout

private fun norm(s: String): String =
    s.lowercase()
        .replace("ي", "ی").replace("ك", "ک")
        .replace("٠", "0").replace("١", "1").replace("٢", "2").replace("٣", "3")
        .replace("٤", "4").replace("٥", "5").replace("٦", "6").replace("٧", "7")
        .replace("٨", "8").replace("٩", "9")
        .replace("۰", "0").replace("۱", "1").replace("۲", "2").replace("۳", "3")
        .replace("۴", "4").replace("۵", "5").replace("۶", "6").replace("۷", "7")
        .replace("۸", "8").replace("۹", "9")
        .replace(",", "").replace("٬", "").replace(" ", "").replace("\u200c", "")

internal fun MainActivity.buildMore(c: LinearLayout) {
    val act = this
    val head = LinearLayout(this)
    head.orientation = LinearLayout.HORIZONTAL
    head.gravity = Gravity.CENTER_VERTICAL
    val tCol = LinearLayout(this)
    tCol.orientation = LinearLayout.VERTICAL
    tCol.addView(txt("دارایی و تنظیمات", 20f, NC.WHITE, 300))
    tCol.addView(txt("ASSETS & SETTINGS", 10f, NC.MUTED, 400))
    head.addView(tCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    c.addView(head)

    val etSearch = EditText(this)
    etSearch.hint = "دنبال چیزی می‌گردی؟"
    etSearch.setText(searchQuery)
    etSearch.setTextColor(NC.WHITE)
    etSearch.setHintTextColor(NC.MUTED)
    etSearch.textSize = 14f
    etSearch.typeface = fontText(400)
    etSearch.minHeight = dp(this, 48)
    etSearch.background = roundBg(NC.CARD2, NC.STROKE, 14)
    etSearch.setPadding(dp(this, 14), dp(this, 10), dp(this, 14), dp(this, 10))
    etSearch.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            searchQuery = s?.toString() ?: ""
        }
    })
    val lpSearch = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
    lpSearch.topMargin = dp(this, 12); lpSearch.bottomMargin = dp(this, 8)
    c.addView(etSearch, lpSearch)

    val searchBtn = txt("جستجو کن", 13f, Color.BLACK, 500).apply {
        gravity = Gravity.CENTER
        background = roundBg(NC.WHITE, 0, 12)
        setPadding(0, dp(act, 9), 0, dp(act, 9))
        setOnClickListener { act.refresh(true) }
    }
    c.addView(searchBtn)

    if (searchQuery.isNotBlank()) {
        val q = norm(searchQuery)
        val resBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12))
        }
        var totalFound = 0

        val accs = Repo.accounts(this).associateBy { it.id }
        val txSearch = Repo.searchTxs(this, searchQuery)
        val txs = txSearch.items
        if (txSearch.total > 0) {
            resBox.addView(txt("تراکنش‌ها (${txSearch.total})", 11f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 4), 0, dp(act, 4))
            })
            for (t in txs) {
                val accName = accs[t.accountId]?.name ?: "حساب"
                val sign = if (t.type == "in") "+" else "-"
                val row = txt("$sign${Money.fmt(t.amount)} · $accName · ${Jalali.formatShort(t.ts)} ${Jalali.formatTime(t.ts)}", 12f, NC.WHITE, 500)
                row.setPadding(0, dp(act, 7), 0, dp(act, 7))
                row.setOnClickListener { showTxDialog(t, accName) }
                resBox.addView(row)
            }
            if (txSearch.total > txs.size) {
                resBox.addView(txt("نمایش ۱۰ نتیجهٔ اخیر از ${txSearch.total} تراکنش", 10f, NC.MUTED, 400))
            }
            totalFound += txSearch.total
        }

        val installmentCategories = ExtraDb.installmentCategories(this).associateBy { it.id }
        val insts = ExtraDb.insts(this, includeCompleted = true).filter { ins ->
            val category = ins.categoryId?.let { installmentCategories[it]?.name }.orEmpty()
            val dueDate = Jalali.formatShort(ins.firstDueTs)
            val state = when {
                !ins.active -> "غیرفعال متوقف"
                ins.paidCount >= ins.totalCount -> "تکمیل شده پرداخت شده"
                else -> "فعال باقی مانده پرداخت نشده"
            }
            norm("${ins.provider} ${ins.title} ${ins.paymentAccount} ${category} " +
                "${ins.totalAmount} ${Money.fmt(ins.totalAmount)} ${ins.instAmount} " +
                "${Money.fmt(ins.instAmount)} ${ins.paidCount} ${ins.totalCount} " +
                "$dueDate $state قسط اقساط").contains(q)
        }
        if (insts.isNotEmpty()) {
            resBox.addView(txt("اقساط (${insts.size})", 11f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 8), 0, dp(act, 4))
            })
            for (ins in insts) {
                val category = ins.categoryId?.let { installmentCategories[it]?.name }
                val detail = listOfNotNull(category, ins.paymentAccount.takeIf { it.isNotBlank() }).joinToString(" · ")
                val row = txt("${ins.provider} · ${ins.title} · قسط ${Money.fmt(ins.instAmount)}" +
                    (if (detail.isNotBlank()) " · $detail" else ""), 12f, NC.WHITE, 500)
                row.setPadding(0, dp(act, 7), 0, dp(act, 7))
                row.setOnClickListener {
                    act.showInstallmentEditSheet(ins)
                }
                resBox.addView(row)
            }
            totalFound += insts.size
        }

        val entries = ExtraDb.personEntries(this).filter { e ->
            val settlements = ExtraDb.personSettlements(this, e.id)
                .joinToString(" ") { "${it.amount} ${Money.fmt(it.amount)} ${it.note} ${it.settledAt}" }
            val directionLabel = if (e.direction == "claim") "طلب طلبکار" else "بدهی بدهکار"
            norm("${e.personName} ${e.note} ${e.direction} $directionLabel ${e.originalAmount} " +
                "${e.remainingAmount} ${Money.fmt(e.originalAmount)} ${Money.fmt(e.remainingAmount)} " +
                "${Jalali.formatShort(e.createdAt)} ${e.dueAt?.let { Jalali.formatShort(it) } ?: ""} $settlements").contains(q)
        }
        if (entries.isNotEmpty()) {
            resBox.addView(txt("بدهی‌ها و طلب‌ها (${entries.size})", 11f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 8), 0, dp(act, 4))
            })
            for (e in entries) {
                val kind = if (e.direction == "claim") "طلب" else "بدهی"
                val row = txt("${e.personName} · $kind · ${Money.fmt(e.remainingAmount)}", 12f, NC.WHITE, 500)
                row.setPadding(0, dp(act, 7), 0, dp(act, 7))
                row.setOnClickListener { act.showPersonEntryDetail(e.id) }
                resBox.addView(row)
            }
            totalFound += entries.size
        }

        val assets = ExtraDb.assets(this).filter { a ->
            norm("${a.kind} ${a.amount} ${Money.fmt(a.amount)}").contains(q)
        }
        if (assets.isNotEmpty()) {
            resBox.addView(txt("دارایی‌ها (${assets.size})", 11f, NC.MUTED, 400).apply {
                setPadding(0, dp(act, 8), 0, dp(act, 4))
            })
            for (a in assets) {
                val row = txt("${a.kind} · ${Money.fmt(a.amount)} تومان", 12f, NC.WHITE, 500)
                row.setPadding(0, dp(act, 7), 0, dp(act, 7))
                resBox.addView(row)
            }
            totalFound += assets.size
        }

        if (totalFound == 0) {
            resBox.addView(txt("نتیجه‌ای پیدا نشد", 12f, NC.MUTED, 400))
        }
        val lpRes = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lpRes.topMargin = dp(this, 10); lpRes.bottomMargin = dp(this, 10)
        c.addView(resBox, lpRes)
    }

    // Assets
    val assets = ExtraDb.assets(this)
    val assetBox = LinearLayout(this)
    assetBox.orientation = LinearLayout.VERTICAL
    assetBox.background = cardBg()
    assetBox.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))
    val aTop = LinearLayout(this)
    aTop.orientation = LinearLayout.HORIZONTAL
    aTop.addView(txt("دارایی‌ها (طلا، دلار و...)", 12f, NC.MUTED, 400), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    aTop.addView(txt("+ افزودن", 12f, NC.WHITE, 500).apply {
        setOnClickListener { addAssetDialog() }
    })
    assetBox.addView(aTop)
    if (assets.isEmpty()) {
        assetBox.addView(txt("دارایی ثبت نشده", 12f, NC.MUTED, 400).apply {
            setPadding(0, dp(act, 8), 0, 0)
        })
    } else {
        for (a in assets) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.setPadding(0, dp(this, 8), 0, 0)
            r.addView(txt(a.kind, 14f, NC.WHITE, 500), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(mono("${Money.fmt(a.amount)} تومان", 13f, NC.WHITE, false))
            assetBox.addView(r)
        }
    }
    val lpAsset = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
    lpAsset.topMargin = dp(this, 12); lpAsset.bottomMargin = dp(this, 10)
    c.addView(assetBox, lpAsset)

    // Tools
    val tools = LinearLayout(this)
    tools.orientation = LinearLayout.VERTICAL
    tools.background = cardBg()
    tools.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10))

    fun addTool(label: String, action: () -> Unit) {
        val b = txt(label, 13f, NC.WHITE, 500).apply {
            background = tileBg()
            setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(act, 6); lp.bottomMargin = dp(act, 6)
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
    addTool("ثبت یک انتقال نمونه بین دو حساب") {
        val transferId = ExtraDb.addDemoTransfer(act)
        if (transferId > 0L) {
            toast("انتقال نمونه ثبت شد")
            act.refresh(true)
        } else {
            toast("ثبت انتقال نمونه ناموفق بود")
        }
    }
    addTool("بارگذاری داده‌های نمونه (تراکنش/اقساط/اشخاص/دارایی)") {
        ExtraDb.seedDemo(act)
        act.refresh(true)
    }
    addTool("تنظیم سقف بودجه ماهانه") { setBudgetDialog() }
    addTool("پاک‌کردن همه تراکنش‌ها") {
        act.showNothingConfirm(
            "پاک‌کردن همه تراکنش‌ها",
            message = "همه تراکنش‌ها پاک بشن؟ حساب‌ها می‌مونن.",
            positive = "پاک کن"
        ) {
            Repo.deleteAllTx(act)
            act.refresh(true)
        }
    }

    val lpTools = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
    lpTools.bottomMargin = dp(this, 12)
    c.addView(tools, lpTools)
}
