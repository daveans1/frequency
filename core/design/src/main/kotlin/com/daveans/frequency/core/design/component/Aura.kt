package com.daveans.frequency.core.design.component

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.rememberReduceMotion

/**
 * The colours of the "aura": the slow glow that runs around the dock while a song plays. Taken
 * from the cover (see the player feature), so each song brings its own colour.
 */
@Immutable
data class AuraColors(val colors: List<Color>) {
    init {
        require(colors.isNotEmpty())
    }
}

/**
 * Draws the aura around a rounded shape: a thin edge of light in the cover's colours that turns
 * once every [turnMillis], with a softer, wider halo just outside it that slowly breathes.
 *
 * It fades in when [active] turns on and out when it turns off (a pause), and stops animating
 * entirely while off, so nothing runs when no music plays. Everything happens in the draw phase:
 * the animation redraws the edge only and never recomposes or re-lays out the dock. With
 * animations off in the system settings it holds still at its resting glow.
 */
fun Modifier.aura(
    colors: AuraColors?,
    active: Boolean,
    cornerRadius: Dp,
    strokeWidth: Dp = 1.5.dp,
    haloWidth: Dp = 10.dp,
    turnMillis: Int = 14_000,
): Modifier = composed {
    val shown by animateFloatAsState(
        targetValue = if (active && colors != null) 1f else 0f,
        animationSpec = tween(if (active) 900 else 600),
        label = "auraShown",
    )
    // Keep the last colours while fading out, so the glow doesn't vanish before its fade ends.
    val lastColors = remember { arrayOfNulls<AuraColors>(1) }
    if (colors != null) lastColors[0] = colors
    val palette = lastColors[0] ?: return@composed this
    if (shown == 0f) return@composed this

    val reduceMotion = rememberReduceMotion()
    // Keeps turning through the fade-out after a pause, so the glow settles rather than jumps.
    // Once fully faded this whole block leaves composition and the animation stops.
    val animate = !reduceMotion
    val angle: State<Float>
    val breath: State<Float>
    if (animate) {
        val transition = rememberInfiniteTransition(label = "aura")
        angle = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(turnMillis, easing = LinearEasing)),
            label = "auraAngle",
        )
        breath = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(BREATH_MILLIS), RepeatMode.Reverse),
            label = "auraBreath",
        )
    } else {
        angle = remember { mutableFloatStateOf(0f) }
        breath = remember { mutableFloatStateOf(0.5f) }
    }

    // A loop of the colours, faded to clear in between, so the light reads as a few soft
    // streaks running around the edge rather than a solid rainbow ring.
    val stops = remember(palette) {
        val c = palette.colors.take(3)
        buildList {
            c.forEach { color ->
                add(color.copy(alpha = 0f))
                add(color)
            }
            add(c.first().copy(alpha = 0f))
        }
    }

    drawWithCache {
        val radius = cornerRadius.toPx()
        val stroke = strokeWidth.toPx()
        val halo = haloWidth.toPx()
        val cx = size.width / 2
        val cy = size.height / 2
        // The shape stays put and only the gradient turns, through the shader's own matrix.
        val shader = SweepGradient(cx, cy, stops.map { it.toArgb() }.toIntArray(), null)
        val brush = ShaderBrush(shader)
        val matrix = Matrix()
        // The halo goes behind the content and the edge on top of it, so an opaque background
        // or a cover image doesn't hide the edge.
        onDrawWithContent {
            matrix.setRotate(angle.value, cx, cy)
            shader.setLocalMatrix(matrix)
            val alpha = shown * (0.75f + 0.25f * breath.value)
            // The halo: a few widening, fainter rings outside the edge stand in for a blur,
            // which costs far more and needs Android 12.
            for (i in 3 downTo 1) {
                val spread = halo * i / 3f
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(-spread / 2, -spread / 2),
                    size = Size(size.width + spread, size.height + spread),
                    cornerRadius = CornerRadius(radius + spread / 2),
                    style = Stroke(width = spread),
                    alpha = alpha * HALO_ALPHA * (0.5f + 0.5f * breath.value) / i,
                )
            }
            drawContent()
            drawRoundRect(
                brush = brush,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(radius - stroke / 2),
                style = Stroke(width = stroke),
                alpha = alpha,
            )
        }
    }
}

private const val BREATH_MILLIS = 3_600
private const val HALO_ALPHA = 0.45f
