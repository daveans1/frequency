package com.daveans.frequency.widget

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.action.actionStartService
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import androidx.media3.common.util.UnstableApi
import com.daveans.frequency.MainActivity
import com.daveans.frequency.core.player.PlaybackService

/**
 * The widgets' colours: the Tide colour style (navy ink, off-white, deep navy at night, cyan
 * play button), following the phone's light or dark setting. The same tokens as docs/DESIGN.md.
 */
internal object WidgetColors {
    val background = ColorProvider(day = Color(0xFFF5F7FA), night = Color(0xFF0D1321))
    val surface = ColorProvider(day = Color(0xFFE9EDF3), night = Color(0xFF182033))
    val text = ColorProvider(day = Color(0xFF141B2D), night = Color(0xFFEDF1F7))
    val textSecondary = ColorProvider(day = Color(0xFF5E6678), night = Color(0xFF97A0B3))
    val accent = ColorProvider(day = Color(0xFF1EC3F5), night = Color(0xFF1EC3F5))
    val onAccent = ColorProvider(day = Color(0xFF10182D), night = Color(0xFF0D1321))
}

/** A command for the player service; a widget tap may start it even when the app is closed. */
@OptIn(UnstableApi::class)
internal fun playerAction(context: Context, action: String): Action =
    actionStartService(Intent(context, PlaybackService::class.java).setAction(action), isForegroundService = true)

internal fun openAppAction(context: Context): Action =
    actionStartActivity(
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )

/** A round icon button at least 48 dp across; [filled] draws it as a solid circle (play / pause). */
@Composable
internal fun WidgetIconButton(
    icon: Int,
    label: String,
    onClick: Action,
    filled: Boolean = false,
    size: Dp = 48.dp,
) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .then(if (filled) GlanceModifier.background(WidgetColors.accent) else GlanceModifier)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = label,
            modifier = GlanceModifier.size(if (filled) 26.dp else 24.dp),
            colorFilter = ColorFilter.tint(if (filled) WidgetColors.onAccent else WidgetColors.text),
        )
    }
}
