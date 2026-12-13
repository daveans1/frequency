package com.daveans.frequency.core.design.component

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/**
 * The app's own messages at the bottom of the screen, in two shapes:
 *
 * - A plain confirmation ("Added to queue") is a small centred pill. It stays about two seconds
 *   and never takes a tap, so whatever is underneath it still works.
 * - A message with an action (Undo, Update) is a card built like the dock: the dock colour (white
 *   with a hairline edge and a soft shadow in light mode, raised grey in dark mode), the message
 *   in Inter Tight and the action in the brand accent. It can be swiped away sideways or down,
 *   and with [dismissMessageOnTapElsewhere] a tap anywhere else closes it while that tap still
 *   reaches what it landed on.
 */
@Composable
fun FrequencySnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    area: MessageArea? = null,
) {
    SnackbarHost(hostState, modifier) { data ->
        if (data.visuals.actionLabel == null) {
            FrequencyMessagePill(data)
        } else {
            if (area != null) {
                // The card's clock starts when it appears, so the tap that caused it can't close it.
                DisposableEffect(data) {
                    area.cardData = data
                    area.shownAtMs = SystemClock.uptimeMillis()
                    onDispose { if (area.cardData === data) area.cardData = null }
                }
            }
            FrequencySnackbar(
                data,
                Modifier.onGloballyPositioned { area?.card = it },
            )
        }
    }
}

/** A plain confirmation: a small pill with no pointer handling, so taps go to what's beneath. */
@Composable
fun FrequencyMessagePill(data: SnackbarData, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val shape = FrequencyShapes.Pill
    Text(
        data.visuals.message,
        style = FrequencyTheme.type.label,
        color = colors.onDock,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier
            .widthIn(max = 320.dp)
            .shadow(
                elevation = if (colors.isDark) 4.dp else 8.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.16f),
            )
            .clip(shape)
            .background(colors.dock)
            .border(1.dp, colors.dockEdge, shape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

/** The card for a message with an action. Swipe it sideways or down to put it away. */
@Composable
fun FrequencySnackbar(data: SnackbarData, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val type = FrequencyTheme.type
    val shape = FrequencyShapes.Card
    val scope = rememberCoroutineScope()
    val offset = remember(data) { Animatable(Offset.Zero, Offset.VectorConverter) }
    Row(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationX = offset.value.x
                translationY = offset.value.y
                val travel = max(abs(offset.value.x) / size.width.coerceAtLeast(1f), offset.value.y / size.height.coerceAtLeast(1f) / 2f)
                alpha = (1f - travel).coerceIn(0.2f, 1f)
            }
            .pointerInput(data) {
                var drag = Offset.Zero
                detectDragGestures(
                    onDragStart = { drag = offset.value },
                    onDragEnd = {
                        scope.launch {
                            val sideways = abs(drag.x) > size.width * 0.3f
                            val down = drag.y > size.height * 0.6f
                            if (sideways || down) {
                                val target = if (sideways) {
                                    Offset(sign(drag.x) * size.width.toFloat(), drag.y)
                                } else {
                                    Offset(drag.x, size.height * 2f)
                                }
                                offset.animateTo(target, tween(140))
                                data.dismiss()
                            } else {
                                offset.animateTo(Offset.Zero, spring())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(Offset.Zero, spring()) } },
                ) { change, amount ->
                    change.consume()
                    drag = Offset(drag.x + amount.x, (drag.y + amount.y).coerceAtLeast(0f))
                    scope.launch { offset.snapTo(drag) }
                }
            }
            .shadow(
                elevation = if (colors.isDark) 6.dp else 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.18f),
            )
            .clip(shape)
            .background(colors.dock)
            .border(1.dp, colors.dockEdge, shape)
            .heightIn(min = 52.dp)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            style = type.body,
            color = colors.onDock,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
                .padding(end = 8.dp),
        )
        data.visuals.actionLabel?.let { label ->
            Text(
                label,
                style = type.label.copy(fontWeight = FontWeight.Bold),
                color = colors.accentStrong,
                modifier = Modifier
                    .clip(FrequencyShapes.Pill)
                    .clickable(role = Role.Button, onClick = data::performAction)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

/** Where the action card sits on screen, so a tap elsewhere can close it. */
@Stable
class MessageArea {
    internal var card: LayoutCoordinates? = null
    internal var root: LayoutCoordinates? = null

    /** The message the card on screen shows, and when it appeared (uptime). */
    internal var cardData: SnackbarData? = null
    internal var shownAtMs: Long = 0L
}

/** How long a new Undo card ignores taps elsewhere, so the tap that made it can't close it. */
private const val TAP_ELSEWHERE_GRACE_MS = 600L

@Composable
fun rememberMessageArea(): MessageArea = remember { MessageArea() }

/**
 * Put on the screen (or sheet) that holds the message host: a tap outside the action card closes
 * an Undo message straight away, and the tap still goes through to what it landed on. Banners
 * that offer their own close (an update, a crash report) wait to be swiped away instead.
 */
fun Modifier.dismissMessageOnTapElsewhere(hostState: SnackbarHostState, area: MessageArea): Modifier =
    this
        .onGloballyPositioned { area.root = it }
        .pointerInput(hostState, area) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val data = hostState.currentSnackbarData ?: return@awaitEachGesture
                if (data.visuals.actionLabel == null || data.visuals.withDismissAction) return@awaitEachGesture
                // Only a card that is on screen now, and has been for a moment: a press that was
                // already under way when it appeared (the Clear tap, the swipe that cleared the
                // queue) must not close it.
                if (area.cardData !== data) return@awaitEachGesture
                if (down.uptimeMillis - area.shownAtMs < TAP_ELSEWHERE_GRACE_MS) return@awaitEachGesture
                val card = area.card?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val from = area.root?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val inWindow = from.localToWindow(down.position)
                if (!card.boundsInWindow().contains(inWindow)) data.dismiss()
            }
        }

/**
 * Shows one message at a time in a [FrequencySnackbarHost]: a new message replaces the one on
 * screen. A plain message goes after [plainMs]; one with an action stays [windowMs] so there's
 * time to press Undo. Sheets keep their own, because a bottom sheet covers the app's main bar.
 */
@Stable
class FrequencyMessages internal constructor(
    val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val windowMs: Long,
    private val plainMs: Long,
) {
    val area = MessageArea()
    private var job: Job? = null

    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        job?.cancel()
        hostState.currentSnackbarData?.dismiss()
        val label = actionLabel.takeIf { onAction != null }
        job = scope.launch {
            val timeout = launch {
                delay(if (label != null) windowMs else plainMs)
                hostState.currentSnackbarData?.dismiss()
            }
            val result = hostState.showSnackbar(
                message = message,
                actionLabel = label,
                duration = SnackbarDuration.Indefinite,
            )
            timeout.cancel()
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

@Composable
fun rememberFrequencyMessages(windowMs: Long = 5_000L, plainMs: Long = 2_000L): FrequencyMessages {
    val scope = rememberCoroutineScope()
    return remember(scope) { FrequencyMessages(SnackbarHostState(), scope, windowMs, plainMs) }
}
