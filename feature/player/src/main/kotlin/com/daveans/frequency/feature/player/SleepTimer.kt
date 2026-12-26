package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BedtimeOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.BounceInColumn
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.sheetBarsPadding
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.player.PlaybackState
import com.daveans.frequency.core.player.PlayerConnection
import kotlinx.coroutines.delay

/** The More row's state: Off, minutes left, or end of song. */
@Composable
internal fun sleepTimerValue(state: PlaybackState): String {
    val at = state.sleepAtMs
    return when {
        state.sleepEndOfSong -> stringResource(R.string.sleep_value_end)
        at != null -> stringResource(R.string.sleep_value_minutes, ((at - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1))
        else -> stringResource(R.string.sleep_value_off)
    }
}

/** Pause after a while, or at the end of this song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = FrequencyTheme.colors
    fun set(minutes: Int) {
        viewModel.connection.setSleepTimer(minutes)
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.sheet,
    ) {
        BounceInColumn(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .sheetBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(stringResource(R.string.sleep_title), style = FrequencyTheme.type.title, color = colors.text)
            val at = state.sleepAtMs
            if (at != null || state.sleepEndOfSong) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(at) {
                    while (true) {
                        delay(1_000)
                        now = System.currentTimeMillis()
                    }
                }
                Text(
                    if (state.sleepEndOfSong) stringResource(R.string.sleep_on_end_of_song) else stringResource(R.string.sleep_pauses_in, formatTime((at!! - now).coerceAtLeast(0))),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                NavigationRow(stringResource(R.string.sleep_off), { set(0) }, icon = Icons.Rounded.BedtimeOff, showChevron = false)
            }
            listOf(5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
                NavigationRow(
                    pluralStringResource(R.plurals.sleep_minutes, minutes, minutes),
                    { set(minutes) },
                    icon = Icons.Rounded.Timer,
                    showChevron = false,
                )
            }
            NavigationRow(stringResource(R.string.sleep_end_of_song), { set(PlayerConnection.SLEEP_END_OF_SONG) }, icon = Icons.Rounded.MusicNote, showChevron = false)
        }
    }
}
