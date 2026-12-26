package com.daveans.frequency.core.innertube

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

enum class AudioQuality { High, Normal }

/** A playable audio link, fetched right before playing because links expire after hours. */
data class ResolvedStream(
    val videoId: String,
    val url: String,
    val format: AudioFormat,
    val loudnessDb: Double?,
    val expiresAtMs: Long?,
    /** The client or fallback that gave the link, so another can be tried when it's refused. */
    val source: String,
    /** When the link was fetched. */
    val resolvedAtMs: Long = 0,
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
 * last good client first, then the remote-config order, then NewPipe Extractor and the Piped
 * proxy, then the clients that failed lately, then an honest error. Nothing is given up on while
 * there is a method left to try.
 */
class StreamResolver(
    /** Asks one client for a song's formats; normally [YouTubeMusic.player]. */
    private val player: suspend (YouTubeClient, String) -> PlayerResponse,
    private val clientOrder: () -> List<String>,
    /** A client the person picked in Settings, tried before the others, or null for Automatic. */
    private val pinnedClient: () -> String? = { null },
    private val fallback: FallbackStreamSource? = null,
    /** The optional Piped proxy; used after the clients, or alone when the person picked it. */
    private val piped: FallbackStreamSource? = null,
    private val pipedEnabled: () -> Boolean = { false },
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    private var lastGood: String? = null
    private val failures = ConcurrentHashMap<String, Failure>()

    private data class Failure(val count: Int, val lastAt: Long)

    /** Clients in the order they will be tried right now; the ones that failed lately come last. */
    fun plannedClients(avoid: Set<String> = emptySet()): List<YouTubeClient> = usableClients(avoid).let { (healthy, failing) -> healthy + failing }

    /** The clients to try, split into the ones in good health and the ones that failed lately. */
    private fun usableClients(avoid: Set<String>): Pair<List<YouTubeClient>, List<YouTubeClient>> {
        if (onlyPiped()) return emptyList<YouTubeClient>() to emptyList()
        return (listOfNotNull(pinnedClient(), lastGood) + clientOrder()).distinct()
            .filterNot { it in avoid }
            .mapNotNull(YouTubeClient.known::get)
            .filter { it.givesDirectUrls }
            .partition { !isFailing(it.name) }
    }

    private fun onlyPiped() = pinnedClient() == PIPED_NAME && pipedEnabled()

    private fun isFailing(name: String): Boolean {
        val failure = failures[name] ?: return false
        return failure.count >= 2 && now() - failure.lastAt < UNHEALTHY_FOR_MS
    }

    /** What was learned from the methods tried so far for one song. */
    private class Attempt {
        var ageRestricted = false
        var removedBy = 0
        var removedReason: String? = null
        var lastError: Throwable? = null

        // A failure to connect says nothing about the client: it isn't held against it, and two in a
        // row with no answer from YouTube at all means the connection is the problem, not YouTube.
        var answered = false
        var networkFailures = 0
    }

    /**
     * A link for [videoId] from the first method that gives one, leaving out the methods in
     * [avoid]. A song that is already partly loaded names its format in [preferItag], so another
     * method can carry on with the same file.
     */
    suspend fun resolve(
        videoId: String,
        quality: AudioQuality,
        avoid: Set<String> = emptySet(),
        preferItag: Int? = null,
    ): ResolvedStream {
        val attempt = Attempt()
        val (healthy, failing) = usableClients(avoid)
        return askClients(healthy, videoId, quality, preferItag, attempt)
            ?: askFallback(FALLBACK_NAME, fallback.takeUnless { onlyPiped() }, videoId, quality, avoid, preferItag, attempt)
            ?: askFallback(PIPED_NAME, piped.takeIf { pipedEnabled() }, videoId, quality, avoid, preferItag, attempt)
            ?: askClients(failing, videoId, quality, preferItag, attempt)
            ?: throw whyNothingWorked(videoId, attempt)
    }

    private fun whyNothingWorked(videoId: String, attempt: Attempt) = when {
        attempt.ageRestricted ->
            StreamUnavailableException(StreamUnavailableException.Kind.AgeRestricted, "Age-restricted song", attempt.lastError)
        attempt.removedBy > 0 ->
            StreamUnavailableException(StreamUnavailableException.Kind.Removed, attempt.removedReason ?: "This song isn't available")
        !attempt.answered && attempt.networkFailures > 0 ->
            StreamUnavailableException(StreamUnavailableException.Kind.Network, "Couldn't reach YouTube", attempt.lastError)
        else ->
            StreamUnavailableException(StreamUnavailableException.Kind.Blocked, "No method could play $videoId", attempt.lastError)
    }

    private suspend fun askClients(
        clients: List<YouTubeClient>,
        videoId: String,
        quality: AudioQuality,
        preferItag: Int?,
        attempt: Attempt,
    ): ResolvedStream? {
        for (client in clients) {
            val response = try {
                player(client, videoId)
            } catch (e: InnerTubeException) {
                attempt.answered = true
                markFailed(client.name)
                attempt.lastError = e
                continue
            } catch (e: IOException) {
                attempt.lastError = e
                attempt.networkFailures++
                if (!attempt.answered && attempt.networkFailures >= NETWORK_FAILURES_TO_GIVE_UP) throw whyNothingWorked(videoId, attempt)
                continue
            }
            attempt.answered = true
            when (response) {
                is PlayerResponse.Playable -> {
                    val format = pickFormat(response.formats.filter { it.url != null }, quality, preferItag)
                    if (format == null) {
                        markFailed(client.name)
                        continue
                    }
                    lastGood = client.name
                    return ResolvedStream(
                        videoId = videoId,
                        url = format.url!!,
                        format = format,
                        loudnessDb = response.loudnessDb,
                        expiresAtMs = response.expiresInSeconds?.let { now() + it * 1000 },
                        source = client.name,
                        resolvedAtMs = now(),
                    )
                }
                is PlayerResponse.Blocked -> when {
                    // One client can miss a song that another has, so a second one has to agree.
                    response.isRemoved -> {
                        attempt.removedReason = attempt.removedReason ?: response.reason
                        if (++attempt.removedBy >= REMOVED_ANSWERS_TO_GIVE_UP) throw whyNothingWorked(videoId, attempt)
                    }
                    response.isAgeRestricted -> attempt.ageRestricted = true
                    else -> markFailed(client.name)
                }
            }
        }
        return null
    }

    private suspend fun askFallback(
        name: String,
        source: FallbackStreamSource?,
        videoId: String,
        quality: AudioQuality,
        avoid: Set<String>,
        preferItag: Int?,
        attempt: Attempt,
    ): ResolvedStream? {
        if (source == null || name in avoid) return null
        val format = try {
            pickFormat(source.audioFormats(videoId).filter { it.url != null }, quality, preferItag)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            attempt.lastError = e
            null
        } catch (e: LinkageError) {
            // A library made for newer phones than this one: the next method may still work.
            attempt.lastError = e
            null
        } ?: return null
        return ResolvedStream(videoId, format.url!!, format, null, null, name, resolvedAtMs = now())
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
                    lastGood = client.name
                    val expires = response.expiresInSeconds?.let { now() + it * 1000 }
                    return ResolvedVideo(
                        videoId = videoId,
                        audio = ResolvedStream(videoId, audio.url!!, audio, response.loudnessDb, expires, client.name, now()),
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

    /** Called when a link from [source] opened, which is the only proof that the method works. */
    fun reportPlaybackWorked(source: String) {
        failures.remove(source)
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

        /** Clients that must say a song is gone before it counts as gone. */
        const val REMOVED_ANSWERS_TO_GIVE_UP = 2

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

        /**
         * High: the best Opus (about 160 kbps). Normal: AAC 128 kbps, else the closest below it.
         * [preferItag], the format a song already started in, wins over both.
         */
        fun pickFormat(formats: List<AudioFormat>, quality: AudioQuality, preferItag: Int? = null): AudioFormat? {
            preferItag?.let { itag -> formats.firstOrNull { it.itag == itag }?.let { return it } }
            return when (quality) {
                AudioQuality.High ->
                    formats.filter { it.isOpus }.maxByOrNull { it.bitrate } ?: formats.maxByOrNull { it.bitrate }
                AudioQuality.Normal ->
                    formats.firstOrNull { it.itag == 140 }
                        ?: formats.filter { it.bitrate in 1..140_000 }.maxByOrNull { it.bitrate }
                        ?: formats.minByOrNull { it.bitrate }
            }
        }
    }
}
