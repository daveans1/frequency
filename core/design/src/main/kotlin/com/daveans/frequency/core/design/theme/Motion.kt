package com.daveans.frequency.core.design.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Motion tokens from docs/DESIGN.md › Motion and gestures. Compose already scales durations by
 * the phone's animator setting; [rememberReduceMotion] covers the rest (looping and decorative
 * motion that should stop entirely).
 */
object FrequencyMotion {
    const val SHORT = 150
    const val MEDIUM = 220
    const val LONG = 320

    /** Closing a page: a little quicker than opening it. */
    const val CLOSE = 260

    val Standard: Easing = FastOutSlowInEasing
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** How far a page travels when it opens or closes. */
    val PageShift = 24.dp

    fun <T> short(): TweenSpec<T> = tween(SHORT, easing = Standard)
    fun <T> enter(duration: Int = MEDIUM): TweenSpec<T> = tween(duration, easing = EmphasizedDecelerate)
    fun <T> exit(duration: Int = MEDIUM): TweenSpec<T> = tween(duration, easing = EmphasizedAccelerate)
}

/** True when the phone's "Remove animations" setting is on. Updates live if it changes. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var reduce by remember { mutableStateOf(readAnimatorScale(resolver) == 0f) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduce = readAnimatorScale(resolver) == 0f
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduce
}

private fun readAnimatorScale(resolver: android.content.ContentResolver): Float =
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
