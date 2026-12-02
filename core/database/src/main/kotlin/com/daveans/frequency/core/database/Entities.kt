package com.daveans.frequency.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Separates list values stored in one text column. A control character never typed in names. */
const val LIST_SEPARATOR = "\u001F"

/**
 * The local library. Version 1 held songs, searches and hidden comment authors; version 2 adds
 * playlists, saved albums, artists and playlists, and listening history. Later phases add
 * downloads, lyrics and the sync outbox, each with a Room migration.
 */
@Entity(
    tableName = "songs",
    indices = [Index("likedAt")],
)
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artistsText: String,
    val albumId: String? = null,
    val albumTitle: String? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    /** Artist names and ids, separated by [LIST_SEPARATOR], so pages can link to each artist (v2). */
    val artistNames: String? = null,
    val artistIds: String? = null,
    /** When the person liked the song, or null if not liked. */
    val likedAt: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long,
)

/** People whose comments are hidden on this phone ("Hide this person"). */
@Entity(tableName = "hidden_comment_authors")
data class HiddenCommentAuthorEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val hiddenAt: Long,
)

/** A playlist made on this phone. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A song's place in a playlist. A song appears at most once per playlist. */
@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index("songId")],
)
data class PlaylistSongEntity(
    val playlistId: String,
    val songId: String,
    val position: Int,
    val addedAt: Long,
)

@Entity(tableName = "saved_albums")
data class SavedAlbumEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artistsText: String,
    val artistIds: String? = null,
    val year: Int? = null,
    val thumbnailUrl: String? = null,
    val savedAt: Long,
)

@Entity(tableName = "saved_artists")
data class SavedArtistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val savedAt: Long,
)

/** A YouTube Music playlist saved to the library. */
@Entity(tableName = "saved_playlists")
data class SavedPlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val savedAt: Long,
)

/** One play of a song (Listening history). Kept on the phone only. */
@Entity(
    tableName = "history",
    indices = [Index("songId"), Index("playedAt")],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val playedAt: Long,
)
