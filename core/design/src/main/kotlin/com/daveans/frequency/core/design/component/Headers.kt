package com.daveans.frequency.core.design.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyTheme

/**
 * The title row of a tab: an optional small brand mark, a big ExtraBold title, then actions
 * (the account photo is always last). While [loading], the logo's colours flow through the
 * title, as they do through Home's wordmark.
 */
@Composable
fun TabHeader(
    title: String,
    modifier: Modifier = Modifier,
    showMark: Boolean = true,
    loading: Boolean = false,
    /** Fills the room between the title and the actions, on a phone held sideways. */
    beside: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        // Inside a RefreshBox, a pull opens a space under this row for the logo.
        modifier = pullHeaderSpace().then(modifier).fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showMark) {
            BrandMark(size = 34.dp)
            Spacer(Modifier.width(10.dp))
        }
        Box(if (beside == null) Modifier.weight(1f) else Modifier) {
            Text(
                text = title,
                style = FrequencyTheme.type.display,
                color = FrequencyTheme.colors.text,
                modifier = pullTitleSlide().semantics { heading() }.then(brandFlow(loading)),
            )
        }
        if (beside != null) Box(Modifier.weight(1f).padding(start = 20.dp, end = 8.dp)) { beside() }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Back arrow and a title, for pages opened from a tab (Settings and its pages). */
@Composable
fun PageHeader(
    title: String,
    backDescription: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FrequencyIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = backDescription,
            onClick = onBack,
        )
        Text(
            text = title,
            style = FrequencyTheme.type.title,
            color = FrequencyTheme.colors.text,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** A section heading with an optional action on the right, e.g. "Recent searches · Clear all". */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = FrequencyTheme.type.section,
            color = FrequencyTheme.colors.text,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        action?.invoke()
    }
}
