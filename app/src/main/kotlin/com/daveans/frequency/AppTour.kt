package com.daveans.frequency

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.TourAnchor
import com.daveans.frequency.core.design.component.TourAnchors
import com.daveans.frequency.core.design.component.TourOverlay
import com.daveans.frequency.core.design.component.TourStop
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.feature.player.R as PlayerR

/**
 * The first-time tour, stop by stop: the tab each stop opens and what it lights up there. It
 * runs once after installing, and again from Settings › Take the tour.
 */
internal enum class TourStep(
    val tab: TopLevel,
    val anchor: TourAnchor?,
    @StringRes val title: Int,
    @StringRes val text: Int,
    @StringRes val next: Int = R.string.tour_next,
) {
    Welcome(TopLevel.Home, null, R.string.tour_welcome, R.string.tour_welcome_text, R.string.tour_start),
    Home(TopLevel.Home, TourAnchor.Home, R.string.tab_home, R.string.tour_home_text),
    Search(TopLevel.Search, TourAnchor.Search, R.string.tab_search, R.string.tour_search_text),
    Library(TopLevel.Library, TourAnchor.Library, R.string.tab_library, R.string.tour_library_text),
    Account(TopLevel.Library, TourAnchor.Account, R.string.tour_account, R.string.tour_account_text),

    /** The mini player is lit up when a song is loaded; on a new install the card stands alone. */
    Player(TopLevel.Home, TourAnchor.MiniPlayer, R.string.tour_player, R.string.tour_player_text, R.string.tour_done),
}

/** Shows the tour at [step], or nothing when it is null. Back goes to the stop before. */
@Composable
internal fun AppTour(step: TourStep?, anchors: TourAnchors, onStep: (TourStep) -> Unit, onFinish: () -> Unit) {
    // While the tour fades out it keeps showing the stop it ended on.
    val lastShown = remember { arrayOf(TourStep.Welcome) }
    if (step != null) lastShown[0] = step
    val shown = lastShown[0]
    AnimatedVisibility(
        visible = step != null,
        enter = fadeIn(FrequencyMotion.enter()),
        exit = fadeOut(FrequencyMotion.exit()),
    ) {
        BackHandler(enabled = step != null) {
            if (shown.ordinal == 0) onFinish() else onStep(TourStep.entries[shown.ordinal - 1])
        }
        TourOverlay(
            stops = TourStep.entries.map { stop ->
                TourStop(
                    title = stringResource(stop.title),
                    // Held sideways, the tabs are beside the mini player instead of under it.
                    text = stringResource(if (stop == TourStep.Player && isSideways()) R.string.tour_player_text_sideways else stop.text),
                    next = stringResource(stop.next),
                    anchor = stop.anchor,
                    logo = stop == TourStep.Welcome,
                    picture = if (stop == TourStep.Player) { { PlayerTools() } } else null,
                )
            },
            step = shown.ordinal,
            anchors = anchors,
            onNext = {
                when {
                    step == null -> Unit
                    step == TourStep.entries.last() -> onFinish()
                    else -> onStep(TourStep.entries[step.ordinal + 1])
                }
            },
            onSkip = { if (step != null) onFinish() },
        )
    }
}

/** The player's row of tools, as it looks there, so its icons are familiar the first time. */
@Composable
private fun PlayerTools() {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerTool(Icons.Rounded.FormatQuote, stringResource(PlayerR.string.player_lyrics), Modifier.weight(1f))
        PlayerTool(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(PlayerR.string.player_up_next), Modifier.weight(1f))
        PlayerTool(Icons.Rounded.ChatBubbleOutline, stringResource(PlayerR.string.player_comments), Modifier.weight(1f))
        PlayerTool(Icons.Rounded.MoreHoriz, stringResource(PlayerR.string.player_more), Modifier.weight(1f))
    }
}

@Composable
private fun PlayerTool(icon: ImageVector, label: String, modifier: Modifier) {
    val colors = FrequencyTheme.colors
    Column(
        modifier
            .clip(FrequencyShapes.Small)
            .background(colors.surface)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(22.dp))
        Text(label, style = FrequencyTheme.type.caption, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
