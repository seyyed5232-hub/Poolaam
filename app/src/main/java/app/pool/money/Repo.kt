package app.pool.money

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar

data class Account(val id: Long, val name: String, val sender: String, val hint: String, val openingBalance: Long? = null, val openingBalanceTs: Long? = null)

internal const val ACCOUNT_ORDER_PREFS = "poolaam_me_tab"
internal const val ACCOUNT_ORDER_KEY = "account_order"

/** Apply the user-defined account order while keeping newly added accounts at the end. */
internal fun sortAccountsBySavedOrder(accounts: List<Account>, storedOrder: List<Long>): List<Account> =
    accounts.sortedBy { account ->
        val index = storedOrder.indexOf(account.id)
        if (index < 0) Int.MAX_VALUE else index
    }

data class Tx(
    val id: Long,
    val accountId: Long,
    val ts: Long,
    val type: String,
    val amount: Long,
    val balance: Long?,
    val fee: Long,
    val groupId: Long?,
    val status: String,
    val raw: String,
    val note: String,
    val smsKey: String? = null
)

internal fun matchAccountForSms(accounts: List<Account>, sender: String, hint: String?): Account? {
    val matches = accounts.filter { it.sender == sender }
    if (matches.isEmpty()) return null
    if (!hint.isNullOrBlank()) {
        val hinted = matches.filter { it.hint.isNotEmpty() && hint.endsWith(it.hint) }
        if (hinted.size == 1) return hinted.first()
        if (hinted.size > 1) return null
        if (matches.size > 1 || matches.singleOrNull()?.hint?.isNotEmpty() == true) return null
    }
    return matches.singleOrNull()
}

internal fun smsKeyMigrationStatements(oldVersion: Int, hasSmsKey: Boolean): List<String> {
    if (oldVersion >= 2) return emptyList()
    val statements = ArrayList<String>()
    if (!hasSmsKey) statements.add("ALTER TABLE tx ADD COLUMN sms_key TEXT")
    statements.add(
        "UPDATE tx SET sms_key=NULL WHERE sms_key IS NOT NULL " +
            "AND id NOT IN (SELECT MIN(id) FROM tx WHERE sms_key IS NOT NULL GROUP BY sms_key)"
    )
    statements.add("CREATE UNIQUE INDEX IF NOT EXISTS tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL")
    return statements
}

internal fun accountOpeningBalanceMigrationStatements(oldVersion: Int, columns: Set<String>): List<String> {
    if (oldVersion >= 5) return emptyList()
    val statements = ArrayList<String>()
    if ("opening_balance" !in columns) statements.add("ALTER TABLE accounts ADD COLUMN opening_balance INTEGER")
    if ("opening_balance_ts" !in columns) statements.add("ALTER TABLE accounts ADD COLUMN opening_balance_ts INTEGER")
    return statements
}

internal fun transferGroupIndexSql(): String = "CREATE INDEX IF NOT EXISTS tx_group_id ON tx(group_id)"

internal fun transferGroupIndexMigrationSql(oldVersion: Int): String? =
    if (oldVersion < 4) transferGroupIndexSql() else null

class Db private constructor(c: Context) : SQLiteOpenHelper(c.applicationContext, "pool.db", null, 5) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL(
            "CREATE TABLE accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                "sender TEXT NOT NULL, hint TEXT NOT NULL DEFAULT '', opening_balance INTEGER, opening_balance_ts INTEGER)"
        )
        d.execSQL(
            "CREATE TABLE tx (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, type TEXT NOT NULL, amount INTEGER NOT NULL, balance INTEGER, " +
                "fee INTEGER NOT NULL DEFAULT 0, group_id INTEGER, status TEXT NOT NULL, " +
                "raw TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', sms_key TEXT)"
        )
        d.execSQL("CREATE INDEX tx_ts ON tx(ts)")
        d.execSQL("CREATE INDEX tx_account_ts ON tx(account_id,ts,id)")
        d.execSQL(transferGroupIndexSql())
        d.execSQL("CREATE UNIQUE INDEX tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL")
    }

    override fun onUpgrade(d: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        val hasSmsKey = d.rawQuery("PRAGMA table_info(tx)", null).use { cur ->
            var found = false
            while (cur.moveToNext()) if (cur.getString(1) == "sms_key") found = true
            found
        }
        // Keep the migration SQL in one testable source of truth. Duplicate
        // deliveries retain their transactions; only duplicate keys are cleared.
        smsKeyMigrationStatements(oldVersion, hasSmsKey).forEach(d::execSQL)
        if (oldVersion < 3) {
            d.execSQL("CREATE INDEX IF NOT EXISTS tx_account_ts ON tx(account_id,ts,id)")
        }
        transferGroupIndexMigrationSql(oldVersion)?.let(d::execSQL)
        val accountColumns = d.rawQuery("PRAGMA table_info(accounts)", null).use { cur ->
            HashSet<String>().apply { while (cur.moveToNext()) add(cur.getString(1)) }
        }
        accountOpeningBalanceMigrationStatements(oldVersion, accountColumns).forEach(d::execSQL)
    }

    companion object {
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            if (inst == null) DatabaseBackup.applyPendingRestore(c.applicationContext)
            inst ?: Db(c).also { inst = it }
        }
    }
}

internal fun isTransferPair(a: Tx, b: Tx): Boolean {
    if (a.status !in listOf("pending", "saved") || b.status !in listOf("pending", "saved")) return false
    if (a.status == "saved" && b.status == "saved") return false
    // Existing fees belong to the original transactions; never overwrite them when linking.
    if (a.fee != 0L || b.fee != 0L) return false
    if (a.groupId != null || b.groupId != null || a.accountId == b.accountId) return false
    if (a.ts <= 0L || b.ts <= 0L || a.amount <= 0L || b.amount <= 0L) return false
    if (!((a.type == "out" && b.type == "in") || (a.type == "in" && b.type == "out"))) return false

    // Both timestamps are positive, so subtracting the smaller from the larger is safe.
    val timeDifference = if (a.ts >= b.ts) a.ts - b.ts else b.ts - a.ts
    if (timeDifference > 5 * 60 * 1000L) return false

    val outgoing = if (a.type == "out") a else b
    val incoming = if (a.type == "in") a else b
    // Compare before subtracting so malformed/extreme values cannot wrap around.
    return outgoing.amount >= incoming.amount &&
        outgoing.amount - incoming.amount <= 3000L
}

internal fun saturatingAdd(a: Long, b: Long): Long = when {
    b > 0L && a > Long.MAX_VALUE - b -> Long.MAX_VALUE
    b < 0L && a < Long.MIN_VALUE - b -> Long.MIN_VALUE
    else -> a + b
}

internal fun saturatingSubtract(a: Long, b: Long): Long = when {
    b > 0L && a < Long.MIN_VALUE + b -> Long.MIN_VALUE
    b < 0L && a > Long.MAX_VALUE + b -> Long.MAX_VALUE
    else -> a - b
}

internal fun saturatingMultiplyNonNegative(a: Long, b: Long): Long {
    require(a >= 0L && b >= 0L)
    return when {
        a == 0L || b == 0L -> 0L
        a > Long.MAX_VALUE / b -> Long.MAX_VALUE
        else -> a * b
    }
}

internal fun safeMagnitude(value: Long): Long =
    if (value == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(value)


internal fun accountBalanceFromTransactions(
    transactions: List<Tx>,
    openingBalance: Long? = null,
    openingBalanceTs: Long? = null
): Long {
    val saved = transactions.filter { it.status == "saved" }
    val smsAnchor = saved.filter { it.balance != null }
        .maxWithOrNull(compareBy<Tx> { it.ts }.thenBy { it.id })
    val openingAnchor = if (openingBalance != null && openingBalanceTs != null && openingBalanceTs > 0L) {
        Tx(0L, 0L, openingBalanceTs, "in", 0L, openingBalance, 0L, null, "saved", "opening_balance", "")
    } else null
    val latest = listOfNotNull(smsAnchor, openingAnchor)
        .maxWithOrNull(compareBy<Tx> { it.ts }.thenBy { it.id })
        ?: return saved.fold(0L) { total, tx ->
            saturatingAdd(total, if (tx.type == "in") tx.amount else -tx.amount)
        }

    val delta = saved.asSequence()
        .filter { it.ts > latest.ts || (it.ts == latest.ts && it.id > latest.id) }
        .fold(0L) { total, tx ->
            saturatingAdd(total, if (tx.type == "in") tx.amount else -tx.amount)
        }
    return saturatingAdd(latest.balance ?: 0L, delta)
}

internal fun isSmsTransferCandidate(tx: Tx): Boolean = tx.raw != "manual"

internal fun hasUniqueMutualTransferMatch(current: Tx, candidate: Tx, reverseCandidates: List<Tx>): Boolean {
    if (!isSmsTransferCandidate(candidate) || !isTransferPair(current, candidate)) return false
    val matches = reverseCandidates.filter {
        isSmsTransferCandidate(it) && isTransferPair(candidate, it)
    }
    return matches.singleOrNull()?.id == current.id
}

internal fun transferWindowBounds(ts: Long, window: Long): Pair<Long, Long> {
    require(ts > 0L && window >= 0L)
    val start = (ts - window).coerceAtLeast(1L)
    val end = if (ts > Long.MAX_VALUE - window) Long.MAX_VALUE else ts + window
    return start to end
}

/** A persisted transfer group must contain exactly its outgoing and incoming rows. */
internal fun isValidTransferGroup(groupId: Long, members: List<Tx>): Boolean {
    if (groupId <= 0L || members.size != 2) return false
    val outgoing = members.singleOrNull { it.type == "out" } ?: return false
    val incoming = members.singleOrNull { it.type == "in" } ?: return false
    if (members.any { it.groupId != groupId || it.status !in listOf("pending", "saved") }) return false
    if (outgoing.id != groupId || outgoing.id == incoming.id) return false
    if (outgoing.accountId <= 0L || incoming.accountId <= 0L || outgoing.accountId == incoming.accountId) return false
    if (outgoing.ts <= 0L || incoming.ts <= 0L || outgoing.amount <= 0L || incoming.amount <= 0L) return false
    if (outgoing.status != incoming.status) return false
    val difference = if (outgoing.ts >= incoming.ts) outgoing.ts - incoming.ts else incoming.ts - outgoing.ts
    if (difference > 5 * 60 * 1000L) return false
    if (outgoing.amount < incoming.amount || outgoing.amount - incoming.amount > 3000L) return false
    return outgoing.fee == outgoing.amount - incoming.amount && incoming.fee == 0L
}

internal fun transferPeerForNotification(candidate: Tx?, groupCreated: Boolean): Tx? =
    if (groupCreated) candidate else null

internal fun transferPeerFromGroup(groupId: Long, members: List<Tx>, excludingId: Long): Tx? {
    if (!isValidTransferGroup(groupId, members)) return null
    return members.singleOrNull { it.id != excludingId }
}

internal fun pendingTransferDisplayRows(pending: List<Tx>): List<Tx> {
    val result = ArrayList<Tx>()
    val grouped = pending.filter { it.groupId != null }.groupBy { it.groupId!! }
    val handled = HashSet<Long>()
    for ((groupId, members) in grouped) {
        if (isValidTransferGroup(groupId, members)) {
            result.add(members.single { it.type == "out" })
            members.forEach { handled.add(it.id) }
        }
    }
    pending.filter { it.id !in handled }.forEach { result.add(it) }
    return result.sortedWith(compareByDescending<Tx> { it.ts }.thenByDescending { it.id })
}

internal fun txDeleteTarget(id: Long, groupId: Long?, groupMembers: List<Tx> = emptyList()): Pair<String, String> =
    if (groupId != null && isValidTransferGroup(groupId, groupMembers) &&
        groupMembers.any { it.id == id }
    ) "group_id = ?" to groupId.toString()
    else "id = ?" to id.toString()

internal fun txSaveTarget(id: Long, groupId: Long?, groupMembers: List<Tx> = emptyList()): Pair<String, String> =
    if (groupId != null && isValidTransferGroup(groupId, groupMembers) &&
        groupMembers.any { it.id == id }
    ) "group_id = ?" to groupId.toString()
    else "id = ?" to id.toString()

/** New rows must start unlinked; validated transfer APIs create groups atomically. */
internal fun isInsertableUnlinkedTx(t: Tx): Boolean =
    t.accountId > 0L && t.ts > 0L && t.type in listOf("in", "out") &&
        t.amount > 0L && t.fee >= 0L && t.groupId == null &&
        t.status in listOf("pending", "saved")

internal fun validTransferGroupIds(transactions: List<Tx>): Set<Long> =
    transactions.filter { it.groupId != null }
        .groupBy { it.groupId!! }
        .filter { (groupId, members) -> isValidTransferGroup(groupId, members) }
        .keys

internal fun txCountsAsIncome(tx: Tx, validGroups: Set<Long>): Boolean =
    tx.type == "in" && (tx.groupId == null || tx.groupId !in validGroups)

internal fun timelineTransferRows(transactions: List<Tx>, validGroups: Set<Long>): List<Tx> =
    transactions.filter { tx ->
        tx.groupId == null || tx.groupId !in validGroups || tx.type == "out"
    }

internal fun txExpenseAmount(tx: Tx, validGroups: Set<Long>): Long? {
    if (tx.type != "out") return null
    return if (tx.groupId != null && tx.groupId in validGroups) tx.fee else tx.amount
}


object Repo {
    private const val WINDOW = 5 * 60 * 1000L
    private const val TCOLS = "id,account_id,ts,type,amount,balance,fee,group_id,status,raw,note,sms_key"

    data class SmsIngestResult(val tx: Tx, val peer: Tx?)
    data class TxSearchResult(val total: Int, val items: List<Tx>)

    private fun w(c: Context): SQLiteDatabase = Db.get(c).writableDatabase

    internal fun txSearchSqlNormalize(expression: String): String {
        var normalized = "LOWER($expression)"
        val replacements = listOf(
            "ي" to "ی", "ك" to "ک",
            "٠" to "0", "١" to "1", "٢" to "2", "٣" to "3", "٤" to "4",
            "٥" to "5", "٦" to "6", "٧" to "7", "٨" to "8", "٩" to "9",
            "۰" to "0", "۱" to "1", "۲" to "2", "۳" to "3", "۴" to "4",
            "۵" to "5", "۶" to "6", "۷" to "7", "۸" to "8", "۹" to "9"
        )
        replacements.forEach { (from, to) ->
            normalized = "REPLACE($normalized, '$from', '$to')"
        }
        return "REPLACE(REPLACE(REPLACE($normalized, ' ', ''), char(8204), ''), char(8205), '')"
    }

    private fun txSearchExpression(): String =
        txSearchSqlNormalize(
            "COALESCE(a.name,'') || ' ' || COALESCE(t.note,'') || ' ' || " +
                "COALESCE(t.raw,'') || ' ' || CAST(t.amount AS TEXT)"
        )

    internal fun txSearchPattern(query: String): String =
        "%" + query.trim().lowercase()
            .replace("ي", "ی").replace("ك", "ک")
            .replace("٠", "0").replace("١", "1").replace("٢", "2").replace("٣", "3")
            .replace("٤", "4").replace("٥", "5").replace("٦", "6").replace("٧", "7")
            .replace("٨", "8").replace("٩", "9")
            .replace("۰", "0").replace("۱", "1").replace("۲", "2").replace("۳", "3")
            .replace("۴", "4").replace("۵", "5").replace("۶", "6").replace("۷", "7")
            .replace("۸", "8").replace("۹", "9")
            .replace(" ", "").replace("\u200c", "").replace("\u200d", "")
            .replace(",", "").replace("٬", "")
            .replace("\\", "\\\\")
            .replace("%", "\\%").replace("_", "\\_") + "%"

    @Synchronized
    fun searchTxs(c: Context, query: String): TxSearchResult {
        TransactionCategoryRepo.ensure(c)
        val db = w(c)
        val jalaliDay = Jalali.parseIso(query)
        val where: String
        val args: Array<String>
        if (jalaliDay != null) {
            val end = Calendar.getInstance().apply {
                timeInMillis = jalaliDay
                add(Calendar.DAY_OF_MONTH, 1)
            }.timeInMillis
            where = "t.ts>=? AND t.ts<?"
            args = arrayOf(jalaliDay.toString(), end.toString())
        } else {
            // Search the same structured metadata shown in transaction details,
            // including split allocations, without duplicating transaction rows.
            val metadata = """COALESCE((SELECT COALESCE(m.title,'') || ' ' || COALESCE(m.memo,'') ||
                ' ' || COALESCE(p.name,'') || ' ' || COALESCE(s.name,'')
                FROM tx_meta m LEFT JOIN tx_categories p ON p.id=m.category_id
                LEFT JOIN tx_categories s ON s.id=m.subcategory_id WHERE m.tx_id=t.id),'') ||
                ' ' || COALESCE((SELECT GROUP_CONCAT(COALESCE(p.name,'') || ' ' ||
                COALESCE(s.name,'') || ' ' || COALESCE(x.note,'') || ' ' || CAST(x.amount AS TEXT),' ')
                FROM tx_split_parts x LEFT JOIN tx_categories p ON p.id=x.category_id
                LEFT JOIN tx_categories s ON s.id=x.subcategory_id WHERE x.tx_id=t.id),'')"""
            val normalized = txSearchSqlNormalize(metadata)
            where = "(" + txSearchExpression() + " || ' ' || " + normalized + ") LIKE ? ESCAPE '\\'"
            args = arrayOf(txSearchPattern(query))
        }

        val total = db.rawQuery(
            "SELECT COUNT(*) FROM tx t LEFT JOIN accounts a ON a.id=t.account_id WHERE " + where,
            args
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val items = ArrayList<Tx>()
        val columns = TCOLS.split(",").joinToString(",") { "t." + it.trim() }
        db.rawQuery(
            "SELECT " + columns + " FROM tx t LEFT JOIN accounts a ON a.id=t.account_id WHERE " +
                where + " ORDER BY t.ts DESC,t.id DESC LIMIT 10",
            args
        ).use { while (it.moveToNext()) items.add(toTx(it)) }
        return TxSearchResult(total, items)
    }

    private fun toAccount(q: Cursor) = Account(
        q.getLong(0), q.getString(1), q.getString(2), q.getString(3),
        if (q.isNull(4)) null else q.getLong(4),
        if (q.isNull(5)) null else q.getLong(5)
    )

    private fun toTx(q: Cursor) = Tx(
        q.getLong(0), q.getLong(1), q.getLong(2), q.getString(3), q.getLong(4),
        if (q.isNull(5)) null else q.getLong(5),
        q.getLong(6),
        if (q.isNull(7)) null else q.getLong(7),
        q.getString(8), q.getString(9), q.getString(10),
        if (q.isNull(11)) null else q.getString(11)
    )

    @Synchronized
    fun accounts(c: Context): List<Account> {
        val out = ArrayList<Account>()
        w(c).rawQuery("SELECT id,name,sender,hint,opening_balance,opening_balance_ts FROM accounts ORDER BY id", null).use {
            while (it.moveToNext()) out.add(toAccount(it))
        }
        return out
    }

    @Synchronized
    fun addAccount(
        c: Context, name: String, sender: String, hint: String,
        openingBalance: Long? = null, openingBalanceTs: Long = System.currentTimeMillis()
    ): Long {
        require(name.isNotBlank() && sender.isNotBlank())
        require(openingBalance == null || openingBalance >= 0L)
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("sender", sender.trim())
            put("hint", hint.trim())
            if (openingBalance != null) {
                put("opening_balance", openingBalance)
                put("opening_balance_ts", openingBalanceTs.coerceAtLeast(1L))
            }
        }
        return w(c).insert("accounts", null, cv)
    }

    @Synchronized
    fun renameAccount(c: Context, accountId: Long, name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        val cv = ContentValues().apply { put("name", clean) }
        return w(c).update("accounts", cv, "id=?", arrayOf(accountId.toString())) == 1
    }

    @Synchronized
    fun deleteAccountIfEmpty(c: Context, accountId: Long): Boolean {
        val d = w(c)
        val hasTransactions = d.rawQuery(
            "SELECT 1 FROM tx WHERE account_id=? LIMIT 1",
            arrayOf(accountId.toString())
        ).use { it.moveToFirst() }
        if (hasTransactions) return false
        return d.delete("accounts", "id=?", arrayOf(accountId.toString())) == 1
    }

    @Synchronized
    fun accountFor(c: Context, sender: String, hint: String?): Account? =
        matchAccountForSms(accounts(c), sender, hint)

    @Synchronized
    fun insertTx(c: Context, t: Tx): Long {
        if (!isInsertableUnlinkedTx(t)) return -1L
        val accountExists = w(c).rawQuery(
            "SELECT 1 FROM accounts WHERE id=?", arrayOf(t.accountId.toString())
        ).use { it.moveToFirst() }
        if (!accountExists) return -1L
        val cv = ContentValues().apply {
            put("account_id", t.accountId)
            put("ts", t.ts)
            put("type", t.type)
            put("amount", t.amount)
            put("balance", t.balance)
            put("fee", t.fee)
            put("group_id", t.groupId)
            put("status", t.status)
            put("raw", t.raw)
            put("note", t.note)
            put("sms_key", t.smsKey)
        }
        return w(c).insertWithOnConflict("tx", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    @Synchronized
    fun txs(c: Context, limit: Int): List<Tx> {
        val out = ArrayList<Tx>()
        w(c).rawQuery("SELECT $TCOLS FROM tx ORDER BY ts DESC, id DESC LIMIT ?",
            arrayOf(limit.coerceAtLeast(0).toString())).use {
            while (it.moveToNext()) out.add(toTx(it))
        }
        return out
    }

    @Synchronized
    fun updateNote(c: Context, id: Long, note: String): Boolean {
        if (id <= 0L) return false
        val values = ContentValues().apply { put("note", note) }
        return w(c).update("tx", values, "id=?", arrayOf(id.toString())) == 1
    }

    @Synchronized
    fun transactionTitles(c: Context, ids: Collection<Long>): Map<Long, String> {
        if (ids.isEmpty()) return emptyMap()
        ExtraDb.ensure(c)
        val out = LinkedHashMap<Long, String>()
        ids.filter { it > 0L }.distinct().chunked(800).forEach { batch ->
            val placeholders = batch.joinToString(",") { "?" }
            w(c).rawQuery("SELECT tx_id,title FROM tx_meta WHERE tx_id IN ($placeholders) AND TRIM(title)<>''", batch.map { it.toString() }.toTypedArray()).use { cur ->
                while (cur.moveToNext()) {
                    val value = cur.getString(1)?.trim().orEmpty()
                    if (value.isNotEmpty()) out[cur.getLong(0)] = value
                }
            }
        }
        return out
    }

    @Synchronized
    fun suggestedTransactionTitle(c: Context, tx: Tx): String? {
        val signature = smsTitleSignature(tx.raw)
        if (signature.isEmpty()) return null
        ExtraDb.ensure(c)
        return w(c).rawQuery(
            "SELECT title FROM tx_title_rules WHERE account_id=? AND type=? AND raw_signature=?",
            arrayOf(tx.accountId.toString(), tx.type, signature)
        ).use { if (it.moveToFirst()) it.getString(0)?.trim()?.takeIf(String::isNotEmpty) else null }
    }

    @Synchronized
    fun setTransactionTitle(c: Context, id: Long, title: String): Boolean {
        val clean = title.trim()
        if (id <= 0L || clean.length > 80) return false
        ExtraDb.ensure(c)
        val d = w(c)
        d.beginTransaction()
        try {
            var source: Tx? = null
            d.rawQuery("SELECT $TCOLS FROM tx WHERE id=?", arrayOf(id.toString())).use {
                if (it.moveToFirst()) source = toTx(it)
            }
            val tx = source ?: return false
            val changed = d.update("tx_meta", ContentValues().apply { put("title", clean) }, "tx_id=?", arrayOf(id.toString()))
            if (changed == 0) d.insertOrThrow("tx_meta", null, ContentValues().apply { put("tx_id", id); put("title", clean) })
            val signature = smsTitleSignature(tx.raw)
            if (clean.isNotEmpty() && signature.isNotEmpty()) {
                d.insertWithOnConflict("tx_title_rules", null, ContentValues().apply {
                    put("account_id", tx.accountId)
                    put("type", tx.type)
                    put("raw_signature", signature)
                    put("title", clean)
                    put("updated_at", System.currentTimeMillis())
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
            return true
        } finally { d.endTransaction() }
    }
    @Synchronized
    fun latestSavedTx(c: Context): Tx? =
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE status='saved' ORDER BY ts DESC,id DESC LIMIT 1",
            null
        ).use { if (it.moveToFirst()) toTx(it) else null }

    @Synchronized
    fun transferPeer(c: Context, groupId: Long, excludingId: Long): Tx? {
        if (groupId <= 0L || excludingId <= 0L) return null
        val members = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE group_id=? ORDER BY ts DESC,id DESC",
            arrayOf(groupId.toString())
        ).use { while (it.moveToNext()) members.add(toTx(it)) }
        return transferPeerFromGroup(groupId, members, excludingId)
    }

    @Synchronized
    fun transferPeerForTransaction(c: Context, id: Long): Tx? {
        if (id <= 0L) return null
        val groupId = w(c).rawQuery(
            "SELECT group_id FROM tx WHERE id=?",
            arrayOf(id.toString())
        ).use { cur -> if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else null }
            ?: return null
        return transferPeer(c, groupId, id)
    }

    @Synchronized
    fun pendingCount(c: Context): Int =
        w(c).rawQuery("SELECT COUNT(*) FROM tx WHERE status='pending'", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    @Synchronized
    fun pendingTxs(c: Context): List<Tx> {
        val out = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE status='pending' ORDER BY ts DESC,id DESC",
            null
        ).use {
            while (it.moveToNext()) out.add(toTx(it))
        }
        return out
    }

    @Synchronized
    fun txsBetween(c: Context, fromInclusive: Long, toExclusive: Long): List<Tx> {
        val out = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE ts >= ? AND ts < ? ORDER BY ts DESC,id DESC",
            arrayOf(fromInclusive.toString(), toExclusive.toString())
        ).use {
            while (it.moveToNext()) out.add(toTx(it))
        }
        return out
    }

    @Synchronized
    fun txById(c: Context, id: Long): Tx? {
        if (id <= 0L) return null
        return w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE id=?",
            arrayOf(id.toString())
        ).use { if (it.moveToFirst()) toTx(it) else null }
    }

    @Synchronized
    fun validTransferGroupIdsForTransactions(c: Context, transactions: List<Tx>): Set<Long> =
        validTransferGroupsInDb(w(c), transactions.mapNotNull { it.groupId })

    private fun validTransferGroupsInDb(d: SQLiteDatabase, groupIds: Collection<Long>): Set<Long> {
        val ids = groupIds.filter { it > 0L }.distinct()
        if (ids.isEmpty()) return emptySet()
        val members = ArrayList<Tx>()
        // Read all relevant groups in one filtered query per safe
        // SQLite bind batch instead of rescanning the transaction table per group.
        for (batch in ids.chunked(900)) {
            val placeholders = batch.joinToString(",") { "?" }
            d.rawQuery(
                "SELECT $TCOLS FROM tx WHERE group_id IN ($placeholders)",
                batch.map { it.toString() }.toTypedArray()
            ).use { while (it.moveToNext()) members.add(toTx(it)) }
        }
        return validTransferGroupIds(members)
    }

    @Synchronized
    fun hasSavedExpense(c: Context, accountId: Long?): Boolean {
        val d = w(c)
        val sql = if (accountId == null) {
            "SELECT $TCOLS FROM tx WHERE status='saved' AND type='out'"
        } else {
            "SELECT $TCOLS FROM tx WHERE status='saved' AND type='out' AND account_id=?"
        }
        val rows = ArrayList<Tx>()
        d.rawQuery(sql, if (accountId == null) null else arrayOf(accountId.toString())).use {
            while (it.moveToNext()) rows.add(toTx(it))
        }
        val validGroups = validTransferGroupsInDb(d, rows.mapNotNull { it.groupId })
        return rows.any { tx ->
            tx.groupId == null || tx.groupId !in validGroups || tx.fee > 0L
        }
    }

    @Synchronized
    fun accountBalance(c: Context, accountId: Long): Long {
        val account = w(c).rawQuery(
            "SELECT opening_balance,opening_balance_ts FROM accounts WHERE id=?",
            arrayOf(accountId.toString())
        ).use { cur ->
            if (cur.moveToFirst()) {
                (if (cur.isNull(0)) null else cur.getLong(0)) to
                    (if (cur.isNull(1)) null else cur.getLong(1))
            } else null
        } ?: return 0L
        val rows = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE account_id=? AND status='saved' ORDER BY ts ASC,id ASC",
            arrayOf(accountId.toString())
        ).use {
            while (it.moveToNext()) rows.add(toTx(it))
        }
        return accountBalanceFromTransactions(rows, account.first, account.second)
    }

    @Synchronized
    fun setSaved(c: Context, id: Long, note: String? = null): Boolean {
        val d = w(c)
        d.beginTransaction()
        try {
            val groupId = d.rawQuery(
                "SELECT group_id FROM tx WHERE id=?",
                arrayOf(id.toString())
            ).use { cur ->
                if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else null
            }
            val groupMembers = if (groupId == null) emptyList() else {
                val members = ArrayList<Tx>()
                d.rawQuery(
                    "SELECT $TCOLS FROM tx WHERE group_id=?",
                    arrayOf(groupId.toString())
                ).use { while (it.moveToNext()) members.add(toTx(it)) }
                members
            }
            val (where, arg) = txSaveTarget(id, groupId, groupMembers)
            val expectedRows = if (where == "group_id = ?") 2 else 1
            val values = ContentValues().apply { put("status", "saved") }
            // Confirmation is a one-way pending -> saved transition. A stale
            // notification or UI action must not re-confirm an old/deleted row.
            val changed = d.update("tx", values, "$where AND status='pending'", arrayOf(arg))
            if (changed != expectedRows) return false
            if (note != null) {
                d.execSQL("UPDATE tx SET note = ? WHERE id = ?", arrayOf<Any>(note, id))
            }
            d.setTransactionSuccessful()
            return true
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun deleteAllTx(c: Context) {
        TransactionCategoryRepo.ensure(c)
        val d = w(c)
        d.beginTransaction()
        try {
            d.execSQL("DELETE FROM tx_meta")
            d.execSQL("DELETE FROM tx_split_parts")
            d.execSQL("DELETE FROM tx")
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun deleteTx(c: Context, id: Long): Boolean {
        TransactionCategoryRepo.ensure(c)
        val d = w(c)
        d.beginTransaction()
        return try {
            val groupId = d.rawQuery(
                "SELECT group_id FROM tx WHERE id = ?",
                arrayOf(id.toString())
            ).use { cur ->
                if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else null
            }
            val groupMembers = if (groupId == null) emptyList() else {
                val members = ArrayList<Tx>()
                d.rawQuery(
                    "SELECT $TCOLS FROM tx WHERE group_id=?",
                    arrayOf(groupId.toString())
                ).use { while (it.moveToNext()) members.add(toTx(it)) }
                members
            }
            val (where, arg) = txDeleteTarget(id, groupId, groupMembers)
            d.execSQL(
                "DELETE FROM tx_meta WHERE tx_id IN (SELECT id FROM tx WHERE $where)",
                arrayOf(arg)
            )
            d.execSQL(
                "DELETE FROM tx_split_parts WHERE tx_id IN (SELECT id FROM tx WHERE $where)",
                arrayOf(arg)
            )
            val deleted = d.delete("tx", where, arrayOf(arg)) > 0
            if (deleted) d.setTransactionSuccessful()
            deleted
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun matchTransfer(c: Context, t: Tx): Tx? {
        if (t.status != "pending" || t.groupId != null || t.type !in listOf("in", "out")) return null
        val other = if (t.type == "out") "in" else "out"
        val candidates = ArrayList<Tx>()
        val (windowStart, windowEnd) = transferWindowBounds(t.ts, WINDOW)
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE status IN ('pending','saved') AND group_id IS NULL AND raw != 'manual' AND account_id != ? " +
                "AND type = ? AND ts BETWEEN ? AND ? AND id != ?",
            arrayOf(t.accountId.toString(), other, windowStart.toString(),
                windowEnd.toString(), t.id.toString())
        ).use {
            while (it.moveToNext()) {
                val candidate = toTx(it)
                if (isTransferPair(t, candidate)) candidates.add(candidate)
            }
        }
        // If more than one candidate fits, do not guess which transfer belongs together.
        val candidate = candidates.singleOrNull() ?: return null

        // Also require the match to be unique from the candidate's side. Without
        // this reverse check, a newly arrived row could claim an older row that
        // was equally compatible with another transaction of the same direction.
        val (reverseStart, reverseEnd) = transferWindowBounds(candidate.ts, WINDOW)
        val reverseCandidates = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE status IN ('pending','saved') AND group_id IS NULL " +
                "AND account_id != ? AND type = ? AND ts BETWEEN ? AND ? AND id != ?",
            arrayOf(
                candidate.accountId.toString(),
                t.type,
                reverseStart.toString(),
                reverseEnd.toString(),
                candidate.id.toString()
            )
        ).use {
            while (it.moveToNext()) reverseCandidates.add(toTx(it))
        }
        return candidate.takeIf {
            hasUniqueMutualTransferMatch(t, candidate, reverseCandidates)
        }
    }

    @Synchronized
    fun insertSmsAndMatch(c: Context, t: Tx): SmsIngestResult? {
        val d = w(c)
        d.beginTransaction()
        try {
            val id = insertTx(c, t)
            if (id <= 0L) {
                d.setTransactionSuccessful()
                return null
            }
            val inserted = t.copy(id = id)
            val peer = matchTransfer(c, inserted)
            var linkedCurrent = inserted
            var linkedPeer: Tx? = transferPeerForNotification(peer, groupCreated = false)
            if (peer != null) {
                val outgoing = if (inserted.type == "out") inserted else peer
                val incoming = if (inserted.type == "out") peer else inserted
                val peerAlreadySaved = peer.status == "saved"
                val group = outgoing.id
                val fee = outgoing.amount - incoming.amount
                val groupIdInUse = d.rawQuery(
                    "SELECT 1 FROM tx WHERE group_id=? LIMIT 1", arrayOf(group.toString())
                ).use { it.moveToFirst() }
                if (!groupIdInUse) {
                    val targetStatus = if (peerAlreadySaved) "saved" else "pending"
                    val outValues = ContentValues().apply {
                        put("group_id", group)
                        put("fee", fee)
                        put("status", targetStatus)
                    }
                    val inValues = ContentValues().apply {
                        put("group_id", group)
                        put("fee", 0L)
                        put("status", targetStatus)
                    }
                    val outChanged = d.update(
                        "tx", outValues, "id=? AND group_id IS NULL AND status=?",
                        arrayOf(outgoing.id.toString(), outgoing.status)
                    )
                    val inChanged = d.update(
                        "tx", inValues, "id=? AND group_id IS NULL AND status=?",
                        arrayOf(incoming.id.toString(), incoming.status)
                    )
                    // A partially linked pair is never committed. Returning null
                    // leaves the transaction unsuccessful, rolling back the SMS row too.
                    if (outChanged != 1 || inChanged != 1) return null
                    linkedCurrent = if (inserted.id == outgoing.id) {
                        inserted.copy(groupId = group, fee = fee, status = targetStatus)
                    } else inserted.copy(groupId = group, fee = 0L, status = targetStatus)
                    val linkedPeerTx = if (peer.id == outgoing.id) {
                        peer.copy(groupId = group, fee = fee, status = targetStatus)
                    } else peer.copy(groupId = group, fee = 0L, status = targetStatus)
                    linkedPeer = transferPeerForNotification(linkedPeerTx, groupCreated = true)
                }
            }
            d.setTransactionSuccessful()
            return SmsIngestResult(linkedCurrent, linkedPeer)
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun link(c: Context, o: Tx, i: Tx): Boolean {
        if (o.id <= 0L || i.id <= 0L || o.id == i.id) return false
        val d = w(c)
        d.beginTransaction()
        var linked = false
        try {
            fun current(id: Long): Tx? = d.rawQuery(
                "SELECT $TCOLS FROM tx WHERE id = ?", arrayOf(id.toString())
            ).use { if (it.moveToFirst()) toTx(it) else null }

            val currentOut = current(o.id)
            val currentIn = current(i.id)
            if (currentOut == null || currentIn == null ||
                currentOut.type != "out" || currentIn.type != "in" ||
                !isTransferPair(currentOut, currentIn)
            ) return false

            // The outgoing row ID is the canonical group ID. Never reuse it
            // if legacy/corrupt data already references that group ID.
            val groupIdInUse = d.rawQuery(
                "SELECT 1 FROM tx WHERE group_id=? LIMIT 1", arrayOf(currentOut.id.toString())
            ).use { it.moveToFirst() }
            if (groupIdInUse) return false

            val fee = currentOut.amount - currentIn.amount
            val outUpdate = d.compileStatement(
                "UPDATE tx SET group_id = ?, fee = ? WHERE id = ? AND group_id IS NULL"
            )
            outUpdate.bindLong(1, currentOut.id)
            outUpdate.bindLong(2, fee)
            outUpdate.bindLong(3, currentOut.id)
            val outChanged = outUpdate.executeUpdateDelete()

            val inUpdate = d.compileStatement(
                "UPDATE tx SET group_id = ?, fee = 0 WHERE id = ? AND group_id IS NULL"
            )
            inUpdate.bindLong(1, currentOut.id)
            inUpdate.bindLong(2, currentIn.id)
            val inChanged = inUpdate.executeUpdateDelete()

            linked = outChanged == 1 && inChanged == 1
            if (linked && (currentOut.status == "saved" || currentIn.status == "saved")) {
                val savedRows = d.update(
                    "tx",
                    ContentValues().apply { put("status", "saved") },
                    "id IN (?,?) AND status IN ('pending','saved')",
                    arrayOf(currentOut.id.toString(), currentIn.id.toString())
                )
                linked = savedRows == 2
            }
            if (linked) d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return linked
    }

    @Synchronized
    fun totals(c: Context, lo: Long, hi: Long, accountIds: List<Long>?): Pair<Long, Long> {
        val ids = accountIds.orEmpty()
        val accountFilter = if (ids.isEmpty()) "" else
            " AND account_id IN (" + ids.joinToString(",") { "?" } + ")"
        val args = arrayOf(lo.toString(), hi.toString()) + ids.map { it.toString() }.toTypedArray()
        val d = w(c)
        val rows = ArrayList<Tx>()
        d.rawQuery(
            "SELECT $TCOLS FROM tx WHERE status='saved' AND ts BETWEEN ? AND ?$accountFilter",
            args
        ).use { cur -> while (cur.moveToNext()) rows.add(toTx(cur)) }

        // A non-null group_id alone does not make a transfer valid. Load all
        // members (including rows outside the report range) before excluding
        // internal movements from income/expense totals.
        val validGroups = validTransferGroupsInDb(d, rows.mapNotNull { it.groupId })
        var income = 0L
        var expense = 0L
        for (tx in rows) {
            if (txCountsAsIncome(tx, validGroups)) {
                income = saturatingAdd(income, tx.amount)
            }
            txExpenseAmount(tx, validGroups)?.let { amount ->
                expense = saturatingAdd(expense, amount)
            }
        }
        return Pair(income, expense)
    }
}
