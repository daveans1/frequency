package com.daveans.frequency.core.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors

/** Why a download could not be added. */
enum class DownloadRefusal { StorageLimit }

/**
 * Songs saved for offline listening, through Media3's DownloadManager and a foreground download
 * service that resumes after a restart or a dropped connection. Files go into the app's own
 * storage (no permission needed, removed with the app). One instance per process, created on
 * the main thread.
 */
@OptIn(UnstableApi::class)
class Downloads private constructor(context: Context, private val deps: PlaybackDependencies) {
    private val app = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val main = Handler(Looper.getMainLooper())

    internal val manager: DownloadManager = DownloadManager(
        app,
        StreamDataSourceFactory.database(app),
        StreamDataSourceFactory.downloadCache(app),
        StreamDataSourceFactory(app, deps).forDownloads(),
        Executors.newFixedThreadPool(2),
    ).apply {
        maxParallelDownloads = 2
        requirements = requirementsFor(deps.settings.value.downloadWifiOnly)
        addListener(Listener())
    }

    init {
        reconcile()
    }

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Progress (0 to 1) of downloads in flight, by song id. */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    /** Bytes the downloads take on the phone. */
    fun bytesUsed(): Long = StreamDataSourceFactory.downloadCache(app).cacheSpace

    /** Queues [songs] for download, unless the storage limit is already reached. */
    fun add(songs: List<Song>): DownloadRefusal? {
        val limit = deps.settings.value.downloadLimitMb * 1024 * 1024
        if (bytesUsed() >= limit) return DownloadRefusal.StorageLimit
        for (song in songs.distinctBy { it.id }) {
            val request = DownloadRequest.Builder(song.id, songUri(song.id))
                .setCustomCacheKey(song.id)
                .setData(json.encodeToString(QueueStore.SavedSong.serializer(), QueueStore.SavedSong.from(song)).encodeToByteArray())
                .build()
            deps.onDownloadChanged(song.id, song, DownloadState.Queued, 0)
            DownloadService.sendAddDownload(app, FrequencyDownloadService::class.java, request, false)
        }
        return null
    }

    fun remove(songId: String) {
        DownloadService.sendRemoveDownload(app, FrequencyDownloadService::class.java, songId, false)
        deps.onDownloadRemoved(songId)
    }

    /** Applies a change to the Wi-Fi only setting. */
    fun setWifiOnly(wifiOnly: Boolean) {
        val wanted = requirementsFor(wifiOnly)
        if (manager.requirements != wanted) {
            DownloadService.sendSetRequirements(app, FrequencyDownloadService::class.java, wanted, false)
        }
    }

    /**
     * Brings the Downloads list in line with Media3's own index, for anything that finished or
     * failed while the app wasn't listening (for example after the app was closed mid-download).
     */
    private fun reconcile() {
        Executors.newSingleThreadExecutor().execute {
            runCatching {
                manager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) {
                        val d = cursor.download
                        val state = when (d.state) {
                            Download.STATE_COMPLETED -> DownloadState.Done
                            Download.STATE_FAILED -> DownloadState.Failed
                            Download.STATE_DOWNLOADING -> DownloadState.Downloading
                            Download.STATE_REMOVING -> null
                            else -> DownloadState.Queued
                        } ?: continue
                        deps.onDownloadChanged(d.request.id, songOf(d), state, d.bytesDownloaded)
                    }
                }
            }
        }
    }

    private fun songOf(download: Download): Song? = runCatching {
        json.decodeFromString(QueueStore.SavedSong.serializer(), download.request.data.decodeToString()).toSong()
    }.getOrNull()

    private inner class Listener : DownloadManager.Listener {
        override fun onDownloadChanged(manager: DownloadManager, download: Download, finalException: Exception?) {
            val state = when (download.state) {
                Download.STATE_COMPLETED -> DownloadState.Done
                Download.STATE_FAILED -> DownloadState.Failed
                Download.STATE_DOWNLOADING -> DownloadState.Downloading
                Download.STATE_REMOVING -> return
                else -> DownloadState.Queued
            }
            deps.onDownloadChanged(download.request.id, songOf(download), state, download.bytesDownloaded)
            pollProgress()
        }

        override fun onDownloadRemoved(manager: DownloadManager, download: Download) {
            _progress.value = _progress.value - download.request.id
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            val active = manager.currentDownloads.filter { it.state == Download.STATE_DOWNLOADING }
            _progress.value = active.associate { d ->
                d.request.id to (d.percentDownloaded.takeIf { it >= 0 } ?: 0f) / 100f
            }
            if (active.isNotEmpty()) main.postDelayed(this, POLL_MS)
        }
    }

    private fun pollProgress() {
        main.removeCallbacks(poll)
        main.post(poll)
    }

    companion object {
        private const val POLL_MS = 500L

        @Volatile
        private var instance: Downloads? = null

        /** The manager if something already created it, without starting one. */
        fun peek(): Downloads? = instance

        fun get(context: Context): Downloads = instance ?: synchronized(this) {
            instance ?: Downloads(
                context,
                (context.applicationContext as PlaybackDependencies.Provider).playbackDependencies,
            ).also { instance = it }
        }

        private fun requirementsFor(wifiOnly: Boolean) = Requirements(
            (if (wifiOnly) Requirements.NETWORK_UNMETERED else Requirements.NETWORK) or Requirements.DEVICE_STORAGE_NOT_LOW,
        )
    }
}
