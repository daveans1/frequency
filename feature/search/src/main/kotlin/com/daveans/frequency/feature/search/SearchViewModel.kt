package com.daveans.frequency.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.innertube.Chart
import com.daveans.frequency.core.innertube.SearchFilter
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.innertube.MoodSection
import com.daveans.frequency.core.model.BrowseItem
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

enum class ResultFilter(val api: SearchFilter) {
    All(SearchFilter.All),
    Songs(SearchFilter.Songs),
    Albums(SearchFilter.Albums),
    Artists(SearchFilter.Artists),
    Playlists(SearchFilter.Playlists),
    Videos(SearchFilter.Videos),
}

sealed interface Results {
    data object Loading : Results
    data class Loaded(val top: BrowseItem?, val items: List<BrowseItem>) : Results {
        val songs: List<Song> get() = (listOfNotNull(top) + items).filterIsInstance<SongItem>().map { it.song }
    }
    data object Failed : Results
}

/** Search's Browse grid: YouTube Music's moods and genres, or null until they load. */
sealed interface Moods {
    data object Loading : Moods
    data object Failed : Moods
    data class Loaded(val sections: List<MoodSection>) : Moods
}

/** Search's Trending row: YouTube Music's trending chart for the content country. */
sealed interface Trending {
    data object Loading : Trending
    /** It couldn't load, or the Charts page had nothing: the row is left out. */
    data object Unavailable : Trending
    data class Loaded(val chart: Chart) : Trending
}

data class SearchUiState(
    val query: String = "",
    /** The last search the person sent, or null while they are still typing or browsing. */
    val submittedQuery: String? = null,
    val filter: ResultFilter = ResultFilter.All,
    val results: Results = Results.Loading,
    val suggestions: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val moods: Moods = Moods.Loading,
    val trending: Trending = Trending.Loading,
    /** A pull to refresh of the results is loading; the results stay on screen. */
    val refreshing: Boolean = false,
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
        loadMoods()
        loadTrending()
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

    fun loadMoods() {
        input.update { it.copy(moods = Moods.Loading) }
        viewModelScope.launch {
            val result = runCatching { youTube.moods() }
            input.update { it.copy(moods = result.fold({ sections -> Moods.Loaded(sections) }, { Moods.Failed })) }
        }
    }

    private fun refreshBrowse() {
        val state = input.value
        if (state.refreshing) return
        if (state.moods == Moods.Failed) loadMoods()
        input.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val chart = fetchTrending()
            input.update { current ->
                // A failed refresh keeps the chart already on screen.
                val trending = chart?.let(Trending::Loaded)
                    ?: current.trending.takeIf { it is Trending.Loaded }
                    ?: Trending.Unavailable
                current.copy(trending = trending, refreshing = false)
            }
        }
    }

    private fun loadTrending() {
        viewModelScope.launch {
            val chart = fetchTrending()
            input.update { it.copy(trending = chart?.let(Trending::Loaded) ?: Trending.Unavailable) }
        }
    }

    private suspend fun fetchTrending(): Chart? =
        runCatching { youTube.trending() }.getOrNull()?.takeIf { it.songs.isNotEmpty() }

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
                            fun keep(item: BrowseItem) = !(
                                hideVideoOnly() && item is SongItem && item.song.isVideo && state.filter != ResultFilter.Videos
                                )
                            Results.Loaded(
                                top = page.topResult?.takeIf(::keep),
                                items = page.items.filter(::keep).distinctBy { it.id },
                            )
                        },
                        onFailure = { Results.Failed },
                    ),
                )
            }
        }
    }

    /**
     * Pull to refresh: runs the search again and swaps the results in place. While browsing it
     * loads Trending again (and the Browse grid, if that failed).
     */
    fun refresh() {
        val state = input.value
        val query = state.submittedQuery ?: return refreshBrowse()
        if (state.refreshing) return
        if (state.results !is Results.Loaded) return load()
        input.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val page = runCatching { youTube.search(query, state.filter.api) }.getOrNull()
            input.update { current ->
                if (page == null || current.submittedQuery != query || current.filter != state.filter) {
                    return@update current.copy(refreshing = false)
                }
                fun keep(item: BrowseItem) = !(
                    hideVideoOnly() && item is SongItem && item.song.isVideo && state.filter != ResultFilter.Videos
                    )
                current.copy(
                    results = Results.Loaded(
                        top = page.topResult?.takeIf(::keep),
                        items = page.items.filter(::keep).distinctBy { it.id },
                    ),
                    refreshing = false,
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
