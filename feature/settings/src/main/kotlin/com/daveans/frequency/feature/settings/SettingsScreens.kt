package com.daveans.frequency.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.design.component.BrandMark
import com.daveans.frequency.core.design.component.LocalRowInset
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RadioGroup
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.YouTubeClient
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object SettingsRoute
@Serializable internal data object AppearanceRoute
@Serializable data object PlaybackRoute
/** Streaming method and the Piped proxy: what "Try another method" on the player opens. */
@Serializable data object StreamingMethodRoute
@Serializable internal data object MusicVideosRoute
/** Content language and country, and what search shows. */
@Serializable internal data object ContentRoute
@Serializable internal data object CommentsRoute
/** Listening history and privacy. */
@Serializable internal data object PrivacyRoute
@Serializable internal data object AboutRoute
@Serializable internal data object LicencesRoute

/** What was marked "Not interested", to bring back. */
@Serializable internal data object NotInterestedRoute

/** Settings and its pages. Each page opens on top of the tab you came from. */
fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    settingsRepository: SettingsRepository,
    library: LibraryRepository,
    appInfo: AppInfo,
    extras: SettingsExtras,
    onTakeTour: () -> Unit,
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
                    if (entry.key == Keys.TOUR) onTakeTour() else navController.openSetting(entry)
                })
                return@SettingsPage
            }
            // The switches people change most, without opening a page (David, 13 December 2026).
            settingsGroup(R.string.settings_quick) {
                row {
                    SwitchRow(
                        title = stringResource(R.string.video_play),
                        summary = stringResource(R.string.video_play_short),
                        checked = settings.playVideos,
                        onCheckedChange = { on -> viewModel.update { it.copy(playVideos = on) } },
                    )
                }
                row {
                    SwitchRow(
                        title = stringResource(R.string.video_wifi_only),
                        summary = stringResource(R.string.video_wifi_only_summary),
                        checked = settings.videoWifiOnly,
                        onCheckedChange = { on -> viewModel.update { it.copy(videoWifiOnly = on) } },
                    )
                }
                row {
                    SwitchRow(
                        title = stringResource(R.string.downloads_wifi_only),
                        summary = stringResource(R.string.downloads_wifi_only_summary),
                        checked = settings.downloadWifiOnly,
                        onCheckedChange = { on -> viewModel.update { it.copy(downloadWifiOnly = on) } },
                    )
                }
                row {
                    NavigationRow(
                        title = stringResource(R.string.downloads_limit),
                        value = limitLabel(settings.downloadLimitMb),
                        onClick = { navController.openSetting(DownloadsStorageRoute, Keys.STORAGE_LIMIT) },
                    )
                }
            }
            // Then every page, in groups by what it's about: listening, how the app looks and
            // what it shows, your data, and the app itself.
            settingsGroup(R.string.settings_group_listening) {
                row { PageRow(R.string.settings_playback, R.string.settings_playback_summary, Icons.Rounded.GraphicEq) { navController.navigate(PlaybackRoute) } }
                row { PageRow(R.string.video_section, R.string.settings_videos_summary, Icons.Rounded.OndemandVideo) { navController.navigate(MusicVideosRoute) } }
                row { PageRow(R.string.settings_downloads, R.string.settings_downloads_summary, Icons.Rounded.Download) { navController.navigate(DownloadsStorageRoute) } }
            }
            settingsGroup(R.string.settings_group_personalise) {
                row { PageRow(R.string.settings_appearance, R.string.settings_appearance_summary, Icons.Rounded.Palette) { navController.navigate(AppearanceRoute) } }
                row { PageRow(R.string.settings_content, R.string.settings_content_summary, Icons.Rounded.Language) { navController.navigate(ContentRoute) } }
                row { PageRow(R.string.settings_comments, R.string.settings_comments_summary, Icons.Rounded.ChatBubble) { navController.navigate(CommentsRoute) } }
            }
            settingsGroup(R.string.settings_group_data) {
                row { PageRow(R.string.settings_privacy, R.string.settings_privacy_summary, Icons.Rounded.History) { navController.navigate(PrivacyRoute) } }
                row { PageRow(R.string.settings_backup, R.string.settings_backup_summary, Icons.Rounded.Backup) { navController.navigate(BackupRoute) } }
            }
            settingsGroup(R.string.settings_group_app) {
                row { PageRow(R.string.settings_tour, R.string.settings_tour_summary, Icons.Rounded.Explore, onTakeTour) }
                row {
                    NavigationRow(
                        title = stringResource(R.string.settings_about),
                        summary = stringResource(R.string.settings_about_summary_version, appInfo.versionName),
                        icon = Icons.Rounded.Info,
                        onClick = { navController.navigate(AboutRoute) },
                    )
                }
            }
        }
    }
    composable<AppearanceRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(title = stringResource(R.string.settings_appearance), onBack = back, focus = focus) {
            settingsGroup(R.string.appearance_theme) {
                row(Keys.THEME) {
                    RadioGroup(
                        options = themeOptions(),
                        selected = settings.themeMode,
                        onSelect = viewModel::setThemeMode,
                    )
                }
            }
            settingsGroup(R.string.appearance_color_style) {
                row(Keys.COLOR_STYLE) {
                    ColorStyleChoice(selected = settings.colorStyle, onSelect = viewModel::setColorStyle)
                }
            }
            settingsGroup(R.string.appearance_player) {
                row(Keys.TINT_PLAYER) {
                    SwitchRow(
                        title = stringResource(R.string.appearance_tint_player),
                        summary = stringResource(R.string.appearance_tint_player_summary),
                        checked = settings.tintPlayerFromCover,
                        onCheckedChange = viewModel::setTintPlayerFromCover,
                    )
                }
                row(Keys.GLOW) {
                    SwitchRow(
                        title = stringResource(R.string.appearance_glow),
                        summary = stringResource(R.string.appearance_glow_summary),
                        checked = settings.glowWhilePlaying,
                        onCheckedChange = viewModel::setGlowWhilePlaying,
                    )
                }
            }
        }
    }
    composable<ContentRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(title = stringResource(R.string.settings_content), onBack = back, focus = focus) {
            contentLocaleSettings(viewModel, settings)
            settingsGroup(R.string.content_search) {
                row(Keys.HIDE_VIDEO_ONLY) {
                    SwitchRow(
                        title = stringResource(R.string.playback_hide_video_only),
                        summary = stringResource(R.string.playback_hide_video_only_summary),
                        checked = settings.hideVideoOnlyResults,
                        onCheckedChange = viewModel::setHideVideoOnly,
                    )
                }
            }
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
            settingsGroup {
                row(Keys.AUTOPLAY) {
                    SwitchRow(
                        title = stringResource(R.string.playback_autoplay),
                        summary = stringResource(R.string.playback_autoplay_summary),
                        checked = settings.autoplay,
                        onCheckedChange = viewModel::setAutoplay,
                    )
                }
            }
            audioSettings(viewModel, settings)
            settingsGroup(R.string.playback_advanced) {
                row(Keys.STREAMING_METHOD) {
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
    }
    composable<StreamingMethodRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val automatic = stringResource(R.string.playback_method_automatic)
        val pipedLabel = stringResource(R.string.piped_only)
        SettingsPage(title = stringResource(R.string.playback_method), onBack = back, focus = focus) {
            settingsGroup(note = R.string.playback_method_note) {
                row {
                    val options = listOf<Pair<String?, String>>(null to automatic) +
                        YouTubeClient.known.values.filter { it.givesDirectUrls }.map { it.name to it.name } +
                        (if (settings.pipedInstance != null) listOf<Pair<String?, String>>(PIPED to pipedLabel) else emptyList())
                    RadioGroup(
                        options = options,
                        selected = settings.pinnedStreamClient,
                        onSelect = viewModel::setPinnedStreamClient,
                    )
                }
            }
            pipedSettings(viewModel, settings)
        }
    }
    composable<MusicVideosRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(title = stringResource(R.string.video_section), onBack = back, focus = focus) {
            videoSettings(viewModel, settings, openDownloadQuality = { navController.openSetting(DownloadsStorageRoute, Keys.DOWNLOAD_VIDEO_QUALITY) })
        }
    }
    composable<CommentsRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val hiddenPeople by remember { library.hiddenCommentAuthors() }.collectAsStateWithLifecycle(initialValue = null)
        val hidden = hiddenPeople.orEmpty()
        val scope = rememberCoroutineScope()
        SettingsPage(title = stringResource(R.string.settings_comments), onBack = back, focus = focus, ready = hiddenPeople != null) {
            settingsGroup {
                row(Keys.COMMENT_DOTS) {
                    SwitchRow(
                        title = stringResource(R.string.comments_dots),
                        summary = stringResource(R.string.comments_dots_summary),
                        checked = settings.commentDotsOnSeekBar,
                        onCheckedChange = viewModel::setCommentDots,
                    )
                }
            }
            if (hidden.isEmpty()) {
                settingsGroup(R.string.hidden_people) {
                    row(Keys.HIDDEN_PEOPLE) {
                        Text(
                            stringResource(R.string.hidden_people_none),
                            style = FrequencyTheme.type.body,
                            color = FrequencyTheme.colors.textSecondary,
                            modifier = Modifier.padding(horizontal = CardInset, vertical = 14.dp),
                        )
                    }
                }
            } else {
                settingsGroup(R.string.hidden_people) {
                    hidden.forEachIndexed { i, person ->
                        row(if (i == 0) Keys.HIDDEN_PEOPLE else "hidden:${person.channelId}") {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = CardInset, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(person.name, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text, modifier = Modifier.weight(1f))
                                QuietButton(stringResource(R.string.hidden_people_show), { scope.launch { library.unhideCommentAuthor(person.channelId) } })
                            }
                        }
                    }
                }
            }
        }
    }
    composable<PrivacyRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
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
                containerColor = FrequencyTheme.colors.sheet,
            )
        }
        SettingsPage(title = stringResource(R.string.settings_privacy), onBack = back, focus = focus) {
            settingsGroup(R.string.account_history, note = R.string.privacy_note) {
                row(Keys.PAUSE_HISTORY) {
                    SwitchRow(
                        title = stringResource(R.string.history_pause),
                        summary = stringResource(R.string.history_pause_summary),
                        checked = settings.historyPaused,
                        onCheckedChange = viewModel::setHistoryPaused,
                    )
                }
                row(Keys.CLEAR_HISTORY) {
                    NavigationRow(
                        title = stringResource(R.string.history_clear),
                        summary = stringResource(R.string.history_clear_summary),
                        icon = Icons.Rounded.DeleteOutline,
                        onClick = { confirmClear = true },
                        showChevron = false,
                    )
                }
            }
            settingsGroup(R.string.privacy_suggestions) {
                row(Keys.NOT_INTERESTED) {
                    val count = settings.notInterested.run { songs.size + albums.size + artists.size }
                    NavigationRow(
                        title = stringResource(R.string.not_interested),
                        summary = stringResource(R.string.not_interested_summary),
                        icon = Icons.Rounded.Block,
                        value = count.takeIf { it > 0 }?.toString(),
                        onClick = { navController.navigate(NotInterestedRoute) },
                    )
                }
            }
        }
    }
    composable<NotInterestedRoute> {
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { extras.nameNotInterested() }
        NotInterestedPage(settings.notInterested, onChange = viewModel::updateNotInterested, onBack = back)
    }
    composable<AboutRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val uriHandler = LocalUriHandler.current
        SettingsPage(title = stringResource(R.string.about_title), onBack = back, focus = focus) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BrandMark(size = 64.dp)
                    Text("Frequency", style = FrequencyTheme.type.title, color = FrequencyTheme.colors.text, modifier = Modifier.padding(top = 8.dp))
                    Text(
                        stringResource(R.string.about_version, appInfo.versionName, appInfo.versionCode),
                        style = FrequencyTheme.type.label,
                        color = FrequencyTheme.colors.textSecondary,
                    )
                    Text(
                        stringResource(R.string.about_tagline),
                        style = FrequencyTheme.type.body,
                        color = FrequencyTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            settingsGroup(R.string.about_updates) {
                row(Keys.UPDATES) { UpdateSection(extras.updates) }
                row(Keys.AUTO_UPDATE) { AutoUpdateRow(extras.updates) }
            }
            settingsGroup(R.string.about_more) {
                row(Keys.SOURCE_CODE) {
                    NavigationRow(
                        title = stringResource(R.string.about_source_code),
                        summary = stringResource(R.string.about_source_code_summary),
                        icon = Icons.Rounded.Code,
                        onClick = { uriHandler.openUri(appInfo.sourceCodeUrl) },
                    )
                }
                row(Keys.DEVELOPER) {
                    NavigationRow(
                        title = stringResource(R.string.about_developer),
                        summary = stringResource(R.string.about_developer_summary),
                        icon = Icons.Rounded.Person,
                        onClick = { uriHandler.openUri(DEVELOPER_URL) },
                    )
                }
                row(Keys.LICENCES) {
                    NavigationRow(
                        title = stringResource(R.string.about_licences),
                        summary = stringResource(R.string.about_licences_summary),
                        icon = Icons.Rounded.Description,
                        onClick = { navController.navigate(LicencesRoute) },
                    )
                }
                row(Keys.PRIVACY) {
                    NavigationRow(
                        title = stringResource(R.string.about_privacy),
                        summary = stringResource(R.string.about_privacy_summary),
                        icon = Icons.Rounded.Lock,
                        onClick = { navController.navigate(PrivacyRoute) },
                    )
                }
            }
        }
    }
    composable<LicencesRoute> {
        val uriHandler = LocalUriHandler.current
        SettingsPage(title = stringResource(R.string.licences_title), onBack = back) {
            item { SettingsNote(stringResource(R.string.licences_intro), Modifier.padding(bottom = 4.dp)) }
            settingsGroup {
                Credits.forEach { credit ->
                    row {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { uriHandler.openUri(credit.url) }
                                .padding(horizontal = CardInset, vertical = 10.dp),
                        ) {
                            Text(credit.name, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
                            Text(credit.licence, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

/** A row on the main Settings page that opens one page. */
@Composable
private fun PageRow(@StringRes title: Int, @StringRes summary: Int, icon: ImageVector, onClick: () -> Unit) {
    NavigationRow(
        title = stringResource(title),
        summary = stringResource(summary),
        icon = icon,
        onClick = onClick,
    )
}

private const val DEVELOPER_URL = "https://github.com/daveans1"

/** About › Updates: check now, and the update itself when there is one. */
@Composable
private fun UpdateSection(updates: UpdateActions) {
    val state by updates.state.collectAsStateWithLifecycle()
    Column {
        NavigationRow(
            title = stringResource(R.string.about_check_updates),
            summary = when (val s = state) {
                UpdateState.Idle -> stringResource(R.string.about_update_idle)
                UpdateState.Checking -> stringResource(R.string.about_update_checking)
                UpdateState.UpToDate -> stringResource(R.string.about_update_latest)
                is UpdateState.Failed -> stringResource(
                    when (s.error) {
                        UpdateError.Offline -> R.string.about_update_failed_offline
                        UpdateError.Slow -> R.string.about_update_failed_slow
                        UpdateError.Unreachable -> R.string.about_update_failed_unreachable
                    },
                )
                is UpdateState.Available -> stringResource(R.string.about_update_available, s.update.versionName)
                is UpdateState.Downloading -> {
                    val percent = s.progress?.let { (it * 100).toInt() } ?: 0
                    when (s.status) {
                        DownloadStatus.Active -> s.progress?.let { stringResource(R.string.about_update_downloading_pct, percent) }
                            ?: stringResource(R.string.about_update_downloading)
                        DownloadStatus.WaitingForNetwork -> stringResource(R.string.about_update_waiting, percent)
                        DownloadStatus.Retrying -> stringResource(R.string.about_update_retrying, percent)
                    }
                }
                is UpdateState.Paused -> stringResource(
                    if (s.error == UpdateError.Slow) R.string.about_update_paused_slow else R.string.about_update_paused,
                    s.progress?.let { (it * 100).toInt() } ?: 0,
                )
                is UpdateState.Ready -> stringResource(R.string.about_update_ready, s.update.versionName)
            },
            icon = Icons.Rounded.SystemUpdate,
            onClick = updates::check,
        )
        Column(Modifier.padding(horizontal = LocalRowInset.current)) { UpdateProgress(state, updates) }
    }
}

@Composable
private fun UpdateProgress(state: UpdateState, updates: UpdateActions) {
    val colors = FrequencyTheme.colors
    run {
        // While the update downloads: how far along, and a way to stop it. Once found: what's new and the button.
        val update = when (val s = state) {
            is UpdateState.Available -> s.update
            is UpdateState.Paused -> s.update
            is UpdateState.Ready -> s.update
            else -> null
        }
        (state as? UpdateState.Downloading)?.let { s ->
            val progress = s.progress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = colors.accentStrong,
                    trackColor = colors.placeholder,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = colors.accentStrong,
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
            WhatsNew(update, Modifier.padding(top = 8.dp))
            PrimaryButton(
                when (state) {
                    is UpdateState.Ready -> stringResource(R.string.about_update_install, update.versionName)
                    is UpdateState.Paused -> stringResource(R.string.about_update_resume)
                    else -> stringResource(R.string.about_update_download, update.versionName)
                },
                updates::download,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        }
    }
}

/** About › Updates: the daily check. */
@Composable
private fun AutoUpdateRow(updates: UpdateActions) {
    val auto by updates.autoCheck.collectAsStateWithLifecycle()
    SwitchRow(
        title = stringResource(R.string.about_auto_update),
        summary = stringResource(R.string.about_auto_update_summary),
        checked = auto,
        onCheckedChange = updates::setAutoCheck,
    )
}
