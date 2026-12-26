package com.daveans.frequency.feature.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the lyrics come to rest over the player. */
internal enum class LyricsRest { Closed, Half, Full }

/**
 * Lyrics are a sheet over Now playing. They open over its lower half, with the cover still in view
 * above, and go to the full screen by pulling up or with the button in their header. A pull down or
 * Back takes them the same way back. A screen too low to share has no half: there they open in full.
 */
@Stable
internal class LyricsSheetState(
    initial: LyricsRest,
    private val scope: CoroutineScope,
    private val reduceMotion: () -> Boolean,
) {
    var rest by mutableStateOf(initial)
        private set

    /** The last place they were open at. What they show stays as it is there while they slide away. */
    private var openAt by mutableStateOf(if (initial == LyricsRest.Closed) LyricsRest.Half else initial)

    /** The sheet's top, down from the top of the screen: 0 is the full screen, [height] is closed. */
    var offset by mutableFloatStateOf(0f)
        private set
    private var height by mutableFloatStateOf(0f)

    /** The sheet's top when half open, or 0 when the screen is too low for that. */
    private var half by mutableFloatStateOf(0f)

    /** The status bar. The page keeps clear of it in full, and the half open sheet starts below that gap. */
    private var gap by mutableFloatStateOf(0f)
    private var slide: Job? = null

    val isOpen: Boolean get() = rest != LyricsRest.Closed
    val isShown: Boolean get() = offset < height
    val hasHalf: Boolean get() = half > 0f
    val isFull: Boolean get() = openAt == LyricsRest.Full || !hasHalf

    /** How far the page is moved down. Its first [cut] pixels, the status bar's gap, don't show. */
    val shift: Float get() = offset - cut
    val cut: Float get() = minOf(offset, gap)

    /** How much of the page hangs below the screen, up to what does at half. */
    val below: Float get() = minOf(shift, halfBelow)

    /** The same once the sheet has come to rest, for what shouldn't be laid out again on the way. */
    val belowAtRest: Float get() = if (isFull) 0f else halfBelow
    private val halfBelow: Float get() = (half - gap).coerceAtLeast(0f)

    /** From 0, closed, to 1, half open or more. */
    val shown: Float get() = if (height <= half) 0f else ((height - offset) / (height - half)).coerceIn(0f, 1f)

    /** The room there is. When it changes (rotation, split screen) the sheet is at its place in it at once. */
    fun fit(height: Float, half: Float, gap: Float) {
        if (this.height == height && this.half == half && this.gap == gap) return
        this.height = height
        this.half = half
        this.gap = gap
        slide?.cancel()
        offset = place(rest)
    }

    fun open() = moveTo(LyricsRest.Half)

    fun close() = moveTo(LyricsRest.Closed)

    fun toggleFull() = moveTo(if (isFull) LyricsRest.Half else LyricsRest.Full)

    /** One step back: from the full screen to half, from half to the player. */
    fun back() = moveTo(if (isFull && hasHalf) LyricsRest.Half else LyricsRest.Closed)

    /** Closed without a movement, for when the player itself has gone. */
    fun drop() {
        slide?.cancel()
        rest = LyricsRest.Closed
        offset = height
    }

    /** Moves the sheet with the finger, and says how much of [delta] it took. */
    fun dragBy(delta: Float): Float {
        slide?.cancel()
        val before = offset
        offset = (before + delta).coerceIn(0f, height)
        return offset - before
    }

    /** Let go: a flick goes one step its way, anything slower to the nearest place. Down is positive. */
    fun settle(velocity: Float) {
        val target = when {
            velocity < -FLING -> if (offset > half) LyricsRest.Half else LyricsRest.Full
            velocity > FLING -> if (offset < half) LyricsRest.Half else LyricsRest.Closed
            offset > half + (height - half) * CLOSE_AT -> LyricsRest.Closed
            offset > half / 2 || !hasHalf -> LyricsRest.Half
            else -> LyricsRest.Full
        }
        moveTo(target, velocity)
    }

    private fun place(at: LyricsRest): Float = when (at) {
        LyricsRest.Closed -> height
        LyricsRest.Half -> half
        LyricsRest.Full -> 0f
    }

    private fun moveTo(target: LyricsRest, velocity: Float = 0f) {
        slide?.cancel()
        rest = target
        if (target != LyricsRest.Closed) openAt = target
        if (reduceMotion()) {
            offset = place(target)
            return
        }
        slide = scope.launch {
            animate(offset, place(target), velocity, spring(dampingRatio = 0.9f, stiffness = 450f)) { value, _ ->
                offset = value.coerceIn(0f, height)
            }
        }
    }

    /** Scrolling the lines moves the sheet first on the way up, and past the first line on the way down. */
    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f && offset > 0f && source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f && source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            // Left at its place, so the finger moved the lines alone and the fling is theirs.
            if (offset == place(rest)) return Velocity.Zero
            if (offset == 0f) {
                // Pulled up all the way in one go: the lines take over the rest of the movement.
                settle(0f)
                return Velocity.Zero
            }
            settle(available.y)
            return available
        }
    }

    private companion object {
        const val FLING = 1_500f

        /** Let go this far down from half open, it closes. */
        const val CLOSE_AT = 0.25f
    }
}

@Composable
internal fun rememberLyricsSheetState(): LyricsSheetState {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberUpdatedState(rememberReduceMotion())
    return rememberSaveable(
        saver = Saver(
            save = { it.rest.name },
            restore = { LyricsSheetState(LyricsRest.valueOf(it), scope) { reduceMotion.value } },
        ),
    ) { LyricsSheetState(LyricsRest.Closed, scope) { reduceMotion.value } }
}

/** The sheet itself, on the player's [tint]. [alpha] fades it as the player closes under it. */
@Composable
internal fun LyricsSheet(sheet: LyricsSheetState, tint: Color, alpha: () -> Float, content: @Composable () -> Unit) {
    // The player steps back a little behind the half open sheet. It can still be used.
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.35f * sheet.shown * alpha()) })
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = sheet.shift
                this.alpha = alpha()
                clip = true
                shape = SheetShape(sheet.cut, minOf(sheet.offset, SheetCorner.toPx()))
            }
            .background(tint)
            .nestedScroll(sheet.scroll)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> sheet.dragBy(delta) },
                onDragStopped = { velocity -> sheet.settle(velocity) },
            ),
    ) { content() }
}

/** Fits the sheet to a screen [height] pixels high. On a phone held [sideways] it has no half. */
@Composable
internal fun LyricsSheetState.Fit(height: Float, sideways: Boolean) {
    val density = LocalDensity.current
    val low = sideways || height < with(density) { LowScreen.toPx() }
    fit(height, half = if (low) 0f else height / 2, gap = WindowInsets.statusBars.getTop(density).toFloat())
}

/** The page from [cut] down, with rounded top corners. */
private data class SheetShape(val cut: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val round = CornerRadius(corner)
        return Outline.Rounded(RoundRect(0f, cut, size.width, size.height, topLeftCornerRadius = round, topRightCornerRadius = round))
    }
}

private val SheetCorner = 24.dp

/** Under this height (a split screen, mostly) half the screen is too little for lyrics. */
private val LowScreen = 560.dp
