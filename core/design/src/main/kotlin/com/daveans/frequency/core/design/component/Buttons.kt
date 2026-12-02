package com.daveans.frequency.core.design.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

private val ButtonPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)

/** The main action on a screen: a black pill in light mode, white in dark. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = FrequencyTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = FrequencyShapes.Pill,
        contentPadding = ButtonPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.text,
            contentColor = colors.background,
            disabledContainerColor = colors.surface,
            disabledContentColor = colors.textSecondary,
        ),
        modifier = modifier.heightIn(min = FrequencyDimens.MinTouchTarget),
    ) {
        Text(text, style = FrequencyTheme.type.bodyStrong)
    }
}

/** A secondary action: an outlined pill. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = FrequencyTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = FrequencyShapes.Pill,
        contentPadding = ButtonPadding,
        border = BorderStroke(1.dp, colors.divider),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
        modifier = modifier.heightIn(min = FrequencyDimens.MinTouchTarget),
    ) {
        Text(text, style = FrequencyTheme.type.bodyStrong)
    }
}

/** A quiet text action, e.g. "Clear all". */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = FrequencyDimens.MinTouchTarget),
        colors = ButtonDefaults.textButtonColors(contentColor = FrequencyTheme.colors.textSecondary),
    ) {
        Text(text, style = FrequencyTheme.type.label)
    }
}
