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

/**
 * A song saved for offline listening (v3). Media3's DownloadManager holds the bytes and its own
 * index; this row mirrors its state so lists can join it with the song's details.
 */
@Entity(
    tableName = "downloads",
    indices = [Index("state")],
)
data class DownloadEntity(
    @PrimaryKey val songId: String,
    /** One of [DownloadEntity.QUEUED], [DOWNLOADING], [DONE], [FAILED]. */
    val state: Int,
    val bytes: Long = 0,
    val addedAt: Long,
    val completedAt: Long? = null,
) {
    companion object {
        const val QUEUED = 0
        const val DOWNLOADING = 1
        const val DONE = 2
        const val FAILED = 3
    }
}

/** Lyrics fetched for a song, so they load instantly and offline next time (v3). */
@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val songId: String,
    /** Synced lines as "timeMs<TAB>text" per line, or null. */
    val synced: String? = null,
    /** Each synced line's words as "startMs,endMs,from,to" joined by ";", one row per line, or null when no line has any (v5). */
    val words: String? = null,
    val plain: String? = null,
    /** Where they came from (LRCLIB, LyricFind…), or null when none were found. */
    val source: String? = null,
    /** 0 when better lyrics may exist because LRCLIB couldn't be asked: they show, and are looked up again. */
    val fetchedAt: Long,
)

/**
 * A library change waiting to reach YouTube Music (v4). Written in the same transaction as the
 * change itself while signed in; removed once YouTube Music accepts it.
 */
@Entity(tableName = "sync_outbox", indices = [Index("targetId")])
data class SyncActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** One of the [SyncKind] names. */
    val kind: String,
    /** A video id, album browse id, playlist id or channel id. */
    val targetId: String,
    val createdAt: Long,
    val attempts: Int = 0,
)

/** What a [SyncActionEntity] does. Each pair undoes the other, so only the latest of a pair is kept. */
enum class SyncKind(val family: String) {
    LikeSong("song"), UnlikeSong("song"),
    SaveAlbum("album"), RemoveAlbum("album"),
    SavePlaylist("playlist"), RemovePlaylist("playlist"),
    FollowArtist("artist"), UnfollowArtist("artist"),
}

