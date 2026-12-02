package com.daveans.frequency.core.design.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.daveans.frequency.core.design.theme.FrequencyShapes

/**
 * Album art. While loading or when missing, the neutral music-note tile shows instead of a hole.
 * Coil decodes the image at the size it is drawn, so small rows never hold big bitmaps.
 */
@Composable
fun Cover(
    url: String?,
    modifier: Modifier = Modifier,
    size: Dp? = 56.dp,
    shape: Shape = FrequencyShapes.Small,
) {
    val sized = if (size != null) modifier.size(size) else modifier
    if (url == null) {
        CoverPlaceholder(modifier = sized, size = size ?: 56.dp, shape = shape)
        return
    }
    Box(sized.clip(shape)) {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            loading = { CoverPlaceholder(Modifier.fillMaxSize(), size = size ?: 56.dp, shape = shape) },
            error = { CoverPlaceholder(Modifier.fillMaxSize(), size = size ?: 56.dp, shape = shape) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** YouTube thumbnails come in many sizes; ask for one close to what is drawn. */
fun resizeThumbnail(url: String?, px: Int): String? {
    if (url == null) return null
    val googleSized = Regex("=w\\d+-h\\d+")
    return if (googleSized.containsMatchIn(url)) url.replace(googleSized, "=w$px-h$px") else url
}
