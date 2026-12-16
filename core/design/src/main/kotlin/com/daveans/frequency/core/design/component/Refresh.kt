package com.daveans.frequency.core.design.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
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
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Pull to refresh in Frequency's own style.
 *
 * Pulling moves the whole page down and opens a space above it. When the page has the logo at
 * the top (Home's lockup, or the small mark in Search's and Library's headers: any [BrandMark]
 * inside this box), that logo lifts out of its place and rises into the space. Pages without one
 * (album, artist and playlist pages) get the logo drawing itself in the space instead: first the
 * "f", then the wave.
 *
 * Either way, the pull reaches the point where letting go refreshes with a small tick and beat.
 * Let go there and the page rests a little lower while the logo plays the splash's loop (a
 * highlight runs down the f and along the wave while the wave beats twice) until the new content
 * arrives; then the page slides back up and a lifted logo drops back into its place. Let go
 * before it and everything just goes back. The content stays on screen and updates in place.
 *
 * All of it moves in the draw phase only, so nothing is recomposed or measured again each frame.
 * With "Remove animations" on, the logo still draws in as you pull but doesn't loop or beat.
 */
@Composable
fun RefreshBox(
    refreshing: Boolean,
    onRefresh: () -> Unit,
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

    pull.thresholdPx = with(density) { PullThreshold.toPx() }
    pull.restPx = with(density) { RestHeight.toPx() }
    pull.maxExtraPx = with(density) { MaxOvershoot.toPx() }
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

    // While loading, the page rests a little lower; when it's done, it slides back up.
    val showing = refreshing || pull.requested
    LaunchedEffect(showing) {
        if (showing) {
            pull.startLoading()
            pull.animateTo(pull.restPx, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
        } else if (pull.loading) {
            val shown = System.currentTimeMillis() - pull.loadingSince
            if (shown < MIN_SHOW_MS) delay(MIN_SHOW_MS - shown)
            pull.loading = false
            pull.animateTo(0f, tween(FrequencyMotion.LONG, easing = FrequencyMotion.Standard))
        }
    }

    // The splash's loop, one pass every 1.2 s while loading. When loading ends, the pass finishes,
    // so the highlight and the wave never stop halfway.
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
                pull.boxHeight = it.size.height.toFloat()
            },
    ) {
        CompositionLocalProvider(LocalLogoPull provides pull) {
            Box(Modifier.graphicsLayer { translationY = pull.offset }, content = content)
        }
        Spacer(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val from = pull.liftedFrom
                    if (from != null) {
                        drawLiftedLogo(
                            logo = logo,
                            from = from,
                            offset = pull.offset,
                            rest = pull.restPx,
                            beat = beat.value,
                            cycle = cycle.value,
                            liftedPx = MarkSize.toPx(),
                            shadowPx = 3.dp.toPx(),
                        )
                    } else {
                        drawPullLogo(
                            logo = logo,
                            offset = pull.offset,
                            threshold = pull.thresholdPx,
                            loading = pull.loading,
                            beat = beat.value,
                            cycle = cycle.value,
                            markPx = MarkSize.toPx(),
                        )
                    }
                },
        )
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
    var loadingSince = 0L
        private set

    var thresholdPx = 1f
    var restPx = 1f
    var maxExtraPx = 1f
    var onRefresh: () -> Unit = {}
    var onArm: () -> Unit = {}

    var boxOrigin by mutableStateOf(Offset.Zero)
    var boxHeight by mutableFloatStateOf(0f)
    private var anchor by mutableStateOf<Rect?>(null)
    private var anchorKey: Any? = null

    /**
     * Where the page's own logo sits (in this box, with the page at rest), fixed when a pull
     * begins so the style never switches halfway. Null when the page has no logo to lift.
     */
    private var liftedAt by mutableStateOf<Rect?>(null)

    /** Where the lifted logo came from and goes back to. */
    val liftedFrom: Rect? get() = liftedAt

    /** True while the page's own logo is out of its place. */
    val lifted: Boolean get() = liftedAt != null && offset > 0.5f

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

    private fun visibleAnchor(): Rect? {
        val bounds = anchor?.translate(-boxOrigin) ?: return null
        return bounds.takeIf { it.top >= 0f && it.bottom <= boxHeight }
    }

    /** At the start of a pull, decide whether it lifts the logo or moves the page. */
    private fun choose() {
        if (offset <= 0.5f) liftedAt = visibleAnchor()
    }

    /** The finger's travel since the pull began; [offset] follows it with resistance. */
    private var raw = 0f
    private var dragging = false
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

    private fun beginDrag() {
        dragging = true
        if (settle?.isActive == true) {
            settle?.cancel()
            raw = rawFor(offset)
        } else if (offset <= 0.5f) {
            raw = 0f
            armed = false
            choose()
        }
    }

    private fun moveTo(value: Float) {
        offset = value
        if (!armed && value >= thresholdPx) {
            armed = true
            onArm()
        } else if (armed && value < thresholdPx) {
            armed = false
        }
    }

    private fun release() {
        if (offset >= thresholdPx) {
            startLoading()
            requested = true
            onRefresh()
        } else {
            armed = false
            scope.launch { animateTo(0f, tween(FrequencyMotion.MEDIUM, easing = FrequencyMotion.Standard)) }
        }
    }

    /** Resistance: half the finger's travel up to the threshold, then less and less. */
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
        // Pushing back up closes the gap before the list starts to scroll.
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || loading || available.y >= 0f || offset <= 0f) return Offset.Zero
            beginDrag()
            val used = max(available.y, -raw)
            raw += used
            moveTo(pullFor(raw))
            return Offset(0f, used)
        }

        // Pulling down past the top of the list moves the page.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || loading || available.y <= 0f) return Offset.Zero
            beginDrag()
            raw += available.y
            moveTo(pullFor(raw))
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val wasDragging = dragging
            dragging = false
            if (!wasDragging || loading || offset <= 0f) return Velocity.Zero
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
    val fLength = fMeasure.length
    val waveLength = waveMeasure.length

    // Reused every frame.
    val fPart = Path()
    val wavePart = Path()
    val fGlint = Path()
    val waveGlint = Path()

    fun fSegment(from: Float, to: Float, into: Path): Boolean = segment(fMeasure, fLength, from, to, into)
    fun waveSegment(from: Float, to: Float, into: Path): Boolean = segment(waveMeasure, waveLength, from, to, into)

    private fun segment(measure: PathMeasure, length: Float, from: Float, to: Float, into: Path): Boolean {
        into.reset()
        if (to - from < 0.005f) return false
        return measure.getSegment(from * length, to * length, into, true)
    }

    val gradient = Brush.linearGradient(
        colors = listOf(BrandColors.Cyan, BrandColors.Green),
        start = Offset(522f, 0f),
        end = Offset(885f, 0f),
    )
    val stroke = Stroke(width = 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val glintStroke = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

/**
 * Draws the logo centred in the gap above the page. While pulling, [offset] against [threshold]
 * says how much of it is drawn; while [loading] it is whole and [cycle] runs the splash's loop.
 */
private fun DrawScope.drawPullLogo(
    logo: LogoPaths,
    offset: Float,
    threshold: Float,
    loading: Boolean,
    beat: Float,
    cycle: Float,
    markPx: Float,
) {
    if (offset < 0.5f) return
    val drawn = if (loading) 1f else (offset / threshold).coerceIn(0f, 1f)
    // Never bigger than the gap, so the mark comes out from behind the page as it opens.
    val sizePx = min(0.55f + 0.45f * drawn, offset * 0.8f / markPx) * beat * markPx
    clipRect(bottom = offset) {
        drawLogo(logo, Offset(size.width / 2f, offset / 2f), sizePx, drawn, (drawn * 1.6f).coerceAtMost(1f), cycle)
    }
}

/**
 * Draws the page's own logo lifted out of its place [from] (where it sits with the page at rest):
 * as the page comes down it leaves the page and rises into the middle of the space above, growing
 * a little, with a soft shadow. As the page goes back up it drops back into its place.
 */
private fun DrawScope.drawLiftedLogo(
    logo: LogoPaths,
    from: Rect,
    offset: Float,
    rest: Float,
    beat: Float,
    cycle: Float,
    liftedPx: Float,
    shadowPx: Float,
) {
    if (offset < 0.5f) return
    val out = FrequencyMotion.Standard.transform((offset / rest).coerceIn(0f, 1f))
    // From its place on the moving page to the middle of the space above the page.
    val center = Offset(
        x = lerp(from.center.x, size.width / 2f, out),
        y = lerp(from.center.y + offset, offset / 2f, out),
    )
    val sizePx = lerp(from.width, liftedPx, out) * beat
    // The shadow: a darker tile, a little lower, fading in as the logo leaves the page.
    val half = sizePx / 2f
    drawRoundRect(
        color = Color.Black,
        topLeft = Offset(center.x - half, center.y - half + shadowPx),
        size = Size(sizePx, sizePx),
        cornerRadius = CornerRadius(sizePx * TILE_CORNER / LOGO_UNITS),
        alpha = 0.28f * out,
    )
    drawLogo(logo, center, sizePx, drawn = 1f, alpha = 1f, cycle = cycle)
}

/**
 * The logo, [sizePx] wide, centred on [center]. [drawn] is how much of its strokes show (the f
 * first, then the wave), and [cycle] is where the splash's loop is (0 and 1 show it still).
 */
private fun DrawScope.drawLogo(
    logo: LogoPaths,
    center: Offset,
    sizePx: Float,
    drawn: Float,
    alpha: Float,
    cycle: Float,
) {
    val fDrawn = (drawn / 0.6f).coerceIn(0f, 1f)
    val waveDrawn = ((drawn - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val scale = sizePx / LOGO_UNITS
    withTransform({
        translate(center.x, center.y)
        scale(scale, scale, pivot = Offset.Zero)
        translate(-LOGO_UNITS / 2f, -LOGO_UNITS / 2f)
    }) {
        drawRoundRect(
            color = BrandColors.Navy,
            size = Size(LOGO_UNITS, LOGO_UNITS),
            cornerRadius = CornerRadius(TILE_CORNER, TILE_CORNER),
            alpha = alpha,
        )
        withTransform({
            translate(STROKES_DX, STROKES_DY)
            scale(STROKES_SCALE, STROKES_SCALE, pivot = Offset.Zero)
        }) {
            // The f, and its highlight (kept to the part that's drawn).
            val f = if (fDrawn >= 1f) logo.f else logo.fPart.takeIf { logo.fSegment(0f, fDrawn, it) }
            if (f != null) drawPath(f, logo.gradient, alpha = alpha, style = logo.stroke)
            val fEnd = min(keyframe(cycle, 0f, 0.3f), fDrawn)
            val fStart = keyframe(cycle, 0.08f, 0.38f)
            if (logo.fSegment(fStart, fEnd, logo.fGlint)) {
                drawPath(logo.fGlint, Color.White, alpha = GLINT_ALPHA * alpha, style = logo.glintStroke)
            }

            // The wave beats from its centre line.
            withTransform({ scale(1f, waveBeat(cycle), pivot = Offset(703f, 365f)) }) {
                val wave = if (waveDrawn >= 1f) logo.wave else logo.wavePart.takeIf { logo.waveSegment(0f, waveDrawn, it) }
                if (wave != null) drawPath(wave, logo.gradient, alpha = alpha, style = logo.stroke)
                val waveEnd = min(keyframe(cycle, 0.2f, 0.6f), waveDrawn)
                val waveStart = keyframe(cycle, 0.3f, 0.7f)
                if (logo.waveSegment(waveStart, waveEnd, logo.waveGlint)) {
                    drawPath(logo.waveGlint, Color.White, alpha = GLINT_ALPHA * alpha, style = logo.glintStroke)
                }
            }
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

/** 0 before [from], 1 after [to], eased in between: one keyframe step of the splash. */
private fun keyframe(t: Float, from: Float, to: Float): Float =
    FastOutSlowInEasing.transform(((t - from) / (to - from)).coerceIn(0f, 1f))

/** The wave's two beats in one pass, as in splash_logo_animated.xml. */
private fun waveBeat(t: Float): Float = when {
    t < 0.10f -> 1f
    t < 0.17f -> 1f + 0.16f * keyframe(t, 0.10f, 0.17f)
    t < 0.29f -> 1.16f - 0.16f * keyframe(t, 0.17f, 0.29f)
    t < 0.34f -> 1f
    t < 0.41f -> 1f + 0.12f * keyframe(t, 0.34f, 0.41f)
    t < 0.53f -> 1.12f - 0.12f * keyframe(t, 0.41f, 0.53f)
    else -> 1f
}

/** Where letting go refreshes. */
private val PullThreshold = 72.dp
/** How far the page rests while loading. */
private val RestHeight = 64.dp
/** How much further than the threshold the page can be pulled. */
private val MaxOvershoot = 56.dp
private val MarkSize = 36.dp

private const val DRAG_RATIO = 0.55f
private const val ARM_BEAT_SCALE = 1.1f
private const val BEAT_UP_MS = 90
private const val BEAT_DOWN_MS = 140
private const val CYCLE_MS = 1200
/** Even a quick refresh shows most of one pass, so the logo never just flickers. */
private const val MIN_SHOW_MS = 800L
private const val START_WAIT_MS = 600L
private const val GLINT_ALPHA = 0.85f

// brand_mark.xml: a 48-unit tile with 11-unit corners, and the strokes' group transform.
private const val LOGO_UNITS = 48f
private const val TILE_CORNER = 11f
private const val STROKES_SCALE = 0.094f
private const val STROKES_DX = -42.129f
private const val STROKES_DY = -11.25f

private const val F_PATH =
    "M 674 340 C 672 308 674 270 702 256 C 727 244 767 240 784 234 C 804 227 802 206 780 209 " +
        "C 742 214 692 220 667 248 C 642 276 640 338 624 398 C 612 448 612 508 600 532 " +
        "C 590 552 562 545 562 505 C 562 468 574 436 586 410"
private const val WAVE_PATH =
    "M 522 378 C 545 360 575 348 605 360 C 630 370 645 392 670 380 C 690 370 700 330 712 335 " +
        "C 724 340 728 405 740 405 C 752 405 758 290 772 292 C 786 294 792 408 806 405 " +
        "C 820 402 822 330 834 332 C 846 334 852 370 885 368"
