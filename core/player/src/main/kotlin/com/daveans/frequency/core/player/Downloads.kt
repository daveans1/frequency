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
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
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

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Progress (0 to 1) of downloads in flight, by song id. */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    /** The Media3 downloads behind each saved music video (its sound and its picture), by video id. */
    private val videoParts = MutableStateFlow<Map<String, Map<VideoPart, Download>>>(emptyMap())

    private val _videos = MutableStateFlow<Map<String, DownloadedVideo>>(emptyMap())

    /** Music videos saved or saving, by video id. */
    val videos: StateFlow<Map<String, DownloadedVideo>> = _videos.asStateFlow()

    // After every field reconcile() writes to (it runs on another thread).
    init {
        reconcile()
    }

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

    /**
     * Queues the music videos of [songs] (each paired with its video id) at [height] lines,
     * unless the storage limit is already reached. A video already saved or saving is skipped;
     * a failed one starts again.
     */
    fun addVideos(songs: List<Pair<Song, String>>, height: Int): DownloadRefusal? {
        val limit = deps.settings.value.downloadLimitMb * 1024 * 1024
        if (bytesUsed() >= limit) return DownloadRefusal.StorageLimit
        val have = _videos.value
        val addedAt = System.currentTimeMillis()
        for ((song, videoId) in songs.distinctBy { it.second }) {
            // Adding a failed one again starts it over.
            if (have[videoId]?.let { it.state != DownloadState.Failed } == true) continue
            val data = json.encodeToString(
                VideoRequest.serializer(),
                VideoRequest(QueueStore.SavedSong.from(song), videoId, height, addedAt),
            ).encodeToByteArray()
            for (part in VideoPart.entries) {
                val id = videoDownloadId(videoId, part)
                val uri = if (part == VideoPart.Sound) videoSoundUri(videoId, height) else videoPictureUri(videoId, height)
                val request = DownloadRequest.Builder(id, uri).setCustomCacheKey(id).setData(data).build()
                DownloadService.sendAddDownload(app, FrequencyDownloadService::class.java, request, false)
            }
            // Shown at once, before the service picks the downloads up.
            _videos.update {
                it + (videoId to DownloadedVideo(song, videoId, height, DownloadState.Queued, 0, 0, 0f, paused = false, addedAt = addedAt))
            }
        }
        return null
    }

    /** Deletes a saved (or saving) music video; the song's own download stays. */
    fun removeVideo(videoId: String) {
        for (part in VideoPart.entries) {
            DownloadService.sendRemoveDownload(app, FrequencyDownloadService::class.java, videoDownloadId(videoId, part), false)
        }
        videoParts.update { it - videoId }
        _videos.update { it - videoId }
    }

    /** Pauses (or resumes) every music video still downloading; songs carry on. */
    fun setVideosPaused(paused: Boolean) {
        val reason = if (paused) STOP_PAUSED else Download.STOP_REASON_NONE
        for (video in _videos.value.values) {
            if (video.state == DownloadState.Done) continue
            for (part in VideoPart.entries) {
                DownloadService.sendSetStopReason(app, FrequencyDownloadService::class.java, videoDownloadId(video.videoId, part), reason, false)
            }
        }
    }

    /** Cancels every music video that hasn't finished. */
    fun cancelUnfinishedVideos() {
        _videos.value.values.filter { it.state != DownloadState.Done }.forEach { removeVideo(it.videoId) }
    }

    /** Bytes the saved music videos take. */
    fun videoBytes(): Long = _videos.value.values.sumOf { it.bytes }

    /** The saved music video for a song (by its id or its video's id), only once it is complete. */
    fun savedVideoFor(songId: String, videoId: String?): DownloadedVideo? {
        val all = _videos.value
        val video = videoId?.let { all[it] } ?: all.values.firstOrNull { it.song.id == songId }
        return video?.takeIf { it.state == DownloadState.Done }
    }

    /** Whether the music video [videoId] is saved in full, so playback reads it from the phone. */
    internal fun isVideoSaved(videoId: String): Boolean = _videos.value[videoId]?.state == DownloadState.Done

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
                        if (onVideoChanged(d)) continue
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
            if (onVideoChanged(download)) {
                pollProgress()
                return
            }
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
            val (videoId, part) = videoPartOf(download.request.id) ?: run {
                _progress.value = _progress.value - download.request.id
                return
            }
            videoParts.update { all ->
                val rest = all[videoId].orEmpty() - part
                if (rest.isEmpty()) all - videoId else all + (videoId to rest)
            }
            publishVideos()
        }
    }

    /** Takes in a change to one part of a music video. False when [download] is not a video's. */
    private fun onVideoChanged(download: Download): Boolean {
        val (videoId, part) = videoPartOf(download.request.id) ?: return false
        if (download.state == Download.STATE_REMOVING) return true
        videoParts.update { all -> all + (videoId to (all[videoId].orEmpty() + (part to download))) }
        publishVideos()
        return true
    }

    /** Turns the two parts of each music video into one entry for the screens. */
    private fun publishVideos() {
        val parts = videoParts.value
        _videos.update { shown ->
            // Videos just added (not yet seen by the service) stay until their parts appear.
            val pending = shown.filter { (videoId, video) -> videoId !in parts && video.state == DownloadState.Queued && video.bytes == 0L }
            pending + parts.mapNotNull { (videoId, byPart) -> videoOf(videoId, byPart)?.let { videoId to it } }
        }
    }

    private fun videoOf(videoId: String, byPart: Map<VideoPart, Download>): DownloadedVideo? {
        val any = byPart.values.firstOrNull() ?: return null
        val request = runCatching {
            json.decodeFromString(VideoRequest.serializer(), any.request.data.decodeToString())
        }.getOrNull() ?: return null
        val downloads = byPart.values
        val complete = byPart.size == VideoPart.entries.size && downloads.all { it.state == Download.STATE_COMPLETED }
        val state = when {
            complete -> DownloadState.Done
            downloads.any { it.state == Download.STATE_FAILED } -> DownloadState.Failed
            downloads.any { it.state == Download.STATE_DOWNLOADING } -> DownloadState.Downloading
            else -> DownloadState.Queued
        }
        val bytes = downloads.sumOf { it.bytesDownloaded }
        val total = if (byPart.size == VideoPart.entries.size && downloads.all { it.contentLength > 0 }) downloads.sumOf { it.contentLength } else 0L
        val progress = when {
            complete -> 1f
            total > 0 -> (bytes.toFloat() / total).coerceIn(0f, 1f)
            else -> downloads.map { it.percentDownloaded.takeIf { p -> p >= 0 } ?: 0f }.average().toFloat() / 100f *
                byPart.size / VideoPart.entries.size
        }
        return DownloadedVideo(
            song = request.song.toSong(),
            videoId = videoId,
            height = request.height,
            state = state,
            bytes = bytes,
            totalBytes = total,
            progress = progress,
            paused = !complete && downloads.any { it.stopReason == STOP_PAUSED },
            addedAt = request.addedAt,
        )
    }

    private val poll = object : Runnable {
        override fun run() {
            val active = manager.currentDownloads.filter { it.state == Download.STATE_DOWNLOADING }
            val (videos, songs) = active.partition { videoPartOf(it.request.id) != null }
            _progress.value = songs.associate { d ->
                d.request.id to (d.percentDownloaded.takeIf { it >= 0 } ?: 0f) / 100f
            }
            // A video's bytes and percent move without a state change, so they are read here too.
            if (videos.isNotEmpty()) {
                videoParts.update { all ->
                    videos.fold(all) { acc, d ->
                        val (videoId, part) = videoPartOf(d.request.id)!!
                        acc + (videoId to (acc[videoId].orEmpty() + (part to d)))
                    }
                }
                publishVideos()
            }
            if (active.isNotEmpty()) main.postDelayed(this, POLL_MS)
        }
    }

    private fun pollProgress() {
        main.removeCallbacks(poll)
        main.post(poll)
    }

    /** What a music video's two download requests carry, to list it offline. */
    @Serializable
    private data class VideoRequest(
        val song: QueueStore.SavedSong,
        val videoId: String,
        val height: Int,
        val addedAt: Long,
    )

    companion object {
        private const val POLL_MS = 500L

        /** Stop reason for video downloads the person paused. */
        private const val STOP_PAUSED = 1

        private const val VIDEO_PREFIX = "v:"

        /** A music video part's download id, which is also its key in the download cache. */
        internal fun videoDownloadId(videoId: String, part: VideoPart) = "$VIDEO_PREFIX$videoId:${part.name}"

        private fun videoPartOf(id: String): Pair<String, VideoPart>? {
            if (!id.startsWith(VIDEO_PREFIX)) return null
            val rest = id.removePrefix(VIDEO_PREFIX)
            val videoId = rest.substringBeforeLast(':')
            val part = VideoPart.entries.firstOrNull { it.name == rest.substringAfterLast(':') } ?: return null
            return videoId to part
        }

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
