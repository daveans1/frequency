package com.daveans.frequency.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.theme.FrequencyTheme

/**
 * What an update brings, from every version since the installed one: what's new first, then what's
 * better, then what's fixed. A long list starts short, so the Update button stays near.
 */
@Composable
internal fun WhatsNew(update: AppUpdate, modifier: Modifier = Modifier) {
    if (update.notes.isEmpty()) return
    val colors = FrequencyTheme.colors
    var showAll by rememberSaveable(update.versionName) { mutableStateOf(false) }
    val groups = whatsNewGroups(update.notes, showAll)
    Column(modifier.fillMaxWidth()) {
        Text(
            update.notesSince?.let { stringResource(R.string.about_update_whats_new_since, it) }
                ?: stringResource(R.string.about_update_whats_new),
            style = FrequencyTheme.type.bodyStrong,
            color = colors.text,
            modifier = Modifier.semantics { heading() },
        )
        groups.forEach { (kind, notes) ->
            Text(
                stringResource(
                    when (kind) {
                        ReleaseNoteKind.New -> R.string.about_update_notes_new
                        ReleaseNoteKind.Improved -> R.string.about_update_notes_improved
                        ReleaseNoteKind.Fixed -> R.string.about_update_notes_fixed
                    },
                ),
                style = FrequencyTheme.type.label,
                color = colors.accentStrong,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp).semantics { heading() },
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                notes.forEach { Text(it.text, style = FrequencyTheme.type.body, color = colors.textSecondary) }
            }
        }
        if (groups.sumOf { it.second.size } < update.notes.size) {
            QuietButton(
                stringResource(R.string.about_update_notes_all, update.notes.size),
                onClick = { showAll = true },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

/** Changes shown before "Show all". */
private const val SHORT_LIST = 5

/** [notes] by kind, in the order of [ReleaseNoteKind]. Unless [showAll], only the first few. */
internal fun whatsNewGroups(notes: List<ReleaseNote>, showAll: Boolean): List<Pair<ReleaseNoteKind, List<ReleaseNote>>> {
    val sorted = notes.sortedBy { it.kind }
    // A button that reveals a single line isn't worth its space.
    val shown = if (showAll || sorted.size <= SHORT_LIST + 1) sorted else sorted.take(SHORT_LIST)
    return shown.groupBy { it.kind }.toList()
}
