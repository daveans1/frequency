package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.daveans.frequency.core.design.theme.FrequencyDimens
import kotlin.math.max
import kotlin.math.roundToInt

/** What the mini player and the full player both have. Each travels from its place in one to its place in the other. */
internal enum class MorphPart { Cover, Title, Artist, Play, Next, Progress }

/**
 * How the mini player turns into the full player: where every part starts and ends, and where it is
 * on the way. The mini player's own card grows to fill the screen, and each part of the mini player moves,
 * a little with every step of the opening, to the place of its counterpart.
 *
 * Nothing is laid out or composed again while it moves. The full player is laid out once, at full
 * size, and its parts are only shifted, scaled and faded; the mini player's parts are drawn again
 * from the picture the app already has of them ([GraphicsLayer]).
 */
@Stable
internal class PlayerMorph(private val progress: () -> Float) {
    private class Place {
        var mini by mutableStateOf<Rect?>(null)
        var full by mutableStateOf<Rect?>(null)
        var picture by mutableStateOf<GraphicsLayer?>(null)
    }

    private val places = MorphPart.entries.associateWith { Place() }
    private var cardInRoot by mutableStateOf<Rect?>(null)
    private var overlayInRoot by mutableStateOf(Offset.Zero)
    private var screen by mutableStateOf(Size.Zero)

    /** The full player's own coordinates, before it is moved in any way. */
    private var content: LayoutCoordinates? = null

    /** 0 is the mini player, 1 the full player. */
    val fraction: Float get() = progress()

    /** The mini player's card on this screen. Without one the player comes from the bottom edge. */
    val miniCard: Rect
        get() = cardInRoot?.translate(-overlayInRoot)?.takeIf { it.top > 0f && it.top < screen.height }
            ?: Rect(0f, screen.height, screen.width, screen.height)

    fun mini(part: MorphPart): Rect? = places.getValue(part).mini?.translate(-overlayInRoot)

    fun full(part: MorphPart): Rect? = places.getValue(part).full

    internal fun picture(part: MorphPart): GraphicsLayer? = places.getValue(part).picture

    internal fun setMiniCard(coordinates: LayoutCoordinates) {
        cardInRoot = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
    }

    internal fun setOverlay(position: Offset, size: IntSize) {
        overlayInRoot = position
        screen = size.toSize()
    }

    internal fun setContent(coordinates: LayoutCoordinates) {
        content = coordinates
    }

    internal fun setMini(part: MorphPart, coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) places.getValue(part).mini = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
    }

    internal fun setFull(part: MorphPart, coordinates: LayoutCoordinates) {
        val from = content?.takeIf { it.isAttached } ?: return
        places.getValue(part).full = from.localBoundingBoxOf(coordinates, clipBounds = false)
    }

    internal fun setPicture(part: MorphPart, picture: GraphicsLayer?) {
        places.getValue(part).picture = picture
    }

    /** The player's card. Its top edge moves evenly, so while it is dragged it stays under the finger. */
    fun card(at: Float = fraction): Rect {
        val from = miniCard
        val sides = easeOut(at)
        return Rect(
            lerp(from.left, 0f, sides),
            lerp(from.top, 0f, at),
            lerp(from.right, screen.width, sides),
            lerp(from.bottom, screen.height, sides),
        )
    }

    fun cover(at: Float = fraction): Rect? {
        val to = full(MorphPart.Cover) ?: return null
        return lerp(mini(MorphPart.Cover) ?: return to, to, at)
    }

    /**
     * The first line of the title or artist: its start edge and the height of its middle. The two
     * start beside the cover and end between it and the progress line. They hold their height while
     * the cover rises past them, and then keep to that gap, so nothing lies over the words for long.
     * On a phone held sideways they end beside the cover too, and go straight there.
     */
    fun textAnchor(part: MorphPart, sizes: TextSizes, rtl: Boolean, at: Float = fraction): Offset? {
        val to = full(part) ?: return null
        val end = Offset(if (rtl) to.right else to.left, to.top + sizes.fullLine / 2)
        val from = mini(part) ?: return end
        val start = Offset(if (rtl) from.right else from.left, from.top + sizes.miniLine / 2)
        if (endsBesideCover()) return lerp(start, end, at)
        return Offset(
            lerp(start.x, end.x, smooth(at, 0.05f, 0.7f)),
            lerp(start.y, betweenCoverAndLine(start.y, end.y, sizes.scale(at), at), smooth(at, 0f, 0.3f)),
        )
    }

    /**
     * The progress line on its way, a rectangle with no height. Under the cover in the mini player,
     * it ends beside it on a phone held sideways: then its end at the cover steps aside at once,
     * and stays clear of the cover as that grows.
     */
    fun line(at: Float = fraction): Rect? {
        val to = full(MorphPart.Progress) ?: return null
        val from = mini(MorphPart.Progress) ?: to
        val y = center(MorphPart.Progress, at)?.y ?: return null
        val evenly = Rect(lerp(from.left, to.left, at), y, lerp(from.right, to.right, at), y)
        val cover = cover(at)?.takeIf { endsBesideCover() } ?: return evenly
        val coverEnd = full(MorphPart.Cover) ?: return evenly
        val aside = smooth(at, 0f, 0.2f)
        return if (to.left >= coverEnd.right) {
            evenly.copy(left = lerp(from.left, cover.right + to.left - coverEnd.right, aside))
        } else {
            evenly.copy(right = lerp(from.right, cover.left + to.right - coverEnd.left, aside))
        }
    }

    /** How much wider or narrower the full player's seek bar is on its way than in its place. */
    fun lineStretch(at: Float = fraction): Float {
        val width = full(MorphPart.Progress)?.width ?: return 1f
        return if (at < 1f && width > 0f) (line(at)?.width ?: width) / width else 1f
    }

    /** Beside the cover in both players, the words stay clear of it all the way as it grows. */
    private fun endsBesideCover(): Boolean {
        val cover = full(MorphPart.Cover) ?: return false
        val title = full(MorphPart.Title) ?: return false
        return title.left >= cover.right || title.right <= cover.left
    }

    private fun betweenCoverAndLine(start: Float, end: Float, scale: Float, at: Float): Float {
        val evenly = lerp(start, end, at)
        val coverEnd = full(MorphPart.Cover)?.bottom ?: return evenly
        val lineEnd = full(MorphPart.Progress)?.center?.y ?: return evenly
        val title = full(MorphPart.Title) ?: return evenly
        val artist = full(MorphPart.Artist) ?: return evenly
        val miniTitle = mini(MorphPart.Title) ?: return evenly
        val miniArtist = mini(MorphPart.Artist) ?: return evenly
        val gap = lineEnd - coverEnd
        if (gap <= 0f) return evenly
        // The words move as one block, which keeps its share of the gap; inside it they spread out.
        val middleEnd = (title.top + artist.bottom) / 2
        val middle = lerp(cover(at)?.bottom ?: return evenly, center(MorphPart.Progress, at)?.y ?: return evenly, (middleEnd - coverEnd) / gap)
        val fromMiddle = start - (miniTitle.top + miniArtist.bottom) / 2
        return middle + lerp(fromMiddle, (end - middleEnd) * scale, smooth(at, 0f, 0.3f))
    }

    /** The middle of a button, or of the progress line, on its way. */
    fun center(part: MorphPart, at: Float = fraction): Offset? {
        val to = full(part)?.center ?: return null
        val from = mini(part)?.center ?: return to
        val straight = lerp(from, to, at)
        // The line starts slowly, to leave the words room as they come in between it and the cover.
        return if (part == MorphPart.Progress) straight.copy(y = lerp(from.y, to.y, smooth(at, 0f, 1f))) else straight
    }
}

/** 0 before [from], 1 after [to], and a soft start and end in between. */
internal fun smooth(at: Float, from: Float, to: Float): Float {
    val t = ((at - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

/** The mini player's parts dissolve into their counterparts between these points, already in step with them. */
internal fun arriving(at: Float): Float = smooth(at, 0.08f, 0.4f)
internal fun leaving(at: Float): Float = 1f - smooth(at, 0.22f, 0.5f)

/** Words, and the line, are the same in both, so they trade places quicker: two at once look blurred. */
internal fun arrivingSame(at: Float): Float = smooth(at, 0.12f, 0.26f)
internal fun leavingSame(at: Float): Float = 1f - smooth(at, 0.18f, 0.3f)

/** Marks this as [part] of the mini player: notes where it is, and keeps the picture of it. */
@Composable
internal fun Modifier.miniPart(morph: PlayerMorph, part: MorphPart): Modifier {
    val picture = rememberGraphicsLayer()
    DisposableEffect(morph, picture) {
        morph.setPicture(part, picture)
        onDispose { if (morph.picture(part) === picture) morph.setPicture(part, null) }
    }
    return this
        .onGloballyPositioned { morph.setMini(part, it) }
        .drawWithContent {
            picture.record { this@drawWithContent.drawContent() }
            drawLayer(picture)
        }
}

/** Marks this as [part] of the full player, moved there by [move]. */
internal fun Modifier.fullPart(morph: PlayerMorph, part: MorphPart, move: GraphicsLayerScope.() -> Unit = {}): Modifier =
    onGloballyPositioned { morph.setFull(part, it) }.graphicsLayer(move)

/** The box that the full player's places are measured in. */
internal fun Modifier.morphContent(morph: PlayerMorph): Modifier = onPlaced { morph.setContent(it) }

/** The picture of a part of the mini player, at its size there and moved by [move] from the top left corner. */
@Composable
internal fun MiniPicture(morph: PlayerMorph, part: MorphPart, move: GraphicsLayerScope.() -> Unit) {
    Spacer(
        Modifier
            .layout { measurable, _ ->
                val size = morph.mini(part)?.size ?: Size.Zero
                val placeable = measurable.measure(Constraints.fixed(size.width.roundToInt(), size.height.roundToInt()))
                // Takes no room, so a wide picture isn't squeezed or centred by its parent.
                layout(0, 0) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                move()
            }
            .drawBehind { morph.picture(part)?.let { drawLayer(it) } },
    )
}

/** Moves the cover's box, laid out in its full place, to where the cover is now. */
internal fun GraphicsLayerScope.moveCover(morph: PlayerMorph) {
    val at = morph.fraction
    if (at >= 1f) return
    val full = morph.full(MorphPart.Cover) ?: return
    val now = morph.cover(at) ?: return
    if (full.height <= 0f) return
    // By height: a video is wider than the small square it comes from, and is cropped to it.
    val scale = now.height / full.height
    scaleX = scale
    scaleY = scale
    translationX = now.center.x - full.center.x
    translationY = now.center.y - full.center.y
}

/** The cover's edge on its way: the small cover's corners at first, and its square cut from a wide video. */
internal fun GraphicsLayerScope.clipCover(morph: PlayerMorph, miniCorner: Float, fullCorner: Float) {
    val at = morph.fraction
    val now = if (at < 1f) morph.cover(at) else null
    if (now == null || now.height <= 0f || size.height <= 0f) return
    val scale = now.height / size.height
    val width = (now.width / scale).coerceAtMost(size.width)
    clip = true
    shape = RoundedRectShape(
        Rect(Offset((size.width - width) / 2, 0f), Size(width, size.height)),
        lerp(miniCorner, fullCorner, at) / scale,
    )
}

/** The small cover's picture over the big one, so the first steps look just like the mini player. */
internal fun GraphicsLayerScope.moveCoverPicture(morph: PlayerMorph) {
    val at = morph.fraction
    val now = morph.cover(at)
    val mini = morph.mini(MorphPart.Cover)
    if (now == null || mini == null || mini.height <= 0f) {
        alpha = 0f
        return
    }
    val scale = now.height / mini.height
    scaleX = scale
    scaleY = scale
    translationX = now.center.x - mini.width * scale / 2
    translationY = now.top
    alpha = 1f - smooth(at, 0f, 0.3f)
}

/** Sizes of the same line of text in the mini player and in the full player. */
internal class TextSizes(val miniFont: Float, val miniLine: Float, val fullFont: Float, val fullLine: Float) {
    /** How large the full player's text is on its way, starting out at the mini player's size. */
    fun scale(at: Float): Float = lerp(miniFont / fullFont, 1f, at)
}

/** Moves the full player's [part] text along its way, at the mini player's text size to begin with. */
internal fun GraphicsLayerScope.moveText(morph: PlayerMorph, part: MorphPart, sizes: TextSizes, rtl: Boolean) {
    val at = morph.fraction
    if (at >= 1f) return
    val full = morph.full(part) ?: return
    val anchor = morph.textAnchor(part, sizes, rtl, at) ?: return
    val scale = sizes.scale(at)
    // Grows from the start of its first line, which is what stays in step with the small text.
    transformOrigin = TransformOrigin(if (rtl) 1f else 0f, if (size.height > 0f) sizes.fullLine / 2 / size.height else 0f)
    scaleX = scale
    scaleY = scale
    translationX = anchor.x - (if (rtl) full.right else full.left)
    translationY = anchor.y - full.top - sizes.fullLine / 2
    alpha = arrivingSame(at)
}

/** Moves the picture of the mini player's [part] text along the same way, growing at the same rate. */
internal fun GraphicsLayerScope.moveTextPicture(morph: PlayerMorph, part: MorphPart, sizes: TextSizes, rtl: Boolean) {
    val at = morph.fraction
    val mini = morph.mini(part)
    val anchor = morph.textAnchor(part, sizes, rtl, at)
    if (anchor == null || mini == null) {
        alpha = 0f
        return
    }
    val scale = sizes.scale(at) * sizes.fullFont / sizes.miniFont
    scaleX = scale
    scaleY = scale
    translationX = if (rtl) anchor.x - mini.width * scale else anchor.x
    translationY = anchor.y - sizes.miniLine / 2 * scale
    alpha = leavingSame(at)
}

/** Moves a full player's button along its way, its icon at the mini player's size to begin with. */
internal fun GraphicsLayerScope.moveButton(morph: PlayerMorph, part: MorphPart, iconRatio: Float) {
    val at = morph.fraction
    if (at >= 1f) return
    val full = morph.full(part)?.center ?: return
    val now = morph.center(part, at) ?: return
    val scale = lerp(iconRatio, 1f, at)
    scaleX = scale
    scaleY = scale
    translationX = now.x - full.x
    translationY = now.y - full.y
    alpha = arriving(at)
}

internal fun GraphicsLayerScope.moveButtonPicture(morph: PlayerMorph, part: MorphPart, iconRatio: Float) {
    val at = morph.fraction
    val mini = morph.mini(part)
    val now = morph.center(part, at)
    if (mini == null || now == null) {
        alpha = 0f
        return
    }
    val scale = lerp(iconRatio, 1f, at) / iconRatio
    scaleX = scale
    scaleY = scale
    translationX = now.x - mini.width * scale / 2
    translationY = now.y - mini.height * scale / 2
    alpha = leaving(at)
}

/** Moves the seek bar from the mini player's progress line, whose length it has to begin with. */
internal fun GraphicsLayerScope.moveSeekBar(morph: PlayerMorph) {
    val at = morph.fraction
    if (at >= 1f) return
    val full = morph.full(MorphPart.Progress) ?: return
    val now = morph.line(at) ?: return
    scaleX = morph.lineStretch(at)
    translationX = now.center.x - full.center.x
    translationY = now.top - full.center.y
    alpha = arrivingSame(at)
}

internal fun GraphicsLayerScope.moveSeekBarPicture(morph: PlayerMorph) {
    val at = morph.fraction
    val mini = morph.mini(MorphPart.Progress)
    val now = morph.line(at)
    if (mini == null || now == null || mini.width <= 0f) {
        alpha = 0f
        return
    }
    scaleX = now.width / mini.width
    scaleY = lerp(1f, 2f, at)
    translationX = now.left
    translationY = now.top - mini.height * scaleY / 2
    alpha = leavingSame(at)
}

/** What only the full player has, at its top: it comes down with the card's top edge. */
internal fun GraphicsLayerScope.revealWithTop(morph: PlayerMorph) {
    val at = morph.fraction
    if (at >= 1f) return
    translationY = morph.card(at).top
    alpha = smooth(at, 0.5f, 0.95f)
}

/** What only the full player has beside [part]: it moves up and down with it. */
internal fun GraphicsLayerScope.revealBeside(morph: PlayerMorph, part: MorphPart) {
    val at = morph.fraction
    if (at >= 1f) return
    val full = morph.full(part)?.center
    val now = morph.center(part, at)
    if (full != null && now != null) translationY = (now.y - full.y) * 0.5f
    alpha = smooth(at, 0.55f, 0.95f)
}

/** What only the full player has, at its bottom: it rises a little into place. */
internal fun GraphicsLayerScope.revealFromBottom(morph: PlayerMorph) {
    val at = morph.fraction
    if (at >= 1f) return
    translationY = (1f - at) * 48.dp.toPx()
    alpha = smooth(at, 0.4f, 0.85f)
}

/** The player's card, a rounded part of the whole screen. Touches outside it go to the page. */
internal fun GraphicsLayerScope.clipCard(morph: PlayerMorph) {
    val at = morph.fraction
    if (at >= 1f) return
    if (at <= 0f) {
        // Kept ready, but out of sight and out of reach.
        alpha = 0f
        translationY = size.height * 2
        return
    }
    clip = true
    shape = RoundedRectShape(morph.card(at), cardCorner(at))
}

/** Stays round nearly all the way, so it reads as a card until it fills the screen. */
internal fun Density.cardCorner(at: Float): Float =
    max(0f, FrequencyDimens.DockCornerRadius.toPx() * (1f - smooth(at, 0.7f, 1f)))

private data class RoundedRectShape(val rect: Rect, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(corner)))
}
