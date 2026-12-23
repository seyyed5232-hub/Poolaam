package app.pool.money

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Full-database backup. All financial records and their supporting metadata live
 * in pool.db, so a consistent SQLite snapshot is safer than rebuilding rows.
 */
internal object DatabaseBackup {
    private const val DATABASE_NAME = "pool.db"
    private const val PENDING_NAME = "poolaam_restore.pending"

    fun writeBackup(context: Context, uri: Uri) {
        val app = context.applicationContext
        ExtraDb.ensure(app)
        TransactionCategoryRepo.ensure(app)

        val database = Db.get(app).writableDatabase
        // WAL is not enabled by this app today, but checkpoint it if a future
        // version enables WAL before taking a single-file snapshot.
        val mode = database.rawQuery("PRAGMA journal_mode", null).use {
            if (it.moveToFirst()) it.getString(0) else "delete"
        }
        if (mode.equals("wal", ignoreCase = true)) {
            val checkpoint = database.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use {
                if (it.moveToFirst()) it.getInt(0) else 1
            }
            if (checkpoint != 0) throw IOException("Database checkpoint is busy")
        }

        val source = app.getDatabasePath(DATABASE_NAME)
        if (!source.isFile || source.length() <= 0L) throw IOException("Database file is missing")

        val output = app.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Cannot open backup destination")
        output.use { out ->
            // The exclusive transaction prevents writes while the database file
            // is copied, including writes arriving from the SMS receiver.
            database.beginTransaction()
            try {
                FileInputStream(source).use { input -> input.copyTo(out) }
                out.flush()
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
    }

    fun stageRestore(context: Context, uri: Uri) {
        val app = context.applicationContext
        val pending = File(app.filesDir, PENDING_NAME)
        val temporary = File(app.filesDir, "$PENDING_NAME.tmp")
        temporary.delete()
        try {
            val input = app.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open selected backup")
            input.use { source ->
                FileOutputStream(temporary).use { target ->
                    source.copyTo(target)
                    target.fd.sync()
                }
            }
            validateDatabase(temporary)
            if (pending.exists() && !pending.delete()) throw IOException("Cannot replace pending restore")
            if (!temporary.renameTo(pending)) {
                temporary.copyTo(pending, overwrite = true)
                temporary.delete()
            }
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    /**
     * Called by Db.get() before SQLiteOpenHelper is created. Applying a staged
     * restore only on the next process start avoids replacing a live database.
     */
    fun applyPendingRestore(context: Context) {
        val app = context.applicationContext
        val pending = File(app.filesDir, PENDING_NAME)
        if (!pending.isFile) return
        try {
            validateDatabase(pending)
            val target = app.getDatabasePath(DATABASE_NAME)
            target.parentFile?.let { if (!it.exists() && !it.mkdirs()) throw IOException("Cannot create database directory") }
            val installing = File(target.parentFile, "$DATABASE_NAME.installing")
            val rollback = File(target.parentFile, "$DATABASE_NAME.rollback")
            installing.delete()
            rollback.delete()
            pending.copyTo(installing, overwrite = true)

            if (target.exists() && !target.renameTo(rollback)) {
                throw IOException("Cannot preserve current database")
            }
            deleteSidecars(target)
            if (!installing.renameTo(target)) {
                if (rollback.exists()) rollback.renameTo(target)
                throw IOException("Cannot install restored database")
            }

            try {
                validateDatabase(target)
            } catch (error: Exception) {
                target.delete()
                if (rollback.exists()) rollback.renameTo(target)
                throw error
            }
            rollback.delete()
            deleteSidecars(target)
            pending.delete()
        } catch (_: Exception) {
            // Keep the staged file for diagnosis/retry; never delete the live
            // database when validation or replacement fails.
        }
    }

    private fun deleteSidecars(database: File) {
        File(database.path + "-wal").delete()
        File(database.path + "-shm").delete()
        File(database.path + "-journal").delete()
    }

    private fun validateDatabase(file: File) {
        if (!file.isFile || file.length() < 100L) throw IOException("Invalid backup file")
        val database = SQLiteDatabase.openDatabase(
            file.absolutePath, null, SQLiteDatabase.OPEN_READONLY
        )
        try {
            val integrity = database.rawQuery("PRAGMA integrity_check", null).use {
                if (it.moveToFirst()) it.getString(0) else ""
            }
            if (!integrity.equals("ok", ignoreCase = true)) throw IOException("Backup integrity check failed")

            val required = setOf(
                "accounts", "tx", "installments", "installment_payments",
                "app_migrations", "tx_meta", "tx_title_rules",
                "tx_categories", "tx_split_parts"
            )
            val found = HashSet<String>()
            database.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table'", null
            ).use { cursor ->
                while (cursor.moveToNext()) found.add(cursor.getString(0))
            }
            if (!found.containsAll(required)) throw IOException("Backup does not contain all Poolaam data")
        } finally {
            database.close()
        }
    }
}
