package com.daveans.frequency.core.database

import androidx.room.withTransaction
import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.HistoryEntry
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** A local playlist as lists show it. */
data class LocalPlaylist(
    val id: String,
    val title: String,
    val songCount: Int,
    val thumbnailUrl: String?,
    val updatedAt: Long,
)

/** A YouTube Music playlist saved to the library. */
data class SavedPlaylist(val playlist: Playlist, val author: String?, val savedAt: Long)

/**
 * The person's library on this phone: liked songs, local playlists, saved albums, artists and
 * playlists, and listening history. Every list is a Flow, so screens update as it changes.
 */
class LibraryRepository(private val db: FrequencyDatabase) {
    private val songs = db.songDao()
    private val playlists = db.playlistDao()
    private val saved = db.savedDao()
    private val history = db.historyDao()

    // ---- songs and likes ----

    fun likedCount(): Flow<Int> = songs.observeLikedCount()

    fun likedSongs(): Flow<List<Song>> = songs.observeLiked().map { rows -> rows.map { it.toSong() } }

    fun likedIds(): Flow<Set<String>> = songs.observeLikedIds().map { it.toSet() }

    fun isLiked(songId: String): Flow<Boolean> = songs.observeIsLiked(songId).map { it == true }

    suspend fun setLiked(song: Song, liked: Boolean) {
        db.withTransaction {
            val existing = songs.get(song.id)
            songs.upsert(song.toEntity(existing).copy(likedAt = if (liked) System.currentTimeMillis() else null))
        }
    }

    /** Stores the song's details without touching its like. */
    private suspend fun remember(song: Song) {
        songs.upsert(song.toEntity(songs.get(song.id)))
    }

    // ---- local playlists ----

    fun playlists(): Flow<List<LocalPlaylist>> = playlists.observeAll().map { rows ->
        rows.map { LocalPlaylist(it.id, it.title, it.songCount, it.thumbnailUrl, it.updatedAt) }
    }

    fun playlistTitle(id: String): Flow<String?> = playlists.observe(id).map { it?.title }

    fun playlistSongs(id: String): Flow<List<Song>> = playlists.observeSongs(id).map { rows -> rows.map { it.toSong() } }

    suspend fun createPlaylist(title: String, firstSongs: List<Song> = emptyList()): String {
        val id = LOCAL_PREFIX + UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        db.withTransaction {
            playlists.insert(PlaylistEntity(id = id, title = title.trim(), createdAt = now, updatedAt = now))
            firstSongs.forEach { addToPlaylistInTransaction(id, it) }
        }
        return id
    }

    suspend fun renamePlaylist(id: String, title: String) = playlists.rename(id, title.trim(), System.currentTimeMillis())

    suspend fun deletePlaylist(id: String) = db.withTransaction {
        playlists.deleteAllSongs(id)
        playlists.deletePlaylist(id)
    }

    private suspend fun writeOrder(id: String, songIds: List<String>) {
        songIds.forEachIndexed { index, songId -> playlists.setPosition(id, songId, index) }
    }

    /** Adds songs to the end. Returns how many were new to the playlist. */
    suspend fun addToPlaylist(id: String, songsToAdd: List<Song>): Int = db.withTransaction {
        val added = songsToAdd.count { addToPlaylistInTransaction(id, it) }
        playlists.touch(id, System.currentTimeMillis())
        added
    }

    private suspend fun addToPlaylistInTransaction(id: String, song: Song): Boolean {
        remember(song)
        val position = playlists.lastPosition(id) + 1
        return playlists.insertSong(PlaylistSongEntity(id, song.id, position, System.currentTimeMillis())) != -1L
    }

    suspend fun removeFromPlaylist(id: String, songId: String) = db.withTransaction {
        playlists.removeSong(id, songId)
        playlists.touch(id, System.currentTimeMillis())
    }

    /** Puts a removed song back where it was (Undo). */
    suspend fun restoreToPlaylist(id: String, song: Song, index: Int) = db.withTransaction {
        addToPlaylistInTransaction(id, song)
        val order = playlists.songIds(id).toMutableList()
        order.remove(song.id)
        order.add(index.coerceIn(0, order.size), song.id)
        writeOrder(id, order)
    }

    suspend fun reorderPlaylist(id: String, songIds: List<String>) = db.withTransaction {
        writeOrder(id, songIds)
        playlists.touch(id, System.currentTimeMillis())
    }

    // ---- saved albums, artists and playlists ----

    fun savedAlbums(): Flow<List<Album>> = saved.observeAlbums().map { rows -> rows.map { it.toAlbum() } }

    fun savedArtists(): Flow<List<Artist>> = saved.observeArtists().map { rows ->
        rows.map { Artist(id = it.id, name = it.name, thumbnailUrl = it.thumbnailUrl) }
    }

    fun savedPlaylists(): Flow<List<SavedPlaylist>> = saved.observePlaylists().map { rows ->
        rows.map { SavedPlaylist(Playlist(id = it.id, title = it.title, thumbnailUrl = it.thumbnailUrl), it.author, it.savedAt) }
    }

    fun isAlbumSaved(id: String): Flow<Boolean> = saved.observeAlbumSaved(id)
    fun isArtistSaved(id: String): Flow<Boolean> = saved.observeArtistSaved(id)
    fun isPlaylistSaved(id: String): Flow<Boolean> = saved.observePlaylistSaved(id)

    suspend fun setAlbumSaved(album: Album, save: Boolean) {
        if (!save) return saved.removeAlbum(album.id)
        saved.saveAlbum(
            SavedAlbumEntity(
                id = album.id,
                title = album.title,
                artistsText = album.artists.joinToString(", ") { it.name },
                artistIds = album.artists.joinToString(LIST_SEPARATOR) { it.id.orEmpty() },
                year = album.year,
                thumbnailUrl = album.thumbnailUrl,
                savedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun setArtistSaved(artist: Artist, save: Boolean) {
        if (!save) return saved.removeArtist(artist.id)
        saved.saveArtist(SavedArtistEntity(artist.id, artist.name, artist.thumbnailUrl, System.currentTimeMillis()))
    }

    suspend fun setPlaylistSaved(playlist: Playlist, author: String?, save: Boolean) {
        if (!save) return saved.removePlaylist(playlist.id)
        saved.savePlaylist(SavedPlaylistEntity(playlist.id, playlist.title, author, playlist.thumbnailUrl, System.currentTimeMillis()))
    }

    // ---- listening history ----

    fun history(limit: Int = 500): Flow<List<HistoryEntry>> = history.observeRecent(limit).map { rows ->
        rows.map { HistoryEntry(id = it.historyId, song = it.song.toSong(), playedAt = it.playedAt) }
    }

    fun recentlyPlayed(limit: Int): Flow<List<Song>> = history.observeRecentSongs(limit).map { rows -> rows.map { it.toSong() } }

    suspend fun recordPlay(song: Song, at: Long = System.currentTimeMillis()) = db.withTransaction {
        remember(song)
        history.insert(HistoryEntity(songId = song.id, playedAt = at))
    }

    suspend fun removeFromHistory(entry: HistoryEntry) = history.delete(entry.id)

    /** Undo for [removeFromHistory]. */
    suspend fun restoreToHistory(entry: HistoryEntry) {
        history.insert(HistoryEntity(id = entry.id, songId = entry.song.id, playedAt = entry.playedAt))
    }

    suspend fun clearHistory() = history.clear()

    // ---- people whose comments are hidden on this phone ----

    fun hiddenCommentAuthors(): Flow<List<HiddenCommentAuthorEntity>> = db.hiddenCommentAuthorDao().observeAll()

    suspend fun hideCommentAuthor(channelId: String, name: String) =
        db.hiddenCommentAuthorDao().hide(HiddenCommentAuthorEntity(channelId, name, System.currentTimeMillis()))

    suspend fun unhideCommentAuthor(channelId: String) = db.hiddenCommentAuthorDao().unhide(channelId)

    companion object {
        /** Ids of playlists made on this phone start with this, so they never clash with YouTube ids. */
        const val LOCAL_PREFIX = "local:"

        fun isLocalPlaylist(id: String) = id.startsWith(LOCAL_PREFIX)
    }
}

internal fun Song.toEntity(existing: SongEntity?): SongEntity = SongEntity(
    id = id,
    title = title,
    artistsText = artistsText,
    albumId = album?.id ?: existing?.albumId,
    albumTitle = album?.title ?: existing?.albumTitle,
    durationMs = durationMs ?: existing?.durationMs,
    thumbnailUrl = thumbnailUrl ?: existing?.thumbnailUrl,
    isVideo = isVideo,
    artistNames = artists.joinToString(LIST_SEPARATOR) { it.name },
    artistIds = artists.joinToString(LIST_SEPARATOR) { it.id.orEmpty() },
    likedAt = existing?.likedAt,
    addedAt = existing?.addedAt ?: System.currentTimeMillis(),
)

internal fun SongEntity.toSong(): Song {
    val names = artistNames?.split(LIST_SEPARATOR)
    val ids = artistIds?.split(LIST_SEPARATOR)
    val artists = names?.mapIndexed { i, name -> ArtistRef(ids?.getOrNull(i)?.ifEmpty { null }, name) }
        ?.filter { it.name.isNotEmpty() }
        ?: listOf(ArtistRef(null, artistsText)).filter { it.name.isNotEmpty() }
    return Song(
        id = id,
        title = title,
        artists = artists,
        album = if (albumId != null && albumTitle != null) AlbumRef(albumId, albumTitle) else null,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        isVideo = isVideo,
    )
}

private fun SavedAlbumEntity.toAlbum(): Album {
    val ids = artistIds?.split(LIST_SEPARATOR)
    val names = artistsText.split(", ")
    val artists = if (ids != null && ids.size == names.size) {
        names.mapIndexed { i, n -> ArtistRef(ids[i].ifEmpty { null }, n) }
    } else {
        listOf(ArtistRef(null, artistsText))
    }
    return Album(id = id, title = title, artists = artists, year = year, thumbnailUrl = thumbnailUrl)
}
