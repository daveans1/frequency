package com.daveans.frequency.core.database

import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Recent searches, newest first. Kept on the phone only. */
class SearchHistoryRepository(private val dao: SearchHistoryDao) {

    fun recent(limit: Int = 10): Flow<List<String>> =
        dao.observeRecent(limit).map { rows -> rows.map { it.query } }

    suspend fun add(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        dao.upsert(SearchHistoryEntity(query = trimmed, searchedAt = System.currentTimeMillis()))
    }

    suspend fun remove(query: String) = dao.delete(query)

    suspend fun clear() = dao.clear()
}

/** Liked songs, read by the Library tab and changed from the player. */
class LibraryRepository(private val songDao: SongDao) {
    fun likedCount(): Flow<Int> = songDao.observeLikedCount()

    fun isLiked(songId: String): Flow<Boolean> = songDao.observeIsLiked(songId).map { it == true }

    suspend fun setLiked(song: Song, liked: Boolean) {
        val existing = songDao.get(song.id)
        val likedAt = if (liked) System.currentTimeMillis() else null
        songDao.upsert(
            SongEntity(
                id = song.id,
                title = song.title,
                artistsText = song.artistsText,
                albumId = song.album?.id,
                albumTitle = song.album?.title,
                durationMs = song.durationMs,
                thumbnailUrl = song.thumbnailUrl,
                isVideo = song.isVideo,
                likedAt = likedAt,
                addedAt = existing?.addedAt ?: System.currentTimeMillis(),
            ),
        )
    }
}
