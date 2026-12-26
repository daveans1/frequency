package com.daveans.frequency.core.database

import androidx.room.withTransaction
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.DownloadedSong
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The list of downloads as screens see it. The download service writes each state change here;
 * the bytes themselves live in Media3's download cache.
 */
class DownloadRepository(private val db: FrequencyDatabase) {
    private val dao = db.downloadDao()

    fun all(): Flow<List<DownloadedSong>> = dao.observeAll().map { rows ->
        rows.map { DownloadedSong(it.song.toSong(), it.downloadState.toState(), it.downloadBytes, it.downloadAddedAt) }
    }

    fun done(): Flow<List<Song>> = all().map { list -> list.filter { it.state == DownloadState.Done }.map { it.song } }

    fun states(): Flow<Map<String, DownloadState>> = dao.observeStates().map { rows ->
        rows.associate { it.songId to it.state.toState() }
    }

    fun bytesUsed(): Flow<Long> = dao.observeBytes()

    suspend fun state(songId: String): DownloadState? = dao.get(songId)?.state?.toState()

    /** Records a new or changed download, saving the song's details for offline lists. */
    suspend fun record(song: Song?, songId: String, state: DownloadState, bytes: Long) = db.withTransaction {
        if (song != null) db.songDao().let { songs -> songs.upsert(song.toEntity(songs.get(song.id))) }
        val existing = dao.get(songId)
        if (existing == null && song == null && db.songDao().get(songId) == null) return@withTransaction
        val now = System.currentTimeMillis()
        dao.upsert(
            DownloadEntity(
                songId = songId,
                state = state.toInt(),
                bytes = if (bytes > 0) bytes else existing?.bytes ?: 0,
                addedAt = existing?.addedAt ?: now,
                completedAt = if (state == DownloadState.Done) existing?.completedAt ?: now else null,
            ),
        )
    }

    suspend fun remove(songId: String) = dao.delete(songId)
}

private fun Int.toState() = when (this) {
    DownloadEntity.QUEUED -> DownloadState.Queued
    DownloadEntity.DOWNLOADING -> DownloadState.Downloading
    DownloadEntity.DONE -> DownloadState.Done
    else -> DownloadState.Failed
}

private fun DownloadState.toInt() = when (this) {
    DownloadState.Queued -> DownloadEntity.QUEUED
    DownloadState.Downloading -> DownloadEntity.DOWNLOADING
    DownloadState.Done -> DownloadEntity.DONE
    DownloadState.Failed -> DownloadEntity.FAILED
}

/** Cached lyrics. Misses are cached too (source null) so a song without lyrics isn't asked again soon. */
class LyricsCache(db: FrequencyDatabase) {
    private val dao = db.lyricsDao()

    suspend fun get(songId: String): LyricsEntity? = dao.get(songId)

    suspend fun put(entry: LyricsEntity) = dao.upsert(entry)

    /**
     * Songs that needn't be asked for: their words are timed, they had lyrics without that when
     * asked after [wordlessSince], or none at all when asked after [missesSince].
     */
    suspend fun settled(wordlessSince: Long, missesSince: Long): Set<String> = dao.settled(wordlessSince, missesSince).toHashSet()
}
