package app.pool.money

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object AutomaticBackup {
    private const val PREFS = "poolaam_automatic_backup"
    private const val PERIODIC_NAME = "poolaam_daily_backup"
    private const val IMMEDIATE_NAME = "poolaam_backup_now"
    private const val KEEP_COUNT = 7

    fun ensureScheduled(context: Context) {
        val app = context.applicationContext
        if (!app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)) return
        val periodic = PeriodicWorkRequestBuilder<AutomaticBackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, periodic)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong("last_local_success", 0L)
        if (last == 0L || System.currentTimeMillis() - last >= TimeUnit.HOURS.toMillis(24)) {
            val immediate = OneTimeWorkRequestBuilder<AutomaticBackupWorker>().build()
            WorkManager.getInstance(app).enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.KEEP, immediate)
        }
    }

    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<AutomaticBackupWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun saveDriveFolder(context: Context, uri: Uri, flags: Int) {
        val app = context.applicationContext
        val access = flags and (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        app.contentResolver.takePersistableUriPermission(uri, access)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("drive_tree_uri", uri.toString())
            .putString("drive_state", "connected")
            .apply()
        ensureScheduled(app)
        runNow(app)
    }

    fun disconnectDrive(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("drive_tree_uri", null)?.let { raw ->
            runCatching {
                val uri = Uri.parse(raw)
                app.contentResolver.releasePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        prefs.edit().remove("drive_tree_uri").putString("drive_state", "not_connected").apply()
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        if (enabled) ensureScheduled(app)
        else WorkManager.getInstance(app).cancelUniqueWork(PERIODIC_NAME)
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)

    fun driveConnected(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("drive_tree_uri", null).isNullOrBlank()

    fun status(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val local = prefs.getLong("last_local_success", 0L)
        val cloud = prefs.getLong("last_drive_success", 0L)
        val localText = if (local > 0L) "محلی: " + Date(local).toString() else "محلی: هنوز انجام نشده"
        val cloudText = if (cloud > 0L) "ابری: " + Date(cloud).toString() else
            "ابری: " + if (driveConnected(context)) prefs.getString("drive_message", "هنوز انجام نشده") else "پوشه متصل نیست"
        return "$localText\n$cloudText"
    }

    fun latestLocalBackup(context: Context): File? =
        backupDirectory(context).listFiles()?.filter { it.isFile && it.name.startsWith("Poolaam_auto_") && it.name.endsWith(".db") }
            ?.maxByOrNull { it.lastModified() }

    private fun backupDirectory(context: Context): File =
        File(context.filesDir, "automatic_backups").apply { if (!exists()) mkdirs() }

    internal fun perform(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", true)) return

        val working = File(app.cacheDir, "poolaam_automatic_working.db")
        try {
            DatabaseBackup.writeBackupFile(app, working)
            val hash = sha256(working)
            val existing = latestLocalBackup(app)
            val localFile = if (existing != null && sha256(existing) == hash) existing else {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val target = File(backupDirectory(app), "Poolaam_auto_${stamp}_${hash.take(16)}.db")
                FileInputStream(working).use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output); output.fd.sync() }
                }
                pruneLocal(app)
                target
            }
            if (!localFile.isFile || sha256(localFile) != hash) throw java.io.IOException("Local backup verification failed")
            prefs.edit().putLong("last_local_success", System.currentTimeMillis()).putString("local_message", "success").apply()

            val treeRaw = prefs.getString("drive_tree_uri", null)
            if (treeRaw.isNullOrBlank()) {
                prefs.edit().putString("drive_message", "پوشه Google Drive متصل نیست").apply()
            } else {
                try {
                    uploadDriveCopy(app, Uri.parse(treeRaw), working, hash)
                    prefs.edit().putLong("last_drive_success", System.currentTimeMillis())
                        .putString("drive_message", "success").apply()
                } catch (error: Exception) {
                    prefs.edit().putString("drive_message", "ناموفق: ${error.message ?: "خطای دسترسی یا شبکه"}").apply()
                }
            }
        } finally {
            working.delete()
        }
    }

    private fun uploadDriveCopy(context: Context, tree: Uri, source: File, hash: String) {
        val resolver = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val existing = ArrayList<Pair<Uri, Long>>()
        resolver.query(children, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                if (name.startsWith("Poolaam_auto_") && name.endsWith(".db")) {
                    val id = cursor.getString(idCol)
                    existing.add(DocumentsContract.buildDocumentUriUsingTree(tree, id) to
                        if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L)
                }
            }
        } ?: throw java.io.IOException("نمی‌توان پوشه Google Drive را خواند")

        val fileName = "Poolaam_auto_${hash.take(24)}.db"
        val alreadyThere = existing.any { pair ->
            val uri = pair.first
            val name = queryName(context, uri)
            name == fileName
        }
        if (!alreadyThere) {
            val created = DocumentsContract.createDocument(resolver, parent, "application/vnd.sqlite3", fileName)
                ?: throw java.io.IOException("نمی‌توان فایل را در پوشه ابری ساخت")
            try {
                resolver.openOutputStream(created, "wt")?.use { output ->
                    FileInputStream(source).use { it.copyTo(output) }
                    output.flush()
                } ?: throw java.io.IOException("نوشتن در Google Drive ممکن نشد")
                val verify = File(context.cacheDir, "poolaam_drive_verify.tmp")
                try {
                    resolver.openInputStream(created)?.use { input ->
                        FileOutputStream(verify).use { target -> input.copyTo(target); target.fd.sync() }
                    } ?: throw java.io.IOException("بررسی فایل ابری ممکن نشد")
                    if (sha256(verify) != hash) throw java.io.IOException("نسخه ابری با فایل اصلی مطابقت ندارد")
                } finally { verify.delete() }
            } catch (error: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, created) }
                throw error
            }
        }

        val current = ArrayList<Pair<Uri, Long>>()
        resolver.query(children, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                if (name.startsWith("Poolaam_auto_") && name.endsWith(".db")) {
                    current.add(DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(idCol)) to
                        if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L)
                }
            }
        }
        current.sortedByDescending { it.second }.drop(KEEP_COUNT).forEach { (uri, _) ->
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        }
    }

    private fun queryName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun pruneLocal(context: Context) {
        backupDirectory(context).listFiles()?.filter { it.isFile && it.name.startsWith("Poolaam_auto_") && it.name.endsWith(".db") }
            ?.sortedByDescending { it.lastModified() }?.drop(KEEP_COUNT)?.forEach { it.delete() }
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
}

class AutomaticBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        AutomaticBackup.perform(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
