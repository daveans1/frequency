package com.daveans.frequency.core.design.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyColors
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.launch

data class DockTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    /** What the first-time tour knows this tab as. */
    val tourAnchor: TourAnchor? = null,
)

/**
 * What stays at the bottom of the app: the mini player (once something has played), a card that
 * floats on its own, and under it the tab bar, across the whole width down to the screen's edge.
 * The bar is see-through, so the page passes faintly behind it; the card nearly isn't.
 *
 * The active tab gets a filled icon inside a soft cyan pill that slides between tabs, its leading
 * edge first, so the change reads as movement and not colour alone. Above 150% text size the tabs
 * also show their labels.
 *
 * Both follow the theme: white in light mode, where the card lifts off the page with a hairline
 * edge and a soft shadow, and a raised navy in dark mode. While music plays, [aura] draws a slow
 * glow in the cover's colours around the mini player (see [Modifier.aura]).
 *
 * The mini player's card turns into the full player as that opens. [expansion] is how far it has
 * got, from 0 to 1: from the first step the player draws the card and what is on it, the glow and
 * the shadow left here fade, and the tab bar sinks out of the way.
 */
@Composable
fun Dock(
    tabs: List<DockTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    miniPlayer: (@Composable () -> Unit)? = null,
    aura: AuraColors? = null,
    auraActive: Boolean = false,
    /** On the mini player's card itself, without the room around it. */
    cardModifier: Modifier = Modifier,
    expansion: () -> Float = { 0f },
) {
    Column(modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = miniPlayer != null,
            enter = fadeIn(FrequencyMotion.enter()) + slideInVertically(FrequencyMotion.enter()) { it / 2 },
            // Cleared by a swipe down, which has already moved the song out of its card.
            exit = ExitTransition.None,
        ) {
            MiniPlayerCard(aura, auraActive, cardModifier, expansion) { miniPlayer?.invoke() }
        }
        TabBar(
            tabs,
            selectedIndex,
            onSelect,
            Modifier.graphicsLayer {
                val gone = expansion()
                translationY = size.height * (1f - (1f - gone) * (1f - gone))
            },
        )
    }
}

@Composable
private fun MiniPlayerCard(
    aura: AuraColors?,
    auraActive: Boolean,
    cardModifier: Modifier,
    expansion: () -> Float,
    content: @Composable () -> Unit,
) {
    val colors = FrequencyTheme.colors
    // The glow and the shadow are drawn past the card's edges, which a layer would cut off.
    val around = Modifier.graphicsLayer {
        alpha = (1f - expansion() * 5f).coerceIn(0f, 1f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    Box(
        Modifier
            .padding(start = FrequencyDimens.DockMargin, end = FrequencyDimens.DockMargin, bottom = FrequencyDimens.MiniPlayerGap)
            .fillMaxWidth(),
    ) {
        if (!colors.isDark) Box(Modifier.matchParentSize().then(around).shadowAround())
        Box(
            cardModifier
                .fillMaxWidth()
                .graphicsLayer { alpha = if (expansion() > 0f) 0f else 1f }
                .clip(FrequencyShapes.Dock)
                .background(colors.miniPlayerCard)
                .border(1.dp, colors.dockEdge, FrequencyShapes.Dock),
        ) { content() }
        Box(Modifier.matchParentSize().then(around).aura(aura, auraActive, cornerRadius = FrequencyDimens.DockCornerRadius))
    }
}

@Composable
private fun TabBar(tabs: List<DockTab>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val showLabels = LocalDensity.current.fontScale > 1.5f
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.dock.copy(alpha = TAB_BAR_OPACITY))
            // Touches between the tabs, and beside the system's bar, stay off the page behind.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.dockEdge))
        BoxWithConstraints(Modifier.navigationBarsPadding().fillMaxWidth().heightIn(min = FrequencyDimens.DockTabsHeight)) {
            if (tabs.isNotEmpty() && selectedIndex in tabs.indices) {
                SelectionPill(
                    count = tabs.size,
                    selectedIndex = selectedIndex,
                    tabWidth = maxWidth / tabs.size,
                    height = if (showLabels) 58.dp else 40.dp,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            DockTabs(tabs, selectedIndex, showLabels, onSelect)
        }
    }
}

/** The mini player's card lets only a hint of the page through, so the song stays easy to read. */
val FrequencyColors.miniPlayerCard: Color
    get() = dock.copy(alpha = MINI_PLAYER_OPACITY)

private const val MINI_PLAYER_OPACITY = 0.97f

/** The page passes behind the tabs as faintly as lyrics do behind their bars. */
private const val TAB_BAR_OPACITY = 0.84f

/** The light card's shadow, only around it: under a see-through card it would make the card grey. */
private fun Modifier.shadowAround(): Modifier = this
    .drawWithCache {
        val card = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(FrequencyDimens.DockCornerRadius.toPx()))) }
        onDrawWithContent { clipPath(card, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
    }
    .shadow(
        elevation = 14.dp,
        shape = FrequencyShapes.Dock,
        ambientColor = Color.Black.copy(alpha = 0.10f),
        spotColor = Color.Black.copy(alpha = 0.16f),
        clip = false,
    )

/**
 * The highlight behind the active tab. Its two ends move on separate springs: the end in the
 * direction of travel moves first and the other catches up, so the pill stretches as it slides.
 */
@Composable
private fun SelectionPill(count: Int, selectedIndex: Int, tabWidth: Dp, height: Dp, modifier: Modifier = Modifier) {
    val width = minOf(tabWidth - 12.dp, 68.dp)
    fun startOf(index: Int) = tabWidth * index.coerceIn(0, count - 1) + (tabWidth - width) / 2
    val start = remember { Animatable(startOf(selectedIndex), Dp.VectorConverter) }
    val end = remember { Animatable(startOf(selectedIndex) + width, Dp.VectorConverter) }
    LaunchedEffect(selectedIndex, tabWidth) {
        val targetStart = startOf(selectedIndex)
        val forward = targetStart > start.value
        val lead = spring<Dp>(dampingRatio = 0.78f, stiffness = 900f)
        val trail = spring<Dp>(dampingRatio = 0.85f, stiffness = 300f)
        launch { start.animateTo(targetStart, if (forward) trail else lead) }
        launch { end.animateTo(targetStart + width, if (forward) lead else trail) }
    }
    Box(
        modifier
            .offset { IntOffset(start.value.roundToPx(), 0) }
            .layout { measurable, _ ->
                val w = (end.value - start.value).coerceAtLeast(0.dp).roundToPx()
                val h = height.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .clip(CircleShape)
            .background(FrequencyTheme.colors.tabPill),
    )
}

@Composable
private fun DockTabs(tabs: List<DockTab>, selectedIndex: Int, showLabels: Boolean, onSelect: (Int) -> Unit) {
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
            // The icon and its label together are what the first-time tour lights up.
            Column(
                modifier = tab.tourAnchor?.let { tourAnchor(it) } ?: Modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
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
            }
        }
    }
}
