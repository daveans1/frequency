package com.daveans.frequency

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.size.Size
import com.daveans.frequency.core.design.component.resizeThumbnail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Cover art kept on the phone, one file per cover whatever size a screen asks for, so covers show
 * without a connection. Every cover the app loads leaves a copy here (the sharpest one seen), and
 * [sync] fetches the ones the person keeps (downloads, library, profile photo) before they are
 * ever drawn. Coil's own disk cache isn't enough: Android and phone cleaners may empty it, and it
 * only answers for the exact size that was loaded before.
 */
class ArtworkStore(filesDir: File) {
    private val dir = File(filesDir, "artwork")

    /** Names of covers already fetched at full size, since some originals are smaller than that. */
    private val fullSizeList = File(filesDir, "artwork-full.txt")

    /** What has been looked up since start, so scrolling back never touches the disk. */
    private val known = ConcurrentHashMap<String, Lookup>()
    private val kept = ConcurrentHashMap.newKeySet<String>()
    private val writes = Mutex()

    private class Lookup(val saved: SavedCover?)

    /** The saved cover for [url], if there is one. Suspends for the disk only the first time. */
    suspend fun find(url: String): SavedCover? {
        val name = nameFor(url)
        known[name]?.let { return it.saved }
        return withContext(Dispatchers.IO) {
            val file = File(dir, name)
            val saved = if (file.exists()) measure(file, url) else null
            // The date tells trim() which covers were used last.
            if (saved != null) file.setLastModified(System.currentTimeMillis())
            // A copy written meanwhile wins over this lookup.
            (known.putIfAbsent(name, Lookup(saved)) ?: Lookup(saved)).saved
        }
    }

    /** Copies the cover Coil just loaded from [url] out of its cache, unless a sharper copy is saved. */
    suspend fun keep(url: String, cache: DiskCache, cacheKey: String) {
        if (url in kept) return
        withContext(Dispatchers.IO) {
            writes.withLock {
                val snapshot = cache.openSnapshot(cacheKey) ?: return@withLock
                snapshot.use {
                    val source = it.data.toFile()
                    val fresh = measure(source, url) ?: return@withLock
                    val saved = find(url)
                    if (saved == null || fresh.detail > saved.detail) {
                        dir.mkdirs()
                        val file = File(dir, nameFor(url))
                        val temp = File(dir, file.name + TEMP)
                        source.copyTo(temp, overwrite = true)
                        if (!temp.renameTo(file)) {
                            temp.delete()
                            return@withLock
                        }
                        known[file.name] = Lookup(measure(file, url))
                    }
                }
                kept += url
            }
        }
    }

    /** Drops a copy that can't be read. */
    suspend fun forget(url: String) = withContext(Dispatchers.IO) {
        val name = nameFor(url)
        File(dir, name).delete()
        known.remove(name)
        kept.remove(url)
        Unit
    }

    /**
     * Fetches the covers that aren't saved yet: [essential] ones on any connection [fetch] allows,
     * [extra] ones only when it allows full size. Stops when the connection drops; the next run
     * picks up where it left off. Then trims covers that were only seen in passing.
     */
    suspend fun sync(
        essential: Collection<String>,
        extra: Collection<String>,
        loader: ImageLoader,
        context: Context,
        fetch: () -> CoverFetch,
    ) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val wanted = (essential + extra).filter { it.startsWith("http") }.associateBy { nameFor(it) }
        val essentialNames = essential.mapTo(HashSet()) { nameFor(it) }
        val fullSize = runCatching { fullSizeList.readLines().toHashSet() }.getOrDefault(hashSetOf())
        for ((name, url) in wanted) {
            ensureActive()
            val mode = fetch()
            if (mode == CoverFetch.None) break
            val full = mode == CoverFetch.Full
            if (!full && name !in essentialNames) continue
            val saved = find(url)
            if (saved != null && (!full || name in fullSize || minOf(saved.width, saved.height) >= FULL_PX * CLOSE_ENOUGH)) continue
            if (fetchOne(url, if (full) FULL_PX else LIGHT_PX, loader, context) && full && fullSize.add(name)) {
                fullSizeList.appendText(name + "\n")
            }
        }
        trim(wanted.keys)
    }

    private suspend fun fetchOne(url: String, px: Int, loader: ImageLoader, context: Context): Boolean {
        val sized = resizeThumbnail(url, px) ?: return false
        val request = ImageRequest.Builder(context)
            .data(sized)
            .size(px)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val result = loader.execute(request) as? SuccessResult ?: return false
        val cache = loader.diskCache ?: return false
        // No key means the saved copy answered because the network didn't.
        val key = result.diskCacheKey ?: return false
        keep(sized, cache, key)
        // It lives here now; leaving Coil's copy would push out what other screens loaded.
        cache.remove(key)
        return true
    }

    /** Covers nobody keeps stay until they take [SEEN_LIMIT_BYTES]; then the ones unused longest go. */
    private fun trim(wanted: Set<String>) {
        val seen = dir.listFiles().orEmpty().filter { it.name !in wanted && !it.name.endsWith(TEMP) }
        var bytes = seen.sumOf { it.length() }
        for (file in seen.sortedBy { it.lastModified() }) {
            if (bytes <= SEEN_LIMIT_BYTES) break
            bytes -= file.length()
            file.delete()
            known.remove(file.name)
            kept.clear()
        }
    }

    private fun measure(file: File, url: String): SavedCover? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // YouTube's 4:3 frames (hqdefault, sddefault) have black bars above and below the video.
        val barred = canonical(url).startsWith(VIDEO) && bounds.outWidth * 3 <= bounds.outHeight * 4 + 4
        return SavedCover(file, bounds.outWidth, bounds.outHeight, barred, version = file.length())
    }

    companion object {
        internal const val FULL_PX = 720

        /** Enough for lists and the mini player, at a few kilobytes a cover. */
        internal const val LIGHT_PX = 240
        internal const val CLOSE_ENOUGH = 0.9
        private const val SEEN_LIMIT_BYTES = 80L * 1024 * 1024
        private const val TEMP = ".tmp"
        private const val VIDEO = "ytimg:"

        private fun nameFor(url: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(canonical(url).toByteArray())
            return digest.joinToString("") { "%02x".format(it) } + ".jpg"
        }

        /**
         * One name for every size of the same cover: Google-hosted art without its "=w120-h120…"
         * size part, a video thumbnail by its video id.
         */
        internal fun canonical(url: String): String {
            val video = Regex("i\\.ytimg\\.com/vi(?:_webp)?/([^/]+)/").find(url)
            if (video != null) return VIDEO + video.groupValues[1]
            if ("googleusercontent.com" in url || "ggpht.com" in url) return url.substringBefore('=')
            return url.substringBefore('?')
        }
    }
}

/** How covers may be fetched right now: not at all, small ones (mobile data), or full size. */
enum class CoverFetch { None, Light, Full }

/** A cover on the phone. [barred] when it is a video frame with black bars above and below. */
class SavedCover(val file: File, val width: Int, val height: Int, val barred: Boolean, private val version: Long) {
    /** For choosing between copies: width, with a barred frame counting for less. */
    val detail: Int get() = if (barred) width * 6 / 10 else width

    /** Changes when a sharper copy replaces the file, so a small one isn't shown from memory. */
    val memoryKey: String get() = "artwork:${file.name}:$version"

    /** Whether it can stand in for the online cover at [size] with no visible loss. */
    fun fills(size: Size): Boolean {
        val w = (size.width as? Dimension.Pixels)?.px
        val h = (size.height as? Dimension.Pixels)?.px
        if (barred || (w == null && h == null)) return false
        return width >= (w ?: 0) * ArtworkStore.CLOSE_ENOUGH && height >= (h ?: 0) * ArtworkStore.CLOSE_ENOUGH
    }
}

/**
 * Puts [ArtworkStore] in front of the network. A saved cover that is sharp enough is used straight
 * away, online or not. One that is too small gives the network a few seconds to do better (a phone
 * can say it's connected when nothing gets through) and is used otherwise. Every cover that loads
 * from the network or Coil's cache leaves a copy in the store.
 */
class SavedArtworkInterceptor(
    private val store: () -> ArtworkStore,
    private val loader: () -> ImageLoader,
    private val scope: CoroutineScope,
    private val online: () -> Boolean,
    private val patienceMs: Long = 4_000,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (url == null || !url.startsWith("http")) return chain.proceed()
        val saved = store().find(url) ?: return chain.proceed().also { keep(url, it) }

        val sharp = saved.fills(chain.size)
        val inMemory = chain.request.memoryCachePolicy.readEnabled && loader().memoryCache?.get(MemoryCache.Key(url)) != null
        // Already on screen before, or in Coil's cache at this very size: no need for the network.
        if (inMemory || (!sharp && !online())) {
            val local = chain.withRequest(chain.request.newBuilder().networkCachePolicy(CachePolicy.DISABLED).build()).proceed()
            if (local is SuccessResult) return local.also { keep(url, it) }
        }
        if (!sharp && online()) {
            val better = chain.proceedWithin(url)
            if (better is SuccessResult) return better
        }
        val result = chain.show(saved)
        if (result is SuccessResult) return result
        store().forget(url)
        return chain.proceed().also { keep(url, it) }
    }

    private suspend fun Interceptor.Chain.show(saved: SavedCover): ImageResult =
        withRequest(request.newBuilder().data(saved.file).memoryCacheKey(saved.memoryKey).build()).proceed()

    /** Null when nothing came in time; the load goes on, so the cover is sharp the next time. */
    private suspend fun Interceptor.Chain.proceedWithin(url: String): ImageResult? {
        val load = scope.async { proceed().also { keep(url, it) } }
        try {
            return withTimeoutOrNull(patienceMs) { load.await() }
        } catch (e: CancellationException) {
            // The screen went away: stop loading for it.
            load.cancel()
            throw e
        }
    }

    private fun keep(url: String, result: ImageResult) {
        val key = (result as? SuccessResult)?.diskCacheKey ?: return
        val cache = loader().diskCache ?: return
        scope.launch { runCatching { store().keep(url, cache, key) } }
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
