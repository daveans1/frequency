package com.daveans.frequency

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.daveans.frequency.feature.settings.AppUpdate
import com.daveans.frequency.feature.settings.UpdateActions
import com.daveans.frequency.feature.settings.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Updates from GitHub Releases (docs/ARCHITECTURE.md › Distribution): checks the latest release,
 * downloads its APK into the app's cache and opens Android's installer, which always asks the
 * person to confirm. Android refuses an APK signed with a different key, so a tampered file can't
 * replace the app. Nothing is sent but the request for the release list.
 */
class UpdateManager(
    private val app: Application,
    private val http: () -> OkHttpClient,
    private val scope: CoroutineScope,
    private val currentVersion: String,
) : UpdateActions {
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _autoCheck = MutableStateFlow(prefs.getBoolean(KEY_AUTO, true))
    override val autoCheck: StateFlow<Boolean> = _autoCheck.asStateFlow()

    private var job: Job? = null

    /** The APK request in flight, so Cancel can stop it at once instead of after the next chunk. */
    @Volatile
    private var call: Call? = null

    /** Updates the daily check found, for a banner; a check from About answers there instead. */
    private val _announcements = MutableSharedFlow<AppUpdate>(replay = 1, extraBufferCapacity = 1)
    val announcements: SharedFlow<AppUpdate> = _announcements.asSharedFlow()

    /** The banner was shown, so a recreated screen doesn't show it again. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun announced() = _announcements.resetReplayCache()

    override fun setAutoCheck(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO, enabled).apply()
        _autoCheck.value = enabled
    }

    override fun check() {
        if (job?.isActive == true) return
        job = scope.launch { runCheck() }
    }

    /** The daily check, a little after start; quiet unless an update is found. */
    suspend fun checkDailyIfDue() {
        if (!_autoCheck.value) return
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_CHECK, 0L) < DAY_MS) return
        if (job?.isActive == true) return
        runCheck()
        (_state.value as? UpdateState.Available)?.let { _announcements.tryEmit(it.update) }
    }

    private suspend fun runCheck() {
        _state.value = UpdateState.Checking
        val result = runCatching { latest() }
        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        _state.value = result.fold(
            onSuccess = { update -> if (update != null) UpdateState.Available(update) else UpdateState.UpToDate },
            onFailure = { UpdateState.Failed },
        )
    }

    private suspend fun latest(): AppUpdate? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Frequency-Android")
            .build()
        val body = http().newCall(request).execute().use { response ->
            // No release published yet.
            if (response.code == 404) return@withContext null
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body?.string().orEmpty()
        }
        val release = Json.parseToJsonElement(body) as JsonObject
        val tag = (release["tag_name"] as? JsonPrimitive)?.content ?: return@withContext null
        if (!isNewer(tag, currentVersion)) return@withContext null
        val apk = (release["assets"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { (it["name"] as? JsonPrimitive)?.content.orEmpty().endsWith(".apk") }
            ?: return@withContext null
        AppUpdate(
            versionName = tag.removePrefix("v"),
            notes = (release["body"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
            apkUrl = (apk["browser_download_url"] as? JsonPrimitive)?.content ?: return@withContext null,
            pageUrl = (release["html_url"] as? JsonPrimitive)?.content ?: RELEASES_PAGE,
            sizeBytes = (apk["size"] as? JsonPrimitive)?.longOrNull,
        )
    }

    override fun download() {
        val update = when (val s = _state.value) {
            is UpdateState.Available -> s.update
            is UpdateState.Ready -> return install(apkFile(s.update), s.update)
            else -> return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = UpdateState.Downloading(update, null)
            val file = apkFile(update)
            val ok = runCatching { fetch(update, file) }.isSuccess
            if (!ok) {
                file.delete()
                // Cancelled: cancelDownload() has already put the offer back.
                if (isActive) _state.value = UpdateState.Failed
                return@launch
            }
            _state.value = UpdateState.Ready(update)
            withContext(Dispatchers.Main) { install(file, update) }
        }
    }

    override fun cancelDownload() {
        val downloading = _state.value as? UpdateState.Downloading ?: return
        job?.cancel()
        call?.cancel()
        // The half-downloaded file is in the updates folder, which the next download clears too.
        File(app.cacheDir, "updates").deleteRecursively()
        _state.value = UpdateState.Available(downloading.update)
    }

    private suspend fun fetch(update: AppUpdate, file: File) = withContext(Dispatchers.IO) {
        file.parentFile?.apply { deleteRecursively(); mkdirs() }
        val partial = File(file.path + ".part")
        val request = Request.Builder().url(update.apkUrl).header("User-Agent", "Frequency-Android").build()
        val apkCall = http().newCall(request).also { call = it }
        apkCall.execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body ?: error("empty")
            val total = body.contentLength().takeIf { it > 0 } ?: update.sizeBytes
            body.byteStream().use { input ->
                partial.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastShown = -1
                    while (isActive) {
                        val n = input.read(buffer)
                        // Also stop if Cancel came in while this read waited.
                        if (n < 0 || !isActive) break
                        out.write(buffer, 0, n)
                        done += n
                        val percent = total?.let { ((done * 100) / it).toInt() }
                        if (percent != null && percent != lastShown) {
                            lastShown = percent
                            _state.value = UpdateState.Downloading(update, percent / 100f)
                        }
                    }
                    check(total == null || done == total) { "incomplete download" }
                }
            }
        }
        check(partial.renameTo(file)) { "rename failed" }
    }

    /** Opens Android's installer; first asks to allow installs from Frequency when that's off. */
    private fun install(file: File, update: AppUpdate) {
        if (!file.exists()) {
            _state.value = UpdateState.Available(update)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            runCatching { app.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent) }
    }

    private fun apkFile(update: AppUpdate) = File(app.cacheDir, "updates/frequency-${update.versionName}.apk")

    companion object {
        private const val LATEST_URL = "https://api.github.com/repos/daveans1/frequency/releases/latest"
        private const val RELEASES_PAGE = "https://github.com/daveans1/frequency/releases"
        private const val KEY_AUTO = "autoCheck"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** "v0.2.0" against "0.1.0-preview": compares the numbers only. */
        fun isNewer(tag: String, current: String): Boolean {
            fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(tag)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
