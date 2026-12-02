package com.daveans.frequency.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

/**
 * The settings file as it is written to disk. Kept separate from [UserSettings] so the file
 * format can change without touching the screens. New fields always get a default, so an
 * older file still reads.
 */
@Serializable
internal data class StoredSettings(
    val themeMode: String = ThemeMode.System.name,
    val tintPlayerFromCover: Boolean = true,
    val commentDotsOnSeekBar: Boolean = true,
    val hasFinishedWelcome: Boolean = false,
    val pinnedStreamClient: String? = null,
    val hideVideoOnlyResults: Boolean = false,
    val autoplay: Boolean = true,
    val historyPaused: Boolean = false,
) {
    fun toUserSettings() = UserSettings(
        themeMode = ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.System,
        tintPlayerFromCover = tintPlayerFromCover,
        commentDotsOnSeekBar = commentDotsOnSeekBar,
        hasFinishedWelcome = hasFinishedWelcome,
        pinnedStreamClient = pinnedStreamClient,
        hideVideoOnlyResults = hideVideoOnlyResults,
        autoplay = autoplay,
        historyPaused = historyPaused,
    )
}

internal object StoredSettingsSerializer : Serializer<StoredSettings> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val defaultValue = StoredSettings()

    override suspend fun readFrom(input: InputStream): StoredSettings = try {
        json.decodeFromString(StoredSettings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Settings file could not be read", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Settings file could not be read", e)
    }

    override suspend fun writeTo(t: StoredSettings, output: OutputStream) {
        output.write(json.encodeToString(StoredSettings.serializer(), t).encodeToByteArray())
    }
}
