package com.daveans.frequency.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.daveans.frequency.core.model.ColorStyle
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Reads and changes the person's settings. One instance for the whole app. */
class SettingsRepository internal constructor(
    private val dataStore: DataStore<StoredSettings>,
) {
    val settings: Flow<UserSettings> = dataStore.data
        .map { it.toUserSettings() }
        .distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.updateData { it.copy(themeMode = mode.name) }
    }

    suspend fun setColorStyle(style: ColorStyle) {
        dataStore.updateData { it.copy(colorStyle = style.name) }
    }

    suspend fun setTintPlayerFromCover(enabled: Boolean) {
        dataStore.updateData { it.copy(tintPlayerFromCover = enabled) }
    }

    suspend fun setGlowWhilePlaying(enabled: Boolean) {
        dataStore.updateData { it.copy(glowWhilePlaying = enabled) }
    }

    suspend fun setCommentDotsOnSeekBar(enabled: Boolean) {
        dataStore.updateData { it.copy(commentDotsOnSeekBar = enabled) }
    }

    suspend fun setPinnedStreamClient(name: String?) {
        dataStore.updateData { it.copy(pinnedStreamClient = name) }
    }

    suspend fun setHideVideoOnlyResults(hide: Boolean) {
        dataStore.updateData { it.copy(hideVideoOnlyResults = hide) }
    }

    suspend fun setAutoplay(enabled: Boolean) {
        dataStore.updateData { it.copy(autoplay = enabled) }
    }

    suspend fun setHistoryPaused(paused: Boolean) {
        dataStore.updateData { it.copy(historyPaused = paused) }
    }

    /** Changes any settings at once; used by the pages added in phase 3. */
    suspend fun update(transform: (UserSettings) -> UserSettings) {
        dataStore.updateData { StoredSettings.from(transform(it.toUserSettings())) }
    }

    /** The settings as a JSON text, for the backup file. */
    suspend fun exportJson(): String =
        StoredSettingsSerializer.json.encodeToString(StoredSettings.serializer(), dataStore.data.first())

    /**
     * Restores settings from a backup file. The welcome stays finished, and unknown or broken
     * values fall back to defaults rather than failing the restore.
     */
    suspend fun importJson(text: String) {
        val stored = runCatching { StoredSettingsSerializer.json.decodeFromString(StoredSettings.serializer(), text) }
            .getOrNull() ?: return
        dataStore.updateData { StoredSettings.from(stored.toUserSettings().copy(hasFinishedWelcome = true)) }
    }

    suspend fun setHasFinishedWelcome(done: Boolean) {
        dataStore.updateData { it.copy(hasFinishedWelcome = done) }
    }

    companion object {
        fun create(context: Context): SettingsRepository = SettingsRepository(
            DataStoreFactory.create(
                serializer = StoredSettingsSerializer,
                corruptionHandler = ReplaceFileCorruptionHandler { StoredSettings() },
                produceFile = { context.applicationContext.dataStoreFile("settings.json") },
            ),
        )
    }
}
