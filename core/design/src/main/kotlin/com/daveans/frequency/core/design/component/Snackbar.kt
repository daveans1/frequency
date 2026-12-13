package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app's own message bar, used for Undo messages and short tips at the bottom of the screen.
 * It is built like the dock: a rounded card in the dock colour (white with a hairline edge and a
 * soft shadow in light mode, raised grey in dark mode), the message in Inter Tight, and the
 * action in the brand accent.
 */
@Composable
fun FrequencySnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data -> FrequencySnackbar(data) }
}

@Composable
fun FrequencySnackbar(data: SnackbarData, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val type = FrequencyTheme.type
    val shape = FrequencyShapes.Card
    Row(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .shadow(
                elevation = if (colors.isDark) 6.dp else 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.18f),
            )
            .clip(shape)
            .background(colors.dock)
            .border(1.dp, colors.dockEdge, shape)
            .heightIn(min = 52.dp)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            style = type.body,
            color = colors.onDock,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
                .padding(end = 8.dp),
        )
        data.visuals.actionLabel?.let { label ->
            Text(
                label,
                style = type.label.copy(fontWeight = FontWeight.Bold),
                color = colors.brandAccent,
                modifier = Modifier
                    .clip(FrequencyShapes.Pill)
                    .clickable(role = Role.Button, onClick = data::performAction)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

/**
 * Shows one message at a time in a [FrequencySnackbarHost]: a new message replaces the one on
 * screen, and a message with an action stays [windowMs] so there's time to press Undo.
 * Sheets keep their own, because a bottom sheet covers the app's main message bar.
 */
@Stable
class FrequencyMessages internal constructor(
    val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val windowMs: Long,
) {
    private var job: Job? = null

    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        job?.cancel()
        hostState.currentSnackbarData?.dismiss()
        job = scope.launch {
            val timeout = launch {
                delay(windowMs)
                hostState.currentSnackbarData?.dismiss()
            }
            val result = hostState.showSnackbar(
                message = message,
                actionLabel = actionLabel.takeIf { onAction != null },
                duration = SnackbarDuration.Indefinite,
            )
            timeout.cancel()
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

@Composable
fun rememberFrequencyMessages(windowMs: Long = 5_000L): FrequencyMessages {
    val scope = rememberCoroutineScope()
    return remember(scope) { FrequencyMessages(SnackbarHostState(), scope, windowMs) }
}
