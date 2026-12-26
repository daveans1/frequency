package com.daveans.frequency.core.design.music

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.withPages

/** An extra row in a song's options sheet that only makes sense where it was opened. */
data class SongOptionExtra(
    val label: String,
    val icon: ImageVector,
    /** A short state shown at the row's end, such as "Off" or "160 kbps". */
    val value: String? = null,
    val onClick: () -> Unit,
)

/**
 * What any screen can do with music: play, open pages, show a song's options, share, and show
 * a message with Undo. The app implements it once and provides it through [LocalMusicActions],
 * so feature screens never depend on each other.
 */
interface MusicActions {
    fun play(songs: List<Song>, startIndex: Int = 0, source: QueueSource? = null, shuffle: Boolean = false)

    /** Plays [song] now, then fills the queue with similar songs. */
    fun startRadio(song: Song)

    /** Plays a YouTube playlist, such as an artist's radio or shuffle. */
    fun playPlaylist(playlistId: String, source: QueueSource, shuffle: Boolean = false)

    fun playNext(song: Song)
    fun addToQueue(song: Song)

    fun showSongOptions(song: Song, extras: List<SongOptionExtra> = emptyList(), fromPlayer: Boolean = false)

    /**
     * Options for any item: a song's sheet, or play, queue, save and share for an album, playlist or
     * artist. [fromPage]: opened from the item's own page, so the row that opens it is left out.
     */
    fun showItemOptions(item: BrowseItem, fromPage: Boolean = false) {
        if (item is SongItem) showSongOptions(item.song)
    }

    /** A song's details: artists, album, length, whether it's saved on the phone, and its id. */
    fun showSongDetails(song: Song) {}

    /** Opens the "Add to playlist" sheet for these songs. */
    fun addToPlaylist(songs: List<Song>)

    fun openAlbum(id: String)
    fun openArtist(id: String)

    /** Opens the artist of a song or album, asking which one when several of them have a page. */
    fun chooseArtist(artists: List<ArtistRef>) {
        artists.withPages().firstOrNull()?.id?.let(::openArtist)
    }
    fun openPlaylist(id: String)
    fun openMood(browseId: String, params: String?, title: String)

    /** Opens a shelf on its own page: everything on it, or YouTube Music's full page behind it. */
    fun openShelf(shelf: Shelf)
    fun openSource(source: QueueSource)

    fun share(title: String, url: String)

    /** Saves songs for offline listening (refuses with a message at the storage limit). */
    fun download(songs: List<Song>)

    /** Deletes a song's offline copy, with Undo. */
    fun removeDownload(song: Song)

    /**
     * Asks what to save before downloading: for one song, the song or its music video; for
     * several, the songs, with their music videos as an option. Shows the size, the storage
     * left and the network first.
     */
    fun chooseDownload(songs: List<Song>) = download(songs)

    /** Deletes a saved music video; the song's own download stays. */
    fun removeVideoDownload(video: DownloadedVideo) {}

    /** Starts a failed music video download again. */
    fun retryVideoDownload(video: DownloadedVideo) {}

    /** Pauses or resumes the music videos still downloading. */
    fun setVideoDownloadsPaused(paused: Boolean) {}

    /** Cancels every music video download that hasn't finished. */
    fun cancelVideoDownloads() {}

    /** Plays [songs] as their music videos (saved ones play from the phone). */
    fun playVideos(songs: List<Song>, startIndex: Int = 0, source: QueueSource? = null) = play(songs, startIndex, source)

    /** Settings › Downloads and storage: the storage limit and the Wi-Fi rule. */
    fun openDownloadSettings() {}

    fun openDownloads()

    /** Listening history, in the Library tab. */
    fun openHistory()

    /** A short message; with [onUndo], an Undo action for 5 seconds. */
    fun showMessage(message: String, onUndo: (() -> Unit)? = null)
}

val LocalMusicActions = staticCompositionLocalOf<MusicActions> { error("MusicActions not provided") }

/** What the person marked "Not interested". Screens leave it out of whatever they suggest. */
val LocalNotInterested = compositionLocalOf { NotInterested.NONE }

/** Which songs are downloaded or downloading, for markers and the Download / Remove action. */
@Immutable
data class DownloadsView(
    val states: Map<String, DownloadState> = emptyMap(),
    /** Progress from 0 to 1 of downloads in flight. */
    val progress: Map<String, Float> = emptyMap(),
    /** Music videos saved or saving, by video id. */
    val videos: Map<String, DownloadedVideo> = emptyMap(),
) {
    /** The music video saved or saving for [songId], if any. */
    fun videoFor(songId: String): DownloadedVideo? = videos.values.firstOrNull { it.song.id == songId }

    fun isDownloaded(songId: String) = states[songId] == DownloadState.Done
    fun isPending(songId: String) = states[songId] == DownloadState.Queued || states[songId] == DownloadState.Downloading
}

val LocalDownloads = compositionLocalOf { DownloadsView() }

/** Opens an item from a list: songs play with their neighbours, anything else opens its page. */
fun MusicActions.open(item: BrowseItem, neighbours: List<BrowseItem> = listOf(item), source: QueueSource? = null) {
    when (item) {
        is SongItem -> {
            val songs = neighbours.filterIsInstance<SongItem>().map { it.song }
            play(songs, songs.indexOfFirst { it.id == item.id }.coerceAtLeast(0), source)
        }
        is AlbumItem -> openAlbum(item.id)
        is ArtistItem -> openArtist(item.id)
        is PlaylistItem -> openPlaylist(item.id)
    }
}

object ShareLinks {
    fun song(id: String) = "https://music.youtube.com/watch?v=$id"
    fun playlist(id: String) = "https://music.youtube.com/playlist?list=$id"
    fun album(browseId: String) = "https://music.youtube.com/browse/$browseId"
    fun artist(id: String) = "https://music.youtube.com/channel/$id"
}

/** A long press anywhere: a song shows its options, an album, playlist or artist shows theirs. */
fun MusicActions.longPress(item: BrowseItem) = showItemOptions(item)
