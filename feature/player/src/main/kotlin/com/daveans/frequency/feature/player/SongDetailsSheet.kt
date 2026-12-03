package com.daveans.frequency.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

/** Song details: the stream's format and quality, the method that played it, and its loudness. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongDetailsSheet(viewModel: PlayerViewModel, downloaded: Boolean, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = FrequencyTheme.colors
    val song = state.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(stringResource(R.string.details_title), style = FrequencyTheme.type.title, color = colors.text)
            if (song != null) {
                Text(song.title, style = FrequencyTheme.type.caption, color = colors.textSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            }
            val stream = state.stream
            if (stream != null) {
                DetailRow(stringResource(R.string.details_format), stream.codec)
                if (stream.bitrate > 0) DetailRow(stringResource(R.string.details_bitrate), stringResource(R.string.details_kbps, stream.kbps))
                if (stream.source.isNotBlank()) DetailRow(stringResource(R.string.details_source), stream.source)
                stream.loudnessDb?.let { DetailRow(stringResource(R.string.details_loudness), stringResource(R.string.details_loudness_value, it)) }
            } else {
                Text(
                    stringResource(
                        when {
                            downloaded -> R.string.details_saved
                            state.error != null -> R.string.details_not_playing
                            else -> R.string.details_loading
                        },
                    ),
                    style = FrequencyTheme.type.body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            if (song != null) DetailRow(stringResource(R.string.details_id), song.id)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = FrequencyTheme.type.body, color = FrequencyTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text)
    }
}
