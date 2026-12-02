package com.daveans.frequency.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.SearchHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    /** The last search the person sent, or null while they are still typing or browsing. */
    val submittedQuery: String? = null,
    val recentSearches: List<String> = emptyList(),
)

class SearchViewModel(private val history: SearchHistoryRepository) : ViewModel() {

    private val input = MutableStateFlow(SearchUiState())

    val uiState: StateFlow<SearchUiState> = combine(input, history.recent()) { state, recent ->
        state.copy(recentSearches = recent)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(query: String) {
        input.update { it.copy(query = query, submittedQuery = if (query.isBlank()) null else it.submittedQuery) }
    }

    fun onSubmit(query: String = input.value.query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        input.update { it.copy(query = trimmed, submittedQuery = trimmed) }
        viewModelScope.launch { history.add(trimmed) }
    }

    fun onRemoveRecent(query: String) {
        viewModelScope.launch { history.remove(query) }
    }

    fun onClearRecent() {
        viewModelScope.launch { history.clear() }
    }
}
