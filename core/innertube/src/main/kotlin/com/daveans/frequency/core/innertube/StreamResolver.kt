package com.daveans.frequency.core.innertube

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class AudioQuality { High, Normal }

/** A playable audio link, fetched right before playing because links expire after hours. */
data class ResolvedStream(
    val videoId: String,
    val url: String,
    val format: AudioFormat,
    val loudnessDb: Double?,
    val expiresAtMs: Long?,
    /** The client or fallback that worked, shown in Song details and used for "Try another method". */
    val source: String,
)

/** A music video's picture link, with the sound from the same video, so the two stay in step. */
data class ResolvedVideo(
    val videoId: String,
    val audio: ResolvedStream,
    val videoUrl: String,
    val video: VideoFormat,
)

/** Why a song could not be played, in terms the player can act on. */
class StreamUnavailableException(val kind: Kind, message: String, cause: Throwable? = null) :
    IOException(message, cause) {
    enum class Kind {
        /** The song was removed or made private: skip it. */
        Removed,
        /** Age-restricted and no method could play it. */
        AgeRestricted,
        /** Every method failed: YouTube is likely blocking playback right now. */
        Blocked,

        /** Nothing could be reached: the phone is offline or its connection is too weak. */
        Network,
    }
}

/** A second way to get audio links when the InnerTube clients fail (NewPipe Extractor). */
interface FallbackStreamSource {
    suspend fun audioFormats(videoId: String): List<AudioFormat>
}

/**
 * The stream fallback chain from docs/ARCHITECTURE.md › Playback:
 * last good client first, then the remote-config order, skipping clients that just failed,
 * then NewPipe Extractor, then an honest error.
 */
class StreamResolver(
    /** Asks one client for a song's formats; normally [YouTubeMusic.player]. */
    private val player: suspend (YouTubeClient, String) -> PlayerResponse,
    private val clientOrder: () -> List<String>,
    /** A client the person pinned in Settings, or null for Automatic. */
    private val pinnedClient: () -> String? = { null },
    private val fallback: FallbackStreamSource? = null,
    /** The optional Piped proxy; used last, or only when the person pinned it. */
    private val piped: FallbackStreamSource? = null,
    private val pipedEnabled: () -> Boolean = { false },
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    private var lastGood: String? = null
    private val failures = ConcurrentHashMap<String, Failure>()

    private data class Failure(val count: Int, val lastAt: Long)

    /** Clients in the order they will be tried right now. */
    fun plannedClients(avoid: Set<String> = emptySet()): List<YouTubeClient> {
        if (pinnedClient() == PIPED_NAME && pipedEnabled()) return emptyList()
        val pinned = pinnedClient()?.let(YouTubeClient.known::get)?.takeIf { it.givesDirectUrls }
        if (pinned != null) return listOf(pinned)
        val names = (listOfNotNull(lastGood) + clientOrder()).distinct()
        val time = now()
        return names
            .filterNot { it in avoid }
            .mapNotNull(YouTubeClient.known::get)
            .filter { it.givesDirectUrls }
            .filterNot { client ->
                val f = failures[client.name]
                f != null && f.count >= 2 && time - f.lastAt < UNHEALTHY_FOR_MS
            }
    }

    suspend fun resolve(
        videoId: String,
        quality: AudioQuality,
        avoid: Set<String> = emptySet(),
    ): ResolvedStream {
        var ageRestricted = false
        var lastError: Throwable? = null
        // A failure to connect says nothing about the client: it isn't held against it, and two in a
        // row with no answer from YouTube at all means the connection is the problem, not YouTube.
        var answered = false
        var networkFailures = 0
        for (client in plannedClients(avoid)) {
            val response = try {
                player(client, videoId)
            } catch (e: InnerTubeException) {
                answered = true
                markFailed(client.name)
                lastError = e
                continue
            } catch (e: IOException) {
                lastError = e
                networkFailures++
                if (!answered && networkFailures >= NETWORK_FAILURES_TO_GIVE_UP) {
                    throw StreamUnavailableException(StreamUnavailableException.Kind.Network, "Couldn't reach YouTube", e)
                }
                continue
            }
            answered = true
            when (response) {
                is PlayerResponse.Playable -> {
                    val format = pickFormat(response.formats.filter { it.url != null }, quality)
                    if (format == null) {
                        markFailed(client.name)
                        continue
                    }
                    markGood(client.name)
                    return ResolvedStream(
                        videoId = videoId,
                        url = format.url!!,
                        format = format,
                        loudnessDb = response.loudnessDb,
                        expiresAtMs = response.expiresInSeconds?.let { now() + it * 1000 },
                        source = client.name,
                    )
                }
                is PlayerResponse.Blocked -> {
                    if (response.isRemoved) {
                        throw StreamUnavailableException(
                            StreamUnavailableException.Kind.Removed,
                            response.reason ?: "This song isn't available",
                        )
                    }
                    if (response.isAgeRestricted) ageRestricted = true else markFailed(client.name)
                }
            }
        }

        val onlyPiped = pinnedClient() == PIPED_NAME && pipedEnabled()
        if (fallback != null && FALLBACK_NAME !in avoid && !onlyPiped) {
            try {
                val format = pickFormat(fallback.audioFormats(videoId).filter { it.url != null }, quality)
                if (format != null) {
                    return ResolvedStream(videoId, format.url!!, format, null, null, FALLBACK_NAME)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (piped != null && pipedEnabled() && PIPED_NAME !in avoid) {
            try {
                val format = pickFormat(piped.audioFormats(videoId).filter { it.url != null }, quality)
                if (format != null) {
                    return ResolvedStream(videoId, format.url!!, format, null, null, PIPED_NAME)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (!answered && networkFailures > 0 && !ageRestricted) {
            throw StreamUnavailableException(StreamUnavailableException.Kind.Network, "Couldn't reach YouTube", lastError)
        }
        throw if (ageRestricted) {
            StreamUnavailableException(StreamUnavailableException.Kind.AgeRestricted, "Age-restricted song", lastError)
        } else {
            StreamUnavailableException(StreamUnavailableException.Kind.Blocked, "No method could play $videoId", lastError)
        }
    }

    /**
     * The picture and sound of the music video [videoId] from one client's answer, the picture at
     * most [maxHeight] lines tall. Only the InnerTube clients are tried: the fallbacks give audio
     * only, and a song whose video can't be found simply plays as a song.
     */
    suspend fun resolveVideo(
        videoId: String,
        quality: AudioQuality,
        maxHeight: Int,
        avoid: Set<String> = emptySet(),
    ): ResolvedVideo {
        var lastError: Throwable? = null
        var answered = false
        for (client in plannedClients(avoid)) {
            val response = try {
                player(client, videoId)
            } catch (e: InnerTubeException) {
                answered = true
                markFailed(client.name)
                lastError = e
                continue
            } catch (e: IOException) {
                lastError = e
                continue
            }
            answered = true
            when (response) {
                is PlayerResponse.Playable -> {
                    val audio = pickFormat(response.formats.filter { it.url != null }, quality) ?: continue
                    val video = pickVideoFormat(response.videoFormats.filter { it.url != null }, maxHeight) ?: continue
                    markGood(client.name)
                    val expires = response.expiresInSeconds?.let { now() + it * 1000 }
                    return ResolvedVideo(
                        videoId = videoId,
                        audio = ResolvedStream(videoId, audio.url!!, audio, response.loudnessDb, expires, client.name),
                        videoUrl = video.url!!,
                        video = video,
                    )
                }
                is PlayerResponse.Blocked -> if (response.isRemoved) {
                    throw StreamUnavailableException(StreamUnavailableException.Kind.Removed, response.reason ?: "This video isn't available")
                }
            }
        }
        if (!answered && lastError is IOException) {
            throw StreamUnavailableException(StreamUnavailableException.Kind.Network, "Couldn't reach YouTube", lastError)
        }
        throw StreamUnavailableException(StreamUnavailableException.Kind.Blocked, "No method could play the video $videoId", lastError)
    }

    /** Called when a link from [source] failed during playback (for example HTTP 403). */
    fun reportPlaybackFailure(source: String) {
        if (source == FALLBACK_NAME || source == PIPED_NAME) return
        markFailed(source)
        if (lastGood == source) lastGood = null
    }

    private fun markGood(name: String) {
        lastGood = name
        failures.remove(name)
    }

    private fun markFailed(name: String) {
        val time = now()
        failures.compute(name) { _, old ->
            if (old == null || time - old.lastAt > UNHEALTHY_FOR_MS) Failure(1, time) else Failure(old.count + 1, time)
        }
    }

    companion object {
        const val FALLBACK_NAME = "NEWPIPE"
        const val PIPED_NAME = "PIPED"
        const val UNHEALTHY_FOR_MS = 30 * 60 * 1000L

        /** Connection failures in a row, before any answer, that mean the phone can't reach YouTube. */
        const val NETWORK_FAILURES_TO_GIVE_UP = 2

        /**
         * The tallest picture no taller than [maxHeight]: H.264 first (decoded in hardware on every
         * phone), then VP9. AV1 is left out, since many phones can only decode it slowly in software.
         * When every format is taller, the smallest one is used.
         */
        fun pickVideoFormat(formats: List<VideoFormat>, maxHeight: Int): VideoFormat? {
            val playable = formats.filter { it.isAvc || it.isVp9 }
            val fitting = playable.filter { it.height in 1..maxHeight }
            return fitting.filter { it.isAvc }.maxWithOrNull(compareBy<VideoFormat> { it.height }.thenBy { it.bitrate })
                ?: fitting.maxWithOrNull(compareBy<VideoFormat> { it.height }.thenBy { it.bitrate })
                ?: playable.minByOrNull { it.height }
        }

        /** High: the best Opus (about 160 kbps). Normal: AAC 128 kbps, else the closest below it. */
        fun pickFormat(formats: List<AudioFormat>, quality: AudioQuality): AudioFormat? = when (quality) {
            AudioQuality.High ->
                formats.filter { it.isOpus }.maxByOrNull { it.bitrate } ?: formats.maxByOrNull { it.bitrate }
            AudioQuality.Normal ->
                formats.firstOrNull { it.itag == 140 }
                    ?: formats.filter { it.bitrate in 1..140_000 }.maxByOrNull { it.bitrate }
                    ?: formats.minByOrNull { it.bitrate }
        }
    }
}
