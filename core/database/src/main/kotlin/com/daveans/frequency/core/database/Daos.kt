package com.daveans.frequency.core.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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

    @Query("SELECT id FROM songs WHERE likedAt IS NOT NULL")
    fun observeLikedIds(): Flow<List<String>>

    @Upsert
    suspend fun upsert(song: SongEntity)

    @Query("UPDATE songs SET likedAt = :likedAt WHERE id = :id")
    suspend fun setLikedAt(id: String, likedAt: Long?)

    @Query("SELECT id FROM songs WHERE likedAt IS NOT NULL")
    suspend fun likedIdsNow(): List<String>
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

/** A local playlist with its size and first cover, for lists. */
data class PlaylistSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val songCount: Int,
    val thumbnailUrl: String?,
)

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.title, p.updatedAt, COUNT(ps.songId) AS songCount,
            (SELECT s.thumbnailUrl FROM playlist_songs ps2 JOIN songs s ON s.id = ps2.songId
             WHERE ps2.playlistId = p.id ORDER BY ps2.position LIMIT 1) AS thumbnailUrl
        FROM playlists p LEFT JOIN playlist_songs ps ON ps.playlistId = p.id
        GROUP BY p.id ORDER BY p.updatedAt DESC
        """,
    )
    fun observeAll(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observe(id: String): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT s.* FROM playlist_songs ps JOIN songs s ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId ORDER BY ps.position
        """,
    )
    fun observeSongs(playlistId: String): Flow<List<SongEntity>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position")
    suspend fun songIds(playlistId: String): List<String>

    @Insert
    suspend fun insert(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE playlists SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun deleteAllSongs(id: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSong(entry: PlaylistSongEntity): Long

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSong(playlistId: String, songId: String)

    @Query("UPDATE playlist_songs SET position = :position WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun setPosition(playlistId: String, songId: String, position: Int)
}

@Dao
interface SavedDao {
    @Query("SELECT * FROM saved_albums ORDER BY savedAt DESC")
    fun observeAlbums(): Flow<List<SavedAlbumEntity>>

    @Query("SELECT * FROM saved_artists ORDER BY savedAt DESC")
    fun observeArtists(): Flow<List<SavedArtistEntity>>

    @Query("SELECT * FROM saved_playlists ORDER BY savedAt DESC")
    fun observePlaylists(): Flow<List<SavedPlaylistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_albums WHERE id = :id)")
    fun observeAlbumSaved(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_artists WHERE id = :id)")
    fun observeArtistSaved(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_playlists WHERE id = :id)")
    fun observePlaylistSaved(id: String): Flow<Boolean>

    @Upsert
    suspend fun saveAlbum(album: SavedAlbumEntity)

    @Upsert
    suspend fun saveArtist(artist: SavedArtistEntity)

    @Upsert
    suspend fun savePlaylist(playlist: SavedPlaylistEntity)

    @Query("SELECT id FROM saved_albums")
    suspend fun albumIdsNow(): List<String>

    @Query("SELECT id FROM saved_artists")
    suspend fun artistIdsNow(): List<String>

    @Query("SELECT id FROM saved_playlists")
    suspend fun playlistIdsNow(): List<String>

    @Query("SELECT savedAt FROM saved_playlists WHERE id = :id")
    suspend fun playlistSavedAt(id: String): Long?

    @Query("DELETE FROM saved_albums WHERE id = :id")
    suspend fun removeAlbum(id: String)

    @Query("DELETE FROM saved_artists WHERE id = :id")
    suspend fun removeArtist(id: String)

    @Query("DELETE FROM saved_playlists WHERE id = :id")
    suspend fun removePlaylist(id: String)
}

/** A history row joined with its song. */
data class HistoryRow(
    val historyId: Long,
    val playedAt: Long,
    @Embedded val song: SongEntity,
)

@Dao
interface HistoryDao {
    @Insert
    suspend fun insert(entry: HistoryEntity): Long

    @Query(
        """
        SELECT h.id AS historyId, h.playedAt AS playedAt, s.* FROM history h
        JOIN songs s ON s.id = h.songId ORDER BY h.playedAt DESC LIMIT :limit
        """,
    )
    fun observeRecent(limit: Int): Flow<List<HistoryRow>>

    /** Songs played lately, each once, newest first ("Jump back in"). */
    @Query(
        """
        SELECT s.* FROM songs s JOIN (SELECT songId, MAX(playedAt) AS lastPlayed FROM history GROUP BY songId) h
        ON h.songId = s.id ORDER BY h.lastPlayed DESC LIMIT :limit
        """,
    )
    fun observeRecentSongs(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT * FROM history WHERE id = :id")
    suspend fun get(id: Long): HistoryEntity?

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()
}

/** A download row joined with its song. */
data class DownloadRow(
    val downloadState: Int,
    val downloadBytes: Long,
    val downloadAddedAt: Long,
    @Embedded val song: SongEntity,
)

@Dao
interface DownloadDao {
    @Query(
        """
        SELECT d.state AS downloadState, d.bytes AS downloadBytes, d.addedAt AS downloadAddedAt, s.* FROM downloads d
        JOIN songs s ON s.id = d.songId ORDER BY d.addedAt DESC
        """,
    )
    fun observeAll(): Flow<List<DownloadRow>>

    @Query("SELECT * FROM downloads")
    fun observeStates(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE songId = :songId")
    suspend fun get(songId: String): DownloadEntity?

    @Query("SELECT COALESCE(SUM(bytes), 0) FROM downloads WHERE state = 2")
    fun observeBytes(): Flow<Long>

    @Upsert
    suspend fun upsert(entry: DownloadEntity)

    @Query("DELETE FROM downloads WHERE songId = :songId")
    suspend fun delete(songId: String)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    suspend fun get(songId: String): LyricsEntity?

    @Query(
        "SELECT songId FROM lyrics WHERE (words IS NOT NULL AND fetchedAt > 0) " +
            "OR (source IS NOT NULL AND fetchedAt > :wordlessSince) OR (source IS NULL AND fetchedAt > :missesSince)",
    )
    suspend fun settled(wordlessSince: Long, missesSince: Long): List<String>

    @Upsert
    suspend fun upsert(entry: LyricsEntity)
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_outbox ORDER BY id")
    suspend fun all(): List<SyncActionEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observeCount(): Flow<Int>

    @Insert
    suspend fun insert(action: SyncActionEntity): Long

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM sync_outbox WHERE targetId = :targetId AND kind IN (:kinds)")
    suspend fun deleteFor(targetId: String, kinds: List<String>)

    @Query("UPDATE sync_outbox SET attempts = attempts + 1 WHERE id = :id")
    suspend fun countAttempt(id: Long)

    @Query("DELETE FROM sync_outbox")
    suspend fun clear()
}

