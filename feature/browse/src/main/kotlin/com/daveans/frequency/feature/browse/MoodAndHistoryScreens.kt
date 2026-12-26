package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.core.design.component.EmptyState
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.FrequencyMenu
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.StatusBanner
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.ShelfPlaceholder
import com.daveans.frequency.core.design.music.ShelfRow
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.SongOptionExtra
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.innertube.MoodCategory
import com.daveans.frequency.core.innertube.MoodPage
import com.daveans.frequency.core.model.HistoryEntry
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.without
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// ---- a mood or genre ----

internal class MoodViewModel(private val route: MoodRoute, private val deps: BrowseDependencies) : ViewModel() {
    private val loader = PageLoader(viewModelScope) {
        deps.youTube.moodPage(MoodCategory(route.title, null, route.browseId, route.params))
    }
    val page: StateFlow<Load<MoodPage>> = loader.page
    val refreshing: StateFlow<Boolean> = loader.refreshing

    init { load() }

    fun load() = loader.load()

    fun refresh() = loader.refresh()
}

@Composable
internal fun MoodScreen(route: MoodRoute, deps: BrowseDependencies, onBack: () -> Unit) {
    val viewModel = viewModel(key = "mood-${route.browseId}-${route.params}") { MoodViewModel(route, deps) }
    val loaded by viewModel.page.collectAsStateWithLifecycle()
    val load = loaded.onceOpened()
    val actions = LocalMusicActions.current
    val title = (load as? Load.Ready)?.value?.title?.ifBlank { null } ?: route.title
    val source = QueueSource(title, QueueSource.Kind.Mood, null)
    val hidden = LocalNotInterested.current

    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    PageFrame(onBack = onBack, ready = load is Load.Ready, title = title, refreshing = refreshing, onRefresh = viewModel::refresh) {
        when (val state = load) {
            Load.Loading -> items(3) { ShelfPlaceholder(horizontalPadding = 0.dp) }
            Load.Failed -> item {
                ErrorState(stringResource(R.string.browse_load_failed), stringResource(R.string.browse_try_again), viewModel::load)
            }
            is Load.Ready -> state.value.shelves.without(hidden).forEachIndexed { i, shelf ->
                item(key = "shelf-$i") {
                    ShelfRow(
                        shelf = shelf,
                        onItemClick = { actions.open(it, shelf.items, source) },
                        onItemLongClick = actions::longPress,
                        horizontalPadding = 0.dp,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
            }
        }
    }
}

// ---- listening history ----

internal class HistoryViewModel(private val deps: BrowseDependencies) : ViewModel() {
    val history: StateFlow<List<HistoryEntry>?> =
        deps.library.history().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val paused: StateFlow<Boolean> = deps.historyPaused

    fun remove(entry: HistoryEntry) = viewModelScope.launch { deps.library.removeFromHistory(entry) }
    fun restore(entry: HistoryEntry) = viewModelScope.launch { deps.library.restoreToHistory(entry) }
    fun clear() = viewModelScope.launch { deps.library.clearHistory() }
    fun setPaused(paused: Boolean) = deps.setHistoryPaused(paused)
}

@Composable
internal fun HistoryScreen(deps: BrowseDependencies, onBack: () -> Unit, onFindMusic: () -> Unit) {
    val viewModel = viewModel { HistoryViewModel(deps) }
    val history by viewModel.history.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()
    val actions = LocalMusicActions.current
    var showMenu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val removeLabel = stringResource(R.string.history_remove)
    val removedLabel = stringResource(R.string.history_removed)
    val today = stringResource(R.string.history_today)
    val yesterday = stringResource(R.string.history_yesterday)
    val title = stringResource(R.string.history_title)

    PageFrame(
        onBack = onBack,
        ready = history != null,
        title = title,
        actions = {
            Box {
                FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.browse_more), { showMenu = true })
                FrequencyMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (paused) R.string.history_resume else R.string.history_pause)) },
                        onClick = { showMenu = false; viewModel.setPaused(!paused) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.history_clear_all)) },
                        enabled = !history.isNullOrEmpty(),
                        onClick = { showMenu = false; confirmClear = true },
                    )
                }
            }
        },
    ) {
        if (paused) {
            item(key = "paused") { StatusBanner(stringResource(R.string.history_paused_banner), Modifier.padding(bottom = 8.dp)) }
        }
        val entries = history ?: return@PageFrame
        if (entries.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    message = stringResource(R.string.history_empty),
                    actionLabel = stringResource(R.string.browse_find_music),
                    onAction = onFindMusic,
                )
            }
            return@PageFrame
        }
        val songs = entries.map { it.song }
        val source = QueueSource(title, QueueSource.Kind.History)
        var index = 0
        var step = 0
        entries.groupBy { dayLabel(it.playedAt, today, yesterday) }.forEach { (day, rows) ->
            val dayStep = step++
            item(key = "day-$day") { SectionHeader(day, Modifier.bounceIn(dayStep)) }
            rows.forEach { entry ->
                val position = index++
                val rowStep = step++
                item(key = "h-${entry.id}") {
                    SongListRow(
                        song = entry.song,
                        modifier = Modifier.bounceIn(rowStep),
                        onClick = { actions.play(songs, position, source) },
                        onMore = {
                            actions.showSongOptions(
                                entry.song,
                                listOf(
                                    SongOptionExtra(removeLabel, Icons.Rounded.DeleteOutline) {
                                        viewModel.remove(entry)
                                        actions.showMessage(removedLabel) { viewModel.restore(entry) }
                                    },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear_title)) },
            text = { Text(stringResource(R.string.history_clear_body)) },
            confirmButton = {
                PrimaryButton(stringResource(R.string.history_clear), { confirmClear = false; viewModel.clear() })
            },
            dismissButton = { QuietButton(stringResource(R.string.browse_cancel), { confirmClear = false }) },
            containerColor = FrequencyTheme.colors.sheet,
        )
    }
}

private fun dayLabel(at: Long, today: String, yesterday: String): String {
    val then = Calendar.getInstance().apply { timeInMillis = at }
    val now = Calendar.getInstance()
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(then, now)) return today
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (sameDay(then, now)) return yesterday
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
}
