package com.daveans.frequency.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Query("SELECT * FROM songs WHERE likedAt IS NOT NULL ORDER BY likedAt DESC")
    fun observeLiked(): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM songs WHERE likedAt IS NOT NULL")
    fun observeLikedCount(): Flow<Int>

    @Query("SELECT likedAt IS NOT NULL FROM songs WHERE id = :id")
    fun observeIsLiked(id: String): Flow<Boolean?>

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun get(id: String): SongEntity?

    @Upsert
    suspend fun upsert(song: SongEntity)

    @Query("UPDATE songs SET likedAt = :likedAt WHERE id = :id")
    suspend fun setLikedAt(id: String, likedAt: Long?)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsert(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}

@Dao
interface HiddenCommentAuthorDao {
    @Query("SELECT * FROM hidden_comment_authors ORDER BY hiddenAt DESC")
    fun observeAll(): Flow<List<HiddenCommentAuthorEntity>>

    @Upsert
    suspend fun hide(author: HiddenCommentAuthorEntity)

    @Query("DELETE FROM hidden_comment_authors WHERE channelId = :channelId")
    suspend fun unhide(channelId: String)
}
