package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.daveans.frequency.core.database.DownloadRepository
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.innertube.YouTubeMusic
import kotlinx.coroutines.flow.StateFlow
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
        AlbumScreen(id = entry.toRoute<AlbumRoute>().id, deps = deps, onBack = onBack)
    }
    composable<ArtistRoute> { entry ->
        ArtistScreen(id = entry.toRoute<ArtistRoute>().id, deps = deps, onBack = onBack)
    }
    composable<PlaylistRoute> { entry ->
        PlaylistScreen(id = entry.toRoute<PlaylistRoute>().id, deps = deps, onBack = onBack, onFindMusic = onFindMusic)
    }
    composable<MoodRoute> { entry ->
        val route = entry.toRoute<MoodRoute>()
        MoodScreen(route = route, deps = deps, onBack = onBack)
    }
    composable<ShelfRoute> { entry ->
        ShelfScreen(route = entry.toRoute<ShelfRoute>(), deps = deps, onBack = onBack)
    }
    composable<HistoryRoute> {
        HistoryScreen(deps = deps, onBack = onBack, onFindMusic = onFindMusic)
    }
    composable<DownloadsRoute> {
        DownloadsScreen(deps = deps, onBack = onBack, onFindMusic = onFindMusic)
    }
}

/** Loading, loaded or failed: what every page that reads YouTube goes through. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/**
 * The frame of a page opened from a tab: back (and optional actions) at the top, then a list
 * padded so its last row clears the dock.
 */
@Composable
internal fun PageFrame(
    onBack: () -> Unit,
    title: String? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val pad = FrequencyDimens.ScreenPadding
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = pad, end = pad, bottom = LocalDockClearance.current + 24.dp),
        ) {
            item(key = "page-top") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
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
