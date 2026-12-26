package com.daveans.frequency.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.model.ColorStyle
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<UserSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setColorStyle(style: ColorStyle) {
        viewModelScope.launch { repository.setColorStyle(style) }
    }

    fun setTintPlayerFromCover(enabled: Boolean) {
        viewModelScope.launch { repository.setTintPlayerFromCover(enabled) }
    }

    fun setGlowWhilePlaying(enabled: Boolean) {
        viewModelScope.launch { repository.setGlowWhilePlaying(enabled) }
    }

    fun setPinnedStreamClient(name: String?) {
        viewModelScope.launch { repository.setPinnedStreamClient(name) }
    }

    fun setHideVideoOnly(hide: Boolean) {
        viewModelScope.launch { repository.setHideVideoOnlyResults(hide) }
    }

    fun setAutoplay(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoplay(enabled) }
    }

    fun setHistoryPaused(paused: Boolean) {
        viewModelScope.launch { repository.setHistoryPaused(paused) }
    }

    fun update(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { repository.update(transform) }
    }

    fun updateNotInterested(change: (NotInterested) -> NotInterested) {
        update { it.copy(notInterested = change(it.notInterested)) }
    }

    fun setCommentDots(enabled: Boolean) {
        viewModelScope.launch { repository.setCommentDotsOnSeekBar(enabled) }
    }
}
