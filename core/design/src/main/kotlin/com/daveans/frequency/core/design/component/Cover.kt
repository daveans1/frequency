package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme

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
    /** Tried when [url] fails, for example when a video has no max-resolution frame. */
    fallbackUrl: String? = null,
    /** The same image at another size, shown while [url] loads if it's still in memory. */
    previewUrl: String? = null,
) {
    val sized = if (size != null) modifier.size(size) else modifier
    if (url == null) {
        CoverPlaceholder(modifier = sized, size = size ?: 56.dp, shape = shape)
        return
    }
    Box(sized.clip(shape)) {
        var state by remember(url) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
        AsyncImage(
            model = if (previewUrl == null) {
                url
            } else {
                ImageRequest.Builder(LocalPlatformContext.current).data(url).placeholderMemoryCacheKey(previewUrl).build()
            },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onState = { state = it },
            modifier = Modifier.fillMaxSize(),
        )
        val now = state
        when {
            now is AsyncImagePainter.State.Success || now.painter != null -> Unit
            now is AsyncImagePainter.State.Error && fallbackUrl != null && fallbackUrl != url ->
                Cover(fallbackUrl, Modifier.fillMaxSize(), size = null, shape = shape)
            else -> CoverPlaceholder(Modifier.fillMaxSize(), size = size ?: 56.dp, shape = shape)
        }
    }
}

/**
 * A wash of a cover's colours, to lie behind its card: the cover at a handful of pixels, stretched
 * until only the colours are left, under a veil of [veil] that keeps text on it readable. Nothing
 * is blurred, so it costs no more than a plain picture.
 */
@Composable
fun CoverWash(url: String?, modifier: Modifier = Modifier, veil: Color = FrequencyTheme.colors.surface) {
    Box(modifier) {
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current)
                    .data(resizeThumbnail(url, WASH_PIXELS))
                    .size(WASH_PIXELS)
                    .precision(Precision.EXACT)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Stronger where the words are.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(veil.copy(alpha = 0.62f), veil.copy(alpha = 0.84f)))))
    }
}

private const val WASH_PIXELS = 6

/** A small widescreen frame of a video, for rows; every video has one. */
fun videoThumbnail(videoId: String): String = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

/** YouTube thumbnails come in many sizes; ask for one close to what is drawn. */
fun resizeThumbnail(url: String?, px: Int): String? {
    if (url == null) return null
    val googleSized = Regex("=w\\d+-h\\d+")
    val googleSquare = Regex("=s\\d+(?=-|$)")
    return when {
        googleSized.containsMatchIn(url) -> url.replace(googleSized, "=w$px-h$px")
        googleSquare.containsMatchIn(url) -> url.replace(googleSquare, "=s$px")
        else -> url
    }
}

/**
 * The sharpest version of a cover for the full player: album art at [px], or for a video
 * thumbnail (i.ytimg.com) its max-resolution frame, which not every video has, so callers pass
 * the original as a fallback.
 */
fun largeThumbnail(url: String?, px: Int = 1080): String? {
    if (url == null) return null
    val video = Regex("(/vi(?:_webp)?/[^/]+/)(?:default|mqdefault|hqdefault|sddefault|hq720|maxresdefault)\\.(?:jpg|webp)[^/]*$")
    return if (video.containsMatchIn(url)) {
        url.replace(video) { it.groupValues[1].replace("/vi_webp/", "/vi/") + "maxresdefault.jpg" }
    } else {
        resizeThumbnail(url, px)
    }
}
