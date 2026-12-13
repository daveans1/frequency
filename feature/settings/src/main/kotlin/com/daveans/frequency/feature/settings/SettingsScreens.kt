package com.daveans.frequency.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.design.component.BrandMark
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.PageHeader
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RadioGroup
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.YouTubeClient
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object SettingsRoute
@Serializable internal data object AppearanceRoute
@Serializable data object PlaybackRoute
/** Streaming method and the Piped proxy: what "Try another method" on the player opens. */
@Serializable data object StreamingMethodRoute
@Serializable internal data object MusicVideosRoute
@Serializable internal data object CommentsPrivacyRoute
@Serializable internal data object AboutRoute
@Serializable internal data object LicencesRoute

/** Settings and its pages. Each page opens on top of the tab you came from. */
fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    settingsRepository: SettingsRepository,
    library: LibraryRepository,
    appInfo: AppInfo,
    extras: SettingsExtras,
) {
    val back: () -> Unit = { navController.popBackStack() }
    listeningGraph(settingsRepository, extras, back)
    composable<SignInRoute> {
        SignInScreen(actions = extras.account, onDone = back, onBack = back)
    }
    composable<SettingsRoute> {
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        // Search finds any setting on any page and opens it (David, 13 December 2026).
        var query by rememberSaveable { mutableStateOf("") }
        BackHandler(enabled = query.isNotEmpty()) { query = "" }
        val focusManager = LocalFocusManager.current
        val index = settingResults()
        val results = searchSettings(index, query) { it.text }
        SettingsPage(
            title = stringResource(R.string.settings_title),
            onBack = back,
            top = { SettingsSearchField(query, onQueryChange = { query = it }) },
        ) {
            if (query.isNotBlank()) {
                settingsSearchResults(query, results, onOpen = { entry ->
                    focusManager.clearFocus()
                    navController.openSetting(entry)
                })
                return@SettingsPage
            }
            // The switches people change most, without opening a page (David, 13 December 2026).
            item { SectionHeader(stringResource(R.string.settings_quick)) }
            item {
                SwitchRow(
                    title = stringResource(R.string.video_play),
                    summary = stringResource(R.string.video_play_short),
                    checked = settings.playVideos,
                    onCheckedChange = { on -> viewModel.update { it.copy(playVideos = on) } },
                )
            }
            item {
                SwitchRow(
                    title = stringResource(R.string.video_wifi_only),
                    summary = stringResource(R.string.video_wifi_only_summary),
                    checked = settings.videoWifiOnly,
                    onCheckedChange = { on -> viewModel.update { it.copy(videoWifiOnly = on) } },
                )
            }
            item {
                SwitchRow(
                    title = stringResource(R.string.downloads_wifi_only),
                    summary = stringResource(R.string.downloads_wifi_only_summary),
                    checked = settings.downloadWifiOnly,
                    onCheckedChange = { on -> viewModel.update { it.copy(downloadWifiOnly = on) } },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.downloads_limit),
                    value = limitLabel(settings.downloadLimitMb),
                    onClick = { navController.navigate(DownloadsStorageRoute) },
                )
            }
            item { SectionHeader(stringResource(R.string.settings_all), Modifier.padding(top = 16.dp)) }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_playback),
                    summary = stringResource(R.string.settings_playback_summary),
                    icon = Icons.Rounded.GraphicEq,
                    onClick = { navController.navigate(PlaybackRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.video_section),
                    summary = stringResource(R.string.settings_videos_summary),
                    icon = Icons.Rounded.OndemandVideo,
                    onClick = { navController.navigate(MusicVideosRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_downloads),
                    summary = stringResource(R.string.settings_downloads_summary),
                    icon = Icons.Rounded.Download,
                    onClick = { navController.navigate(DownloadsStorageRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_appearance),
                    summary = stringResource(R.string.settings_appearance_summary),
                    icon = Icons.Rounded.Palette,
                    onClick = { navController.navigate(AppearanceRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_comments_privacy),
                    summary = stringResource(R.string.settings_comments_privacy_summary),
                    icon = Icons.Rounded.ChatBubble,
                    onClick = { navController.navigate(CommentsPrivacyRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_backup),
                    summary = stringResource(R.string.settings_backup_summary),
                    icon = Icons.Rounded.Backup,
                    onClick = { navController.navigate(BackupRoute) },
                )
            }
            item {
                NavigationRow(
                    title = stringResource(R.string.settings_about),
                    summary = stringResource(R.string.settings_about_summary),
                    icon = Icons.Rounded.Info,
                    onClick = { navController.navigate(AboutRoute) },
                )
            }
        }
    }
    composable<AppearanceRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(title = stringResource(R.string.settings_appearance), onBack = back, focus = focus) {
            item { SectionHeader(stringResource(R.string.appearance_theme)) }
            setting(Keys.THEME) {
                RadioGroup(
                    options = themeOptions(),
                    selected = settings.themeMode,
                    onSelect = viewModel::setThemeMode,
                )
            }
            setting(Keys.TINT_PLAYER) {
                SwitchRow(
                    title = stringResource(R.string.appearance_tint_player),
                    summary = stringResource(R.string.appearance_tint_player_summary),
                    checked = settings.tintPlayerFromCover,
                    onCheckedChange = viewModel::setTintPlayerFromCover,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            setting(Keys.GLOW) {
                SwitchRow(
                    title = stringResource(R.string.appearance_glow),
                    summary = stringResource(R.string.appearance_glow_summary),
                    checked = settings.glowWhilePlaying,
                    onCheckedChange = viewModel::setGlowWhilePlaying,
                )
            }
            contentLocaleSettings(viewModel, settings)
        }
    }
    composable<PlaybackRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val automatic = stringResource(R.string.playback_method_automatic)
        val pipedLabel = stringResource(R.string.piped_only)
        // Most changed first: autoplay and quality; the streaming method, for troubleshooting, last.
        SettingsPage(title = stringResource(R.string.settings_playback), onBack = back, focus = focus) {
            setting(Keys.AUTOPLAY) {
                SwitchRow(
                    title = stringResource(R.string.playback_autoplay),
                    summary = stringResource(R.string.playback_autoplay_summary),
                    checked = settings.autoplay,
                    onCheckedChange = viewModel::setAutoplay,
                )
            }
            audioSettings(viewModel, settings)
            setting(Keys.HIDE_VIDEO_ONLY) {
                SwitchRow(
                    title = stringResource(R.string.playback_hide_video_only),
                    summary = stringResource(R.string.playback_hide_video_only_summary),
                    checked = settings.hideVideoOnlyResults,
                    onCheckedChange = viewModel::setHideVideoOnly,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            item { SectionHeader(stringResource(R.string.playback_advanced), Modifier.padding(top = 12.dp)) }
            setting(Keys.STREAMING_METHOD) {
                NavigationRow(
                    title = stringResource(R.string.playback_method),
                    value = when (settings.pinnedStreamClient) {
                        null -> automatic
                        PIPED -> pipedLabel
                        else -> settings.pinnedStreamClient
                    },
                    onClick = { navController.navigate(StreamingMethodRoute) },
                )
            }
        }
    }
    composable<StreamingMethodRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val automatic = stringResource(R.string.playback_method_automatic)
        val pipedLabel = stringResource(R.string.piped_only)
        SettingsPage(title = stringResource(R.string.playback_method), onBack = back, focus = focus) {
            item {
                Text(
                    stringResource(R.string.playback_method_note),
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                )
            }
            item {
                val options = listOf<Pair<String?, String>>(null to automatic) +
                    YouTubeClient.known.values.filter { it.givesDirectUrls }.map { it.name to it.name } +
                    (if (settings.pipedInstance != null) listOf<Pair<String?, String>>(PIPED to pipedLabel) else emptyList())
                RadioGroup(
                    options = options,
                    selected = settings.pinnedStreamClient,
                    onSelect = viewModel::setPinnedStreamClient,
                )
            }
            pipedSettings(viewModel, settings)
        }
    }
    composable<MusicVideosRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(title = stringResource(R.string.video_section), onBack = back, focus = focus) {
            videoSettings(viewModel, settings, openDownloads = { navController.navigate(DownloadsStorageRoute) })
        }
    }
    composable<CommentsPrivacyRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val hidden by library.hiddenCommentAuthors().collectAsStateWithLifecycle(initialValue = emptyList())
        val scope = rememberCoroutineScope()
        var confirmClear by remember { mutableStateOf(false) }
        val cleared = stringResource(R.string.history_cleared)
        val actions = LocalMusicActions.current
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text(stringResource(R.string.history_clear_title)) },
                text = { Text(stringResource(R.string.history_clear_body)) },
                confirmButton = {
                    PrimaryButton(stringResource(R.string.history_clear_confirm), {
                        confirmClear = false
                        scope.launch {
                            library.clearHistory()
                            actions.showMessage(cleared)
                        }
                    })
                },
                dismissButton = { QuietButton(stringResource(R.string.settings_cancel), { confirmClear = false }) },
                containerColor = FrequencyTheme.colors.background,
            )
        }
        SettingsPage(title = stringResource(R.string.settings_comments_privacy), onBack = back, focus = focus) {
            setting(Keys.COMMENT_DOTS) {
                SwitchRow(
                    title = stringResource(R.string.comments_dots),
                    summary = stringResource(R.string.comments_dots_summary),
                    checked = settings.commentDotsOnSeekBar,
                    onCheckedChange = viewModel::setCommentDots,
                )
            }
            setting(Keys.PAUSE_HISTORY) {
                SwitchRow(
                    title = stringResource(R.string.history_pause),
                    summary = stringResource(R.string.history_pause_summary),
                    checked = settings.historyPaused,
                    onCheckedChange = viewModel::setHistoryPaused,
                )
            }
            setting(Keys.CLEAR_HISTORY) {
                NavigationRow(
                    title = stringResource(R.string.history_clear),
                    onClick = { confirmClear = true },
                    showChevron = false,
                )
            }
            setting(Keys.HIDDEN_PEOPLE) { SectionHeader(stringResource(R.string.hidden_people), Modifier.padding(top = 12.dp)) }
            if (hidden.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.hidden_people_none),
                        style = FrequencyTheme.type.caption,
                        color = FrequencyTheme.colors.textSecondary,
                    )
                }
            }
            items(hidden, key = { it.channelId }) { person ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(person.name, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text, modifier = Modifier.weight(1f))
                    QuietButton(stringResource(R.string.hidden_people_show), { scope.launch { library.unhideCommentAuthor(person.channelId) } })
                }
            }
            item {
                Text(
                    stringResource(R.string.privacy_note),
                    style = FrequencyTheme.type.body,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
    composable<AboutRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val uriHandler = LocalUriHandler.current
        SettingsPage(title = stringResource(R.string.about_title), onBack = back, focus = focus) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BrandMark(size = 64.dp)
                    Text("Frequency", style = FrequencyTheme.type.title, color = FrequencyTheme.colors.text, modifier = Modifier.padding(top = 8.dp))
                    Text(
                        stringResource(R.string.about_version, appInfo.versionName, appInfo.versionCode),
                        style = FrequencyTheme.type.label,
                        color = FrequencyTheme.colors.textSecondary,
                    )
                    Text(stringResource(R.string.about_tagline), style = FrequencyTheme.type.body, color = FrequencyTheme.colors.textSecondary)
                }
            }
            setting(Keys.UPDATES) { UpdateSection(extras.updates) }
            setting(Keys.DEVELOPER) {
                NavigationRow(
                    title = stringResource(R.string.about_developer),
                    summary = stringResource(R.string.about_developer_summary),
                    icon = Icons.Rounded.Person,
                    onClick = { uriHandler.openUri(DEVELOPER_URL) },
                )
            }
            setting(Keys.SOURCE_CODE) {
                NavigationRow(
                    title = stringResource(R.string.about_source_code),
                    summary = stringResource(R.string.about_source_code_summary),
                    icon = Icons.Rounded.Code,
                    onClick = { uriHandler.openUri(appInfo.sourceCodeUrl) },
                )
            }
            setting(Keys.LICENCES) {
                NavigationRow(
                    title = stringResource(R.string.about_licences),
                    summary = stringResource(R.string.about_licences_summary),
                    icon = Icons.Rounded.Description,
                    onClick = { navController.navigate(LicencesRoute) },
                )
            }
            setting(Keys.PRIVACY) {
                NavigationRow(
                    title = stringResource(R.string.about_privacy),
                    summary = stringResource(R.string.about_privacy_summary),
                    icon = Icons.Rounded.Lock,
                    onClick = { navController.navigate(CommentsPrivacyRoute) },
                )
            }
        }
    }
    composable<LicencesRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val uriHandler = LocalUriHandler.current
        SettingsPage(title = stringResource(R.string.licences_title), onBack = back, focus = focus) {
            item {
                Text(
                    stringResource(R.string.licences_intro),
                    style = FrequencyTheme.type.body,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(Credits, key = { it.name }) { credit ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { uriHandler.openUri(credit.url) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(credit.name, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
                    Text(credit.licence, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
                }
            }
        }
    }
}

@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    focus: String? = null,
    top: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    // Opened from a search result: bring that setting into view (it lights up itself).
    if (focus != null) LaunchedEffect(focus) { listState.scrollToSetting(focus) }
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        PageHeader(
            title = title,
            backDescription = stringResource(R.string.back),
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (top != null) {
            Box(Modifier.padding(start = FrequencyDimens.ScreenPadding, end = FrequencyDimens.ScreenPadding, bottom = 8.dp)) { top() }
        }
        // The dock and mini player float over Settings too; the clearance keeps the last row above them.
        CompositionLocalProvider(LocalSettingFocus provides focus) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = FrequencyDimens.ScreenPadding,
                    end = FrequencyDimens.ScreenPadding,
                    bottom = LocalDockClearance.current + 24.dp,
                ),
                content = content,
            )
        }
    }
}

private const val DEVELOPER_URL = "https://github.com/daveans1"

/** About › updates: check now, the daily check switch, and the update itself when there is one. */
@Composable
private fun UpdateSection(updates: UpdateActions) {
    val state by updates.state.collectAsStateWithLifecycle()
    val auto by updates.autoCheck.collectAsStateWithLifecycle()
    val colors = FrequencyTheme.colors
    Column {
        NavigationRow(
            title = stringResource(R.string.about_check_updates),
            summary = when (val s = state) {
                UpdateState.Idle -> stringResource(R.string.about_update_idle)
                UpdateState.Checking -> stringResource(R.string.about_update_checking)
                UpdateState.UpToDate -> stringResource(R.string.about_update_latest)
                UpdateState.Failed -> stringResource(R.string.about_update_failed)
                is UpdateState.Available -> stringResource(R.string.about_update_available, s.update.versionName)
                is UpdateState.Downloading -> s.progress?.let { stringResource(R.string.about_update_downloading_pct, (it * 100).toInt()) }
                    ?: stringResource(R.string.about_update_downloading)
                is UpdateState.Ready -> stringResource(R.string.about_update_ready, s.update.versionName)
            },
            icon = Icons.Rounded.SystemUpdate,
            onClick = updates::check,
        )
        val update = when (val s = state) {
            is UpdateState.Available -> s.update
            is UpdateState.Ready -> s.update
            else -> null
        }
        // While the update downloads: how far along, and a way to stop it.
        (state as? UpdateState.Downloading)?.let { s ->
            val progress = s.progress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = colors.text,
                    trackColor = colors.placeholder,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = colors.text,
                    trackColor = colors.placeholder,
                )
            }
            SecondaryButton(
                stringResource(R.string.about_update_cancel),
                updates::cancelDownload,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        }
        if (update != null) {
            update.notes?.let { notes ->
                Text(
                    stringResource(R.string.about_update_whats_new),
                    style = FrequencyTheme.type.label,
                    color = colors.text,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    notes.take(1_500),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            PrimaryButton(
                stringResource(if (state is UpdateState.Ready) R.string.about_update_install else R.string.about_update_download, update.versionName),
                updates::download,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        }
        SwitchRow(
            title = stringResource(R.string.about_auto_update),
            summary = stringResource(R.string.about_auto_update_summary),
            checked = auto,
            onCheckedChange = updates::setAutoCheck,
        )
    }
}
