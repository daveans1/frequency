package com.daveans.frequency.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.LocalRowInset
import com.daveans.frequency.core.design.component.PageHeader
import com.daveans.frequency.core.design.component.RefreshBox
import com.daveans.frequency.core.design.component.pullLead
import com.daveans.frequency.core.design.component.rememberPageListState
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * The Settings layout (David, 13 December 2026): each page is a few small groups. A group has a
 * short grey label, its rows on one rounded card with hairlines between them, and an optional
 * note under the card. Rows keep their own keys, so search can scroll to one and light it up.
 */

/** Space between a card's edge and the words in its rows. */
internal val CardInset = 16.dp
private val CardCorner = 20.dp

/**
 * A Settings page: back, title, an optional fixed [top] (the search field), then the groups.
 * [ready] is false until rows that have to be read first are there.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    focus: String? = null,
    top: (@Composable () -> Unit)? = null,
    ready: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberPageListState(ready)
    // Opened from a search result: bring that setting into view (it lights itself up).
    if (focus != null) LaunchedEffect(focus) { listState.scrollToSetting(focus) }
    // Nothing to refresh here: a pull only bounces, as on every other page.
    RefreshBox(
        refreshing = false,
        onRefresh = null,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(pullLead()) {
                PageHeader(
                    title = title,
                    backDescription = stringResource(R.string.back),
                    onBack = onBack,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (top != null) {
                    Box(Modifier.padding(start = FrequencyDimens.ScreenPadding, end = FrequencyDimens.ScreenPadding, bottom = 4.dp)) { top() }
                }
            }
            // The dock and mini player float over Settings too; the clearance keeps the last row above them.
            CompositionLocalProvider(LocalSettingFocus provides focus) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        start = FrequencyDimens.ScreenPadding,
                        end = FrequencyDimens.ScreenPadding,
                        bottom = LocalDockClearance.current + 24.dp,
                    ),
                    content = content,
                )
            }
        }
    }
}

/** Collects the rows of one group. */
internal class SettingsGroupScope {
    internal val rows = mutableListOf<Pair<String?, @Composable () -> Unit>>()

    /** One row on the card. Give [key] when search can point at it (see [SettingsIndex]). */
    fun row(key: String? = null, content: @Composable () -> Unit) {
        rows += key to content
    }
}

/**
 * A labelled group of rows on one card. [title] is the small label above it (none for the first
 * group on a page when the page title says it all); [note] is a short explanation under it.
 */
internal fun LazyListScope.settingsGroup(
    @StringRes title: Int? = null,
    @StringRes note: Int? = null,
    build: SettingsGroupScope.() -> Unit,
) {
    val rows = SettingsGroupScope().apply(build).rows
    item(contentType = "group-label") {
        if (title != null) GroupLabel(stringResource(title)) else Box(Modifier.height(12.dp))
    }
    rows.forEachIndexed { index, (key, content) ->
        item(key = key, contentType = "group-row") {
            GroupRow(first = index == 0, last = index == rows.lastIndex, key = key, content = content)
        }
    }
    if (note != null) item(contentType = "group-note") { SettingsNote(stringResource(note)) }
}

/** Plain text under a card or at the top of a page: what the settings around it do. */
@Composable
internal fun SettingsNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = FrequencyTheme.type.caption,
        color = FrequencyTheme.colors.textSecondary,
        modifier = modifier.padding(start = CardInset, end = CardInset, top = 8.dp),
    )
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = FrequencyTheme.type.label,
        color = FrequencyTheme.colors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = CardInset, end = CardInset, top = 24.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun GroupRow(first: Boolean, last: Boolean, key: String?, content: @Composable () -> Unit) {
    val colors = FrequencyTheme.colors
    val shape = RoundedCornerShape(
        topStart = if (first) CardCorner else 0.dp,
        topEnd = if (first) CardCorner else 0.dp,
        bottomStart = if (last) CardCorner else 0.dp,
        bottomEnd = if (last) CardCorner else 0.dp,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface),
    ) {
        if (!first) {
            // A hairline between rows, starting where the words start.
            Box(
                Modifier
                    .padding(start = CardInset)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.divider),
            )
        }
        CompositionLocalProvider(LocalRowInset provides CardInset) {
            val padded: @Composable () -> Unit = {
                // A little air above the first row and below the last, inside the card.
                Box(Modifier.padding(top = if (first) 4.dp else 0.dp, bottom = if (last) 4.dp else 0.dp)) { content() }
            }
            if (key != null) FocusHighlight(key, padded) else padded()
        }
    }
}

/** The key of the row being pointed at on this page, if any. */
internal val LocalSettingFocus = compositionLocalOf<String?> { null }

/** Lights a row up briefly when search opened the page to point at it. */
@Composable
private fun FocusHighlight(key: String, content: @Composable () -> Unit) {
    if (LocalSettingFocus.current != key) {
        content()
        return
    }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        glow.animateTo(1f, tween(250))
        delay(1_400)
        glow.animateTo(0f, tween(900))
    }
    val color = FrequencyTheme.colors.text
    Box(Modifier.drawBehind { drawRect(color.copy(alpha = 0.10f * glow.value)) }) { content() }
}

/** Scrolls until the row with [key] is on screen, with the row above it for context. */
internal suspend fun LazyListState.scrollToSetting(key: String) {
    snapshotFlow { layoutInfo.totalItemsCount }.first { it > 0 }
    repeat(60) {
        val info = layoutInfo
        val found = info.visibleItemsInfo.firstOrNull { it.key == key }
        if (found != null) {
            val bottom = info.viewportSize.height - info.afterContentPadding
            if (found.offset < 0 || found.offset + found.size > bottom) {
                animateScrollToItem((found.index - 1).coerceAtLeast(0))
            }
            return
        }
        val first = info.visibleItemsInfo.firstOrNull()?.index ?: return
        val last = info.visibleItemsInfo.last().index
        if (last >= info.totalItemsCount - 1 && !canScrollForward) return
        // Rows are only laid out once on screen, so step through the page until it shows up.
        scrollToItem(maxOf(last, first + 1))
        withFrameNanos { }
    }
}
