package com.daveans.frequency

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.daveans.frequency.feature.settings.AppUpdate
import com.daveans.frequency.feature.settings.DownloadStatus
import com.daveans.frequency.feature.settings.UpdateActions
import com.daveans.frequency.feature.settings.UpdateError
import com.daveans.frequency.feature.settings.UpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import java.io.File

/**
 * Updates from GitHub Releases (docs/ARCHITECTURE.md › Distribution): checks the latest release,
 * downloads its APK into the app's cache and opens Android's installer, which always asks the
 * person to confirm. Android refuses an APK signed with a different key, so a tampered file can't
 * replace the app. Nothing is sent but the requests for the release and its APK.
 *
 * Built for patchy mobile data: [UpdateClient] retries the check and falls back from the API to
 * the release page; a download that loses the network waits for it to come back and carries on
 * from where it stopped, and one that keeps failing on a working network pauses with Resume.
 */
class UpdateManager(
    private val app: Application,
    http: () -> OkHttpClient,
    private val scope: CoroutineScope,
    private val currentVersion: String,
) : UpdateActions {
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val client by lazy { UpdateClient(http(), canRetry = ::online) }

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
        // Offline now: the next start tries again, instead of waiting a day.
        if (!online()) return
        runCheck()
        (_state.value as? UpdateState.Available)?.let { _announcements.tryEmit(it.update) }
    }

    private suspend fun runCheck() {
        if (!online()) {
            _state.value = UpdateState.Failed(UpdateError.Offline)
            return
        }
        _state.value = UpdateState.Checking
        val result = runCatching { client.latest(currentVersion) }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        // Only a check that got an answer counts as today's; a failed one is tried again next start.
        if (result.isSuccess) prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        _state.value = result.fold(
            onSuccess = { update -> if (update != null) UpdateState.Available(update) else UpdateState.UpToDate },
            onFailure = { UpdateState.Failed(UpdateClient.classify(it, online())) },
        )
    }

    override fun download() {
        val update = when (val s = _state.value) {
            is UpdateState.Available -> s.update
            is UpdateState.Paused -> s.update
            is UpdateState.Ready -> return install(apkFile(s.update), s.update)
            else -> return
        }
        if (job?.isActive == true) return
        job = scope.launch { runDownload(update) }
    }

    private suspend fun runDownload(update: AppUpdate) {
        val file = apkFile(update)
        val partial = partFile(update)
        // Keep this version's partial download to carry on from; anything else in the folder is stale.
        file.parentFile?.listFiles()?.forEach { if (it != partial) it.deleteRecursively() }
        var total: Long? = update.sizeBytes
        var lastShown = -1
        fun progress(done: Long) = total?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) }
        fun show(status: DownloadStatus) {
            _state.value = UpdateState.Downloading(update, progress(partial.length()), status)
        }
        show(DownloadStatus.Active)
        var failures = 0
        while (true) {
            val before = partial.length()
            val result = runCatching {
                client.download(update.apkUrl, partial, onCall = { call = it }) { done, size ->
                    if (size != null) total = size
                    val p = progress(done)
                    val percent = p?.let { (it * 100).toInt() } ?: -1
                    // Every percent, not every chunk; and straight away after a wait or a retry.
                    val state = _state.value
                    if (percent != lastShown || (state is UpdateState.Downloading && state.status != DownloadStatus.Active)) {
                        lastShown = percent
                        _state.value = UpdateState.Downloading(update, p, DownloadStatus.Active)
                    }
                }
            }
            call = null
            // Cancelled: cancelDownload() has already put the offer back.
            if (!currentCoroutineContext().isActive) return
            val error = result.exceptionOrNull() ?: break
            if (partial.length() > before) failures = 0 else failures++
            if (!online()) {
                // No network: wait for one, however long, then carry on. Doesn't count as a failure.
                show(DownloadStatus.WaitingForNetwork)
                awaitNetwork()
                failures = 0
                continue
            }
            if (failures > RETRY_PAUSES_MS.size) {
                _state.value = UpdateState.Paused(update, progress(partial.length()), UpdateClient.classify(error, online = true))
                return
            }
            show(DownloadStatus.Retrying)
            delay(RETRY_PAUSES_MS[(failures - 1).coerceIn(0, RETRY_PAUSES_MS.lastIndex)])
        }
        if (!partial.renameTo(file)) {
            partial.delete()
            _state.value = UpdateState.Paused(update, null, UpdateError.Unreachable)
            return
        }
        _state.value = UpdateState.Ready(update)
        withContext(Dispatchers.Main) { install(file, update) }
    }

    override fun cancelDownload() {
        val update = when (val s = _state.value) {
            is UpdateState.Downloading -> s.update
            is UpdateState.Paused -> s.update
            else -> return
        }
        job?.cancel()
        call?.cancel()
        // Cancel throws away what came down; a dropped network keeps it to carry on from.
        File(app.cacheDir, "updates").deleteRecursively()
        _state.value = UpdateState.Available(update)
    }

    /** Whether the phone has a network that claims to reach the internet (mobile data, Wi-Fi or a VPN). */
    private fun online(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val caps = connectivity.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Returns once a network is back, or after a minute anyway in case the callback was missed. */
    private suspend fun awaitNetwork() {
        if (online()) return
        val back = CompletableDeferred<Unit>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                back.complete(Unit)
            }
        }
        val registered = runCatching { connectivity.registerDefaultNetworkCallback(callback) }.isSuccess
        try {
            withTimeoutOrNull(NETWORK_WAIT_MS) { back.await() }
            // Give the new network a moment to settle before the first request.
            delay(NETWORK_SETTLE_MS)
        } finally {
            if (registered) runCatching { connectivity.unregisterNetworkCallback(callback) }
        }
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

    private fun partFile(update: AppUpdate) = File(apkFile(update).path + ".part")

    companion object {
        private const val KEY_AUTO = "autoCheck"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Pauses before each retry on a network that is up but failing; then the download pauses. */
        private val RETRY_PAUSES_MS = longArrayOf(2_000, 4_000, 8_000, 15_000, 30_000, 30_000)
        private const val NETWORK_WAIT_MS = 60_000L
        private const val NETWORK_SETTLE_MS = 1_500L
    }
}
