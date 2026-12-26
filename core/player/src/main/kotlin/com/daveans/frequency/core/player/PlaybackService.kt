package com.daveans.frequency.core.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.daveans.frequency.core.innertube.StreamUnavailableException
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.without
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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

    /** The song whose video got fresh links after an error; a second failure plays it as a song. */
    private var retriedSongId: String? = null

    /** The song that was started over in another format, so it can't go back and forth. */
    private var reformattedSongId: String? = null

    /** Tries a song again by itself after every streaming method was refused. */
    private var blockedJob: Job? = null
    private var blockedTries = 0

    private lateinit var deps: PlaybackDependencies

    /** Whether the current queue item is already in history, so a pause and resume doesn't count twice. */
    private var recorded = false
    private var autoplayJob: Job? = null

    /** Whether the queue is in its shuffled arrangement, and the song order to restore after. */
    private var queueShuffled = false
    private var unshuffledIds: List<String> = emptyList()

    /** Waits for the current song to play a while before it counts as a listen on YouTube. */
    private var listenJob: Job? = null

    // ---- what the screens learn through session extras ----
    private var errorKind: String? = null
    private var sleepAtMs: Long = 0
    private var sleepEndOfSong = false
    private var sleepJob: Job? = null

    // ---- volume: normalizing and fades ----
    private var fadeJob: Job? = null

    /** The current song started by itself after the last one ended, so it fades in. */
    private var fadeInCurrent = false

    /** The built-in equalizer on the player's audio session; null when the phone has none. */
    private var equalizer: Equalizer? = null

    // ---- music videos ----

    /** Music videos play as videos. Follows the setting, and changes at once with the Song/Video switch. */
    private var playVideos = false
    private var storedPlayVideos: Boolean? = null

    /** Songs whose video wouldn't play this session; they play as songs. */
    private val videoFailed = mutableSetOf<String>()

    /** Songs whose video failed for want of a connection; tried again when one comes back. */
    private val videoOffline = mutableSetOf<String>()

    /** Songs being looked up for a linked music video, and lookups that failed (tried again once online). */
    private val lookingUp = mutableSetOf<String>()
    private val lookupFailed = mutableSetOf<String>()

    /** A song switched between song and video: the same play goes on, so it isn't counted again. */
    private var switchingSongId: String? = null

    /** Someone is looking at the video (Now playing is open), so the picture is worth loading. */
    private var videoShown = false

    /** What the screens were last told about [soundOnly]. */
    private var publishedSoundOnly = false

    override fun onCreate() {
        super.onCreate()
        deps = (application as PlaybackDependencies.Provider).playbackDependencies
        streams = StreamDataSourceFactory(this, deps)
        queueStore = QueueStore(this)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(QueueMediaSourceFactory(streams.create(), streams.forVideos()))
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
        // Shuffle rearranges the queue itself (see shuffleQueue), so the player always plays it in order.
        player.setShuffleOrder(UnshuffledShuffleOrder(0))
        // A music video's picture loads only while someone is looking (see setVideoShown).
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        player.addListener(PlayerListener())

        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            intent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        session = MediaLibrarySession.Builder(this, SessionPlayer(player), LibraryCallback())
            .apply { openApp?.let { setSessionActivity(it) } }
            // Covers for the notification and lock screen come through the app's image loader,
            // with its cache and offline copies, instead of a fresh download each time.
            .setBitmapLoader(CacheBitmapLoader(ArtworkLoader(this, scope) { url -> deps.loadArtwork(url) }))
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            },
        )
        restoreQueue()

        // Audio settings apply as soon as they change.
        streams.onLoudness = { songId -> scope.launch { if (currentStreamKey() == songId) applyVolume() } }
        streams.onResolved = { songId ->
            scope.launch {
                if (currentStreamKey() == songId) {
                    applyVolume()
                    publishExtras()
                }
            }
        }
        scope.launch {
            deps.settings.collect { settings ->
                player.skipSilenceEnabled = settings.skipSilence
                applyVolume()
                updateFadeTicker()
                applyEqualizer()
                if (settings.playVideos != storedPlayVideos) {
                    storedPlayVideos = settings.playVideos
                    playVideos = settings.playVideos
                }
                applyPlayMode()
            }
        }
        openEqualizerSession()
        setUpEqualizer()
        publishExtras()
        watchNetwork()
        // The heart follows likes made anywhere: the player screen, a list, or a sync.
        scope.launch {
            deps.likedSongIds.collect {
                updateNotificationButtons()
                publishNowPlaying()
            }
        }
    }

    /** Likes or unlikes the playing song, from the notification or a widget. */
    private fun toggleLikeCurrent() {
        val song = player.currentMediaItem?.toSong() ?: return
        val liked = song.id !in deps.likedSongIds.value
        deps.setLiked(song, liked)
        updateNotificationButtons(likedOverride = liked)
        publishNowPlaying(likedOverride = liked)
    }

    /** Tells the app's widgets what's playing. Called on changes only, so widgets never poll. */
    private fun publishNowPlaying(likedOverride: Boolean? = null) {
        if (!::player.isInitialized) return
        val song = player.currentMediaItem?.toSong()
        val liked = likedOverride ?: (song != null && song.id in deps.likedSongIds.value)
        runCatching { deps.onNowPlayingChanged(NowPlaying(song, player.playWhenReady, liked)) }
    }

    // ---- home screen widgets ----

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (WidgetCommands.isWidgetAction(action)) {
            // A widget tap starts this service as a foreground service, which must call
            // startForeground within seconds or Android closes the app. Keep that promise at once,
            // before any waiting: restoring the queue or fetching songs can take longer.
            startWidgetForeground()
            // With the app closed, no controller has connected yet, so the session isn't added
            // and Media3 would never show (or start in the foreground with) its notification.
            if (!isSessionAdded(session)) addSession(session)
            handleWidgetCommand(action!!)
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** A tap on a widget, once the saved queue is back. */
    private fun handleWidgetCommand(action: String) {
        scope.launch {
            restoreJob?.join()
            when (action) {
                WidgetCommands.ACTION_TOGGLE -> when {
                    player.mediaItemCount == 0 -> quickPlay(QuickPlay.Liked)
                    player.playWhenReady && player.playerError == null -> player.pause()
                    else -> resume()
                }
                WidgetCommands.ACTION_NEXT -> if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                WidgetCommands.ACTION_PREVIOUS -> player.seekToPrevious()
                WidgetCommands.ACTION_LIKE -> toggleLikeCurrent()
                else -> WidgetCommands.quickPlayOf(action)?.let { quickPlay(it) }
            }
            if (player.mediaItemCount > 0) {
                // The real player notification takes the placeholder's place (same id): in the
                // foreground while playing, a normal notification when paused.
                onUpdateNotification(session, player.playWhenReady)
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
                Toast.makeText(this@PlaybackService, R.string.widget_nothing_to_play, Toast.LENGTH_LONG).show()
                stopSelf()
            }
        }
    }

    private fun resume() {
        if (player.playbackState == Player.STATE_IDLE || player.playerError != null) player.prepare()
        player.play()
    }

    /** Starts a Quick play tile's music, shuffled. Last played resumes the saved queue. */
    private suspend fun quickPlay(kind: QuickPlay) {
        if (kind == QuickPlay.LastPlayed) {
            if (player.mediaItemCount > 0) return resume()
            return quickPlay(QuickPlay.Liked)
        }
        val songs = withTimeoutOrNull(QUICK_PLAY_TIMEOUT_MS) { runCatching { deps.quickPlaySongs(kind) }.getOrNull() }.orEmpty()
        if (songs.isEmpty()) return
        setShuffle(false)
        player.setMediaItems(songs.map { playModeFor(it.toMediaItem()) }, songs.indices.random(), 0L)
        setShuffle(true)
        player.prepare()
        player.play()
    }

    /**
     * A short-lived notification that meets the foreground promise of a widget tap. It uses the
     * player notification's id, so the player notification replaces it instead of adding a second.
     */
    private fun startWidgetForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(WIDGET_CHANNEL, getString(R.string.widget_channel), NotificationManager.IMPORTANCE_MIN),
        )
        val notification = Notification.Builder(this, WIDGET_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.widget_starting))
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notification)
            }
        }
    }

    /**
     * Like and Repeat on the playing notification (and the lock screen), next to previous, play and
     * next. The heart is filled for a liked song; the repeat icon shows off, queue or one song.
     */
    private fun updateNotificationButtons(likedOverride: Boolean? = null) {
        val songId = player.currentMediaItem?.mediaId
        val liked = likedOverride ?: (songId != null && songId in deps.likedSongIds.value)
        val like = CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(getString(if (liked) R.string.notification_unlike else R.string.notification_like))
            .setSessionCommand(SessionCommand(COMMAND_LIKE, Bundle.EMPTY))
            .setEnabled(songId != null)
            .build()
        val (icon, label) = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.string.notification_repeat_all
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.string.notification_repeat_one
            else -> CommandButton.ICON_REPEAT_OFF to R.string.notification_repeat_off
        }
        val repeat = CommandButton.Builder(icon)
            .setDisplayName(getString(label))
            .setSessionCommand(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
            .build()
        session.setCustomLayout(listOf(like, repeat))
    }

    // ---- a bad connection: say so, and pick up again when it's back ----

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /** When a connection comes back after playback stopped on a network error, play resumes by itself. */
    private fun watchNetwork() {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                scope.launch {
                    // Moving between Wi-Fi and mobile data can start or stop videos (Videos on Wi-Fi only),
                    // and videos that failed while offline get another go.
                    videoOffline.clear()
                    lookupFailed.clear()
                    publishExtras()
                    applyPlayMode()
                    lookUpVideos()
                    if (errorKind == ERROR_NETWORK && player.playerError != null) {
                        player.prepare()
                        player.play()
                    }
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }.onSuccess { networkCallback = callback }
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
        networkCallback?.let { cb -> runCatching { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(cb) } }
        closeEqualizerSession()
        runCatching { equalizer?.release() }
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
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_REPEAT_MODE_CHANGED)) updateNotificationButtons()
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                // Switching between song and video keeps the same play going.
                val switched = switchingSongId != null && player.currentMediaItem?.mediaId == switchingSongId
                switchingSongId = null
                if (!switched) {
                    retriedSongId = null
                    reformattedSongId = null
                    stopRetrying()
                    recorded = false
                    listenJob?.cancel()
                }
                applyVolume()
                publishExtras()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                // Not from inside the listener: changing the queue here confuses the media session.
                scope.launch {
                    applyPlayMode()
                    lookUpVideos()
                }
            }
            if (events.contains(Player.EVENT_VIDEO_SIZE_CHANGED)) publishExtras()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) updateFadeTicker()
            // A saved song's format is known once its audio track opens.
            if (events.contains(Player.EVENT_TRACKS_CHANGED)) publishExtras()
            if (events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                openEqualizerSession()
                setUpEqualizer()
                publishExtras()
            }
            // A play counts once the song actually starts.
            val item = player.currentMediaItem
            if (player.isPlaying && item != null && !recorded) {
                recorded = true
                val song = item.toSong()
                runCatching { deps.onSongPlayed(song) }
                watchListen(item.mediaId, song)
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) maybeAutoplay()
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                publishNowPlaying()
            }
            if (player.isPlaying) stopRetrying()
            if (player.isPlaying || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) publishError(null)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            fadeInCurrent = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // "End of song" sleep timer: the player paused itself at the end of the song.
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepEndOfSong) {
                player.pauseAtEndOfMediaItems = false
                sleepEndOfSong = false
                publishExtras()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val songId = player.currentMediaItem?.mediaId ?: return
            val unavailable = error.findCause<StreamUnavailableException>()?.kind
            val playingVideo = player.currentMediaItem?.localConfiguration?.uri?.playingVideoId()
            if (playingVideo != null) {
                val refused = error.findCause<HttpDataSource.InvalidResponseCodeException>()?.responseCode
                if (refused != null && MethodSwitchingDataSource.isRefusal(refused) && retriedSongId != songId) {
                    retriedSongId = songId
                    streams.invalidateVideo(playingVideo, player.currentMediaItem!!.localConfiguration!!.uri.videoMaxHeight())
                    player.prepare()
                    player.play()
                    return
                }
                // The video won't play: carry on with the song from the same moment. A downloaded
                // song plays even offline; otherwise the song waits for the connection, which then
                // brings the video back.
                val offline = unavailable == StreamUnavailableException.Kind.Network || isNetworkError(error)
                if (offline) videoOffline += songId else videoFailed += songId
                publishError(null)
                switchCurrent(playModeFor(player.currentMediaItem!!), prepare = true)
                return
            }
            // The method that works now has the song in another format: load it from the start, and
            // go on from the same moment.
            if (error.findCause<FormatChangedException>() != null && reformattedSongId != songId) {
                reformattedSongId = songId
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { streams.forgetCached(songId) } }
                    if (player.playerError != null && player.currentMediaItem?.mediaId == songId) player.prepare()
                }
                return
            }
            when (unavailable) {
                // The song itself is gone: move on to the next one.
                StreamUnavailableException.Kind.Removed -> {
                    publishError(ERROR_UNAVAILABLE)
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
                }
                StreamUnavailableException.Kind.AgeRestricted -> publishError(ERROR_AGE_RESTRICTED)
                StreamUnavailableException.Kind.Blocked -> retryBlocked(songId)
                // Otherwise the error stays on the player, and the screen shows it with Try again.
                else -> publishError(
                    if (unavailable == StreamUnavailableException.Kind.Network || isNetworkError(error)) ERROR_NETWORK else null,
                )
            }
        }
    }

    /**
     * Every method was refused. YouTube often gives way moments later, so all of them are tried
     * again by themselves, further and further apart. The first times the screens only show the
     * song as loading; they say what's wrong once it lasts.
     */
    private fun retryBlocked(songId: String) {
        val quiet = blockedTries < QUIET_RETRIES
        publishError(if (quiet) ERROR_RETRYING else ERROR_BLOCKED)
        val wait = BLOCKED_RETRY_MS.getOrNull(blockedTries++) ?: return
        blockedJob?.cancel()
        blockedJob = scope.launch {
            delay(wait)
            val stillBlocked = player.playerError != null && player.currentMediaItem?.mediaId == songId
            // A song that was paused in the meantime waits for its play button.
            if (stillBlocked && (quiet || player.playWhenReady)) player.prepare()
        }
    }

    private fun stopRetrying() {
        blockedJob?.cancel()
        blockedJob = null
        blockedTries = 0
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(COMMAND_SLEEP, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_LIKE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_VIDEO_MODE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_VIDEO_SHOWN, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == COMMAND_SLEEP) {
                setSleepTimer(args.getInt(ARG_MINUTES, 0))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == COMMAND_LIKE) {
                toggleLikeCurrent()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == COMMAND_VIDEO_MODE) {
                setPlayVideos(args.getBoolean(ARG_ON))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == COMMAND_VIDEO_SHOWN) {
                setVideoShown(args.getBoolean(ARG_ON))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == COMMAND_REPEAT) {
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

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
                playModeFor(item.buildUpon().setUri(songUri(item.mediaId)).setCustomCacheKey(item.mediaId).build())
            }.toMutableList(),
        )

        /** The app's screens closed (or crashed) without saying the video is hidden. */
        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (controller.packageName == packageName) setVideoShown(false)
        }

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
            val fresh = radio.items.without(deps.settings.value.notInterested).filter { it.id !in have }.distinctBy { it.id }.take(AUTOPLAY_COUNT)
            if (fresh.isNotEmpty()) player.addMediaItems(fresh.map { playModeFor(it.toMediaItem()) })
        }
    }

    /** Tells the screens why playback stopped, in terms they can explain (see PlayerConnection). */
    private fun publishError(kind: String?) {
        if (errorKind == kind) return
        errorKind = kind
        publishExtras()
    }

    private class SavedAudio(
        val mimeType: String,
        val bitrate: Int,
        val averaged: Boolean,
        val bytes: Long,
        val sampleRate: Int,
        val channels: Int,
    )

    /**
     * What a downloaded song's file holds: its size from the download cache, its format from the
     * audio track the player opened. Null unless the whole song is saved on the phone.
     */
    private fun savedAudio(songId: String): SavedAudio? = runCatching {
        val cache = StreamDataSourceFactory.downloadCache(this)
        val declaredLength = ContentMetadata.getContentLength(cache.getContentMetadata(songId))
        val length = if (declaredLength > 0) cache.getCachedBytes(songId, 0, declaredLength) else cache.getCachedSpans(songId).sumOf { it.length }
        // The download cache holds only downloads; a song still downloading isn't saved yet.
        if (length <= 0 || (declaredLength > 0 && length < declaredLength)) return null
        val format = player.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
            ?.getTrackFormat(0)
        val durationMs = player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
        val declared = format?.bitrate?.takeIf { it > 0 } ?: format?.averageBitrate?.takeIf { it > 0 }
        val bitrate = declared ?: durationMs?.let { (length * 8_000 / it).toInt() } ?: 0
        SavedAudio(
            mimeType = format?.sampleMimeType ?: format?.containerMimeType ?: "audio/unknown",
            bitrate = bitrate,
            averaged = declared == null,
            bytes = length,
            sampleRate = format?.sampleRate?.takeIf { it > 0 } ?: 0,
            channels = format?.channelCount?.takeIf { it > 0 } ?: 0,
        )
    }.getOrNull()

    /** Everything screens read from the session: the error, the sleep timer and the audio session. */
    private fun publishExtras() {
        val soundOnly = soundOnly()
        publishedSoundOnly = soundOnly
        session.setSessionExtras(
            Bundle().apply {
                errorKind?.let { putString(EXTRA_ERROR, it) }
                if (sleepAtMs > 0) putLong(EXTRA_SLEEP_AT, sleepAtMs)
                if (sleepEndOfSong) putBoolean(EXTRA_SLEEP_END_OF_SONG, true)
                putInt(EXTRA_AUDIO_SESSION, player.audioSessionId)
                val item = player.currentMediaItem
                val songId = item?.mediaId
                val playingVideo = item?.localConfiguration?.uri?.playingVideoId()
                val video = playingVideo?.let { streams.videoFor(it, item.localConfiguration!!.uri.videoMaxHeight()) }
                val stream = if (playingVideo != null) video?.audio else songId?.let { streams.streamFor(it) }
                val saved = if (stream == null && songId != null && playingVideo == null) savedAudio(songId) else null
                val savedVideo = item?.let(::savedVideoOf)
                (item?.musicVideoId() ?: savedVideo?.videoId)?.let { putString(EXTRA_VIDEO_ID, it) }
                if (playVideos) putBoolean(EXTRA_VIDEO_WANTED, true)
                if (playingVideo != null) putBoolean(if (soundOnly) EXTRA_VIDEO_SOUND_ONLY else EXTRA_VIDEO_PLAYING, true)
                if (playVideos && songId != null && songId in videoFailed) putBoolean(EXTRA_VIDEO_FAILED, true)
                if (playVideos && songId != null && songId in videoOffline) putBoolean(EXTRA_VIDEO_OFFLINE, true)
                if (playVideos && waitingForWifi() && savedVideo == null) putBoolean(EXTRA_VIDEO_WAITING_FOR_WIFI, true)
                video?.takeUnless { soundOnly }?.let {
                    putInt(EXTRA_VIDEO_HEIGHT, it.video.height)
                    putString(EXTRA_VIDEO_MIME, it.video.mimeType)
                    putInt(EXTRA_VIDEO_BITRATE, it.video.bitrate)
                }
                if (stream != null) {
                    putString(EXTRA_STREAM_MIME, stream.format.mimeType)
                    putInt(EXTRA_STREAM_BITRATE, stream.format.bitrate)
                    putString(EXTRA_STREAM_SOURCE, stream.source)
                    stream.loudnessDb?.let { putDouble(EXTRA_STREAM_LOUDNESS, it) }
                } else if (saved != null) {
                    putString(EXTRA_STREAM_MIME, saved.mimeType)
                    putInt(EXTRA_STREAM_BITRATE, saved.bitrate)
                    putBoolean(EXTRA_STREAM_SAVED, true)
                    putBoolean(EXTRA_STREAM_BITRATE_AVERAGE, saved.averaged)
                    putLong(EXTRA_FILE_BYTES, saved.bytes)
                    putInt(EXTRA_SAMPLE_RATE, saved.sampleRate)
                    putInt(EXTRA_CHANNELS, saved.channels)
                    streams.loudness[songId]?.let { putDouble(EXTRA_STREAM_LOUDNESS, it) }
                }
                equalizer?.let { eq ->
                    runCatching {
                        val bands = eq.numberOfBands.toInt()
                        putIntArray(EXTRA_EQ_BANDS, IntArray(bands) { eq.getCenterFreq(it.toShort()) / 1000 })
                        putIntArray(EXTRA_EQ_LEVELS, IntArray(bands) { eq.getBandLevel(it.toShort()).toInt() })
                        val range = eq.bandLevelRange
                        putInt(EXTRA_EQ_MIN, range[0].toInt())
                        putInt(EXTRA_EQ_MAX, range[1].toInt())
                        putStringArrayList(
                            EXTRA_EQ_PRESETS,
                            ArrayList((0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }),
                        )
                    }
                }
            },
        )
    }

    // ---- music videos ----

    /** The key a playing item's stream details and loudness are kept under: its video, or the song. */
    private fun currentStreamKey(): String? {
        val item = player.currentMediaItem ?: return null
        return item.localConfiguration?.uri?.playingVideoId() ?: item.mediaId
    }

    private fun isMetered(): Boolean =
        (getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: false

    /** Videos are on, but held back on mobile data by Videos on Wi-Fi only. */
    private fun waitingForWifi(): Boolean = deps.settings.value.videoWifiOnly && isMetered()

    /** The item set to play as a video or as a song, as the switch, the settings and the network say. */
    private fun playModeFor(item: MediaItem): MediaItem {
        // A saved video plays from the phone: offline, on mobile data, at the height it was saved at.
        val saved = savedVideoOf(item)
        val video = (saved?.videoId ?: item.musicVideoId())?.takeIf {
            playVideos && item.mediaId !in videoFailed && (saved != null || (item.mediaId !in videoOffline && !waitingForWifi()))
        }
        return item.playingAs(video, saved?.height ?: deps.settings.value.videoQuality)
    }

    private fun savedVideoOf(item: MediaItem) =
        runCatching { Downloads.get(this).savedVideoFor(item.mediaId, item.musicVideoId()) }.getOrNull()

    /** The Song/Video switch: remembered in Settings, and applied to the queue at once. */
    private fun setPlayVideos(on: Boolean) {
        playVideos = on
        // Choosing Video again tries a video that failed before.
        if (on) player.currentMediaItem?.mediaId?.let { videoFailed -= it }
        runCatching { deps.setPlayVideos(on) }
        applyPlayMode()
        publishExtras()
    }

    /** Sets every queue item to play as a video or a song; the playing one carries on from where it is. */
    private fun applyPlayMode() {
        val count = player.mediaItemCount
        if (count == 0) return
        val current = player.currentMediaItemIndex.coerceIn(0, count - 1)
        val items = queueItems()
        val wanted = items.mapIndexed { i, item -> if (i == current) playingModeFor(item) else playModeFor(item) }
        fun changed(range: IntRange) = range.any { wanted[it].localConfiguration?.uri != items[it].localConfiguration?.uri }
        // Whole ranges at once: one queue change rather than one per song.
        if (changed(current + 1 until count)) player.replaceMediaItems(current + 1, count, wanted.subList(current + 1, count))
        if (changed(0 until current)) player.replaceMediaItems(0, current, wanted.subList(0, current))
        if (changed(current..current)) switchCurrent(wanted[current])
        updatePicture()
        if (soundOnly() != publishedSoundOnly) publishExtras()
    }

    /**
     * [playModeFor] for the item playing now. Going from its video to the song keeps the video's
     * sound and only drops the picture: the song is another stream, and loading it would pause
     * the music. The queue's other songs switch over, so the next one plays as a song.
     */
    private fun playingModeFor(item: MediaItem): MediaItem = playingItemAfterSwitch(item, playModeFor(item))

    /** The playing item goes on with its video's sound though it should play as a song. */
    private fun soundOnly(): Boolean {
        val item = player.currentMediaItem ?: return false
        return item.isPlayingVideo && !playModeFor(item).isPlayingVideo
    }

    /**
     * Puts [item] in place of the playing one and goes on from the same moment. A song and its
     * music video can differ in length, so the moment is the same time, not the same lyric.
     * [prepare] loads it again after an error; it then plays or stays paused as it was.
     */
    private fun switchCurrent(item: MediaItem, prepare: Boolean = false) {
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        val position = player.currentPosition.coerceAtLeast(0)
        switchingSongId = item.mediaId
        player.replaceMediaItem(index, item)
        if (player.currentMediaItemIndex == index) player.seekTo(index, position)
        if (prepare) player.prepare()
        publishExtras()
    }

    /**
     * Asks YouTube Music whether the playing song and the next one have a music video, so the
     * Song/Video switch can show and a video can start without a gap. Once per song.
     */
    private fun lookUpVideos() {
        val current = player.currentMediaItemIndex
        if (current < 0) return
        for (i in current..minOf(current + 1, player.mediaItemCount - 1)) {
            val item = player.getMediaItemAt(i)
            if (item.musicVideoId() != null || item.videoLookedUp || item.mediaId in lookupFailed) continue
            if (!lookingUp.add(item.mediaId)) continue
            val songId = item.mediaId
            scope.launch {
                val video = runCatching { withContext(Dispatchers.IO) { deps.youTubeMusic.musicVideoOf(songId) } }
                lookingUp -= songId
                if (video.isFailure) {
                    lookupFailed += songId
                    return@launch
                }
                for (j in 0 until player.mediaItemCount) {
                    val queued = player.getMediaItemAt(j)
                    if (queued.mediaId != songId || queued.videoLookedUp) continue
                    val isCurrent = j == player.currentMediaItemIndex
                    val known = queued.withLookedUpVideo(video.getOrNull())
                    val updated = if (isCurrent) playingModeFor(known) else playModeFor(known)
                    val newLink = updated.localConfiguration?.uri != queued.localConfiguration?.uri
                    if (isCurrent && newLink) switchCurrent(updated) else player.replaceMediaItem(j, updated)
                }
                if (player.currentMediaItem?.mediaId == songId) publishExtras()
            }
        }
    }

    /** Loads the picture only while it is on screen; otherwise the video's sound plays on alone. */
    private fun setVideoShown(shown: Boolean) {
        videoShown = shown
        updatePicture()
    }

    /** Switching the picture off leaves the sound's stream and its buffer alone, so nothing pauses. */
    private fun updatePicture() {
        val off = !videoShown || soundOnly()
        if (off == (C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes)) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off)
            .build()
    }

    // ---- sleep timer ----

    /** [minutes] > 0 pauses after that long, [SLEEP_END_OF_SONG] at the end of this song, 0 turns it off. */
    private fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepAtMs = 0
        sleepEndOfSong = false
        player.pauseAtEndOfMediaItems = false
        when {
            minutes == SLEEP_END_OF_SONG -> {
                sleepEndOfSong = true
                player.pauseAtEndOfMediaItems = true
            }
            minutes > 0 -> {
                sleepAtMs = System.currentTimeMillis() + minutes * 60_000L
                sleepJob = scope.launch {
                    delay(minutes * 60_000L)
                    player.pause()
                    sleepAtMs = 0
                    publishExtras()
                }
            }
        }
        publishExtras()
    }

    // ---- volume ----

    /**
     * Normalizing: YouTube says how much louder than its target each song is; turn louder songs
     * down to match (the player can't go above full volume). Fades multiply on top.
     */
    private fun applyVolume() {
        val settings = deps.settings.value
        val songId = currentStreamKey()
        val gain = if (settings.normalizeVolume && songId != null) {
            streams.loudness[songId]?.let { db -> 10.0.pow(-db / 20.0).toFloat().coerceIn(0.1f, 1f) } ?: 1f
        } else {
            1f
        }
        player.volume = gain * fadeFactor(settings.crossfadeSeconds)
    }

    /**
     * Fade between songs: the end of a song fades out over the chosen seconds, and the next one
     * fades in over half that when it follows on by itself. Seeking or skipping doesn't fade in.
     */
    private fun fadeFactor(seconds: Int): Float {
        if (seconds <= 0) return 1f
        val window = seconds * 1000L
        val position = player.currentPosition
        val duration = player.duration
        var factor = 1f
        if (duration > window * 2 && player.hasNextMediaItem()) {
            val left = duration - position
            if (left < window) factor = (left.toFloat() / window).coerceIn(0f, 1f)
        }
        if (fadeInCurrent && position < window / 2) {
            factor = minOf(factor, (position.toFloat() / (window / 2)).coerceIn(0.05f, 1f))
        }
        return factor
    }

    private fun updateFadeTicker() {
        val wanted = deps.settings.value.crossfadeSeconds > 0 && player.isPlaying
        if (!wanted) {
            fadeJob?.cancel()
            fadeJob = null
            applyVolume()
            return
        }
        if (fadeJob?.isActive == true) return
        fadeJob = scope.launch {
            while (isActive) {
                applyVolume()
                delay(FADE_TICK_MS)
            }
        }
    }

    // ---- the built-in equalizer ----

    private fun setUpEqualizer() {
        runCatching { equalizer?.release() }
        equalizer = runCatching { Equalizer(0, player.audioSessionId) }.getOrNull()
        applyEqualizer()
    }

    /** Applies the equalizer settings: a preset, or custom band levels. */
    private fun applyEqualizer() {
        val eq = equalizer ?: return
        val s = deps.settings.value
        runCatching {
            eq.enabled = s.equalizerEnabled
            if (s.equalizerPreset in 0 until eq.numberOfPresets) {
                eq.usePreset(s.equalizerPreset.toShort())
            } else {
                val range = eq.bandLevelRange
                s.equalizerLevels.forEachIndexed { band, level ->
                    if (band < eq.numberOfBands) eq.setBandLevel(band.toShort(), level.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
            }
        }
        publishExtras()
    }

    // ---- the phone's equalizer ----

    /** Lets the phone's own equalizer app attach to the player's audio. */
    private fun openEqualizerSession() {
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }

    private fun closeEqualizerSession() {
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName),
        )
    }

    // ---- saving and restoring the queue ----

    /**
     * Tells the app once [mediaId] has played for 30 seconds (or half of a shorter song), checked
     * every few seconds. A skip moves to another item and cancels the wait.
     */
    private fun watchListen(mediaId: String, song: Song) {
        listenJob?.cancel()
        listenJob = scope.launch {
            while (true) {
                delay(LISTEN_CHECK_MS)
                if (player.currentMediaItem?.mediaId != mediaId) return@launch
                val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                if (player.currentPosition >= minOf(LISTEN_AFTER_MS, duration / 2)) break
            }
            val played = player.currentPosition
            runCatching { deps.onSongListened(song, played) }
        }
    }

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
            unshuffledIds = if (player.shuffleModeEnabled) unshuffledIds else emptyList(),
            repeatMode = player.repeatMode,
        )
        scope.launch(Dispatchers.IO) { queueStore.save(saved) }
    }

    /**
     * Shuffle reorders the queue itself: the song playing now first, then every other song in a
     * random order. Up next then shows what really plays next, and songs added later (Play next,
     * Add to queue, autoplay) go where they were put. The player's own shuffle order left songs
     * out, placed new ones before the current song where they never played, and ended early.
     */
    /**
     * Turns shuffle on or off and rearranges the queue to match. The queue is rearranged only after
     * the player has told every listener about the shuffle change. Rearranging it from inside a
     * listener (as onShuffleModeEnabledChanged once did) let the media session read an old queue
     * with the new position and crash ("IllegalStateException" in PlayerInfo).
     */
    private fun setShuffle(enabled: Boolean) {
        player.shuffleModeEnabled = enabled
        if (enabled == queueShuffled) return
        queueShuffled = enabled
        if (enabled) shuffleQueue() else unshuffleQueue()
    }

    /**
     * The player the media session hands to the app's screens, the notification, Bluetooth and
     * widgets. Their shuffle button goes through [setShuffle], so it rearranges the queue safely.
     */
    private inner class SessionPlayer(player: Player) : ForwardingPlayer(player) {
        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) = setShuffle(shuffleModeEnabled)
    }

    private fun shuffleQueue() {
        val items = queueItems()
        unshuffledIds = items.map { it.mediaId }
        if (items.size < 2) return
        val current = player.currentMediaItemIndex.coerceIn(0, items.lastIndex)
        rearrange(current, before = emptyList(), after = items.filterIndexed { i, _ -> i != current }.shuffled())
    }

    /** Puts songs back in the order they had before shuffling; songs added since then follow them. */
    private fun unshuffleQueue() {
        val items = queueItems()
        val original = unshuffledIds
        unshuffledIds = emptyList()
        if (items.size < 2 || original.isEmpty()) return
        val current = player.currentMediaItemIndex.coerceIn(0, items.lastIndex)
        val rank = HashMap<String, Int>()
        original.forEachIndexed { i, id -> rank.putIfAbsent(id, i) }
        val ordered = items.withIndex().sortedBy { (i, item) -> rank[item.mediaId] ?: (original.size + i) }
        val at = ordered.indexOfFirst { it.index == current }
        rearrange(current, ordered.take(at).map { it.value }, ordered.drop(at + 1).map { it.value })
    }

    /**
     * Places [before] and [after] around the playing song without interrupting it. The new songs
     * go in before the old ones come out, so the playing song is never briefly the last one.
     */
    private fun rearrange(current: Int, before: List<MediaItem>, after: List<MediaItem>) {
        val count = player.mediaItemCount
        if (after.isNotEmpty()) player.addMediaItems(count, after)
        if (current + 1 < count) player.removeMediaItems(current + 1, count)
        if (current > 0) player.removeMediaItems(0, current)
        if (before.isNotEmpty()) player.addMediaItems(0, before)
    }

    private fun queueItems(): List<MediaItem> = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }

    private var restoreJob: Job? = null

    private fun restoreQueue() {
        restoreJob = scope.launch {
            val saved = withContext(Dispatchers.IO) { queueStore.load() } ?: return@launch
            if (saved.songs.isEmpty() || player.mediaItemCount > 0 || !isActive) return@launch
            player.setMediaItems(
                saved.songs.map { playModeFor(it.toSong().toMediaItem()) },
                saved.index.coerceIn(0, saved.songs.lastIndex),
                saved.positionMs,
            )
            // The saved queue is already in its shuffled order.
            queueShuffled = saved.shuffle
            unshuffledIds = if (saved.shuffle) saved.unshuffledIds else emptyList()
            player.shuffleModeEnabled = saved.shuffle
            player.repeatMode = saved.repeatMode
            player.prepare()
        }
    }

    internal companion object {
        const val EXTRA_ERROR = "frequency.error"
        const val EXTRA_SLEEP_AT = "frequency.sleepAt"
        const val EXTRA_SLEEP_END_OF_SONG = "frequency.sleepEndOfSong"
        const val EXTRA_AUDIO_SESSION = "frequency.audioSession"
        const val EXTRA_EQ_BANDS = "frequency.eqBands"
        const val EXTRA_STREAM_MIME = "frequency.streamMime"
        const val EXTRA_STREAM_BITRATE = "frequency.streamBitrate"
        const val EXTRA_STREAM_SOURCE = "frequency.streamSource"
        const val EXTRA_STREAM_LOUDNESS = "frequency.streamLoudness"
        const val EXTRA_STREAM_SAVED = "frequency.streamSaved"
        const val EXTRA_STREAM_BITRATE_AVERAGE = "frequency.streamBitrateAverage"
        const val EXTRA_FILE_BYTES = "frequency.fileBytes"
        const val EXTRA_SAMPLE_RATE = "frequency.sampleRate"
        const val EXTRA_CHANNELS = "frequency.channels"
        const val EXTRA_EQ_LEVELS = "frequency.eqLevels"
        const val EXTRA_EQ_MIN = "frequency.eqMin"
        const val EXTRA_EQ_MAX = "frequency.eqMax"
        const val EXTRA_EQ_PRESETS = "frequency.eqPresets"
        const val COMMAND_SLEEP = "frequency.sleep"
        const val COMMAND_LIKE = "frequency.like"
        const val COMMAND_REPEAT = "frequency.repeat"
        const val COMMAND_VIDEO_MODE = "frequency.videoMode"
        const val COMMAND_VIDEO_SHOWN = "frequency.videoShown"
        const val ARG_ON = "on"
        const val EXTRA_VIDEO_ID = "frequency.videoId"
        const val EXTRA_VIDEO_WANTED = "frequency.videoWanted"
        const val EXTRA_VIDEO_PLAYING = "frequency.videoPlaying"
        const val EXTRA_VIDEO_SOUND_ONLY = "frequency.videoSoundOnly"
        const val EXTRA_VIDEO_FAILED = "frequency.videoFailed"
        const val EXTRA_VIDEO_OFFLINE = "frequency.videoOffline"
        const val EXTRA_VIDEO_WAITING_FOR_WIFI = "frequency.videoWaitingForWifi"
        const val EXTRA_VIDEO_HEIGHT = "frequency.videoHeight"
        const val EXTRA_VIDEO_MIME = "frequency.videoMime"
        const val EXTRA_VIDEO_BITRATE = "frequency.videoBitrate"
        const val WIDGET_CHANNEL = "frequency.widget"
        const val QUICK_PLAY_TIMEOUT_MS = 3_000L
        const val ARG_MINUTES = "minutes"
        const val SLEEP_END_OF_SONG = -1
        const val FADE_TICK_MS = 100L
        const val ERROR_BLOCKED = "blocked"
        const val ERROR_UNAVAILABLE = "unavailable"
        const val ERROR_AGE_RESTRICTED = "age"

        /** Every method was refused a moment ago, and they are about to be tried again. */
        const val ERROR_RETRYING = "retrying"

        /** How long to wait before trying every method again, each time they were all refused. */
        val BLOCKED_RETRY_MS = longArrayOf(2_000, 6_000, 20_000, 60_000, 120_000)

        /** How many of those tries go by before the screens show an error. */
        const val QUIET_RETRIES = 2

        /** Offline, or a connection too weak to reach YouTube. */
        const val ERROR_NETWORK = "network"

        /** Media3's own codes for a connection that failed or timed out, or no network at all. */
        fun isNetworkError(error: PlaybackException): Boolean =
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                generateSequence<Throwable>(error) { it.cause }.any {
                    it is java.net.UnknownHostException || it is java.net.SocketTimeoutException || it is java.net.ConnectException
                }
        const val ROOT_ID = "root"
        const val SAVE_DEBOUNCE_MS = 1_500L
        const val LISTEN_CHECK_MS = 5_000L
        const val LISTEN_AFTER_MS = 30_000L
        const val AUTOPLAY_COUNT = 20
    }
}
