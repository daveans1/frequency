package com.daveans.frequency.feature.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Song

/** Whether a song matches a "Find in …" search: its title, artists or album. */
internal fun Song.matches(query: String): Boolean {
    val q = query.trim()
    return q.isEmpty() || title.contains(q, true) || artistsText.contains(q, true) || album?.title?.contains(q, true) == true
}

/**
 * "Find in …" over a list of songs: a quiet button that opens a search field (focused, with the
 * keyboard up) which filters the list as you type. [trailing] holds extra tools such as Sort.
 */
@Composable
internal fun FindInListRow(
    label: String,
    query: String,
    onQueryChange: (String) -> Unit,
    finding: Boolean,
    onFindingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (finding) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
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
