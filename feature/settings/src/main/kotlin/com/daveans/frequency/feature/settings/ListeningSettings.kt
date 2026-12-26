package com.daveans.frequency.feature.settings

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.datastore.SettingsRepository
import com.daveans.frequency.core.design.component.BounceIn
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RadioGroup
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.StreamQuality
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.core.model.VIDEO_QUALITIES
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
    /** Looks up the titles of songs marked "Not interested" before the app kept them. */
    val nameNotInterested: suspend () -> Unit = {},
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

/** The audio half of Playback and audio: quality, sound and fades. */
internal fun LazyListScope.audioSettings(viewModel: SettingsViewModel, settings: UserSettings) {
    settingsGroup(R.string.audio_quality_wifi) {
        row(Keys.QUALITY_WIFI) { RadioGroup(qualityOptions(), settings.qualityWifi, onSelect = { q -> viewModel.update { it.copy(qualityWifi = q) } }) }
    }
    settingsGroup(R.string.audio_quality_mobile) {
        row(Keys.QUALITY_MOBILE) { RadioGroup(qualityOptions(), settings.qualityMobile, onSelect = { q -> viewModel.update { it.copy(qualityMobile = q) } }) }
    }
    settingsGroup(R.string.audio_section) {
        row(Keys.NORMALIZE) {
            SwitchRow(
                title = stringResource(R.string.audio_normalize),
                summary = stringResource(R.string.audio_normalize_summary),
                checked = settings.normalizeVolume,
                onCheckedChange = { on -> viewModel.update { it.copy(normalizeVolume = on) } },
            )
        }
        row(Keys.SKIP_SILENCE) {
            SwitchRow(
                title = stringResource(R.string.audio_skip_silence),
                summary = stringResource(R.string.audio_skip_silence_summary),
                checked = settings.skipSilence,
                onCheckedChange = { on -> viewModel.update { it.copy(skipSilence = on) } },
            )
        }
    }
    settingsGroup(R.string.audio_crossfade, note = R.string.audio_crossfade_summary) {
        row(Keys.CROSSFADE) {
            val off = stringResource(R.string.audio_crossfade_off)
            val options = listOf(0 to off) + listOf(3, 6, 9, 12).map { it to pluralStringResource(R.plurals.audio_seconds, it, it) }
            RadioGroup(options, settings.crossfadeSeconds, onSelect = { seconds -> viewModel.update { it.copy(crossfadeSeconds = seconds) } })
        }
    }
}

/** Settings › Music videos: playing them, on which network, at what quality, and around them. */
internal fun LazyListScope.videoSettings(
    viewModel: SettingsViewModel,
    settings: UserSettings,
    openDownloadQuality: () -> Unit,
) {
    settingsGroup {
        row(Keys.PLAY_VIDEOS) {
            SwitchRow(
                title = stringResource(R.string.video_play),
                summary = stringResource(R.string.video_play_summary),
                checked = settings.playVideos,
                onCheckedChange = { on -> viewModel.update { it.copy(playVideos = on) } },
            )
        }
        row(Keys.VIDEO_WIFI_ONLY) {
            SwitchRow(
                title = stringResource(R.string.video_wifi_only),
                summary = stringResource(R.string.video_wifi_only_summary),
                checked = settings.videoWifiOnly,
                onCheckedChange = { on -> viewModel.update { it.copy(videoWifiOnly = on) } },
            )
        }
    }
    settingsGroup(R.string.video_stream_quality) {
        row(Keys.VIDEO_QUALITY) {
            val options = VIDEO_QUALITIES.map { lines -> lines to stringResource(R.string.video_quality_lines, lines) }
            RadioGroup(options, settings.videoQuality, onSelect = { lines -> viewModel.update { it.copy(videoQuality = lines) } })
        }
    }
    settingsGroup(R.string.video_watching) {
        row(Keys.CAPTIONS) {
            SwitchRow(
                title = stringResource(R.string.video_captions),
                summary = stringResource(R.string.video_captions_summary),
                checked = settings.videoCaptions,
                onCheckedChange = { on -> viewModel.update { it.copy(videoCaptions = on) } },
            )
        }
        row(Keys.PIP) {
            PictureInPictureRow(settings.videoPictureInPicture) { on -> viewModel.update { it.copy(videoPictureInPicture = on) } }
        }
    }
    settingsGroup(R.string.account_downloads) {
        row {
            NavigationRow(
                title = stringResource(R.string.downloads_video_quality),
                value = stringResource(R.string.video_quality_lines, settings.videoDownloadQuality),
                onClick = openDownloadQuality,
            )
        }
    }
}

/**
 * The small-window switch. Phones with picture-in-picture use it (with the way to the phone's
 * settings when it is turned off for Frequency there); phones without it get Frequency's own
 * floating window, which needs "Display over other apps".
 */
@Composable
private fun PictureInPictureRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val support = rememberPictureInPictureSupport()
    val context = LocalContext.current
    val floating = support == PictureInPictureSupport.Floating || support == PictureInPictureSupport.FloatingNeedsPermission
    Column {
        SwitchRow(
            title = stringResource(if (floating) R.string.video_floating else R.string.video_pip),
            summary = stringResource(if (floating) R.string.video_floating_summary else R.string.video_pip_summary),
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
        if (!checked) return@Column
        when (support) {
            PictureInPictureSupport.TurnedOff -> NavigationRow(
                title = stringResource(R.string.video_pip_blocked),
                summary = stringResource(R.string.video_pip_blocked_summary),
                onClick = { context.openPictureInPictureSettings() },
            )
            PictureInPictureSupport.FloatingNeedsPermission -> NavigationRow(
                title = stringResource(R.string.video_floating_allow),
                summary = stringResource(R.string.video_floating_allow_summary),
                onClick = { context.openOverlaySettings() },
            )
            else -> Unit
        }
    }
}

/** How this phone can keep a video on screen outside the app, for Frequency. */
private enum class PictureInPictureSupport {
    /** The phone's own picture-in-picture. */
    Yes,

    /** Picture-in-picture, but turned off for Frequency in the phone's settings. */
    TurnedOff,

    /** No picture-in-picture (Android Go phones, for one): Frequency's floating window, allowed. */
    Floating,

    /** The floating window, still waiting for "Display over other apps". */
    FloatingNeedsPermission,
}

/**
 * Checked again each time the screen comes back, so allowing it in the phone's settings shows
 * here straight away.
 */
@Composable
private fun rememberPictureInPictureSupport(): PictureInPictureSupport {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return remember(lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        when {
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) ->
                if (Settings.canDrawOverlays(context)) PictureInPictureSupport.Floating else PictureInPictureSupport.FloatingNeedsPermission
            !context.pictureInPictureAllowed() -> PictureInPictureSupport.TurnedOff
            else -> PictureInPictureSupport.Yes
        }
    }
}

/** The per-app switch under Special app access › Picture-in-picture (some phones turn it off). */
private fun Context.pictureInPictureAllowed(): Boolean {
    val appOps = getSystemService(AppOpsManager::class.java) ?: return true
    val mode = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), packageName)
        }
    }.getOrDefault(AppOpsManager.MODE_ALLOWED)
    return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
}

/** The phone's picture-in-picture page for this app, or its app info page where there is none. */
private fun Context.openPictureInPictureSettings() {
    val pkg = Uri.fromParts("package", packageName, null)
    val pip = Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS", pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(pip) }.recoverCatching { startActivity(details) }
}

/** The phone's "Display over other apps" page for Frequency, or its app info page where there is none. */
private fun Context.openOverlaySettings() {
    val pkg = Uri.fromParts("package", packageName, null)
    val overlay = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(overlay) }.recoverCatching { startActivity(details) }
}

/** "10 GB" for a limit in megabytes. */
@Composable
internal fun limitLabel(mb: Long): String = stringResource(R.string.downloads_limit_gb, (mb / 1024).toInt())

/** The Piped proxy, under Streaming method. */
internal fun LazyListScope.pipedSettings(viewModel: SettingsViewModel, settings: UserSettings) {
    settingsGroup(R.string.piped_title) {
        row(Keys.PIPED) {
            var editing by remember { mutableStateOf(false) }
            NavigationRow(
                title = stringResource(R.string.piped_title),
                summary = settings.pipedInstance ?: stringResource(R.string.piped_off),
                onClick = { editing = true },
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
                    containerColor = FrequencyTheme.colors.sheet,
                )
            }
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

/** Content language and country for YouTube, under Home and search. */
internal fun LazyListScope.contentLocaleSettings(viewModel: SettingsViewModel, settings: UserSettings) {
    settingsGroup(R.string.content_section, note = R.string.content_note) {
        row(Keys.CONTENT_LANGUAGE) {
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
        row(Keys.CONTENT_COUNTRY) {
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
                BounceIn { RadioGroup(options, selected, onPick) }
            }
        },
        confirmButton = { QuietButton(stringResource(R.string.settings_cancel), onDismiss) },
        containerColor = FrequencyTheme.colors.sheet,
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
        // Storage first (what most people come here to change), then when to download, then video quality.
        SettingsPage(title = stringResource(R.string.settings_downloads), onBack = back, focus = focus) {
            settingsGroup {
                row(Keys.OPEN_DOWNLOADS) {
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
            }
            settingsGroup(R.string.downloads_limit) {
                row(Keys.STORAGE_LIMIT) {
                    val options = listOf(1L, 2L, 5L, 10L, 20L, 50L).map { gb -> gb * 1024 to stringResource(R.string.downloads_limit_gb, gb) }
                    RadioGroup(options, settings.downloadLimitMb, onSelect = { mb -> viewModel.update { it.copy(downloadLimitMb = mb) } })
                }
            }
            settingsGroup(R.string.downloads_when) {
                row(Keys.DOWNLOAD_WIFI_ONLY) {
                    SwitchRow(
                        title = stringResource(R.string.downloads_wifi_only),
                        summary = stringResource(R.string.downloads_wifi_only_summary),
                        checked = settings.downloadWifiOnly,
                        onCheckedChange = { on -> viewModel.update { it.copy(downloadWifiOnly = on) } },
                    )
                }
                row(Keys.DOWNLOAD_LIKED) {
                    SwitchRow(
                        title = stringResource(R.string.downloads_auto_liked),
                        summary = stringResource(R.string.downloads_auto_liked_summary),
                        checked = settings.autoDownloadLiked,
                        onCheckedChange = { on -> viewModel.update { it.copy(autoDownloadLiked = on) } },
                    )
                }
            }
            settingsGroup(R.string.downloads_video_quality, note = R.string.downloads_video_quality_note) {
                row(Keys.DOWNLOAD_VIDEO_QUALITY) {
                    val options = VIDEO_QUALITIES.map { lines -> lines to stringResource(R.string.video_quality_lines, lines) }
                    RadioGroup(options, settings.videoDownloadQuality, onSelect = { lines -> viewModel.update { it.copy(videoDownloadQuality = lines) } })
                }
            }
            item { SettingsNote(stringResource(R.string.downloads_settings_note), Modifier.padding(top = 16.dp)) }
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
                containerColor = FrequencyTheme.colors.sheet,
            )
        }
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
        // Saving a backup first (what most people come for), then the weekly one, then restoring,
        // which replaces everything, on its own.
        SettingsPage(title = stringResource(R.string.settings_backup), onBack = back, focus = focus) {
            settingsGroup(R.string.backup_save_section) {
                row(Keys.BACKUP_NOW) {
                    NavigationRow(
                        title = stringResource(R.string.backup_now),
                        summary = stringResource(R.string.backup_now_summary),
                        icon = Icons.Rounded.Backup,
                        onClick = { if (!busy) create.launch("frequency-backup-${LocalDate.now()}.zip") },
                    )
                }
                row(Keys.WEEKLY_BACKUP) {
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
                }
                if (auto.folderName != null) {
                    row {
                        NavigationRow(
                            title = stringResource(R.string.backup_auto_change),
                            summary = auto.folderName,
                            icon = Icons.Rounded.Folder,
                            onClick = { if (!busy) runCatching { pickFolder.launch(null) } },
                        )
                    }
                }
            }
            settingsGroup(R.string.backup_restore_section) {
                row(Keys.RESTORE) {
                    NavigationRow(
                        title = stringResource(R.string.backup_restore),
                        summary = stringResource(R.string.backup_restore_summary),
                        icon = Icons.Rounded.Restore,
                        onClick = { if (!busy) open.launch(arrayOf("*/*")) },
                    )
                }
            }
            item { SettingsNote(stringResource(if (busy) R.string.backup_working else R.string.backup_note), Modifier.padding(top = 8.dp)) }
        }
    }
}
