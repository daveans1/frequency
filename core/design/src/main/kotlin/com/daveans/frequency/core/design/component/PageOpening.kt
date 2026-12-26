package com.daveans.frequency.core.design.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyTheme

/**
 * Opening a page from a cover or card (David's request, 26 December 2026): the page grows out of
 * the thing that was tapped, its own cover starting exactly on the tapped one, and shrinks back
 * into it on Back. See docs/DESIGN.md › Motion and gestures.
 *
 * - The tapped thing is a [PageSource]; it notes where it is while its click opens a page.
 * - The app tells [PageOpenings] which page that click opened ([PageOpenings.opened]) and uses
 *   its transitions for the page underneath.
 * - The page is wrapped in [OpeningPage], and marks its cover with [pageCover].
 *
 * A page opened any other way (a menu, a link, the player) has no source and keeps the short slide.
 */
class PageOpenings {
    private var tapped: PageOrigin? = null
    private val pages = LinkedHashMap<String, OpenPage>()

    /** Runs [open]; a page it opens grows out of [origin]. */
    internal fun from(origin: PageOrigin?, open: () -> Unit) {
        tapped = origin
        try {
            open()
        } finally {
            tapped = null
        }
    }

    /** The page [pageId] was just opened on top of [fromId]. Ids are those of the back stack's entries. */
    fun opened(pageId: String, fromId: String?) {
        val origin = tapped ?: return
        if (fromId == null || fromId == pageId) return
        pages[pageId] = OpenPage(origin, fromId)
        if (pages.size > MAX_PAGES) pages.remove(pages.keys.first())
    }

    /** The page underneath, which stays still while [toId] opens over it, or null when [toId] doesn't grow out of it. */
    fun behindOpening(fromId: String, toId: String): ExitTransition? =
        if (moves(page = toId, other = fromId)) StayBehind else null

    /** The page underneath, which stays still while [fromId] closes back into it, or null when it doesn't. */
    fun behindClosing(fromId: String, toId: String): EnterTransition? =
        if (moves(page = fromId, other = toId)) EnterTransition.None else null

    /** Whether going between [page] and [other] is [page] growing out of, or going back into, its source. */
    fun moves(page: String, other: String): Boolean {
        val moving = pages[page]?.takeIf { it.fromId == other }
        // Only the page on top moves: one that is itself covered or uncovered stays as it is.
        pages[page]?.moves = moving != null
        pages[other]?.moves = false
        return moving != null
    }

    internal fun find(pageId: String): OpenPage? = pages[pageId]

    private companion object {
        /** Pages remembered; the oldest then just slide away on Back. */
        const val MAX_PAGES = 64
    }
}

/**
 * Keeps the page underneath on screen until the one over it is open. Compose removes a page once its
 * own transition ends, and its "keep it" transition isn't public, so this one lasts as long as the
 * opening and moves the page by a pixel in its last instant, when it's covered.
 */
private val StayBehind: ExitTransition =
    slideOutHorizontally(tween(FrequencyMotion.LONG + LEAD_IN_MS, easing = { if (it < 1f) 0f else 1f })) { 1 }

private fun <T> open() = tween<T>(FrequencyMotion.LONG, delayMillis = LEAD_IN_MS, easing = FrequencyMotion.Emphasized)
private fun <T> close() = tween<T>(FrequencyMotion.CLOSE, easing = FrequencyMotion.Standard)

/** Where a page grows out of: [bounds] and [corner] in pixels, in a window of [window]. */
internal class PageOrigin(val bounds: Rect, val corner: Float, val window: IntSize, val coverUrl: String?, val round: Boolean)

/** A page that was opened from a [PageOrigin], over the page [fromId]. */
internal class OpenPage(val origin: PageOrigin, val fromId: String) {
    /** The page's own cover, once it's laid out. */
    var cover: LayoutCoordinates? = null

    /** Set before each transition starts, and only read while it draws. */
    var moves = false

    /** Whether it's between closed and open right now. */
    var moving by mutableStateOf(true)

    /** Whether it has been fully open: what's slow to build waits for that (see [pageHasOpened]). */
    var hasOpened by mutableStateOf(false)
}

/** Provided once at the top of the app; without it pages open plainly. */
val LocalPageOpenings = staticCompositionLocalOf<PageOpenings?> { null }

private val LocalOpenPage = staticCompositionLocalOf<OpenPage?> { null }

/** A cover or card that opens a page. Put [modifier] on it, and wrap its click in [opening]. */
class PageSource internal constructor(
    private val openings: PageOpenings?,
    private val corner: Float,
    private val round: Boolean,
    private val coverUrl: String?,
) {
    private var coordinates: LayoutCoordinates? = null

    val modifier: Modifier = if (openings == null) Modifier else Modifier.onPlaced { coordinates = it }

    fun opening(onClick: () -> Unit): () -> Unit = if (openings == null) onClick else ({ openings.from(origin(), onClick) })

    private fun origin(): PageOrigin? {
        val at = coordinates?.takeIf { it.isAttached } ?: return null
        val bounds = Rect(at.positionInRoot(), at.size.toSize())
        if (bounds.isEmpty) return null
        return PageOrigin(bounds, if (round) bounds.width / 2 else corner, at.findRootCoordinates().size, coverUrl, round)
    }
}

/**
 * [corner] is the thing's own corner radius, or [round] for an artist's cover. [coverUrl] is the
 * image it shows, which the page shows too until its own arrives.
 */
@Composable
fun rememberPageSource(corner: Dp, round: Boolean = false, coverUrl: String? = null): PageSource {
    val openings = LocalPageOpenings.current
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    return remember(openings, cornerPx, round, coverUrl) { PageSource(openings, cornerPx, round, coverUrl) }
}

/** Marks the page's cover, which starts out on the tapped one. */
@Composable
internal fun Modifier.pageCover(): Modifier {
    val page = LocalOpenPage.current ?: return this
    return onPlaced { page.cover = it }
}

/**
 * False while the page is still growing out of what was tapped, for the first time. Building a
 * list of songs takes a phone several frames, which showed as a stutter in the middle of the
 * motion (David's report, 26 December 2026), so pages show placeholders until this is true.
 */
@Composable
fun pageHasOpened(): Boolean = LocalOpenPage.current?.hasOpened ?: true

/** Whether the page is growing or shrinking right now: anything that pulses holds still meanwhile. */
@Composable
internal fun pageIsMoving(): () -> Boolean {
    val page = LocalOpenPage.current ?: return { false }
    return { page.moving }
}

/** The tapped cover, for the page to show while its own loads. */
internal class TappedCover(val url: String, val round: Boolean)

@Composable
internal fun tappedCover(): TappedCover? =
    LocalOpenPage.current?.origin?.let { origin -> origin.coverUrl?.let { TappedCover(it, origin.round) } }

/** Whether this page grew out of a cover or card, instead of sliding in. */
@Composable
internal fun growsFromCover(): Boolean = LocalOpenPage.current != null

/** A page that can open out of a [PageSource]. [pageId] is its back stack entry's id. */
@Composable
fun AnimatedVisibilityScope.OpeningPage(pageId: String, content: @Composable () -> Unit) {
    val openings = LocalPageOpenings.current
    val page = remember(openings, pageId) { openings?.find(pageId) }
    if (page == null) {
        content()
        return
    }
    val progress = transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.Visible) open() else close() },
        label = "page opening",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    LaunchedEffect(page) {
        snapshotFlow { progress.value >= 1f }.collect { open ->
            page.moving = !open
            if (open) page.hasOpened = true
        }
    }
    val frame = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // Where the page itself is, before any of this moves it: beside the tab bar when the phone is sideways.
    val place = remember { arrayOf(Offset.Zero) }
    val background = FrequencyTheme.colors.background
    CompositionLocalProvider(LocalOpenPage provides page) {
        Box(
            Modifier
                .fillMaxSize()
                .onPlaced { place[0] = it.positionInRoot() }
                // The page behind dims by drawing over it, so it never has to be drawn again itself.
                .drawBehind { if (page.moves) drawRect(background, alpha = DIMMED * progress.value) }
                .graphicsLayer {
                    // Read even when the page stays put, so the layer hears of the next time it moves.
                    val at = progress.value
                    if (page.moves) growFrom(page, frame[0], place[0], at)
                }
                // While it moves, the page is one picture that the phone only scales: without this,
                // it would draw every letter again at each new size.
                .graphicsLayer {
                    compositingStrategy = if (page.moving) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    alpha = if (page.moves) (progress.value / SOLID_AT).coerceIn(0f, 1f) else 1f
                }
                .onPlaced { frame[0] = it }
                .background(background),
        ) {
            content()
        }
    }
}

/** Draws the page, which is at [place], at [progress] (0 on its source, 1 open), moving nothing but the layer. */
private fun GraphicsLayerScope.growFrom(page: OpenPage, frame: LayoutCoordinates?, place: Offset, progress: Float) {
    if (progress >= 1f || size.isEmpty()) return
    val origin = page.origin
    // The window changed size since (the phone was turned): the source isn't there any more, so only fade.
    val window = frame?.takeIf { it.isAttached }?.findRootCoordinates()?.size
    if (window != null && window != origin.window) return
    val growth = growth(size, origin.bounds.translate(-place), coverIn(frame, page.cover), progress)
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = growth.scale
    scaleY = growth.scale
    translationX = growth.offset.x
    translationY = growth.offset.y
    clip = true
    shape = WindowShape(growth.window, lerp(origin.corner, 0f, progress) / growth.scale)
}

/** Where [cover] is in the page, or null when it isn't fully there (still loading, or scrolled away). */
private fun coverIn(frame: LayoutCoordinates?, cover: LayoutCoordinates?): Rect? {
    if (frame == null || cover == null || !frame.isAttached || !cover.isAttached) return null
    val bounds = frame.localBoundingBoxOf(cover, clipBounds = false)
    return bounds.takeIf { !it.isEmpty && it.top >= 0f && it.left >= 0f && it.right <= frame.size.width && it.bottom <= frame.size.height }
}

/** How the page is drawn: scaled by [scale], moved by [offset], and cut to [window] (in the page's own pixels). */
internal data class Growth(val scale: Float, val offset: Offset, val window: Rect)

/**
 * The page of size [page] at [progress] between its [source] and fully open. The page's [cover]
 * lies on the source at the start; without one, the top of the page does, across its whole width.
 */
internal fun growth(page: Size, source: Rect, cover: Rect?, progress: Float): Growth {
    val onSource = cover ?: Rect(0f, 0f, page.width, page.width * source.height / source.width)
    val startScale = source.width / onSource.width
    val scale = lerp(startScale, 1f, progress)
    val offset = lerp(source.center - onSource.center * startScale, Offset.Zero, progress)
    val shown = lerp(source, Rect(Offset.Zero, page), progress)
    return Growth(
        scale = scale,
        offset = offset,
        window = Rect((shown.topLeft - offset) / scale, (shown.bottomRight - offset) / scale),
    )
}

/** A rounded window onto part of a page. */
private data class WindowShape(val window: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(window, CornerRadius(radius)))
}

/** The page's first pieces are built in this time, too short to notice, so the motion doesn't start with a jump. */
private const val LEAD_IN_MS = 40

/** The page is see-through only this near its source, where it lies on the same cover. */
private const val SOLID_AT = 0.12f

/** How much of the page behind is covered by the background colour once this one is open. */
private const val DIMMED = 0.6f
