package com.daveans.frequency.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.daveans.frequency.core.model.ColorStyle
import com.daveans.frequency.core.model.StreamQuality
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.core.model.VIDEO_HOLD_SPEEDS
import com.daveans.frequency.core.model.VIDEO_QUALITIES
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
    val colorStyle: String = ColorStyle.Tide.name,
    val tintPlayerFromCover: Boolean = true,
    val glowWhilePlaying: Boolean = true,
    val commentDotsOnSeekBar: Boolean = true,
    val hasFinishedWelcome: Boolean = false,
    val pinnedStreamClient: String? = null,
    val hideVideoOnlyResults: Boolean = false,
    val autoplay: Boolean = true,
    val historyPaused: Boolean = false,
    val qualityWifi: String = StreamQuality.High.name,
    val qualityMobile: String = StreamQuality.Normal.name,
    val normalizeVolume: Boolean = true,
    val skipSilence: Boolean = false,
    val crossfadeSeconds: Int = 0,
    val playVideos: Boolean = false,
    val videoQuality: Int = 720,
    val videoWifiOnly: Boolean = false,
    val videoCaptions: Boolean = true,
    val videoGesturesLocked: Boolean = false,
    val videoHoldSpeed: Float = 2f,
    val videoPictureInPicture: Boolean = true,
    val videoDownloadQuality: Int = 480,
    val downloadWifiOnly: Boolean = true,
    val downloadLimitMb: Long = 10L * 1024,
    val autoDownloadLiked: Boolean = false,
    val contentLanguage: String? = null,
    val contentCountry: String? = null,
    val pipedInstance: String? = null,
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: Int = -1,
    val equalizerLevels: List<Int> = emptyList(),
    /** Song ids from before 0.1.67, which kept nothing else. Read, and rewritten as [hidden]. */
    val notInterested: List<String> = emptyList(),
    /** What was marked "Not interested". */
    val hidden: StoredNotInterested = StoredNotInterested(),
) {
    fun toUserSettings() = UserSettings(
        themeMode = ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.System,
        colorStyle = ColorStyle.entries.firstOrNull { it.name == colorStyle } ?: ColorStyle.Tide,
        tintPlayerFromCover = tintPlayerFromCover,
        glowWhilePlaying = glowWhilePlaying,
        commentDotsOnSeekBar = commentDotsOnSeekBar,
        hasFinishedWelcome = hasFinishedWelcome,
        pinnedStreamClient = pinnedStreamClient,
        hideVideoOnlyResults = hideVideoOnlyResults,
        autoplay = autoplay,
        historyPaused = historyPaused,
        qualityWifi = StreamQuality.entries.firstOrNull { it.name == qualityWifi } ?: StreamQuality.High,
        qualityMobile = StreamQuality.entries.firstOrNull { it.name == qualityMobile } ?: StreamQuality.Normal,
        normalizeVolume = normalizeVolume,
        skipSilence = skipSilence,
        crossfadeSeconds = crossfadeSeconds.coerceIn(0, 12),
        playVideos = playVideos,
        videoQuality = VIDEO_QUALITIES.firstOrNull { it == videoQuality } ?: 720,
        videoWifiOnly = videoWifiOnly,
        videoCaptions = videoCaptions,
        videoGesturesLocked = videoGesturesLocked,
        videoHoldSpeed = VIDEO_HOLD_SPEEDS.firstOrNull { it == videoHoldSpeed } ?: 2f,
        videoPictureInPicture = videoPictureInPicture,
        videoDownloadQuality = videoDownloadQuality.takeIf { it in VIDEO_QUALITIES } ?: 480,
        downloadWifiOnly = downloadWifiOnly,
        downloadLimitMb = downloadLimitMb.coerceAtLeast(256),
        autoDownloadLiked = autoDownloadLiked,
        contentLanguage = contentLanguage,
        contentCountry = contentCountry,
        pipedInstance = pipedInstance,
        equalizerEnabled = equalizerEnabled,
        equalizerPreset = equalizerPreset,
        equalizerLevels = equalizerLevels,
        notInterested = hidden.toNotInterested(olderSongIds = notInterested),
    )

    companion object {
        fun from(s: UserSettings) = StoredSettings(
            themeMode = s.themeMode.name,
            colorStyle = s.colorStyle.name,
            tintPlayerFromCover = s.tintPlayerFromCover,
            glowWhilePlaying = s.glowWhilePlaying,
            commentDotsOnSeekBar = s.commentDotsOnSeekBar,
            hasFinishedWelcome = s.hasFinishedWelcome,
            pinnedStreamClient = s.pinnedStreamClient,
            hideVideoOnlyResults = s.hideVideoOnlyResults,
            autoplay = s.autoplay,
            historyPaused = s.historyPaused,
            qualityWifi = s.qualityWifi.name,
            qualityMobile = s.qualityMobile.name,
            normalizeVolume = s.normalizeVolume,
            skipSilence = s.skipSilence,
            crossfadeSeconds = s.crossfadeSeconds,
            playVideos = s.playVideos,
            videoQuality = s.videoQuality,
            videoWifiOnly = s.videoWifiOnly,
            videoCaptions = s.videoCaptions,
            videoGesturesLocked = s.videoGesturesLocked,
            videoHoldSpeed = s.videoHoldSpeed,
            videoPictureInPicture = s.videoPictureInPicture,
            videoDownloadQuality = s.videoDownloadQuality,
            downloadWifiOnly = s.downloadWifiOnly,
            downloadLimitMb = s.downloadLimitMb,
            autoDownloadLiked = s.autoDownloadLiked,
            contentLanguage = s.contentLanguage,
            contentCountry = s.contentCountry,
            pipedInstance = s.pipedInstance,
            equalizerEnabled = s.equalizerEnabled,
            equalizerPreset = s.equalizerPreset,
            equalizerLevels = s.equalizerLevels,
            hidden = StoredNotInterested.from(s.notInterested),
        )
    }
}

internal object StoredSettingsSerializer : Serializer<StoredSettings> {
    val json = Json {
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
