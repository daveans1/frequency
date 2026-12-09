package com.daveans.frequency

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.daveans.frequency.core.design.component.resizeThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Cover art kept on the phone for what the person keeps: downloads, liked songs, playlists,
 * albums and artists in the library, and pages saved for offline. One file per cover (whatever
 * size a screen asks for), so covers show without a connection. Coil's own disk cache still
 * holds everything else that was loaded before, at the size it was drawn.
 */
class ArtworkStore(context: Context) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "artwork")

    /** The saved cover for [url], if there is one. */
    fun fileFor(url: String): File? = File(dir, nameFor(url)).takeIf { it.exists() }

    /**
     * Saves the covers in [wanted] that aren't saved yet and removes the ones no longer wanted.
     * Stops early when the connection drops; the next run picks up where it left off.
     */
    suspend fun sync(wanted: Collection<String>, canFetch: () -> Boolean) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val byName = wanted.asSequence().filter { it.startsWith("http") }.associateBy { nameFor(it) }
        dir.listFiles()?.forEach { file -> if (file.name !in byName) file.delete() }
        for ((name, url) in byName) {
            val file = File(dir, name)
            if (file.exists()) continue
            if (!canFetch()) break
            runCatching { save(url, file) }
        }
    }

    private suspend fun save(url: String, file: File) {
        val request = ImageRequest.Builder(app)
            .data(resizeThumbnail(url, SAVE_PX))
            .size(SAVE_PX)
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(app).execute(request) as? SuccessResult ?: return
        val bitmap = result.image.toBitmap()
        val temp = File(dir, file.name + ".tmp")
        temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (!temp.renameTo(file)) temp.delete()
    }

    private fun nameFor(url: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(canonical(url).toByteArray())
        return digest.joinToString("") { "%02x".format(it) } + ".jpg"
    }

    companion object {
        private const val SAVE_PX = 720

        /**
         * One name for every size of the same cover: Google-hosted art without its "=w120-h120…"
         * size part, a video thumbnail by its video id.
         */
        internal fun canonical(url: String): String {
            val video = Regex("i\\.ytimg\\.com/vi(?:_webp)?/([^/]+)/").find(url)
            if (video != null) return "ytimg:" + video.groupValues[1]
            if ("googleusercontent.com" in url || "ggpht.com" in url) return url.substringBefore('=')
            return url.substringBefore('?')
        }
    }
}

/**
 * A cover that can't be loaded (no connection, or not in Coil's cache at that size) falls back
 * to the saved copy. Without a working connection the saved copy is used straight away.
 */
class SavedArtworkInterceptor(private val context: Context, private val store: () -> ArtworkStore) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (url == null || !url.startsWith("http")) return chain.proceed()
        val saved = store().fileFor(url)
        if (saved != null && !isOnline(context)) return chain.withRequest(chain.request.newBuilder().data(saved).build()).proceed()
        val result = chain.proceed()
        if (result is SuccessResult || saved == null) return result
        return chain.withRequest(chain.request.newBuilder().data(saved).build()).proceed()
    }
}

internal fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

internal fun isUnmetered(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return !cm.isActiveNetworkMetered
}
