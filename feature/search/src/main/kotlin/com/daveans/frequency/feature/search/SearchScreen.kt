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
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.serialization.Serializable

@Serializable
data object SearchRoute

fun NavGraphBuilder.searchScreen(
    history: SearchHistoryRepository,
    onOpenAccount: () -> Unit,
) {
    composable<SearchRoute> {
        val viewModel = viewModel { SearchViewModel(history) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        SearchScreen(
            state = state,
            onQueryChange = viewModel::onQueryChange,
            onSubmit = viewModel::onSubmit,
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
        contentPadding = PaddingValues(start = pad, end = pad, bottom = FrequencyDimens.DockClearance + 24.dp),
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
        val submitted = state.submittedQuery
        if (submitted != null) {
            item {
                EmptyState(
                    message = stringResource(R.string.search_coming_title),
                    detail = stringResource(R.string.search_coming_detail, submitted),
                    modifier = Modifier.padding(top = 8.dp),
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
