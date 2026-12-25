package com.daveans.frequency.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.innertube.Lyrics
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.CancellationException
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

/** Lyrics for the playing song: the phone's copy first, then the network (see [LyricsRepository]). */
class LyricsViewModel(private val lyrics: LyricsRepository) : ViewModel() {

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
            val saved = lyrics.saved(song.id)
            if (saved != null && saved.settled && !force) {
                _state.value = saved.lyrics.toState()
                return@launch
            }
            // Shown while better ones are looked for, so a slow or missing connection hides nothing.
            saved?.lyrics?.let { _state.value = LyricsState.Ready(it) }
            _state.value = try {
                (lyrics.fetch(song).lyrics ?: saved?.lyrics).toState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when {
                    saved?.lyrics != null -> LyricsState.Ready(saved.lyrics)
                    e is IOException -> LyricsState.Offline
                    else -> LyricsState.None
                }
            }
        }
    }

    private fun Lyrics?.toState() = if (this == null) LyricsState.None else LyricsState.Ready(this)
}
