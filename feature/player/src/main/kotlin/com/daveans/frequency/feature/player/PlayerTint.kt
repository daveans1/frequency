package com.daveans.frequency.feature.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.rememberReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The player background: a soft tint of the cover, worked out once per song on a background
 * thread from a 64 px copy. Lightness is clamped (very light in light mode, very dark in dark
 * mode) so text on it always passes contrast, whatever the cover.
 */
@Composable
fun rememberPlayerTint(coverUrl: String?, enabled: Boolean): State<Color> {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    var target by remember { mutableStateOf(colors.playerBackground) }
    LaunchedEffect(coverUrl, enabled, colors.isDark) {
        if (!enabled || coverUrl == null) {
            target = colors.background
            return@LaunchedEffect
        }
        val swatch = withContext(Dispatchers.Default) {
            val request = ImageRequest.Builder(context).data(coverUrl).size(64).allowHardware(false).build()
            val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
            result?.image?.toBitmap()?.let { Palette.from(it).maximumColorCount(8).generate() }
                ?.let { it.vibrantSwatch ?: it.dominantSwatch }?.rgb
        }
        target = if (swatch == null) colors.playerBackground else clampTint(swatch, colors.isDark)
    }
    val reduceMotion = rememberReduceMotion()
    return animateColorAsState(
        targetValue = target,
        animationSpec = if (reduceMotion) snap() else tween(400),
        label = "playerTint",
    )
}

internal fun clampTint(rgb: Int, dark: Boolean): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rgb, hsl)
    hsl[1] = hsl[1].coerceAtMost(if (dark) 0.35f else 0.45f)
    hsl[2] = if (dark) 0.09f else 0.94f
    return Color(ColorUtils.HSLToColor(hsl))
}

