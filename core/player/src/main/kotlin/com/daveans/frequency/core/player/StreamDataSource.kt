package com.daveans.frequency.core.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.daveans.frequency.core.innertube.ResolvedStream
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.StreamUnavailableException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns `frequency://song/{id}` into a real audio link right before it is read, behind a disk
 * cache keyed by song id. A cached song plays without asking YouTube at all; a link is fetched
 * only for the parts that aren't cached yet, and reused until shortly before it expires.
 */
@UnstableApi
internal class StreamDataSourceFactory(
    private val context: Context,
    private val deps: PlaybackDependencies,
) {
    private val links = ConcurrentHashMap<String, ResolvedStream>()

    /** Songs whose current link failed and must be fetched again, avoiding that source. */
    private val avoid = ConcurrentHashMap<String, MutableSet<String>>()

    fun create(): DataSource.Factory {
        val upstream = OkHttpDataSource.Factory(deps.okHttpClient)
        val resolving = ResolvingDataSource.Factory(upstream) { spec -> resolve(spec) }
        return CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(resolving)
            .setCacheKeyFactory { spec -> spec.key ?: spec.uri.songId() ?: spec.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Called by the service when a link stopped working (for example HTTP 403). */
    fun invalidate(songId: String) {
        val stale = links.remove(songId) ?: return
        deps.streamResolver.reportPlaybackFailure(stale.source)
        avoid.getOrPut(songId) { ConcurrentHashMap.newKeySet() } += stale.source
    }

    private fun resolve(spec: DataSpec): DataSpec {
        val songId = spec.uri.songId() ?: return spec
        val cached = links[songId]?.takeIf { it.expiresAtMs == null || it.expiresAtMs!! - System.currentTimeMillis() > MARGIN_MS }
        val stream = cached ?: try {
            runBlocking {
                // A music video is swapped for its studio song version when YouTube Music links one.
                val playId = deps.youTubeMusic.songVersionOf(songId)
                deps.streamResolver.resolve(playId, deps.currentQuality(), avoid[songId].orEmpty())
            }.also { links[songId] = it }
        } catch (e: StreamUnavailableException) {
            throw IOException("${e.kind.name}: ${e.message}", e)
        }
        val length = stream.format.contentLength
        return spec.buildUpon()
            .setUri(stream.url)
            .apply {
                // Ask for the remaining bytes explicitly; YouTube throttles open-ended requests.
                if (length != null && spec.length == androidx.media3.common.C.LENGTH_UNSET.toLong()) {
                    setLength(length - spec.position)
                }
            }
            .build()
    }

    companion object {
        private const val MARGIN_MS = 10 * 60 * 1000L
        private const val CACHE_BYTES = 256L * 1024 * 1024

        @Volatile
        private var cache: SimpleCache? = null

        /** One playback cache for the process. Downloads (phase 3) use their own, never evicted. */
        fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.cacheDir, "media"),
                LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
                StandaloneDatabaseProvider(context),
            ).also { cache = it }
        }
    }
}
