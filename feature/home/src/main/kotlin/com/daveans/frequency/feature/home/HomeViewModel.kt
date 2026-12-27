package com.daveans.frequency.feature.home

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.innertube.HomeChip
import com.daveans.frequency.core.innertube.HomePage
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.without
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A chip at the top of Home. Each one has a page of its own. */
@Immutable
sealed interface HomeCategory {
    val key: String

    /** Everything, starting with what the person listens to. */
    data object ForYou : HomeCategory {
        override val key = ""
    }

    /** Albums, singles and music videos that have just come out. */
    data object New : HomeCategory {
        override val key = "new"
    }

    /** One of YouTube Music's moods. */
    data class Mood(val title: String, val params: String) : HomeCategory {
        override val key get() = params
    }
}

sealed interface HomeFeed {
    data object Loading : HomeFeed
    data object Failed : HomeFeed
    data class Loaded(
        val page: HomePage,
        /** How many shelves the category starts with, once they are all in; more load further down. */
        val settled: Int? = null,
    ) : HomeFeed
}

data class HomeUiState(
    val feed: HomeFeed = HomeFeed.Loading,
    val category: HomeCategory = HomeCategory.ForYou,
    /** YouTube Music's moods, kept while a category loads. */
    val moods: List<HomeCategory.Mood> = emptyList(),
    /** The mix or playlist on the card at the top, picked at random from the feed. */
    val featured: PlaylistItem? = null,
    /** There are others to pick for the card. */
    val canSwapFeatured: Boolean = false,
    /** What Jump back in showed when the feed loaded, so the sections don't repeat it. */
    val played: Set<String> = emptySet(),
    /** A pull to refresh is loading; the feed stays on screen. */
    val refreshing: Boolean = false,
    /** More shelves further down Home are loading. */
    val loadingMore: Boolean = false,
)

class HomeViewModel(
    private val youTube: YouTubeMusic,
    private val library: LibraryRepository,
    private val notInterested: () -> NotInterested,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    val recent: StateFlow<List<Song>> = library.recentlyPlayed(RECENT_LIMIT)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null while they are being built for the first time. */
    private val _personal = MutableStateFlow(personalCache?.takeIf { System.currentTimeMillis() - it.first < CACHE_MS }?.second)
    val personal: StateFlow<PersonalShelves?> = _personal.asStateFlow()

    private var loading: Job? = null
    private var moreJob: Job? = null
    private val featuredMix = FeaturedMix()

    init {
        load(HomeCategory.ForYou)
        viewModelScope.launch { renewFeaturedOnReturn() }
        if (_personal.value == null) {
            viewModelScope.launch {
                // Nothing played yet: Home does without them until there is.
                if (library.recentlyPlayed(1).first().isEmpty()) _personal.value = PersonalShelves()
                buildPersonal(library.recentlyPlayed(RECENT_LIMIT).first { it.without(notInterested()).isNotEmpty() })
            }
            viewModelScope.launch {
                // On a slow connection the rest of Home doesn't wait for them for long.
                delay(PERSONAL_WAIT_MS)
                _personal.compareAndSet(null, PersonalShelves())
            }
        }
    }

    // ---- the card at the top ----

    /**
     * This state with [page] loaded, and the card at the top filled from it. The card keeps what
     * it shows until there is a new pick.
     */
    private fun HomeUiState.showing(page: HomePage, settled: Int?): HomeUiState = copy(
        feed = HomeFeed.Loaded(page, settled),
        featured = featuredMix.of(category.key, page.shelves, settled = settled != null) ?: featured,
        canSwapFeatured = featuredMix.choices(page.shelves).size > 1,
    )

    /** Puts another mix on the card. */
    fun swapFeatured() {
        featuredMix.renew(_state.value.category.key)
        pickFeatured()
    }

    private fun pickFeatured() = _state.update { now ->
        (now.feed as? HomeFeed.Loaded)?.let { now.showing(it.page, it.settled) } ?: now
    }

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
            pickFeatured()
        }
    }

    // ---- sections from this phone ----

    /** Built from what was played lately, except what the person has since marked "Not interested". */
    private suspend fun buildPersonal(played: List<Song>) {
        val recent = played.without(notInterested()).ifEmpty { return }
        val history = library.history(HISTORY_LIMIT).first()
        val lately = history.mapTo(HashSet()) { it.song.id }
        val artists = topArtists(history, library.savedArtists().first())
        val rediscover = library.likedSongs().first().filter { it.id !in lately }.shuffled().take(REDISCOVER_SIZE)
        val shelves = quietly { personalShelves(recent) }
        val built = (shelves ?: PersonalShelves()).copy(artists = artists, rediscover = rediscover)
        // Without a connection, they are built again the next time Home opens.
        if (shelves?.recommended != null) personalCache = System.currentTimeMillis() to built
        _personal.value = built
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
        val first = quietly { youTube.radio(song.id) } ?: return emptyList()
        // One more page when the first is short, so the shelves and their See all are full.
        val more = first.continuation?.takeIf { first.items.size < RECOMMENDED_SIZE }
            ?.let { quietly { youTube.nextContinuation(it).items } }
            .orEmpty()
        return (first.items + more).distinctBy { it.id }.without(notInterested())
    }

    // ---- the feed ----

    fun select(category: HomeCategory) {
        if (category == _state.value.category && _state.value.feed is HomeFeed.Loaded) return
        load(category)
    }

    fun retry() = load(_state.value.category, force = true)

    private fun load(category: HomeCategory, force: Boolean = false) {
        loading?.cancel()
        moreJob?.cancel()
        val cached = cache[category.key]?.takeIf { !force && System.currentTimeMillis() - it.first < CACHE_MS }?.second
        _state.update {
            val next = it.copy(feed = HomeFeed.Loading, category = category, featured = null, refreshing = false, loadingMore = false)
            if (cached == null) next else next.copy(moods = it.moods.ifEmpty { moodsOf(cached) }).showing(cached, cached.shelves.size)
        }
        loading = viewModelScope.launch {
            val played = library.recentlyPlayed(RECENT_LIMIT).first().mapTo(HashSet()) { it.id }
            _state.update { it.copy(played = played) }
            if (cached != null) return@launch
            val page = fetch(category) { first ->
                _state.update { it.copy(moods = moodsOf(first).ifEmpty { it.moods }).showing(first, settled = null) }
            }
            _state.update { if (page == null) it.copy(feed = HomeFeed.Failed) else it.showing(page, page.shelves.size) }
        }
    }

    /** Pull to refresh: loads the category again and swaps it in place, keeping it if the load fails. */
    fun refresh() {
        val current = _state.value
        if (current.refreshing) return
        if (current.feed !is HomeFeed.Loaded) return retry()
        loading?.cancel()
        moreJob?.cancel()
        _state.update { it.copy(refreshing = true, loadingMore = false) }
        loading = viewModelScope.launch {
            val page = fetch(current.category)
            val played = library.recentlyPlayed(RECENT_LIMIT).first()
            if (page != null) featuredMix.renew(current.category.key)
            _state.update { now ->
                val next = now.copy(refreshing = false, played = played.mapTo(HashSet()) { it.id })
                when {
                    page != null -> next.copy(moods = moodsOf(page).ifEmpty { next.moods }).showing(page, page.shelves.size)
                    // The first load was still going when this one took over from it.
                    else -> (now.feed as? HomeFeed.Loaded)?.let { next.showing(it.page, it.settled ?: it.page.shelves.size) } ?: next
                }
            }
            if (current.category == HomeCategory.ForYou && played.isNotEmpty()) buildPersonal(played)
        }
    }

    /**
     * The shelves [category] starts with, or null when it can't load. [onFirst] gets what there is
     * to show before the rest of them are in.
     */
    private suspend fun fetch(category: HomeCategory, onFirst: (HomePage) -> Unit = {}): HomePage? {
        val page = when (category) {
            HomeCategory.New -> quietly { youTube.newReleases() }?.let { new ->
                new.copy(shelves = withAlbums(new.shelves, cache[HomeCategory.ForYou.key]?.second?.shelves.orEmpty()))
            }
            else -> quietly { youTube.home((category as? HomeCategory.Mood)?.params) }?.let { first ->
                onFirst(first)
                var filled = first
                while (filled.shelves.size < EAGER_SHELVES) filled = withMore(filled) ?: break
                topUp(category, filled)
            }
        } ?: return null
        cache[category.key] = System.currentTimeMillis() to page
        return page
    }

    /** [page] with its next page of shelves, or null when there is none. */
    private suspend fun withMore(page: HomePage): HomePage? {
        val token = page.continuation ?: return null
        val more = quietly { youTube.homeMore(token) }
        val shelves = (page.shelves + more?.shelves.orEmpty()).distinctBy { it.title to it.items.firstOrNull()?.id }
        // A failed or empty page ends the feed; pull to refresh starts over.
        return if (shelves.size > page.shelves.size) page.copy(shelves = shelves, continuation = more?.continuation) else null
    }

    /**
     * YouTube Music has next to nothing for someone it doesn't know yet, in some countries. Then
     * For you gets what's trending and new, and a mood its page from Moods and genres.
     */
    private suspend fun topUp(category: HomeCategory, page: HomePage): HomePage {
        if (page.shelves.size >= FEW_SHELVES) return page
        val extra = when (category) {
            HomeCategory.ForYou -> coroutineScope {
                val chart = async { quietly { youTube.trending() } }
                val new = async { quietly { youTube.newReleases() } }
                listOfNotNull(chart.await()?.let { Shelf(title = it.title, items = it.songs.map(::SongItem), moreBrowseId = "VL" + it.playlistId.removePrefix("VL")) }) +
                    new.await()?.shelves.orEmpty()
            }
            is HomeCategory.Mood -> quietly {
                youTube.moods().flatMap { it.categories }.firstOrNull { it.title.equals(category.title, ignoreCase = true) }
                    ?.let { youTube.moodPage(it).shelves }
            }.orEmpty()
            HomeCategory.New -> emptyList()
        }
        return page.copy(shelves = page.shelves + extra.filter { it.items.isNotEmpty() })
    }

    /** Loads the next page of shelves further down Home, if there is one. */
    fun loadMore() {
        val now = _state.value
        val feed = now.feed as? HomeFeed.Loaded ?: return
        if (feed.settled == null || feed.page.continuation == null || now.refreshing || moreJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true) }
        moreJob = viewModelScope.launch {
            val next = withMore(feed.page) ?: feed.page.copy(continuation = null)
            cache[now.category.key]?.let { cache[now.category.key] = it.first to next }
            _state.update { it.showing(next, feed.settled).copy(loadingMore = false) }
        }
    }

    /** Podcasts are left out: the app doesn't play them. */
    private fun moodsOf(page: HomePage): List<HomeCategory.Mood> = page.chips.distinctBy { it.title }.mapNotNull { chip: HomeChip ->
        chip.params?.takeUnless { PODCASTS.containsMatchIn(chip.title) }?.let { HomeCategory.Mood(chip.title, it) }
    }

    /** What [block] gives, or null when it fails. A cancelled load still stops. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        /** Home is cached for 30 minutes, so switching tabs never reloads it. */
        const val CACHE_MS = 30 * 60 * 1000L

        /** Away from the app for less than this, the card at the top of Home stays as it was. */
        const val AWAY_MS = 5 * 60 * 1000L
        const val PERSONAL_WAIT_MS = 6_000L
        val cache = ConcurrentHashMap<String, Pair<Long, HomePage>>()

        @Volatile
        var personalCache: Pair<Long, PersonalShelves>? = null

        /** Home loads until it has this many shelves; the rest wait for a scroll. */
        const val EAGER_SHELVES = 12

        /** With fewer shelves than this, a category is topped up from elsewhere. */
        const val FEW_SHELVES = 3
        const val PERSONAL_SIZE = 25
        const val RECOMMENDED_SIZE = 40
        const val REDISCOVER_SIZE = 20

        /** Plays looked at for "Your artists", and for how long ago a liked song was played. */
        const val HISTORY_LIMIT = 500
        val PODCASTS = Regex("p[oó]dcast", RegexOption.IGNORE_CASE)
    }
}

/** Songs in Jump back in; the full list is in History. */
internal const val RECENT_LIMIT = 20
