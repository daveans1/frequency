package com.daveans.frequency.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.daveans.frequency.core.player.NowPlaying
import com.daveans.frequency.feature.player.auraPalette
import com.daveans.frequency.feature.player.coverSwatches
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Redraws the Now playing widgets when the player reports a change: at most once a second, and
 * not at all when no widget is on the home screen. The cover is one small JPEG (about 300 px)
 * taken through the app's image cache. While a song plays, and [glowEnabled] allows, the widget
 * gets a thin glowing edge in the cover's colours: a small gradient picture made once per song.
 * A widget can't animate, so the edge holds still, and goes away on pause.
 */
class WidgetUpdater(
    private val context: Context,
    private val scope: CoroutineScope,
    private val glowEnabled: () -> Boolean = { true },
) {
    private val latest = MutableStateFlow<NowPlaying?>(null)
    private var coverUrl: String? = null
    private var coverBitmap: Bitmap? = null
    private var glowUrl: String? = null

    init {
        scope.launch {
            // A StateFlow keeps only the newest value, so a burst of skips becomes one redraw.
            latest.filterNotNull().collect { now ->
                runCatching { push(now) }
                delay(MIN_INTERVAL_MS)
            }
        }
    }

    fun publish(now: NowPlaying) {
        latest.value = now
    }

    /** Draws what's known again, for a widget that was just added. */
    fun refresh() {
        val now = latest.value ?: return
        scope.launch { runCatching { push(now) } }
    }

    private suspend fun push(now: NowPlaying) {
        val ids = GlanceAppWidgetManager(context).getGlanceIds(NowPlayingWidget::class.java)
        if (ids.isEmpty()) return
        val song = now.song
        val cover = coverFile(song?.thumbnailUrl)
        val glow = if (now.playing && glowEnabled()) glowFile(song?.thumbnailUrl) else null
        val widget = NowPlayingWidget()
        ids.forEach { id ->
            updateAppWidgetState(context, id) { prefs ->
                if (song == null) {
                    prefs.remove(NowPlayingWidget.TITLE)
                    prefs.remove(NowPlayingWidget.ARTIST)
                } else {
                    prefs[NowPlayingWidget.TITLE] = song.title
                    prefs[NowPlayingWidget.ARTIST] = song.artistsText
                }
                prefs[NowPlayingWidget.PLAYING] = now.playing
                prefs[NowPlayingWidget.LIKED] = now.liked
                prefs[NowPlayingWidget.COVER_PATH] = cover?.path.orEmpty()
                prefs[NowPlayingWidget.COVER_KEY] = song?.thumbnailUrl.orEmpty()
                prefs[NowPlayingWidget.GLOW_PATH] = glow?.path.orEmpty()
            }
            widget.update(context, id)
        }
    }

    private suspend fun coverFile(url: String?): File? = withContext(Dispatchers.IO) {
        if (url == null) return@withContext null
        val file = File(context.filesDir, "widget/cover.jpg")
        if (url == coverUrl && file.exists()) return@withContext file
        val request = ImageRequest.Builder(context).data(url).size(COVER_PX).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return@withContext null
        val bitmap = result.image.toBitmap()
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        coverUrl = url
        coverBitmap = bitmap
        file
    }

    /**
     * A small diagonal gradient through the cover's aura colours (the same ones the dock glows
     * in), stretched behind the widget so that a 2 dp edge of it shows. Saved once per song;
     * the file name changes with the song so the launcher doesn't keep showing an old one.
     */
    private suspend fun glowFile(url: String?): File? = withContext(Dispatchers.Default) {
        if (url == null) return@withContext null
        val dir = File(context.filesDir, "widget")
        val name = "glow-${url.hashCode().toUInt().toString(16)}.png"
        val file = File(dir, name)
        if (url == glowUrl && file.exists()) return@withContext file
        val bitmap = coverBitmap?.takeIf { url == coverUrl } ?: return@withContext null
        val colors = auraPalette(runCatching { coverSwatches(bitmap) }.getOrDefault(emptyList()), dark = false)
            .map { it.toArgb() }
            .let { if (it.size == 1) it + it else it }
            .toIntArray()
        val glow = Bitmap.createBitmap(GLOW_PX, GLOW_PX, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, GLOW_PX.toFloat(), GLOW_PX.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
        Canvas(glow).drawRect(0f, 0f, GLOW_PX.toFloat(), GLOW_PX.toFloat(), paint)
        dir.mkdirs()
        dir.listFiles { f -> f.name.startsWith("glow-") && f.name != name }?.forEach { it.delete() }
        file.outputStream().use { glow.compress(Bitmap.CompressFormat.PNG, 100, it) }
        glowUrl = url
        file
    }

    private companion object {
        const val MIN_INTERVAL_MS = 1_000L
        const val COVER_PX = 300
        const val GLOW_PX = 96
    }
}
