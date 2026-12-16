package com.daveans.frequency.core.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Loads the cover for the playing notification, the lock screen, Bluetooth and Android Auto.
 *
 * It goes through the app's own image loader (see [PlaybackDependencies.loadArtwork]), the same
 * one the screens use, so a cover that is on screen, in the image cache or saved for offline
 * shows without asking the network again. On a weak connection it tries a few times before
 * giving up, because the media notification never asks a second time for the same song.
 * Anything the app can't load is left to Media3's own loader.
 */
@UnstableApi
internal class ArtworkLoader(
    context: Context,
    private val scope: CoroutineScope,
    private val load: suspend (url: String) -> Bitmap?,
) : BitmapLoader {

    private val fallback = DataSourceBitmapLoader(context)

    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val url = uri.toString()
        if (!url.startsWith("http")) return fallback.loadBitmap(uri)
        val future = SettableFuture.create<Bitmap>()
        val job = scope.launch {
            val bitmap = try {
                loadWithRetries(url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (bitmap != null) future.set(bitmap) else future.setFuture(fallback.loadBitmap(uri))
        }
        // The service is closing: the load ends without a cover rather than never.
        job.invokeOnCompletion { cause -> if (cause != null) future.setException(cause) }
        // The session drops a load it no longer needs (the song changed); stop it too.
        future.addListener({ if (future.isCancelled) job.cancel() }, Runnable::run)
        return future
    }

    private suspend fun loadWithRetries(url: String): Bitmap? {
        for ((attempt, wait) in RETRY_WAITS_MS.withIndex()) {
            if (attempt > 0) delay(wait)
            load(url)?.let { return it }
        }
        return null
    }

    private companion object {
        /** Right away, then after 2 and 6 more seconds. */
        val RETRY_WAITS_MS = longArrayOf(0, 2_000, 6_000)
    }
}
