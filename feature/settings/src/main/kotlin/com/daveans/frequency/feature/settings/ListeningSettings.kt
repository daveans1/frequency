package com.daveans.frequency.feature.settings

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RadioGroup
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.StreamQuality
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object DownloadsStorageRoute
@Serializable internal data object BackupRoute

/** What the phase 3 settings pages need from the app. */
class SettingsExtras(
    /** Bytes the downloaded songs take right now. */
    val downloadBytes: Flow<Long>,
    /** Bytes the saved music videos take right now. */
    val videoBytes: Flow<Long> = kotlinx.coroutines.flow.flowOf(0L),
    val openDownloads: () -> Unit,
    val backup: BackupActions,
    val account: AccountActions,
    val updates: UpdateActions,
)

/** Backup files, implemented by the app (it owns the database and settings files). */
interface BackupActions {
    /** Writes a backup file to [uri]. False if it failed. */
    suspend fun backup(uri: Uri): Boolean

    /** Reads a Frequency backup: replaces the library and settings, then restarts. */
    suspend fun restore(uri: Uri): RestoreOutcome

    /** The automatic weekly backup: where it goes and how the last one went. */
    val autoBackup: StateFlow<AutoBackupState>

    /** Turns the weekly backup on to the folder [tree] (from the folder picker), or off with null. */
    suspend fun setAutoBackupFolder(tree: Uri?): Boolean
}

/** [folderName] is null while the weekly backup is off. */
data class AutoBackupState(val folderName: String? = null, val lastAt: Long? = null, val lastFailed: Boolean = false)

sealed interface RestoreOutcome {
    /** The library and settings were replaced; the app restarts now. */
    data object Restarting : RestoreOutcome

    data object NotABackup : RestoreOutcome

    /** Made by a newer version of the app. */
    data object TooNew : RestoreOutcome

    data object Failed : RestoreOutcome
}

/** The audio half of Playback and audio: quality, loudness, silence and fades. */
internal fun androidx.compose.foundation.lazy.LazyListScope.audioSettings(viewModel: SettingsViewModel, settings: com.daveans.frequency.core.model.UserSettings) {
    item { SectionHeader(stringResource(R.string.audio_quality_wifi), Modifier.padding(top = 12.dp)) }
    setting(Keys.QUALITY_WIFI) { RadioGroup(qualityOptions(), settings.qualityWifi, onSelect = { q -> viewModel.update { it.copy(qualityWifi = q) } }) }
    item { SectionHeader(stringResource(R.string.audio_quality_mobile), Modifier.padding(top = 12.dp)) }
    setting(Keys.QUALITY_MOBILE) { RadioGroup(qualityOptions(), settings.qualityMobile, onSelect = { q -> viewModel.update { it.copy(qualityMobile = q) } }) }
    item { SectionHeader(stringResource(R.string.audio_section), Modifier.padding(top = 12.dp)) }
    setting(Keys.NORMALIZE) {
        SwitchRow(
            title = stringResource(R.string.audio_normalize),
            summary = stringResource(R.string.audio_normalize_summary),
            checked = settings.normalizeVolume,
            onCheckedChange = { on -> viewModel.update { it.copy(normalizeVolume = on) } },
        )
    }
    setting(Keys.SKIP_SILENCE) {
        SwitchRow(
            title = stringResource(R.string.audio_skip_silence),
            summary = stringResource(R.string.audio_skip_silence_summary),
            checked = settings.skipSilence,
            onCheckedChange = { on -> viewModel.update { it.copy(skipSilence = on) } },
        )
    }
    item { SectionHeader(stringResource(R.string.audio_crossfade), Modifier.padding(top = 12.dp)) }
    item {
        Text(stringResource(R.string.audio_crossfade_summary), style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
    }
    setting(Keys.CROSSFADE) {
        val off = stringResource(R.string.audio_crossfade_off)
        val options = listOf(0 to off) + listOf(3, 6, 9, 12).map { it to pluralStringResource(R.plurals.audio_seconds, it, it) }
        RadioGroup(options, settings.crossfadeSeconds, onSelect = { seconds -> viewModel.update { it.copy(crossfadeSeconds = seconds) } })
    }
}

/** Settings › Music videos: playing them, on which network, at what quality, and around them. */
internal fun androidx.compose.foundation.lazy.LazyListScope.videoSettings(
    viewModel: SettingsViewModel,
    settings: com.daveans.frequency.core.model.UserSettings,
    openDownloads: () -> Unit,
) {
    setting(Keys.PLAY_VIDEOS) {
        SwitchRow(
            title = stringResource(R.string.video_play),
            summary = stringResource(R.string.video_play_summary),
            checked = settings.playVideos,
            onCheckedChange = { on -> viewModel.update { it.copy(playVideos = on) } },
        )
    }
    setting(Keys.VIDEO_WIFI_ONLY) {
        SwitchRow(
            title = stringResource(R.string.video_wifi_only),
            summary = stringResource(R.string.video_wifi_only_summary),
            checked = settings.videoWifiOnly,
            onCheckedChange = { on -> viewModel.update { it.copy(videoWifiOnly = on) } },
        )
    }
    item { SectionHeader(stringResource(R.string.video_stream_quality), Modifier.padding(top = 12.dp)) }
    setting(Keys.VIDEO_QUALITY) {
        val options = com.daveans.frequency.core.model.VIDEO_QUALITIES.map { lines -> lines to stringResource(R.string.video_quality_lines, lines) }
        RadioGroup(options, settings.videoQuality, onSelect = { lines -> viewModel.update { it.copy(videoQuality = lines) } })
    }
    item {
        NavigationRow(
            title = stringResource(R.string.downloads_video_quality),
            value = stringResource(R.string.video_quality_lines, settings.videoDownloadQuality),
            onClick = openDownloads,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    item { SectionHeader(stringResource(R.string.video_watching), Modifier.padding(top = 12.dp)) }
    setting(Keys.CAPTIONS) {
        SwitchRow(
            title = stringResource(R.string.video_captions),
            summary = stringResource(R.string.video_captions_summary),
            checked = settings.videoCaptions,
            onCheckedChange = { on -> viewModel.update { it.copy(videoCaptions = on) } },
        )
    }
    setting(Keys.PIP) {
        SwitchRow(
            title = stringResource(R.string.video_pip),
            summary = stringResource(R.string.video_pip_summary),
            checked = settings.videoPictureInPicture,
            onCheckedChange = { on -> viewModel.update { it.copy(videoPictureInPicture = on) } },
        )
    }
}

/** "10 GB" for a limit in megabytes. */
@Composable
internal fun limitLabel(mb: Long): String = stringResource(R.string.downloads_limit_gb, (mb / 1024).toInt())

/** The Piped proxy, under Streaming method. */
internal fun androidx.compose.foundation.lazy.LazyListScope.pipedSettings(viewModel: SettingsViewModel, settings: com.daveans.frequency.core.model.UserSettings) {
    setting(Keys.PIPED) {
        var editing by remember { mutableStateOf(false) }
        NavigationRow(
            title = stringResource(R.string.piped_title),
            summary = settings.pipedInstance ?: stringResource(R.string.piped_off),
            onClick = { editing = true },
            modifier = Modifier.padding(top = 8.dp),
        )
        if (editing) {
            var text by remember { mutableStateOf(settings.pipedInstance.orEmpty()) }
            AlertDialog(
                onDismissRequest = { editing = false },
                title = { Text(stringResource(R.string.piped_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.piped_note), style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            singleLine = true,
                            placeholder = { Text("pipedapi.example.org") },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                },
                confirmButton = {
                    PrimaryButton(stringResource(R.string.piped_save), {
                        editing = false
                        val value = text.trim().ifEmpty { null }
                        viewModel.update {
                            it.copy(
                                pipedInstance = value,
                                pinnedStreamClient = if (value == null && it.pinnedStreamClient == PIPED) null else it.pinnedStreamClient,
                            )
                        }
                    })
                },
                dismissButton = {
                    QuietButton(stringResource(R.string.piped_turn_off), {
                        editing = false
                        viewModel.update { it.copy(pipedInstance = null, pinnedStreamClient = if (it.pinnedStreamClient == PIPED) null else it.pinnedStreamClient) }
                    })
                },
                containerColor = FrequencyTheme.colors.background,
            )
        }
    }
}

internal const val PIPED = "PIPED"

@Composable
private fun qualityOptions(): List<Pair<StreamQuality, String>> = listOf(
    StreamQuality.Auto to stringResource(R.string.audio_quality_auto),
    StreamQuality.Normal to stringResource(R.string.audio_quality_normal),
    StreamQuality.High to stringResource(R.string.audio_quality_high),
)

/** Content language and country for YouTube, under Appearance. */
internal fun androidx.compose.foundation.lazy.LazyListScope.contentLocaleSettings(viewModel: SettingsViewModel, settings: com.daveans.frequency.core.model.UserSettings) {
    item { SectionHeader(stringResource(R.string.content_section), Modifier.padding(top = 12.dp)) }
    setting(Keys.CONTENT_LANGUAGE) {
        var picking by remember { mutableStateOf(false) }
        val phone = stringResource(R.string.content_phone)
        NavigationRow(
            title = stringResource(R.string.content_language),
            summary = settings.contentLanguage?.let { Locale.forLanguageTag(it).displayName } ?: phone,
            onClick = { picking = true },
        )
        if (picking) {
            val options = listOf<Pair<String?, String>>(null to phone) +
                LANGUAGES.map { tag -> tag to Locale.forLanguageTag(tag).let { it.getDisplayName(it) } }
            PickerDialog(stringResource(R.string.content_language), options, settings.contentLanguage, { picking = false }) { tag ->
                picking = false
                viewModel.update { it.copy(contentLanguage = tag) }
            }
        }
    }
    setting(Keys.CONTENT_COUNTRY) {
        var picking by remember { mutableStateOf(false) }
        val phone = stringResource(R.string.content_phone)
        NavigationRow(
            title = stringResource(R.string.content_country),
            summary = settings.contentCountry?.let { Locale("", it).displayCountry } ?: phone,
            onClick = { picking = true },
        )
        if (picking) {
            val options = listOf<Pair<String?, String>>(null to phone) +
                COUNTRIES.map { it to Locale("", it).displayCountry }.sortedBy { it.second }
            PickerDialog(stringResource(R.string.content_country), options, settings.contentCountry, { picking = false }) { code ->
                picking = false
                viewModel.update { it.copy(contentCountry = code) }
            }
        }
    }
    item {
        Text(stringResource(R.string.content_note), style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
    }
}

@Composable
private fun PickerDialog(
    title: String,
    options: List<Pair<String?, String>>,
    selected: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RadioGroup(options, selected, onPick)
            }
        },
        confirmButton = { QuietButton(stringResource(R.string.settings_cancel), onDismiss) },
        containerColor = FrequencyTheme.colors.background,
    )
}

private val LANGUAGES = listOf("en", "fr", "es", "pt", "de", "it", "nl", "ar", "hi", "sw", "yo", "ha", "ig", "zu", "tr", "ru", "ja", "ko", "zh-CN")
private val COUNTRIES = listOf(
    "GH", "NG", "KE", "ZA", "CI", "SN", "CM", "UG", "TZ", "EG", "MA",
    "US", "GB", "CA", "AU", "IE", "FR", "DE", "ES", "IT", "NL", "PT", "BR", "MX", "IN", "JP", "KR",
)

internal fun NavGraphBuilder.listeningGraph(
    settingsRepository: SettingsRepository,
    extras: SettingsExtras,
    back: () -> Unit,
) {
    composable<DownloadsStorageRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val viewModel = viewModel { SettingsViewModel(settingsRepository) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val songBytes by extras.downloadBytes.collectAsStateWithLifecycle(initialValue = 0L)
        val videoBytes by extras.videoBytes.collectAsStateWithLifecycle(initialValue = 0L)
        val context = LocalContext.current
        // Storage first (what most people come here to change), then the network, then the rest.
        SettingsPage(title = stringResource(R.string.settings_downloads), onBack = back, focus = focus) {
            setting(Keys.OPEN_DOWNLOADS) {
                NavigationRow(
                    title = stringResource(R.string.downloads_open),
                    summary = stringResource(
                        R.string.downloads_used_breakdown,
                        Formatter.formatShortFileSize(context, songBytes + videoBytes),
                        Formatter.formatShortFileSize(context, settings.downloadLimitMb * 1024 * 1024),
                        Formatter.formatShortFileSize(context, songBytes),
                        Formatter.formatShortFileSize(context, videoBytes),
                    ),
                    icon = Icons.Rounded.Download,
                    onClick = extras.openDownloads,
                )
            }
            item { SectionHeader(stringResource(R.string.downloads_limit), Modifier.padding(top = 12.dp)) }
            setting(Keys.STORAGE_LIMIT) {
                val options = listOf(1L, 2L, 5L, 10L, 20L, 50L).map { gb -> gb * 1024 to stringResource(R.string.downloads_limit_gb, gb) }
                RadioGroup(options, settings.downloadLimitMb, onSelect = { mb -> viewModel.update { it.copy(downloadLimitMb = mb) } })
            }
            setting(Keys.DOWNLOAD_WIFI_ONLY) {
                SwitchRow(
                    title = stringResource(R.string.downloads_wifi_only),
                    summary = stringResource(R.string.downloads_wifi_only_summary),
                    checked = settings.downloadWifiOnly,
                    onCheckedChange = { on -> viewModel.update { it.copy(downloadWifiOnly = on) } },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            item { SectionHeader(stringResource(R.string.downloads_video_quality), Modifier.padding(top = 12.dp)) }
            item {
                Text(
                    stringResource(R.string.downloads_video_quality_note),
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                )
            }
            setting(Keys.DOWNLOAD_VIDEO_QUALITY) {
                val options = com.daveans.frequency.core.model.VIDEO_QUALITIES.map { lines -> lines to stringResource(R.string.video_quality_lines, lines) }
                RadioGroup(options, settings.videoDownloadQuality, onSelect = { lines -> viewModel.update { it.copy(videoDownloadQuality = lines) } })
            }
            setting(Keys.DOWNLOAD_LIKED) {
                SwitchRow(
                    title = stringResource(R.string.downloads_auto_liked),
                    summary = stringResource(R.string.downloads_auto_liked_summary),
                    checked = settings.autoDownloadLiked,
                    onCheckedChange = { on -> viewModel.update { it.copy(autoDownloadLiked = on) } },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            item {
                Text(
                    stringResource(R.string.downloads_settings_note),
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
    composable<BackupRoute> { entry ->
        val focus = rememberSettingFocus(entry)
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var pendingRestore by remember { mutableStateOf<Uri?>(null) }
        val savedText = stringResource(R.string.backup_saved)
        val failedText = stringResource(R.string.backup_failed)
        val notBackupText = stringResource(R.string.backup_not_a_backup)
        val tooNewText = stringResource(R.string.backup_too_new)
        val actions = LocalMusicActions.current
        fun toast(text: String) = actions.showMessage(text)

        val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            busy = true
            scope.launch {
                val ok = extras.backup.backup(uri)
                busy = false
                toast(if (ok) savedText else failedText)
            }
        }
        fun runRestore(uri: Uri) {
            busy = true
            scope.launch {
                when (extras.backup.restore(uri)) {
                    RestoreOutcome.Restarting -> Unit
                    RestoreOutcome.NotABackup -> toast(notBackupText)
                    RestoreOutcome.TooNew -> toast(tooNewText)
                    RestoreOutcome.Failed -> toast(failedText)
                }
                busy = false
            }
        }
        val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) pendingRestore = uri
        }

        pendingRestore?.let { uri ->
            AlertDialog(
                onDismissRequest = { pendingRestore = null },
                title = { Text(stringResource(R.string.backup_restore_title)) },
                text = { Text(stringResource(R.string.backup_restore_body)) },
                confirmButton = {
                    PrimaryButton(stringResource(R.string.backup_restore_confirm), {
                        pendingRestore = null
                        runRestore(uri)
                    })
                },
                dismissButton = { QuietButton(stringResource(R.string.settings_cancel), { pendingRestore = null }) },
                containerColor = FrequencyTheme.colors.background,
            )
        }
        SettingsPage(title = stringResource(R.string.settings_backup), onBack = back, focus = focus) {
            setting(Keys.BACKUP_NOW) {
                NavigationRow(
                    title = stringResource(R.string.backup_now),
                    summary = stringResource(R.string.backup_now_summary),
                    icon = Icons.Rounded.Backup,
                    onClick = { if (!busy) create.launch("frequency-backup-${LocalDate.now()}.zip") },
                )
            }
            setting(Keys.RESTORE) {
                NavigationRow(
                    title = stringResource(R.string.backup_restore),
                    summary = stringResource(R.string.backup_restore_summary),
                    icon = Icons.Rounded.Restore,
                    onClick = { if (!busy) open.launch(arrayOf("*/*")) },
                )
            }
            setting(Keys.WEEKLY_BACKUP) {
                val auto by extras.backup.autoBackup.collectAsStateWithLifecycle()
                val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
                    if (tree == null) return@rememberLauncherForActivityResult
                    busy = true
                    scope.launch {
                        val ok = extras.backup.setAutoBackupFolder(tree)
                        busy = false
                        toast(if (ok) savedText else failedText)
                    }
                }
                val folder = auto.folderName
                SwitchRow(
                    title = stringResource(R.string.backup_auto),
                    summary = when {
                        folder == null -> stringResource(R.string.backup_auto_off)
                        auto.lastFailed -> stringResource(R.string.backup_auto_failed, folder)
                        auto.lastAt != null -> stringResource(
                            R.string.backup_auto_on_last,
                            folder,
                            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(auto.lastAt!!)),
                        )
                        else -> stringResource(R.string.backup_auto_on, folder)
                    },
                    checked = folder != null,
                    onCheckedChange = { on ->
                        if (busy) return@SwitchRow
                        if (on) runCatching { pickFolder.launch(null) } else scope.launch { extras.backup.setAutoBackupFolder(null) }
                    },
                )
                if (folder != null) {
                    QuietButton(stringResource(R.string.backup_auto_change), { if (!busy) runCatching { pickFolder.launch(null) } })
                }
            }
            item {
                Text(
                    stringResource(if (busy) R.string.backup_working else R.string.backup_note),
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}
