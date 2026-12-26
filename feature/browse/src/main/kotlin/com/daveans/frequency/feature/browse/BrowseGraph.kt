package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.daveans.frequency.core.database.DownloadRepository
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.BounceInPage
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.OpeningPage
import com.daveans.frequency.core.design.component.pageHasOpened
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.pullLead
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.YouTubeMusic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class AlbumRoute(val id: String)

@Serializable
data class ArtistRoute(val id: String)

/** A YouTube playlist, a playlist made on this phone ("local:…"), or [LIKED]. */
@Serializable
data class PlaylistRoute(val id: String) {
    companion object {
        const val LIKED = "liked"
    }
}

@Serializable
data class MoodRoute(val browseId: String, val params: String?, val title: String)

@Serializable
data object HistoryRoute

/** What the pages need from the app. */
class BrowseDependencies(
    val youTube: YouTubeMusic,
    val library: LibraryRepository,
    val downloads: DownloadRepository,
    val offlinePages: OfflinePages,
    val downloadLimitMb: StateFlow<Long>,
    val historyPaused: StateFlow<Boolean>,
    val setHistoryPaused: (Boolean) -> Unit,
)

fun NavGraphBuilder.browseGraph(
    deps: BrowseDependencies,
    onBack: () -> Unit,
    onFindMusic: () -> Unit,
) {
    composable<AlbumRoute> { entry ->
        OpeningPage(entry.id) { AlbumScreen(id = entry.toRoute<AlbumRoute>().id, deps = deps, onBack = onBack) }
    }
    composable<ArtistRoute> { entry ->
        OpeningPage(entry.id) { ArtistScreen(id = entry.toRoute<ArtistRoute>().id, deps = deps, onBack = onBack) }
    }
    composable<PlaylistRoute> { entry ->
        OpeningPage(entry.id) {
            PlaylistScreen(id = entry.toRoute<PlaylistRoute>().id, deps = deps, onBack = onBack, onFindMusic = onFindMusic)
        }
    }
    composable<MoodRoute> { entry ->
        val route = entry.toRoute<MoodRoute>()
        OpeningPage(entry.id) { MoodScreen(route = route, deps = deps, onBack = onBack) }
    }
    composable<ShelfRoute> { entry ->
        OpeningPage(entry.id) { ShelfScreen(route = entry.toRoute<ShelfRoute>(), deps = deps, onBack = onBack) }
    }
    composable<HistoryRoute> { entry ->
        OpeningPage(entry.id) { HistoryScreen(deps = deps, onBack = onBack, onFindMusic = onFindMusic) }
    }
    composable<DownloadsRoute> { entry ->
        OpeningPage(entry.id) { DownloadsScreen(deps = deps, onBack = onBack, onFindMusic = onFindMusic) }
    }
}

/** Loading, loaded or failed: what every page that reads YouTube goes through. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/** What to show of a page: its placeholder until it has finished opening, then what loaded. */
@Composable
internal fun <T> Load<T>.onceOpened(): Load<T> = if (pageHasOpened()) this else Load.Loading

/**
 * Loads one page. [load] shows a placeholder first; [refresh] (pull to refresh) keeps the page on
 * screen and swaps it in place, and keeps the old one if the new load fails.
 */
internal class PageLoader<T>(private val scope: CoroutineScope, private val fetch: suspend () -> T) {
    private val _page = MutableStateFlow<Load<T>>(Load.Loading)
    val page: StateFlow<Load<T>> = _page.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun load() {
        _page.value = Load.Loading
        scope.launch { _page.value = runCatching { fetch() }.fold({ Load.Ready(it) }, { Load.Failed }) }
    }

    fun refresh() {
        if (_refreshing.value) return
        if (_page.value !is Load.Ready) return load()
        _refreshing.value = true
        scope.launch {
            runCatching { fetch() }.onSuccess { _page.value = Load.Ready(it) }
            _refreshing.value = false
        }
    }
}

/**
 * The frame of a page opened from a tab: back (and optional actions) at the top, then a list
 * padded so its last row clears the dock. With the keyboard open, the list ends above it.
 * [ready] is false while the page only shows a placeholder; see [rememberPageListState].
 * Rows marked with bounceIn bounce in once the list is [ready], the first time the page opens.
 */
@Composable
internal fun PageFrame(
    onBack: () -> Unit,
    ready: Boolean,
    title: String? = null,
    listState: LazyListState = rememberPageListState(ready),
    actions: @Composable () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val pad = FrequencyDimens.ScreenPadding
    val frame = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).imePadding()
    // Every page bounces when pulled down; those with something to load again also refresh.
    RefreshBox(refreshing = refreshing, onRefresh = onRefresh, modifier = frame) {
        BounceInPage(ready) { PageList(listState, pad, title, onBack, actions, content) }
    }
}

@Composable
private fun PageList(
    listState: LazyListState,
    pad: Dp,
    title: String?,
    onBack: () -> Unit,
    actions: @Composable () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    run {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = pad, end = pad, bottom = LocalDockClearance.current + 24.dp),
        ) {
            item(key = "page-top") {
                Row(
                    pullLead().fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FrequencyIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.browse_back), onBack)
                    Text(
                        title.orEmpty(),
                        style = FrequencyTheme.type.title,
                        color = FrequencyTheme.colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    actions()
                }
            }
            content()
        }
    }
}
