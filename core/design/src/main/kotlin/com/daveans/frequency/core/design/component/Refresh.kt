package com.daveans.frequency.core.design.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pull to refresh in Frequency's own style.
 *
 * On a tab with a header (Home, Search, Library: a [pullHeaderSpace] header holding a [BrandMark]),
 * the header stays at the top while the page below it comes down with the finger. The logo
 * leaves its place beside the title and drops into the middle of the space that opens under the
 * header, and the title slides left into the logo's old place. Pages without one (album, artist and playlist pages) move
 * down as a whole, and the logo draws itself in the space above them, the "f" first, then the
 * wave.
 *
 * Either way, the pull reaches the point where letting go refreshes with a haptic tick and a
 * small beat. While loading, the logo turns into a wire: its navy tile fades, it grows a little,
 * and a slow cyan-to-green wave flows through the strokes while the wave line breathes. You can
 * keep pulling while it loads, just for the feel of it, a little past the release point with
 * growing resistance; letting go springs the page back to its resting spot. When the new content arrives, the logo turns back into the
 * icon and everything springs back into place. A refresh the screen starts by itself, without a
 * pull, moves nothing. The content stays on screen and updates in place.
 *
 * The page bounces as it moves: what's under the part marked with [pullLead] trails the finger on
 * a soft spring, catches up while you hold, and swings back last when you let go.
 *
 * With no [onRefresh] (Settings, Downloads) a pull only bounces: no logo, no tick, nothing loads.
 *
 * Everything moves in the draw phase, except the space under a header, which is laid out again
 * each frame (nothing is recomposed). With "Remove animations" on, nothing loops or beats.
 */
@Composable
fun RefreshBox(
    refreshing: Boolean,
    onRefresh: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val pull = remember { LogoPull(scope) }
    val beat = remember { Animatable(1f) }
    val cycle = remember { Animatable(0f) }
    val morph = remember { Animatable(0f) }

    pull.thresholdPx = with(density) { PullThreshold.toPx() }
    pull.restPx = with(density) { RestHeight.toPx() }
    pull.maxExtraPx = with(density) { MaxOvershoot.toPx() }
    pull.maxSqueezePx = with(density) { MaxSqueeze.toPx() }
    pull.onRefresh = onRefresh
    pull.onArm = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!reduceMotion) {
            scope.launch {
                beat.animateTo(ARM_BEAT_SCALE, tween(BEAT_UP_MS, easing = FrequencyMotion.EmphasizedDecelerate))
                beat.animateTo(1f, tween(BEAT_DOWN_MS, easing = FrequencyMotion.Standard))
            }
        }
    }

    LaunchedEffect(pull, reduceMotion) { if (!reduceMotion) pull.trailBehind() }

    // A pull asked for a refresh: if the screen doesn't start one soon, stop waiting for it.
    LaunchedEffect(pull.requested, refreshing) {
        if (pull.requested) {
            if (refreshing) {
                pull.requested = false
            } else {
                delay(START_WAIT_MS)
                pull.requested = false
            }
        }
    }

    // Only a pull shows the logo: a refresh the screen starts by itself (Library syncing in the
    // background) moves nothing, and the title's flow shows it instead. When a pulled refresh is
    // done, the page springs back up (after the finger lets go, if it's still pulling).
    val showing = refreshing || pull.requested
    LaunchedEffect(showing) {
        if (!showing && pull.loading) {
            val shown = System.currentTimeMillis() - pull.loadingSince
            if (shown < MIN_SHOW_MS) delay(MIN_SHOW_MS - shown)
            pull.loading = false
            snapshotFlow { pull.dragging }.first { !it }
            pull.animateTo(0f, SettleSpring)
        }
    }

    // While loading, the icon turns into the wire, and back when it's done.
    LaunchedEffect(pull.loading, reduceMotion) {
        val target = if (pull.loading) 1f else 0f
        if (reduceMotion) {
            morph.snapTo(target)
        } else {
            morph.animateTo(target, tween(MORPH_MS, easing = FrequencyMotion.Standard))
        }
    }

    // The wave's slow pass, every 1.6 s while loading. When loading ends, the pass finishes.
    LaunchedEffect(pull.loading, reduceMotion) {
        if (pull.loading && !reduceMotion) {
            while (true) {
                cycle.snapTo(0f)
                cycle.animateTo(1f, tween(CYCLE_MS, easing = LinearEasing))
            }
        } else if (cycle.value > 0f && cycle.value < 1f) {
            val left = ((1f - cycle.value) * CYCLE_MS).toInt()
            cycle.animateTo(1f, tween(left, easing = LinearEasing))
            cycle.snapTo(0f)
        } else {
            cycle.snapTo(0f)
        }
    }

    val logo = remember { LogoPaths() }
    Box(
        modifier
            .clipToBounds()
            .nestedScroll(pull.connection)
            .onGloballyPositioned {
                pull.boxOrigin = it.positionInRoot()
                pull.boxWidth = it.size.width.toFloat()
                pull.boxHeight = it.size.height.toFloat()
            },
    ) {
        CompositionLocalProvider(LocalLogoPull provides pull) {
            // A page with a header opens the space under its header instead of moving as a whole.
            Box(
                Modifier
                    .graphicsLayer { translationY = if (pull.lifting) 0f else pull.offset }
                    .onPlaced { pull.page = it }
                    .drawWithContent { drawTrailing(pull) },
                content = content,
            )
        }
        if (onRefresh != null) Spacer(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val style = LogoStyle(beat = beat.value, cycle = cycle.value, morph = morph.value)
                    val from = pull.liftedFrom
                    if (from != null) {
                        if (!pull.headerAttached) return@drawBehind
                        drawLiftedLogo(
                            logo = logo,
                            from = from,
                            gapTop = pull.headerTop + pull.headerHeight,
                            offset = pull.offset,
                            rest = pull.restPx,
                            style = style,
                            liftedPx = LiftedSize.toPx(),
                            shadowPx = 3.dp.toPx(),
                        )
                    } else {
                        drawPullLogo(
                            logo = logo,
                            offset = pull.offset,
                            threshold = pull.thresholdPx,
                            loading = pull.loading,
                            style = style,
                            markPx = MarkSize.toPx(),
                        )
                    }
                },
        )
    }
}

/**
 * For a tab's header row (the outermost modifier on it), inside a [RefreshBox]: the header stays
 * put while a pull opens a space under it for the logo. Outside one it changes nothing.
 */
@Composable
fun pullHeaderSpace(): Modifier {
    val pull = LocalLogoPull.current ?: return Modifier
    val key = remember { Any() }
    DisposableEffect(pull, key) {
        pull.attachHeader(key)
        onDispose { pull.detachHeader(key) }
    }
    return Modifier
        .onGloballyPositioned { pull.headerTop = it.positionInRoot().y - pull.boxOrigin.y }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            pull.headerHeight = placeable.height.toFloat()
            val space = if (pull.lifting) pull.offset.roundToInt() else 0
            layout(placeable.width, placeable.height + space) { placeable.place(0, 0) }
        }
}

/**
 * For the last part of a page that moves exactly with the finger, inside a [RefreshBox]: what's
 * under it trails behind and bounces. Use it on one full-width part per page, with some space under it.
 * Outside a [RefreshBox] it changes nothing.
 */
@Composable
fun pullLead(): Modifier {
    val pull = LocalLogoPull.current ?: return Modifier
    val key = remember { Any() }
    DisposableEffect(pull, key) { onDispose { pull.clearLead(key) } }
    return Modifier.onPlaced { pull.setLead(key, it) }
}

/**
 * For the small things in a row under the lead (Home's categories), inside a [RefreshBox]: each
 * follows the page on a livelier spring of its own, the later its [step] the later it gets there, so
 * a pull runs through the row as a ripple. Outside a [RefreshBox] it changes nothing.
 */
@Composable
fun pullRipple(step: Int): Modifier {
    val pull = LocalLogoPull.current ?: return Modifier
    val ripple = remember(pull) { PullRipple(pull) }
    LaunchedEffect(ripple, step) { ripple.follow(step) }
    return Modifier.graphicsLayer {
        // Eases into its limit instead of stopping dead there.
        val away = ripple.away
        // While a fast pull squeezes the row against the lead, there is less room above it.
        val most = if (away > 0f) MaxRipple.toPx() else (RippleRoomAbove.toPx() + min(pull.lag, 0f)).coerceIn(4.dp.toPx(), MaxRipple.toPx())
        translationY = most * tanh(away / most)
    }
}

/** One thing in a row marked with [pullRipple], and where its spring has it. */
@Stable
private class PullRipple(private val pull: LogoPull) {
    private var at by mutableFloatStateOf(pull.rowsAt)

    /** How far it is from its place in the row. */
    val away: Float get() = if (pull.trailing) at - pull.rowsAt else 0f

    /** Moves it for as long as it runs. Costs nothing while the page is still. */
    suspend fun follow(step: Int) {
        val speed = RIPPLE_SPEED / (1f + RIPPLE_STEP * step.coerceAtMost(RIPPLE_STEPS))
        while (true) {
            at = pull.rowsAt
            snapshotFlow { pull.trailing && pull.rowsAt != at }.first { it }
            var velocity = 0f
            var last = 0L
            do {
                val now = withFrameNanos { it }
                var left = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                // Small steps, so the spring feels the same at any frame rate.
                while (left > 0f) {
                    val slice = min(left, 0.004f)
                    velocity += (-speed * speed * (at - pull.rowsAt) - 2f * RIPPLE_DAMPING * speed * velocity) * slice
                    at += velocity * slice
                    left -= slice
                }
            } while (pull.trailing && (abs(away) > 0.5f || abs(velocity) > 5f))
        }
    }
}

/** Draws the page in two parts while the lower one trails: down to the lead's end, and the rest. */
private fun ContentDrawScope.drawTrailing(pull: LogoPull) {
    val lag = pull.lag
    val split = if (lag == 0f) null else pull.leadBottom()
    if (split == null) {
        drawContent()
        return
    }
    clipRect(bottom = split) { this@drawTrailing.drawContent() }
    translate(top = lag) {
        clipRect(top = split) { this@drawTrailing.drawContent() }
    }
}

/**
 * For a header's title, inside a [RefreshBox]: while a pull lifts the logo out, the title slides
 * left into the logo's place, and back when it's done. Outside one it changes nothing.
 */
@Composable
fun pullTitleSlide(): Modifier {
    val pull = LocalLogoPull.current ?: return Modifier
    val restLeft = remember { FloatArray(1) { Float.NaN } }
    return Modifier
        // Measured outside the slide, so it reads where the title sits at rest.
        .onGloballyPositioned { restLeft[0] = it.positionInRoot().x - pull.boxOrigin.x }
        .graphicsLayer {
            val left = restLeft[0]
            val logoLeft = pull.liftedSlotLeft
            translationX = if (!left.isNaN() && !logoLeft.isNaN()) (logoLeft - left) * pull.liftProgress else 0f
        }
}

/**
 * The logo a [RefreshBox] around it can pull down: a [BrandMark] inside one reports where it sits
 * and hides while it's lifted out.
 */
internal val LocalLogoPull = staticCompositionLocalOf<LogoPull?> { null }

/**
 * For a [BrandMark]: inside a [RefreshBox], reports where the mark sits so a pull can lift it out,
 * and hides it while it's out. Outside one it changes nothing.
 */
@Composable
internal fun pullableLogo(): Modifier {
    val pull = LocalLogoPull.current ?: return Modifier
    val key = remember { Any() }
    DisposableEffect(pull, key) { onDispose { pull.clearAnchor(key) } }
    return Modifier
        .onGloballyPositioned { pull.setAnchor(key, Rect(it.positionInRoot(), it.size.toSize())) }
        .graphicsLayer { alpha = if (pull.lifted) 0f else 1f }
}

/** The pull's state: how far it has gone, whether it's loading, and which logo it lifted. */
@Stable
internal class LogoPull(private val scope: CoroutineScope) {
    /** How far the page is pulled down. */
    var offset by mutableFloatStateOf(0f)
        private set
    var loading by mutableStateOf(false)
    var requested by mutableStateOf(false)
    var dragging by mutableStateOf(false)
        private set
    var loadingSince = 0L
        private set

    var thresholdPx = 1f
    var restPx = 1f
    var maxExtraPx = 1f
    var maxSqueezePx = 0f
    var onRefresh: (() -> Unit)? = null
    var onArm: () -> Unit = {}

    var boxOrigin = Offset.Zero
    var boxWidth = 0f
    var boxHeight = 0f

    // The header that stays put, in this box: where it starts and how tall it is without the space.
    var headerTop = 0f
    var headerHeight = 0f
    private var headerKey: Any? = null
    val headerAttached: Boolean get() = headerKey != null

    // The page itself, and the last part of it that moves with the finger.
    var page: LayoutCoordinates? = null
    private var lead: LayoutCoordinates? = null
    private var leadKey: Any? = null

    /** How far the part under the lead is pulled down: it follows [offset] on a spring. */
    private var trail by mutableFloatStateOf(0f)
    var trailing by mutableStateOf(false)
        private set

    /**
     * How far that part is from its place: above it as a pull begins, below it on the way back.
     * A fast pull never squeezes it far into the lead.
     */
    val lag: Float get() = if (trailing) max(trail - offset, -maxSqueezePx) else 0f

    /** How far down the part under the lead is drawn. */
    val rowsAt: Float get() = offset + lag

    fun setLead(key: Any, coordinates: LayoutCoordinates) {
        leadKey = key
        lead = coordinates
    }

    fun clearLead(key: Any) {
        if (leadKey === key) {
            leadKey = null
            lead = null
        }
    }

    /** Where the lead ends on the page, or null when it isn't on screen. */
    fun leadBottom(): Float? {
        val page = page?.takeIf { it.isAttached } ?: return null
        val lead = lead?.takeIf { it.isAttached } ?: return null
        return page.localPositionOf(lead, Offset(0f, lead.size.height.toFloat())).y.takeIf { it > 0f }
    }

    /** Moves the part under the lead for as long as it runs. Costs nothing while the page is still. */
    suspend fun trailBehind() {
        trail = offset
        trailing = true
        try {
            while (true) {
                snapshotFlow { offset }.first { it != trail }
                var velocity = 0f
                var last = 0L
                do {
                    val now = withFrameNanos { it }
                    // A long frame (the app was away) counts as a short one, so nothing jumps.
                    val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                    last = now
                    // A critically damped spring towards the pull, exact for any frame length.
                    val away = lag
                    val push = velocity + TRAIL_SPEED * away
                    val fade = exp(-TRAIL_SPEED * seconds)
                    velocity = (velocity - TRAIL_SPEED * push * seconds) * fade
                    trail = offset + (away + push * seconds) * fade
                } while (abs(trail - offset) > 0.5f || abs(velocity) > 5f)
                trail = offset
            }
        } finally {
            trailing = false
        }
    }

    private var anchor by mutableStateOf<Rect?>(null)
    private var anchorKey: Any? = null

    /**
     * Where the header's logo sat when the pull began, in this box. Fixed for the whole pull, so
     * the style never switches halfway. Null when the page has no header logo to lift.
     */
    private var liftedAt by mutableStateOf<Rect?>(null)

    /** True while this pull lifts the header's logo (and opens the space under the header). */
    val lifting: Boolean get() = liftedAt != null

    /** True while the header's logo is out of its place. */
    val lifted: Boolean get() = lifting && offset > 0.5f

    /** Where the lifted logo came from and goes back to: its place now, if it's still there. */
    val liftedFrom: Rect? get() = if (liftedAt == null) null else anchor?.translate(-boxOrigin) ?: liftedAt

    /** Where the lifted logo's place starts, in this box, or NaN when no logo is lifted. */
    val liftedSlotLeft: Float get() = liftedFrom?.left ?: Float.NaN

    /**
     * 0 at rest, 1 once the page has come down to its loading spot: how far the title has slid.
     * Linear in the pull, so the title moves exactly as fast as the finger.
     */
    val liftProgress: Float get() = (offset / restPx).coerceIn(0f, 1f)

    fun attachHeader(key: Any) {
        headerKey = key
    }

    fun detachHeader(key: Any) {
        if (headerKey === key) headerKey = null
    }

    fun setAnchor(key: Any, bounds: Rect) {
        anchorKey = key
        anchor = bounds
    }

    fun clearAnchor(key: Any) {
        if (anchorKey === key) {
            anchorKey = null
            anchor = null
        }
    }

    /** At the start of a pull, decide whether it lifts the header's logo or moves the page. */
    private fun choose() {
        if (offset > 0.5f) return
        val bounds = anchor?.translate(-boxOrigin)
        liftedAt = bounds?.takeIf { onRefresh != null && headerAttached && it.top >= 0f && it.bottom <= boxHeight }
    }

    /** The finger's travel since the pull began; [offset] follows it with resistance. */
    private var raw = 0f
    private var armed = false
    private var settle: Job? = null

    fun startLoading() {
        choose()
        if (!loading) {
            loading = true
            loadingSince = System.currentTimeMillis()
        }
        armed = false
    }

    /** Animates the pull to [target]. A new drag stops it where it is. */
    suspend fun animateTo(target: Float, spec: AnimationSpec<Float>) {
        settle?.cancel()
        val job = scope.launch {
            animate(offset, target, animationSpec = spec) { value, _ -> offset = value }
            if (target <= 0f) liftedAt = null
        }
        settle = job
        try {
            job.join()
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    /** While loading, the page can be pulled further but not pushed above its resting spot. */
    private val floor: Float get() = if (loading) min(restPx, offset) else 0f

    private fun beginDrag() {
        if (!dragging) {
            dragging = true
            if (offset <= 0.5f && !loading) {
                armed = false
                choose()
            }
            settle?.cancel()
            raw = rawFor(offset)
        }
    }

    private fun moveTo(value: Float) {
        offset = value
        if (loading || onRefresh == null) return
        if (!armed && value >= thresholdPx) {
            armed = true
            onArm()
        } else if (armed && value < thresholdPx) {
            armed = false
        }
    }

    private fun release() {
        dragging = false
        val refresh = onRefresh
        when {
            loading -> scope.launch { animateTo(restPx, SettleSpring) }
            refresh != null && offset >= thresholdPx -> {
                startLoading()
                requested = true
                refresh()
                scope.launch { animateTo(restPx, SettleSpring) }
            }
            else -> {
                armed = false
                scope.launch { animateTo(0f, SettleSpring) }
            }
        }
    }

    /** Resistance: about half the finger's travel up to the threshold, then less and less. */
    private fun pullFor(raw: Float): Float {
        val linear = raw * DRAG_RATIO
        if (linear <= thresholdPx) return linear
        val excess = linear - thresholdPx
        return thresholdPx + maxExtraPx * (1f - exp(-excess / maxExtraPx))
    }

    private fun rawFor(pull: Float): Float {
        if (pull <= thresholdPx) return pull / DRAG_RATIO
        val share = ((pull - thresholdPx) / maxExtraPx).coerceAtMost(0.999f)
        val excess = -maxExtraPx * ln(1f - share)
        return (thresholdPx + excess) / DRAG_RATIO
    }

    val connection = object : NestedScrollConnection {
        // Pushing back up closes the space before the list starts to scroll.
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || offset <= floor) return Offset.Zero
            beginDrag()
            val lowest = rawFor(floor)
            val used = max(available.y, lowest - raw)
            raw += used
            moveTo(pullFor(raw))
            return Offset(0f, used)
        }

        // Pulling down past the top of the list pulls the page.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            beginDrag()
            raw += available.y
            moveTo(pullFor(raw))
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (!dragging) return Velocity.Zero
            release()
            return available
        }
    }
}

/** The logo's two strokes, in the same coordinates as brand_mark.xml and the splash. */
private class LogoPaths {
    val f: Path = PathParser().parsePathString(F_PATH).toPath()
    val wave: Path = PathParser().parsePathString(WAVE_PATH).toPath()
    private val fMeasure = PathMeasure().apply { setPath(f, false) }
    private val waveMeasure = PathMeasure().apply { setPath(wave, false) }
    private val fLength = fMeasure.length
    private val waveLength = waveMeasure.length

    // Reused every frame.
    val fPart = Path()
    val wavePart = Path()

    fun fSegment(to: Float, into: Path): Boolean = segment(fMeasure, fLength, to, into)
    fun waveSegment(to: Float, into: Path): Boolean = segment(waveMeasure, waveLength, to, into)

    private fun segment(measure: PathMeasure, length: Float, to: Float, into: Path): Boolean {
        into.reset()
        if (to < 0.005f) return false
        return measure.getSegment(0f, to * length, into, true)
    }

    val gradient = Brush.linearGradient(
        colors = listOf(BrandColors.Cyan, BrandColors.Green),
        start = Offset(STROKES_LEFT, 0f),
        end = Offset(STROKES_RIGHT, 0f),
    )
}

/** How the logo looks this frame: the arm beat, where the wave's pass is, and how far it's a wire. */
private class LogoStyle(val beat: Float, val cycle: Float, val morph: Float)

/**
 * Draws the logo centred in the space above the page. While pulling, [offset] against
 * [threshold] says how much of it is drawn; while [loading] it is whole.
 */
private fun DrawScope.drawPullLogo(
    logo: LogoPaths,
    offset: Float,
    threshold: Float,
    loading: Boolean,
    style: LogoStyle,
    markPx: Float,
) {
    if (offset < 0.5f) return
    val drawn = if (loading || style.morph > 0f) 1f else (offset / threshold).coerceIn(0f, 1f)
    // Never bigger than the space, so the mark comes out from behind the page as it opens.
    val sizePx = min(0.55f + 0.45f * drawn, offset * 0.6f / markPx) * markPx
    clipRect(bottom = offset) {
        drawLogo(logo, Offset(size.width / 2f, offset / 2f), sizePx, drawn, (drawn * 1.6f).coerceAtMost(1f), style)
    }
}

/**
 * Draws the header's logo lifted out of its place [from]: as the space opens under the header
 * (starting at [gapTop]), it leaves the header and drops into the middle of the space, growing a
 * little. It turns into the wire gradually along the way, from the moment it takes off: the tile
 * fades and the strokes thin step by step, so it arrives as the wire. As the space closes it
 * turns back into the icon the same way on its way into its place.
 */
private fun DrawScope.drawLiftedLogo(
    logo: LogoPaths,
    from: Rect,
    gapTop: Float,
    offset: Float,
    rest: Float,
    style: LogoStyle,
    liftedPx: Float,
    shadowPx: Float,
) {
    if (offset < 0.5f) return
    // Linear in the pull, so the logo moves exactly as fast as the finger moves the page: it
    // reaches the middle of the space at the loading spot, then stays in the middle of it.
    val out = (offset / rest).coerceIn(0f, 1f)
    val center = Offset(
        x = lerp(from.center.x, size.width / 2f, out),
        y = lerp(from.center.y, gapTop + rest / 2f, out) + max(0f, offset - rest) / 2f,
    )
    val sizePx = lerp(from.width, liftedPx, out)
    // How far it has become the wire: along with the flight, and fully while loading.
    val wire = max(style.morph, out)
    // The shadow: a darker tile, a little lower, under the tile while it's still there.
    val shadowSize = sizePx * style.beat
    val half = shadowSize / 2f
    val shadowAlpha = 0.28f * out * (1f - wire)
    if (shadowAlpha > 0.01f) {
        drawRoundRect(
            color = Color.Black,
            topLeft = Offset(center.x - half, center.y - half + shadowPx),
            size = Size(shadowSize, shadowSize),
            cornerRadius = CornerRadius(shadowSize * TILE_CORNER / LOGO_UNITS),
            alpha = shadowAlpha,
        )
    }
    drawLogo(logo, center, sizePx, drawn = 1f, alpha = 1f, style = LogoStyle(style.beat, style.cycle, wire))
}

/**
 * The logo, [sizePx] wide (before the wire grows), centred on [center]. [drawn] is how much of
 * its strokes show (the f first, then the wave). As [LogoStyle.morph] goes to 1, the navy tile
 * fades, the logo grows, the strokes thin and dim to a wire, and a band in the logo's colours
 * flows through them, left to right, once per [LogoStyle.cycle], while the wave line breathes.
 */
private fun DrawScope.drawLogo(
    logo: LogoPaths,
    center: Offset,
    sizePx: Float,
    drawn: Float,
    alpha: Float,
    style: LogoStyle,
) {
    val morph = style.morph
    val fDrawn = (drawn / 0.6f).coerceIn(0f, 1f)
    val waveDrawn = ((drawn - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val scale = sizePx * style.beat * (1f + WIRE_GROWTH * morph) / LOGO_UNITS
    // The wave's slow breath, in step with the band.
    val breath = 1f + WAVE_BREATH * morph * sin(style.cycle * 2f * PI.toFloat())
    val stroke = Stroke(width = lerp(STROKE_WIDTH, WIRE_WIDTH, morph), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val baseAlpha = alpha * lerp(1f, WIRE_DIM, morph)
    // The band, in path units: it enters before the f and leaves after the wave.
    val bandLeft = STROKES_LEFT - BAND_UNITS + (STROKES_RIGHT - STROKES_LEFT + BAND_UNITS) * style.cycle
    val band = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.3f to BrandColors.Cyan,
        0.5f to Color.White,
        0.7f to BrandColors.Green,
        1f to Color.Transparent,
        startX = bandLeft,
        endX = bandLeft + BAND_UNITS,
    )
    val bandAlpha = if (style.cycle > 0f && style.cycle < 1f) alpha * morph else 0f

    withTransform({
        translate(center.x, center.y)
        scale(scale, scale, pivot = Offset.Zero)
        translate(-LOGO_UNITS / 2f, -LOGO_UNITS / 2f)
    }) {
        val tileAlpha = alpha * (1f - morph)
        if (tileAlpha > 0.01f) {
            drawRoundRect(
                color = BrandColors.Navy,
                size = Size(LOGO_UNITS, LOGO_UNITS),
                cornerRadius = CornerRadius(TILE_CORNER, TILE_CORNER),
                alpha = tileAlpha,
            )
        }
        withTransform({
            translate(STROKES_DX, STROKES_DY)
            scale(STROKES_SCALE, STROKES_SCALE, pivot = Offset.Zero)
        }) {
            val f = if (fDrawn >= 1f) logo.f else logo.fPart.takeIf { logo.fSegment(fDrawn, it) }
            if (f != null) {
                drawPath(f, logo.gradient, alpha = baseAlpha, style = stroke)
                if (bandAlpha > 0.01f) drawPath(f, band, alpha = bandAlpha, style = stroke)
            }
            withTransform({ scale(1f, breath, pivot = Offset(WAVE_PIVOT_X, WAVE_PIVOT_Y)) }) {
                val wave = if (waveDrawn >= 1f) logo.wave else logo.wavePart.takeIf { logo.waveSegment(waveDrawn, it) }
                if (wave != null) {
                    drawPath(wave, logo.gradient, alpha = baseAlpha, style = stroke)
                    if (bandAlpha > 0.01f) drawPath(wave, band, alpha = bandAlpha, style = stroke)
                }
            }
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

/** Where letting go refreshes. */
private val PullThreshold = 84.dp
/** How far the page rests while loading. */
private val RestHeight = 76.dp
/**
 * How much further than the threshold the page can be pulled, with more and more resistance:
 * enough to feel springy, never so much that the page runs away.
 */
private val MaxOvershoot = 56.dp
/** The logo's size above pages that have no header logo. */
private val MarkSize = 40.dp
/** How big the header's logo grows once it's lifted out. */
private val LiftedSize = 42.dp

/** The furthest a [pullRipple] goes from its place in the row, so it stays clear of what is above and below. */
private val MaxRipple = 12.dp
/** How far it and its row may go up together: the space a lead leaves under its text, and a chip above its label. */
private val RippleRoomAbove = 18.dp

/** The most a fast pull closes the space under the lead, so its text never gets covered. */
private val MaxSqueeze = 14.dp

/** Back to the resting spot, or all the way up: soft, with no bounce past it. */
private val SettleSpring = spring<Float>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)

private const val DRAG_RATIO = 0.5f
/** How keenly the page under the lead follows: the spring Search's moods and genres move with (stiffness 400). */
private const val TRAIL_SPEED = 20f

// The ripple: the first one's spring, how much slower each next one is (up to a few steps), and how
// little it is damped, which makes it swing a touch past its place.
private const val RIPPLE_SPEED = 18f
private const val RIPPLE_STEP = 0.06f
private const val RIPPLE_STEPS = 7
private const val RIPPLE_DAMPING = 0.35f
private const val ARM_BEAT_SCALE = 1.1f
private const val BEAT_UP_MS = 90
private const val BEAT_DOWN_MS = 140
/** One slow pass of the wave through the wire. */
private const val CYCLE_MS = 1600
/** How long the icon takes to turn into the wire and back. */
private const val MORPH_MS = 420
/** Even a quick refresh shows most of one pass, so the logo never just flickers. */
private const val MIN_SHOW_MS = 900L
private const val START_WAIT_MS = 600L

// The wire: how much bigger than the icon, how thin and how dim its strokes, and the wave's breath.
private const val WIRE_GROWTH = 0.3f
private const val WIRE_WIDTH = 17f
private const val WIRE_DIM = 0.35f
private const val WAVE_BREATH = 0.14f
/** The band's width in path units (the strokes span 363). */
private const val BAND_UNITS = 220f

// brand_mark.xml: a 48-unit tile with 11-unit corners, and the strokes' group transform.
private const val LOGO_UNITS = 48f
private const val TILE_CORNER = 11f
private const val STROKES_SCALE = 0.094f
private const val STROKES_DX = -42.129f
private const val STROKES_DY = -11.25f
private const val STROKE_WIDTH = 24f
private const val STROKES_LEFT = 522f
private const val STROKES_RIGHT = 885f
private const val WAVE_PIVOT_X = 703f
private const val WAVE_PIVOT_Y = 365f

private const val F_PATH =
    "M 674 340 C 672 308 674 270 702 256 C 727 244 767 240 784 234 C 804 227 802 206 780 209 " +
        "C 742 214 692 220 667 248 C 642 276 640 338 624 398 C 612 448 612 508 600 532 " +
        "C 590 552 562 545 562 505 C 562 468 574 436 586 410"
private const val WAVE_PATH =
    "M 522 378 C 545 360 575 348 605 360 C 630 370 645 392 670 380 C 690 370 700 330 712 335 " +
        "C 724 340 728 405 740 405 C 752 405 758 290 772 292 C 786 294 792 408 806 405 " +
        "C 820 402 822 330 834 332 C 846 334 852 370 885 368"
