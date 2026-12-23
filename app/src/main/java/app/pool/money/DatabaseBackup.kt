package app.pool.money

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected, authenticated, full-database backups.
 *
 * The backup is a versioned ZIP payload encrypted with PBKDF2-HMAC-SHA1
 * (310k rounds) + AES-256-GCM. The database is validated both before export
 * and after decrypting the completed destination file.
 */
internal object DatabaseBackup {
    private const val DATABASE_NAME = "pool.db"
    private const val PENDING_NAME = "poolaam_restore.pending"
    private const val PREPARED_NAME = "poolaam_restore.prepared"
    private const val MAGIC = "POOLBK02"
    private const val FORMAT_VERSION = 2
    private const val CURRENT_DB_VERSION = 4
    private const val KDF_ITERATIONS = 310_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val PREFS = "poolaam_backup_restore"
    @Volatile private var startupCleanupDone = false

    private val requiredColumns = linkedMapOf(
        "accounts" to setOf("id", "name", "sender", "hint"),
        "tx" to setOf("id", "account_id", "ts", "type", "amount", "balance", "fee", "group_id", "status", "raw", "note", "sms_key"),
        "app_migrations" to setOf("migration_key", "applied_at"),
        "installments" to setOf("id", "provider", "title", "total_amount", "paid_count", "total_count", "installment_amount", "first_due_ts", "interval_days", "anchor_day", "active", "payment_account", "remind_before", "remind_due", "remind_after", "category_id"),
        "installment_payments" to setOf("id", "installment_id", "provider", "title", "installment_number", "total_count", "amount", "paid_at", "is_legacy"),
        "installment_categories" to setOf("id", "name", "created_at"),
        "budgets" to setOf("ym", "amount"),
        "people" to setOf("id", "name", "amount"),
        "person_entries" to setOf("id", "person_id", "direction", "original_amount", "remaining_amount", "created_at", "due_at", "note"),
        "person_settlements" to setOf("id", "entry_id", "amount", "settled_at", "note", "person_name", "direction", "remaining_after"),
        "assets" to setOf("id", "kind", "amount"),
        "tx_meta" to setOf("tx_id", "category", "title", "memo", "category_id", "subcategory_id"),
        "tx_title_rules" to setOf("account_id", "type", "raw_signature", "title", "updated_at"),
        "tx_categories" to setOf("id", "name", "icon_key", "kind", "parent_id", "sort_order", "archived", "created_at"),
        "tx_split_parts" to setOf("id", "tx_id", "amount", "category_id", "subcategory_id", "note", "sort_order"),
        "tx_category_migrations" to setOf("migration_key")
    )

    data class RestoreResult(val status: String, val oldInstallmentIds: Set<Long> = emptySet())

    fun writeBackup(context: Context, uri: Uri, password: CharArray) {
        requirePassword(password)
        val app = context.applicationContext
        ExtraDb.ensure(app)
        TransactionCategoryRepo.ensure(app)

        val snapshot = File(app.cacheDir, "poolaam_snapshot.tmp")
        val archive = File(app.cacheDir, "poolaam_archive.tmp")
        val verifyArchive = File(app.cacheDir, "poolaam_verify.tmp")
        val verifyDb = File(app.cacheDir, "poolaam_verify.db")
        try {
            createConsistentSnapshot(app, snapshot)
            validateDatabase(snapshot)

            val manifest = Properties().apply {
                setProperty("formatVersion", FORMAT_VERSION.toString())
                setProperty("databaseVersion", readDatabaseVersion(snapshot).toString())
                setProperty("createdAt", System.currentTimeMillis().toString())
                setProperty("databaseSha256", sha256(snapshot))
                setProperty("tables", requiredColumns.keys.joinToString(","))
            }
            ZipOutputStream(BufferedOutputStream(FileOutputStream(archive))).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.properties"))
                manifest.store(zip, "Poolaam encrypted backup")
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(DATABASE_NAME))
                FileInputStream(snapshot).use { it.copyTo(zip) }
                zip.closeEntry()
            }

            val output = app.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("Cannot open backup destination")
            output.use { raw ->
                val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
                val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
                raw.write(MAGIC.toByteArray(Charsets.US_ASCII))
                raw.write(salt)
                raw.write(iv)
                val cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv)
                CipherOutputStream(BufferedOutputStream(raw), cipher).use { encrypted ->
                    FileInputStream(archive).use { it.copyTo(encrypted) }
                }
            }

            // Re-open the exact document the user selected. A successful write
            // alone is not considered a valid backup.
            app.contentResolver.openInputStream(uri)?.use { input ->
                decryptToArchive(input, verifyArchive, password)
            } ?: throw IOException("Cannot verify saved backup")
            extractAndValidate(verifyArchive, verifyDb)
            if (sha256(verifyDb) != sha256(snapshot)) throw IOException("Saved backup verification mismatch")
        } finally {
            snapshot.delete()
            archive.delete()
            verifyArchive.delete()
            verifyDb.delete()
            password.fill('\u0000')
        }
    }

    fun stageRestore(context: Context, uri: Uri, password: CharArray): Boolean {
        val app = context.applicationContext
        val sourceFile = File(app.cacheDir, "poolaam_restore_source.tmp")
        val archive = File(app.cacheDir, "poolaam_restore_archive.tmp")
        val extracted = File(app.cacheDir, "poolaam_restore_db.tmp")
        val prepared = File(app.cacheDir, PREPARED_NAME)
        val preparedMeta = File(app.cacheDir, "$PREPARED_NAME.meta")
        val preparedTmp = File(app.cacheDir, "$PREPARED_NAME.tmp")
        val metaTmp = File(app.cacheDir, "$PREPARED_NAME.meta.tmp")
        try {
            val input = app.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open selected backup")
            input.use { stream ->
                FileOutputStream(sourceFile).use { target ->
                    stream.copyTo(target)
                    target.fd.sync()
                }
            }

            val legacyUnencrypted = !hasHeader(sourceFile, MAGIC.toByteArray(Charsets.US_ASCII))
            val manifest = if (legacyUnencrypted) {
                if (!hasHeader(sourceFile, "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))) {
                    throw IOException("Unsupported backup format")
                }
                sourceFile.copyTo(extracted, overwrite = true)
                validateDatabase(extracted)
                val version = readDatabaseVersion(extracted)
                if (version !in 1..CURRENT_DB_VERSION) throw IOException("Unsupported legacy database version")
                Properties().apply {
                    setProperty("formatVersion", FORMAT_VERSION.toString())
                    setProperty("databaseVersion", version.toString())
                    setProperty("createdAt", "legacy-unencrypted")
                    setProperty("databaseSha256", sha256(extracted))
                    setProperty("tables", requiredColumns.keys.joinToString(","))
                }
            } else {
                requirePassword(password)
                FileInputStream(sourceFile).use { decryptToArchive(it, archive, password) }
                extractAndValidate(archive, extracted)
            }

            val dbVersion = manifest.getProperty("databaseVersion")?.toIntOrNull()
                ?: throw IOException("Backup database version is missing")
            if (dbVersion > CURRENT_DB_VERSION) throw IOException("Backup was created by a newer app version")

            FileInputStream(extracted).use { source ->
                FileOutputStream(preparedTmp).use { target ->
                    source.copyTo(target)
                    target.fd.sync()
                }
            }
            val metadata = Properties().apply {
                setProperty("formatVersion", FORMAT_VERSION.toString())
                setProperty("databaseVersion", dbVersion.toString())
                setProperty("databaseSha256", sha256(preparedTmp))
            }
            FileOutputStream(metaTmp).use { output ->
                metadata.store(output, "Validated pending restore")
                output.fd.sync()
            }
            validateDatabase(preparedTmp)

            prepared.delete()
            preparedMeta.delete()
            if (!preparedTmp.renameTo(prepared)) throw IOException("Cannot stage restore database")
            if (!metaTmp.renameTo(preparedMeta)) {
                prepared.delete()
                throw IOException("Cannot stage restore metadata")
            }
            return legacyUnencrypted
        } finally {
            sourceFile.delete()
            archive.delete()
            extracted.delete()
            preparedTmp.delete()
            metaTmp.delete()
            password.fill('\u0000')
        }
    }

    private fun hasHeader(file: File, header: ByteArray): Boolean {
        if (!file.isFile || file.length() < header.size) return false
        val actual = ByteArray(header.size)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < actual.size) {
                val count = input.read(actual, offset, actual.size - offset)
                if (count < 0) return false
                offset += count
            }
        }
        return actual.contentEquals(header)
    }

    fun commitPreparedRestore(context: Context) {
        val prepared = File(context.cacheDir, PREPARED_NAME)
        val preparedMeta = File(context.cacheDir, "$PREPARED_NAME.meta")
        val pending = File(context.filesDir, PENDING_NAME)
        val pendingMeta = File(context.filesDir, "$PENDING_NAME.meta")
        if (!prepared.isFile || !preparedMeta.isFile) throw IOException("Validated restore is missing")
        val metadata = Properties()
        FileInputStream(preparedMeta).use { metadata.load(it) }
        if (metadata.getProperty("formatVersion")?.toIntOrNull() != FORMAT_VERSION) {
            throw IOException("Unsupported prepared restore format")
        }
        val expectedHash = metadata.getProperty("databaseSha256")
            ?: throw IOException("Restore checksum is missing")
        if (sha256(prepared) != expectedHash) throw IOException("Prepared restore checksum mismatch")
        validateDatabase(prepared)
        if (metadata.getProperty("databaseVersion")?.toIntOrNull() != readDatabaseVersion(prepared)) {
            throw IOException("Prepared restore database version mismatch")
        }
        pending.delete()
        pendingMeta.delete()
        if (!prepared.renameTo(pending)) throw IOException("Cannot activate restore")
        if (!preparedMeta.renameTo(pendingMeta)) {
            pending.delete()
            throw IOException("Cannot activate restore metadata")
        }
    }

    fun clearAbandonedPreparedRestore(context: Context) {
        if (startupCleanupDone) return
        startupCleanupDone = true
        listOf(
            PREPARED_NAME, "$PREPARED_NAME.meta", "$PREPARED_NAME.tmp", "$PREPARED_NAME.meta.tmp",
            "poolaam_snapshot.tmp", "poolaam_archive.tmp", "poolaam_verify.tmp", "poolaam_verify.db",
            "poolaam_restore_archive.tmp", "poolaam_restore_db.tmp", "poolaam_restore_source.tmp"
        ).forEach { File(context.cacheDir, it).delete() }
    }

    fun cancelPendingRestore(context: Context) {
        listOf(PENDING_NAME, "$PENDING_NAME.meta", "$PENDING_NAME.tmp", "$PENDING_NAME.meta.tmp")
            .forEach { File(context.filesDir, it).delete() }
        listOf(PREPARED_NAME, "$PREPARED_NAME.meta", "$PREPARED_NAME.tmp", "$PREPARED_NAME.meta.tmp")
            .forEach { File(context.cacheDir, it).delete() }
    }

    /**
     * Called before SQLiteOpenHelper is constructed. Interrupted replacements
     * are recovered first; every failure is recorded and the old DB is restored.
     */
    fun applyPendingRestore(context: Context) {
        val app = context.applicationContext
        val target = app.getDatabasePath(DATABASE_NAME)
        val pending = File(app.filesDir, PENDING_NAME)
        val pendingMeta = File(app.filesDir, "$PENDING_NAME.meta")
        val installing = File(target.parentFile, "$DATABASE_NAME.installing")
        val rollback = File(target.parentFile, "$DATABASE_NAME.rollback")
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var hadOriginalDatabase = target.exists()

        try {
            recoverInterruptedReplacement(target, rollback)
            hadOriginalDatabase = target.exists()
            if (!pending.isFile) {
                installing.delete()
                pendingMeta.delete()
                if (prefs.getString("restore_status", null) == "in_progress") {
                    val previousIds = prefs.getString("restore_old_ids", "").orEmpty()
                    if (target.isFile && runCatching { validateDatabase(target) }.isSuccess) {
                        prefs.edit().putString("restore_status", "success")
                            .putString("restore_old_ids", previousIds).commit()
                    } else {
                        prefs.edit().putString("restore_status", "failed").commit()
                    }
                }
                return
            }
            if (!pendingMeta.isFile) throw IOException("Restore metadata is missing")
            val metadata = Properties()
            FileInputStream(pendingMeta).use { metadata.load(it) }
            if (metadata.getProperty("formatVersion")?.toIntOrNull() != FORMAT_VERSION) {
                throw IOException("Unsupported staged restore format")
            }
            val expectedHash = metadata.getProperty("databaseSha256")
                ?: throw IOException("Restore checksum is missing")
            if (sha256(pending) != expectedHash) throw IOException("Staged restore checksum mismatch")
            validateDatabase(pending)
            if (metadata.getProperty("databaseVersion")?.toIntOrNull() != readDatabaseVersion(pending)) {
                throw IOException("Staged restore database version mismatch")
            }

            val priorStatus = prefs.getString("restore_status", null)
            if (priorStatus == "in_progress" && target.isFile && sha256(target) == expectedHash) {
                try {
                    validateDatabase(target)
                    val previousIds = prefs.getString("restore_old_ids", "").orEmpty()
                    pending.delete()
                    pendingMeta.delete()
                    prefs.edit().putString("restore_status", "success")
                        .putString("restore_old_ids", previousIds).commit()
                    return
                } catch (_: Exception) {
                    target.delete()
                    deleteSidecars(target)
                    hadOriginalDatabase = false
                }
            }

            checkpointDatabase(target)
            val oldIds = if (priorStatus == "in_progress") {
                prefs.getString("restore_old_ids", "").orEmpty()
                    .split(",").mapNotNull { it.toLongOrNull() }.filter { it > 0L }.toSet()
            } else runCatching { readInstallmentIds(target) }.getOrDefault(emptySet())
            prefs.edit().putString("restore_status", "in_progress")
                .putString("restore_old_ids", oldIds.joinToString(",")).commit()
            target.parentFile?.let {
                if (!it.exists() && !it.mkdirs()) throw IOException("Cannot create database directory")
            }
            installing.delete()
            FileInputStream(pending).use { source ->
                FileOutputStream(installing).use { output ->
                    source.copyTo(output)
                    output.fd.sync()
                }
            }
            if (sha256(installing) != expectedHash) throw IOException("Restore copy checksum mismatch")
            validateDatabase(installing)

            if (target.exists() && !target.renameTo(rollback)) {
                throw IOException("Cannot preserve current database")
            }
            deleteSidecars(target)
            if (!installing.renameTo(target)) throw IOException("Cannot install restored database")
            if (sha256(target) != expectedHash) throw IOException("Installed database checksum mismatch")
            validateDatabase(target)

            rollback.delete()
            deleteSidecars(target)
            pending.delete()
            pendingMeta.delete()
            prefs.edit()
                .putString("restore_status", "success")
                .putString("restore_old_ids", oldIds.joinToString(","))
                .commit()
        } catch (error: Exception) {
            // If installation began, always prefer the old known-good database.
            if (rollback.exists()) {
                target.delete()
                rollback.renameTo(target)
            } else if (!hadOriginalDatabase) {
                target.delete()
            }
            installing.delete()
            deleteSidecars(target)
            pending.delete()
            pendingMeta.delete()
            prefs.edit()
                .putString("restore_status", "failed")
                .remove("restore_old_ids")
                .commit()
        } finally {
            // Never leave an orphan rollback as the only copy without attempting recovery.
            if (!target.exists() && rollback.exists()) rollback.renameTo(target)
        }
    }

    fun consumeRestoreResult(context: Context): RestoreResult? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val status = prefs.getString("restore_status", null) ?: return null
        val ids = prefs.getString("restore_old_ids", "").orEmpty()
            .split(",").mapNotNull { it.toLongOrNull() }.filter { it > 0L }.toSet()
        prefs.edit().remove("restore_status").remove("restore_old_ids").apply()
        return RestoreResult(status, ids)
    }

    private fun createConsistentSnapshot(context: Context, destination: File) {
        val database = Db.get(context).writableDatabase
        val journalMode = database.rawQuery("PRAGMA journal_mode", null).use {
            if (it.moveToFirst()) it.getString(0) else "delete"
        }
        if (journalMode.equals("wal", true)) {
            throw IOException("Database uses WAL mode; backup is paused to avoid an incomplete snapshot")
        }

        val source = context.getDatabasePath(DATABASE_NAME)
        if (!source.isFile || source.length() <= 0L) throw IOException("Database file is missing")
        destination.delete()
        database.beginTransaction()
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    private fun decryptToArchive(input: java.io.InputStream, archive: File, password: CharArray) {
        val data = DataInputStream(BufferedInputStream(input))
        val magic = ByteArray(MAGIC.length)
        data.readFully(magic)
        if (!magic.contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))) {
            throw IOException("Unsupported or unencrypted backup file")
        }
        val salt = ByteArray(SALT_BYTES)
        data.readFully(salt)
        val iv = ByteArray(IV_BYTES)
        data.readFully(iv)
        val cipher = cipher(Cipher.DECRYPT_MODE, password, salt, iv)
        archive.delete()
        try {
            CipherInputStream(data, cipher).use { decrypted ->
                FileOutputStream(archive).use { output ->
                    decrypted.copyTo(output)
                    output.fd.sync()
                }
            }
        } catch (error: Exception) {
            archive.delete()
            throw IOException("Wrong password or damaged backup file", error)
        }
    }

    private fun extractAndValidate(archive: File, databaseFile: File): Properties {
        val manifest = Properties()
        var databaseFound = false
        var manifestFound = false
        databaseFile.delete()
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when (entry.name) {
                    "manifest.properties" -> {
                        if (manifestFound) throw IOException("Duplicate backup manifest")
                        manifest.load(zip)
                        manifestFound = true
                    }
                    DATABASE_NAME -> {
                        if (databaseFound) throw IOException("Duplicate database in backup")
                        FileOutputStream(databaseFile).use { output ->
                            zip.copyTo(output)
                            output.fd.sync()
                        }
                        databaseFound = true
                    }
                    else -> throw IOException("Unexpected entry in backup")
                }
                zip.closeEntry()
            }
        }
        if (!manifestFound || !databaseFound) throw IOException("Backup contents are incomplete")
        if (manifest.getProperty("formatVersion")?.toIntOrNull() != FORMAT_VERSION) {
            throw IOException("Unsupported backup format")
        }
        val dbVersion = manifest.getProperty("databaseVersion")?.toIntOrNull()
            ?: throw IOException("Missing database version")
        if (dbVersion !in 1..CURRENT_DB_VERSION) throw IOException("Unsupported database version")
        if (readDatabaseVersion(databaseFile) != dbVersion) throw IOException("Database version does not match manifest")
        val declaredTables = manifest.getProperty("tables")?.split(",")?.toSet()
            ?: throw IOException("Backup table manifest is missing")
        if (declaredTables != requiredColumns.keys) throw IOException("Backup table manifest is incomplete")
        val expectedHash = manifest.getProperty("databaseSha256")
            ?: throw IOException("Missing database checksum")
        if (sha256(databaseFile) != expectedHash) throw IOException("Database checksum mismatch")
        validateDatabase(databaseFile)
        return manifest
    }

    private fun validateDatabase(file: File): Boolean {
        if (!file.isFile || file.length() < 100L) throw IOException("Invalid database file")
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val integrity = database.rawQuery("PRAGMA integrity_check", null).use {
                if (it.moveToFirst()) it.getString(0) else ""
            }
            if (!integrity.equals("ok", true)) throw IOException("SQLite integrity check failed")

            val foundTables = HashSet<String>()
            database.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
                while (cursor.moveToNext()) foundTables.add(cursor.getString(0))
            }
            for ((table, columns) in requiredColumns) {
                if (table !in foundTables) throw IOException("Backup is missing table: $table")
                val foundColumns = HashSet<String>()
                database.rawQuery("PRAGMA table_info(`$table`)", null).use { cursor ->
                    while (cursor.moveToNext()) foundColumns.add(cursor.getString(1))
                }
                if (!foundColumns.containsAll(columns)) throw IOException("Backup table is incomplete: $table")
            }
            if (database.version > CURRENT_DB_VERSION) throw IOException("Database requires a newer app version")
            return true
        } finally {
            database.close()
        }
    }

    private fun readDatabaseVersion(file: File): Int {
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return try { database.version } finally { database.close() }
    }

    private fun checkpointDatabase(file: File) {
        if (!file.isFile) return
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val mode = database.rawQuery("PRAGMA journal_mode", null).use {
                if (it.moveToFirst()) it.getString(0) else "delete"
            }
            if (mode.equals("wal", true)) {
                val result = database.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use {
                    if (it.moveToFirst()) it.getInt(0) else 1
                }
                if (result != 0) throw IOException("Current database is busy; cannot safely replace it")
            }
        } finally {
            database.close()
        }
    }

    private fun readInstallmentIds(databaseFile: File): Set<Long> {
        if (!databaseFile.isFile) return emptySet()
        val database = SQLiteDatabase.openDatabase(databaseFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            val result = LinkedHashSet<Long>()
            database.rawQuery("SELECT id FROM installments", null).use {
                while (it.moveToNext()) result.add(it.getLong(0))
            }
            result
        } finally {
            database.close()
        }
    }

    private fun recoverInterruptedReplacement(target: File, rollback: File) {
        if (!rollback.exists()) return
        if (!target.exists()) {
            if (!rollback.renameTo(target)) throw IOException("Cannot recover previous database")
            return
        }
        try {
            validateDatabase(target)
            rollback.delete()
        } catch (_: Exception) {
            target.delete()
            if (!rollback.renameTo(target)) throw IOException("Cannot restore previous database")
        }
    }

    private fun deleteSidecars(database: File) {
        File(database.path + "-wal").delete()
        File(database.path + "-shm").delete()
        File(database.path + "-journal").delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, KDF_ITERATIONS, KEY_BITS)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun requirePassword(password: CharArray) {
        if (password.size < 8) throw IllegalArgumentException("Backup password must contain at least 8 characters")
    }
}
