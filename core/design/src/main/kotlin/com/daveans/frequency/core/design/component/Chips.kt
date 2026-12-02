package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

/** A filter or mood chip. Selected chips swap to solid text colour. Touch area is 48 dp tall. */
@Composable
fun FrequencyChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = FrequencyTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = FrequencyDimens.MinTouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = FrequencyTheme.type.label,
            color = when {
                !enabled -> colors.textSecondary
                selected -> colors.background
                else -> colors.text
            },
            modifier = Modifier
                .clip(FrequencyShapes.Pill)
                .background(if (selected && enabled) colors.text else colors.surface)
                .padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}
