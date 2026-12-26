package com.daveans.frequency

import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.feature.player.KnownLyrics
import com.daveans.frequency.feature.player.LyricsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Saves the lyrics of everything downloaded, so they show offline: new downloads as they are
 * added, and downloads from before this existed. One song at a time, a few kilobytes each.
 */
class OfflineLyrics(
    private val lyrics: LyricsRepository,
    private val pauseMs: Long = 1_000,
    private val retryMs: Long = 60_000,
) {
    /** Looked up without a full answer since the app started. They go last, so they never hold up the rest. */
    private val unanswered = mutableSetOf<String>()

    /** Runs [sync], then again a few times with growing pauses if a source didn't answer. */
    suspend fun keepUp(songs: List<Song>, videos: List<DownloadedVideo>, online: () -> Boolean) {
        var wait = retryMs
        repeat(MAX_RUNS) {
            // Offline: the caller runs this again when the connection is back.
            if (sync(songs, videos, online) || !online()) return
            delay(wait)
            wait *= 4
        }
    }

    /** Looks up what isn't saved yet. False when some are left to ask again. */
    suspend fun sync(songs: List<Song>, videos: List<DownloadedVideo>, online: () -> Boolean): Boolean {
        val settled = lyrics.settledIds()
        val lookups = LinkedHashMap<String, suspend () -> KnownLyrics>()
        songs.forEach { song -> lookups[song.id] = { lyrics.fetch(song) } }
        videos.forEach { video -> lookups.getOrPut(video.videoId) { { lyrics.fetchForVideo(video.song, video.videoId) } } }

        val missing = lookups.filterKeys { it !in settled }.entries.sortedBy { it.key in unanswered }
        var complete = true
        var failedInARow = 0
        for ((id, lookup) in missing) {
            if (!online()) return false
            val answered = try {
                lookup().settled
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (answered) {
                unanswered -= id
                failedInARow = 0
            } else {
                unanswered += id
                complete = false
                // The lyrics service is probably down; leave it alone for a while.
                if (++failedInARow >= GIVE_UP_AFTER) return false
            }
            delay(pauseMs)
        }
        return complete
    }

    private companion object {
        const val GIVE_UP_AFTER = 5
        const val MAX_RUNS = 5
    }
}
