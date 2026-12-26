package com.daveans.frequency

import android.app.Application
import android.graphics.Bitmap
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.component.videoThumbnail
import com.daveans.frequency.core.database.DownloadRepository
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.database.LyricsCache
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.datastore.AccountStore
import com.daveans.frequency.core.datastore.RemoteConfigRepository
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.datastore.StoredAccount
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.CommentSource
import com.daveans.frequency.core.innertube.ContentLocale
import com.daveans.frequency.core.innertube.InnerTube
import com.daveans.frequency.core.innertube.LrcLib
import com.daveans.frequency.core.innertube.NewPipeFallback
import com.daveans.frequency.core.innertube.PipedSource
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.YouTubeChannel
import com.daveans.frequency.core.innertube.YouTubeCommentSource
import com.daveans.frequency.core.innertube.YouTubeCookie
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.StreamQuality
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.core.model.without
import com.daveans.frequency.core.player.Downloads
import com.daveans.frequency.core.player.NowPlaying
import com.daveans.frequency.core.player.PlaybackDependencies
import com.daveans.frequency.core.player.PlayerConnection
import com.daveans.frequency.core.player.QuickPlay
import com.daveans.frequency.feature.browse.OfflinePages
import com.daveans.frequency.feature.player.LyricsRepository
import com.daveans.frequency.feature.settings.AccountActions
import com.daveans.frequency.feature.settings.SignInPage
import com.daveans.frequency.widget.WidgetUpdater
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FrequencyApplication : Application(), PlaybackDependencies.Provider, SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override val playbackDependencies: PlaybackDependencies get() = container

    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        container = AppContainer(this)
        container.appScope.launch { container.remoteConfig.refreshIfStale() }
        container.startWatchers()
        container.refreshAccount()
        // The weekly backup waits until start-up is long done.
        container.appScope.launch {
            delay(30_000)
            runCatching { container.backupManager.runWeeklyIfDue() }
            runCatching { container.updateManager.checkDailyIfDue() }
        }
    }

    /** Covers decoded at display size, memory cache capped at about 15% of app memory. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    SavedArtworkInterceptor(
                        store = { container.artwork },
                        loader = { SingletonImageLoader.get(context) },
                        scope = container.appScope,
                        online = { isOnline(context) },
                    ),
                )
                add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttpClient }))
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("images"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(120)
            .build()
}

/**
 * The app's shared objects, created once and only when first used. Plain constructor
 * injection keeps start-up fast and memory low; a DI library can come later if it earns its place.
 */
class AppContainer(private val application: Application) : PlaybackDependencies {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settingsRepository: SettingsRepository by lazy { SettingsRepository.create(application) }

    /** Settings as a value the player can read at any moment. */
    override val settings: StateFlow<UserSettings> by lazy {
        settingsRepository.settings.stateIn(appScope, SharingStarted.Eagerly, UserSettings())
    }

    fun updateNotInterested(change: (NotInterested) -> NotInterested) {
        appScope.launch { settingsRepository.update { it.copy(notInterested = change(it.notInterested)) } }
    }

    /**
     * Asks YouTube Music about a song marked "Not interested": its music video or song version, so
     * those are hidden with it, and its title when an older version of the app didn't keep one.
     */
    fun lookUpNotInterested(songId: String) {
        appScope.launch { songDetails(songId)?.let { found -> updateNotInterested { it.describe(found) } } }
    }

    /** Fills in the songs marked by a version of the app that only kept their ids. */
    suspend fun nameNotInterested() {
        val unnamed = settingsRepository.settings.first().notInterested.songs.filter { it.title.isBlank() }.map { it.id }
        // Newest first, a few at a time, so the list fills in from the top.
        unnamed.asReversed().chunked(LOOKUPS_AT_ONCE).forEach { ids ->
            val found = coroutineScope { ids.map { async { songDetails(it) } }.awaitAll() }.filterNotNull()
            if (found.isNotEmpty()) updateNotInterested { found.fold(it, NotInterested::describe) }
        }
    }

    private suspend fun songDetails(id: String): Song? =
        runCatching { youTubeMusic.next(id).items.firstOrNull { it.id == id } }.getOrNull()

    val database: FrequencyDatabase by lazy { FrequencyDatabase.create(application) }

    val downloadRepository: DownloadRepository by lazy { DownloadRepository(database) }
    val offlinePages: OfflinePages by lazy { OfflinePages(application.filesDir.resolve("offline-pages")) }

    val artwork: ArtworkStore by lazy { ArtworkStore(application.filesDir) }

    val lyricsCache: LyricsCache by lazy { LyricsCache(database) }

    val lrcLib: LrcLib by lazy { LrcLib(okHttpClient) }

    val lyrics: LyricsRepository by lazy { LyricsRepository(lyricsCache, lrcLib, youTubeMusic) }

    /** The download manager. Created on first use, on the main thread. */
    val downloads: Downloads get() = Downloads.get(application)

    val searchHistoryRepository: SearchHistoryRepository by lazy {
        SearchHistoryRepository(database.searchHistoryDao())
    }

    /** New versions from GitHub Releases. */
    val updateManager: UpdateManager by lazy {
        UpdateManager(application, { okHttpClient }, appScope, BuildConfig.VERSION_NAME)
    }

    /** Backup files and the weekly backup to a folder. */
    val backupManager: BackupManager by lazy { BackupManager(application, this) }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(database, syncing = { accountStore.account.value != null })
    }

    /** Two-way library sync and listen reports while signed in to YouTube Music. */
    val syncManager: SyncManager by lazy {
        SyncManager(
            appScope,
            { youTubeMusic },
            libraryRepository,
            accountStore,
            ListenQueue(File(application.filesDir, "pending-listens.json")),
            isOnline = { isOnline(application) },
        )
    }

    override val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val remoteConfig: RemoteConfigRepository by lazy { RemoteConfigRepository(application, okHttpClient) }

    /** The YouTube Music sign-in, encrypted on the phone. */
    val accountStore: AccountStore by lazy { AccountStore(application) }

    override val youTubeMusic: YouTubeMusic by lazy {
        val innerTube = InnerTube(okHttpClient)
        // Signed in, as the right profile, from the first request; later changes follow the store.
        innerTube.follow(accountStore.account.value)
        appScope.launch { accountStore.account.collect { innerTube.follow(it) } }
        YouTubeMusic(innerTube)
    }

    /** The YouTube profiles the signed-in Google account can use, for the account menu's channel switch. */
    private val _channels = MutableStateFlow<List<YouTubeChannel>>(emptyList())
    val channels: StateFlow<List<YouTubeChannel>> = _channels.asStateFlow()

    /** Sign in and out of YouTube Music, for the sign-in page and the account menu. */
    val accountActions: AccountActions = object : AccountActions {
        override suspend fun signIn(cookie: String, page: SignInPage?): Boolean {
            val signedIn = YouTubeCookie(cookie).takeIf { it.isSignedIn } ?: return false
            val tube = youTubeMusic.innerTube
            val before = tube.cookie
            val beforeIdentity = tube.identity
            val candidate = StoredAccount(cookie).withPage(page)
            tube.follow(candidate)
            val info = runCatching { youTubeMusic.accountInfo() }
            // A definite "not signed in" from YouTube Music means the cookie is no good. A network
            // failure keeps it, and the name and photo are filled in on the next start.
            if (info.isSuccess && info.getOrNull() == null) {
                tube.cookie = before
                tube.useIdentity(beforeIdentity)
                return false
            }
            val account = info.getOrNull()
            accountStore.save(candidate.copy(name = account?.name, handle = account?.handle, photoUrl = account?.photoUrl))
            syncManager.markExpired(false)
            // Settle the profile before the first sync, so the library comes from the right one.
            loadChannels()
            // The first sync merges: what's only on the phone goes up instead of being removed.
            syncManager.syncNow()
            return true
        }

        override suspend fun signOut() {
            syncManager.reset()
            _channels.value = emptyList()
            accountStore.clear()
        }

        override fun switchChannel(key: String) {
            appScope.launch {
                val channel = _channels.value.firstOrNull { it.key == key } ?: return@launch
                val latest = accountStore.account.value ?: return@launch
                if (latest.profileKnown && latest.isUsing(channel)) return@launch
                // Another channel has its own library: follow what YouTube Music has for it.
                accountStore.save(latest.withChannel(channel).copy(name = channel.name, handle = channel.handle, photoUrl = channel.photoUrl))
                refreshAccount()
            }
        }
    }

    /**
     * Lists the account's YouTube profiles, and for a sign-in from before profiles were kept,
     * settles which one it speaks for: the one YouTube Music has selected, or the only one. If
     * that turns out to be a channel, the next sync merges, so what the phone has goes up to it.
     */
    private suspend fun loadChannels() {
        val list = runCatching { youTubeMusic.channels() }.getOrNull() ?: return
        _channels.value = list
        val latest = accountStore.account.value ?: return
        if (latest.profileKnown) return
        val pick = list.singleOrNull() ?: list.firstOrNull { it.selected } ?: return
        val settled = latest.withChannel(pick)
        accountStore.save(if (pick.pageId != null) settled.copy(lastSyncAt = null) else settled)
    }

    /**
     * On start: settles which YouTube profile the sign-in speaks for, refreshes the signed-in name
     * and photo, which can change on YouTube, notices a sign-in YouTube no longer accepts, and
     * syncs the library.
     */
    fun refreshAccount() {
        if (accountStore.account.value == null) return
        appScope.launch {
            loadChannels()
            val stored = accountStore.account.value ?: return@launch
            val result = runCatching { youTubeMusic.accountInfo() }
            if (result.isFailure) return@launch syncManager.syncNow() // offline or a hiccup; sync tries anyway
            val info = result.getOrNull() ?: return@launch syncManager.markExpired(true)
            if (info.name != stored.name || info.handle != stored.handle || info.photoUrl != stored.photoUrl) {
                val latest = accountStore.account.value ?: return@launch
                accountStore.save(latest.copy(name = info.name, handle = info.handle, photoUrl = info.photoUrl))
            }
            syncManager.syncNow()
            syncManager.sendSavedListens()
        }
    }

    override val streamResolver: StreamResolver by lazy {
        StreamResolver(
            player = youTubeMusic::player,
            clientOrder = { remoteConfig.config.value.streamClientOrder },
            pinnedClient = { settings.value.pinnedStreamClient },
            fallback = NewPipeFallback(okHttpClient),
            piped = PipedSource(okHttpClient) { settings.value.pipedInstance },
            pipedEnabled = { PipedSource.normalize(settings.value.pipedInstance) != null },
        )
    }

    val playerConnection: PlayerConnection by lazy { PlayerConnection(application) }

    val commentSource: CommentSource by lazy { YouTubeCommentSource(youTubeMusic) }

    override val autoplayEnabled: Boolean get() = settings.value.autoplay

    override fun onSongPlayed(song: Song) {
        if (settings.value.historyPaused) return
        appScope.launch { libraryRepository.recordPlay(song) }
    }

    override val likedSongIds: StateFlow<Set<String>> by lazy {
        libraryRepository.likedSongs().map { songs -> songs.mapTo(HashSet()) { it.id } as Set<String> }
            .stateIn(appScope, SharingStarted.Eagerly, emptySet())
    }

    override fun setPlayVideos(on: Boolean) {
        appScope.launch { settingsRepository.update { it.copy(playVideos = on) } }
    }

    override fun setLiked(song: Song, liked: Boolean) {
        appScope.launch { libraryRepository.setLiked(song, liked) }
    }

    /** Redraws the home screen widgets when the player changes. */
    val widgetUpdater: WidgetUpdater by lazy { WidgetUpdater(application, appScope) { settings.value.glowWhilePlaying } }

    override fun onNowPlayingChanged(nowPlaying: NowPlaying) = widgetUpdater.publish(nowPlaying)

    /**
     * The notification and lock screen cover, through Coil like every other cover: a sharp copy
     * first, then the sizes the widget and the mini player already loaded, which are usually in
     * the cache. Offline, the saved copy answers (see SavedArtworkInterceptor).
     */
    override suspend fun loadArtwork(url: String): Bitmap? {
        val loader = SingletonImageLoader.get(application)
        val candidates = listOfNotNull(resizeThumbnail(url, NOTIFICATION_COVER_PX), url, resizeThumbnail(url, 120)).distinct()
        for (candidate in candidates) {
            val request = ImageRequest.Builder(application)
                .data(candidate)
                .size(NOTIFICATION_COVER_PX)
                .allowHardware(false)
                .build()
            val result = loader.execute(request) as? SuccessResult ?: continue
            return result.image.toBitmap()
        }
        return null
    }

    /**
     * The songs a Quick play tile starts. Offline, every tile plays downloads, since nothing else
     * can play without a connection.
     */
    override suspend fun quickPlaySongs(kind: QuickPlay): List<Song> {
        if (kind == QuickPlay.Downloads || !isOnline(application)) return downloadRepository.done().first()
        return when (kind) {
            QuickPlay.Liked -> libraryRepository.likedSongs().first()
            QuickPlay.DailyMix -> dailyMix()
            QuickPlay.Downloads, QuickPlay.LastPlayed -> emptyList()
        }
    }

    /** The same mix Home shows on its Daily Mix card. */
    private suspend fun dailyMix(): List<Song> {
        val playlists = youTubeMusic.home().shelves.flatMap { it.items }.filterIsInstance<PlaylistItem>()
        val hidden = settings.value.notInterested
        val mix = playlists.firstOrNull { it.title.contains("mix", ignoreCase = true) } ?: playlists.firstOrNull() ?: return emptyList()
        return if (mix.id.startsWith("RD")) youTubeMusic.next(null, mix.id).items.without(hidden) else youTubeMusic.playlist(mix.id, maxPages = 2).songs
    }

    override fun onSongListened(song: Song, playedMs: Long) {
        if (settings.value.historyPaused) return
        syncManager.reportListen(song, (playedMs / 1000).toInt())
    }

    /** The downloads storage limit, for the Downloads page. */
    val downloadLimitMb: StateFlow<Long> by lazy {
        settings.map { it.downloadLimitMb }.stateIn(appScope, SharingStarted.Eagerly, UserSettings().downloadLimitMb)
    }

    /** History pause as a flow for the history page. */
    val historyPaused: StateFlow<Boolean> by lazy {
        settings.map { it.historyPaused }.stateIn(appScope, SharingStarted.Eagerly, false)
    }

    /** The quality chosen for Wi-Fi or for mobile data; Auto is High unless the network is metered. */
    override fun currentQuality(): AudioQuality {
        val cm = application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val metered = cm.isActiveNetworkMetered
        val chosen = if (metered) settings.value.qualityMobile else settings.value.qualityWifi
        return when (chosen) {
            StreamQuality.High -> AudioQuality.High
            StreamQuality.Normal -> AudioQuality.Normal
            StreamQuality.Auto -> if (metered) AudioQuality.Normal else AudioQuality.High
        }
    }

    /**
     * Download changes are written one at a time, in the order they happen. Written in parallel,
     * a late "downloading" could land after "done" and leave a finished song looking stuck.
     */
    private val downloadWrites = Channel<suspend () -> Unit>(Channel.UNLIMITED).also { channel ->
        appScope.launch { for (write in channel) runCatching { write() } }
    }

    override fun onDownloadChanged(songId: String, song: Song?, state: DownloadState, bytes: Long) {
        downloadWrites.trySend { downloadRepository.record(song, songId, state, bytes) }
    }

    override fun onDownloadRemoved(songId: String) {
        downloadWrites.trySend { downloadRepository.remove(songId) }
    }

    /** What the connection allows; when it changes, covers that couldn't be fetched are tried again. */
    private val connection = MutableStateFlow(CoverFetch.None)

    /** With "Wi-Fi only" on, mobile data still brings small covers (a few kilobytes each) for what's kept. */
    private fun coverFetchNow(): CoverFetch = when {
        !isOnline(application) -> CoverFetch.None
        settings.value.downloadWifiOnly && !isUnmetered(application) -> CoverFetch.Light
        else -> CoverFetch.Full
    }

    /**
     * Keeps running parts in step with settings: content language and country for YouTube,
     * the Wi-Fi only rule for downloads, and "auto-download liked songs".
     */
    fun startWatchers() {
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // Plays heard offline go up to YouTube Music history once there's a connection again.
        val connectivity = application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (validated) syncManager.sendSavedListens()
                    connection.value = when {
                        !validated -> CoverFetch.None
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> CoverFetch.Full
                        else -> CoverFetch.Light
                    }
                }

                override fun onLost(network: Network) {
                    connection.value = CoverFetch.None
                }
            })
        }
        appScope.launch {
            settings.map { it.contentLanguage to it.contentCountry }.distinctUntilChanged().collect { (language, country) ->
                val phone = ContentLocale.fromSystem()
                youTubeMusic.innerTube.locale = ContentLocale(
                    hl = language?.takeIf { it.isNotBlank() } ?: phone.hl,
                    gl = country?.takeIf { it.length == 2 } ?: phone.gl,
                )
            }
        }
        mainScope.launch {
            settings.map { it.downloadWifiOnly }.distinctUntilChanged().collect { wifiOnly ->
                Downloads.peek()?.setWifiOnly(wifiOnly)
            }
        }
        // Covers of everything kept on the phone are saved so they show offline: on start, and
        // again a few seconds after the downloads, the library or the connection change.
        appScope.launch {
            delay(ARTWORK_START_DELAY_MS)
            val library = combine(
                downloadRepository.done(),
                libraryRepository.playlists(),
                libraryRepository.savedAlbums(),
                libraryRepository.savedArtists(),
                libraryRepository.savedPlaylists(),
            ) { done, local, albums, artists, playlists ->
                buildSet {
                    done.forEach { it.thumbnailUrl?.let(::add) }
                    local.forEach { it.thumbnailUrl?.let(::add) }
                    albums.forEach { it.thumbnailUrl?.let(::add) }
                    artists.forEach { it.thumbnailUrl?.let(::add) }
                    playlists.forEach { it.playlist.thumbnailUrl?.let(::add) }
                }
            }
            val photos = combine(accountStore.account, channels) { account, channels ->
                (channels.mapNotNull { it.photoUrl } + listOfNotNull(account?.photoUrl)).toSet()
            }
            // The download manager is made on the main thread.
            val videos = withContext(Dispatchers.Main) { downloads.videos }
                .map { saved -> saved.keys.mapTo(HashSet()) { videoThumbnail(it) } as Set<String> }
                .distinctUntilChanged()
            val liked = libraryRepository.likedSongs().map { songs -> songs.mapNotNullTo(HashSet()) { it.thumbnailUrl } as Set<String> }
            val allowed = combine(connection, settings.map { it.downloadWifiOnly }) { network, wifiOnly -> network to wifiOnly }.distinctUntilChanged()
            combine(library, photos, videos, liked) { covers, faces, frames, likes -> (faces + frames + covers) to likes }
                .combine(allowed) { covers, network -> covers to network }
                .distinctUntilChanged()
                .collectLatest { (covers, _) ->
                    val (essential, likes) = covers
                    delay(ARTWORK_SETTLE_MS)
                    val pages = withContext(Dispatchers.IO) { offlinePages.thumbnails() }
                    artwork.sync(essential, likes + pages, SingletonImageLoader.get(application), application) { coverFetchNow() }
                }
        }
        // Lyrics of downloads are saved with them, on any connection: shortly after a download is
        // added, and on start or when the connection comes back for any still missing.
        appScope.launch {
            delay(LYRICS_START_DELAY_MS)
            // An extra in the background: if the database can't be read, it must not take the app
            // down. The next start tries again.
            try {
                saveLyricsOfDownloads()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Frequency", "Saving lyrics of downloads stopped", e)
            }
        }
        // Liked songs download by themselves when the setting is on (checked on start and on each like).
        mainScope.launch {
            combine(
                settings.map { it.autoDownloadLiked }.distinctUntilChanged(),
                libraryRepository.likedSongs(),
                downloadRepository.states(),
            ) { enabled, liked, states -> if (enabled) liked.filter { it.id !in states } else emptyList() }
                .distinctUntilChanged()
                .collect { missing -> if (missing.isNotEmpty()) downloads.add(missing) }
        }
    }

    private suspend fun saveLyricsOfDownloads() {
        val offlineLyrics = OfflineLyrics(lyrics)
        // Only what is downloaded matters here, not each step of its progress.
        val songs = downloadRepository.all().map { list -> list.map { it.song } }
            .distinctUntilChangedBy { list -> list.map { it.id } }
        // The download manager is made on the main thread.
        val videos = withContext(Dispatchers.Main) { downloads.videos }.map { it.values.toList() }
            .distinctUntilChangedBy { list -> list.mapTo(HashSet()) { it.videoId } }
        val connected = connection.map { it != CoverFetch.None }.distinctUntilChanged()
        combine(songs, videos, connected) { saved, savedVideos, online -> Triple(saved, savedVideos, online) }
            .collectLatest { (saved, savedVideos, online) ->
                if (!online) return@collectLatest
                delay(LYRICS_SETTLE_MS)
                offlineLyrics.keepUp(saved, savedVideos) { isOnline(application) }
            }
    }
}

private const val ARTWORK_START_DELAY_MS = 20_000L
private const val ARTWORK_SETTLE_MS = 3_000L
private const val LYRICS_START_DELAY_MS = 10_000L
private const val LYRICS_SETTLE_MS = 2_000L

/** Sharp on the lock screen, small enough to pass to the notification and the media session. */
private const val NOTIFICATION_COVER_PX = 512

/** Songs asked about at the same time while naming older "Not interested" songs. */
private const val LOOKUPS_AT_ONCE = 4
