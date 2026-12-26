package com.daveans.frequency

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.PageOpenings
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.DownloadSizes
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.withPages
import com.daveans.frequency.core.model.without
import com.daveans.frequency.feature.browse.AlbumRoute
import com.daveans.frequency.feature.browse.ArtistRoute
import com.daveans.frequency.feature.browse.DownloadsRoute
import com.daveans.frequency.feature.browse.HistoryRoute
import com.daveans.frequency.feature.browse.MoodRoute
import com.daveans.frequency.feature.browse.OpenShelves
import com.daveans.frequency.feature.browse.PlaylistRoute
import com.daveans.frequency.feature.browse.ShelfRoute
import com.daveans.frequency.feature.settings.DownloadsStorageRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The options sheet's subject: a song and any extra rows from where it was opened. */
/** [fromPlayer]: opened from the player's More, so queue and like actions (already on the player) are left out. */
data class OptionsRequest(val song: Song, val extras: List<SongOptionExtra>, val fromPlayer: Boolean = false)

/**
 * The app's one implementation of [MusicActions]. Screens call it through LocalMusicActions;
 * it plays through the PlayerConnection, navigates, and shows the shared sheets and messages.
 */
class AppMusicActions(
    private val context: Context,
    private val container: AppContainer,
    private val navController: NavHostController,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    /** Runs what opens a page, closing the player and sheets first; Back from the page brings the player back. */
    private val openPage: (open: () -> Unit) -> Unit,
    /** Closes the player and sheets, and switches to the tab. */
    private val openTab: (Tab) -> Unit,
    /** Asks for the notification permission (Android 13+) the first time something downloads. */
    private val requestNotifications: () -> Unit,
    /** Which pages grow out of the cover or card that was tapped. */
    private val pageOpenings: PageOpenings,
) : MusicActions {

    enum class Tab { Home, Search, Library }

    /** The song whose options sheet is open, if any. */
    var options by mutableStateOf<OptionsRequest?>(null)

    /** The album, playlist or artist whose options sheet is open, if any. */
    var itemOptions by mutableStateOf<BrowseItem?>(null)

    /** That sheet was opened from the item's own page. */
    var itemOptionsFromPage by mutableStateOf(false)
        private set

    /** The song whose details sheet is open, if any. */
    var songInfo by mutableStateOf<Song?>(null)

    /** The artists of a song or album, while the person picks which one to open. */
    var artistChoice by mutableStateOf<List<ArtistRef>?>(null)

    /** Songs waiting for the person to pick a playlist. */
    var addingToPlaylist by mutableStateOf<List<Song>?>(null)

    /** Songs waiting for the person to choose what to download (see DownloadSheet). */
    var downloadChoice by mutableStateOf<List<Song>?>(null)

    private val player get() = container.playerConnection
    private var messageJob: Job? = null

    override fun play(songs: List<Song>, startIndex: Int, source: QueueSource?, shuffle: Boolean) =
        player.play(songs, startIndex, source, shuffle)

    override fun startRadio(song: Song) {
        player.play(listOf(song), 0, QueueSource(context.getString(R.string.radio_title, song.title), QueueSource.Kind.Radio))
        scope.launch {
            runCatching { container.youTubeMusic.radio(song.id) }
                .onSuccess { page ->
                    player.append(page.items.without(notInterested).filter { it.id != song.id })
                }
        }
    }

    override fun playPlaylist(playlistId: String, source: QueueSource, shuffle: Boolean) {
        scope.launch {
            runCatching {
                if (playlistId.startsWith("RD")) {
                    // A mix is YouTube Music's own pick, so what was marked "Not interested" stays out.
                    container.youTubeMusic.next(null, playlistId).items.without(notInterested.onArtist(source.id))
                }
                else container.youTubeMusic.playlist(playlistId, maxPages = 3).songs
            }.onSuccess { songs ->
                if (songs.isEmpty()) showMessage(context.getString(R.string.play_failed))
                else player.play(songs, 0, source, shuffle)
            }.onFailure { showMessage(context.getString(R.string.play_failed)) }
        }
    }

    override fun playNext(song: Song) {
        player.playNext(song)
        showMessage(context.getString(R.string.options_playing_next))
    }

    override fun addToQueue(song: Song) {
        player.addToQueue(song)
        showMessage(context.getString(R.string.options_added_to_queue))
    }

    override fun showSongOptions(song: Song, extras: List<SongOptionExtra>, fromPlayer: Boolean) {
        options = OptionsRequest(song, extras, fromPlayer)
    }

    override fun showItemOptions(item: BrowseItem, fromPage: Boolean) {
        if (item is SongItem) return showSongOptions(item.song)
        itemOptionsFromPage = fromPage
        itemOptions = item
    }

    private val notInterested get() = container.settings.value.notInterested

    /** Stops suggesting [item] anywhere, and takes it out of what's playing, with Undo. */
    fun markNotInterested(item: BrowseItem) {
        container.updateNotInterested { it + item }
        if (item is SongItem) container.lookUpNotInterested(item.id)
        val marked = NotInterested() + item
        val removed = player.removeUpcoming(marked::hides)
        if (player.state.value.current?.let(marked::hides) == true) player.next()
        val done = when (item) {
            is AlbumItem -> R.string.not_interested_album_done
            is ArtistItem -> R.string.not_interested_artist_done
            else -> R.string.not_interested_done
        }
        showMessage(context.getString(done)) {
            container.updateNotInterested { it - item }
            player.putBack(removed)
        }
    }

    /** Lets [item] be suggested again. */
    fun suggestAgain(item: BrowseItem) {
        container.updateNotInterested { it - item }
        showMessage(context.getString(R.string.suggest_again_done)) { container.updateNotInterested { it + item } }
    }

    override fun showSongDetails(song: Song) {
        songInfo = song
    }

    /** Loads the songs of an album or playlist, then runs [block]; says so when nothing loads. */
    fun withSongs(item: BrowseItem, block: (List<Song>) -> Unit) {
        scope.launch {
            val songs = runCatching { songsOf(item) }.getOrDefault(emptyList())
            if (songs.isEmpty()) showMessage(context.getString(R.string.play_failed)) else block(songs)
        }
    }

    /** An album's or playlist's songs: from YouTube Music, or for an album offline, its downloaded songs. */
    private suspend fun songsOf(item: BrowseItem): List<Song> {
        val library = container.libraryRepository
        return when (item) {
            is SongItem -> listOf(item.song)
            is AlbumItem -> runCatching { container.youTubeMusic.album(item.id).songs }
                .getOrElse { container.downloadRepository.done().first().filter { it.album?.id == item.id } }
            is PlaylistItem -> when {
                item.id == PlaylistRoute.LIKED -> library.likedSongs().first()
                LibraryRepository.isLocalPlaylist(item.id) -> library.playlistSongs(item.id).first()
                item.id.startsWith("RD") -> container.youTubeMusic.next(null, item.id).items.without(notInterested)
                else -> container.youTubeMusic.playlist(item.id, maxPages = 3).songs
            }
            is ArtistItem -> emptyList()
        }
    }

    fun playNextAll(songs: List<Song>) {
        player.playNext(songs)
        showMessage(context.getString(R.string.options_playing_next))
    }

    fun addAllToQueue(songs: List<Song>) {
        player.addToQueue(songs)
        showMessage(context.getString(R.string.options_added_to_queue))
    }

    /** An artist's songs shuffled, or their radio, from their page. */
    fun playArtist(artistId: String, radio: Boolean) {
        scope.launch {
            val page = runCatching { container.youTubeMusic.artist(artistId) }.getOrNull()
            val playlistId = if (radio) page?.radioPlaylistId else page?.shufflePlaylistId
            if (page == null || playlistId == null) {
                showMessage(context.getString(R.string.play_failed))
                return@launch
            }
            val source = if (radio) {
                QueueSource(context.getString(R.string.radio_title, page.artist.name), QueueSource.Kind.Radio, artistId)
            } else {
                QueueSource(page.artist.name, QueueSource.Kind.Artist, artistId)
            }
            playPlaylist(playlistId, source, shuffle = !radio)
        }
    }

    override fun addToPlaylist(songs: List<Song>) {
        addingToPlaylist = songs
    }

    private fun navigate(route: Any) = openPage {
        val from = navController.currentBackStackEntry?.id
        navController.navigate(route)
        navController.currentBackStackEntry?.let { pageOpenings.opened(it.id, from) }
    }

    override fun openAlbum(id: String) = navigate(AlbumRoute(id))
    override fun openArtist(id: String) = navigate(ArtistRoute(id))
    override fun chooseArtist(artists: List<ArtistRef>) {
        val open = artists.withPages()
        if (open.size > 1) artistChoice = open else super.chooseArtist(open)
    }
    override fun openPlaylist(id: String) =
        if (id == PlaylistRoute.LIKED || LibraryRepository.isLocalPlaylist(id)) inLibrary(PlaylistRoute(id)) else navigate(PlaylistRoute(id))
    override fun openMood(browseId: String, params: String?, title: String) = navigate(MoodRoute(browseId, params, title))
    override fun openShelf(shelf: Shelf) {
        val id = shelf.moreBrowseId
        when {
            // Some "More" links are a playlist, an album or an artist: open those pages directly.
            id != null && id.startsWith("VL") -> openPlaylist(id.removePrefix("VL"))
            id != null && id.startsWith("MPREb") -> openAlbum(id)
            id != null && id.startsWith("UC") && shelf.moreParams == null -> openArtist(id)
            else -> navigate(ShelfRoute(OpenShelves.put(shelf), shelf.title, id, shelf.moreParams, showHidden = onHiddenPage()))
        }
    }

    /**
     * Whether the page on screen is one the person went to although it, or its artist, is marked "Not
     * interested". Everything on it shows, so a list opened from it should be whole too.
     */
    private fun onHiddenPage(): Boolean {
        val entry = navController.currentBackStackEntry ?: return false
        return entry.destination.hasRoute<AlbumRoute>() ||
            (entry.destination.hasRoute<ArtistRoute>() && notInterested.onArtist(entry.toRoute<ArtistRoute>().id).isEmpty)
    }

    override fun openHistory() = inLibrary(HistoryRoute)

    /**
     * Pages that belong to the library (liked songs, playlists made here, downloads, history) open
     * on top of the tab they were opened from, like every other page, so Back returns there.
     * They used to jump to the Library tab first, and Back then landed on Library instead of
     * where the person came from (David's report, 12 December 2026).
     */
    private fun inLibrary(route: Any) = navigate(route)

    override fun openSource(source: QueueSource) {
        val id = source.id
        when (source.kind) {
            QueueSource.Kind.Album -> id?.let(::openAlbum)
            QueueSource.Kind.Artist -> id?.let(::openArtist)
            QueueSource.Kind.Playlist -> id?.let(::openPlaylist)
            QueueSource.Kind.LikedSongs -> openPlaylist(PlaylistRoute.LIKED)
            QueueSource.Kind.History -> openHistory()
            QueueSource.Kind.Radio -> if (id != null && id.startsWith("UC")) openArtist(id)
            QueueSource.Kind.Search -> openTab(Tab.Search)
            QueueSource.Kind.Home, QueueSource.Kind.Mood -> openTab(Tab.Home)
            QueueSource.Kind.Downloads -> openDownloads()
        }
    }

    override fun share(title: String, url: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .putExtra(Intent.EXTRA_TEXT, url)
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun download(songs: List<Song>) = downloadSongsAndVideos(songs, emptyList(), 0)

    override fun chooseDownload(songs: List<Song>) {
        if (songs.isNotEmpty()) downloadChoice = songs
    }

    /** Saves the music videos of [songs] (each paired with its video id) at [height] lines. */
    fun downloadVideos(songs: List<Pair<Song, String>>, height: Int) = downloadSongsAndVideos(emptyList(), songs, height)

    /** The bulk sheet's Download: [songs] as songs and [videos] as music videos, with one message. */
    fun downloadSongsAndVideos(songs: List<Song>, videos: List<Pair<Song, String>>, height: Int) {
        if (songs.isEmpty() && videos.isEmpty()) return
        requestNotifications()
        val refused = listOfNotNull(
            songs.takeIf { it.isNotEmpty() }?.let { container.downloads.add(it) },
            videos.takeIf { it.isNotEmpty() }?.let { container.downloads.addVideos(it, height) },
        )
        if (refused.isNotEmpty()) {
            showLimitReached()
            return
        }
        val started = when {
            videos.isEmpty() && songs.size == 1 -> context.getString(R.string.download_started)
            videos.isEmpty() -> context.resources.getQuantityString(R.plurals.download_started_many, songs.size, songs.size)
            songs.isEmpty() -> context.resources.getQuantityString(R.plurals.download_videos_started, videos.size, videos.size)
            else -> context.getString(
                R.string.download_songs_and_videos_started,
                context.resources.getQuantityString(R.plurals.download_started_many, songs.size, songs.size),
                context.resources.getQuantityString(R.plurals.download_videos_count, videos.size, videos.size),
            )
        }
        announceDownload(
            started,
            addedBytes = songs.sumOf { DownloadSizes.song(it.durationMs) } + videos.sumOf { (song, _) -> DownloadSizes.video(song.durationMs, height) },
        )
    }

    override fun removeVideoDownload(video: DownloadedVideo) {
        container.downloads.removeVideo(video.videoId)
        showMessage(context.getString(R.string.download_video_removed)) { downloadVideos(listOf(video.song to video.videoId), video.height) }
    }

    override fun retryVideoDownload(video: DownloadedVideo) {
        downloadVideos(listOf(video.song to video.videoId), video.height)
    }

    override fun setVideoDownloadsPaused(paused: Boolean) = container.downloads.setVideosPaused(paused)

    override fun cancelVideoDownloads() {
        container.downloads.cancelUnfinishedVideos()
        showMessage(context.getString(R.string.download_videos_cancelled))
    }

    override fun playVideos(songs: List<Song>, startIndex: Int, source: QueueSource?) {
        if (songs.isEmpty()) return
        player.setPlayVideos(true)
        player.play(songs, startIndex, source)
    }

    override fun openDownloadSettings() = navigate(DownloadsStorageRoute)

    /** Downloads are full: says so, with a way to the limit. */
    private fun showLimitReached() {
        showAction(context.getString(R.string.download_limit_reached), context.getString(R.string.download_change_limit)) {
            openDownloadSettings()
        }
    }

    /**
     * Says a download started. When it waits for Wi-Fi, or will take downloads past 80% of the
     * limit, says that instead, with a way to the setting, so nothing looks stuck or surprises later.
     */
    private fun announceDownload(started: String, addedBytes: Long) {
        val settings = container.settings.value
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val limit = settings.downloadLimitMb * 1024 * 1024
        val after = container.downloads.bytesUsed() + addedBytes
        when {
            settings.downloadWifiOnly && cm.isActiveNetworkMetered -> showAction(
                context.getString(R.string.download_waiting_wifi),
                context.getString(R.string.download_settings),
            ) { openDownloadSettings() }
            after >= limit * NEAR_LIMIT -> showAction(
                context.getString(
                    R.string.download_near_limit,
                    started,
                    Formatter.formatShortFileSize(context, after.coerceAtMost(limit)),
                    Formatter.formatShortFileSize(context, limit),
                ),
                context.getString(R.string.download_change_limit),
            ) { openDownloadSettings() }
            else -> showMessage(started)
        }
    }

    /** A message with an action other than Undo; it stays as long as an Undo message. */
    private fun showAction(message: String, actionLabel: String, onAction: () -> Unit) {
        messageJob?.cancel()
        snackbar.currentSnackbarData?.dismiss()
        messageJob = scope.launch {
            val dismiss = launch {
                delay(ACTION_MS)
                snackbar.currentSnackbarData?.dismiss()
            }
            val result = snackbar.showSnackbar(message = message, actionLabel = actionLabel, duration = SnackbarDuration.Indefinite)
            dismiss.cancel()
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }

    override fun removeDownload(song: Song) {
        container.downloads.remove(song.id)
        showMessage(context.getString(R.string.download_removed)) { download(listOf(song)) }
    }

    override fun openDownloads() = inLibrary(DownloadsRoute)

    /**
     * A plain message goes after 2 seconds; one with Undo stays 5 (the design's Undo window).
     * A new message replaces the last.
     */
    override fun showMessage(message: String, onUndo: (() -> Unit)?) {
        messageJob?.cancel()
        snackbar.currentSnackbarData?.dismiss()
        messageJob = scope.launch {
            val dismiss = launch {
                delay(if (onUndo != null) UNDO_WINDOW_MS else PLAIN_MS)
                snackbar.currentSnackbarData?.dismiss()
            }
            val result = snackbar.showSnackbar(
                message = message,
                actionLabel = onUndo?.let { context.getString(R.string.undo) },
                duration = SnackbarDuration.Indefinite,
            )
            dismiss.cancel()
            if (result == SnackbarResult.ActionPerformed) onUndo?.invoke()
        }
    }

    private companion object {
        const val UNDO_WINDOW_MS = 5_000L
        const val PLAIN_MS = 2_000L

        /** Messages with a link to Settings stay a little longer than Undo, to read and reach. */
        const val ACTION_MS = 6_000L

        /** Share of the storage limit past which a download warns. */
        const val NEAR_LIMIT = 0.8
    }
}
