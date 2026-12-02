package com.daveans.frequency.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.LyricsCache
import com.daveans.frequency.core.database.LyricsEntity
import com.daveans.frequency.core.innertube.LrcLib
import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.Lyrics
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

sealed interface LyricsState {
    data object Loading : LyricsState
    data class Ready(val lyrics: Lyrics) : LyricsState
    data object None : LyricsState
    data object Offline : LyricsState
}

/**
 * Lyrics for the playing song: the phone's cache first, then LRCLIB (synced), then YouTube
 * Music's plain lyrics. Found lyrics are kept for good; a miss is asked again after a week.
 */
class LyricsViewModel(
    private val cache: LyricsCache,
    private val lrcLib: LrcLib,
    private val youTube: YouTubeMusic,
) : ViewModel() {

    private val _state = MutableStateFlow<LyricsState>(LyricsState.Loading)
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private var songId: String? = null
    private var job: Job? = null

    fun load(song: Song, force: Boolean = false) {
        if (song.id == songId && !force && _state.value != LyricsState.Offline) return
        songId = song.id
        job?.cancel()
        _state.value = LyricsState.Loading
        job = viewModelScope.launch {
            val cached = cache.get(song.id)
            val fresh = cached != null && (cached.source != null || System.currentTimeMillis() - cached.fetchedAt < MISS_KEEP_MS)
            if (cached != null && fresh && !force) {
                _state.value = cached.toLyrics()?.let(LyricsState::Ready) ?: LyricsState.None
                return@launch
            }
            val result = runCatching { fetch(song) }
            if (songId != song.id) return@launch
            _state.value = result.fold(
                onSuccess = { lyrics ->
                    cache.put(lyrics.toEntity(song.id))
                    if (lyrics == null) LyricsState.None else LyricsState.Ready(lyrics)
                },
                onFailure = { e ->
                    when {
                        cached?.toLyrics() != null -> LyricsState.Ready(cached.toLyrics()!!)
                        e is IOException -> LyricsState.Offline
                        else -> LyricsState.None
                    }
                },
            )
        }
    }

    private suspend fun fetch(song: Song): Lyrics? {
        val artist = song.artists.firstOrNull()?.name ?: song.artistsText
        val fromLrcLib = runCatching { lrcLib.find(song.title, artist, song.album?.title, song.durationMs) }
        fromLrcLib.getOrNull()?.takeIf { it.synced != null }?.let { return it }
        val fromYouTube = runCatching { youTube.lyrics(song.id) }
        val found = fromLrcLib.getOrNull() ?: fromYouTube.getOrNull()
        // Both sources unreachable: report it rather than caching a miss.
        if (found == null && fromLrcLib.isFailure && fromYouTube.isFailure) throw fromYouTube.exceptionOrNull()!!
        return found?.takeIf { !it.isEmpty }
    }

    private companion object {
        const val MISS_KEEP_MS = 7L * 24 * 60 * 60 * 1000
    }
}

private fun LyricsEntity.toLyrics(): Lyrics? {
    if (source == null) return null
    val lines = synced?.lineSequence()?.mapNotNull { row ->
        val tab = row.indexOf('\t')
        if (tab < 0) null else row.substring(0, tab).toLongOrNull()?.let { LyricLine(it, row.substring(tab + 1)) }
    }?.toList()?.takeIf { it.isNotEmpty() }
    return Lyrics(lines, plain, source).takeIf { !it.isEmpty }
}

private fun Lyrics?.toEntity(songId: String) = LyricsEntity(
    songId = songId,
    synced = this?.synced?.joinToString("\n") { "${it.timeMs}\t${it.text.replace('\n', ' ')}" },
    plain = this?.plain,
    source = this?.source,
    fetchedAt = System.currentTimeMillis(),
)
