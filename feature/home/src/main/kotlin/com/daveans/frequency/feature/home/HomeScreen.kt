package com.daveans.frequency.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.BrandLockup
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.serialization.Serializable
import java.time.LocalTime

@Serializable
data object HomeRoute

fun NavGraphBuilder.homeScreen(
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
) {
    composable<HomeRoute> {
        HomeScreen(onOpenAccount = onOpenAccount, onFindMusic = onFindMusic)
    }
}

/**
 * Home. Phase 0 has no music source yet, so it shows the empty state of the real layout:
 * the brand, greeting, mood chips, and what will fill in once you listen.
 */
@Composable
fun HomeScreen(
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val moods = listOf(
        stringResource(R.string.home_mood_all),
        stringResource(R.string.home_mood_relax),
        stringResource(R.string.home_mood_energize),
        stringResource(R.string.home_mood_focus),
        stringResource(R.string.home_mood_workout),
    )
    var selectedMood by rememberSaveable { mutableIntStateOf(0) }
    val greeting = stringResource(rememberGreeting())
    val pad = FrequencyDimens.ScreenPadding

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = LocalDockClearance.current + 24.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = pad, end = 8.dp, top = 8.dp)) {
                BrandLockup(Modifier.weight(1f).padding(top = 8.dp))
                AccountAvatarButton(
                    contentDescription = stringResource(R.string.account_menu),
                    onClick = onOpenAccount,
                )
            }
        }
        item {
            Column(Modifier.padding(horizontal = pad, vertical = 12.dp)) {
                Text(greeting, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.textSecondary)
                Text(stringResource(R.string.home_title), style = FrequencyTheme.type.display, color = FrequencyTheme.colors.text)
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(moods.size) { index ->
                    FrequencyChip(
                        label = moods[index],
                        selected = index == selectedMood,
                        onClick = { selectedMood = index },
                    )
                }
            }
        }
        item {
            EmptyState(
                message = stringResource(R.string.home_empty_title),
                detail = stringResource(R.string.home_empty_detail),
                actionLabel = stringResource(R.string.home_find_music),
                onAction = onFindMusic,
                modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
            )
        }
        item {
            SectionHeader(
                title = stringResource(R.string.home_jump_back_in),
                modifier = Modifier.padding(horizontal = pad),
            )
            Row(
                Modifier.padding(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(3) {
                    Column(Modifier.weight(1f)) {
                        Placeholder(Modifier.fillMaxWidth().aspectRatio(1f), FrequencyShapes.Card)
                        Spacer(Modifier.height(8.dp))
                        Placeholder(Modifier.fillMaxWidth(0.8f).height(12.dp))
                    }
                }
            }
        }
        item {
            SectionHeader(
                title = stringResource(R.string.home_new_releases),
                modifier = Modifier.padding(horizontal = pad).padding(top = 12.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                userScrollEnabled = false,
            ) {
                items(List(4) { it }) {
                    Box {
                        Placeholder(Modifier.size(140.dp), FrequencyShapes.Card)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberGreeting(): Int = remember {
    when (LocalTime.now().hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..17 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
}
