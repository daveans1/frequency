package com.daveans.frequency.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState
import com.daveans.frequency.core.player.PlayerConnection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    val connection: PlayerConnection,
    private val library: LibraryRepository,
) : ViewModel() {

    val state: StateFlow<PlaybackState> = connection.state

    val positionMs: Flow<Long> = connection.positionMs

    val source: StateFlow<QueueSource?> = connection.source

    @OptIn(ExperimentalCoroutinesApi::class)
    val isLiked: StateFlow<Boolean> = connection.state
        .map { it.current?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(false) else library.isLiked(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        connection.connect()
    }

    fun toggleLike(song: Song) {
        val liked = !isLiked.value
        viewModelScope.launch { library.setLiked(song, liked) }
    }
}
