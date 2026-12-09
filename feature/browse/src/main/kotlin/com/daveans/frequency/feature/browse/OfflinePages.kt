package com.daveans.frequency.feature.browse

import com.daveans.frequency.core.innertube.AlbumPage
import com.daveans.frequency.core.innertube.PlaylistPage
import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Remembers each album and YouTube playlist that was opened online: its details and song order,
 * a few kilobytes at most. Offline, the page is rebuilt from these and the songs that are
 * downloaded. Playlists made on the phone and Liked songs live in the database and need none of this.
 */
class OfflinePages(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    internal data class Entry(
        val title: String,
        val artistNames: List<String> = emptyList(),
        val artistIds: List<String?> = emptyList(),
        val author: String? = null,
        val year: Int? = null,
        val thumbnailUrl: String? = null,
        val songIds: List<String>,
    )

    internal fun saveAlbum(page: AlbumPage) = write(
        ALBUMS,
        page.album.id,
        Entry(
            title = page.album.title,
            artistNames = page.album.artists.map { it.name },
            artistIds = page.album.artists.map { it.id },
            year = page.album.year,
            thumbnailUrl = page.album.thumbnailUrl,
            songIds = page.songs.map { it.id },
        ),
    )

    /** Saved under the id the page was opened with, which may differ from the page's own ("VL…"). */
    internal fun savePlaylist(id: String, page: PlaylistPage) = write(
        PLAYLISTS,
        id,
        Entry(
            title = page.playlist.title,
            author = page.author,
            thumbnailUrl = page.playlist.thumbnailUrl,
            songIds = page.songs.map { it.id },
        ),
    )

    /** The album from its downloaded songs, in its track order when it was opened online before. */
    internal fun album(id: String, downloaded: List<Song>, saved: Album?): AlbumPage? {
        val entry = read(ALBUMS, id)
        val songs = ordered(downloaded.filter { it.album?.id == id }, entry?.songIds)
        val first = songs.firstOrNull() ?: return null
        val album = entry?.let { e ->
            Album(id, e.title, e.artistNames.mapIndexed { i, name -> ArtistRef(e.artistIds.getOrNull(i), name) }, e.year, e.thumbnailUrl)
        } ?: saved ?: Album(id, first.album?.title.orEmpty(), first.artists, thumbnailUrl = first.thumbnailUrl)
        return AlbumPage(album, songs, playlistId = null, subtitle = null, description = null, otherVersions = emptyList())
    }

    /** The playlist's downloaded songs; only known for a playlist that was opened online before. */
    internal fun playlist(id: String, downloaded: List<Song>): PlaylistPage? {
        val entry = read(PLAYLISTS, id) ?: return null
        val inList = entry.songIds.toSet()
        val songs = ordered(downloaded.filter { it.id in inList }, entry.songIds)
        if (songs.isEmpty()) return null
        return PlaylistPage(Playlist(id, entry.title, thumbnailUrl = entry.thumbnailUrl), entry.author, subtitle = null, songs, continuation = null)
    }

    private fun ordered(songs: List<Song>, order: List<String>?): List<Song> {
        val rank = order.orEmpty().withIndex().associate { it.value to it.index }
        return songs.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    private fun write(kind: String, id: String, entry: Entry) {
        runCatching {
            val folder = File(dir, kind).apply { mkdirs() }
            val file = fileFor(kind, id)
            val tmp = File(folder, file.name + ".tmp")
            tmp.writeText(json.encodeToString(Entry.serializer(), entry))
            tmp.renameTo(file)
            prune(folder)
        }
    }

    private fun read(kind: String, id: String): Entry? = runCatching {
        val file = fileFor(kind, id)
        if (file.exists()) json.decodeFromString(Entry.serializer(), file.readText()) else null
    }.getOrNull()

    /** The covers of every saved page, so they can be kept for offline. Reads files: call off the main thread. */
    fun thumbnails(): List<String> = listOf(ALBUMS, PLAYLISTS).flatMap { kind ->
        File(dir, kind).listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { file ->
            runCatching { json.decodeFromString(Entry.serializer(), file.readText()).thumbnailUrl }.getOrNull()
        }
    }

    /** Ids are letters, digits, '_' and '-'; anything else is replaced to keep a safe file name. */
    private fun fileFor(kind: String, id: String) = File(File(dir, kind), id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    private fun prune(folder: File) {
        val files = folder.listFiles { f -> f.name.endsWith(".json") } ?: return
        if (files.size <= MAX_PER_KIND) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_PER_KIND).forEach { it.delete() }
    }

    private companion object {
        const val ALBUMS = "albums"
        const val PLAYLISTS = "playlists"
        const val MAX_PER_KIND = 500
    }
}
