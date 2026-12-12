package com.daveans.frequency.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.BrandLockup
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.ShelfPlaceholder
import com.daveans.frequency.core.design.music.ShelfRow
import com.daveans.frequency.core.design.music.itemSubtitle
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.HomeChip
import com.daveans.frequency.core.innertube.HomePage
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

fun NavGraphBuilder.homeScreen(
    youTube: YouTubeMusic,
    library: LibraryRepository,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
) {
    composable<HomeRoute> {
        val viewModel = viewModel { HomeViewModel(youTube, library) }
        HomeScreen(viewModel = viewModel, onOpenAccount = onOpenAccount, onFindMusic = onFindMusic)
    }
}

sealed interface HomeFeed {
    data object Loading : HomeFeed
    data object Failed : HomeFeed
    data class Loaded(val page: HomePage) : HomeFeed
}

data class HomeUiState(
    val feed: HomeFeed = HomeFeed.Loading,
    /** The chips YouTube offers, kept while a filtered Home loads. */
    val chips: List<HomeChip> = emptyList(),
    /** The selected chip's params, or null for All. */
    val selected: String? = null,
    /** A pull to refresh is loading; the feed stays on screen. */
    val refreshing: Boolean = false,
)

class HomeViewModel(
    private val youTube: YouTubeMusic,
    library: LibraryRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    val recent: StateFlow<List<Song>> = library.recentlyPlayed(RECENT_LIMIT)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init { load(null) }

    fun select(params: String?) {
        if (params == _state.value.selected && _state.value.feed is HomeFeed.Loaded) return
        load(params)
    }

    fun retry() = load(_state.value.selected, force = true)

    /** Pull to refresh: loads Home again and swaps it in place, keeping it if the load fails. */
    fun refresh() {
        val current = _state.value
        if (current.refreshing) return
        if (current.feed !is HomeFeed.Loaded) return retry()
        val params = current.selected
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val page = runCatching { youTube.home(params) }.getOrNull()
            page?.let { cache[params.orEmpty()] = System.currentTimeMillis() to it }
            _state.update {
                if (page != null && it.selected == params) {
                    it.copy(feed = HomeFeed.Loaded(page), chips = page.chips.ifEmpty { it.chips }, refreshing = false)
                } else {
                    it.copy(refreshing = false)
                }
            }
        }
    }

    private fun load(params: String?, force: Boolean = false) {
        val cached = cache[params.orEmpty()]?.takeIf { !force && System.currentTimeMillis() - it.first < CACHE_MS }
        if (cached != null) {
            _state.update { it.copy(feed = HomeFeed.Loaded(cached.second), selected = params, chips = it.chips.ifEmpty { cached.second.chips }) }
            return
        }
        _state.update { it.copy(feed = HomeFeed.Loading, selected = params) }
        viewModelScope.launch {
            val result = runCatching { youTube.home(params) }
            result.getOrNull()?.let { cache[params.orEmpty()] = System.currentTimeMillis() to it }
            _state.update { current ->
                if (current.selected != params) return@update current
                result.fold(
                    onSuccess = { page -> current.copy(feed = HomeFeed.Loaded(page), chips = page.chips.ifEmpty { current.chips }) },
                    onFailure = { current.copy(feed = HomeFeed.Failed) },
                )
            }
        }
    }

    private companion object {
        /** Home is cached for 30 minutes, so switching tabs never reloads it. */
        const val CACHE_MS = 30 * 60 * 1000L
        val cache = ConcurrentHashMap<String, Pair<Long, HomePage>>()
    }
}

/**
 * Home: the brand, greeting, mood chips from YouTube Music, a Daily Mix card, Jump back in
 * (from this phone's history), then YouTube Music's shelves such as New releases.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current
    val greeting = stringResource(rememberGreeting())
    val pad = FrequencyDimens.ScreenPadding
    val source = QueueSource(stringResource(R.string.home_source), QueueSource.Kind.Home)

    RefreshBox(
        refreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalDockClearance.current + 24.dp),
    ) {
        item(key = "brand") {
            Row(Modifier.fillMaxWidth().padding(start = pad, end = 8.dp, top = 8.dp)) {
                BrandLockup(Modifier.weight(1f).padding(top = 8.dp))
                AccountAvatarButton(
                    contentDescription = stringResource(R.string.account_menu),
                    onClick = onOpenAccount,
                )
            }
        }
        item(key = "greeting") {
            Column(Modifier.padding(horizontal = pad, vertical = 12.dp)) {
                Text(greeting, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.textSecondary)
                Text(stringResource(R.string.home_title), style = FrequencyTheme.type.display, color = FrequencyTheme.colors.text)
            }
        }
        if (state.chips.isNotEmpty()) {
            item(key = "chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = pad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FrequencyChip(
                            label = stringResource(R.string.home_mood_all),
                            selected = state.selected == null,
                            onClick = { viewModel.select(null) },
                        )
                    }
                    items(state.chips.distinctBy { it.title }, key = { it.title }) { chip ->
                        FrequencyChip(
                            label = chip.title,
                            selected = chip.params != null && chip.params == state.selected,
                            onClick = { viewModel.select(chip.params) },
                        )
                    }
                }
            }
        }

        val feed = state.feed
        val loaded = (feed as? HomeFeed.Loaded)?.page
        val mix = loaded?.shelves?.flatMap { it.items }?.filterIsInstance<PlaylistItem>()
            ?.let { playlists -> playlists.firstOrNull { it.title.contains("mix", ignoreCase = true) } ?: playlists.firstOrNull() }

        when {
            feed is HomeFeed.Loading -> item(key = "hero-loading") {
                Placeholder(
                    Modifier.padding(horizontal = pad, vertical = 16.dp).fillMaxWidth().height(120.dp),
                    FrequencyShapes.Card,
                )
            }
            mix != null -> item(key = "hero") {
                MixCard(
                    item = mix,
                    onOpen = { actions.openPlaylist(mix.id) },
                    onPlay = { actions.playPlaylist(mix.id, QueueSource(mix.title, QueueSource.Kind.Playlist, mix.id)) },
                    modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                )
            }
        }

        if (recent.isNotEmpty()) {
            item(key = "jump") {
                SectionHeader(
                    title = stringResource(R.string.home_jump_back_in),
                    modifier = Modifier.padding(start = pad, end = 8.dp),
                    action = {
                        Text(
                            stringResource(R.string.home_see_history),
                            style = FrequencyTheme.type.label,
                            color = FrequencyTheme.colors.textSecondary,
                            modifier = Modifier
                                .clip(FrequencyShapes.Pill)
                                .clickable(onClickLabel = stringResource(R.string.home_see_history_label)) { actions.openHistory() }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    },
                )
                // Three tiles fill the width; more scroll sideways, with the fourth peeking in.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val tile = if (recent.size > 3) (maxWidth - pad - 36.dp) / 3.3f else (maxWidth - pad * 2 - 24.dp) / 3
                    LazyRow(
                        contentPadding = PaddingValues(start = pad, end = pad, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(recent, key = { _, song -> song.id }) { index, song ->
                            JumpBackTile(
                                song = song,
                                onClick = { actions.play(recent, index, source) },
                                onLongClick = { actions.showSongOptions(song) },
                                modifier = Modifier.width(tile),
                            )
                        }
                    }
                }
            }
        }

        when (feed) {
            HomeFeed.Loading -> items(3) { ShelfPlaceholder() }
            HomeFeed.Failed -> item(key = "failed") {
                if (recent.isEmpty()) {
                    EmptyState(
                        message = stringResource(R.string.home_failed),
                        actionLabel = stringResource(R.string.home_try_again),
                        onAction = viewModel::retry,
                        modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                    )
                } else {
                    ErrorState(
                        message = stringResource(R.string.home_failed),
                        retryLabel = stringResource(R.string.home_try_again),
                        onRetry = viewModel::retry,
                    )
                }
            }
            is HomeFeed.Loaded -> {
                if (feed.page.shelves.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            message = stringResource(R.string.home_empty_title),
                            detail = stringResource(R.string.home_empty_detail),
                            actionLabel = stringResource(R.string.home_find_music),
                            onAction = onFindMusic,
                            modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                        )
                    }
                }
                itemsIndexed(feed.page.shelves, key = { i, shelf -> "shelf-$i-${shelf.title}" }) { _, shelf ->
                    ShelfRow(
                        shelf = shelf,
                        onItemClick = { actions.open(it, shelf.items, source.copy(title = shelf.title)) },
                        onItemLongClick = actions::longPress,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
            }
        }
    }
    }
}

/** The Daily Mix hero card: cover, title, subtitle and a round play button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixCard(item: PlaylistItem, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .background(colors.surface)
            .combinedClickable(onClick = onOpen, onLongClick = { actions.longPress(item) })
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(
            resizeThumbnail(item.thumbnailUrl, 300),
            Modifier.nowPlayingGlow(14.dp) { it.isItem(item) },
            size = 92.dp,
            shape = FrequencyShapes.Small,
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = FrequencyTheme.type.section, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(52.dp).clip(CircleShape).background(colors.text)) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.home_play_mix, item.title),
                tint = colors.background,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JumpBackTile(song: Song, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    // No clip on the tile: a rounded clip cut the first letter of the title's last line.
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Cover(
            resizeThumbnail(song.thumbnailUrl, 300),
            Modifier.fillMaxWidth().aspectRatio(1f).nowPlayingGlow(20.dp) { it.isSong(song.id) },
            size = null,
            shape = FrequencyShapes.Card,
        )
        Spacer(Modifier.height(8.dp))
        Text(song.title, style = FrequencyTheme.type.label, color = FrequencyTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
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

/** Songs in Jump back in; the full list is in History. */
private const val RECENT_LIMIT = 20
