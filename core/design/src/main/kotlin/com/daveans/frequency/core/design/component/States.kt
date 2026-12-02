package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

/** A grey shape in the layout of content that is still loading. No spinners. */
@Composable
fun Placeholder(modifier: Modifier = Modifier, shape: Shape = FrequencyShapes.Small) {
    Box(modifier.clip(shape).background(FrequencyTheme.colors.placeholder))
}

/** Shown when a cover is missing or still loading: a neutral tile with a music note. */
@Composable
fun CoverPlaceholder(modifier: Modifier = Modifier, size: Dp = 56.dp, shape: Shape = FrequencyShapes.Small) {
    Box(
        modifier = modifier.size(size).clip(shape).background(FrequencyTheme.colors.placeholder),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = FrequencyTheme.colors.textSecondary,
            modifier = Modifier.size(size * 0.4f),
        )
    }
}

/** One line that explains the empty screen, and one action. */
@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    detail: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .background(FrequencyTheme.colors.surface)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = FrequencyTheme.type.section,
            color = FrequencyTheme.colors.text,
            textAlign = TextAlign.Center,
        )
        if (detail != null) {
            Text(
                text = detail,
                style = FrequencyTheme.type.body,
                color = FrequencyTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null) {
            PrimaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

/** What went wrong in plain words, and Try again. */
@Composable
fun ErrorState(message: String, retryLabel: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = FrequencyTheme.type.bodyStrong,
            color = FrequencyTheme.colors.text,
            textAlign = TextAlign.Center,
        )
        SecondaryButton(text = retryLabel, onClick = onRetry)
    }
}

/** A slim banner, e.g. "You're offline. Showing downloads." */
@Composable
fun StatusBanner(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Small)
            .background(FrequencyTheme.colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = FrequencyTheme.colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(text = text, style = FrequencyTheme.type.label, color = FrequencyTheme.colors.text)
    }
}
