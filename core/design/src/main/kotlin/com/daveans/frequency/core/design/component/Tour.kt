package com.daveans.frequency.core.design.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.R
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Something on screen the tour can light up. [marginX] and [marginY] are the air between it and
 * the light's edge. Around a tab they follow the dock's selection pill, just outside it.
 */
enum class TourAnchor(internal val marginX: Dp, internal val marginY: Dp) {
    Home(25.dp, 11.dp),
    Search(25.dp, 11.dp),
    Library(25.dp, 11.dp),
    Account(8.dp, 8.dp),
    MiniPlayer(5.dp, 5.dp),
}

/** Where each [TourAnchor] is right now. Things report their place only while the tour runs. */
@Stable
class TourAnchors {
    private class Place(val anchor: TourAnchor, val bounds: Rect)

    private val places = mutableStateMapOf<Any, Place>()

    /**
     * The place of [anchor] in the window, or null when it isn't on screen. While two tabs
     * crossfade, both have an account photo, in the same spot, so either will do.
     */
    fun boundsOf(anchor: TourAnchor): Rect? =
        places.values.firstOrNull { it.anchor == anchor && !it.bounds.isEmpty }?.bounds

    internal fun place(owner: Any, anchor: TourAnchor, bounds: Rect) {
        if (places[owner]?.bounds != bounds) places[owner] = Place(anchor, bounds)
    }

    internal fun remove(owner: Any) {
        places.remove(owner)
    }
}

/** Set while the tour runs; null the rest of the time, so nothing is measured for it. */
val LocalTourAnchors = compositionLocalOf<TourAnchors?> { null }

/** Marks the element this modifier is put on as [anchor], for the tour to light up. */
@Composable
fun tourAnchor(anchor: TourAnchor): Modifier {
    val anchors = LocalTourAnchors.current ?: return Modifier
    val owner = remember { Any() }
    DisposableEffect(anchors) { onDispose { anchors.remove(owner) } }
    return Modifier.onGloballyPositioned { anchors.place(owner, anchor, it.boundsInRoot()) }
}

/**
 * One stop of the tour: a card with [title] and [text], beside [anchor] when there is one on
 * screen and in the middle otherwise. [next] is the main button. [logo] puts the logo on top;
 * [picture] goes under the text.
 */
@Immutable
class TourStop(
    val title: String,
    val text: String,
    val next: String,
    val anchor: TourAnchor? = null,
    val logo: Boolean = false,
    val picture: (@Composable () -> Unit)? = null,
)

/**
 * The tour over the whole app: the page dims, a light moves to the thing being explained and a
 * card beside it says what it's for. Pressing the lit thing moves on, like the card's button;
 * the rest of the page doesn't react until the tour ends.
 */
@Composable
fun TourOverlay(
    stops: List<TourStop>,
    step: Int,
    anchors: TourAnchors,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        Spotlight(target = spotOf(stops[step], anchors), onClick = onNext)
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                fadeIn(FrequencyMotion.enter()) togetherWith fadeOut(FrequencyMotion.exit(FrequencyMotion.SHORT))
            },
            label = "tourCard",
        ) { index ->
            // The card fading out no longer reacts, so a double press can't skip a stop.
            val current = index == step
            BesideSpot(spotOf(stops[index], anchors)) {
                TourCard(
                    stop = stops[index],
                    index = index,
                    count = stops.size,
                    onNext = { if (current) onNext() },
                    onSkip = { if (current) onSkip() },
                )
            }
        }
    }
}

/** The lit area for [stop], with its margin, or null when there is nothing to light up. */
@Composable
private fun spotOf(stop: TourStop, anchors: TourAnchors): Rect? {
    val anchor = stop.anchor ?: return null
    val bounds = anchors.boundsOf(anchor) ?: return null
    return with(LocalDensity.current) {
        val x = anchor.marginX.toPx()
        val y = anchor.marginY.toPx()
        Rect(bounds.left - x, bounds.top - y, bounds.right + x, bounds.bottom + y)
    }
}

/** The dimmed page with a lit, ringed hole over [target]. Animated in the draw phase only. */
@Composable
private fun Spotlight(target: Rect?, onClick: () -> Unit) {
    val hole = remember { Animatable(target ?: Rect.Zero, Rect.VectorConverter) }
    // How far the hole is open: it grows where the first target is, then slides between targets.
    val open = remember { Animatable(0f) }
    LaunchedEffect(target) {
        if (target == null) {
            open.animateTo(0f, FrequencyMotion.exit(FrequencyMotion.SHORT))
        } else {
            if (open.value == 0f) hole.snapTo(target)
            launch { hole.animateTo(target, FrequencyMotion.enter(FrequencyMotion.LONG)) }
            open.animateTo(1f, FrequencyMotion.enter())
        }
    }
    val currentTarget by rememberUpdatedState(target)
    val currentOnClick by rememberUpdatedState(onClick)
    val path = remember { Path() }
    val scrim = Color.Black.copy(alpha = if (FrequencyTheme.colors.isDark) 0.7f else 0.6f)
    Box(
        Modifier
            .fillMaxSize()
            // Also keeps every other touch away from the page underneath.
            .pointerInput(Unit) {
                detectTapGestures { if (currentTarget?.contains(it) == true) currentOnClick() }
            }
            .drawBehind {
                val shown = open.value
                val spot = hole.value.scaledFromCenter(shown)
                val corner = CornerRadius(min(spot.height / 2f, SpotCorner.toPx()))
                path.rewind()
                path.fillType = PathFillType.EvenOdd
                path.addRect(size.toRect())
                if (shown > 0f) path.addRoundRect(RoundRect(spot, corner))
                drawPath(path, scrim)
                if (shown > 0f) {
                    drawRoundRect(
                        color = BrandColors.Cyan,
                        topLeft = spot.topLeft,
                        size = spot.size,
                        cornerRadius = corner,
                        alpha = shown,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            },
    )
}

private fun Rect.scaledFromCenter(scale: Float) = Rect(
    left = center.x - width / 2f * scale,
    top = center.y - height / 2f * scale,
    right = center.x + width / 2f * scale,
    bottom = center.y + height / 2f * scale,
)

/**
 * Places the card above [spot] when that is in the lower half of the screen, below it otherwise,
 * and in the middle without one. On a phone held sideways there is more room beside the spot than
 * over it, so the card goes there unless the spot takes most of the width. The card gets only the
 * room on that side, so it never covers what it explains; a card too tall for it scrolls.
 */
@Composable
private fun BesideSpot(spot: Rect?, card: @Composable () -> Unit) {
    // Once placed, the card stays put, even if what it points at leaves while the tour closes.
    val lastSpot = remember { arrayOf(spot) }
    if (spot != null) lastSpot[0] = spot
    val placed = lastSpot[0]
    val insets = WindowInsets.safeDrawing
    val sideways = isSideways()
    Layout(content = { Box { card() } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = CardMargin.roundToPx()
        var left = insets.getLeft(this, layoutDirection) + margin
        var right = width - insets.getRight(this, layoutDirection) - margin
        var top = insets.getTop(this) + margin
        var bottom = height - insets.getBottom(this) - margin
        val above = placed != null && placed.center.y > height / 2f
        val beside = placed != null && sideways && placed.width < width / 2f
        if (placed != null) {
            if (beside) {
                if (placed.center.x > width / 2f) {
                    right = min(right, placed.left.roundToInt() - margin)
                } else {
                    left = max(left, placed.right.roundToInt() + margin)
                }
            } else if (above) {
                bottom = min(bottom, placed.top.roundToInt() - margin)
            } else {
                top = max(top, placed.bottom.roundToInt() + margin)
            }
        }
        val cardWidth = min(right - left, CardMaxWidth.roundToPx()).coerceAtLeast(0)
        val placeable = measurables.single().measure(
            Constraints(minWidth = cardWidth, maxWidth = cardWidth, maxHeight = (bottom - top).coerceAtLeast(0)),
        )
        val x = ((placed?.center?.x ?: (width / 2f)) - cardWidth / 2f).roundToInt()
            .coerceIn(left, max(left, right - cardWidth))
        val y = when {
            placed == null -> (top + bottom - placeable.height) / 2
            // Level with the spot, as far as the screen's edges allow.
            beside -> (placed.center.y - placeable.height / 2f).roundToInt().coerceIn(top, max(top, bottom - placeable.height))
            above -> bottom - placeable.height
            else -> top
        }
        layout(width, height) { placeable.place(x, y) }
    }
}

@Composable
private fun TourCard(stop: TourStop, index: Int, count: Int, onNext: () -> Unit, onSkip: () -> Unit) {
    val colors = FrequencyTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .background(colors.sheet)
            .border(1.dp, colors.dockEdge, FrequencyShapes.Card)
            // Screen readers announce each stop as it comes up.
            .semantics { paneTitle = stop.title }
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (stop.logo) BrandMark(size = 56.dp, modifier = Modifier.padding(bottom = 4.dp))
        Text(
            stop.title,
            style = FrequencyTheme.type.title,
            color = colors.text,
            modifier = Modifier.semantics { heading() },
        )
        Text(stop.text, style = FrequencyTheme.type.body, color = colors.textSecondary)
        stop.picture?.let { picture -> Box(Modifier.padding(top = 8.dp)) { picture() } }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StepDots(index, count, Modifier.weight(1f))
            if (index < count - 1) QuietButton(stringResource(R.string.design_tour_skip), onSkip)
            PrimaryButton(stop.next, onNext)
        }
    }
}

/** How far along the tour is: one dot per stop, the current one longer and in the accent. */
@Composable
private fun StepDots(index: Int, count: Int, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val label = stringResource(R.string.design_tour_step, index + 1, count)
    Row(
        modifier.semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(count) { dot ->
            Box(
                Modifier
                    .size(width = if (dot == index) 16.dp else 6.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(if (dot == index) colors.accentStrong else colors.textSecondary.copy(alpha = 0.35f)),
            )
        }
    }
}

private val SpotCorner = 28.dp
private val CardMargin = 16.dp
private val CardMaxWidth = 400.dp
