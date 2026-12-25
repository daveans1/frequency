package com.daveans.frequency.feature.player

import com.daveans.frequency.core.database.LyricsCache
import com.daveans.frequency.core.database.LyricsEntity
import com.daveans.frequency.core.innertube.LrcLib
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.Lyrics
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.CancellationException

/**
 * What is known about a song's lyrics; no [lyrics] means none were found. Not [settled] when a
 * source couldn't be asked (or it was long ago), so asking again may bring more.
 */
class KnownLyrics(val lyrics: Lyrics?, val settled: Boolean)

/**
 * Lyrics from LRCLIB (synced), then YouTube Music's plain ones, saved on the phone. Used by the
 * lyrics screen and captions, and to save lyrics along with downloads. Found lyrics are kept for
 * good; a miss is asked again after a week.
 */
class LyricsRepository(
    private val cache: LyricsCache,
    private val lrcLib: LrcLib,
    private val youTube: YouTubeMusic,
) {
    /** The phone's copy, or null when this song was never looked up. */
    suspend fun saved(songId: String): KnownLyrics? {
        val entry = cache.get(songId) ?: return null
        return KnownLyrics(entry.toLyrics(), settled = entry.fetchedAt > if (entry.source != null) 0 else missesSince())
    }

    /** Every song that needn't be looked up now. */
    suspend fun settledIds(): Set<String> = cache.settled(missesSince())

    /** Looks [song] up and saves the answer. Throws when neither source could be asked. */
    suspend fun fetch(song: Song): KnownLyrics {
        val artist = song.artists.firstOrNull()?.name ?: song.artistsText
        val fromLrcLib = attempt { lrcLib.find(song.title, artist, song.album?.title, song.durationMs) }
        val synced = fromLrcLib.getOrNull()?.takeIf { it.synced != null }
        if (synced != null) return save(song.id, synced, settled = true)

        val fromYouTube = attempt { youTube.lyrics(song.id) }
        val found = (fromLrcLib.getOrNull() ?: fromYouTube.getOrNull())?.takeIf { !it.isEmpty }
        // LRCLIB may have timed lines for it once it answers.
        if (found != null) return save(song.id, found, settled = fromLrcLib.isSuccess)
        if (fromLrcLib.isFailure && fromYouTube.isFailure) throw fromYouTube.exceptionOrNull()!!
        // Only an answer from both is a miss worth remembering, and never over lyrics already here.
        if (fromLrcLib.isFailure || fromYouTube.isFailure) return KnownLyrics(null, settled = false)
        if (cache.get(song.id)?.source != null) return KnownLyrics(null, settled = true)
        return save(song.id, null, settled = true)
    }

    /**
     * The same for the music video [videoId] of [song]. A video's lyrics are timed to its own
     * length (see [lyricsSongFor]), which YouTube Music is asked for first.
     */
    suspend fun fetchForVideo(song: Song, videoId: String): KnownLyrics {
        val length = youTube.next(videoId).items.firstOrNull { it.id == videoId }?.durationMs
            ?: return KnownLyrics(null, settled = false)
        return fetch(song.copy(id = videoId, album = null, durationMs = length))
    }

    private suspend fun save(songId: String, lyrics: Lyrics?, settled: Boolean): KnownLyrics {
        cache.put(lyrics.toEntity(songId, settled))
        return KnownLyrics(lyrics, settled)
    }

    private fun missesSince() = System.currentTimeMillis() - MISS_KEEP_MS

    private inline fun <T> attempt(block: () -> T): Result<T> =
        runCatching(block).onFailure { if (it is CancellationException) throw it }

    private companion object {
        const val MISS_KEEP_MS = 7L * 24 * 60 * 60 * 1000
    }
}

private fun LyricsEntity.toLyrics(): Lyrics? {
    val from = source ?: return null
    val lines = synced?.lineSequence()?.mapNotNull { row ->
        val tab = row.indexOf('\t')
        if (tab < 0) null else row.substring(0, tab).toLongOrNull()?.let { LyricLine(it, row.substring(tab + 1)) }
    }?.toList()?.takeIf { it.isNotEmpty() }
    return Lyrics(lines, plain, from).takeIf { !it.isEmpty }
}

private fun Lyrics?.toEntity(songId: String, settled: Boolean) = LyricsEntity(
    songId = songId,
    synced = this?.synced?.joinToString("\n") { "${it.timeMs}\t${it.text.replace('\n', ' ')}" },
    plain = this?.plain,
    source = this?.source,
    fetchedAt = if (settled) System.currentTimeMillis() else 0,
)
