package com.daveans.frequency.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.daveans.frequency.FrequencyApplication
import com.daveans.frequency.R
import com.daveans.frequency.core.player.WidgetCommands
import java.io.File

/**
 * Now playing: the song, play / pause and skip, and like on the large size. It shows what the
 * player last reported (see [WidgetUpdater]) and has no refresh timer of its own.
 */
class NowPlayingWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content() }
    }

    @Composable
    private fun Content() {
        val context = LocalContext.current
        val prefs = currentState<Preferences>()
        val state = State(
            title = prefs[TITLE],
            artist = prefs[ARTIST].orEmpty(),
            playing = prefs[PLAYING] ?: false,
            liked = prefs[LIKED] ?: false,
            coverPath = prefs[COVER_PATH],
            coverKey = prefs[COVER_KEY],
        )
        val size = LocalSize.current
        val glowPath = prefs[GLOW_PATH]
        val glow = remember(glowPath) {
            glowPath?.takeIf { it.isNotEmpty() && File(it).exists() }?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
        }
        // While a song plays, a 2 dp edge of the cover-coloured glow shows around the card.
        Box(modifier = GlanceModifier.fillMaxSize().cornerRadius(20.dp)) {
            if (glow != null) {
                Image(
                    provider = ImageProvider(glow),
                    contentDescription = null,
                    modifier = GlanceModifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds,
                )
            }
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(if (glow != null) GLOW_EDGE else 0.dp),
            ) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(if (glow != null) 18.dp else 20.dp)
                        .background(WidgetColors.background)
                        .padding(8.dp),
                ) {
                    when {
                        size.width < WIDE.width -> Small(context, state)
                        size.height < LARGE.height -> Wide(context, state)
                        else -> Large(context, state)
                    }
                }
            }
        }
    }

    private data class State(
        val title: String?,
        val artist: String,
        val playing: Boolean,
        val liked: Boolean,
        val coverPath: String?,
        val coverKey: String?,
    )

    @Composable
    private fun Small(context: Context, state: State) {
        Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(context, state, GlanceModifier.defaultWeight().fillMaxWidth())
            Spacer(GlanceModifier.height(6.dp))
            PlayPause(context, state)
        }
    }

    @Composable
    private fun Wide(context: Context, state: State) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Cover(context, state, GlanceModifier.size(48.dp))
            Titles(context, state, GlanceModifier.defaultWeight().padding(horizontal = 10.dp))
            WidgetIconButton(R.drawable.widget_ic_previous, context.getString(R.string.widget_previous), playerAction(context, WidgetCommands.ACTION_PREVIOUS))
            PlayPause(context, state)
            WidgetIconButton(R.drawable.widget_ic_next, context.getString(R.string.widget_next), playerAction(context, WidgetCommands.ACTION_NEXT))
        }
    }

    @Composable
    private fun Large(context: Context, state: State) {
        Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Cover(context, state, GlanceModifier.size(64.dp))
                Titles(context, state, GlanceModifier.defaultWeight().padding(horizontal = 12.dp))
                if (state.title != null) {
                    WidgetIconButton(
                        if (state.liked) R.drawable.widget_ic_heart else R.drawable.widget_ic_heart_outline,
                        context.getString(if (state.liked) R.string.widget_unlike else R.string.widget_like),
                        playerAction(context, WidgetCommands.ACTION_LIKE),
                    )
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetIconButton(R.drawable.widget_ic_previous, context.getString(R.string.widget_previous), playerAction(context, WidgetCommands.ACTION_PREVIOUS))
                Spacer(GlanceModifier.width(16.dp))
                PlayPause(context, state, big = true)
                Spacer(GlanceModifier.width(16.dp))
                WidgetIconButton(R.drawable.widget_ic_next, context.getString(R.string.widget_next), playerAction(context, WidgetCommands.ACTION_NEXT))
            }
        }
    }

    @Composable
    private fun PlayPause(context: Context, state: State, big: Boolean = false) {
        WidgetIconButton(
            icon = if (state.playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play,
            label = context.getString(if (state.playing) R.string.widget_pause else R.string.widget_play),
            onClick = playerAction(context, WidgetCommands.ACTION_TOGGLE),
            filled = true,
            size = if (big) 56.dp else 48.dp,
        )
    }

    @Composable
    private fun Titles(context: Context, state: State, modifier: GlanceModifier) {
        Column(modifier = modifier.clickable(openAppAction(context))) {
            Text(
                text = state.title ?: context.getString(R.string.widget_nothing_playing),
                style = TextStyle(color = WidgetColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                text = if (state.title == null) context.getString(R.string.widget_tap_to_play) else state.artist,
                style = TextStyle(color = WidgetColors.textSecondary, fontSize = 13.sp),
                maxLines = 1,
            )
        }
    }

    /** The cover (about 300 px, saved by [WidgetUpdater]), or a note on a plain tile without one. */
    @Composable
    private fun Cover(context: Context, state: State, modifier: GlanceModifier) {
        val bitmap = remember(state.coverPath, state.coverKey) {
            state.coverPath?.takeIf { it.isNotEmpty() && File(it).exists() }?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
        }
        val box = modifier.cornerRadius(14.dp).clickable(openAppAction(context))
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = context.getString(R.string.widget_open),
                modifier = box,
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(modifier = box.background(WidgetColors.surface), contentAlignment = Alignment.Center) {
                Image(
                    provider = ImageProvider(R.drawable.widget_ic_music),
                    contentDescription = context.getString(R.string.widget_open),
                    modifier = GlanceModifier.size(24.dp),
                    colorFilter = ColorFilter.tint(WidgetColors.textSecondary),
                )
            }
        }
    }

    internal companion object {
        val SMALL = DpSize(100.dp, 100.dp)
        val WIDE = DpSize(220.dp, 48.dp)
        val LARGE = DpSize(220.dp, 110.dp)
        val GLOW_EDGE = 2.dp

        val TITLE = stringPreferencesKey("title")
        val ARTIST = stringPreferencesKey("artist")
        val PLAYING = booleanPreferencesKey("playing")
        val LIKED = booleanPreferencesKey("liked")
        val COVER_PATH = stringPreferencesKey("coverPath")
        val COVER_KEY = stringPreferencesKey("coverKey")
        val GLOW_PATH = stringPreferencesKey("glowPath")
    }
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()

    /** A widget was just added: fill it with what's playing now, if the app knows. */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        (context.applicationContext as? FrequencyApplication)?.container?.widgetUpdater?.refresh()
    }
}
