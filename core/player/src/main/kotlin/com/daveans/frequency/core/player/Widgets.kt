package com.daveans.frequency.core.player

import com.daveans.frequency.core.model.Song

/**
 * What the home screen widgets show: the song, whether it plays, and whether it's liked. The
 * player service hands one over each time any of these change, never on a timer.
 */
data class NowPlaying(
    val song: Song?,
    val playing: Boolean,
    val liked: Boolean,
)

/** The music a Quick play tile starts, always shuffled. */
enum class QuickPlay { Liked, Downloads, DailyMix, LastPlayed }

/**
 * Intent actions a widget sends to [PlaybackService]. Widget taps may start the service even when
 * the app is closed, which Android allows for a tap on a widget.
 */
object WidgetCommands {
    const val ACTION_TOGGLE = "com.daveans.frequency.widget.TOGGLE"
    const val ACTION_NEXT = "com.daveans.frequency.widget.NEXT"
    const val ACTION_PREVIOUS = "com.daveans.frequency.widget.PREVIOUS"
    const val ACTION_LIKE = "com.daveans.frequency.widget.LIKE"
    private const val QUICK_PLAY_PREFIX = "com.daveans.frequency.widget.PLAY_"

    fun quickPlayAction(kind: QuickPlay) = QUICK_PLAY_PREFIX + kind.name

    internal fun quickPlayOf(action: String): QuickPlay? =
        if (action.startsWith(QUICK_PLAY_PREFIX)) QuickPlay.entries.firstOrNull { it.name == action.removePrefix(QUICK_PLAY_PREFIX) } else null

    internal fun isWidgetAction(action: String?) = action != null && action.startsWith("com.daveans.frequency.widget.")
}
