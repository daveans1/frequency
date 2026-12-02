package com.daveans.frequency.core.database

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

/** Liked songs, read by the Library tab. */
class LibraryRepository(private val songDao: SongDao) {
    fun likedCount(): Flow<Int> = songDao.observeLikedCount()
}
