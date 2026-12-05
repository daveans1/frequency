package com.daveans.frequency.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.daveans.frequency.R
import com.daveans.frequency.core.player.QuickPlay
import com.daveans.frequency.core.player.WidgetCommands

/**
 * Quick play: one tap starts liked songs, downloads, the Daily Mix or the last queue, shuffled,
 * without opening the app. Four tiles in a row, or a 2 × 2 grid on a square widget. It never
 * changes, so it never redraws.
 */
class QuickPlayWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(GRID, ROW))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content() }
    }

    private data class Tile(val kind: QuickPlay, val icon: Int, val label: Int)

    private val tiles = listOf(
        Tile(QuickPlay.Liked, R.drawable.widget_ic_heart, R.string.widget_liked),
        Tile(QuickPlay.Downloads, R.drawable.widget_ic_download, R.string.widget_downloads),
        Tile(QuickPlay.DailyMix, R.drawable.widget_ic_mix, R.string.widget_daily_mix),
        Tile(QuickPlay.LastPlayed, R.drawable.widget_ic_history, R.string.widget_last_played),
    )

    @Composable
    private fun Content() {
        val context = LocalContext.current
        val size = LocalSize.current
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(WidgetColors.background)
                .padding(6.dp),
        ) {
            if (size.width < ROW.width) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    tiles.chunked(2).forEach { pair ->
                        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                            pair.forEach { tile -> TileView(context, tile, GlanceModifier.defaultWeight().fillMaxHeight()) }
                        }
                    }
                }
            } else {
                Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    tiles.forEach { tile -> TileView(context, tile, GlanceModifier.defaultWeight().fillMaxHeight()) }
                }
            }
        }
    }

    @Composable
    private fun TileView(context: Context, tile: Tile, modifier: GlanceModifier) {
        val label = context.getString(tile.label)
        Column(
            modifier = modifier
                .padding(2.dp)
                .cornerRadius(14.dp)
                .clickable(playerAction(context, WidgetCommands.quickPlayAction(tile.kind))),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp).background(WidgetColors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(tile.icon),
                    contentDescription = null,
                    modifier = GlanceModifier.size(20.dp),
                    colorFilter = ColorFilter.tint(WidgetColors.text),
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = label,
                style = TextStyle(color = WidgetColors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                maxLines = 1,
            )
        }
    }

    private companion object {
        val GRID = DpSize(110.dp, 110.dp)
        val ROW = DpSize(220.dp, 56.dp)
    }
}

class QuickPlayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickPlayWidget()
}
