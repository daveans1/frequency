package com.daveans.frequency

import android.app.Application
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.core.database.OldAppImporter
import com.daveans.frequency.feature.settings.BackupActions
import com.daveans.frequency.feature.settings.RestoreOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/**
 * The backup file: one zip with the database and the settings, written through Android's file
 * picker so it can go to the phone, an SD card or a cloud app. It never holds a sign-in.
 * Restoring a Frequency backup replaces the library and restarts the app; an old Frequency
 * backup (`song.db` inside) is added to the library instead.
 */
class BackupManager(
    private val app: Application,
    private val container: AppContainer,
) : BackupActions {

    override suspend fun backup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val db = container.database
            // Fold the write-ahead log into the main file so the copy is complete.
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            val dbFile = app.getDatabasePath(FrequencyDatabase.FILE_NAME)
            val settings = container.settingsRepository.exportJson()
            app.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                ZipOutputStream(out.buffered()).use { zip ->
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
            true
        }.getOrDefault(false)
    }

    override suspend fun restore(uri: Uri, oldAppOnly: Boolean): RestoreOutcome = withContext(Dispatchers.IO) {
        val work = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val found = unzip(uri, work) ?: return@withContext RestoreOutcome.NotABackup
            val newDb = found[DB_ENTRY]
            val oldDb = found[OLD_DB_ENTRY]
            when {
                newDb != null && !oldAppOnly -> replaceWith(newDb, found[SETTINGS_ENTRY])
                oldDb != null -> {
                    if (!isSqlite(oldDb)) return@withContext RestoreOutcome.NotABackup
                    RestoreOutcome.Imported(OldAppImporter(container.database).import(oldDb))
                }
                else -> RestoreOutcome.NotABackup
            }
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

    private fun isSqlite(file: File): Boolean =
        file.length() > 16 && file.inputStream().use { String(it.readNBytesCompat(15)) == "SQLite format 3" }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val buffer = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = read(buffer, read, n - read)
            if (r < 0) break
            read += r
        }
        return buffer.copyOf(read)
    }

    private companion object {
        const val MANIFEST = "frequency-backup.json"
        const val DB_ENTRY = "frequency.db"
        const val SETTINGS_ENTRY = "settings.json"
        const val OLD_DB_ENTRY = "song.db"
        val KNOWN = setOf(MANIFEST, DB_ENTRY, SETTINGS_ENTRY, OLD_DB_ENTRY)

        /** The database version this app reads; a backup from a newer app is refused. */
        const val DATABASE_VERSION = 3
    }
}
