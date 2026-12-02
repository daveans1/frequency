package com.daveans.frequency.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.NavigationRow
import com.daveans.frequency.core.design.component.SegmentedChoice
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.ThemeMode

/** The account menu, opened from your photo on any tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountMenuSheet(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = FrequencyTheme.colors.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(FrequencyTheme.colors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = FrequencyTheme.colors.textSecondary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.account_not_signed_in),
                        style = FrequencyTheme.type.bodyStrong,
                        color = FrequencyTheme.colors.text,
                    )
                    Text(
                        stringResource(R.string.account_sign_in_later),
                        style = FrequencyTheme.type.caption,
                        color = FrequencyTheme.colors.textSecondary,
                    )
                }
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
        }
    }
}

@Composable
internal fun themeOptions(): List<Pair<ThemeMode, String>> = listOf(
    ThemeMode.System to stringResource(R.string.theme_system),
    ThemeMode.Light to stringResource(R.string.theme_light),
    ThemeMode.Dark to stringResource(R.string.theme_dark),
)
