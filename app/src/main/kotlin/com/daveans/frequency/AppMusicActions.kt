package com.daveans.frequency

import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.feature.browse.OpenShelves
import com.daveans.frequency.feature.browse.ShelfRoute
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.feature.browse.AlbumRoute
import com.daveans.frequency.core.player.DownloadRefusal
import com.daveans.frequency.feature.browse.ArtistRoute
import com.daveans.frequency.feature.browse.DownloadsRoute
import com.daveans.frequency.feature.browse.HistoryRoute
import com.daveans.frequency.feature.browse.MoodRoute
import com.daveans.frequency.feature.browse.PlaylistRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private val onBeforeNavigate: () -> Unit,
    private val openTab: (Tab) -> Unit,
    /** Asks for the notification permission (Android 13+) the first time something downloads. */
    private val requestNotifications: () -> Unit,
) : MusicActions {

    enum class Tab { Home, Search, Library }

    /** The song whose options sheet is open, if any. */
    var options by mutableStateOf<OptionsRequest?>(null)

    /** Songs waiting for the person to pick a playlist. */
    var addingToPlaylist by mutableStateOf<List<Song>?>(null)

    private val player get() = container.playerConnection
    private var messageJob: Job? = null

    override fun play(songs: List<Song>, startIndex: Int, source: QueueSource?, shuffle: Boolean) =
        player.play(songs, startIndex, source, shuffle)

    override fun startRadio(song: Song) {
        player.play(listOf(song), 0, QueueSource(context.getString(R.string.radio_title, song.title), QueueSource.Kind.Radio))
        scope.launch {
            runCatching { container.youTubeMusic.radio(song.id) }
                .onSuccess { page ->
                    val skip = container.settings.value.notInterested.toSet() + song.id
                    player.append(page.items.filter { it.id !in skip })
                }
        }
    }

    override fun playPlaylist(playlistId: String, source: QueueSource, shuffle: Boolean) {
        scope.launch {
            runCatching {
                if (playlistId.startsWith("RD")) container.youTubeMusic.next(null, playlistId).items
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

    override fun addToPlaylist(songs: List<Song>) {
        addingToPlaylist = songs
    }

    private fun navigate(route: Any) {
        onBeforeNavigate()
        navController.navigate(route)
    }

    override fun openAlbum(id: String) = navigate(AlbumRoute(id))
    override fun openArtist(id: String) = navigate(ArtistRoute(id))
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
            else -> navigate(ShelfRoute(OpenShelves.put(shelf), shelf.title, id, shelf.moreParams))
        }
    }

    override fun openHistory() = inLibrary(HistoryRoute)

    /**
     * Pages that belong to the library (liked songs, playlists made here, downloads, history) open
     * on the Library tab, so the dock shows Library wherever they were opened from.
     */
    private fun inLibrary(route: Any) {
        onBeforeNavigate()
        openTab(Tab.Library)
        navController.navigate(route)
    }

    override fun openSource(source: QueueSource) {
        val id = source.id
        when (source.kind) {
            QueueSource.Kind.Album -> id?.let(::openAlbum)
            QueueSource.Kind.Artist -> id?.let(::openArtist)
            QueueSource.Kind.Playlist -> id?.let(::openPlaylist)
            QueueSource.Kind.LikedSongs -> openPlaylist(PlaylistRoute.LIKED)
            QueueSource.Kind.History -> openHistory()
            QueueSource.Kind.Radio -> if (id != null && id.startsWith("UC")) openArtist(id)
            QueueSource.Kind.Search -> { onBeforeNavigate(); openTab(Tab.Search) }
            QueueSource.Kind.Home, QueueSource.Kind.Mood -> { onBeforeNavigate(); openTab(Tab.Home) }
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

    override fun download(songs: List<Song>) {
        if (songs.isEmpty()) return
        requestNotifications()
        when (container.downloads.add(songs)) {
            DownloadRefusal.StorageLimit -> showMessage(context.getString(R.string.download_limit_reached))
            null -> {
                val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                val waitsForWifi = container.settings.value.downloadWifiOnly && cm.isActiveNetworkMetered
                showMessage(
                    when {
                        // Said plainly, so a download that waits for Wi-Fi doesn't look stuck.
                        waitsForWifi -> context.getString(R.string.download_waiting_wifi)
                        songs.size == 1 -> context.getString(R.string.download_started)
                        else -> context.resources.getQuantityString(R.plurals.download_started_many, songs.size, songs.size)
                    },
                )
            }
        }
    }

    override fun removeDownload(song: Song) {
        container.downloads.remove(song.id)
        showMessage(context.getString(R.string.download_removed)) { download(listOf(song)) }
    }

    override fun openDownloads() = inLibrary(DownloadsRoute)

    /** Messages stay 5 seconds (the design's Undo window), and a new one replaces the last. */
    override fun showMessage(message: String, onUndo: (() -> Unit)?) {
        messageJob?.cancel()
        snackbar.currentSnackbarData?.dismiss()
        messageJob = scope.launch {
            val dismiss = launch {
                delay(UNDO_WINDOW_MS)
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
    }
}
