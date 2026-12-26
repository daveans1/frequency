package com.daveans.frequency.core.design.component

import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlin.coroutines.coroutineContext
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A column whose children bounce up into place one after another when it first shows: the contents
 * of an options sheet or a menu. Each child rises on a soft spring, goes a touch past its place and
 * settles, a moment after the one above it, so the list arrives as one wave. The gaps between them
 * shrink down the list, so a long menu is ready about as fast as a short one, and every row can be
 * tapped while it is still moving.
 *
 * Only layers move: nothing is laid out or recomposed on the way. Rows added after the opening (a
 * line that had to load) appear in place; put them in a [BounceInColumn] of their own to have them
 * bounce in too. With "Remove animations" on, everything is in place from the start.
 *
 * @param lead the first child is a heading: it glides up without the bounce, which also keeps it
 *   from being cut off at the top of a scrolling sheet.
 */
@Composable
fun BounceInColumn(
    modifier: Modifier = Modifier,
    lead: Boolean = true,
    rise: Dp = SheetRise,
    content: @Composable () -> Unit,
) {
    BounceIn(rise) {
        val bounce = LocalBounceIn.current
        // Inside another one, each row here moves by itself, so the column as a whole stays put.
        Layout(content, modifier.bouncesInParts()) { measurables, constraints ->
            var height = 0
            var width = 0
            val placeables = measurables.map { measurable ->
                val left = if (constraints.hasBoundedHeight) (constraints.maxHeight - height).coerceAtLeast(0) else Constraints.Infinity
                measurable.measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = left)).also {
                    height += it.height
                    width = maxOf(width, it.width)
                }
            }
            layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
                var y = 0
                placeables.forEachIndexed { index, placeable ->
                    if (bounce == null || measurables[index].inParts) {
                        placeable.placeRelative(0, y)
                    } else {
                        placeable.placeRelativeWithLayer(0, y) { bounce.move(this, index, glide = lead && index == 0) }
                    }
                    y += placeable.height
                }
            }
        }
    }
}

/** Starts the wave for what's in [content] that asks to join with [bounceIn]: a lazy list's rows, say. */
@Composable
fun BounceIn(rise: Dp = SheetRise, content: @Composable () -> Unit) {
    val still = rememberReduceMotion()
    val wave = remember { BounceWave(rise, still) }
    LaunchedEffect(wave) { wave.run() }
    CompositionLocalProvider(LocalBounceIn provides wave, content = content)
}

/**
 * [BounceIn] for a whole page with a list, such as the one behind "See all": the wave starts once
 * the list is [ready], and only the first time. Coming Back to the page (or turning the phone)
 * finds every row in its place. A page that grows out of a tapped cover ([OpeningPage]) already
 * has its own way in, so there the rows stay put.
 */
@Composable
fun BounceInPage(ready: Boolean, rise: Dp = SheetRise, content: @Composable () -> Unit) {
    val still = rememberReduceMotion()
    val grows = growsFromCover()
    var played by rememberSaveable { mutableStateOf(false) }
    val wave = remember { BounceWave(rise, still || grows || played) }
    LaunchedEffect(wave, ready) {
        if (ready) {
            played = true
            wave.run()
        }
    }
    CompositionLocalProvider(LocalBounceIn provides wave, content = content)
}

/**
 * Bounces this in as number [step] of the wave around it. Outside a [BounceIn] or [BounceInColumn]
 * it changes nothing, and once the wave is over (rows scrolled into view later) it is in its place.
 */
@Composable
fun Modifier.bounceIn(step: Int, glide: Boolean = false): Modifier {
    val wave = LocalBounceIn.current ?: return this
    return bounceIn(wave, step, glide)
}

/** The same in a [wave] of its own: rows that join a list already on screen. */
fun Modifier.bounceIn(wave: BounceWave, step: Int, glide: Boolean = false): Modifier = graphicsLayer { wave.move(this, step, glide) }

/** For a child of a [BounceInColumn] whose own parts use [bounceIn], so it doesn't move twice. */
fun Modifier.bouncesInParts(): Modifier = this then InPartsElement

/** Every three-dot and sort menu: Material's, with its items bouncing in as it opens. */
@Composable
fun FrequencyMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier) {
        BounceInColumn(lead = false, rise = MenuRise, content = content)
    }
}

private val LocalBounceIn = staticCompositionLocalOf<BounceWave?> { null }

/** One opening: how long ago it began, and from that where each step is. [still] has everything in place at once. */
@Stable
class BounceWave(private val rise: Dp = SheetRise, still: Boolean = false) {
    /** Seconds since the opening; [WAVE_S] and later means everything is in its place. */
    private var time by mutableFloatStateOf(if (still) WAVE_S else 0f)

    /** Runs the wave to its end, once: after that it does nothing. */
    suspend fun run() {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) time = WAVE_S
        var last = 0L
        while (time < WAVE_S) {
            val now = withFrameNanos { it }
            // The first frames of a sheet can be long; they count as short, so no row skips its rise.
            if (last != 0L) time += ((now - last) / 1e9f).coerceIn(0f, MAX_FRAME_S) / scale
            last = now
        }
    }

    internal fun move(layer: GraphicsLayerScope, step: Int, glide: Boolean) {
        if (time >= WAVE_S) return
        val since = time - bounceDelay(step)
        val away = bounceAway(since, glide)
        layer.translationY = rise.toPx(layer) * away
        val size = 1f - (1f - START_SCALE) * away
        layer.scaleX = size
        layer.scaleY = size
        layer.alpha = (since / FADE_S).coerceIn(0f, 1f)
        // Fades what's in the row directly. The usual way draws every fading row to a picture of its own
        // first, a dozen of them a frame, which a slow phone feels; over 120 ms they look the same.
        layer.compositingStrategy = CompositingStrategy.ModulateAlpha
    }

    private fun Dp.toPx(density: Density) = with(density) { toPx() }
}

/** When step [step] sets off, in seconds: right after the one before it, the gaps shrinking to nothing. */
internal fun bounceDelay(step: Int): Float = START_S + SPREAD_S * (1f - exp(-step * FIRST_GAP_S / SPREAD_S))

/**
 * How far something is from its place [since] seconds after it set off: 1 at first, 0 there, and
 * just below 0 as it goes past. With [glide] it never goes past.
 */
internal fun bounceAway(since: Float, glide: Boolean = false): Float {
    if (since <= 0f) return 1f
    if (glide) return (1f + SPEED * since) * exp(-SPEED * since)
    val swing = SPEED * sqrt(1f - DAMPING * DAMPING)
    return exp(-DAMPING * SPEED * since) * (cos(swing * since) + DAMPING * SPEED / swing * sin(swing * since))
}

private val IntrinsicMeasurable.inParts: Boolean get() = parentData === InParts

private object InParts

private object InPartsElement : ModifierNodeElement<InPartsNode>() {
    override fun create() = InPartsNode()
    override fun update(node: InPartsNode) = Unit
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

private class InPartsNode : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = InParts
}

/** How far below its place a row starts: in a sheet, and in a small menu. */
private val SheetRise = 48.dp
val MenuRise = 20.dp
private const val START_SCALE = 0.94f
private const val FADE_S = 0.12f

/** The spring: about 10% past its place, there after 0.15 s, still after about 0.4 s. */
private const val DAMPING = 0.58f
private const val SPEED = 19f

/** The first row waits for the sheet to be on its way, the second sets off 35 ms later, and none waits past 0.35 s. */
private const val START_S = 0.07f
private const val FIRST_GAP_S = 0.035f
private const val SPREAD_S = 0.28f

/** By now the last row has settled to well under a pixel. */
internal const val WAVE_S = 1f
private const val MAX_FRAME_S = 0.034f
