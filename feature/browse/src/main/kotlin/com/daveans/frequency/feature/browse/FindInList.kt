package com.daveans.frequency.feature.browse

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Song

/** Whether a song matches a "Find in …" search: its title, artists or album. */
internal fun Song.matches(query: String): Boolean {
    val q = query.trim()
    return q.isEmpty() || title.contains(q, true) || artistsText.contains(q, true) || album?.title?.contains(q, true) == true
}

/** The list key of the item that holds a [FindInListRow], which is how the row finds itself in the list. */
internal const val FIND_KEY = "find"

/**
 * "Find in …" over a list of songs: a quiet button that opens a search field (focused, with the
 * keyboard up) which filters the list as you type. Opening it moves the field to the top of
 * [listState]'s list, clear of the keyboard, with the matches under it; [findSpace] keeps it
 * there. The row's item must have the key [FIND_KEY]. [trailing] holds extra tools such as Sort.
 */
@Composable
internal fun FindInListRow(
    listState: LazyListState,
    label: String,
    query: String,
    onQueryChange: (String) -> Unit,
    finding: Boolean,
    onFindingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    // Opened, the field sits at the top of the list, so it keeps a little off the edge.
    Row(modifier.fillMaxWidth().padding(top = if (finding) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        if (finding) {
            val focus = remember { FocusRequester() }
            // Only when it opens: not on scrolling back up to it, or on Back from another page.
            var opened by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                if (opened) return@LaunchedEffect
                opened = true
                runCatching { focus.requestFocus() }
                listState.bringFindToTop()
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = { Text(label) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            FrequencyIconButton(Icons.Rounded.Close, stringResource(R.string.browse_cancel), {
                onQueryChange("")
                onFindingChange(false)
            })
        } else {
            TextButton(
                onClick = { onFindingChange(true) },
                colors = ButtonDefaults.textButtonColors(contentColor = FrequencyTheme.colors.textSecondary),
                modifier = Modifier.heightIn(min = FrequencyDimens.MinTouchTarget),
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(label, style = FrequencyTheme.type.label)
            }
            Box(Modifier.weight(1f))
        }
        trailing()
    }
}

/** Moves the search field to the top of the list. */
private suspend fun LazyListState.bringFindToTop() {
    val row = layoutInfo.visibleItemsInfo.firstOrNull { it.key == FIND_KEY } ?: return
    if (row.offset <= 0) return
    // The list also scrolls by itself, just enough to keep the field visible as the keyboard
    // comes up. At this priority that can't cut this move short; a touch still can.
    scroll(MutatePriority.UserInput) {
        var moved = 0f
        animate(0f, row.offset.toFloat(), animationSpec = FrequencyMotion.enter()) { value, _ -> moved += scrollBy(value - moved) }
    }
    // Exactly there, so the list holds on to the field, whatever the header above it does.
    scrollToItem(row.index)
}

/**
 * Goes last in a list with a [FindInListRow]: room under a short list of matches while finding.
 * Without it the list would get too short to scroll as you type, and the field would drop back
 * down the page. [rows] is how many matches are shown.
 */
internal fun LazyListScope.findSpace(finding: Boolean, rows: Int) {
    if (!finding) return
    item(key = "find-space") {
        Spacer(
            Modifier
                .layout { measurable, constraints ->
                    // As tall as the list, less the rows already in it.
                    val space = measurable.measure(constraints)
                    layout(space.width, (space.height - rows * MIN_ROW_HEIGHT.roundToPx()).coerceAtLeast(0)) {}
                }
                .fillParentMaxHeight(),
        )
    }
}

/** No song or video row is shorter than this. */
private val MIN_ROW_HEIGHT = 56.dp
