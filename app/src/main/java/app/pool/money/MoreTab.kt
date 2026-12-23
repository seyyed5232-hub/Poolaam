package app.pool.money

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout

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
