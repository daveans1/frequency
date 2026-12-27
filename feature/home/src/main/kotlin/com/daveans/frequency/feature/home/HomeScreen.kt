package com.daveans.frequency.feature.home

import android.os.SystemClock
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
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
import com.daveans.frequency.core.design.component.DetailsText
import com.daveans.frequency.core.design.component.BounceInPage
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.MenuRise
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.pullHeaderSpace
import com.daveans.frequency.core.design.component.pullLead
import com.daveans.frequency.core.design.component.pullRipple
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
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
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.without
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

sealed interface HomeFeed {
    data object Loading : HomeFeed
    data object Failed : HomeFeed
    data class Loaded(val page: HomePage) : HomeFeed
}

data class HomeUiState(
    val feed: HomeFeed = HomeFeed.Loading,
    /** The mix or playlist on the card at the top, picked at random from the feed. */
    val featured: PlaylistItem? = null,
    /** The chips YouTube offers, kept while a filtered Home loads. */
    val chips: List<HomeChip> = emptyList(),
    /** The selected chip's params, or null for All. */
    val selected: String? = null,
    /** A pull to refresh is loading; the feed stays on screen. */
    val refreshing: Boolean = false,
    /** More shelves further down Home are loading. */
    val loadingMore: Boolean = false,
)

/** Shelves Frequency builds itself from what was played on this phone. */
data class PersonalShelves(
    /** Songs like several recent plays, blended. */
    val recommended: Shelf? = null,
    /** Songs like the most recent play, [latest]. */
    val becauseYouPlayed: Shelf? = null,
    val latest: Song? = null,
) {
    /** Without what was marked "Not interested" since these were built. */
    fun without(hidden: NotInterested) = PersonalShelves(
        recommended = recommended?.without(hidden)?.takeIf { it.items.isNotEmpty() },
        becauseYouPlayed = becauseYouPlayed?.takeUnless { latest != null && hidden.hides(latest) }
            ?.without(hidden)?.takeIf { it.items.isNotEmpty() },
        latest = latest,
    )
}

class HomeViewModel(
    private val youTube: YouTubeMusic,
    library: LibraryRepository,
    private val notInterested: () -> NotInterested,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    val recent: StateFlow<List<Song>> = library.recentlyPlayed(RECENT_LIMIT)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _personal = MutableStateFlow(personalCache?.takeIf { System.currentTimeMillis() - it.first < CACHE_MS }?.second ?: PersonalShelves())
    val personal: StateFlow<PersonalShelves> = _personal.asStateFlow()

    private var moreJob: Job? = null
    private val featuredMix = FeaturedMix()

    init {
        load(null)
        viewModelScope.launch { renewFeaturedOnReturn() }
        viewModelScope.launch {
            // Builds once there is something played; kept for the same 30 minutes as Home.
            if (_personal.value.recommended != null) return@launch
            buildPersonal(library.recentlyPlayed(RECENT_LIMIT).first { it.without(notInterested()).isNotEmpty() })
        }
    }

    /**
     * This state with [page] loaded, and the card at the top filled from it. The card keeps what
     * it shows until there is a new pick; [settled] means the shelves Home starts with are all in.
     */
    private fun HomeUiState.showing(
        page: HomePage,
        settled: Boolean = page.continuation == null || page.shelves.size >= EAGER_SHELVES,
    ) = copy(feed = HomeFeed.Loaded(page), featured = featuredMix.of(selected, page.shelves, settled) ?: featured)

    /** Opening the app again picks another mix, unless it was only left for a moment. */
    private suspend fun renewFeaturedOnReturn() {
        var leftAt: Long? = null
        ProcessLifecycleOwner.get().lifecycle.currentStateFlow.collect { app ->
            if (!app.isAtLeast(Lifecycle.State.STARTED)) {
                leftAt = leftAt ?: SystemClock.elapsedRealtime()
                return@collect
            }
            val away = leftAt?.let { SystemClock.elapsedRealtime() - it } ?: return@collect
            leftAt = null
            if (away < AWAY_MS) return@collect
            featuredMix.renewAll()
            _state.update { now -> (now.feed as? HomeFeed.Loaded)?.let { now.showing(it.page, settled = !now.loadingMore) } ?: now }
        }
    }

    /** Built from what was played lately, except what the person has since marked "Not interested". */
    private suspend fun buildPersonal(played: List<Song>) {
        val recent = played.without(notInterested()).ifEmpty { return }
        val shelves = runCatching { personalShelves(recent) }.getOrNull() ?: return
        personalCache = System.currentTimeMillis() to shelves
        _personal.value = shelves
    }

    /**
     * "Because you played" is the radio of the latest song. "Recommended for you" blends the radios
     * of up to three other recent songs by different artists, leaving out what was just played.
     */
    private suspend fun personalShelves(recent: List<Song>): PersonalShelves = coroutineScope {
        val played = recent.mapTo(HashSet()) { it.id }
        val latest = recent.first()
        val artistOf = { song: Song -> song.artists.firstOrNull()?.name ?: song.id }
        val others = recent.drop(1).filter { artistOf(it) != artistOf(latest) }.distinctBy(artistOf).take(3)
            .ifEmpty { recent.drop(1).take(1) }
        val latestRadio = async { radioOf(latest) }
        val otherRadios = others.map { async { radioOf(it) } }.awaitAll()
        val because = latestRadio.await().filter { it.id !in played }.take(PERSONAL_SIZE)

        val blended = LinkedHashMap<String, Song>()
        val sources = otherRadios.ifEmpty { listOf(latestRadio.await().drop(PERSONAL_SIZE)) }
        val skip = if (otherRadios.isEmpty()) played else played + because.map { it.id }
        var i = 0
        while (blended.size < RECOMMENDED_SIZE && sources.any { i < it.size }) {
            sources.forEach { radio -> radio.getOrNull(i)?.takeIf { it.id !in skip }?.let { blended.putIfAbsent(it.id, it) } }
            i++
        }
        PersonalShelves(
            recommended = blended.values.toList().takeIf { it.isNotEmpty() }?.let { songs ->
                Shelf(title = "", items = songs.map(::SongItem))
            },
            becauseYouPlayed = because.takeIf { it.isNotEmpty() && otherRadios.isNotEmpty() }?.let { songs ->
                Shelf(title = latest.title, items = songs.map(::SongItem))
            },
            latest = latest,
        )
    }

    private suspend fun radioOf(song: Song): List<Song> {
        val first = runCatching { youTube.radio(song.id) }.getOrNull() ?: return emptyList()
        // One more page when the first is short, so the shelves and their See all are full.
        val more = first.continuation?.takeIf { first.items.size < RECOMMENDED_SIZE }
            ?.let { runCatching { youTube.nextContinuation(it).items }.getOrNull() }
            .orEmpty()
        return (first.items + more).distinctBy { it.id }.without(notInterested())
    }

    /**
     * Loads the next page of shelves further down Home, if there is one. Right after Home loads
     * it keeps going until there are [EAGER_SHELVES] shelves, so Home is full without a scroll.
     */
    fun loadMore() {
        if (moreJob?.isActive == true || _state.value.refreshing) return
        moreJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            while (nextPage()) {
                val shown = (_state.value.feed as? HomeFeed.Loaded)?.page ?: break
                if (shown.shelves.size >= EAGER_SHELVES) break
            }
            _state.update { now ->
                val done = now.copy(loadingMore = false)
                (done.feed as? HomeFeed.Loaded)?.let { done.showing(it.page, settled = true) } ?: done
            }
        }
    }

    /** One more page of Home; false when there was none or it failed. */
    private suspend fun nextPage(): Boolean {
        val current = _state.value
        val page = (current.feed as? HomeFeed.Loaded)?.page ?: return false
        val token = page.continuation ?: return false
        val params = current.selected
        val more = runCatching { youTube.homeMore(token) }.getOrNull()
        var added = false
        _state.update { now ->
            val loaded = (now.feed as? HomeFeed.Loaded)?.page
            if (loaded == null || now.selected != params || loaded.continuation != token) return@update now
            val shelves = (loaded.shelves + more?.shelves.orEmpty()).distinctBy { it.title to it.items.firstOrNull()?.id }
            added = shelves.size > loaded.shelves.size
            // A failed or empty page ends the feed; pull to refresh starts over.
            val next = loaded.copy(shelves = shelves, continuation = more?.continuation?.takeIf { added })
            cache[params.orEmpty()] = (cache[params.orEmpty()]?.first ?: System.currentTimeMillis()) to next
            now.showing(next)
        }
        return added
    }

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
            if (page != null) {
                moreJob?.cancel()
                featuredMix.renew(params)
            }
            _state.update {
                if (page != null && it.selected == params) {
                    it.showing(page).copy(chips = page.chips.ifEmpty { it.chips }, refreshing = false, loadingMore = false)
                } else {
                    it.copy(refreshing = false)
                }
            }
            if (page != null) loadMore()
            recent.value.takeIf { it.isNotEmpty() }?.let { buildPersonal(it) }
        }
    }

    private fun load(params: String?, force: Boolean = false) {
        val cached = cache[params.orEmpty()]?.takeIf { !force && System.currentTimeMillis() - it.first < CACHE_MS }
        moreJob?.cancel()
        if (cached != null) {
            _state.update { it.copy(featured = null, selected = params, chips = it.chips.ifEmpty { cached.second.chips }, loadingMore = false).showing(cached.second) }
            loadMore()
            return
        }
        _state.update { it.copy(feed = HomeFeed.Loading, featured = null, selected = params, loadingMore = false) }
        viewModelScope.launch {
            val result = runCatching { youTube.home(params) }
            result.getOrNull()?.let { cache[params.orEmpty()] = System.currentTimeMillis() to it }
            _state.update { current ->
                if (current.selected != params) return@update current
                result.fold(
                    onSuccess = { page -> current.showing(page).copy(chips = page.chips.ifEmpty { current.chips }) },
                    onFailure = { current.copy(feed = HomeFeed.Failed) },
                )
            }
            if (result.isSuccess) loadMore()
        }
    }

    private companion object {
        /** Home is cached for 30 minutes, so switching tabs never reloads it. */
        const val CACHE_MS = 30 * 60 * 1000L

        /** Away from the app for less than this, the card at the top of Home stays as it was. */
        const val AWAY_MS = 5 * 60 * 1000L
        val cache = ConcurrentHashMap<String, Pair<Long, HomePage>>()

        @Volatile
        var personalCache: Pair<Long, PersonalShelves>? = null

        /** Home keeps loading pages on its own until it has this many shelves. */
        const val EAGER_SHELVES = 12
        const val PERSONAL_SIZE = 25
        const val RECOMMENDED_SIZE = 40
    }
}

/**
 * Home: the brand, greeting, mood chips from YouTube Music, a card with a random mix, Jump back in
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
    val played by viewModel.recent.collectAsStateWithLifecycle()
    val built by viewModel.personal.collectAsStateWithLifecycle()
    // Marking something "Not interested" takes it off Home at once; Undo brings it back.
    val hidden = LocalNotInterested.current
    val recent = remember(played, hidden) { played.without(hidden) }
    val personal = remember(built, hidden) { built.without(hidden) }
    val page = (state.feed as? HomeFeed.Loaded)?.page
    val shelves = remember(page, hidden) { page?.shelves.orEmpty().without(hidden) }
    val listState = rememberPageListState(ready = page != null)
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
    // Near the bottom, load the next page of shelves.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { viewModel.loadMore() }
    }
    val recommended = personal.recommended?.copy(title = stringResource(R.string.home_recommended))
    val because = personal.becauseYouPlayed?.let { it.copy(title = stringResource(R.string.home_because_you_played, it.title)) }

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
                    loading = state.feed is HomeFeed.Loading,
                    loaded = state.feed is HomeFeed.Loaded,
                )
                AccountAvatarButton(
                    contentDescription = stringResource(R.string.account_menu),
                    onClick = onOpenAccount,
                )
            }
        }
        item(key = "greeting") {
            // The lead ends with the text: the space under it is room for the categories to bounce into.
            Column(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = 12.dp).then(pullLead())) {
                Text(greeting, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.textSecondary)
                Text(stringResource(R.string.home_title), style = FrequencyTheme.type.display, color = FrequencyTheme.colors.text)
            }
        }
        if (state.chips.isNotEmpty()) {
            item(key = "chips") {
                // The categories bounce in one by one the first time they show, and ripple with every pull.
                BounceInPage(ready = true, rise = MenuRise) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = pad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FrequencyChip(
                                label = stringResource(R.string.home_mood_all),
                                selected = state.selected == null,
                                onClick = { viewModel.select(null) },
                                modifier = Modifier.bounceIn(0).then(pullRipple(0)),
                            )
                        }
                        itemsIndexed(state.chips.distinctBy { it.title }, key = { _, chip -> chip.title }) { index, chip ->
                            FrequencyChip(
                                label = chip.title,
                                selected = chip.params != null && chip.params == state.selected,
                                onClick = { viewModel.select(chip.params) },
                                modifier = Modifier.bounceIn(index + 1).then(pullRipple(index + 1)),
                            )
                        }
                    }
                }
            }
        }

        val feed = state.feed
        val mix = state.featured

        when {
            // Also while the first shelves have too few mixes to choose from, and more are on the way.
            feed is HomeFeed.Loading || (mix == null && state.loadingMore) -> item(key = "hero-loading") {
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
                // Three tiles fill the width (more of them on a wide screen); the rest scroll sideways,
                // with the next one peeking in.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val across = (maxWidth / 128.dp).toInt().coerceAtLeast(3)
                    val tile = if (recent.size > across) {
                        (maxWidth - pad - 12.dp * across) / (across + 0.3f)
                    } else {
                        (maxWidth - pad * 2 - 12.dp * (across - 1)) / across
                    }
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

        if (recommended != null) {
            item(key = "recommended") {
                ShelfRow(
                    shelf = recommended,
                    onItemClick = { actions.open(it, recommended.items, source.copy(title = recommended.title)) },
                    onItemLongClick = actions::longPress,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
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
                if (shelves.isEmpty()) {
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
                // "Because you played" goes in after YouTube Music's first two shelves.
                val rows = shelves.toMutableList().apply {
                    if (because != null) add(minOf(2, size), because)
                }
                itemsIndexed(rows, key = { i, shelf -> "shelf-$i-${shelf.title}" }) { _, shelf ->
                    ShelfRow(
                        shelf = shelf,
                        onItemClick = { actions.open(it, shelf.items, source.copy(title = shelf.title)) },
                        onItemLongClick = actions::longPress,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                if (state.loadingMore) {
                    item(key = "more-loading") { ShelfPlaceholder() }
                }
            }
        }
    }
    }
}

/** The featured mix card: cover, title, subtitle and a round play button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixCard(item: PlaylistItem, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    val coverUrl = resizeThumbnail(item.thumbnailUrl, 300)
    val source = rememberPageSource(14.dp, coverUrl = coverUrl)
    Row(
        modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .background(colors.surface)
            .combinedClickable(onClick = source.opening(onOpen), onLongClick = { actions.longPress(item) })
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(
            coverUrl,
            source.modifier.nowPlayingGlow(14.dp) { it.isItem(item) },
            size = 92.dp,
            shape = FrequencyShapes.Small,
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = FrequencyTheme.type.section, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DetailsText(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary)
        }
        FilledRoundButton(
            icon = Icons.Rounded.PlayArrow,
            contentDescription = stringResource(R.string.home_play_mix, item.title),
            onClick = onPlay,
            size = 52.dp,
            iconSize = 28.dp,
        )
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
