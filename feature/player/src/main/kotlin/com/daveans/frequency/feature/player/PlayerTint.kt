package com.daveans.frequency.feature.player

import android.graphics.Bitmap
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
import com.daveans.frequency.core.design.component.AuraColors
import com.daveans.frequency.core.design.theme.BrandColors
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


/**
 * The colours for the dock's aura, picked from the cover once per song on a background thread:
 * up to three of its liveliest swatches, each brought to a saturation and lightness that glows
 * on the theme (deeper on white, brighter on black). Covers with no colour to speak of, and a
 * cover that can't be read, fall back to the brand's cyan and green.
 */
@Composable
fun rememberAuraColors(coverUrl: String?): AuraColors? {
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    var aura by remember { mutableStateOf<AuraColors?>(null) }
    LaunchedEffect(coverUrl, colors.isDark) {
        if (coverUrl == null) {
            aura = null
            return@LaunchedEffect
        }
        val swatches = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context).data(coverUrl).size(64).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                result?.image?.toBitmap()?.let(::coverSwatches)
            }.getOrNull().orEmpty()
        }
        aura = AuraColors(auraPalette(swatches, colors.isDark))
    }
    return aura
}

/**
 * One colour from the cover for the Cover colour style's accent, picked once per song on a
 * background thread, or null when there is no cover or it can't be read. Greys are passed on
 * as they are; the theme keeps its own accent for them (see `withCoverAccent`).
 */
@Composable
fun rememberCoverAccentSeed(coverUrl: String?): Color? {
    val context = LocalContext.current
    var seed by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(coverUrl) {
        if (coverUrl == null) {
            seed = null
            return@LaunchedEffect
        }
        seed = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context).data(coverUrl).size(64).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                result?.image?.toBitmap()?.let(::coverSwatches)?.firstOrNull()?.let { Color(it) }
            }.getOrNull()
        }
    }
    return seed
}

/** A cover's liveliest swatches, as ARGB ints, best first. Call off the main thread. */
fun coverSwatches(bitmap: Bitmap): List<Int> {
    val p = Palette.from(bitmap).maximumColorCount(12).generate()
    return listOfNotNull(p.vibrantSwatch, p.lightVibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, p.dominantSwatch)
        .map { it.rgb }
}

/** Lively, theme-ready aura colours from a cover's swatches (as ARGB ints). Also used by the widget. */
fun auraPalette(swatches: List<Int>, dark: Boolean): List<Color> {
    val lively = swatches.mapNotNull { rgb ->
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(rgb, hsl)
        // Greys make a dull ring; leave them out.
        if (hsl[1] < 0.18f) return@mapNotNull null
        hsl[1] = hsl[1].coerceIn(0.55f, 0.9f)
        hsl[2] = if (dark) 0.64f else 0.52f
        Color(ColorUtils.HSLToColor(hsl))
    }.distinctBy { (it.red * 8).toInt() * 100 + (it.green * 8).toInt() * 10 + (it.blue * 8).toInt() }
    return lively.take(3).ifEmpty { listOf(BrandColors.Cyan, BrandColors.Green) }
}
