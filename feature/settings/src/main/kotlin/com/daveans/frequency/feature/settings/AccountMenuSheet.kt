package com.daveans.frequency.feature.settings

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.BounceInColumn
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.SegmentedChoice
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.component.sheetBarsPadding
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.ThemeMode

/** The account menu, opened from your photo on any tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountMenuSheet(
    account: AccountSummary?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchChannel: (String) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmSignOut by remember { mutableStateOf(false) }
    var showChannels by remember { mutableStateOf(false) }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.account_sign_out_title)) },
            text = { Text(stringResource(R.string.account_sign_out_detail)) },
            confirmButton = {
                TextButton(onClick = { confirmSignOut = false; onSignOut() }) {
                    Text(stringResource(R.string.account_sign_out), color = FrequencyTheme.colors.text)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.account_cancel), color = FrequencyTheme.colors.textSecondary)
                }
            },
            containerColor = FrequencyTheme.colors.surface,
            titleContentColor = FrequencyTheme.colors.text,
            textContentColor = FrequencyTheme.colors.textSecondary,
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = FrequencyTheme.colors.sheet,
    ) {
        BounceInColumn(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .sheetBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (account?.photoUrl != null) {
                    Cover(resizeThumbnail(account.photoUrl, 144), size = 48.dp, shape = CircleShape)
                } else {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(FrequencyTheme.colors.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = FrequencyTheme.colors.textSecondary)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        account?.let { it.name ?: stringResource(R.string.account_youtube_music) }
                            ?: stringResource(R.string.account_not_signed_in),
                        style = FrequencyTheme.type.bodyStrong,
                        color = FrequencyTheme.colors.text,
                    )
                    Text(
                        account?.let { it.handle ?: stringResource(R.string.account_youtube_music) }
                            ?: stringResource(R.string.account_sign_in_why),
                        style = FrequencyTheme.type.caption,
                        color = FrequencyTheme.colors.textSecondary,
                    )
                }
            }
            // A Google account with channels (brand accounts): history, likes and the library
            // belong to whichever one is picked here, as in YouTube Music's own Switch account.
            if (account != null && !account.expired && account.channels.size > 1) {
                NavigationRow(
                    title = stringResource(R.string.account_switch_channel),
                    icon = Icons.Rounded.SwitchAccount,
                    onClick = { showChannels = !showChannels },
                    showChevron = false,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (showChannels) {
                    BounceInColumn(lead = false) {
                        account.channels.forEach { channel ->
                            ChannelRow(channel) {
                                showChannels = false
                                if (!channel.current) onSwitchChannel(channel.key)
                            }
                        }
                    }
                }
            }
            account?.lastListen?.takeIf { !account.expired }?.let { listenNoteText(it) }?.let { line ->
                Text(
                    line,
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (account?.expired == true) {
                Text(
                    stringResource(R.string.account_expired),
                    style = FrequencyTheme.type.caption,
                    color = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (account == null || account.expired) {
                PrimaryButton(
                    text = stringResource(if (account == null) R.string.account_sign_in else R.string.account_sign_in_again),
                    onClick = onSignIn,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = FrequencyTheme.colors.divider)
            NavigationRow(
                title = stringResource(R.string.account_history),
                icon = Icons.Rounded.History,
                onClick = onOpenHistory,
            )
            NavigationRow(
                title = stringResource(R.string.account_downloads),
                icon = Icons.Rounded.Download,
                onClick = onOpenDownloads,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Text(
                stringResource(R.string.account_appearance),
                style = FrequencyTheme.type.label,
                color = FrequencyTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SegmentedChoice(
                options = themeOptions(),
                selected = themeMode,
                onSelect = onThemeModeChange,
            )
            NavigationRow(
                title = stringResource(R.string.account_settings),
                icon = Icons.Rounded.Settings,
                onClick = onOpenSettings,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (account != null) {
                NavigationRow(
                    title = stringResource(R.string.account_sign_out),
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    onClick = { confirmSignOut = true },
                    showChevron = false,
                )
            }
        }
    }
}

/** One of the account's YouTube profiles in the channel switch, ticked when it is the one in use. */
@Composable
private fun ChannelRow(channel: ChannelChoice, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (channel.photoUrl != null) {
            Cover(resizeThumbnail(channel.photoUrl, 96), size = 32.dp, shape = CircleShape)
        } else {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(FrequencyTheme.colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = FrequencyTheme.colors.textSecondary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = FrequencyTheme.type.body, color = FrequencyTheme.colors.text)
            channel.handle?.let {
                Text(it, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
            }
        }
        if (channel.current) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = stringResource(R.string.account_channel_in_use),
                tint = FrequencyTheme.colors.text,
            )
        }
    }
}

/**
 * One line on the last play sent to YouTube Music history, when there is good news or something
 * to do. Plays YouTube turned down or left out show nothing: the reasons only puzzled people.
 */
@Composable
private fun listenNoteText(note: ListenNote): String? {
    val ago = DateUtils.getRelativeTimeSpanString(note.atMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    return when (note.outcome) {
        ListenNote.Outcome.Counted -> stringResource(R.string.account_listen_counted, note.title, ago)
        ListenNote.Outcome.Unconfirmed, ListenNote.Outcome.NotOffered, ListenNote.Outcome.Failed -> null
        ListenNote.Outcome.SignedOut -> stringResource(R.string.account_listen_signed_out, note.title)
        ListenNote.Outcome.Saved -> {
            val waiting = note.detail?.toIntOrNull() ?: 1
            pluralStringResource(R.plurals.account_listen_saved, waiting, note.title, waiting)
        }
        ListenNote.Outcome.SavedSent -> {
            val sent = note.detail?.toIntOrNull() ?: 1
            pluralStringResource(R.plurals.account_listen_saved_sent, sent, sent)
        }
    }
}

@Composable
internal fun themeOptions(): List<Pair<ThemeMode, String>> = listOf(
    ThemeMode.System to stringResource(R.string.theme_system),
    ThemeMode.Light to stringResource(R.string.theme_light),
    ThemeMode.Dark to stringResource(R.string.theme_dark),
)
