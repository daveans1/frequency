package com.daveans.frequency.feature.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.TabHeader
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.BrowseItemRow
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.MusicActions
import com.daveans.frequency.core.design.music.SeeAllButton
import com.daveans.frequency.core.design.music.ShelfPlaceholder
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.SongRowsPlaceholder
import com.daveans.frequency.core.design.music.itemSubtitle
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.Chart
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import kotlinx.serialization.Serializable

@Serializable
data object SearchRoute

fun NavGraphBuilder.searchScreen(
    history: SearchHistoryRepository,
    youTube: YouTubeMusic,
    hideVideoOnly: () -> Boolean,
    onOpenAccount: () -> Unit,
) {
    composable<SearchRoute> {
        val viewModel = viewModel { SearchViewModel(history, youTube, hideVideoOnly) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        SearchScreen(
            state = state,
            onQueryChange = viewModel::onQueryChange,
            onSubmit = viewModel::onSubmit,
            onFilter = viewModel::onFilter,
            onRetry = viewModel::retry,
            onRefresh = viewModel::refresh,
            onRetryMoods = viewModel::loadMoods,
            onRemoveRecent = viewModel::onRemoveRecent,
            onClearRecent = viewModel::onClearRecent,
            onOpenAccount = onOpenAccount,
        )
    }
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onFilter: (ResultFilter) -> Unit,
    onRetry: () -> Unit,
    onRetryMoods: () -> Unit,
    onRefresh: () -> Unit = {},
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = FrequencyDimens.ScreenPadding
    val focus = LocalFocusManager.current
    val actions = LocalMusicActions.current
    val searchSource = QueueSource(stringResource(R.string.search_source), QueueSource.Kind.Search)
    val genres = listOf(
        R.string.genre_pop, R.string.genre_hiphop, R.string.genre_afrobeats, R.string.genre_rnb,
        R.string.genre_rock, R.string.genre_gospel, R.string.genre_chill, R.string.genre_party,
    ).map { stringResource(it) }

    // Pull to refresh runs the search again, or loads Trending again while browsing.
    RefreshBox(
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = pad, end = pad, bottom = LocalDockClearance.current + 24.dp),
    ) {
        item {
            // The title flows while Search loads: Trending and moods at first, then each search.
            val loading = state.refreshing || state.trending == Trending.Loading || state.moods == Moods.Loading ||
                (state.submittedQuery != null && state.results == Results.Loading)
            TabHeader(
                title = stringResource(R.string.search_title),
                modifier = Modifier.padding(top = 8.dp),
                loading = loading,
            ) {
                AccountAvatarButton(stringResource(R.string.account_menu), onOpenAccount)
            }
        }
        item {
            SearchField(
                query = state.query,
                onQueryChange = onQueryChange,
                onSubmit = {
                    onSubmit(it)
                    focus.clearFocus()
                },
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        if (state.submittedQuery != null) {
            results(state, onFilter, onRetry, actions, searchSource)
            return@LazyColumn
        }
        if (state.query.isNotBlank() && state.suggestions.isNotEmpty()) {
            items(state.suggestions, key = { "suggestion-$it" }) { suggestion ->
                SuggestionRow(
                    typed = state.query.trim(),
                    suggestion = suggestion,
                    onClick = { onSubmit(suggestion) },
                    onFill = { onQueryChange(suggestion) },
                )
            }
            return@LazyColumn
        }
        when (val trending = state.trending) {
            Trending.Loading -> item(key = "trending-loading") { ShelfPlaceholder(horizontalPadding = 0.dp) }
            is Trending.Loaded -> item(key = "trending") {
                TrendingRow(
                    chart = trending.chart,
                    onPlay = { index ->
                        actions.play(
                            trending.chart.songs,
                            index,
                            QueueSource(trending.chart.title, QueueSource.Kind.Playlist, trending.chart.playlistId),
                        )
                    },
                    onSeeAll = { actions.openPlaylist(trending.chart.playlistId) },
                    onMore = { actions.showSongOptions(it) },
                )
            }
            Trending.Unavailable -> Unit
        }
        if (state.recentSearches.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.search_recent), modifier = Modifier.padding(top = 8.dp)) {
                    QuietButton(stringResource(R.string.search_clear_all), onClearRecent)
                }
            }
            items(state.recentSearches, key = { "recent-$it" }) { query ->
                RecentSearchRow(
                    query = query,
                    onClick = {
                        onQueryChange(query)
                        onSubmit(query)
                    },
                    onRemove = { onRemoveRecent(query) },
                )
            }
        }
        when (val moods = state.moods) {
            is Moods.Loaded -> moods.sections.forEach { section ->
                item(key = "mood-header-${section.title}") {
                    SectionHeader(title = section.title, modifier = Modifier.padding(top = 12.dp))
                }
                items(section.categories.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        pair.forEach { category ->
                            BrowseTile(
                                label = category.title,
                                onClick = { actions.openMood(category.browseId, category.params, category.title) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
            else -> {
                // Until moods load (or if they can't), the grid searches common genres instead.
                item { SectionHeader(title = stringResource(R.string.search_browse), modifier = Modifier.padding(top = 12.dp)) }
                items(genres.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        pair.forEach { genre ->
                            BrowseTile(
                                label = genre,
                                onClick = {
                                    onQueryChange(genre)
                                    onSubmit(genre)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                if (state.moods == Moods.Failed) {
                    item { QuietButton(stringResource(R.string.search_try_again), onRetryMoods) }
                }
            }
        }
    }
    }
}

private fun LazyListScope.results(
    state: SearchUiState,
    onFilter: (ResultFilter) -> Unit,
    onRetry: () -> Unit,
    actions: MusicActions,
    source: QueueSource,
) {
    item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
            items(ResultFilter.entries) { filter ->
                FrequencyChip(
                    label = stringResource(
                        when (filter) {
                            ResultFilter.All -> R.string.search_filter_all
                            ResultFilter.Songs -> R.string.search_filter_songs
                            ResultFilter.Videos -> R.string.search_filter_videos
                            ResultFilter.Albums -> R.string.search_filter_albums
                            ResultFilter.Artists -> R.string.search_filter_artists
                            ResultFilter.Playlists -> R.string.search_filter_playlists
                        },
                    ),
                    selected = state.filter == filter,
                    onClick = { onFilter(filter) },
                )
            }
        }
    }
    when (val results = state.results) {
        Results.Loading -> item { SongRowsPlaceholder(count = 8) }
        Results.Failed -> item {
            ErrorState(
                message = stringResource(R.string.search_failed),
                retryLabel = stringResource(R.string.search_try_again),
                onRetry = onRetry,
            )
        }
        is Results.Loaded -> {
            val songs = results.songs
            val querySource = source.copy(title = state.submittedQuery ?: source.title)
            fun openItem(item: BrowseItem) {
                if (item is SongItem) actions.play(songs, songs.indexOfFirst { it.id == item.id }.coerceAtLeast(0), querySource)
                else actions.open(item)
            }
            if (results.top == null && results.items.isEmpty()) {
                item {
                    EmptyState(
                        message = stringResource(R.string.search_no_results),
                        detail = stringResource(R.string.search_no_results_detail),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            results.top?.let { top ->
                item(key = "top-${top.id}") {
                    TopResultCard(
                        item = top,
                        onOpen = { openItem(top) },
                        onPlay = { openItem(top) }.takeIf { top is SongItem },
                        onMore = { if (top is SongItem) actions.showSongOptions(top.song) }.takeIf { top is SongItem },
                    )
                }
            }
            items(results.items.distinctBy { it.id }, key = { item -> "item-${item.id}" }) { item ->
                if (item is SongItem) {
                    SongListRow(
                        song = item.song,
                        onClick = { openItem(item) },
                        onMore = { actions.showSongOptions(item.song) },
                    )
                } else {
                    BrowseItemRow(item = item, onClick = { openItem(item) }, onMore = null)
                }
            }
        }
    }
}

/** The best match, bigger, with Play for a song. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopResultCard(item: BrowseItem, onOpen: () -> Unit, onPlay: (() -> Unit)?, onMore: (() -> Unit)?) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.search_top_result), style = FrequencyTheme.type.label, color = colors.textSecondary)
        Row(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .clip(FrequencyShapes.Card)
                .background(colors.surface)
                .combinedClickable(onClick = onOpen, onLongClick = { actions.longPress(item) })
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Cover(
                resizeThumbnail(item.thumbnailUrl, 240),
                Modifier.nowPlayingGlow(if (item is ArtistItem) 36.dp else 14.dp, small = true) { it.isItem(item) },
                size = 72.dp,
                shape = if (item is ArtistItem) CircleShape else FrequencyShapes.Small,
            )
            Column(Modifier.weight(1f)) {
                Text(item.title, style = FrequencyTheme.type.section, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onPlay != null) {
                FilledRoundButton(Icons.Rounded.PlayArrow, stringResource(R.string.search_play), onPlay, size = 48.dp, iconSize = 24.dp)
            }
            if (onMore != null) {
                FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.search_song_options, item.title), onMore)
            }
        }
    }
}

/**
 * Trending: the chart's songs in a row of covers, numbered by chart position. Tapping one plays
 * the chart from there, a long press shows the song's options, and See all opens the chart.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrendingRow(
    chart: Chart,
    onPlay: (Int) -> Unit,
    onSeeAll: () -> Unit,
    onMore: (Song) -> Unit,
) {
    val colors = FrequencyTheme.colors
    val title = stringResource(R.string.search_trending)
    Column(Modifier.padding(bottom = 8.dp)) {
        SectionHeader(title = title) { SeeAllButton(title, onSeeAll) }
        Text(
            chart.title,
            style = FrequencyTheme.type.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(chart.songs, key = { i, song -> "$i-${song.id}" }) { index, song ->
                val rank = stringResource(R.string.search_trending_rank, index + 1)
                Column(
                    Modifier
                        .width(TrendingTileWidth)
                        .combinedClickable(onClick = { onPlay(index) }, onLongClick = { onMore(song) })
                        .semantics(mergeDescendants = true) { stateDescription = rank },
                ) {
                    Cover(
                        resizeThumbnail(song.thumbnailUrl, 400),
                        Modifier.nowPlayingGlow(TrendingCorner) { it.isSong(song.id) },
                        size = TrendingTileWidth,
                        shape = FrequencyShapes.Card,
                    )
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${index + 1}",
                            style = FrequencyTheme.type.section,
                            color = colors.text,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        Column(Modifier.weight(1f)) {
                            Text(song.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(song.artistsText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private val TrendingTileWidth = 140.dp
private val TrendingCorner = 20.dp

/** A suggestion: the typed part dimmed, the completion bold, and an arrow to fill the field. */
@Composable
private fun SuggestionRow(typed: String, suggestion: String, onClick: () -> Unit, onFill: () -> Unit) {
    val colors = FrequencyTheme.colors
    val text = buildAnnotatedString {
        if (suggestion.startsWith(typed, ignoreCase = true)) {
            withStyle(SpanStyle(color = colors.textSecondary)) { append(suggestion.take(typed.length)) }
            withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) { append(suggestion.drop(typed.length)) }
        } else {
            withStyle(SpanStyle(color = colors.text)) { append(suggestion) }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Text(text, style = FrequencyTheme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
        FrequencyIconButton(
            icon = Icons.AutoMirrored.Rounded.CallMade,
            contentDescription = stringResource(R.string.search_fill, suggestion),
            onClick = onFill,
            tint = colors.textSecondary,
        )
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrequencyTheme.colors
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = FrequencyTheme.type.bodyStrong,
        placeholder = { Text(stringResource(R.string.search_hint), style = FrequencyTheme.type.body) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                FrequencyIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.search_clear_field),
                    onClick = { onQueryChange("") },
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
        shape = FrequencyShapes.Pill,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = colors.text,
            focusedLeadingIconColor = colors.text,
            unfocusedLeadingIconColor = colors.textSecondary,
            focusedPlaceholderColor = colors.textSecondary,
            unfocusedPlaceholderColor = colors.textSecondary,
        ),
    )
}

@Composable
private fun RecentSearchRow(query: String, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.History,
            contentDescription = null,
            tint = FrequencyTheme.colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = query,
            style = FrequencyTheme.type.body,
            color = FrequencyTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        FrequencyIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.search_remove_recent, query),
            onClick = onRemove,
            tint = FrequencyTheme.colors.textSecondary,
        )
    }
}

/**
 * A mood or genre tile: the name on a plain card. YouTube gives each mood a colour, but the app
 * keeps to black, white and album art (docs/DESIGN.md), so the colour isn't shown.
 */
@Composable
private fun BrowseTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(84.dp)
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .clickable(onClick = onClick)
            .padding(16.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(label, style = FrequencyTheme.type.section, color = FrequencyTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
