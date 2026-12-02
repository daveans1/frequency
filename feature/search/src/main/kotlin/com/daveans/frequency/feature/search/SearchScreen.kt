package com.daveans.frequency.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.SearchHistoryRepository
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.TabHeader
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.SongRow
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Song
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data object SearchRoute

fun NavGraphBuilder.searchScreen(
    history: SearchHistoryRepository,
    youTube: YouTubeMusic,
    hideVideoOnly: () -> Boolean,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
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
            onPlay = onPlay,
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
    onPlay: (List<Song>, Int) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = FrequencyDimens.ScreenPadding
    val focus = LocalFocusManager.current
    val genres = listOf(
        R.string.genre_pop, R.string.genre_hiphop, R.string.genre_afrobeats, R.string.genre_rnb,
        R.string.genre_rock, R.string.genre_gospel, R.string.genre_chill, R.string.genre_party,
    ).map { stringResource(it) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = pad, end = pad, bottom = LocalDockClearance.current + 24.dp),
    ) {
        item {
            TabHeader(title = stringResource(R.string.search_title), modifier = Modifier.padding(top = 8.dp)) {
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
            results(state, onFilter, onRetry, onPlay)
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
        if (state.recentSearches.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.search_recent)) {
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
        item {
            SectionHeader(title = stringResource(R.string.search_browse), modifier = Modifier.padding(top = 12.dp))
        }
        items(genres.chunked(2)) { pair ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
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
    }
}

private fun LazyListScope.results(
    state: SearchUiState,
    onFilter: (ResultFilter) -> Unit,
    onRetry: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
            ResultFilter.entries.forEach { filter ->
                FrequencyChip(
                    label = stringResource(
                        when (filter) {
                            ResultFilter.All -> R.string.search_filter_all
                            ResultFilter.Songs -> R.string.search_filter_songs
                            ResultFilter.Videos -> R.string.search_filter_videos
                        },
                    ),
                    selected = state.filter == filter,
                    onClick = { onFilter(filter) },
                )
            }
        }
    }
    when (val results = state.results) {
        Results.Loading -> items(8) {
            Row(
                Modifier.fillMaxWidth().height(64.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Placeholder(Modifier.size(52.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Placeholder(Modifier.fillMaxWidth(0.7f).height(14.dp))
                    Placeholder(Modifier.fillMaxWidth(0.4f).height(12.dp))
                }
            }
        }
        Results.Failed -> item {
            ErrorState(
                message = stringResource(R.string.search_failed),
                retryLabel = stringResource(R.string.search_try_again),
                onRetry = onRetry,
            )
        }
        is Results.Loaded -> {
            if (results.songs.isEmpty()) {
                item {
                    EmptyState(message = stringResource(R.string.search_no_results), modifier = Modifier.padding(top = 8.dp))
                }
            }
            itemsIndexed(results.songs, key = { _, song -> "song-${song.id}" }) { index, song ->
                SongRow(
                    title = song.title,
                    subtitle = listOfNotNull(
                        song.artistsText.ifEmpty { null },
                        song.durationMs?.let(::formatDuration),
                    ).joinToString(" • "),
                    moreDescription = stringResource(R.string.search_song_options, song.title),
                    onClick = { onPlay(results.songs, index) },
                    onMore = {},
                    cover = { Cover(resizeThumbnail(song.thumbnailUrl, 120), size = 52.dp) },
                )
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return if (total >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
    }
}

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

@Composable
private fun BrowseTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(84.dp)
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .clickable(onClick = onClick)
            .padding(14.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(label, style = FrequencyTheme.type.section, color = FrequencyTheme.colors.text)
    }
}
