package com.daveans.frequency.core.design.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyTheme

/** A song in a list: cover, title (up to two lines, then "…"), artist, and a three-dot menu. A long press opens the same menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    title: String,
    subtitle: String,
    moreDescription: String,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit = { CoverPlaceholder(size = 52.dp) },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .combinedClickable(onClick = onClick, onLongClick = onMore)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cover()
        Column(Modifier.weight(1f)) {
            Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DetailsText(subtitle, style = FrequencyTheme.type.label.copy(fontWeight = null), color = FrequencyTheme.colors.textSecondary)
        }
        FrequencyIconButton(icon = Icons.Rounded.MoreVert, contentDescription = moreDescription, onClick = onMore)
    }
}

/**
 * Space inside the start and end of [NavigationRow], [SwitchRow] and [RadioGroup] rows. Zero on a
 * plain page; a grouped card (as in Settings) sets it so the text sits in from the card's edge
 * while the whole width, edge to edge, stays tappable.
 */
val LocalRowInset = compositionLocalOf { 0.dp }

/** A row in a list of options or settings: optional icon, title, optional summary, then a chevron. */
@Composable
fun NavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    summary: String? = null,
    showChevron: Boolean = true,
    value: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = LocalRowInset.current, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = FrequencyTheme.colors.text, modifier = Modifier.size(24.dp))
        }
        RowText(title, summary, Modifier.weight(1f))
        if (value != null) {
            Text(value, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary, maxLines = 1)
        }
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = FrequencyTheme.colors.textSecondary,
            )
        }
    }
}

/** A setting that is on or off. The whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    val colors = FrequencyTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = LocalRowInset.current, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowText(title, summary, Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                // The page colour, so the track still shows on a grouped card (which is the surface colour).
                uncheckedTrackColor = colors.background,
                uncheckedBorderColor = colors.divider,
            ),
        )
    }
}

/** A list of choices where one is picked, e.g. Theme: System, Light, Dark. In a [BounceIn] (a popup) the choices bounce in. */
@Composable
fun <T> RadioGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup()) {
        options.forEachIndexed { index, (value, label) ->
            Row(
                modifier = Modifier
                    .bounceIn(index)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value) })
                    .padding(horizontal = LocalRowInset.current),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = FrequencyTheme.type.body, color = FrequencyTheme.colors.text, modifier = Modifier.weight(1f))
                RadioButton(
                    selected = value == selected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = FrequencyTheme.colors.accentStrong,
                        unselectedColor = FrequencyTheme.colors.textSecondary,
                    ),
                )
            }
        }
    }
}

@Composable
private fun RowText(title: String, summary: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
        if (summary != null) {
            DetailsText(summary, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary, maxLines = Int.MAX_VALUE)
        }
    }
}
