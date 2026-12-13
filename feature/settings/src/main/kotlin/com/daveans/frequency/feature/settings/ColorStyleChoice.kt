package com.daveans.frequency.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.LocalRowInset
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.frequencyColors
import com.daveans.frequency.core.model.ColorStyle

/**
 * Settings › Appearance › Colour style: Tide, Cover colour or Soft mono, each with a small
 * preview of its page, surface and accent in the current light or dark mode.
 */
@Composable
internal fun ColorStyleChoice(selected: ColorStyle, onSelect: (ColorStyle) -> Unit) {
    val dark = FrequencyTheme.colors.isDark
    Column(Modifier.selectableGroup()) {
        ColorStyle.entries.forEach { style ->
            val (title, summary) = when (style) {
                ColorStyle.Tide -> R.string.color_style_tide to R.string.color_style_tide_summary
                ColorStyle.Cover -> R.string.color_style_cover to R.string.color_style_cover_summary
                ColorStyle.SoftMono -> R.string.color_style_mono to R.string.color_style_mono_summary
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .selectable(selected = style == selected, role = Role.RadioButton, onClick = { onSelect(style) })
                    .padding(horizontal = LocalRowInset.current, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StylePreview(style, dark)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(title), style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
                    Text(stringResource(summary), style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
                }
                RadioButton(
                    selected = style == selected,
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

/** A tiny tile in the style's page colour with a surface bar and an accent dot. */
@Composable
private fun StylePreview(style: ColorStyle, dark: Boolean) {
    val c = frequencyColors(style, dark)
    // Cover colour has no accent of its own: show a sample cover colour beside its cyan fallback.
    val accent = when {
        style != ColorStyle.Cover -> c.accent
        dark -> Color(0xFF7B89F4)
        else -> Color(0xFFBF2249)
    }
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(c.background)
            .border(1.dp, FrequencyTheme.colors.divider, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(c.text))
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (style == ColorStyle.Cover) BrandColors.Cyan else c.surface))
            Box(Modifier.size(12.dp).clip(CircleShape).background(accent))
        }
    }
}
