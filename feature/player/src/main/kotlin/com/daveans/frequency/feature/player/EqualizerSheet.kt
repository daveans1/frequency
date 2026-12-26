package com.daveans.frequency.feature.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.BounceInColumn
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.SwitchRow
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.UserSettings

/**
 * The built-in equalizer: on or off, the phone's presets or Custom, and a slider per band.
 * Changes are saved in settings and the player applies them. [onOpenPhoneEqualizer] is shown
 * when the phone also has its own equalizer app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    viewModel: PlayerViewModel,
    settings: UserSettings,
    onUpdate: ((UserSettings) -> UserSettings) -> Unit,
    onOpenPhoneEqualizer: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = FrequencyTheme.colors
    val eq = state.equalizer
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
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(stringResource(R.string.eq_title), style = FrequencyTheme.type.title, color = colors.text)
            if (eq == null || eq.bandsHz.isEmpty()) {
                Text(
                    stringResource(if (state.current == null) R.string.eq_play_first else R.string.eq_unavailable),
                    style = FrequencyTheme.type.body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                SwitchRow(
                    title = stringResource(R.string.eq_enabled),
                    checked = settings.equalizerEnabled,
                    onCheckedChange = { on -> onUpdate { it.copy(equalizerEnabled = on) } },
                )
                val enabled = settings.equalizerEnabled
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FrequencyChip(
                        stringResource(R.string.eq_custom),
                        selected = settings.equalizerPreset < 0,
                        enabled = enabled,
                        onClick = { onUpdate { it.copy(equalizerPreset = -1, equalizerLevels = it.equalizerLevels.ifEmpty { eq.levels }) } },
                    )
                    eq.presets.forEachIndexed { index, name ->
                        FrequencyChip(
                            name,
                            selected = settings.equalizerPreset == index,
                            enabled = enabled,
                            onClick = { onUpdate { it.copy(equalizerPreset = index) } },
                        )
                    }
                }
                // Slider positions while dragging; saved when the finger lifts. A preset's levels show
                // until a slider is moved, which switches to Custom.
                val levels = remember(eq.levels, settings.equalizerPreset) { mutableStateListOf(*eq.levels.toTypedArray()) }
                eq.bandsHz.forEachIndexed { band, hz ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (hz >= 1000) stringResource(R.string.eq_khz, hz / 1000f) else stringResource(R.string.eq_hz, hz),
                            style = FrequencyTheme.type.caption,
                            color = colors.textSecondary,
                            modifier = Modifier.width(64.dp),
                        )
                        Slider(
                            value = levels.getOrElse(band) { 0 }.toFloat(),
                            onValueChange = { if (band < levels.size) levels[band] = it.toInt() },
                            onValueChangeFinished = {
                                val saved = levels.toList()
                                onUpdate { it.copy(equalizerPreset = -1, equalizerLevels = saved) }
                            },
                            valueRange = eq.minLevel.toFloat()..eq.maxLevel.toFloat(),
                            enabled = enabled,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accentStrong,
                                activeTrackColor = colors.accentStrong,
                                inactiveTrackColor = colors.surface,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(R.string.eq_db, levels.getOrElse(band) { 0 } / 100f),
                            style = FrequencyTheme.type.caption,
                            color = colors.textSecondary,
                            modifier = Modifier.width(56.dp).padding(start = 8.dp),
                        )
                    }
                }
            }
            if (onOpenPhoneEqualizer != null) {
                NavigationRow(
                    stringResource(R.string.eq_open_phone),
                    {
                        onDismiss()
                        onOpenPhoneEqualizer()
                    },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    showChevron = false,
                )
            }
        }
    }
}
