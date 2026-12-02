package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

data class DockTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

/**
 * The floating dock: the mini player (once something has played) above the three tabs.
 * The active tab gets a filled icon and a small cyan dot, never colour alone.
 * Above 150% text size the tabs also show their labels.
 */
@Composable
fun Dock(
    tabs: List<DockTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    miniPlayer: (@Composable () -> Unit)? = null,
) {
    val colors = FrequencyTheme.colors
    val showLabels = LocalDensity.current.fontScale > 1.5f
    Column(
        modifier = modifier
            .padding(horizontal = FrequencyDimens.DockMargin, vertical = FrequencyDimens.DockMargin)
            .fillMaxWidth()
            .clip(FrequencyShapes.Dock)
            .background(colors.dock),
    ) {
        miniPlayer?.invoke()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FrequencyDimens.DockTabsHeight)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, tab ->
                // The weight sits on a plain Box: TooltipBox doesn't pass a weight on to its own
                // layout, so given directly the first tab took the whole width and hid the others.
                Box(Modifier.weight(1f)) {
                    DockTabItem(
                        tab = tab,
                        selected = index == selectedIndex,
                        showLabel = showLabels,
                        onClick = { onSelect(index) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DockTabItem(
    tab: DockTab,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrequencyTheme.colors
    val tint = if (selected) colors.onDock else colors.onDockSecondary
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(tab.label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FrequencyDimens.DockTabsHeight)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = tab.label },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (selected) tab.selectedIcon else tab.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
            if (showLabel) {
                Text(tab.label, style = FrequencyTheme.type.caption, color = tint)
            }
            Spacer(Modifier.height(5.dp))
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (selected) BrandColors.Cyan else Color.Transparent),
            )
        }
    }
}
