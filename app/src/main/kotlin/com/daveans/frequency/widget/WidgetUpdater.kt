package com.daveans.frequency.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.daveans.frequency.core.player.NowPlaying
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
 * taken through the app's image cache.
 */
class WidgetUpdater(private val context: Context, private val scope: CoroutineScope) {
    private val latest = MutableStateFlow<NowPlaying?>(null)
    private var coverUrl: String? = null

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
        file
    }

    private companion object {
        const val MIN_INTERVAL_MS = 1_000L
        const val COVER_PX = 300
    }
}
