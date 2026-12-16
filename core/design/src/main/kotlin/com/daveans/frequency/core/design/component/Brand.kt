package com.daveans.frequency.core.design.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.R
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.delay

/**
 * The logo on its navy tile. It reads the same in light and dark. Inside a [RefreshBox], pulling
 * down lifts this mark out of its place as the loading animation.
 */
@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Image(
        painter = painterResource(R.drawable.brand_mark),
        contentDescription = null,
        modifier = modifier.then(pullableLogo()).size(size),
    )
}

/**
 * Mark plus the "frequency" wordmark, shown at the top of Home.
 *
 * While [loading], a band in the logo's colours flows through the wordmark, so the wait for Home
 * reads as Frequency starting up. When loading ends, the band finishes its pass, and if the music
 * came in ([loaded]) the mark gives one beat. All of it is drawn in the draw phase only, so
 * nothing is recomposed or measured again each frame; with "Remove animations" on, it stays still.
 */
@Composable
fun BrandLockup(modifier: Modifier = Modifier, loading: Boolean = false, loaded: Boolean = false) {
    val reduceMotion = rememberReduceMotion()
    val currentLoaded by rememberUpdatedState(loaded)

    // The beat: when the music comes in, the mark grows a little and settles.
    val beat = remember { Animatable(1f) }
    var wasLoading by remember { mutableStateOf(loading) }
    LaunchedEffect(loading) {
        if (wasLoading && !loading && currentLoaded && !reduceMotion) {
            delay(BEAT_DELAY_MS)
            beat.animateTo(BEAT_SCALE, tween(BEAT_UP_MS, easing = FrequencyMotion.EmphasizedDecelerate))
            beat.animateTo(1f, tween(BEAT_DOWN_MS, easing = FrequencyMotion.Standard))
        }
        wasLoading = loading
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BrandMark(
            size = 36.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = beat.value
                scaleY = beat.value
            },
        )
        Text(
            text = "frequency",
            style = FrequencyTheme.type.wordmark,
            color = FrequencyTheme.colors.text,
            modifier = pullTitleSlide().then(brandFlow(loading)),
        )
    }
}

/**
 * The loading flow for a title (Home's wordmark, Search's and Library's titles): while [loading],
 * a band in the logo's colours flows through the letters, one pass every 1.6 s. When loading
 * ends, the band finishes its pass; it also stops after 15 s, so a page that never loads doesn't
 * keep it running. Drawn in the draw phase only; with "Remove animations" on, nothing moves.
 * Put it on the text itself, so the band crosses the letters and not empty space.
 */
@Composable
fun brandFlow(loading: Boolean): Modifier {
    val reduceMotion = rememberReduceMotion()
    // 0 to 1 is one pass of the band from before the first letter to after the last.
    val sweep = remember { Animatable(0f) }
    var showBand by remember { mutableStateOf(false) }
    LaunchedEffect(loading, reduceMotion) {
        if (loading && !reduceMotion) {
            showBand = true
            val started = System.currentTimeMillis()
            while (System.currentTimeMillis() - started < FLOW_MAX_MS) {
                sweep.snapTo(0f)
                sweep.animateTo(1f, tween(FLOW_PASS_MS, easing = LinearEasing))
            }
            showBand = false
        } else if (showBand) {
            val left = ((1f - sweep.value) * FLOW_PASS_MS).toInt()
            if (left > 0) sweep.animateTo(1f, tween(left, easing = LinearEasing))
            showBand = false
        }
    }

    val dark = FrequencyTheme.colors.isDark
    // On the light page the band uses deep versions of the brand colours so the letters stay readable.
    val bandStart = if (dark) BrandColors.Cyan else BrandColors.DeepCyan
    val bandEnd = if (dark) BrandColors.Green else DeepGreen

    return Modifier
        // Its own layer while the band shows, so the band tints only the letters.
        .graphicsLayer {
            compositingStrategy = if (showBand) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        }
        .drawWithContent {
            drawContent()
            if (!showBand) return@drawWithContent
            val band = size.width * BAND_WIDTH
            val left = -band + (size.width + band) * sweep.value
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.3f to bandStart,
                    0.7f to bandEnd,
                    1f to Color.Transparent,
                    startX = left,
                    endX = left + band,
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}

/** The logo's green, deepened to pass 4.5:1 as text on the light page. */
private val DeepGreen = Color(0xFF0B7F5C)

private const val FLOW_PASS_MS = 1600
private const val FLOW_MAX_MS = 15_000L
/** The band's width, as a share of the wordmark's. */
private const val BAND_WIDTH = 0.6f

private const val BEAT_DELAY_MS = 120L
private const val BEAT_SCALE = 1.08f
private const val BEAT_UP_MS = 90
private const val BEAT_DOWN_MS = 130
