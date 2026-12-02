package com.daveans.frequency.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.innertube.SearchFilter
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The filters offered in phase 1. Albums, artists and playlists join with their pages in phase 2. */
enum class ResultFilter(val api: SearchFilter) { All(SearchFilter.All), Songs(SearchFilter.Songs), Videos(SearchFilter.Videos) }

sealed interface Results {
    data object Loading : Results
    data class Loaded(val songs: List<Song>) : Results
    data object Failed : Results
}

data class SearchUiState(
    val query: String = "",
    /** The last search the person sent, or null while they are still typing or browsing. */
    val submittedQuery: String? = null,
    val filter: ResultFilter = ResultFilter.All,
    val results: Results = Results.Loading,
    val suggestions: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
)

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val history: SearchHistoryRepository,
    private val youTube: YouTubeMusic,
    private val hideVideoOnly: () -> Boolean,
) : ViewModel() {

    private val input = MutableStateFlow(SearchUiState())
    private var searchJob: Job? = null

    val uiState: StateFlow<SearchUiState> = combine(input, history.recent()) { state, recent ->
        state.copy(recentSearches = recent)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    init {
        // Suggestions while typing, a quarter second after the last key.
        input.map { if (it.submittedQuery == null) it.query.trim() else "" }
            .distinctUntilChanged()
            .debounce(250)
            .onEach { text ->
                val suggestions = if (text.length < 2) emptyList() else
                    runCatching { youTube.suggestions(text).queries.take(6) }.getOrDefault(emptyList())
                input.update { it.copy(suggestions = suggestions) }
            }
            .launchIn(viewModelScope)
    }

    fun onQueryChange(query: String) {
        input.update { it.copy(query = query, submittedQuery = null) }
    }

    fun onSubmit(query: String = input.value.query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        input.update { it.copy(query = trimmed, submittedQuery = trimmed, suggestions = emptyList()) }
        viewModelScope.launch { history.add(trimmed) }
        load()
    }

    fun onFilter(filter: ResultFilter) {
        if (filter == input.value.filter) return
        input.update { it.copy(filter = filter) }
        load()
    }

    fun retry() = load()

    private fun load() {
        val state = input.value
        val query = state.submittedQuery ?: return
        searchJob?.cancel()
        input.update { it.copy(results = Results.Loading) }
        searchJob = viewModelScope.launch {
            val result = runCatching { youTube.search(query, state.filter.api) }
            input.update { current ->
                if (current.submittedQuery != query) return@update current
                current.copy(
                    results = result.fold(
                        onSuccess = { page ->
                            val songs = (listOfNotNull(page.topResult) + page.items)
                                .filterIsInstance<SongItem>()
                                .map { it.song }
                                .distinctBy { it.id }
                                .filterNot { hideVideoOnly() && it.isVideo && state.filter != ResultFilter.Videos }
                            Results.Loaded(songs)
                        },
                        onFailure = { Results.Failed },
                    ),
                )
            }
        }
    }

    fun onRemoveRecent(query: String) {
        viewModelScope.launch { history.remove(query) }
    }

    fun onClearRecent() {
        viewModelScope.launch { history.clear() }
    }
}
