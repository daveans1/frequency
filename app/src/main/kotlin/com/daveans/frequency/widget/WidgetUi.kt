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
 * The widgets' colours: the app's Stack look (black, white and album art), following the phone's
 * light or dark setting. The same tokens as docs/DESIGN.md.
 */
internal object WidgetColors {
    val background = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF0B0B0B))
    val surface = ColorProvider(day = Color(0xFFF2F2F2), night = Color(0xFF1A1A1A))
    val text = ColorProvider(day = Color(0xFF0A0A0A), night = Color(0xFFF5F5F5))
    val textSecondary = ColorProvider(day = Color(0xFF6B6B6B), night = Color(0xFFA3A3A3))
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
            .then(if (filled) GlanceModifier.background(WidgetColors.text) else GlanceModifier)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = label,
            modifier = GlanceModifier.size(if (filled) 26.dp else 24.dp),
            colorFilter = ColorFilter.tint(if (filled) WidgetColors.background else WidgetColors.text),
        )
    }
}
