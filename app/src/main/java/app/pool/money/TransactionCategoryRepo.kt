package app.pool.money

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase

/**
 * Structured transaction categories and split allocations.
 *
 * The original transaction row remains the single source of truth for account
 * balance and transaction history. Split rows are analytical allocations only.
 */
data class TransactionCategory(
    val id: Long,
    val name: String,
    val iconKey: String,
    val kind: String,
    val parentId: Long? = null,
    val sortOrder: Int = 0
)

data class TransactionSplitPart(
    val id: Long,
    val txId: Long,
    val amount: Long,
    val categoryId: Long,
    val categoryName: String,
    val subcategoryId: Long?,
    val subcategoryName: String?,
    val note: String,
    val sortOrder: Int
)

data class TransactionCategorySelection(
    val categoryId: Long,
    val categoryName: String,
    val categoryIconKey: String,
    val subcategoryId: Long?,
    val subcategoryName: String?
) {
    val displayName: String
        get() = categoryName + (subcategoryName?.let { "  ›  $it" } ?: "")
}

data class CategorySuggestion(
    val categoryId: Long,
    val categoryName: String,
    val subcategoryId: Long?,
    val subcategoryName: String?,
    val confidence: Float,
    val reason: String
)

data class ReportSplitPart(
    val amount: Long,
    val categoryName: String,
    val subcategoryName: String?,
    val note: String = ""
)

internal fun replaceTransactionNoteCategory(note: String, categoryName: String): String {
    val parts = note.split("·").map { it.trim() }.toMutableList()
    while (parts.size < 2) parts.add("")
    parts[1] = categoryName.trim()
    return parts.joinToString(" · ")
}

internal fun isValidSplitAmountTotal(total: Long, amounts: List<Long>): Boolean {
    if (total <= 0L || amounts.size !in 2..30 || amounts.any { it <= 0L }) return false
    var sum = 0L
    for (amount in amounts) {
        if (Long.MAX_VALUE - sum < amount) return false
        sum += amount
    }
    return sum == total
}

internal fun isValidCategoryIconKey(iconKey: String): Boolean =
    iconKey in TransactionCategoryRepo.availableIconKeys

internal fun transactionCategorySchemaStatements(): List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS tx_categories (" +
        "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL COLLATE NOCASE, " +
        "icon_key TEXT NOT NULL DEFAULT 'shapes', kind TEXT NOT NULL DEFAULT 'expense', " +
        "parent_id INTEGER, sort_order INTEGER NOT NULL DEFAULT 0, " +
        "archived INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL DEFAULT 0, " +
        "UNIQUE(name,parent_id,kind))",
    "CREATE TABLE IF NOT EXISTS tx_split_parts (" +
        "id INTEGER PRIMARY KEY AUTOINCREMENT, tx_id INTEGER NOT NULL, " +
        "amount INTEGER NOT NULL CHECK(amount>0), category_id INTEGER NOT NULL, " +
        "subcategory_id INTEGER, note TEXT NOT NULL DEFAULT '', sort_order INTEGER NOT NULL DEFAULT 0)",
    "CREATE INDEX IF NOT EXISTS tx_split_tx ON tx_split_parts(tx_id,sort_order,id)",
    "CREATE INDEX IF NOT EXISTS tx_category_parent ON tx_categories(parent_id,sort_order,id)"
)

internal fun transactionCategoryOrphanCleanupSql(): String =
    "DELETE FROM tx_split_parts WHERE tx_id NOT IN (SELECT id FROM tx)"

internal fun legacyCategoryNameFromNote(note: String): String? =
    note.split("·").getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }

internal fun shouldSeedDefaultTransactionCategories(existingCategoryCount: Int, seedMarkerApplied: Boolean): Boolean =
    !seedMarkerApplied && existingCategoryCount == 0

object TransactionCategoryRepo {
    @Volatile private var ensuredDatabase: android.database.sqlite.SQLiteDatabase? = null

    private fun db(c: Context) = Db.get(c).writableDatabase

    /** Semantic icon catalogue; UI renders these using the app's monochrome icon treatment. */
    val availableIconKeys: List<String> = listOf(
        "utensils", "coffee", "sandwich", "bread", "tomato", "sausage", "cookie", "soda", "bottle",
        "apple", "banana", "carrot", "fish", "egg", "cheese", "cake", "ice-cream", "burger", "pizza",
        "fries", "milk", "tea", "basket", "garlic", "onion", "pepper", "cucumber", "grapes",
        "strawberry", "watermelon", "orange", "lemon", "avocado", "chicken", "steak", "shrimp",
        "rice", "pasta", "soup", "honey", "donut", "cupcake", "popcorn", "juice", "yogurt", "butter",
        "car-front", "bus", "train-front", "plane", "bike", "motorcycle",
        "fuel", "house", "sofa", "lamp", "washing-machine", "lightbulb", "receipt", "wifi",
        "shopping-bag", "shopping-cart", "shirt", "footprints", "watch", "gift", "heart-pulse",
        "pill", "stethoscope", "dumbbell", "gamepad-2", "ticket", "music", "book-open",
        "graduation-cap", "laptop", "smartphone", "briefcase-business", "wallet", "banknote",
        "coins", "credit-card", "hand-coins", "chart-no-axes-combined", "baby", "paw-print",
        "scissors", "wrench", "hammer", "sprout", "flower-2", "sun", "cloud", "umbrella",
        "map-pin", "globe", "calendar-days", "clock", "package", "boxes", "shapes", "ellipsis",
        "bed", "tv", "fridge", "microwave", "door", "key", "fan", "camera", "film", "headphones",
        "guitar", "ball", "mountain", "tent", "piggy-bank", "calculator", "landmark"
    )

    private val defaults = listOf(
        Triple("خوراکی", "utensils", "expense"),
        Triple("حمل‌ونقل", "car-front", "expense"),
        Triple("خانه", "house", "expense"),
        Triple("خرید", "shopping-bag", "expense"),
        Triple("قبض", "receipt", "expense"),
        Triple("سلامت", "heart-pulse", "expense"),
        Triple("تفریح", "gamepad-2", "expense"),
        Triple("آموزش", "graduation-cap", "expense"),
        Triple("سفر", "plane", "expense"),
        Triple("پوشاک", "shirt", "expense"),
        Triple("سایر هزینه‌ها", "shapes", "expense"),
        Triple("حقوق", "wallet", "income"),
        Triple("هدیه", "gift", "income"),
        Triple("سایر درآمدها", "coins", "income")
    )

    @Synchronized
    fun ensure(c: Context) {
        val d = db(c)
        if (ensuredDatabase === d) return
        ExtraDb.ensure(c)
        d.beginTransaction()
        try {
            transactionCategorySchemaStatements().forEach(d::execSQL)
            fun ensureMetaColumn(name: String, declaration: String) {
                val exists = d.rawQuery("PRAGMA table_info(tx_meta)", null).use { cur ->
                    var found = false
                    while (cur.moveToNext()) if (cur.getString(1) == name) found = true
                    found
                }
                if (!exists) d.execSQL("ALTER TABLE tx_meta ADD COLUMN $name $declaration")
            }
            ensureMetaColumn("category_id", "INTEGER")
            ensureMetaColumn("subcategory_id", "INTEGER")

            // Seed defaults only once. Re-seeding missing names on every ensure()
            // resurrected a default category immediately after a user renamed it.
            d.execSQL("CREATE TABLE IF NOT EXISTS tx_category_migrations (migration_key TEXT PRIMARY KEY)")
            val defaultsSeeded = d.rawQuery(
                "SELECT 1 FROM tx_category_migrations WHERE migration_key='default_categories_v1'",
                null
            ).use { it.moveToFirst() }
            val existingCategoryCount = d.rawQuery("SELECT COUNT(*) FROM tx_categories", null).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
            if (shouldSeedDefaultTransactionCategories(existingCategoryCount, defaultsSeeded)) {
                val now = System.currentTimeMillis()
                defaults.forEachIndexed { index, item ->
                    val cv = ContentValues().apply {
                        put("name", item.first); put("icon_key", item.second)
                        put("kind", item.third); put("sort_order", index); put("created_at", now)
                    }
                    d.insertOrThrow("tx_categories", null, cv)
                }
            }
            if (!defaultsSeeded) {
                d.execSQL("INSERT OR IGNORE INTO tx_category_migrations(migration_key) VALUES('default_categories_v1')")
            }

            // One-time migration: preserve every existing note-based category.
            val migrated = d.rawQuery(
                "SELECT 1 FROM tx_category_migrations WHERE migration_key='legacy_note_categories_v1'",
                null
            ).use { it.moveToFirst() }
            if (!migrated) {
                val legacy = ArrayList<Pair<Long, String>>()
                d.rawQuery("SELECT id,note,type FROM tx ORDER BY id", null).use { cur ->
                    while (cur.moveToNext()) {
                        val note = cur.getString(1).orEmpty()
                        val name = legacyCategoryNameFromNote(note)
                        if (name != null) legacy.add(cur.getLong(0) to (name + "|" + cur.getString(2)))
                    }
                }
                legacy.forEach { (txId, encoded) ->
                    val name = encoded.substringBeforeLast("|")
                    val kind = if (encoded.substringAfterLast("|") == "in") "income" else "expense"
                    val categoryId = findOrCreateCategory(d, name, kind)
                    val values = ContentValues().apply { put("category_id", categoryId) }
                    d.update("tx_meta", values, "tx_id=?", arrayOf(txId.toString()))
                    if (d.rawQuery("SELECT 1 FROM tx_meta WHERE tx_id=?", arrayOf(txId.toString())).use { !it.moveToFirst() }) {
                        values.put("tx_id", txId)
                        d.insertWithOnConflict("tx_meta", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                    }
                }
                d.execSQL("INSERT OR IGNORE INTO tx_category_migrations(migration_key) VALUES('legacy_note_categories_v1')")
            }
            d.execSQL(transactionCategoryOrphanCleanupSql())
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        ensuredDatabase = d
    }

    private fun findOrCreateCategory(d: android.database.sqlite.SQLiteDatabase, name: String, kind: String): Long {
        val existing = d.rawQuery(
            "SELECT id FROM tx_categories WHERE name=? COLLATE NOCASE AND parent_id IS NULL AND kind=?",
            arrayOf(name, kind)
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
        if (existing != null) return existing
        val cv = ContentValues().apply {
            put("name", name); put("kind", kind); put("icon_key", "shapes")
            put("created_at", System.currentTimeMillis())
        }
        return d.insertOrThrow("tx_categories", null, cv)
    }

    @Synchronized
    fun categories(c: Context, kind: String? = null, includeArchived: Boolean = false): List<TransactionCategory> {
        ensure(c)
        val out = ArrayList<TransactionCategory>()
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        where.add("parent_id IS NULL")
        if (kind != null) { where.add("kind=?"); args.add(kind) }
        if (!includeArchived) where.add("archived=0")
        val sql = "SELECT id,name,icon_key,kind,parent_id,sort_order FROM tx_categories" +
            (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
            " ORDER BY sort_order,name COLLATE NOCASE"
        db(c).rawQuery(sql, args.takeIf { it.isNotEmpty() }?.toTypedArray()).use { cur ->
            while (cur.moveToNext()) out.add(
                TransactionCategory(cur.getLong(0), cur.getString(1), cur.getString(2), cur.getString(3),
                    if (cur.isNull(4)) null else cur.getLong(4), cur.getInt(5))
            )
        }
        return out
    }

    @Synchronized
    fun selectionsForTransactions(c: Context, txIds: Collection<Long>): Map<Long, TransactionCategorySelection> {
        val ids = txIds.filter { it > 0L }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val out = LinkedHashMap<Long, TransactionCategorySelection>()
        for (batch in ids.chunked(800)) {
            val marks = batch.joinToString(",") { "?" }
            db(c).rawQuery(
                "SELECT m.tx_id,p.id,p.name,p.icon_key,m.subcategory_id,s.name " +
                    "FROM tx_meta m JOIN tx_categories p ON p.id=m.category_id " +
                    "LEFT JOIN tx_categories s ON s.id=m.subcategory_id AND s.parent_id=p.id " +
                    "WHERE m.tx_id IN ($marks)",
                batch.map { it.toString() }.toTypedArray()
            ).use { cur ->
                while (cur.moveToNext()) {
                    val txId = cur.getLong(0)
                    out[txId] = TransactionCategorySelection(
                        cur.getLong(1), cur.getString(2), cur.getString(3),
                        if (cur.isNull(4) || cur.isNull(5)) null else cur.getLong(4),
                        if (cur.isNull(5)) null else cur.getString(5)
                    )
                }
            }
        }
        return out
    }

    @Synchronized
    fun selectionForTransaction(c: Context, txId: Long): TransactionCategorySelection? {
        return db(c).rawQuery(
            "SELECT p.id,p.name,p.icon_key,m.subcategory_id,s.name " +
                "FROM tx_meta m JOIN tx_categories p ON p.id=m.category_id " +
                "LEFT JOIN tx_categories s ON s.id=m.subcategory_id AND s.parent_id=p.id " +
                "WHERE m.tx_id=?",
            arrayOf(txId.toString())
        ).use { cur ->
            if (!cur.moveToFirst()) null else TransactionCategorySelection(
                cur.getLong(0), cur.getString(1), cur.getString(2),
                if (cur.isNull(3) || cur.isNull(4)) null else cur.getLong(3),
                if (cur.isNull(4)) null else cur.getString(4)
            )
        }
    }

    @Synchronized
    fun categoryIconKey(c: Context, categoryId: Long): String? {
        return db(c).rawQuery(
            "SELECT icon_key FROM tx_categories WHERE id=?",
            arrayOf(categoryId.toString())
        ).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    @Synchronized
    fun subcategories(c: Context, parentId: Long, includeArchived: Boolean = false): List<TransactionCategory> {
        ensure(c)
        val out = ArrayList<TransactionCategory>()
        db(c).rawQuery(
            "SELECT id,name,icon_key,kind,parent_id,sort_order FROM tx_categories WHERE parent_id=?" +
                (if (includeArchived) "" else " AND archived=0") + " ORDER BY sort_order,name COLLATE NOCASE",
            arrayOf(parentId.toString())
        ).use { cur ->
            while (cur.moveToNext()) out.add(TransactionCategory(
                cur.getLong(0), cur.getString(1), cur.getString(2), cur.getString(3),
                cur.getLong(4), cur.getInt(5)
            ))
        }
        return out
    }

    @Synchronized
    fun addCategory(c: Context, name: String, iconKey: String, kind: String): Long =
        addCategoryRow(c, name, iconKey, kind, null)

    @Synchronized
    fun addSubcategory(c: Context, parentId: Long, name: String, iconKey: String): Long {
        ensure(c)
        val parentKind = db(c).rawQuery(
            "SELECT kind FROM tx_categories WHERE id=? AND parent_id IS NULL AND archived=0",
            arrayOf(parentId.toString())
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return -1L
        return addCategoryRow(c, name, iconKey, parentKind, parentId)
    }

    private fun addCategoryRow(c: Context, name: String, iconKey: String, kind: String, parentId: Long?): Long {
        ensure(c)
        val clean = name.trim()
        val safeIconKey = iconKey.ifBlank { "shapes" }
        if (clean.isBlank() || clean.length > 36 || clean.contains("·") ||
            kind !in listOf("expense", "income") || !isValidCategoryIconKey(safeIconKey)) return -1L
        val duplicate = if (parentId == null) {
            db(c).rawQuery("SELECT 1 FROM tx_categories WHERE name=? COLLATE NOCASE AND parent_id IS NULL AND kind=? AND archived=0",
                arrayOf(clean, kind)).use { it.moveToFirst() }
        } else {
            db(c).rawQuery("SELECT 1 FROM tx_categories WHERE name=? COLLATE NOCASE AND parent_id=? AND archived=0",
                arrayOf(clean, parentId.toString())).use { it.moveToFirst() }
        }
        if (duplicate) return -1L
        val cv = ContentValues().apply {
            put("name", clean); put("icon_key", safeIconKey)
            put("kind", kind); if (parentId == null) putNull("parent_id") else put("parent_id", parentId)
            put("created_at", System.currentTimeMillis())
        }
        return db(c).insertWithOnConflict("tx_categories", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun upsertTxMeta(d: android.database.sqlite.SQLiteDatabase, txId: Long, categoryId: Long?, subcategoryId: Long?) {
        val values = ContentValues().apply {
            if (categoryId == null) putNull("category_id") else put("category_id", categoryId)
            if (subcategoryId == null) putNull("subcategory_id") else put("subcategory_id", subcategoryId)
        }
        if (d.update("tx_meta", values, "tx_id=?", arrayOf(txId.toString())) == 0) {
            values.put("tx_id", txId)
            d.insertOrThrow("tx_meta", null, values)
        }
    }

    @Synchronized
    fun updateCategory(c: Context, id: Long, name: String, iconKey: String): Boolean {
        ensure(c)
        val clean = name.trim()
        if (id <= 0L || clean.isBlank() || clean.length > 36 || clean.contains("·") ||
            iconKey !in availableIconKeys) return false
        val d = db(c)
        val duplicate = d.rawQuery(
            "SELECT 1 FROM tx_categories WHERE name=? COLLATE NOCASE " +
                "AND parent_id IS (SELECT parent_id FROM tx_categories WHERE id=?) " +
                "AND kind=(SELECT kind FROM tx_categories WHERE id=?) AND id<>? AND archived=0",
            arrayOf(clean, id.toString(), id.toString(), id.toString())
        ).use { it.moveToFirst() }
        if (duplicate) return false
        val parentId = d.rawQuery("SELECT parent_id FROM tx_categories WHERE id=? AND archived=0",
            arrayOf(id.toString())).use { cur -> if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else null }
        d.beginTransaction()
        try {
            val values = ContentValues().apply { put("name", clean); put("icon_key", iconKey) }
            if (d.update("tx_categories", values, "id=? AND archived=0", arrayOf(id.toString())) != 1) return false
            // Only a parent rename changes the category label embedded in legacy notes.
            // Preserve all remaining segments, including user-entered purchase details.
            if (parentId == null) {
                val affected = ArrayList<Pair<Long, String>>()
                d.rawQuery(
                    "SELECT t.id,t.note FROM tx t JOIN tx_meta m ON m.tx_id=t.id WHERE m.category_id=?",
                    arrayOf(id.toString())
                ).use { cur ->
                    while (cur.moveToNext()) affected.add(cur.getLong(0) to cur.getString(1).orEmpty())
                }
                affected.forEach { (txId, note) ->
                    d.update("tx", ContentValues().apply {
                        put("note", replaceTransactionNoteCategory(note, clean))
                    }, "id=?", arrayOf(txId.toString()))
                }
            }
            d.setTransactionSuccessful()
            return true
        } finally { d.endTransaction() }
    }

    @Synchronized
    fun archiveCategory(c: Context, id: Long): Boolean {
        ensure(c)
        val d = db(c)
        val hasChildren = d.rawQuery("SELECT 1 FROM tx_categories WHERE parent_id=? AND archived=0 LIMIT 1",
            arrayOf(id.toString())).use { it.moveToFirst() }
        if (hasChildren) return false
        val values = ContentValues().apply { put("archived", 1) }
        return d.update("tx_categories", values, "id=? AND archived=0",
            arrayOf(id.toString())) == 1
    }

    @Synchronized
    fun moveSubcategory(c: Context, subcategoryId: Long, newParentId: Long): Boolean {
        ensure(c)
        val d = db(c)
        val valid = d.rawQuery(
            "SELECT 1 FROM tx_categories child JOIN tx_categories parent ON parent.id=? " +
                "WHERE child.id=? AND child.parent_id IS NOT NULL AND parent.parent_id IS NULL " +
                "AND child.kind=parent.kind AND child.archived=0 AND parent.archived=0",
            arrayOf(newParentId.toString(), subcategoryId.toString())
        ).use { it.moveToFirst() }
        if (!valid) return false
        val duplicate = d.rawQuery(
            "SELECT 1 FROM tx_categories child JOIN tx_categories other ON other.parent_id=? " +
                "WHERE child.id=? AND other.id<>child.id AND other.name=child.name COLLATE NOCASE AND other.archived=0",
            arrayOf(newParentId.toString(), subcategoryId.toString())
        ).use { it.moveToFirst() }
        if (duplicate) return false
        val newParentName = d.rawQuery("SELECT name FROM tx_categories WHERE id=?",
            arrayOf(newParentId.toString())).use { if (it.moveToFirst()) it.getString(0) else return false }
        d.beginTransaction()
        try {
            if (d.update("tx_categories", ContentValues().apply { put("parent_id", newParentId) },
                    "id=?", arrayOf(subcategoryId.toString())) != 1) return false
            d.update("tx_meta", ContentValues().apply { put("category_id", newParentId) },
                "subcategory_id=?", arrayOf(subcategoryId.toString()))
            d.update("tx_split_parts", ContentValues().apply { put("category_id", newParentId) },
                "subcategory_id=?", arrayOf(subcategoryId.toString()))
            val affected = ArrayList<Pair<Long, String>>()
            d.rawQuery(
                "SELECT t.id,t.note FROM tx t JOIN tx_meta m ON m.tx_id=t.id WHERE m.subcategory_id=?",
                arrayOf(subcategoryId.toString())
            ).use { cur -> while (cur.moveToNext()) affected.add(cur.getLong(0) to cur.getString(1).orEmpty()) }
            affected.forEach { (txId, note) ->
                d.update("tx", ContentValues().apply {
                    put("note", replaceTransactionNoteCategory(note, newParentName))
                }, "id=?", arrayOf(txId.toString()))
            }
            d.setTransactionSuccessful()
            return true
        } finally { d.endTransaction() }
    }

    @Synchronized
    fun assign(c: Context, txId: Long, categoryId: Long, subcategoryId: Long? = null): Boolean {
        ensure(c)
        val d = db(c)
        // Never let a single-category assignment implicitly destroy explicit split allocations.
        val hasSplit = d.rawQuery(
            "SELECT 1 FROM tx_split_parts WHERE tx_id=? LIMIT 1",
            arrayOf(txId.toString())
        ).use { it.moveToFirst() }
        if (hasSplit) return false
        val txType = d.rawQuery("SELECT type FROM tx WHERE id=?", arrayOf(txId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null } ?: return false
        val expectedKind = if (txType == "in") "income" else "expense"
        if (txType !in listOf("in", "out")) return false
        val validSql = "SELECT 1 FROM tx_categories p WHERE p.id=? AND p.parent_id IS NULL AND p.archived=0 AND p.kind=?" +
            if (subcategoryId == null) "" else " AND EXISTS(SELECT 1 FROM tx_categories s WHERE s.id=? AND s.parent_id=p.id AND s.archived=0)"
        val validArgs = if (subcategoryId == null) arrayOf(categoryId.toString(), expectedKind)
            else arrayOf(categoryId.toString(), expectedKind, subcategoryId.toString())
        val valid = d.rawQuery(validSql, validArgs).use { it.moveToFirst() }
        if (!valid) return false
        val categoryName = d.rawQuery("SELECT name FROM tx_categories WHERE id=?", arrayOf(categoryId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else return false }
        val currentNote = d.rawQuery("SELECT note FROM tx WHERE id=?", arrayOf(txId.toString()))
            .use { if (it.moveToFirst()) it.getString(0).orEmpty() else return false }
        // Keep the legacy free-form detail segment intact. Category hierarchy
        // is stored in tx_meta; the third note segment is existing purchase detail.
        val updatedNote = replaceTransactionNoteCategory(currentNote, categoryName)
        d.beginTransaction()
        try {
            upsertTxMeta(d, txId, categoryId, subcategoryId)
            d.update("tx", ContentValues().apply { put("note", updatedNote) }, "id=?", arrayOf(txId.toString()))
            d.setTransactionSuccessful()
            return true
        } finally { d.endTransaction() }
    }

    /** Divide by amount, distributing any remainder one rial at a time from the first row. */
    fun splitEvenly(total: Long, count: Int): List<Long>? {
        if (total <= 0L || count !in 2..30 || total < count.toLong()) return null
        val base = total / count
        val remainder = (total % count).toInt()
        return List(count) { index -> base + if (index < remainder) 1L else 0L }
    }

    /** Percentages are integer basis points (10000 = 100.00%); last row absorbs rounding. */
    fun splitByBasisPoints(total: Long, basisPoints: List<Int>): List<Long>? {
        if (total <= 0L || basisPoints.size !in 2..30 ||
            basisPoints.any { it <= 0 || it > 10000 } ||
            basisPoints.sumOf { it.toLong() } != 10000L) return null
        val out = ArrayList<Long>(basisPoints.size)
        var used = 0L
        basisPoints.dropLast(1).forEach { bp ->
            val amount = (total / 10000L) * bp.toLong() +
                ((total % 10000L) * bp.toLong()) / 10000L
            if (amount <= 0L || Long.MAX_VALUE - used < amount) return null
            out.add(amount)
            used += amount
        }
        val last = total - used
        if (last <= 0L) return null
        out.add(last)
        return out
    }

    @Synchronized
    fun setSplit(c: Context, txId: Long, parts: List<NewSplitPart>): Boolean {
        ensure(c)
        if (parts.size !in 2..30 || parts.any { it.amount <= 0L }) return false
        val d = db(c)
        d.beginTransaction()
        try {
            // Read and validate the parent and all category references inside the
            // same write transaction as replacement, preventing stale amount/category
            // checks from racing with another edit.
            val tx = d.rawQuery(
                "SELECT amount,type,group_id FROM tx WHERE id=? AND status='saved'",
                arrayOf(txId.toString())
            ).use { cur ->
                if (!cur.moveToFirst()) null else Triple(cur.getLong(0), cur.getString(1),
                    if (cur.isNull(2)) null else cur.getLong(2))
            } ?: return false
            if (tx.second !in listOf("in", "out") || tx.third != null ||
                !isValidSplitAmountTotal(tx.first, parts.map { it.amount })) return false

            val expectedKind = if (tx.second == "in") "income" else "expense"
            for (part in parts) {
                val validSql = "SELECT 1 FROM tx_categories p WHERE p.id=? AND p.parent_id IS NULL AND p.archived=0 AND p.kind=?" +
                    if (part.subcategoryId == null) "" else " AND EXISTS(SELECT 1 FROM tx_categories s WHERE s.id=? AND s.parent_id=p.id AND s.archived=0)"
                val validArgs = if (part.subcategoryId == null) arrayOf(part.categoryId.toString(), expectedKind)
                    else arrayOf(part.categoryId.toString(), expectedKind, part.subcategoryId.toString())
                val valid = d.rawQuery(validSql, validArgs).use { it.moveToFirst() }
                if (!valid) return false
            }

            d.delete("tx_split_parts", "tx_id=?", arrayOf(txId.toString()))
            parts.forEachIndexed { index, part ->
                val cv = ContentValues().apply {
                    put("tx_id", txId); put("amount", part.amount); put("category_id", part.categoryId)
                    if (part.subcategoryId == null) putNull("subcategory_id") else put("subcategory_id", part.subcategoryId)
                    put("note", part.note.trim().replace("·", " ")); put("sort_order", index)
                }
                d.insertOrThrow("tx_split_parts", null, cv)
            }
            // Keep the transaction's previous single-category metadata intact.
            // It is ignored while split parts exist, and restores the original
            // category/subcategory if the user later removes the split.
            d.setTransactionSuccessful()
            return true
        } finally {
            d.endTransaction()
        }
    }

    private fun normalizeSuggestionText(value: String): String =
        value.lowercase().replace("ي", "ی").replace("ك", "ک")
            .replace(Regex("[^\\p{L}\\p{N}]"), "")

    @Synchronized
    fun suggestCategory(c: Context, tx: Tx): CategorySuggestion? {
        ensure(c)
        val d = db(c)
        val title = ReportCalc.titleOf(tx)
        val normalizedTitle = normalizeSuggestionText(title)
        if (normalizedTitle.isNotBlank()) {
            d.rawQuery(
                "SELECT t.note,m.category_id,m.subcategory_id,p.name,s.name FROM tx t " +
                    "JOIN tx_meta m ON m.tx_id=t.id " +
                    "JOIN tx_categories p ON p.id=m.category_id AND p.parent_id IS NULL AND p.archived=0 " +
                    "LEFT JOIN tx_categories s ON s.id=m.subcategory_id AND s.parent_id=p.id AND s.archived=0 " +
                    "WHERE t.id<>? AND t.status='saved' AND t.type=? AND m.category_id IS NOT NULL " +
                    "AND (m.subcategory_id IS NULL OR s.id IS NOT NULL) " +
                    "AND NOT EXISTS(SELECT 1 FROM tx_split_parts sp WHERE sp.tx_id=t.id) " +
                    "ORDER BY t.ts DESC LIMIT 120",
                arrayOf(tx.id.toString(), tx.type)
            ).use { cur ->
                while (cur.moveToNext()) {
                    val previousTitle = normalizeSuggestionText(ReportCalc.titleOf(
                        tx.copy(note = cur.getString(0).orEmpty())
                    ))
                    if (previousTitle == normalizedTitle) {
                        val categoryId = cur.getLong(1)
                        val subId = if (cur.isNull(2)) null else cur.getLong(2)
                        return CategorySuggestion(
                            categoryId, cur.getString(3), subId,
                            if (cur.isNull(4)) null else cur.getString(4),
                            0.96f, "بر اساس دسته‌بندی تراکنش مشابه"
                        )
                    }
                }
            }
        }

        val text = normalizeSuggestionText(tx.raw + " " + tx.note)
        val hints = if (tx.type == "in") listOf(
            "حقوق" to "حقوق", "واریز حقوق" to "حقوق", "هدیه" to "هدیه",
            "جایزه" to "هدیه", "بازگشت وجه" to "سایر درآمدها"
        ) else listOf(
            "رستوران" to "خوراکی", "کافه" to "خوراکی", "سوپرمارکت" to "خوراکی",
            "اسنپفود" to "خوراکی", "تاکسی" to "حمل‌ونقل", "اسنپ" to "حمل‌ونقل",
            "تپسی" to "حمل‌ونقل", "بنزین" to "حمل‌ونقل", "داروخانه" to "سلامت",
            "درمانگاه" to "سلامت", "بیمارستان" to "سلامت", "قبض" to "قبض",
            "اینترنت" to "قبض", "دیجی کالا" to "خرید", "پوشاک" to "پوشاک"
        )
        val matched = hints.firstOrNull { (keyword, _) -> text.contains(normalizeSuggestionText(keyword)) }
            ?: return null
        val kind = if (tx.type == "in") "income" else "expense"
        val categoryId = d.rawQuery(
            "SELECT id,name FROM tx_categories WHERE name=? COLLATE NOCASE AND parent_id IS NULL AND kind=? AND archived=0 LIMIT 1",
            arrayOf(matched.second, kind)
        ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        return CategorySuggestion(categoryId, matched.second, null, null, 0.72f, "بر اساس متن تراکنش")
    }

    @Synchronized
    fun splitTransactionIds(c: Context, txIds: Collection<Long>): Set<Long> {
        val ids = txIds.filter { it > 0L }.distinct()
        if (ids.isEmpty()) return emptySet()
        val out = LinkedHashSet<Long>()
        for (batch in ids.chunked(800)) {
            val marks = batch.joinToString(",") { "?" }
            db(c).rawQuery(
                "SELECT DISTINCT tx_id FROM tx_split_parts WHERE tx_id IN ($marks)",
                batch.map { it.toString() }.toTypedArray()
            ).use { cur -> while (cur.moveToNext()) out.add(cur.getLong(0)) }
        }
        return out
    }

    @Synchronized
    fun splitParts(c: Context, txIds: Collection<Long>): Map<Long, List<ReportSplitPart>> {
        ensure(c)
        val ids = txIds.filter { it > 0L }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val out = LinkedHashMap<Long, MutableList<ReportSplitPart>>()
        for (batch in ids.chunked(800)) {
            val marks = batch.joinToString(",") { "?" }
            db(c).rawQuery(
                "SELECT p.tx_id,p.amount,c.name,s.name,p.note FROM tx_split_parts p " +
                    "JOIN tx_categories c ON c.id=p.category_id " +
                    "LEFT JOIN tx_categories s ON s.id=p.subcategory_id AND s.parent_id=c.id " +
                    "WHERE p.tx_id IN ($marks) ORDER BY p.tx_id,p.sort_order,p.id",
                batch.map { it.toString() }.toTypedArray()
            ).use { cur ->
                while (cur.moveToNext()) out.getOrPut(cur.getLong(0)) { ArrayList() }.add(
                    ReportSplitPart(cur.getLong(1), cur.getString(2), if (cur.isNull(3)) null else cur.getString(3), cur.getString(4).orEmpty())
                )
            }
        }
        return out
    }

    @Synchronized
    fun splitPartsForTransaction(c: Context, txId: Long): List<TransactionSplitPart> {
        ensure(c)
        val out = ArrayList<TransactionSplitPart>()
        db(c).rawQuery(
            "SELECT p.id,p.tx_id,p.amount,p.category_id,c.name,p.subcategory_id,s.name,p.note,p.sort_order " +
                "FROM tx_split_parts p JOIN tx_categories c ON c.id=p.category_id " +
                "LEFT JOIN tx_categories s ON s.id=p.subcategory_id AND s.parent_id=c.id WHERE p.tx_id=? ORDER BY p.sort_order,p.id",
            arrayOf(txId.toString())
        ).use { cur ->
            while (cur.moveToNext()) out.add(TransactionSplitPart(
                cur.getLong(0), cur.getLong(1), cur.getLong(2), cur.getLong(3), cur.getString(4),
                if (cur.isNull(5)) null else cur.getLong(5), if (cur.isNull(6)) null else cur.getString(6),
                cur.getString(7), cur.getInt(8)
            ))
        }
        return out
    }

    @Synchronized
    fun removeSplit(c: Context, txId: Long): Boolean {
        ensure(c)
        return db(c).delete("tx_split_parts", "tx_id=?", arrayOf(txId.toString())) > 0
    }

    data class NewSplitPart(
        val amount: Long,
        val categoryId: Long,
        val subcategoryId: Long? = null,
        val note: String = ""
    )
}
