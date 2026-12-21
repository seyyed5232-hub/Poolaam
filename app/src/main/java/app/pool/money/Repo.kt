package app.pool.money

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Account(val id: Long, val name: String, val sender: String, val hint: String)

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

class Db private constructor(c: Context) : SQLiteOpenHelper(c.applicationContext, "pool.db", null, 3) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL(
            "CREATE TABLE accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                "sender TEXT NOT NULL, hint TEXT NOT NULL DEFAULT '')"
        )
        d.execSQL(
            "CREATE TABLE tx (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, type TEXT NOT NULL, amount INTEGER NOT NULL, balance INTEGER, " +
                "fee INTEGER NOT NULL DEFAULT 0, group_id INTEGER, status TEXT NOT NULL, " +
                "raw TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', sms_key TEXT)"
        )
        d.execSQL("CREATE INDEX tx_ts ON tx(ts)")
        d.execSQL("CREATE INDEX tx_account_ts ON tx(account_id,ts,id)")
        d.execSQL("CREATE UNIQUE INDEX tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL")
    }

    override fun onUpgrade(d: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val hasSmsKey = d.rawQuery("PRAGMA table_info(tx)", null).use { cur ->
                var found = false
                while (cur.moveToNext()) if (cur.getString(1) == "sms_key") found = true
                found
            }
            if (!hasSmsKey) d.execSQL("ALTER TABLE tx ADD COLUMN sms_key TEXT")
            d.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL")
        }
        if (oldVersion < 3) {
            d.execSQL("CREATE INDEX IF NOT EXISTS tx_account_ts ON tx(account_id,ts,id)")
        }
    }

    companion object {
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Db(c).also { inst = it }
        }
    }
}

internal fun isTransferPair(a: Tx, b: Tx): Boolean {
    if (a.status !in listOf("pending", "saved") || b.status !in listOf("pending", "saved")) return false
    if (a.status == "saved" && b.status == "saved") return false
    if (a.groupId != null || b.groupId != null || a.accountId == b.accountId) return false
    if (!((a.type == "out" && b.type == "in") || (a.type == "in" && b.type == "out"))) return false
    if (kotlin.math.abs(a.ts - b.ts) > 5 * 60 * 1000L) return false
    val outgoing = if (a.type == "out") a else b
    val incoming = if (a.type == "in") a else b
    return outgoing.amount - incoming.amount in 0L..3000L
}

object Repo {
    private const val WINDOW = 5 * 60 * 1000L
    private const val TCOLS = "id,account_id,ts,type,amount,balance,fee,group_id,status,raw,note,sms_key"

    data class SmsIngestResult(val tx: Tx, val peer: Tx?)

    private fun w(c: Context): SQLiteDatabase = Db.get(c).writableDatabase

    private fun toAccount(q: Cursor) = Account(q.getLong(0), q.getString(1), q.getString(2), q.getString(3))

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
        w(c).rawQuery("SELECT id,name,sender,hint FROM accounts ORDER BY id", null).use {
            while (it.moveToNext()) out.add(toAccount(it))
        }
        return out
    }

    @Synchronized
    fun addAccount(c: Context, name: String, sender: String, hint: String): Long {
        require(name.isNotBlank() && sender.isNotBlank())
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("sender", sender.trim())
            put("hint", hint.trim())
        }
        return w(c).insert("accounts", null, cv)
    }

    @Synchronized
    fun accountFor(c: Context, sender: String, hint: String?): Account? {
        val matches = accounts(c).filter { it.sender == sender }
        if (matches.isEmpty()) return null
        if (!hint.isNullOrBlank()) {
            val hinted = matches.filter { it.hint.isNotEmpty() && hint.endsWith(it.hint) }
            if (hinted.size == 1) return hinted.first()
            if (hinted.size > 1) return null
            if (matches.size > 1 || matches.singleOrNull()?.hint?.isNotEmpty() == true) return null
        }
        return matches.singleOrNull()
    }

    @Synchronized
    fun insertTx(c: Context, t: Tx): Long {
        if (t.accountId <= 0L || t.ts <= 0L || t.type !in listOf("in", "out") ||
            t.amount <= 0L || t.fee < 0L || t.status !in listOf("pending", "saved")) return -1L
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
    fun hasSavedExpense(c: Context, accountId: Long?): Boolean {
        val sql = if (accountId == null) {
            "SELECT 1 FROM tx WHERE status='saved' AND type='out' AND (group_id IS NULL OR fee>0) LIMIT 1"
        } else {
            "SELECT 1 FROM tx WHERE status='saved' AND type='out' AND (group_id IS NULL OR fee>0) AND account_id=? LIMIT 1"
        }
        return w(c).rawQuery(sql, if (accountId == null) null else arrayOf(accountId.toString())).use {
            it.moveToFirst()
        }
    }

    @Synchronized
    fun accountBalance(c: Context, accountId: Long): Long {
        val d = w(c)
        val latest = d.rawQuery(
            "SELECT balance,ts,id FROM tx WHERE account_id=? AND balance IS NOT NULL ORDER BY ts DESC,id DESC LIMIT 1",
            arrayOf(accountId.toString())
        ).use { cur ->
            if (cur.moveToFirst()) Triple(cur.getLong(0), cur.getLong(1), cur.getLong(2)) else null
        }
        if (latest == null) {
            return d.rawQuery(
                "SELECT COALESCE(SUM(CASE WHEN type='in' THEN amount ELSE -amount END),0) " +
                    "FROM tx WHERE account_id=? AND status='saved'",
                arrayOf(accountId.toString())
            ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        }
        val delta = d.rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN type='in' THEN amount ELSE -amount END),0) FROM tx " +
                "WHERE account_id=? AND (ts>? OR (ts=? AND id>?))",
            arrayOf(accountId.toString(), latest.second.toString(), latest.second.toString(), latest.third.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        return latest.first + delta
    }

    @Synchronized
    fun setSaved(c: Context, id: Long) {
        w(c).execSQL(
            "UPDATE tx SET status = 'saved' WHERE id = ? OR " +
                "(group_id IS NOT NULL AND group_id = (SELECT group_id FROM tx WHERE id = ?))",
            arrayOf<Any>(id, id)
        )
    }

    @Synchronized
    fun deleteAllTx(c: Context) {
        w(c).execSQL("DELETE FROM tx")
    }

    @Synchronized
    fun matchTransfer(c: Context, t: Tx): Tx? {
        if (t.status != "pending" || t.groupId != null || t.type !in listOf("in", "out")) return null
        val other = if (t.type == "out") "in" else "out"
        val candidates = ArrayList<Tx>()
        w(c).rawQuery(
            "SELECT $TCOLS FROM tx WHERE status IN ('pending','saved') AND group_id IS NULL AND account_id != ? " +
                "AND type = ? AND ts BETWEEN ? AND ? AND id != ? ORDER BY ABS(ts - ?) ASC",
            arrayOf(t.accountId.toString(), other, (t.ts - WINDOW).toString(),
                (t.ts + WINDOW).toString(), t.id.toString(), t.ts.toString())
        ).use {
            while (it.moveToNext()) {
                val candidate = toTx(it)
                if (isTransferPair(t, candidate)) candidates.add(candidate)
            }
        }
        // If more than one candidate fits, do not guess which transfer belongs together.
        return candidates.singleOrNull()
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
            var linkedPeer = peer
            if (peer != null) {
                val outgoing = if (inserted.type == "out") inserted else peer
                val incoming = if (inserted.type == "out") peer else inserted
                val peerAlreadySaved = peer.status == "saved"
                if (peerAlreadySaved) {
                    d.execSQL("UPDATE tx SET status='saved' WHERE id=?", arrayOf(inserted.id))
                }
                val group = outgoing.id
                val fee = outgoing.amount - incoming.amount
                d.execSQL("UPDATE tx SET group_id=?,fee=? WHERE id=?", arrayOf<Any>(group, fee, outgoing.id))
                d.execSQL("UPDATE tx SET group_id=?,fee=0 WHERE id=?", arrayOf<Any>(group, incoming.id))
                linkedCurrent = if (inserted.id == outgoing.id) {
                    inserted.copy(groupId = group, fee = fee, status = if (peerAlreadySaved) "saved" else inserted.status)
                } else inserted.copy(groupId = group, fee = 0L, status = if (peerAlreadySaved) "saved" else inserted.status)
                linkedPeer = if (peer.id == outgoing.id) {
                    peer.copy(groupId = group, fee = fee)
                } else peer.copy(groupId = group, fee = 0L)
            }
            d.setTransactionSuccessful()
            return SmsIngestResult(linkedCurrent, linkedPeer)
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun link(c: Context, o: Tx, i: Tx) {
        val d = w(c)
        val fee = o.amount - i.amount
        d.beginTransaction()
        try {
            d.execSQL("UPDATE tx SET group_id = ?, fee = ? WHERE id = ?", arrayOf<Any>(o.id, fee, o.id))
            d.execSQL("UPDATE tx SET group_id = ?, fee = 0 WHERE id = ?", arrayOf<Any>(o.id, i.id))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun totals(c: Context, lo: Long, hi: Long, accountIds: List<Long>?): Pair<Long, Long> {
        val acc = if (accountIds.isNullOrEmpty()) "" else
            " AND account_id IN (" + accountIds.joinToString(",") { it.toString() } + ")"
        val d = w(c)
        fun one(sql: String): Long = d.rawQuery(sql, null).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        val inc = one(
            "SELECT COALESCE(SUM(amount),0) FROM tx WHERE status='saved' AND type='in' " +
                "AND group_id IS NULL AND ts BETWEEN $lo AND $hi$acc"
        )
        val exp = one(
            "SELECT COALESCE(SUM(CASE WHEN group_id IS NULL THEN amount ELSE fee END),0) FROM tx " +
                "WHERE status='saved' AND type='out' AND ts BETWEEN $lo AND $hi$acc"
        )
        return Pair(inc, exp)
    }
}
