package com.daveans.frequency.core.database

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import java.io.File
import java.util.UUID

/** What an import from the old app brought over. */
data class OldAppImportResult(
    val likedSongs: Int,
    val playlists: Int,
    val savedAlbums: Int,
    val savedArtists: Int,
    val plays: Int,
)

/**
 * Reads the database inside the old Frequency app's backup file (`song.db`) and adds its
 * library to this one: liked songs, playlists made on the phone, saved YouTube playlists,
 * albums and artists, and listening history. Nothing already here is removed, and running it
 * twice does not duplicate anything except history plays.
 *
 * The old schema changed over many versions, so every column is looked up by name and a missing
 * one is skipped rather than failing the import.
 */
class OldAppImporter(private val db: FrequencyDatabase) {

    suspend fun import(oldDatabase: File): OldAppImportResult {
        val old = SQLiteDatabase.openDatabase(oldDatabase.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val artistsById = old.rows("SELECT * FROM artist") { c ->
                c.string("id")?.let { id -> id to OldArtist(id, c.string("name").orEmpty(), c.string("thumbnailUrl"), c.long("bookmarkedAt")) }
            }.filterNotNull().toMap()
            val songArtists = old.rows("SELECT * FROM song_artist_map ORDER BY position") { c ->
                val song = c.string("songId") ?: return@rows null
                val artist = c.string("artistId") ?: return@rows null
                song to artist
            }.filterNotNull().groupBy({ it.first }, { it.second })
            val songs = old.rows("SELECT * FROM song") { c ->
                val id = c.string("id") ?: return@rows null
                val title = c.string("title") ?: return@rows null
                val artists = songArtists[id].orEmpty().mapNotNull { artistsById[it] }
                val liked = c.long("liked")?.let { it != 0L } == true
                SongEntity(
                    id = id,
                    title = title,
                    artistsText = artists.joinToString(", ") { it.name },
                    albumId = c.string("albumId"),
                    albumTitle = c.string("albumName"),
                    durationMs = c.long("duration")?.takeIf { it > 0 }?.times(1000),
                    thumbnailUrl = c.string("thumbnailUrl"),
                    artistNames = artists.joinToString(LIST_SEPARATOR) { it.name },
                    artistIds = artists.joinToString(LIST_SEPARATOR) { if (it.id.startsWith("UC")) it.id else "" },
                    likedAt = if (liked) c.long("likedDate") ?: System.currentTimeMillis() else null,
                    addedAt = c.long("inLibrary") ?: System.currentTimeMillis(),
                )
            }.filterNotNull().associateBy { it.id }

            val playlists = old.rows("SELECT * FROM playlist") { c ->
                val id = c.string("id") ?: return@rows null
                OldPlaylist(
                    id = id,
                    name = c.string("name").orEmpty(),
                    browseId = c.string("browseId"),
                    bookmarkedAt = c.long("bookmarkedAt"),
                    thumbnailUrl = c.string("thumbnailUrl"),
                    createdAt = c.long("createdAt"),
                )
            }.filterNotNull()
            val playlistSongs = old.rows("SELECT * FROM playlist_song_map ORDER BY position") { c ->
                val playlist = c.string("playlistId") ?: return@rows null
                val song = c.string("songId") ?: return@rows null
                playlist to song
            }.filterNotNull().groupBy({ it.first }, { it.second })

            val albumArtists = old.rows("SELECT * FROM album_artist_map ORDER BY `order`") { c ->
                val album = c.string("albumId") ?: return@rows null
                val artist = c.string("artistId") ?: return@rows null
                album to artist
            }.filterNotNull().groupBy({ it.first }, { it.second })
            val albums = old.rows("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL") { c ->
                val id = c.string("id") ?: return@rows null
                val artists = albumArtists[id].orEmpty().mapNotNull { artistsById[it] }
                SavedAlbumEntity(
                    id = id,
                    title = c.string("title") ?: return@rows null,
                    artistsText = artists.joinToString(", ") { it.name },
                    artistIds = artists.joinToString(LIST_SEPARATOR) { it.id },
                    year = c.long("year")?.toInt(),
                    thumbnailUrl = c.string("thumbnailUrl"),
                    savedAt = c.long("bookmarkedAt") ?: System.currentTimeMillis(),
                )
            }.filterNotNull()

            val plays = old.rows("SELECT * FROM event ORDER BY timestamp DESC LIMIT $MAX_PLAYS") { c ->
                val song = c.string("songId") ?: return@rows null
                val at = c.long("timestamp") ?: return@rows null
                song to at
            }.filterNotNull()

            return write(songs, artistsById.values.toList(), playlists, playlistSongs, albums, plays)
        } finally {
            old.close()
        }
    }

    private suspend fun write(
        songs: Map<String, SongEntity>,
        artists: List<OldArtist>,
        playlists: List<OldPlaylist>,
        playlistSongs: Map<String, List<String>>,
        albums: List<SavedAlbumEntity>,
        plays: List<Pair<String, Long>>,
    ): OldAppImportResult = db.withTransaction {
        val songDao = db.songDao()
        val playlistDao = db.playlistDao()
        val saved = db.savedDao()
        val history = db.historyDao()

        // Only songs that something below refers to are copied, so the library stays tidy.
        val needed = buildSet {
            songs.values.filter { it.likedAt != null }.forEach { add(it.id) }
            playlists.filter { it.browseId == null }.forEach { p -> addAll(playlistSongs[p.id].orEmpty()) }
            plays.forEach { add(it.first) }
        }
        for (id in needed) {
            val incoming = songs[id] ?: continue
            val existing = songDao.get(id)
            songDao.upsert(
                if (existing == null) {
                    incoming
                } else {
                    existing.copy(likedAt = existing.likedAt ?: incoming.likedAt)
                },
            )
        }

        var playlistCount = 0
        for (p in playlists) {
            val ids = playlistSongs[p.id].orEmpty().filter { it in songs }.distinct()
            when {
                // Made on the phone: becomes a local playlist here.
                p.browseId == null && ids.isNotEmpty() && p.name.isNotBlank() -> {
                    val id = LibraryRepository.LOCAL_PREFIX + "old-" + UUID.nameUUIDFromBytes(p.id.toByteArray())
                    if (playlistDao.songIds(id).isEmpty()) {
                        val now = System.currentTimeMillis()
                        playlistDao.insert(PlaylistEntity(id, p.name.trim(), p.createdAt ?: now, now))
                        ids.forEachIndexed { i, songId -> playlistDao.insertSong(PlaylistSongEntity(id, songId, i, now)) }
                        playlistCount++
                    }
                }
                // A YouTube Music playlist that was saved: saved here too.
                p.browseId != null && p.bookmarkedAt != null -> {
                    val id = p.browseId.removePrefix("VL")
                    saved.savePlaylist(SavedPlaylistEntity(id, p.name, null, p.thumbnailUrl, p.bookmarkedAt))
                    playlistCount++
                }
            }
        }

        albums.forEach { saved.saveAlbum(it) }
        val savedArtists = artists.filter { it.bookmarkedAt != null && it.id.startsWith("UC") }
        savedArtists.forEach { saved.saveArtist(SavedArtistEntity(it.id, it.name, it.thumbnailUrl, it.bookmarkedAt!!)) }

        var playCount = 0
        for ((songId, at) in plays) {
            if (songDao.get(songId) == null) continue
            history.insert(HistoryEntity(songId = songId, playedAt = at))
            playCount++
        }

        OldAppImportResult(
            likedSongs = songs.values.count { it.likedAt != null },
            playlists = playlistCount,
            savedAlbums = albums.size,
            savedArtists = savedArtists.size,
            plays = playCount,
        )
    }

    private data class OldArtist(val id: String, val name: String, val thumbnailUrl: String?, val bookmarkedAt: Long?)

    private data class OldPlaylist(
        val id: String,
        val name: String,
        val browseId: String?,
        val bookmarkedAt: Long?,
        val thumbnailUrl: String?,
        val createdAt: Long?,
    )

    private companion object {
        const val MAX_PLAYS = 5_000
    }
}

/** Runs [query] and maps each row; a table that doesn't exist in this old version gives no rows. */
private fun <T> SQLiteDatabase.rows(query: String, map: (Cursor) -> T): List<T> = try {
    rawQuery(query, null).use { c ->
        buildList { while (c.moveToNext()) add(map(c)) }
    }
} catch (e: android.database.sqlite.SQLiteException) {
    emptyList()
}

private fun Cursor.string(column: String): String? =
    getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }

private fun Cursor.long(column: String): Long? =
    getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { getLong(it) }
