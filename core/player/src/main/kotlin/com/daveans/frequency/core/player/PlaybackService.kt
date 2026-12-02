package com.daveans.frequency.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one player. It owns the queue, audio focus, "headphones unplugged" pause, the media
 * notification, lock screen, Bluetooth and headset buttons. Screens only send it commands
 * through a MediaController, so music keeps playing when they are closed and their memory freed.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var streams: StreamDataSourceFactory
    private lateinit var queueStore: QueueStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null

    /** The song whose link was just refreshed after an error, so a second failure skips it. */
    private var retriedSongId: String? = null

    private lateinit var deps: PlaybackDependencies

    /** Whether the current queue item is already in history, so a pause and resume doesn't count twice. */
    private var recorded = false
    private var autoplayJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        deps = (application as PlaybackDependencies.Provider).playbackDependencies
        streams = StreamDataSourceFactory(this, deps)
        queueStore = QueueStore(this)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(streams.create()))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSkipSilenceEnabled(false)
            .build()
        player.addListener(PlayerListener())

        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            intent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .apply { openApp?.let { setSessionActivity(it) } }
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            },
        )
        restoreQueue()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    /** Swiping the app away while paused stops the service; while playing, music continues. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            saveQueueNow()
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveQueueNow()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }

    private inner class PlayerListener : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                )
            ) {
                scheduleSave()
            }
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                retriedSongId = null
                recorded = false
            }
            // A play counts once the song actually starts.
            val item = player.currentMediaItem
            if (player.isPlaying && item != null && !recorded) {
                recorded = true
                runCatching { deps.onSongPlayed(item.toSong()) }
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) maybeAutoplay()
            if (player.isPlaying || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) publishError(null)
        }

        override fun onPlayerError(error: PlaybackException) {
            val songId = player.currentMediaItem?.mediaId ?: return
            val message = generateSequence<Throwable>(error) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
            publishError(
                when {
                    message.contains("Removed:") -> ERROR_UNAVAILABLE
                    message.contains("Blocked:") || message.contains("AgeRestricted:") -> ERROR_BLOCKED
                    else -> null
                },
            )
            val expired = generateSequence<Throwable>(error) { it.cause }
                .any { it is HttpDataSource.InvalidResponseCodeException && it.responseCode in listOf(403, 410) }
            when {
                // A link that expired or was refused: fetch a fresh one once, from another method.
                expired && retriedSongId != songId -> {
                    retriedSongId = songId
                    streams.invalidate(songId)
                    player.prepare()
                    player.play()
                }
                // The song itself is gone: move on to the next one.
                message.contains("Removed:") && player.hasNextMediaItem() -> {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
                // Otherwise the error stays on the player, and the screen shows it with Try again.
                else -> Unit
            }
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        /**
         * Controllers (our screens, the notification, Bluetooth) add songs as MediaItems that
         * only carry ids and metadata; give them the `frequency://` link the data source resolves.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { item ->
                item.buildUpon().setUri(songUri(item.mediaId)).setCustomCacheKey(item.mediaId).build()
            }.toMutableList(),
        )

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(
                MediaItem.Builder()
                    .setMediaId(ROOT_ID)
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setIsBrowsable(true)
                            .setIsPlayable(false)
                            .build(),
                    )
                    .build(),
                params,
            ),
        )

        // Android Auto browsing arrives in phase 5; until then the root is empty.
        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
    }

    /**
     * Autoplay: when the last song in the queue starts (and nothing repeats), add similar songs
     * from YouTube Music's radio for it, skipping songs already queued.
     */
    private fun maybeAutoplay() {
        if (!deps.autoplayEnabled || autoplayJob?.isActive == true) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF || player.mediaItemCount == 0) return
        if (player.hasNextMediaItem()) return
        val last = player.currentMediaItem?.mediaId ?: return
        autoplayJob = scope.launch {
            val radio = runCatching { withContext(Dispatchers.IO) { deps.youTubeMusic.radio(last) } }.getOrNull() ?: return@launch
            if (player.currentMediaItem?.mediaId != last || player.hasNextMediaItem()) return@launch
            val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
            val fresh = radio.items.filter { it.id !in have }.distinctBy { it.id }.take(AUTOPLAY_COUNT)
            if (fresh.isNotEmpty()) player.addMediaItems(fresh.map { it.toMediaItem() })
        }
    }

    /** Tells the screens why playback stopped, in terms they can explain (see PlayerConnection). */
    private fun publishError(kind: String?) {
        val current = session.sessionExtras.getString(EXTRA_ERROR)
        if (current == kind) return
        session.setSessionExtras(android.os.Bundle().apply { kind?.let { putString(EXTRA_ERROR, it) } })
    }

    // ---- saving and restoring the queue ----

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            saveQueueNow()
        }
    }

    private fun saveQueueNow() {
        if (!::player.isInitialized) return
        val songs = (0 until player.mediaItemCount).map { QueueStore.SavedSong.from(player.getMediaItemAt(it).toSong()) }
        val saved = QueueStore.Saved(
            songs = songs,
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
        scope.launch(Dispatchers.IO) { queueStore.save(saved) }
    }

    private fun restoreQueue() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { queueStore.load() } ?: return@launch
            if (saved.songs.isEmpty() || player.mediaItemCount > 0 || !isActive) return@launch
            player.setMediaItems(
                saved.songs.map { it.toSong().toMediaItem() },
                saved.index.coerceIn(0, saved.songs.lastIndex),
                saved.positionMs,
            )
            player.shuffleModeEnabled = saved.shuffle
            player.repeatMode = saved.repeatMode
            player.prepare()
        }
    }

    internal companion object {
        const val EXTRA_ERROR = "frequency.error"
        const val ERROR_BLOCKED = "blocked"
        const val ERROR_UNAVAILABLE = "unavailable"
        const val ROOT_ID = "root"
        const val SAVE_DEBOUNCE_MS = 1_500L
        const val AUTOPLAY_COUNT = 20
    }
}
