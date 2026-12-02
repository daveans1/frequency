package com.daveans.frequency.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.TabHeader
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

fun NavGraphBuilder.libraryScreen(
    library: LibraryRepository,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
) {
    composable<LibraryRoute> {
        val likedCount by library.likedCount().collectAsStateWithLifecycle(initialValue = 0)
        LibraryScreen(
            likedCount = likedCount,
            onOpenAccount = onOpenAccount,
            onFindMusic = onFindMusic,
        )
    }
}

@Composable
fun LibraryScreen(
    likedCount: Int,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = FrequencyDimens.ScreenPadding
    val filters = listOf(
        stringResource(R.string.library_filter_playlists),
        stringResource(R.string.library_filter_albums),
        stringResource(R.string.library_filter_artists),
    )
    var selectedFilter by rememberSaveable { mutableIntStateOf(-1) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = LocalDockClearance.current + 24.dp),
    ) {
        item {
            TabHeader(
                title = stringResource(R.string.library_title),
                modifier = Modifier.padding(start = pad, end = 8.dp, top = 8.dp),
            ) {
                // Creating playlists arrives in phase 2.
                FrequencyIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.library_new_playlist),
                    onClick = {},
                    enabled = false,
                )
                AccountAvatarButton(stringResource(R.string.account_menu), onOpenAccount)
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filters.size) { index ->
                    FrequencyChip(
                        label = filters[index],
                        selected = index == selectedFilter,
                        onClick = { selectedFilter = if (selectedFilter == index) -1 else index },
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.padding(horizontal = pad, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CollectionTile(
                    title = stringResource(R.string.library_liked_songs),
                    subtitle = pluralStringResource(R.plurals.library_song_count, likedCount, likedCount),
                    icon = Icons.Rounded.Favorite,
                    modifier = Modifier.weight(1f),
                )
                CollectionTile(
                    title = stringResource(R.string.library_downloaded),
                    subtitle = pluralStringResource(R.plurals.library_song_count, 0, 0),
                    icon = Icons.Rounded.DownloadDone,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (likedCount == 0) {
            item {
                EmptyState(
                    message = stringResource(R.string.library_empty_title),
                    actionLabel = stringResource(R.string.library_find_music),
                    onAction = onFindMusic,
                    modifier = Modifier.padding(horizontal = pad, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun CollectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .padding(16.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(FrequencyShapes.Small)
                .background(FrequencyTheme.colors.text),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = FrequencyTheme.colors.background, modifier = Modifier.size(22.dp))
        }
        Box(Modifier.height(14.dp))
        Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
        Text(subtitle, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
        Box(Modifier.fillMaxWidth())
    }
}
