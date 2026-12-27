package com.daveans.frequency.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.AccountAvatarButton
import com.daveans.frequency.core.design.component.BounceInPage
import com.daveans.frequency.core.design.component.BrandLockup
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.MenuRise
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.pullHeaderSpace
import com.daveans.frequency.core.design.component.pullLead
import com.daveans.frequency.core.design.component.pullRipple
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.ShelfPlaceholder
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.without
import java.time.LocalTime
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

fun NavGraphBuilder.homeScreen(
    youTube: YouTubeMusic,
    library: LibraryRepository,
    notInterested: () -> NotInterested,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    tabBack: @Composable () -> Unit = {},
) {
    composable<HomeRoute> {
        tabBack()
        val viewModel = viewModel { HomeViewModel(youTube, library, notInterested) }
        HomeScreen(viewModel = viewModel, onOpenAccount = onOpenAccount, onFindMusic = onFindMusic)
    }
}

/** Home, one [HomeCategory] at a time. See docs/DESIGN.md › Home. */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val personal by viewModel.personal.collectAsStateWithLifecycle()
    HomePage(
        state = state,
        recent = recent,
        personal = personal,
        onSelect = viewModel::select,
        onSwapFeatured = viewModel::swapFeatured,
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onOpenAccount = onOpenAccount,
        onFindMusic = onFindMusic,
        modifier = modifier,
    )
}

/**
 * The brand and greeting, the categories, a card with a random mix, Jump back in (from this
 * phone's history), then the category's sections.
 */
@Composable
internal fun HomePage(
    state: HomeUiState,
    recent: List<Song>,
    personal: PersonalShelves?,
    onSelect: (HomeCategory) -> Unit,
    onSwapFeatured: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenAccount: () -> Unit,
    onFindMusic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = LocalMusicActions.current
    // Marking something "Not interested" takes it off Home at once; Undo brings it back.
    val hidden = LocalNotInterested.current
    val forYou = state.category == HomeCategory.ForYou
    val played = remember(recent, hidden, forYou) { if (forYou) recent.without(hidden) else emptyList() }
    val feed = state.feed
    val loaded = feed as? HomeFeed.Loaded
    // Every section For you starts with is there; until then the first ones show over placeholders.
    val ready = loaded != null && loaded.settled != null && (!forYou || personal != null)
    val sections = rememberSections(state, loaded, personal, hidden)
    val listState = rememberPageListState(ready = ready)
    val pad = FrequencyDimens.ScreenPadding
    val source = QueueSource(stringResource(R.string.home_source), QueueSource.Kind.Home)

    RefreshBox(
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // Near the bottom, load the next page of shelves.
        val loadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(listState, ready) {
            snapshotFlow {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount to (info.totalItemsCount > 0 && last >= info.totalItemsCount - 4)
            }
                .distinctUntilChanged()
                .filter { (_, nearEnd) -> nearEnd }
                .collect { loadMore() }
        }
        val columns = gridColumns()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalDockClearance.current + 24.dp),
        ) {
            item(key = "brand") {
                // A pull to refresh opens a space under this row and drops the logo into it.
                Row(pullHeaderSpace().fillMaxWidth().padding(start = pad, end = 8.dp, top = 8.dp)) {
                    // The wordmark flows while Home's music loads and beats once when it arrives.
                    BrandLockup(
                        Modifier.weight(1f).padding(top = 8.dp),
                        loading = feed is HomeFeed.Loading,
                        loaded = loaded != null,
                    )
                    AccountAvatarButton(
                        contentDescription = stringResource(R.string.account_menu),
                        onClick = onOpenAccount,
                    )
                }
            }
            item(key = "greeting") {
                // The lead ends with the text: the space under it is room for the categories to bounce into.
                Text(
                    stringResource(rememberGreeting()),
                    style = FrequencyTheme.type.display,
                    color = FrequencyTheme.colors.text,
                    modifier = Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 12.dp, bottom = 10.dp).then(pullLead()).semantics { heading() },
                )
            }
            item(key = "categories") {
                Categories(state.category, state.moods, onSelect)
            }

            val mix = state.featured
            when {
                mix != null -> item(key = "featured") {
                    FeaturedCard(
                        item = mix,
                        onOpen = { actions.openPlaylist(mix.id) },
                        onPlay = { actions.playPlaylist(mix.id, QueueSource(mix.title, QueueSource.Kind.Playlist, mix.id)) },
                        onAnother = onSwapFeatured.takeIf { state.canSwapFeatured },
                        modifier = Modifier.padding(horizontal = pad).padding(top = 14.dp),
                    )
                }
                // Also while the first shelves have too few mixes to choose from, and more are on the way.
                state.category != HomeCategory.New && (feed is HomeFeed.Loading || (loaded != null && loaded.settled == null)) ->
                    item(key = "featured-loading") { FeaturedPlaceholder(Modifier.padding(horizontal = pad).padding(top = 14.dp)) }
            }

            if (played.isNotEmpty()) {
                item(key = "jump") {
                    Column(Modifier.padding(top = SectionSpace)) {
                        SectionTitle(stringResource(R.string.home_jump_back_in), action = { HistoryLink { actions.openHistory() } })
                        JumpBackIn(played, onPlay = { actions.play(played, it, source) })
                    }
                }
            }

            if (feed is HomeFeed.Failed) {
                item(key = "failed") {
                    if (played.isEmpty()) {
                        EmptyState(
                            message = stringResource(R.string.home_failed),
                            actionLabel = stringResource(R.string.home_try_again),
                            onAction = onRetry,
                            modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                        )
                    } else {
                        ErrorState(
                            message = stringResource(R.string.home_failed),
                            retryLabel = stringResource(R.string.home_try_again),
                            onRetry = onRetry,
                        )
                    }
                }
                return@LazyColumn
            }

            sections.forEach { section ->
                val open = { item: BrowseItem -> actions.open(item, section.shelf.items, source.copy(title = section.shelf.title)) }
                if (section.look == SectionLook.Grid) {
                    item(key = section.key) { SectionTitle(section, Modifier.padding(top = SectionSpace)) }
                    val rows = section.shelf.items.chunked(columns).take(GRID_ROWS)
                    itemsIndexed(rows, key = { i, _ -> "${section.key}-$i" }, contentType = { _, _ -> SectionLook.Grid }) { i, row ->
                        GridRow(row, columns, open, Modifier.padding(top = if (i == 0) 0.dp else 16.dp))
                    }
                } else {
                    item(key = section.key, contentType = section.look) {
                        Column(Modifier.padding(top = SectionSpace)) {
                            SectionTitle(section)
                            SectionRow(section, open)
                        }
                    }
                }
            }
            when {
                !ready -> {
                    if (sections.isEmpty() && forYou) item(key = "songs-loading") { SongPagePlaceholder(Modifier.padding(top = SectionSpace)) }
                    items(3, key = { "loading-$it" }) { ShelfPlaceholder(Modifier.padding(top = SectionSpace)) }
                }
                state.loadingMore -> item(key = "more-loading") { ShelfPlaceholder(Modifier.padding(top = SectionSpace)) }
                sections.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        message = stringResource(R.string.home_empty_title),
                        detail = stringResource(R.string.home_empty_detail),
                        actionLabel = stringResource(R.string.home_find_music),
                        onAction = onFindMusic,
                        modifier = Modifier.padding(horizontal = pad, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberSections(
    state: HomeUiState,
    loaded: HomeFeed.Loaded?,
    personal: PersonalShelves?,
    hidden: NotInterested,
): List<HomeSection> {
    val shown = remember(personal, hidden) { personal?.without(hidden) }
    val latest = shown?.latest?.title.orEmpty()
    val titles = SectionTitles(
        recommended = stringResource(R.string.home_recommended),
        becauseYouPlayed = stringResource(R.string.home_because_you_played_over),
        becauseYouPlayedSong = stringResource(R.string.home_because_you_played, latest),
        artists = stringResource(R.string.home_your_artists),
        rediscover = stringResource(R.string.home_rediscover),
        rediscoverOver = stringResource(R.string.home_rediscover_over),
    )
    return remember(loaded, state.category, state.played, shown, hidden, titles) {
        // Emptied ones stay in the list, so the shelves For you starts with can still be counted.
        val shelves = loaded?.page?.shelves.orEmpty().map { it.without(hidden) }
        when {
            loaded == null -> emptyList()
            state.category == HomeCategory.ForYou -> forYouSections(shelves, loaded.settled, shown, state.played, titles)
            else -> categorySections(shelves, grid = state.category == HomeCategory.New)
        }
    }
}

/** For you, New, then YouTube Music's moods. They bounce in one by one the first time they show, and ripple with every pull. */
@Composable
private fun Categories(selected: HomeCategory, moods: List<HomeCategory.Mood>, onSelect: (HomeCategory) -> Unit) {
    val categories = remember(moods) { listOf(HomeCategory.ForYou, HomeCategory.New) + moods }
    BounceInPage(ready = true, rise = MenuRise) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = FrequencyDimens.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(categories, key = { _, category -> category.key }) { index, category ->
                FrequencyChip(
                    label = when (category) {
                        HomeCategory.ForYou -> stringResource(R.string.home_category_for_you)
                        HomeCategory.New -> stringResource(R.string.home_category_new)
                        is HomeCategory.Mood -> category.title
                    },
                    selected = category == selected,
                    onClick = { onSelect(category) },
                    modifier = Modifier.bounceIn(index).then(pullRipple(index)),
                )
            }
        }
    }
}

@Composable
private fun HistoryLink(onClick: () -> Unit) {
    Text(
        stringResource(R.string.home_see_history),
        style = FrequencyTheme.type.label,
        color = FrequencyTheme.colors.textSecondary,
        modifier = Modifier
            .clip(FrequencyShapes.Pill)
            .clickable(onClickLabel = stringResource(R.string.home_see_history_label), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

/** Covers across in a grid: two upright, and more as there's room. */
@Composable
private fun gridColumns(): Int = (LocalConfiguration.current.screenWidthDp / 170).coerceIn(2, 6)

@Composable
private fun rememberGreeting(): Int = remember {
    when (LocalTime.now().hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..17 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
}

/** Rows of a grid before See all takes over. */
private const val GRID_ROWS = 4

/** Over every section. Its title row adds some of its own. */
private val SectionSpace = 18.dp
