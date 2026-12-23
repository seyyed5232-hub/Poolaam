package app.pool.money

import android.content.ContentValues
import android.content.Context

internal fun txMetaNeedsMemoColumn(columns: Set<String>): Boolean = "memo" !in columns
internal fun txMetaNeedsTitleColumn(columns: Set<String>): Boolean = "title" !in columns
internal fun txMetaTitleMigrationSql(columns: Set<String>): String? =
    if (txMetaNeedsTitleColumn(columns)) "ALTER TABLE tx_meta ADD COLUMN title TEXT NOT NULL DEFAULT ''" else null

/**
 * intervalDays=30 is the app's monthly installment cadence.
 * Monthly dates follow the Jalali calendar and stay at month-end when the
 * previous due date was the last day of its month (29/30/31-day months).
 * Other values remain calendar-day intervals.
 */
internal fun advanceInstallmentDue(ts: Long, intervalDays: Int, anchorDay: Int = 0): Long {
    if (intervalDays != 30) {
        return java.util.Calendar.getInstance().apply {
            timeInMillis = ts
            add(java.util.Calendar.DAY_OF_YEAR, intervalDays)
        }.timeInMillis
    }

    val source = Jalali.fromMillis(ts)
    val sourceCalendar = java.util.Calendar.getInstance().apply { timeInMillis = ts }
    val sourceMonthLength = Jalali.daysInMonth(source.jy, source.jm)
    val preferredDay = when (anchorDay) {
        in 1..31 -> anchorDay
        32 -> 32 // 32 is the persisted "last day of month" anchor.
        else -> if (source.jd == sourceMonthLength) 32 else source.jd
    }
    val monthIndex = source.jy * 12 + (source.jm - 1) + 1
    val targetYear = Math.floorDiv(monthIndex, 12)
    val targetMonth = Math.floorMod(monthIndex, 12) + 1
    val targetMonthLength = Jalali.daysInMonth(targetYear, targetMonth)
    val targetDay = if (preferredDay == 32) targetMonthLength else minOf(preferredDay, targetMonthLength)
    val (gy, gm, gd) = Jalali.toGregorian(targetYear, targetMonth, targetDay)

    return sourceCalendar.apply {
        // Reset the day before changing month/year: otherwise a Gregorian day
        // such as 31 can overflow into the following month before gd is applied.
        set(java.util.Calendar.DAY_OF_MONTH, 1)
        set(java.util.Calendar.YEAR, gy)
        set(java.util.Calendar.MONTH, gm - 1)
        set(java.util.Calendar.DAY_OF_MONTH, gd)
    }.timeInMillis
}

internal fun settledPersonAmount(current: Long, payment: Long): Long {
    require(payment > 0L)
    return when {
        current > 0L -> current - minOf(payment, current)
        current < 0L -> {
            // Negating Long.MIN_VALUE overflows. No positive Long payment can
            // fully settle it, but adding the payment remains within Long range.
            if (current != Long.MIN_VALUE && payment >= -current) 0L
            else current + payment
        }
        else -> 0L
    }
}

internal fun txMetaMemoMigrationSql(columns: Set<String>): String? =
    if (txMetaNeedsMemoColumn(columns)) "ALTER TABLE tx_meta ADD COLUMN memo TEXT NOT NULL DEFAULT ''" else null

// Keep the eligibility predicate shared by both the read and guarded update in payInst.
internal const val INSTALLMENT_PAYMENT_ELIGIBILITY = "active=1 AND total_count BETWEEN 1 AND 36 AND paid_count>=0 AND paid_count<total_count AND first_due_ts>0 AND interval_days>0 AND installment_amount>0 AND installment_amount<=9223372036854775807/total_count AND total_amount=installment_amount*total_count"

internal fun isInstallmentScheduleValid(inst: ExtraDb.Inst): Boolean =
    inst.totalCount in 1..36 && inst.paidCount in 0..inst.totalCount &&
        inst.instAmount > 0L &&
        inst.instAmount <= Long.MAX_VALUE / inst.totalCount.toLong() &&
        inst.totalAmount == inst.instAmount * inst.totalCount.toLong() &&
        inst.firstDueTs > 0L && inst.intervalDays > 0 &&
        try { Jalali.fromMillis(inst.firstDueTs); true } catch (_: IllegalArgumentException) { false }

object ExtraDb {
    data class Inst(
        val id: Long, val provider: String, val title: String,
        val totalAmount: Long, val paidCount: Int, val totalCount: Int,
        val instAmount: Long, val firstDueTs: Long, val intervalDays: Int, val active: Boolean,
        val paymentAccount: String = "بانک تجارت", val remindBefore: Boolean = true,
        val remindDue: Boolean = true, val remindAfter: Boolean = true,
        val anchorDay: Int = 0,
        val categoryId: Long? = null
    )
    data class InstallmentCategory(val id: Long, val name: String)
    data class InstallmentPayment(
        val id: Long, val installmentId: Long, val provider: String, val title: String,
        val installmentNumber: Int, val totalCount: Int, val amount: Long,
        val paidAt: Long?, val isLegacy: Boolean
    )
    data class Person(val id: Long, val name: String, val amount: Long)
    data class PersonEntry(
        val id: Long, val personId: Long, val personName: String, val direction: String,
        val originalAmount: Long, val remainingAmount: Long, val createdAt: Long,
        val dueAt: Long?, val note: String
    )
    data class PersonSettlement(
        val id: Long, val entryId: Long, val amount: Long, val settledAt: Long, val note: String,
        val personName: String = "", val direction: String = "", val remainingAfter: Long = -1L
    )
    data class Asset(val id: Long, val kind: String, val amount: Long)

    private fun db(c: Context) = Db.get(c).writableDatabase

    @Synchronized
    fun ensure(c: Context) {
        val d = db(c)
        val migrationPrefs = c.getSharedPreferences("poolaam_migrations", Context.MODE_PRIVATE)
        d.beginTransaction()
        try {
            d.execSQL(
                "CREATE TABLE IF NOT EXISTS app_migrations (migration_key TEXT PRIMARY KEY, applied_at INTEGER NOT NULL DEFAULT 0)"
            )
            fun markMigration(key: String) {
                d.execSQL(
                    "INSERT OR IGNORE INTO app_migrations(migration_key,applied_at) VALUES(?,?)",
                    arrayOf(key, System.currentTimeMillis())
                )
            }
            fun migrationApplied(key: String, legacyPreference: String): Boolean {
                val recordedInDb = d.rawQuery(
                    "SELECT 1 FROM app_migrations WHERE migration_key=?",
                    arrayOf(key)
                ).use { it.moveToFirst() }
                if (recordedInDb) return true
                val recordedInLegacyPrefs = migrationPrefs.getBoolean(legacyPreference, false)
                if (recordedInLegacyPrefs) markMigration(key)
                return recordedInLegacyPrefs
            }
            d.execSQL(
                "CREATE TABLE IF NOT EXISTS installments (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, provider TEXT NOT NULL, title TEXT NOT NULL, " +
                    "total_amount INTEGER NOT NULL, paid_count INTEGER NOT NULL DEFAULT 0, " +
                    "total_count INTEGER NOT NULL, installment_amount INTEGER NOT NULL, " +
                    "first_due_ts INTEGER NOT NULL, interval_days INTEGER NOT NULL DEFAULT 30, " +
                    "anchor_day INTEGER NOT NULL DEFAULT 0, " +
                    "active INTEGER NOT NULL DEFAULT 1, payment_account TEXT NOT NULL DEFAULT 'بانک تجارت', " +
                    "remind_before INTEGER NOT NULL DEFAULT 1, remind_due INTEGER NOT NULL DEFAULT 1, " +
                    "remind_after INTEGER NOT NULL DEFAULT 1)"
            )
            d.execSQL(
                "CREATE TABLE IF NOT EXISTS installment_payments (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, installment_id INTEGER NOT NULL, " +
                    "provider TEXT NOT NULL, title TEXT NOT NULL, installment_number INTEGER NOT NULL, " +
                    "total_count INTEGER NOT NULL, amount INTEGER NOT NULL CHECK(amount>0), " +
                    "paid_at INTEGER, is_legacy INTEGER NOT NULL DEFAULT 0)"
            )
            d.execSQL("CREATE INDEX IF NOT EXISTS installment_payments_date ON installment_payments(paid_at,id)")
            // Older versions kept only paid_count, not the actual payment dates.
            // Preserve those totals as undated legacy events instead of inventing dates.
            if (!migrationApplied("installment_history_legacy_v1", "installment_history_legacy_v1")) {
                d.execSQL(
                    "INSERT INTO installment_payments(installment_id,provider,title,installment_number,total_count,amount,paid_at,is_legacy) " +
                        "SELECT id,provider,title,paid_count,total_count,installment_amount*paid_count,NULL,1 " +
                        "FROM installments WHERE paid_count>0 AND paid_count<=total_count " +
                        "AND installment_amount>0 AND installment_amount<=9223372036854775807/paid_count"
                )
                markMigration("installment_history_legacy_v1")
            }
            fun ensureColumn(name: String, declaration: String) {
                val exists = d.rawQuery("PRAGMA table_info(installments)", null).use { cur ->
                    var found = false
                    while (cur.moveToNext()) if (cur.getString(1) == name) found = true
                    found
                }
                if (!exists) d.execSQL("ALTER TABLE installments ADD COLUMN $name $declaration")
            }
            ensureColumn("anchor_day", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn("payment_account", "TEXT NOT NULL DEFAULT 'بانک تجارت'")
            ensureColumn("remind_before", "INTEGER NOT NULL DEFAULT 1")
            ensureColumn("remind_due", "INTEGER NOT NULL DEFAULT 1")
            ensureColumn("remind_after", "INTEGER NOT NULL DEFAULT 1")
            // Categories are independent of installments, so empty categories survive.
            d.execSQL("CREATE TABLE IF NOT EXISTS installment_categories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL COLLATE NOCASE UNIQUE, " +
                "created_at INTEGER NOT NULL DEFAULT 0)")
            ensureColumn("category_id", "INTEGER")
            // One-time, lossless migration: preserve existing provider labels as categories.
            if (!migrationApplied("installment_categories_v1", "installment_categories_v1")) {
                d.execSQL(
                    "INSERT OR IGNORE INTO installment_categories(name,created_at) " +
                        "SELECT DISTINCT TRIM(provider),? FROM installments WHERE TRIM(provider)<>''",
                    arrayOf(System.currentTimeMillis())
                )
                val categoryCount = d.rawQuery("SELECT COUNT(*) FROM installment_categories", null).use {
                    if (it.moveToFirst()) it.getInt(0) else 0
                }
                if (categoryCount == 0) {
                    val createdAt = System.currentTimeMillis()
                    listOf("اسنپ‌پی", "دیجی‌پی", "ترب پی", "سایر").forEach { name ->
                        d.execSQL(
                            "INSERT OR IGNORE INTO installment_categories(name,created_at) VALUES(?,?)",
                            arrayOf(name, createdAt)
                        )
                    }
                }
                d.execSQL(
                    "UPDATE installments SET category_id=(SELECT id FROM installment_categories " +
                        "WHERE name=TRIM(installments.provider) COLLATE NOCASE) WHERE category_id IS NULL"
                )
                markMigration("installment_categories_v1")
            }

            if (!migrationApplied("enable_installment_after_reminder_v1", "enable_installment_after_reminder_v1")) {
                d.execSQL("UPDATE installments SET remind_after = 1")
                markMigration("enable_installment_after_reminder_v1")
            }
            if (!migrationApplied("monthly_anchor_day_v1", "monthly_anchor_day_v1")) {
                val anchors = ArrayList<Pair<Long, Int>>()
                d.rawQuery("SELECT id,first_due_ts FROM installments WHERE anchor_day=0", null).use { cur ->
                    while (cur.moveToNext()) {
                        val dueTs = cur.getLong(1)
                        if (dueTs > 0L) {
                            // Legacy databases may contain timestamps outside the
                            // calendar's supported range. Do not let one bad row
                            // abort the entire one-time migration.
                            val date = try {
                                Jalali.fromMillis(dueTs)
                            } catch (_: IllegalArgumentException) {
                                null
                            }
                            if (date != null) {
                                val monthEnd = date.jd == Jalali.daysInMonth(date.jy, date.jm)
                                anchors.add(cur.getLong(0) to if (monthEnd) 32 else date.jd)
                            }
                        }
                    }
                }
                anchors.forEach { (id, anchor) ->
                    d.execSQL("UPDATE installments SET anchor_day=? WHERE id=?", arrayOf(anchor, id))
                }
                markMigration("monthly_anchor_day_v1")
            }
            if (!migrationApplied("all_installments_monthly_v1", "all_installments_monthly_v1")) {
                d.execSQL("UPDATE installments SET interval_days = 30")
                markMigration("all_installments_monthly_v1")
            }

            d.execSQL("CREATE TABLE IF NOT EXISTS budgets (ym INTEGER PRIMARY KEY, amount INTEGER NOT NULL)")
            d.execSQL("CREATE TABLE IF NOT EXISTS people (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount INTEGER NOT NULL)")
            d.execSQL(
                "CREATE TABLE IF NOT EXISTS person_entries (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, person_id INTEGER NOT NULL, direction TEXT NOT NULL CHECK(direction IN ('debt','claim')), " +
                    "original_amount INTEGER NOT NULL CHECK(original_amount>0), remaining_amount INTEGER NOT NULL CHECK(remaining_amount>=0), " +
                    "created_at INTEGER NOT NULL, due_at INTEGER, note TEXT NOT NULL DEFAULT '')"
            )
            d.execSQL("CREATE INDEX IF NOT EXISTS person_entries_person ON person_entries(person_id,created_at,id)")
            d.execSQL("CREATE INDEX IF NOT EXISTS person_entries_due ON person_entries(due_at,remaining_amount)")
            d.execSQL(
                "CREATE TABLE IF NOT EXISTS person_settlements (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, entry_id INTEGER NOT NULL, amount INTEGER NOT NULL CHECK(amount>0), " +
                    "settled_at INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '', " +
                    "person_name TEXT NOT NULL DEFAULT '', direction TEXT NOT NULL DEFAULT '', " +
                    "remaining_after INTEGER NOT NULL DEFAULT -1)"
            )
            fun ensureSettlementColumn(name: String, declaration: String) {
                val exists = d.rawQuery("PRAGMA table_info(person_settlements)", null).use { cur ->
                    var found = false
                    while (cur.moveToNext()) if (cur.getString(1) == name) found = true
                    found
                }
                if (!exists) d.execSQL("ALTER TABLE person_settlements ADD COLUMN $name $declaration")
            }
            ensureSettlementColumn("person_name", "TEXT NOT NULL DEFAULT ''")
            ensureSettlementColumn("direction", "TEXT NOT NULL DEFAULT ''")
            ensureSettlementColumn("remaining_after", "INTEGER NOT NULL DEFAULT -1")
            if (!migrationApplied("person_settlement_snapshots_v1", "person_settlement_snapshots_v1")) {
                d.execSQL(
                    "UPDATE person_settlements SET " +
                        "person_name=COALESCE((SELECT p.name FROM person_entries e JOIN people p ON p.id=e.person_id WHERE e.id=person_settlements.entry_id),''), " +
                        "direction=COALESCE((SELECT e.direction FROM person_entries e WHERE e.id=person_settlements.entry_id),'') " +
                        "WHERE person_name='' OR direction=''"
                )
                markMigration("person_settlement_snapshots_v1")
            }
            d.execSQL("CREATE INDEX IF NOT EXISTS person_settlements_entry ON person_settlements(entry_id,settled_at,id)")
            if (!migrationApplied("person_ledger_v1", "person_ledger_v1")) {
                val legacyRows = ArrayList<Triple<Long, Long, String>>()
                d.rawQuery("SELECT id,amount,name FROM people WHERE amount<>0", null).use { cur ->
                    while (cur.moveToNext()) legacyRows.add(Triple(cur.getLong(0), cur.getLong(1), cur.getString(2)))
                }
                legacyRows.forEach { (personId, signedAmount, _) ->
                    val magnitude = if (signedAmount == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(signedAmount)
                    if (magnitude > 0L) {
                        d.execSQL(
                            "INSERT INTO person_entries(person_id,direction,original_amount,remaining_amount,created_at,note) VALUES(?,?,?,?,?,?)",
                            arrayOf(personId, if (signedAmount > 0L) "claim" else "debt", magnitude, magnitude, System.currentTimeMillis(), "انتقال از نسخهٔ قبلی")
                        )
                        d.execSQL("UPDATE people SET amount=0 WHERE id=?", arrayOf(personId))
                    }
                }
                markMigration("person_ledger_v1")
            }
            d.execSQL("CREATE TABLE IF NOT EXISTS assets (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, amount INTEGER NOT NULL)")
            d.execSQL("CREATE TABLE IF NOT EXISTS tx_meta (tx_id INTEGER PRIMARY KEY, category TEXT NOT NULL DEFAULT '', title TEXT NOT NULL DEFAULT '', memo TEXT NOT NULL DEFAULT '')")
            d.execSQL("CREATE TABLE IF NOT EXISTS tx_title_rules (account_id INTEGER NOT NULL, type TEXT NOT NULL, raw_signature TEXT NOT NULL, title TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(account_id,type,raw_signature))")
            val txMetaColumns = HashSet<String>()
            d.rawQuery("PRAGMA table_info(tx_meta)", null).use { cur ->
                while (cur.moveToNext()) txMetaColumns.add(cur.getString(1))
            }
            txMetaTitleMigrationSql(txMetaColumns)?.let(d::execSQL)
            if ("title" !in txMetaColumns) txMetaColumns.add("title")
            txMetaMemoMigrationSql(txMetaColumns)?.let(d::execSQL)
            // Older versions deleted transactions without always clearing their
            // metadata. Remove only rows that no longer have a parent transaction.
            d.execSQL("DELETE FROM tx_meta WHERE tx_id NOT IN (SELECT id FROM tx)")
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }

        // Migration records now commit atomically with their database changes.
    }

    fun installmentCategories(c: Context): List<InstallmentCategory> {
        ensure(c)
        val out = ArrayList<InstallmentCategory>()
        db(c).rawQuery("SELECT id,name FROM installment_categories ORDER BY name COLLATE NOCASE", null).use { cur ->
            while (cur.moveToNext()) out.add(InstallmentCategory(cur.getLong(0), cur.getString(1)))
        }
        return out
    }

    fun addInstallmentCategory(c: Context, name: String): Long {
        val clean = name.trim()
        if (clean.isBlank() || clean.length > 40) return -1L
        ensure(c)
        val values = ContentValues().apply {
            put("name", clean)
            put("created_at", System.currentTimeMillis())
        }
        return db(c).insertWithOnConflict("installment_categories", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
            .takeIf { it > 0L }
            ?: db(c).rawQuery("SELECT id FROM installment_categories WHERE name=? COLLATE NOCASE", arrayOf(clean)).use {
                if (it.moveToFirst()) it.getLong(0) else -1L
            }
    }

    fun renameInstallmentCategory(c: Context, id: Long, name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank() || clean.length > 40) return false
        ensure(c)
        val d = db(c)
        d.beginTransaction()
        return try {
            val changed = d.update("installment_categories", ContentValues().apply { put("name", clean) },
                "id=?", arrayOf(id.toString())) == 1
            if (changed) {
                d.update("installments", ContentValues().apply { put("provider", clean) },
                    "category_id=?", arrayOf(id.toString()))
                d.setTransactionSuccessful()
            }
            changed
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            false
        } finally {
            d.endTransaction()
        }
    }

    fun deleteInstallmentCategory(c: Context, id: Long): Boolean {
        ensure(c)
        val d = db(c)
        d.beginTransaction()
        return try {
            d.execSQL("UPDATE installments SET category_id=NULL WHERE category_id=?", arrayOf(id))
            val deleted = d.delete("installment_categories", "id=?", arrayOf(id.toString())) == 1
            d.setTransactionSuccessful()
            deleted
        } finally { d.endTransaction() }
    }

    fun setInstallmentCategory(c: Context, installmentId: Long, categoryId: Long?): Boolean {
        ensure(c)
        if (categoryId != null) {
            val exists = db(c).rawQuery("SELECT 1 FROM installment_categories WHERE id=?", arrayOf(categoryId.toString())).use { it.moveToFirst() }
            if (!exists) return false
        }
        return db(c).update("installments", ContentValues().apply {
            if (categoryId == null) putNull("category_id") else put("category_id", categoryId)
        }, "id=?", arrayOf(installmentId.toString())) == 1
    }

    fun insts(c: Context, includeCompleted: Boolean = false): List<Inst> {
        ensure(c)
        val out = ArrayList<Inst>()
        val visibility = if (includeCompleted) "" else " WHERE active = 1 AND paid_count < total_count"
        db(c).rawQuery(
            "SELECT id,provider,title,total_amount,paid_count,total_count,installment_amount,first_due_ts,interval_days,active,payment_account,remind_before,remind_due,remind_after,anchor_day,category_id " +
                "FROM installments" + visibility + " ORDER BY id ASC", null
        ).use {
            while (it.moveToNext()) {
                out.add(
                    Inst(
                        it.getLong(0), it.getString(1), it.getString(2), it.getLong(3),
                        it.getInt(4), it.getInt(5), it.getLong(6), it.getLong(7), it.getInt(8), it.getInt(9) == 1,
                        it.getString(10) ?: "بانک تجارت", it.getInt(11) == 1, it.getInt(12) == 1,
                        it.getInt(13) == 1, it.getInt(14), if (it.isNull(15)) null else it.getLong(15)
                    )
                )
            }
        }
        return out
    }

    fun addInst(
        c: Context, provider: String, title: String, instAmount: Long,
        totalCount: Int, firstDueTs: Long, intervalDays: Int = 30,
        categoryId: Long? = null,
        remindBefore: Boolean = true, remindDue: Boolean = true, remindAfter: Boolean = true,
        paidCount: Int = 0
    ): Long {
        require(provider.isNotBlank() && title.isNotBlank())
        require(instAmount > 0L && totalCount in 1..36 && paidCount in 0..totalCount)
        require(firstDueTs > 0L && intervalDays > 0)
        require(instAmount <= Long.MAX_VALUE / totalCount.toLong())
        ensure(c)
        val cv = ContentValues().apply {
            put("provider", provider.trim())
            put("title", title.trim())
            put("total_amount", instAmount * totalCount)
            put("paid_count", paidCount)
            put("total_count", totalCount)
            put("installment_amount", instAmount)
            put("first_due_ts", firstDueTs)
            put("interval_days", intervalDays)
            val dueDate = Jalali.fromMillis(firstDueTs)
            put("anchor_day", if (dueDate.jd == Jalali.daysInMonth(dueDate.jy, dueDate.jm)) 32 else dueDate.jd)
            val resolvedCategoryId = categoryId?.takeIf { id ->
                db(c).rawQuery("SELECT 1 FROM installment_categories WHERE id=?", arrayOf(id.toString())).use { it.moveToFirst() }
            } ?: db(c).rawQuery(
                "SELECT id FROM installment_categories WHERE name=? COLLATE NOCASE",
                arrayOf(provider.trim())
            ).use { cur -> if (cur.moveToFirst()) cur.getLong(0) else null }
            if (resolvedCategoryId != null) put("category_id", resolvedCategoryId)
            put("active", 1)
            // Explicit values also cover databases whose original column default was 0.
            put("remind_before", if (remindBefore) 1 else 0)
            put("remind_due", if (remindDue) 1 else 0)
            put("remind_after", if (remindAfter) 1 else 0)
        }
        val id = db(c).insert("installments", null, cv)
        if (id > 0L) InstallmentReminderScheduler.scheduleFor(c, id)
        return id
    }

    fun updateInst(
        c: Context,
        id: Long,
        provider: String,
        title: String,
        instAmount: Long,
        totalCount: Int,
        paidCount: Int,
        firstDueTs: Long,
        intervalDays: Int,
        paymentAccount: String = "بانک تجارت", remindBefore: Boolean = true,
        remindDue: Boolean = true, remindAfter: Boolean = true,
        categoryId: Long? = null
    ): Boolean {
        require(provider.isNotBlank() && title.isNotBlank())
        require(instAmount > 0L && totalCount in 1..36 && paidCount in 0..totalCount)
        require(instAmount <= Long.MAX_VALUE / totalCount.toLong())
        require(firstDueTs > 0L && intervalDays > 0)
        ensure(c)
        val database = db(c)
        val previousAnchor = database.rawQuery(
            "SELECT first_due_ts,anchor_day FROM installments WHERE id=?",
            arrayOf(id.toString())
        ).use { cur ->
            if (cur.moveToFirst() && cur.getLong(0) == firstDueTs && cur.getInt(1) in 1..32) {
                cur.getInt(1)
            } else null
        }
        val dueDate = Jalali.fromMillis(firstDueTs)
        val nextAnchor = previousAnchor
            ?: if (dueDate.jd == Jalali.daysInMonth(dueDate.jy, dueDate.jm)) 32 else dueDate.jd
        val selectedCategoryName = categoryId?.let { category ->
            database.rawQuery("SELECT name FROM installment_categories WHERE id=?", arrayOf(category.toString())).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }
        val values = ContentValues().apply {
            put("provider", selectedCategoryName ?: provider.trim())
            put("title", title.trim())
            put("total_amount", instAmount * totalCount)
            put("installment_amount", instAmount)
            put("total_count", totalCount)
            put("paid_count", paidCount)
            put("first_due_ts", firstDueTs)
            put("interval_days", intervalDays)
            put("anchor_day", nextAnchor)
            put("active", if (paidCount < totalCount) 1 else 0)
            put("payment_account", paymentAccount.trim())
            put("remind_before", if (remindBefore) 1 else 0)
            put("remind_due", if (remindDue) 1 else 0)
            put("remind_after", if (remindAfter) 1 else 0)
            // A caller that does not know about categories must not erase the existing assignment.
            if (categoryId != null) {
                if (selectedCategoryName != null) put("category_id", categoryId)
                else putNull("category_id")
            }
        }
        val changed = database.update("installments", values, "id = ?", arrayOf(id.toString())) == 1
        if (changed) InstallmentReminderScheduler.scheduleFor(c, id)
        return changed
    }

    fun deleteInst(c: Context, id: Long): Boolean {
        ensure(c)
        val deleted = db(c).delete("installments", "id = ?", arrayOf(id.toString())) == 1
        if (deleted) InstallmentReminderScheduler.cancelFor(c, id)
        return deleted
    }

    fun payInst(c: Context, id: Long): Boolean {
        ensure(c)
        val d = db(c)
        d.beginTransaction()
        val changed = try {
            data class DueInfo(
                val due: Long, val interval: Int, val anchor: Int,
                val provider: String, val title: String, val amount: Long,
                val totalCount: Int, val paidCount: Int
            )
            val current = d.rawQuery(
                "SELECT first_due_ts,interval_days,anchor_day,provider,title,installment_amount,total_count,paid_count " +
                    "FROM installments WHERE id=? AND $INSTALLMENT_PAYMENT_ELIGIBILITY",
                arrayOf(id.toString())
            ).use { cur ->
                if (cur.moveToFirst()) DueInfo(
                    cur.getLong(0),cur.getInt(1),cur.getInt(2),cur.getString(3),cur.getString(4),
                    cur.getLong(5),cur.getInt(6),cur.getInt(7)
                ) else null
            }
            if (current == null) {
                d.setTransactionSuccessful()
                false
            } else {
                // Reject legacy dates outside the supported Jalali range instead of crashing payment.
                // The next due date must also remain representable by the app's calendar.
                val nextDue = try {
                    advanceInstallmentDue(current.due, current.interval, current.anchor)
                        .also { Jalali.fromMillis(it) }
                } catch (_: IllegalArgumentException) {
                    null
                }
                if (nextDue == null) {
                    d.setTransactionSuccessful()
                    false
                } else {
                    val stmt = d.compileStatement(
                        "UPDATE installments SET " +
                            "paid_count = paid_count + 1, " +
                            "first_due_ts = ?, " +
                            "active = CASE WHEN paid_count + 1 >= total_count THEN 0 ELSE 1 END " +
                            "WHERE id = ? AND $INSTALLMENT_PAYMENT_ELIGIBILITY"
                    )
                    stmt.bindLong(1, nextDue)
                    stmt.bindLong(2, id)
                    val updated = stmt.executeUpdateDelete() == 1
                    if (!updated) {
                        d.setTransactionSuccessful()
                        false
                    } else {
                        val eventId = d.insert("installment_payments", null, ContentValues().apply {
                            put("installment_id", id)
                            put("provider", current.provider)
                            put("title", current.title)
                            put("installment_number", current.paidCount + 1)
                            put("total_count", current.totalCount)
                            put("amount", current.amount)
                            put("paid_at", System.currentTimeMillis())
                            put("is_legacy", 0)
                        })
                        if (eventId > 0L) {
                            d.setTransactionSuccessful()
                            true
                        } else {
                            false
                        }
                    }
                }
            }
        } finally {
            d.endTransaction()
        }
        if (changed) InstallmentReminderScheduler.scheduleFor(c, id)
        return changed
    }

    fun installmentPayments(c: Context): List<InstallmentPayment> {
        ensure(c)
        val out = ArrayList<InstallmentPayment>()
        db(c).rawQuery(
            "SELECT id,installment_id,provider,title,installment_number,total_count,amount,paid_at,is_legacy " +
                "FROM installment_payments ORDER BY CASE WHEN paid_at IS NULL THEN 1 ELSE 0 END,paid_at DESC,id DESC",
            null
        ).use { cur ->
            while (cur.moveToNext()) out.add(InstallmentPayment(
                cur.getLong(0),cur.getLong(1),cur.getString(2),cur.getString(3),
                cur.getInt(4),cur.getInt(5),cur.getLong(6),
                if(cur.isNull(7)) null else cur.getLong(7),cur.getInt(8)==1
            ))
        }
        return out
    }
    fun markPaid(c: Context, id: Long): Boolean = payInst(c, id)

    /**
     * مبلغ مثبت یعنی طلب و مبلغ منفی یعنی بدهی.
     * تسویه جزئی فقط قدرمطلق مانده را کم می‌کند و علامت را حفظ می‌کند.
     */
    fun settlePerson(c: Context, id: Long, payment: Long): Long? {
        require(payment > 0L) { "مبلغ تسویه باید بیشتر از صفر باشد" }
        ensure(c)
        val d = db(c)
        var remaining: Long? = null
        d.beginTransaction()
        try {
            val current = d.rawQuery("SELECT amount FROM people WHERE id = ?", arrayOf(id.toString())).use {
                if (it.moveToFirst()) it.getLong(0) else null
            }
            if (current == null) {
                d.setTransactionSuccessful()
            } else {
                val next = settledPersonAmount(current, payment)
                val values = ContentValues().apply { put("amount", next) }
                if (d.update("people", values, "id = ?", arrayOf(id.toString())) == 1) {
                    remaining = next
                    d.setTransactionSuccessful()
                }
                // If the row disappeared or was not updated, leave the transaction
                // unsuccessful so callers never observe a settlement that did not persist.
            }
        } finally {
            d.endTransaction()
        }
        return remaining
    }

    fun budget(c: Context, ym: Int): Long {
        ensure(c)
        db(c).rawQuery("SELECT amount FROM budgets WHERE ym=$ym", null).use {
            if (it.moveToFirst()) return it.getLong(0)
        }
        return 4_250_000L
    }

    fun setBudget(c: Context, ym: Int, amount: Long): Boolean {
        require(ym > 0 && amount > 0L)
        ensure(c)
        val cv = ContentValues().apply {
            put("ym", ym)
            put("amount", amount)
        }
        return db(c).insertWithOnConflict(
            "budgets", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        ) > 0L
    }

    fun people(c: Context): List<Person> {
        ensure(c)
        val out = ArrayList<Person>()
        db(c).rawQuery(
            "SELECT p.id,p.name,COALESCE(SUM(CASE WHEN e.direction='claim' THEN e.remaining_amount ELSE -e.remaining_amount END),p.amount) " +
                "FROM people p LEFT JOIN person_entries e ON e.person_id=p.id GROUP BY p.id,p.name,p.amount ORDER BY p.id",
            null
        ).use {
            while (it.moveToNext()) out.add(Person(it.getLong(0), it.getString(1), it.getLong(2)))
        }
        return out
    }

    fun personEntries(c: Context, personId: Long? = null): List<PersonEntry> {
        ensure(c)
        val out = ArrayList<PersonEntry>()
        val sql = "SELECT e.id,e.person_id,p.name,e.direction,e.original_amount,e.remaining_amount,e.created_at,e.due_at,e.note " +
            "FROM person_entries e JOIN people p ON p.id=e.person_id " +
            (if (personId == null) "" else "WHERE e.person_id=? ") +
            "ORDER BY CASE WHEN e.remaining_amount>0 AND e.due_at IS NOT NULL THEN 0 ELSE 1 END,e.due_at,e.created_at DESC,e.id DESC"
        db(c).rawQuery(sql, if (personId == null) null else arrayOf(personId.toString())).use { cur ->
            while (cur.moveToNext()) out.add(
                PersonEntry(cur.getLong(0),cur.getLong(1),cur.getString(2),cur.getString(3),
                    cur.getLong(4),cur.getLong(5),cur.getLong(6),
                    if (cur.isNull(7)) null else cur.getLong(7),cur.getString(8) ?: "")
            )
        }
        return out
    }

    fun addPersonEntry(
        c: Context, personId: Long?, personName: String, direction: String,
        amount: Long, dueAt: Long? = null, note: String = ""
    ): Long {
        require(direction == "debt" || direction == "claim")
        val cleanName = personName.trim()
        require(cleanName.isNotBlank() && amount > 0L)
        ensure(c)
        val d = db(c)
        var entryId = -1L
        d.beginTransaction()
        try {
            val resolvedPersonId = if (personId != null) {
                d.rawQuery("SELECT id FROM people WHERE id=?", arrayOf(personId.toString())).use {
                    if (it.moveToFirst()) personId else null
                }
            } else null
            val id = resolvedPersonId ?: d.rawQuery(
                "SELECT id FROM people WHERE name=? COLLATE NOCASE ORDER BY id LIMIT 1",
                arrayOf(cleanName)
            ).use { if (it.moveToFirst()) it.getLong(0) else -1L }.let { found ->
                if (found > 0L) found else d.insert("people", null, ContentValues().apply {
                    put("name", cleanName)
                    put("amount", 0L)
                })
            }
            if (id > 0L) {
                val values = ContentValues().apply {
                    put("person_id", id)
                    put("direction", direction)
                    put("original_amount", amount)
                    put("remaining_amount", amount)
                    put("created_at", System.currentTimeMillis())
                    if (dueAt == null) putNull("due_at") else put("due_at", dueAt)
                    put("note", note.trim())
                }
                entryId = d.insert("person_entries", null, values)
                if (entryId > 0L) d.setTransactionSuccessful()
            }
        } finally {
            d.endTransaction()
        }
        return entryId
    }

    fun settlePersonEntry(c: Context, entryId: Long, payment: Long, note: String = ""): Long? {
        require(payment > 0L)
        ensure(c)
        val d = db(c)
        var remaining: Long? = null
        d.beginTransaction()
        try {
            data class EntrySnapshot(val remaining: Long, val personName: String, val direction: String)
            val current = d.rawQuery(
                "SELECT e.remaining_amount,p.name,e.direction FROM person_entries e " +
                    "JOIN people p ON p.id=e.person_id WHERE e.id=?",
                arrayOf(entryId.toString())
            ).use { cur ->
                if (cur.moveToFirst()) EntrySnapshot(cur.getLong(0),cur.getString(1),cur.getString(2)) else null
            }
            if (current != null && current.remaining > 0L) {
                val applied = minOf(payment, current.remaining)
                val next = current.remaining - applied
                val changed = d.update("person_entries", ContentValues().apply {
                    put("remaining_amount", next)
                }, "id=? AND remaining_amount=?", arrayOf(entryId.toString(), current.remaining.toString())) == 1
                if (changed) {
                    val settlementId = d.insert("person_settlements", null, ContentValues().apply {
                        put("entry_id", entryId)
                        put("amount", applied)
                        put("settled_at", System.currentTimeMillis())
                        put("note", note.trim())
                        put("person_name", current.personName)
                        put("direction", current.direction)
                        put("remaining_after", next)
                    })
                    if (settlementId > 0L) {
                        remaining = next
                        d.setTransactionSuccessful()
                    }
                }
            }
        } finally {
            d.endTransaction()
        }
        return remaining
    }

    fun personSettlements(c: Context, entryId: Long): List<PersonSettlement> {
        ensure(c)
        val out = ArrayList<PersonSettlement>()
        db(c).rawQuery(
            "SELECT id,entry_id,amount,settled_at,note,person_name,direction,remaining_after FROM person_settlements WHERE entry_id=? ORDER BY settled_at DESC,id DESC",
            arrayOf(entryId.toString())
        ).use { cur ->
            while (cur.moveToNext()) out.add(PersonSettlement(
                cur.getLong(0),cur.getLong(1),cur.getLong(2),cur.getLong(3),cur.getString(4) ?: "",
                cur.getString(5) ?: "",cur.getString(6) ?: "",cur.getLong(7)
            ))
        }
        return out
    }

    /** Update a ledger item while keeping already-recorded settlement history intact. */
    fun updatePersonEntry(
        c: Context, entryId: Long, personId: Long?, personName: String,
        amount: Long, dueAt: Long?, note: String, direction: String = ""
    ): Boolean {
        if (direction.isNotBlank() && direction != "debt" && direction != "claim") return false
        val cleanName = personName.trim()
        if (cleanName.isBlank() || amount <= 0L) return false
        ensure(c)
        val d = db(c)
        var success = false
        d.beginTransaction()
        try {
            val current = d.rawQuery(
                "SELECT person_id FROM person_entries WHERE id=?",
                arrayOf(entryId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
            val settled = d.rawQuery(
                "SELECT COALESCE(SUM(amount),0) FROM person_settlements WHERE entry_id=?",
                arrayOf(entryId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
            if (settled > amount) return false
            val resolved = if (personId != null) {
                d.rawQuery("SELECT id FROM people WHERE id=?", arrayOf(personId.toString())).use {
                    if (it.moveToFirst()) personId else null
                }
            } else null
            val targetId = resolved ?: d.rawQuery(
                "SELECT id FROM people WHERE name=? COLLATE NOCASE ORDER BY id LIMIT 1",
                arrayOf(cleanName)
            ).use { if (it.moveToFirst()) it.getLong(0) else -1L }.let { found ->
                if (found > 0L) found else d.insert("people", null, ContentValues().apply {
                    put("name", cleanName); put("amount", 0L)
                })
            }
            if (targetId > 0L) {
                val values = ContentValues().apply {
                    put("person_id", targetId)
                    put("original_amount", amount)
                    put("remaining_amount", amount - settled)
                    if (direction.isNotBlank()) put("direction", direction)
                    if (dueAt == null) putNull("due_at") else put("due_at", dueAt)
                    put("note", note.trim())
                }
                success = d.update("person_entries", values, "id=?", arrayOf(entryId.toString())) == 1
                if (success) d.setTransactionSuccessful()
            }
        } finally {
            d.endTransaction()
        }
        return success
    }

    /** Explicitly delete an item and its settlement history in one transaction. */
    fun deletePersonEntry(c: Context, entryId: Long): Boolean {
        ensure(c)
        val d = db(c)
        var deleted = false
        d.beginTransaction()
        try {
            val exists = d.rawQuery(
                "SELECT id FROM person_entries WHERE id=?",
                arrayOf(entryId.toString())
            ).use { it.moveToFirst() }
            if (exists) {
                d.delete("person_settlements", "entry_id=?", arrayOf(entryId.toString()))
                deleted = d.delete("person_entries", "id=?", arrayOf(entryId.toString())) == 1
                if (deleted) d.setTransactionSuccessful()
            }
        } finally {
            d.endTransaction()
        }
        return deleted
    }

    fun addPerson(c: Context, name: String, amount: Long): Long {
        require(name.isNotBlank() && amount != 0L)
        ensure(c)
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("amount", amount)
        }
        return db(c).insert("people", null, cv)
    }

    fun assets(c: Context): List<Asset> {
        ensure(c)
        val out = ArrayList<Asset>()
        db(c).rawQuery("SELECT id,kind,amount FROM assets ORDER BY id", null).use {
            while (it.moveToNext()) out.add(Asset(it.getLong(0), it.getString(1), it.getLong(2)))
        }
        return out
    }

    fun addAsset(c: Context, kind: String, amount: Long): Long {
        require(kind.isNotBlank() && amount > 0L)
        ensure(c)
        val cv = ContentValues().apply {
            put("kind", kind.trim())
            put("amount", amount)
        }
        return db(c).insert("assets", null, cv)
    }

    fun ensureTwoAccounts(c: Context): Pair<Account, Account> {
        val accounts = Repo.accounts(c).filterNot {
            it.name.startsWith("تست A") || it.name.startsWith("تست B")
        }
        val first = accounts.getOrNull(0) ?: Repo.accounts(c).firstOrNull()
            ?: run {
                val id = Repo.addAccount(c, "بانک تجارت", "demo-bank1", "6037")
                Account(id, "بانک تجارت", "demo-bank1", "6037")
            }
        val second = accounts.getOrNull(1)
            ?: run {
                val id = Repo.addAccount(c, "بانک پاسارگاد", "demo-bank2", "4417")
                Account(id, "بانک پاسارگاد", "demo-bank2", "4417")
            }
        return Pair(first, second)
    }

    fun addDemoTransfer(c: Context, ts: Long = System.currentTimeMillis()): Long {
        ensure(c)
        val (a1, a2) = ensureTwoAccounts(c)
        val d = db(c)
        d.beginTransaction()
        try {
            val fee = 2_000L
            val inAmt = 2_000_000L
            val outAmt = inAmt + fee
            val outgoingId = Repo.insertTx(
                c,
                Tx(
                    id = 0L,
                    accountId = a1.id,
                    ts = ts,
                    type = "out",
                    amount = outAmt,
                    balance = null,
                    fee = 0L,
                    groupId = null,
                    status = "pending",
                    raw = "انتقال بین حساب‌ها",
                    note = ""
                )
            )
            if (outgoingId <= 0L) return -1L

            val incomingId = Repo.insertTx(
                c,
                Tx(
                    id = 0L,
                    accountId = a2.id,
                    ts = ts + 20_000L,
                    type = "in",
                    amount = inAmt,
                    balance = null,
                    fee = 0L,
                    groupId = null,
                    status = "pending",
                    raw = "انتقال بین حساب‌ها",
                    note = ""
                )
            )
            if (incomingId <= 0L) return -1L

            val outgoing = Tx(
                outgoingId, a1.id, ts, "out", outAmt, null, 0L, null,
                "pending", "انتقال بین حساب‌ها", ""
            )
            val incoming = Tx(
                incomingId, a2.id, ts + 20_000L, "in", inAmt, null, 0L, null,
                "pending", "انتقال بین حساب‌ها", ""
            )
            if (!Repo.link(c, outgoing, incoming)) return -1L

            d.setTransactionSuccessful()
            return outgoingId
        } finally {
            d.endTransaction()
        }
    }

    fun seedDemo(c: Context) {
        ensure(c)
        val base = Jalali.todayStart()

        val (acc1, _) = ensureTwoAccounts(c)

        if (Repo.txs(c, 1).isEmpty()) {
            val samples = listOf(
                Triple(-340_000L, "out", "سوپرمارکت · خوراکی · پنیر و نان"),
                Triple(6_000_000L, "in", "واریز حقوق"),
                Triple(-95_000L, "out", "اسنپ · حمل‌ونقل"),
                Triple(-180_000L, "out", "کافه و خوراکی"),
                Triple(-65_000L, "out", "نانوایی"),
                Triple(-420_000L, "out", "خرید هفتگی سوپرمارکت"),
                Triple(-250_000L, "out", "قبض و شارژ"),
                Triple(1_500_000L, "in", "واریز متفرقه"),
                Triple(-1_200_000L, "out", "خرید ماه قبل"),
                Triple(5_000_000L, "in", "حقوق ماه قبل"),
                Triple(-800_000L, "out", "هزینه دو ماه قبل"),
                Triple(-950_000L, "out", "هزینه چهار ماه قبل"),
                Triple(4_500_000L, "in", "حقوق چهار ماه قبل")
            )
            val offsets = listOf(0, 0, 0, 1, 2, 4, 6, 10, 18, 35, 48, 85, 140)
            for ((idx, item) in samples.withIndex()) {
                val ts = advanceInstallmentDue(base, -offsets[idx]) + (8 + (idx % 10)) * 3600000L + (idx * 7 % 60) * 60000L
                Repo.insertTx(
                    c,
                    Tx(
                        id = 0L,
                        accountId = acc1.id,
                        ts = ts,
                        type = item.second,
                        amount = Math.abs(item.first),
                        balance = null,
                        fee = 0L,
                        groupId = null,
                        status = "saved",
                        raw = item.third,
                        note = item.third
                    )
                )
            }
            addDemoTransfer(c, advanceInstallmentDue(base, -1) + 11 * 3600000L)
        }

        if (insts(c).isEmpty()) {
            addInst(c, "اسنپ پی", "لپ‌تاپ", 1_200_000, 6, advanceInstallmentDue(base, 3))
            addInst(c, "دیجی‌پی", "هدفون", 650_000, 6, advanceInstallmentDue(base, 6))
            addInst(c, "ترب پی", "لباس", 400_000, 4, advanceInstallmentDue(base, 11))
        }
        if (people(c).isEmpty()) {
            addPerson(c, "علی", 500_000)
            addPerson(c, "مریم", -200_000)
        }

        // Seed a varied people-ledger preview only once, without creating
        // income/expense transactions or duplicating user-entered ledger data.
        if (personEntries(c).isEmpty()) {
            val sampleEntries = listOf(
                Triple("علی", "debt", 4_800_000L) to
                    (advanceInstallmentDue(base, -4) to "سهم خرید لوازم خانه"),
                Triple("سارا", "debt", 2_400_000L) to
                    (advanceInstallmentDue(base, 3) to "سهم هزینه سفر"),
                Triple("رضا", "debt", 1_150_000L) to
                    (null to "قرض کوتاه‌مدت"),
                Triple("مریم", "claim", 3_600_000L) to
                    (advanceInstallmentDue(base, 7) to "سهم اجاره و شارژ"),
                Triple("نیما", "claim", 850_000L) to
                    (advanceInstallmentDue(base, 19) to "فروش وسیله"),
                Triple("پریسا", "claim", 1_250_000L) to
                    (advanceInstallmentDue(base, -12) to "تسویه خرید گروهی"),
                Triple("امیر", "debt", 720_000L) to
                    (base to "هزینه مشترک امروز")
            )
            val ids = sampleEntries.mapNotNull { (entry, details) ->
                val (name, direction, amount) = entry
                val (dueAt, note) = details
                addPersonEntry(c, null, name, direction, amount, dueAt, note)
                    .takeIf { it > 0L }
            }
            // Leave two realistic partial settlements and one fully settled
            // record so the detail history and collapsed archive can be previewed.
            val allEntries = personEntries(c)
            allEntries.firstOrNull { it.personName == "سارا" && it.note == "سهم هزینه سفر" }?.let {
                settlePersonEntry(c, it.id, 600_000L, "بخشی از مبلغ پرداخت شد")
            }
            allEntries.firstOrNull { it.personName == "مریم" && it.note == "سهم اجاره و شارژ" }?.let {
                settlePersonEntry(c, it.id, 900_000L, "بخشی از مبلغ دریافت شد")
            }
            allEntries.firstOrNull { it.personName == "پریسا" && it.note == "تسویه خرید گروهی" }?.let {
                settlePersonEntry(c, it.id, it.remainingAmount, "تسویه کامل")
            }
        }
        if (assets(c).isEmpty()) {
            addAsset(c, "طلا", 12_000_000)
            addAsset(c, "دلار", 8_500_000)
        }
    }
}
