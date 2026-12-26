package com.daveans.frequency.core.player

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** Everything the screens need to draw the mini player, the player and Up next. */
data class PlaybackState(
    val current: Song? = null,
    val currentIndex: Int = -1,
    val queue: List<Song> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    /** [durationMs] comes from the playing stream itself, not the song's listed length. */
    val durationKnown: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: PlaybackError? = null,
    /** When the sleep timer pauses (wall-clock ms), or null. */
    val sleepAtMs: Long? = null,
    /** The sleep timer pauses at the end of this song. */
    val sleepEndOfSong: Boolean = false,
    /** The player's audio session, for the phone's equalizer. 0 when unknown. */
    val audioSessionId: Int = 0,
    /** The built-in equalizer's bands and presets, or null when the phone has none. */
    val equalizer: EqualizerInfo? = null,
    /** How the current song is streamed, for the Details sheet; null until known (or when cached). */
    val stream: StreamDetails? = null,
    /** The current song's music video, and whether it is playing as one. */
    val video: VideoState = VideoState(),
) {
    val hasNext get() = currentIndex in 0 until queue.lastIndex || repeatMode != Player.REPEAT_MODE_OFF
}

/** A queue that was cleared, kept for Undo (see [PlayerConnection.stopAndClear]). */
data class ClearedQueue(
    val songs: List<Song>,
    val index: Int,
    val positionMs: Long,
    val source: QueueSource?,
    val wasPlaying: Boolean,
)

/** Where the current song stands with its music video, for the Song/Video switch. */
data class VideoState(
    /** The music video the song can show, or null when it has none (or it isn't known yet). */
    val videoId: String? = null,
    /** The switch is on Video. */
    val wanted: Boolean = false,
    /** The song is playing as its video right now. */
    val playing: Boolean = false,
    /** Switched from video to song while playing: the video's sound goes on, without its picture. */
    val soundOnly: Boolean = false,
    /** The video wouldn't play, so the song plays instead. */
    val failed: Boolean = false,
    /** The video couldn't load for want of a connection; the song plays, and the video comes back online. */
    val offline: Boolean = false,
    /** Videos on Wi-Fi only holds the video back on mobile data. */
    val waitingForWifi: Boolean = false,
    /** The picture's width over its height, once the first frame is known. */
    val aspectRatio: Float? = null,
) {
    val available: Boolean get() = videoId != null
}

/** The current song's stream: its format, bitrate in bits per second, the method that worked and loudness. */
data class StreamDetails(
    val mimeType: String,
    val bitrate: Int,
    val source: String,
    val loudnessDb: Double?,
    /** Played from the downloaded file rather than a stream. */
    val saved: Boolean = false,
    /** True when [bitrate] is worked out from the file's size and length. */
    val bitrateAveraged: Boolean = false,
    val fileBytes: Long = 0,
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    /** For a music video: the picture's height in lines, its format and bits per second. */
    val videoHeight: Int = 0,
    val videoMimeType: String? = null,
    val videoBitrate: Int = 0,
) {
    val videoCodec: String? get() = videoMimeType?.let { mime ->
        when {
            "avc1" in mime -> "H.264"
            "vp9" in mime || "vp09" in mime -> "VP9"
            "av01" in mime -> "AV1"
            else -> mime.substringAfter('/').substringBefore(';')
        }
    }

    val codec: String get() = when {
        "opus" in mimeType -> "Opus"
        "mp4a" in mimeType -> "AAC"
        else -> mimeType.substringAfter('/').substringBefore(';')
    }
    val kbps: Int get() = (bitrate + 500) / 1000
}

/** What the phone's equalizer offers: band centres in Hz, the level range and levels in millibels, presets. */
data class EqualizerInfo(
    val bandsHz: List<Int>,
    val levels: List<Int>,
    val minLevel: Int,
    val maxLevel: Int,
    val presets: List<String>,
)

/** A playback problem in plain terms. */
sealed interface PlaybackError {
    /** Every streaming method failed: YouTube is likely blocking playback right now. */
    data object Blocked : PlaybackError

    /** This song is no longer on YouTube. */
    data object Unavailable : PlaybackError

    /** YouTube only plays this song to signed-in adults. */
    data object AgeRestricted : PlaybackError

    /** No connection. */
    data object Offline : PlaybackError

    data class Other(val detail: String) : PlaybackError
}

/**
 * The screens' handle on the playback service, through a MediaController. Created once by the
 * app; it connects lazily and turns player callbacks into [state].
 */
@OptIn(UnstableApi::class)
class PlayerConnection(private val context: Context) {

    private val _source = MutableStateFlow<QueueSource?>(null)

    /** Where the queue came from, for "Playing from …". Kept while the app runs. */
    val source: StateFlow<QueueSource?> = _source.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var connecting = false

    /** Current position, ticking while someone collects it and music plays. */
    val positionMs: Flow<Long> = positionEvery(250)

    /** The same, as often as asked while music plays: words in lyrics need finer steps. */
    fun positionEvery(ms: Long): Flow<Long> = flow {
        while (true) {
            emit(positionNow())
            delay(if (controller?.isPlaying == true) ms else 1000)
        }
    }

    /** The position this very moment, for something drawn anew on every frame. */
    fun positionNow(): Long = controller?.currentPosition ?: 0L

    /** How fast the position moves on while music plays: 1 is the song's own speed. */
    fun speedNow(): Float = controller?.playbackParameters?.speed ?: 1f

    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: android.os.Bundle) = publish(controller)
            })
            .buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(Listener(c))
            publish(c)
            pending.forEach { it(c) }
            pending.clear()
        }, MoreExecutors.directExecutor())
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else {
            pending += block
            connect()
        }
    }

    // ---- commands ----

    fun play(songs: List<Song>, startIndex: Int = 0, source: QueueSource? = null, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        _source.value = source
        withController { c ->
            val start = if (shuffle) songs.indices.random() else startIndex.coerceIn(0, songs.lastIndex)
            // Shuffle is switched on after the songs are in, so the service rearranges this queue
            // with the first song it plays at the top and every other song after it (see
            // PlaybackService.shuffleQueue). Switching it off first puts any old queue back in order.
            c.shuffleModeEnabled = false
            c.setMediaItems(songs.map { it.toMediaItem() }, start, 0L)
            c.shuffleModeEnabled = shuffle
            c.prepare()
            c.play()
        }
    }

    /** Adds songs at the end of the queue, skipping ones already in it. */
    fun append(songs: List<Song>) = withController { c ->
        val have = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toSet()
        val fresh = songs.filter { it.id !in have }.distinctBy { it.id }
        if (fresh.isNotEmpty()) c.addMediaItems(fresh.map { it.toMediaItem() })
    }

    fun playNext(song: Song) = withController { c ->
        val at = if (c.mediaItemCount == 0) 0 else c.currentMediaItemIndex + 1
        c.addMediaItem(at, song.toMediaItem())
        if (c.mediaItemCount == 1) { c.prepare(); c.play() }
    }

    /** Puts [songs] right after the current song, in their order. */
    fun playNext(songs: List<Song>) = withController { c ->
        if (songs.isNotEmpty()) {
            val at = if (c.mediaItemCount == 0) 0 else c.currentMediaItemIndex + 1
            c.addMediaItems(at, songs.map { it.toMediaItem() })
            if (c.mediaItemCount == songs.size) { c.prepare(); c.play() }
        }
    }

    fun addToQueue(songs: List<Song>) = withController { c ->
        if (songs.isNotEmpty()) {
            c.addMediaItems(songs.map { it.toMediaItem() })
            if (c.mediaItemCount == songs.size) { c.prepare(); c.play() }
        }
    }

    fun addToQueue(song: Song) = withController { c ->
        c.addMediaItem(song.toMediaItem())
        if (c.mediaItemCount == 1) { c.prepare(); c.play() }
    }

    fun togglePlay() = withController { c ->
        when {
            c.playerError != null -> { c.prepare(); c.play() }
            c.isPlaying -> c.pause()
            else -> { if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play() }
        }
    }

    fun next() = withController { it.seekToNextMediaItem() }

    /** Restarts the song when past the first seconds, like every music app. */
    fun previous() = withController { it.seekToPrevious() }

    /** Goes to the song before, however far into this one: a swipe shows that song's cover on its way. */
    fun previousSong() = withController { it.seekToPreviousMediaItem() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    /** Moves [deltaMs] forward (or back, when negative) within the song. */
    fun seekBy(deltaMs: Long) = withController { c ->
        val end = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        c.seekTo((c.currentPosition + deltaMs).coerceIn(0L, end))
    }

    /** Plays faster or slower; 1 is normal. Used while a video is held down. */
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun playAt(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) { c.seekTo(index, 0L); c.play() }
    }

    fun setShuffle(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun move(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun remove(index: Int) = withController { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }

    fun insert(index: Int, song: Song) = withController { c ->
        c.addMediaItem(index.coerceIn(0, c.mediaItemCount), song.toMediaItem())
    }

    /** Puts [songs] back at [index], in order: Undo after clearing Up next. */
    fun insertAll(index: Int, songs: List<Song>) = withController { c ->
        if (songs.isNotEmpty()) c.addMediaItems(index.coerceIn(0, c.mediaItemCount), songs.map { it.toMediaItem() })
    }

    /**
     * Stops playback and clears the queue (swiping the mini player away). Returns what was
     * cleared, so Undo can put it back with [restore]; null when nothing was queued.
     */
    fun stopAndClear(): ClearedQueue? {
        // Read the queue from the player itself when it's connected: the published state can
        // trail a change made a moment ago, and an empty read would lose the Undo.
        val c = controller
        val now = _state.value
        val songs = c?.let { queueOf(it.currentTimeline) } ?: now.queue
        val cleared = if (songs.isEmpty()) {
            null
        } else {
            ClearedQueue(
                songs = songs,
                index = (c?.currentMediaItemIndex ?: now.currentIndex).coerceIn(0, songs.lastIndex),
                positionMs = c?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                source = _source.value,
                wasPlaying = c?.isPlaying ?: now.isPlaying,
            )
        }
        withController { player ->
            _source.value = null
            player.stop()
            player.clearMediaItems()
        }
        return cleared
    }

    /**
     * Clear in Up next: removes every song after the one playing and returns them, in order, for
     * Undo ([insertAll]). Empty when nothing was queued after it.
     */
    fun clearUpcoming(): List<Song> {
        val c = controller ?: return emptyList()
        val queue = queueOf(c.currentTimeline)
        val keep = c.currentMediaItemIndex
        if (keep < 0 || keep >= queue.lastIndex) return emptyList()
        val removed = queue.subList(keep + 1, queue.size).toList()
        c.removeMediaItems(keep + 1, queue.size)
        return removed
    }

    /**
     * Takes the songs that match out of what's still to play. Returns them with their places in the
     * queue, for Undo ([putBack]).
     */
    fun removeUpcoming(matches: (Song) -> Boolean): List<IndexedValue<Song>> {
        val c = controller ?: return emptyList()
        val removed = queueOf(c.currentTimeline).withIndex().filter { (i, song) -> i > c.currentMediaItemIndex && matches(song) }
        removed.asReversed().forEach { c.removeMediaItem(it.index) }
        return removed
    }

    /** Puts songs from [removeUpcoming] back in their places. */
    fun putBack(removed: List<IndexedValue<Song>>) = removed.forEach { (index, song) -> insert(index, song) }

    /** Puts a cleared queue back where it was: same song, same moment, playing if it was. */
    fun restore(cleared: ClearedQueue) = withController { c ->
        _source.value = cleared.source
        c.setMediaItems(cleared.songs.map { it.toMediaItem() }, cleared.index, cleared.positionMs)
        c.prepare()
        if (cleared.wasPlaying) c.play()
    }

    /** Sleep timer: [minutes] > 0, [SLEEP_END_OF_SONG], or 0 to turn it off. */
    fun setSleepTimer(minutes: Int) = withController { c ->
        c.sendCustomCommand(
            SessionCommand(PlaybackService.COMMAND_SLEEP, android.os.Bundle.EMPTY),
            android.os.Bundle().apply { putInt(PlaybackService.ARG_MINUTES, minutes) },
        )
    }

    /** The Song/Video switch: [on] plays music videos as videos. Remembered for next time. */
    fun setPlayVideos(on: Boolean) = withController { c ->
        c.sendCustomCommand(
            SessionCommand(PlaybackService.COMMAND_VIDEO_MODE, android.os.Bundle.EMPTY),
            android.os.Bundle().apply { putBoolean(PlaybackService.ARG_ON, on) },
        )
    }

    // ---- the video picture ----

    /** Video views on screen now. The picture loads only while there is at least one. */
    private val videoViews = mutableSetOf<android.view.TextureView>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Hiding waits a moment, so moving the picture between views (into fullscreen and back) doesn't
     * switch it off and on again, which would make the music pause while it reloads.
     */
    private val hideVideo = Runnable { sendVideoShown(false) }

    /** Shows the playing video in [view]. Call [detachVideo] when the view leaves the screen. */
    fun attachVideo(view: android.view.TextureView) {
        if (!videoViews.add(view)) return
        mainHandler.removeCallbacks(hideVideo)
        if (videoViews.size == 1) sendVideoShown(true)
        withController { c -> if (view in videoViews) c.setVideoTextureView(view) }
    }

    fun detachVideo(view: android.view.TextureView) {
        if (!videoViews.remove(view)) return
        controller?.clearVideoTextureView(view)
        // Another view still on screen takes the picture back.
        videoViews.lastOrNull()?.let { other -> controller?.setVideoTextureView(other) }
        if (videoViews.isEmpty()) mainHandler.postDelayed(hideVideo, VIDEO_HIDE_DELAY_MS)
    }

    private fun sendVideoShown(shown: Boolean) = withController { c ->
        c.sendCustomCommand(
            SessionCommand(PlaybackService.COMMAND_VIDEO_SHOWN, android.os.Bundle.EMPTY),
            android.os.Bundle().apply { putBoolean(PlaybackService.ARG_ON, shown) },
        )
    }

    /** Try again after an error, optionally skipping the song. */
    fun retry() = withController { c -> c.prepare(); c.play() }

    // ---- state ----

    private inner class Listener(private val c: MediaController) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(c)
    }

    private fun publish(c: MediaController) {
        val queue = queueOf(c.currentTimeline)
        val index = c.currentMediaItemIndex
        _state.update {
            PlaybackState(
                current = c.currentMediaItem?.toSong(),
                currentIndex = if (queue.isEmpty()) -1 else index,
                queue = queue,
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING ||
                    c.sessionExtras.getString(PlaybackService.EXTRA_ERROR) == PlaybackService.ERROR_RETRYING,
                durationMs = c.duration.takeIf { it > 0 } ?: c.currentMediaItem?.toSong()?.durationMs ?: 0L,
                durationKnown = c.duration > 0,
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                error = describe(c),
                sleepAtMs = c.sessionExtras.getLong(PlaybackService.EXTRA_SLEEP_AT).takeIf { it > 0 },
                sleepEndOfSong = c.sessionExtras.getBoolean(PlaybackService.EXTRA_SLEEP_END_OF_SONG),
                audioSessionId = c.sessionExtras.getInt(PlaybackService.EXTRA_AUDIO_SESSION),
                stream = c.sessionExtras.getString(PlaybackService.EXTRA_STREAM_MIME)?.let { mime ->
                    StreamDetails(
                        mimeType = mime,
                        bitrate = c.sessionExtras.getInt(PlaybackService.EXTRA_STREAM_BITRATE),
                        source = c.sessionExtras.getString(PlaybackService.EXTRA_STREAM_SOURCE).orEmpty(),
                        loudnessDb = if (c.sessionExtras.containsKey(PlaybackService.EXTRA_STREAM_LOUDNESS)) c.sessionExtras.getDouble(PlaybackService.EXTRA_STREAM_LOUDNESS) else null,
                        saved = c.sessionExtras.getBoolean(PlaybackService.EXTRA_STREAM_SAVED),
                        bitrateAveraged = c.sessionExtras.getBoolean(PlaybackService.EXTRA_STREAM_BITRATE_AVERAGE),
                        fileBytes = c.sessionExtras.getLong(PlaybackService.EXTRA_FILE_BYTES),
                        sampleRateHz = c.sessionExtras.getInt(PlaybackService.EXTRA_SAMPLE_RATE),
                        channels = c.sessionExtras.getInt(PlaybackService.EXTRA_CHANNELS),
                        videoHeight = c.sessionExtras.getInt(PlaybackService.EXTRA_VIDEO_HEIGHT),
                        videoMimeType = c.sessionExtras.getString(PlaybackService.EXTRA_VIDEO_MIME),
                        videoBitrate = c.sessionExtras.getInt(PlaybackService.EXTRA_VIDEO_BITRATE),
                    )
                },
                video = VideoState(
                    videoId = c.sessionExtras.getString(PlaybackService.EXTRA_VIDEO_ID),
                    wanted = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_WANTED),
                    playing = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_PLAYING),
                    soundOnly = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_SOUND_ONLY),
                    failed = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_FAILED),
                    offline = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_OFFLINE),
                    waitingForWifi = c.sessionExtras.getBoolean(PlaybackService.EXTRA_VIDEO_WAITING_FOR_WIFI),
                    aspectRatio = c.videoSize.takeIf { it.width > 0 && it.height > 0 }
                        ?.let { it.width * it.pixelWidthHeightRatio / it.height },
                ),
                equalizer = c.sessionExtras.getIntArray(PlaybackService.EXTRA_EQ_BANDS)?.let { bands ->
                    EqualizerInfo(
                        bandsHz = bands.toList(),
                        levels = c.sessionExtras.getIntArray(PlaybackService.EXTRA_EQ_LEVELS)?.toList().orEmpty(),
                        minLevel = c.sessionExtras.getInt(PlaybackService.EXTRA_EQ_MIN, -1500),
                        maxLevel = c.sessionExtras.getInt(PlaybackService.EXTRA_EQ_MAX, 1500),
                        presets = c.sessionExtras.getStringArrayList(PlaybackService.EXTRA_EQ_PRESETS).orEmpty(),
                    )
                },
            )
        }
    }

    private fun queueOf(timeline: Timeline): List<Song> {
        if (timeline.isEmpty) return emptyList()
        val window = Timeline.Window()
        return (0 until timeline.windowCount).map { i -> timeline.getWindow(i, window).mediaItem.toSong() }
    }

    companion object {
        const val SLEEP_END_OF_SONG = PlaybackService.SLEEP_END_OF_SONG
        private const val VIDEO_HIDE_DELAY_MS = 1_500L
    }

    private fun describe(c: MediaController): PlaybackError? {
        when (c.sessionExtras.getString(PlaybackService.EXTRA_ERROR)) {
            PlaybackService.ERROR_BLOCKED -> return PlaybackError.Blocked
            PlaybackService.ERROR_UNAVAILABLE -> return PlaybackError.Unavailable
            PlaybackService.ERROR_AGE_RESTRICTED -> return PlaybackError.AgeRestricted
            // Still being tried: nothing to tell yet.
            PlaybackService.ERROR_RETRYING -> return null
        }
        val error = c.playerError ?: return null
        return when {
            c.sessionExtras.getString(PlaybackService.EXTRA_ERROR) == PlaybackService.ERROR_NETWORK ||
                PlaybackService.isNetworkError(error) -> PlaybackError.Offline
            else -> PlaybackError.Other(error.errorCodeName)
        }
    }
}
