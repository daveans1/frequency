package com.daveans.frequency

import android.app.Application
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.DocumentsContract
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.feature.settings.AutoBackupState
import com.daveans.frequency.feature.settings.BackupActions
import com.daveans.frequency.feature.settings.RestoreOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/**
 * The backup file: one zip with the database and the settings, written through Android's file
 * picker so it can go to the phone, an SD card or a cloud app. It never holds a sign-in.
 * Restoring a backup replaces the library and settings and restarts the app. The weekly backup
 * writes the same file to a folder the person picked, replacing the week before's.
 */
class BackupManager(
    private val app: Application,
    private val container: AppContainer,
) : BackupActions {

    override suspend fun backup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        // Built on the phone first, then copied, so a slow or failing folder never gets half a file.
        val staged = File(app.cacheDir, "backup-staging.zip")
        runCatching {
            writeZip(staged)
            app.contentResolver.openOutputStream(uri, "wt")!!.use { out -> staged.inputStream().use { it.copyTo(out) } }
            true
        }.getOrDefault(false).also { staged.delete() }
    }

    private suspend fun writeZip(target: File) {
        val db = container.database
        // Fold the write-ahead log into the main file so the copy is complete.
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val dbFile = app.getDatabasePath(FrequencyDatabase.FILE_NAME)
        val settings = container.settingsRepository.exportJson()
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write("""{"app":"frequency","format":1,"createdAt":${System.currentTimeMillis()}}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DB_ENTRY))
            dbFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(SETTINGS_ENTRY))
            zip.write(settings.toByteArray())
            zip.closeEntry()
        }
    }

    // ---- the weekly backup ----

    /** Where the weekly backup goes. Kept apart from the settings: a folder grant belongs to this phone. */
    private val prefs = app.getSharedPreferences("auto-backup", Context.MODE_PRIVATE)

    private val _autoBackup = MutableStateFlow(readAutoState())
    override val autoBackup: StateFlow<AutoBackupState> = _autoBackup.asStateFlow()

    private fun readAutoState() = AutoBackupState(
        folderName = prefs.getString(KEY_FOLDER_NAME, null)?.takeIf { prefs.getString(KEY_TREE, null) != null },
        lastAt = prefs.getLong(KEY_LAST_AT, 0L).takeIf { it > 0 },
        lastFailed = prefs.getBoolean(KEY_LAST_FAILED, false),
    )

    override suspend fun setAutoBackupFolder(tree: Uri?): Boolean = withContext(Dispatchers.IO) {
        val resolver = app.contentResolver
        prefs.getString(KEY_TREE, null)?.let { old ->
            if (old != tree?.toString()) {
                runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), PERSIST_FLAGS) }
            }
        }
        if (tree == null) {
            prefs.edit().clear().apply()
            _autoBackup.value = AutoBackupState()
            return@withContext true
        }
        runCatching { resolver.takePersistableUriPermission(tree, PERSIST_FLAGS) }
        prefs.edit()
            .putString(KEY_TREE, tree.toString())
            .putString(KEY_FOLDER_NAME, folderName(tree) ?: tree.lastPathSegment.orEmpty().substringAfterLast(':').ifEmpty { "folder" })
            .apply()
        // The first backup goes out right away, which also proves the folder can be written.
        runAutoBackup()
    }

    /** Saves the weekly backup when the last one is a week old. Called a little after start. */
    suspend fun runWeeklyIfDue() {
        val last = prefs.getLong(KEY_LAST_AT, 0L)
        if (prefs.getString(KEY_TREE, null) == null) return
        if (System.currentTimeMillis() - last < WEEK_MS) return
        runAutoBackup()
    }

    private suspend fun runAutoBackup(): Boolean = withContext(Dispatchers.IO) {
        val tree = prefs.getString(KEY_TREE, null)?.let(Uri::parse) ?: return@withContext false
        val ok = runCatching { autoBackupFile(tree)?.let { backup(it) } == true }.getOrDefault(false)
        val edit = prefs.edit().putBoolean(KEY_LAST_FAILED, !ok)
        if (ok) edit.putLong(KEY_LAST_AT, System.currentTimeMillis())
        edit.apply()
        _autoBackup.value = readAutoState()
        ok
    }

    /** The weekly file in the chosen folder, created the first time; each week replaces it. */
    private fun autoBackupFile(tree: Uri): Uri? {
        val resolver = app.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        resolver.query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == AUTO_FILE_NAME) return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
            }
        }
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        return DocumentsContract.createDocument(resolver, parent, "application/zip", AUTO_FILE_NAME)
    }

    private fun folderName(tree: Uri): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        app.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override suspend fun restore(uri: Uri): RestoreOutcome = withContext(Dispatchers.IO) {
        val work = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val found = unzip(uri, work) ?: return@withContext RestoreOutcome.NotABackup
            val db = found[DB_ENTRY] ?: return@withContext RestoreOutcome.NotABackup
            replaceWith(db, found[SETTINGS_ENTRY])
        } catch (e: Exception) {
            RestoreOutcome.Failed
        } finally {
            work.deleteRecursively()
        }
    }

    /** Swaps in the backup's database and settings, then restarts so everything reopens on them. */
    private suspend fun replaceWith(newDb: File, settingsFile: File?): RestoreOutcome {
        val version = databaseVersion(newDb) ?: return RestoreOutcome.NotABackup
        if (version > DATABASE_VERSION) return RestoreOutcome.TooNew
        settingsFile?.let { container.settingsRepository.importJson(it.readText()) }
        container.database.close()
        val target = app.getDatabasePath(FrequencyDatabase.FILE_NAME)
        listOf("", "-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
        newDb.copyTo(target, overwrite = true)
        withContext(Dispatchers.Main) {
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { intent ->
                app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            exitProcess(0)
        }
        return RestoreOutcome.Restarting
    }

    /** Unpacks the entries we know into [dir]; null when the file isn't a zip with any of them. */
    private fun unzip(uri: Uri, dir: File): Map<String, File>? {
        val found = mutableMapOf<String, File>()
        val input = app.contentResolver.openInputStream(uri) ?: return null
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = runCatching { zip.nextEntry }.getOrNull() ?: break
                val name = entry.name.substringAfterLast('/')
                if (entry.isDirectory || name !in KNOWN) continue
                val file = File(dir, name)
                file.outputStream().use { zip.copyTo(it) }
                found[name] = file
            }
        }
        return found.takeIf { it.isNotEmpty() }
    }

    private fun databaseVersion(file: File): Int? = runCatching {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            if (!db.rawQuery("SELECT name FROM sqlite_master WHERE name = 'room_master_table'", null).use { it.moveToFirst() }) {
                return@use null
            }
            db.version
        }
    }.getOrNull()

    private companion object {
        const val MANIFEST = "frequency-backup.json"
        const val DB_ENTRY = "frequency.db"
        const val SETTINGS_ENTRY = "settings.json"
        val KNOWN = setOf(MANIFEST, DB_ENTRY, SETTINGS_ENTRY)

        const val AUTO_FILE_NAME = "frequency-backup.zip"
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val PERSIST_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        const val KEY_TREE = "tree"
        const val KEY_FOLDER_NAME = "folderName"
        const val KEY_LAST_AT = "lastAt"
        const val KEY_LAST_FAILED = "lastFailed"

        /** The database version this app reads (FrequencyDatabase's); a backup from a newer app is refused. */
        const val DATABASE_VERSION = 4
    }
}
