package app.pool.money

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

private fun ledgerDp(context: android.content.Context, value: Float): Int =
    android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

internal fun MainActivity.buildPeopleLedgerSection(target: LinearLayout) {
    target.removeAllViews()
    val entries = ExtraDb.personEntries(this)
    val people = ExtraDb.people(this)
    val debt = entries.filter { it.direction == "debt" }.fold(0L) { a, e -> saturatingAdd(a, e.remainingAmount) }
    val claim = entries.filter { it.direction == "claim" }.fold(0L) { a, e -> saturatingAdd(a, e.remainingAmount) }
    fun text(value: String, size: Float, color: Int, weight: Int = 400) = TextView(this).apply {
        this.text = value; setTextColor(color); textSize = size; typeface = fontText(weight); includeFontPadding = false
    }
    fun money(value: Long, size: Float) = TextView(this).apply {
        text = Money.fmt(value); setTextColor(Color.WHITE); textSize = size; typeface = fontMono()
        gravity = Gravity.LEFT; layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    val summary = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = roundBg(ReportTokens.card, 0, 16)
        setPadding(ledgerDp(this@buildPeopleLedgerSection, 16f), ledgerDp(this@buildPeopleLedgerSection, 16f), ledgerDp(this@buildPeopleLedgerSection, 16f), ledgerDp(this@buildPeopleLedgerSection, 14f))
    }
    summary.addView(text("خالص حساب اشخاص", 12f, ReportTokens.muted))
    val net = saturatingAdd(claim, -debt)
    summary.addView(TextView(this).apply {
        this.text = (if (net > 0) "+" else if (net < 0) "−" else "") + Money.fmt(if (net == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(net))
        setTextColor(Color.WHITE); textSize = 30f; typeface = fontMono(); layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.RIGHT; setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 7f), 0, ledgerDp(this@buildPeopleLedgerSection, 12f))
    })
    val totals = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
    listOf("طلب از دیگران" to claim, "بدهی به دیگران" to debt).forEach { pair ->
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(pair.first, 11f, ReportTokens.muted))
        col.addView(money(pair.second, 17f).apply { setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 5f), 0, 0) })
        totals.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    }
    summary.addView(totals)
    target.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ledgerDp(this@buildPeopleLedgerSection, 18f) })

    val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
    header.addView(text("دفتر حساب اشخاص", 15f, ReportTokens.text, 500), LinearLayout.LayoutParams(0, -2, 1f))
    header.addView(text("＋ ثبت مورد", 12f, Color.WHITE, 500).apply {
        background = roundBg(Color.parseColor("#242424"), 0, 10)
        setPadding(ledgerDp(this@buildPeopleLedgerSection, 12f), ledgerDp(this@buildPeopleLedgerSection, 9f), ledgerDp(this@buildPeopleLedgerSection, 12f), ledgerDp(this@buildPeopleLedgerSection, 9f))
        setOnClickListener { addPersonLedgerEntry() }
    })
    target.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ledgerDp(this@buildPeopleLedgerSection, 12f) })

    val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
    listOf("همه", "بدهکار", "طلبکار", "سررسیدگذشته").forEach { filter ->
        val active = personLedgerFilter == filter
        filters.addView(text(filter, 11f, if (active) Color.BLACK else ReportTokens.muted, 500).apply {
            gravity = Gravity.CENTER; background = roundBg(if (active) Color.WHITE else ReportTokens.card, 0, 18)
            setPadding(ledgerDp(this@buildPeopleLedgerSection, 12f), ledgerDp(this@buildPeopleLedgerSection, 8f), ledgerDp(this@buildPeopleLedgerSection, 12f), ledgerDp(this@buildPeopleLedgerSection, 8f))
            setOnClickListener { personLedgerFilter = filter; refresh(true) }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ledgerDp(this@buildPeopleLedgerSection, 7f) })
    }
    target.addView(filters, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ledgerDp(this@buildPeopleLedgerSection, 12f) })

    val today = Jalali.todayStart()
    val visible = people.filter { p ->
        val rows = entries.filter { it.personId == p.id && it.remainingAmount > 0L }
        when (personLedgerFilter) {
            "بدهکار" -> rows.any { it.direction == "debt" }
            "طلبکار" -> rows.any { it.direction == "claim" }
            "سررسیدگذشته" -> rows.any { it.dueAt != null && it.dueAt < today }
            else -> rows.isNotEmpty()
        }
    }
    if (visible.isEmpty()) {
        target.addView(text(if (entries.isEmpty()) "هنوز حسابی ثبت نکرده‌ای. اولین بدهی یا طلب را اضافه کن." else "موردی در این فیلتر وجود ندارد.", 13f, ReportTokens.muted).apply {
            gravity = Gravity.CENTER; setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 34f), 0, ledgerDp(this@buildPeopleLedgerSection, 34f))
        })
    }
    visible.forEach { person ->
        val rows = entries.filter { it.personId == person.id && it.remainingAmount > 0L }
        val pDebt = rows.filter { it.direction == "debt" }.fold(0L) { a, e -> saturatingAdd(a, e.remainingAmount) }
        val pClaim = rows.filter { it.direction == "claim" }.fold(0L) { a, e -> saturatingAdd(a, e.remainingAmount) }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundBg(ReportTokens.card, 0, 13)
            setPadding(ledgerDp(this@buildPeopleLedgerSection, 14f), ledgerDp(this@buildPeopleLedgerSection, 14f), ledgerDp(this@buildPeopleLedgerSection, 14f), ledgerDp(this@buildPeopleLedgerSection, 13f))
            isClickable = true; isFocusable = true
            setOnClickListener { openPersonLedger(person.id, person.name) }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        top.addView(text(person.name, 15f, ReportTokens.text, 500), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(text(rows.size.toString() + " مورد باز", 10f, ReportTokens.muted))
        card.addView(top)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 12f), 0, 0) }
        listOf("طلب" to pClaim, "بدهی" to pDebt).forEach { pair ->
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(pair.first, 10f, ReportTokens.muted))
            col.addView(money(pair.second, 14f).apply { setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 4f), 0, 0) })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        }
        card.addView(row)
        if (rows.any { it.dueAt != null && it.dueAt < today }) card.addView(text("دارای مورد سررسیدگذشته", 10f, ReportTokens.red).apply { setPadding(0, ledgerDp(this@buildPeopleLedgerSection, 9f), 0, 0) })
        target.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ledgerDp(this@buildPeopleLedgerSection, 9f) })
    }
    target.setPadding(0, 0, 0, ledgerDp(this, 100f))
}

internal fun MainActivity.addPersonLedgerEntry(personId: Long? = null, personName: String = "") {
    showNothingList("نوع حساب", listOf("طلب از این شخص", "بدهی به این شخص")) { choice ->
        val direction = if (choice == 0) "claim" else "debt"
        showNothingMultiInput(
            if (personId == null) "ثبت حساب جدید" else "ثبت مورد جدید · " + personName,
            listOf(DialogField("نام شخص", personName), DialogField("مبلغ به تومان", numeric = true),
                DialogField("سررسید شمسی (اختیاری، مثل ۱۴۰۵/۱۰/۰۵)"), DialogField("توضیحات (اختیاری)"))
        ) { values ->
            val name = values.getOrElse(0) { "" }.trim()
            val raw = values.getOrElse(1) { "" }.map { ch ->
                when (ch.code) { in 0x06F0..0x06F9 -> ('0'.code + ch.code - 0x06F0).toChar(); in 0x0660..0x0669 -> ('0'.code + ch.code - 0x0660).toChar(); else -> ch }
            }.joinToString("").replace(",", "").replace("٬", "").trim()
            val amount = raw.toLongOrNull() ?: 0L
            val dueText = values.getOrElse(2) { "" }.trim()
            val due = if (dueText.isBlank()) null else Jalali.parseManualDateTime(dueText, "12:00")
            if (name.isBlank()) toast("نام شخص را وارد کن")
            else if (amount <= 0L) toast("مبلغ باید بیشتر از صفر باشد")
            else if (dueText.isNotBlank() && due == null) toast("تاریخ سررسید معتبر نیست")
            else {
                val id = ExtraDb.addPersonEntry(this, personId, name, direction, amount, due, values.getOrElse(3) { "" })
                if (id > 0L) { toast("مورد جدید ثبت شد"); refresh(true) } else toast("ثبت مورد انجام نشد")
            }
        }
    }
}

internal fun MainActivity.openPersonLedger(personId: Long, personName: String) {
    val entries = ExtraDb.personEntries(this, personId)
    val labels = entries.map { e ->
        (if (e.direction == "claim") "طلب" else "بدهی") + " · " + Money.fmt(e.originalAmount) + " تومان · " +
            if (e.remainingAmount == 0L) "تسویه‌شده" else "مانده " + Money.fmt(e.remainingAmount)
    }.toMutableList()
    labels.add("＋ ثبت بدهی یا طلب جدید")
    labels.add("بستن")
    showNothingList("حساب " + personName, labels) { index ->
        if (index == entries.size) addPersonLedgerEntry(personId, personName)
        else if (index < entries.size) {
            val e = entries[index]
            val actions = mutableListOf<String>()
            if (e.remainingAmount > 0L) { actions.add("تسویه کامل · " + Money.fmt(e.remainingAmount) + " تومان"); actions.add("ثبت تسویه جزئی") }
            actions.add("تاریخچه تسویه‌ها")
            showNothingList(personName + " · " + if (e.direction == "claim") "طلب" else "بدهی", actions) { action ->
                if (e.remainingAmount > 0L && action == 0) {
                    val remaining = ExtraDb.settlePersonEntry(this, e.id, e.remainingAmount)
                    toast(if (remaining == 0L) "تسویه کامل ثبت شد" else "ثبت تسویه انجام نشد")
                    refresh(true)
                } else if (e.remainingAmount > 0L && action == 1) {
                    showNothingInput("مبلغ تسویه · " + personName, hint = "مبلغ به تومان", numeric = true, positiveLabel = "ثبت تسویه") { raw ->
                        val normalized = raw.map { ch ->
                            when (ch.code) { in 0x06F0..0x06F9 -> ('0'.code + ch.code - 0x06F0).toChar(); in 0x0660..0x0669 -> ('0'.code + ch.code - 0x0660).toChar(); else -> ch }
                        }.joinToString("").replace(",", "").replace("٬", "").trim()
                        val payment = normalized.toLongOrNull() ?: 0L
                        if (payment <= 0L) toast("مبلغ معتبر وارد کن")
                        else {
                            val remaining = ExtraDb.settlePersonEntry(this, e.id, payment)
                            if (remaining == null) toast("ثبت تسویه انجام نشد")
                            else { toast(if (remaining == 0L) "تسویه کامل شد" else "تسویه جزئی ثبت شد · مانده " + Money.fmt(remaining)); refresh(true) }
                        }
                    }
                } else {
                    val history = ExtraDb.personSettlements(this, e.id)
                    val rows = if (history.isEmpty()) listOf("هنوز تسویه‌ای ثبت نشده") else history.map {
                        Jalali.formatShort(it.settledAt) + " · " + Money.fmt(it.amount) + " تومان" + if (it.note.isBlank()) "" else " · " + it.note
                    }
                    showNothingList("تاریخچه تسویه · " + personName, rows + "بستن") { }
                }
            }
        }
    }
}
