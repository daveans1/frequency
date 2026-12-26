package com.daveans.frequency.core.player

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.ResolvedStream
import com.daveans.frequency.core.innertube.ResolvedVideo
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
    private val links = Links(fresh = false) { deps.currentQuality() }

    /** Loudness YouTube reported for each song resolved this session, for volume normalizing. */
    val loudness = ConcurrentHashMap<String, Double>()

    /** Called on the resolving thread when a song's loudness becomes known. */
    @Volatile
    var onLoudness: ((String) -> Unit)? = null

    /** Called on the resolving thread when a song gets a playable link, for the Details sheet. */
    @Volatile
    var onResolved: ((String) -> Unit)? = null

    /** The link the player is using for [songId], if it was fetched this session. */
    fun streamFor(songId: String): ResolvedStream? = links[songId]

    /**
     * What the player reads: a downloaded song from the download cache (never re-streamed),
     * else the playback cache, else YouTube.
     */
    fun create(): DataSource.Factory {
        val streaming = CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(MethodSwitchingDataSource.Factory(OkHttpDataSource.Factory(deps.okHttpClient), links))
            .setCacheKeyFactory(KEYS)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return CacheDataSource.Factory()
            .setCache(downloadCache(context))
            .setUpstreamDataSourceFactory(streaming)
            .setCacheWriteDataSinkFactory(null)
            .setCacheKeyFactory(KEYS)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * What downloads read from: YouTube at High quality, with a fresh link for each download.
     * A music video's sound and picture are two downloads, each with links of its own.
     */
    fun forDownloads(): DataSource.Factory {
        // Songs get their link from the inner source; video parts are given theirs here.
        val upstream = MethodSwitchingDataSource.Factory(OkHttpDataSource.Factory(deps.okHttpClient), downloadLinks)
        return ResolvingDataSource.Factory(upstream) { spec -> resolveVideoPart(spec, download = true) }
    }

    // ---- music videos ----

    /** Each playing music video's sound and picture links, from one answer so they match, by [videoKey]. */
    private val videoLinks = ConcurrentHashMap<String, ResolvedVideo>()
    private val videoLocks = ConcurrentHashMap<String, Any>()
    private val videoAvoid = ConcurrentHashMap<String, MutableSet<String>>()

    /** The links the player is using for the music video [videoId] at [maxHeight], if fetched this session. */
    fun videoFor(videoId: String, maxHeight: Int): ResolvedVideo? = videoLinks[videoKey(videoId, maxHeight)]

    private fun videoKey(videoId: String, maxHeight: Int) = "$videoId@$maxHeight"

    /**
     * What a music video's two parts read: YouTube directly, without the song caches, so a video
     * never mixes with (or pushes out) cached songs. Both parts ask for their link at the same
     * moment; a lock per video makes the second wait for the first answer rather than ask again.
     */
    fun forVideos(): DataSource.Factory {
        val streaming = ResolvingDataSource.Factory(OkHttpDataSource.Factory(deps.okHttpClient)) { spec -> resolveVideoPart(spec) }
        // A saved video reads from the phone. Anything else gets a key the download cache never
        // holds, so a half-saved video is never mixed with a streamed one.
        return CacheDataSource.Factory()
            .setCache(downloadCache(context))
            .setUpstreamDataSourceFactory(streaming)
            .setCacheWriteDataSinkFactory(null)
            .setCacheKeyFactory { spec ->
                val (part, videoId) = spec.uri.videoPart() ?: return@setCacheKeyFactory spec.uri.toString()
                if (Downloads.peek()?.isVideoSaved(videoId) == true) {
                    Downloads.videoDownloadId(videoId, part)
                } else {
                    "$STREAM_KEY_PREFIX${spec.uri}"
                }
            }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Each saving video part's links, by "[videoKey]:part": a part reads every range from one format. */
    private val downloadVideoLinks = ConcurrentHashMap<String, ResolvedVideo>()

    /** Called by the service when a video link stopped working; the next read fetches new ones. */
    fun invalidateVideo(videoId: String, maxHeight: Int) {
        val stale = videoLinks.remove(videoKey(videoId, maxHeight)) ?: return
        deps.streamResolver.reportPlaybackFailure(stale.audio.source)
        videoAvoid.getOrPut(videoId) { ConcurrentHashMap.newKeySet() } += stale.audio.source
    }

    private fun resolveVideoPart(spec: DataSpec, download: Boolean = false): DataSpec {
        val (part, videoId) = spec.uri.videoPart() ?: return spec
        val maxHeight = spec.uri.videoMaxHeight()
        val key = if (download) "${videoKey(videoId, maxHeight)}:${part.name}" else videoKey(videoId, maxHeight)
        val map = if (download) downloadVideoLinks else videoLinks
        val links = synchronized(videoLocks.getOrPut(key) { Any() }) {
            map[key]
                // A download starting over (from 0) takes a fresh link; one resuming keeps its format.
                ?.takeIf { !download || spec.position > 0 }
                ?.takeIf { it.audio.expiresAtMs == null || it.audio.expiresAtMs!! - System.currentTimeMillis() > MARGIN_MS }
                ?: try {
                    runBlocking {
                        deps.streamResolver.resolveVideo(
                            videoId,
                            if (download) AudioQuality.High else deps.currentQuality(),
                            maxHeight,
                            videoAvoid[videoId].orEmpty(),
                        )
                    }.also { links ->
                        map[key] = links
                        links.audio.loudnessDb?.let { db -> loudness[videoId] = db }
                        if (!download) onResolved?.invoke(videoId)
                    }
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    throw IOException("Unexpected: ${e.javaClass.simpleName}: ${e.message}", e)
                }
        }
        val (url, length) = when (part) {
            VideoPart.Sound -> links.audio.url to links.audio.format.contentLength
            VideoPart.Picture -> links.videoUrl to links.video.contentLength
        }
        return spec.buildUpon()
            .setUri(url)
            .apply {
                if (length != null && spec.length == androidx.media3.common.C.LENGTH_UNSET.toLong()) {
                    setLength(length - spec.position)
                }
            }
            .build()
    }

    /**
     * Downloads keep their own links: one download must read every range from the same format,
     * and a download starts with a fresh link (from position 0).
     */
    private val downloadLinks = Links(fresh = true) { AudioQuality.High }

    /** One reader's links by song, and the methods YouTube refused for each. */
    private inner class Links(private val fresh: Boolean, private val quality: () -> AudioQuality) : SongLinks {
        private val current = ConcurrentHashMap<String, ResolvedStream>()

        /** Methods whose links were refused for a song, passed over until every method was tried. */
        private val avoid = ConcurrentHashMap<String, MutableSet<String>>()

        /** The format a download is being saved in. */
        private val formats = ConcurrentHashMap<String, Int>()

        operator fun get(songId: String): ResolvedStream? = current[songId]

        override fun linkFor(songId: String, position: Long): ResolvedStream {
            if (fresh && position == 0L) {
                current.remove(songId)
                formats.remove(songId)
            }
            val started = if (fresh) formats[songId] else cachedItag(songId)
            val stream = current[songId]
                ?.takeIf { it.expiresAtMs == null || it.expiresAtMs!! - System.currentTimeMillis() > MARGIN_MS }
                ?: fetch(songId, started)
            if (fresh) {
                if (started != null && started != stream.format.itag) throw FormatChangedException(songId)
                formats[songId] = stream.format.itag
            } else {
                keepOneFormat(songId, stream)
            }
            return stream
        }

        private fun fetch(songId: String, started: Int?): ResolvedStream = try {
            runBlocking {
                // A music video is swapped for its studio song version when YouTube Music links one.
                val playId = deps.youTubeMusic.songVersionOf(songId)
                deps.streamResolver.resolve(playId, quality(), avoid[songId]?.toSet().orEmpty(), started)
            }.also { stream ->
                current[songId] = stream
                stream.loudnessDb?.let { db ->
                    if (loudness.put(songId, db) == null) onLoudness?.invoke(songId)
                }
                if (!fresh) onResolved?.invoke(songId)
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            // Anything else (an odd reply, a parse error) is a failed load the player can report,
            // never a reason for the app to close.
            throw IOException("Unexpected: ${e.javaClass.simpleName}: ${e.message}", e)
        }

        override fun refused(songId: String, stream: ResolvedStream) {
            current.remove(songId, stream)
            // A link that was fine for a while has run out, or the phone moved to another network:
            // the same method can give a new one. A link refused at once is the method's failure.
            if (System.currentTimeMillis() - stream.resolvedAtMs > STALE_AFTER_MS) return
            deps.streamResolver.reportPlaybackFailure(stream.source)
            avoid.getOrPut(songId) { ConcurrentHashMap.newKeySet() } += stream.source
        }

        override fun worked(songId: String, stream: ResolvedStream) = deps.streamResolver.reportPlaybackWorked(stream.source)

        override fun gaveUp(songId: String) {
            avoid.remove(songId)
            current.remove(songId)
        }
    }

    /** The format the playback cache holds part of [songId] in; null when it holds none, or doesn't say. */
    private fun cachedItag(songId: String): Int? {
        val cache = cache(context)
        if (cache.getCachedSpans(songId).isEmpty()) return null
        return cache.getContentMetadata(songId).get(ITAG, 0L).toInt().takeIf { it > 0 }
    }

    /**
     * The cache joins the parts of a song by their place in the file, so all of them must be from
     * the same format. Going on in another one means starting over, which the service does.
     */
    private fun keepOneFormat(songId: String, stream: ResolvedStream) {
        val cache = cache(context)
        val cached = cachedItag(songId)
        val sameFormat = when {
            cached != null -> cached == stream.format.itag
            cache.getCachedSpans(songId).isEmpty() -> true
            // Kept by a version that didn't note the format: two formats never have the same size.
            else -> {
                val size = ContentMetadata.getContentLength(cache.getContentMetadata(songId))
                size <= 0 || stream.format.contentLength == null || size == stream.format.contentLength
            }
        }
        if (!sameFormat) throw FormatChangedException(songId)
        if (cached == null) {
            cache.applyContentMetadataMutations(songId, ContentMetadataMutations().set(ITAG, stream.format.itag.toLong()))
        }
    }

    /** Drops what the playback cache holds of [songId]. Downloads are elsewhere and stay. */
    fun forgetCached(songId: String) = cache(context).removeResource(songId)

    companion object {
        private const val MARGIN_MS = 10 * 60 * 1000L

        /** A link refused after this long had simply run out. */
        private const val STALE_AFTER_MS = 5 * 60 * 1000L

        /** The format (YouTube's itag) of a song in the playback cache. */
        private const val ITAG = "frequency.itag"
        private const val STREAM_KEY_PREFIX = "stream:"
        private const val CACHE_BYTES = 256L * 1024 * 1024

        private val KEYS = androidx.media3.datasource.cache.CacheKeyFactory { spec ->
            spec.key ?: spec.uri.songId() ?: spec.uri.toString()
        }

        @Volatile
        private var cache: SimpleCache? = null

        @Volatile
        private var downloads: SimpleCache? = null

        @Volatile
        private var database: StandaloneDatabaseProvider? = null

        /** One database for Media3's cache and download indexes. */
        fun database(context: Context): StandaloneDatabaseProvider = database ?: synchronized(this) {
            database ?: StandaloneDatabaseProvider(context.applicationContext).also { database = it }
        }

        /** One playback cache for the process, oldest removed first. */
        fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.cacheDir, "media"),
                LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
                database(context),
            ).also { cache = it }
        }

        /** Downloads: app storage (not cache), never evicted; removed only when the person removes them. */
        fun downloadCache(context: Context): SimpleCache = downloads ?: synchronized(this) {
            downloads ?: SimpleCache(
                File(context.filesDir, "downloads"),
                NoOpCacheEvictor(),
                database(context),
            ).also { downloads = it }
        }
    }
}
