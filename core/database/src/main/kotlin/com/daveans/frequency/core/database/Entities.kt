package com.daveans.frequency.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Version 1 of the local library. Later phases add albums, artists, playlists, history,
 * queue, downloads, lyrics and the sync outbox, each with a Room migration.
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
