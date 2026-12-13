package com.daveans.frequency.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * Search in Settings (David, 13 December 2026): a field at the top of Settings finds any setting
 * by its name, its description, the page it is on, or a few everyday words for it ("dark mode",
 * "data saver"). Tapping a result opens that page, scrolls to the setting and lights it up briefly.
 */

/** A Settings page a setting can live on, and the trail shown under a result ("Playback and audio › Sound"). */
internal enum class SettingsArea(val route: Any, vararg val trail: Int) {
    Playback(PlaybackRoute, R.string.settings_playback),
    StreamingMethod(StreamingMethodRoute, R.string.settings_playback, R.string.playback_method),
    MusicVideos(MusicVideosRoute, R.string.video_section),
    Downloads(DownloadsStorageRoute, R.string.settings_downloads),
    Appearance(AppearanceRoute, R.string.settings_appearance),
    CommentsPrivacy(CommentsPrivacyRoute, R.string.settings_comments_privacy),
    Backup(BackupRoute, R.string.settings_backup),
    About(AboutRoute, R.string.settings_about),
}

/**
 * One thing search can find. [key] is the row's key on its page, so the page can scroll to it and
 * light it up; null for a whole page. [section] is the heading the row sits under, if any.
 */
internal class SettingEntry(
    val area: SettingsArea,
    val key: String?,
    @StringRes val title: Int,
    @StringRes val summary: Int? = null,
    @StringRes val section: Int? = null,
    @StringRes val keywords: Int? = null,
)

/** Every page and setting, in the order Settings shows them. Ties in search keep this order. */
internal val SettingsIndex: List<SettingEntry> =
    listOf(
        // Playback and audio
        SettingEntry(SettingsArea.Playback, null, R.string.settings_playback, R.string.settings_playback_summary, keywords = R.string.search_kw_playback),
        SettingEntry(SettingsArea.Playback, Keys.AUTOPLAY, R.string.playback_autoplay, R.string.playback_autoplay_summary, keywords = R.string.search_kw_autoplay),
        SettingEntry(SettingsArea.Playback, Keys.QUALITY_WIFI, R.string.audio_quality_wifi, keywords = R.string.search_kw_audio_quality),
        SettingEntry(SettingsArea.Playback, Keys.QUALITY_MOBILE, R.string.audio_quality_mobile, keywords = R.string.search_kw_audio_quality_mobile),
        SettingEntry(SettingsArea.Playback, Keys.NORMALIZE, R.string.audio_normalize, R.string.audio_normalize_summary, R.string.audio_section, R.string.search_kw_normalize),
        SettingEntry(SettingsArea.Playback, Keys.SKIP_SILENCE, R.string.audio_skip_silence, R.string.audio_skip_silence_summary, R.string.audio_section),
        SettingEntry(SettingsArea.Playback, Keys.CROSSFADE, R.string.audio_crossfade, R.string.audio_crossfade_summary, keywords = R.string.search_kw_crossfade),
        SettingEntry(SettingsArea.Playback, Keys.HIDE_VIDEO_ONLY, R.string.playback_hide_video_only, R.string.playback_hide_video_only_summary),
        SettingEntry(SettingsArea.Playback, Keys.STREAMING_METHOD, R.string.playback_method, section = R.string.playback_advanced, keywords = R.string.search_kw_streaming_method),
        SettingEntry(SettingsArea.StreamingMethod, Keys.PIPED, R.string.piped_title, keywords = R.string.search_kw_piped),
        // Music videos
        SettingEntry(SettingsArea.MusicVideos, null, R.string.video_section, R.string.settings_videos_summary),
        SettingEntry(SettingsArea.MusicVideos, Keys.PLAY_VIDEOS, R.string.video_play, R.string.video_play_short),
        SettingEntry(SettingsArea.MusicVideos, Keys.VIDEO_WIFI_ONLY, R.string.video_wifi_only, R.string.video_wifi_only_summary, keywords = R.string.search_kw_data_saver),
        SettingEntry(SettingsArea.MusicVideos, Keys.VIDEO_QUALITY, R.string.video_stream_quality, keywords = R.string.search_kw_video_quality),
        SettingEntry(SettingsArea.MusicVideos, Keys.CAPTIONS, R.string.video_captions, R.string.video_captions_summary, R.string.video_watching, R.string.search_kw_captions),
        SettingEntry(SettingsArea.MusicVideos, Keys.PIP, R.string.video_pip, section = R.string.video_watching, keywords = R.string.search_kw_pip),
        // Downloads and storage
        SettingEntry(SettingsArea.Downloads, null, R.string.settings_downloads, R.string.settings_downloads_summary, keywords = R.string.search_kw_downloads),
        SettingEntry(SettingsArea.Downloads, Keys.OPEN_DOWNLOADS, R.string.downloads_open, keywords = R.string.search_kw_downloads),
        SettingEntry(SettingsArea.Downloads, Keys.STORAGE_LIMIT, R.string.downloads_limit, keywords = R.string.search_kw_storage_limit),
        SettingEntry(SettingsArea.Downloads, Keys.DOWNLOAD_WIFI_ONLY, R.string.downloads_wifi_only, R.string.downloads_wifi_only_summary, keywords = R.string.search_kw_data_saver),
        SettingEntry(SettingsArea.Downloads, Keys.DOWNLOAD_VIDEO_QUALITY, R.string.downloads_video_quality, keywords = R.string.search_kw_video_quality),
        SettingEntry(SettingsArea.Downloads, Keys.DOWNLOAD_LIKED, R.string.downloads_auto_liked, R.string.downloads_auto_liked_summary, keywords = R.string.search_kw_download_liked),
        // Appearance
        SettingEntry(SettingsArea.Appearance, null, R.string.settings_appearance, R.string.settings_appearance_summary),
        SettingEntry(SettingsArea.Appearance, Keys.THEME, R.string.appearance_theme, keywords = R.string.search_kw_theme),
        SettingEntry(SettingsArea.Appearance, Keys.TINT_PLAYER, R.string.appearance_tint_player, R.string.appearance_tint_player_summary),
        SettingEntry(SettingsArea.Appearance, Keys.GLOW, R.string.appearance_glow, R.string.appearance_glow_summary),
        SettingEntry(SettingsArea.Appearance, Keys.CONTENT_LANGUAGE, R.string.content_language, section = R.string.content_section, keywords = R.string.search_kw_content_language),
        SettingEntry(SettingsArea.Appearance, Keys.CONTENT_COUNTRY, R.string.content_country, section = R.string.content_section, keywords = R.string.search_kw_content_country),
        // Comments and privacy
        SettingEntry(SettingsArea.CommentsPrivacy, null, R.string.settings_comments_privacy, R.string.settings_comments_privacy_summary),
        SettingEntry(SettingsArea.CommentsPrivacy, Keys.COMMENT_DOTS, R.string.comments_dots, R.string.comments_dots_summary),
        SettingEntry(SettingsArea.CommentsPrivacy, Keys.PAUSE_HISTORY, R.string.history_pause, R.string.history_pause_summary, keywords = R.string.search_kw_pause_history),
        SettingEntry(SettingsArea.CommentsPrivacy, Keys.CLEAR_HISTORY, R.string.history_clear, keywords = R.string.search_kw_clear_history),
        SettingEntry(SettingsArea.CommentsPrivacy, Keys.HIDDEN_PEOPLE, R.string.hidden_people, keywords = R.string.search_kw_hidden_people),
        // Backup
        SettingEntry(SettingsArea.Backup, null, R.string.settings_backup, R.string.settings_backup_summary, keywords = R.string.search_kw_backup),
        SettingEntry(SettingsArea.Backup, Keys.BACKUP_NOW, R.string.backup_now, keywords = R.string.search_kw_backup),
        SettingEntry(SettingsArea.Backup, Keys.RESTORE, R.string.backup_restore, R.string.backup_restore_summary, keywords = R.string.search_kw_restore),
        SettingEntry(SettingsArea.Backup, Keys.WEEKLY_BACKUP, R.string.backup_auto, keywords = R.string.search_kw_weekly_backup),
        // About
        SettingEntry(SettingsArea.About, null, R.string.settings_about, R.string.settings_about_summary, keywords = R.string.search_kw_about),
        SettingEntry(SettingsArea.About, Keys.UPDATES, R.string.about_check_updates, keywords = R.string.search_kw_updates),
        SettingEntry(SettingsArea.About, Keys.UPDATES, R.string.about_auto_update, keywords = R.string.search_kw_updates),
        SettingEntry(SettingsArea.About, Keys.DEVELOPER, R.string.about_developer, R.string.about_developer_summary),
        SettingEntry(SettingsArea.About, Keys.SOURCE_CODE, R.string.about_source_code, R.string.about_source_code_summary),
        SettingEntry(SettingsArea.About, Keys.LICENCES, R.string.about_licences, keywords = R.string.search_kw_licences),
        SettingEntry(SettingsArea.About, Keys.PRIVACY, R.string.about_privacy, R.string.about_privacy_summary),
    )

/** Row keys on the Settings pages, shared by the pages and [SettingsIndex]. */
internal object Keys {
    const val AUTOPLAY = "autoplay"
    const val QUALITY_WIFI = "quality_wifi"
    const val QUALITY_MOBILE = "quality_mobile"
    const val NORMALIZE = "normalize"
    const val SKIP_SILENCE = "skip_silence"
    const val CROSSFADE = "crossfade"
    const val HIDE_VIDEO_ONLY = "hide_video_only"
    const val STREAMING_METHOD = "streaming_method"
    const val PIPED = "piped"
    const val PLAY_VIDEOS = "play_videos"
    const val VIDEO_WIFI_ONLY = "video_wifi_only"
    const val VIDEO_QUALITY = "video_quality"
    const val CAPTIONS = "captions"
    const val PIP = "pip"
    const val OPEN_DOWNLOADS = "open_downloads"
    const val STORAGE_LIMIT = "storage_limit"
    const val DOWNLOAD_WIFI_ONLY = "download_wifi_only"
    const val DOWNLOAD_VIDEO_QUALITY = "download_video_quality"
    const val DOWNLOAD_LIKED = "download_liked"
    const val THEME = "theme"
    const val TINT_PLAYER = "tint_player"
    const val GLOW = "glow"
    const val CONTENT_LANGUAGE = "content_language"
    const val CONTENT_COUNTRY = "content_country"
    const val COMMENT_DOTS = "comment_dots"
    const val PAUSE_HISTORY = "pause_history"
    const val CLEAR_HISTORY = "clear_history"
    const val HIDDEN_PEOPLE = "hidden_people"
    const val BACKUP_NOW = "backup_now"
    const val RESTORE = "restore"
    const val WEEKLY_BACKUP = "weekly_backup"
    const val UPDATES = "updates"
    const val DEVELOPER = "developer"
    const val SOURCE_CODE = "source_code"
    const val LICENCES = "licences"
    const val PRIVACY = "privacy"
}

/** A setting with its words resolved, ready to show as a result. */
internal class SettingResult(val entry: SettingEntry, val text: SettingText, val subtitle: String)

/** [SettingsIndex] in the phone's language. */
@Composable
internal fun settingResults(): List<SettingResult> {
    val separator = " › "
    // stringResource in a loop is fine here: the list never changes size.
    return SettingsIndex.map { entry ->
        val trail = (entry.area.trail.toList() + listOfNotNull(entry.section))
            .let { if (entry.key == null) it.dropLast(1) else it }
            .map { stringResource(it) }
            .joinToString(separator)
        val title = stringResource(entry.title)
        val summary = entry.summary?.let { stringResource(it) }
        val keywords = entry.keywords?.let { stringResource(it) }.orEmpty()
        SettingResult(
            entry = entry,
            text = SettingText(title, summary, trail, keywords),
            // A page shows what is on it; a setting shows where it is.
            subtitle = if (entry.key == null) summary.orEmpty() else trail,
        )
    }
}

/** The search field at the top of Settings. */
@Composable
internal fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = FrequencyTheme.type.bodyStrong,
        placeholder = { Text(stringResource(R.string.settings_search_hint), style = FrequencyTheme.type.body) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                FrequencyIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.settings_search_clear),
                    onClick = { onQueryChange("") },
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        shape = FrequencyShapes.Pill,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = colors.text,
            focusedLeadingIconColor = colors.text,
            unfocusedLeadingIconColor = colors.textSecondary,
            focusedPlaceholderColor = colors.textSecondary,
            unfocusedPlaceholderColor = colors.textSecondary,
        ),
    )
}

/** What Settings shows while there is something in the search field. */
internal fun LazyListScope.settingsSearchResults(query: String, results: List<SettingResult>, onOpen: (SettingEntry) -> Unit) {
    if (results.isEmpty()) {
        item {
            Text(
                stringResource(R.string.settings_search_none, query.trim()),
                style = FrequencyTheme.type.body,
                color = FrequencyTheme.colors.textSecondary,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        return
    }
    items(results, key = { "${it.entry.area}/${it.entry.key}/${it.entry.title}" }) { result ->
        NavigationRow(
            title = result.text.title,
            summary = result.subtitle.ifEmpty { null },
            onClick = { onOpen(result.entry) },
        )
    }
}

private const val FOCUS_KEY = "settings_focus"

/** Opens the page [entry] is on and asks it to point at the setting. */
internal fun NavController.openSetting(entry: SettingEntry) {
    navigate(entry.area.route)
    if (entry.key != null) currentBackStackEntry?.savedStateHandle.set(FOCUS_KEY, entry.key)
}

/** The setting this page was opened to point at, once: coming back to the page later doesn't point again. */
@Composable
internal fun rememberSettingFocus(entry: NavBackStackEntry): String? =
    remember(entry) { entry.savedStateHandle.remove<String>(FOCUS_KEY) }

/** The key of the row being pointed at on this page, if any. */
internal val LocalSettingFocus = compositionLocalOf<String?> { null }

/** A row search can point at: [key] is its key in the list, and it lights up briefly when pointed at. */
internal fun LazyListScope.setting(key: String, content: @Composable () -> Unit) {
    item(key = key) { FocusHighlight(key, content) }
}

@Composable
private fun FocusHighlight(key: String, content: @Composable () -> Unit) {
    if (LocalSettingFocus.current != key) {
        content()
        return
    }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        glow.animateTo(1f, tween(250))
        delay(1_400)
        glow.animateTo(0f, tween(900))
    }
    val color = FrequencyTheme.colors.text
    Box(
        Modifier.drawBehind {
            // A little wider than the row, so the light reaches past the text into the page margin.
            val bleed = 8.dp.toPx()
            drawRoundRect(
                color = color.copy(alpha = 0.10f * glow.value),
                topLeft = Offset(-bleed, 0f),
                size = Size(size.width + bleed * 2, size.height),
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
        },
    ) { content() }
}

/** Scrolls until the row with [key] is on screen, with the row above it for context. */
internal suspend fun LazyListState.scrollToSetting(key: String) {
    snapshotFlow { layoutInfo.totalItemsCount }.first { it > 0 }
    repeat(60) {
        val info = layoutInfo
        val found = info.visibleItemsInfo.firstOrNull { it.key == key }
        if (found != null) {
            val bottom = info.viewportSize.height - info.afterContentPadding
            if (found.offset < 0 || found.offset + found.size > bottom) {
                animateScrollToItem((found.index - 1).coerceAtLeast(0))
            }
            return
        }
        val first = info.visibleItemsInfo.firstOrNull()?.index ?: return
        val last = info.visibleItemsInfo.last().index
        if (last >= info.totalItemsCount - 1 && !canScrollForward) return
        // Rows are only laid out once on screen, so step through the page until it shows up.
        scrollToItem(maxOf(last, first + 1))
        withFrameNanos { }
    }
}
