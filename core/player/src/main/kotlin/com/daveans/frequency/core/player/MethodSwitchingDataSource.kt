package com.daveans.frequency.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.daveans.frequency.core.innertube.ResolvedStream
import com.daveans.frequency.core.innertube.StreamUnavailableException
import java.io.IOException

/** Where [MethodSwitchingDataSource] gets a song's links, and where it says how they did. */
internal interface SongLinks {
    /** The link to read [songId] from now, from the next method when the last one was refused. */
    fun linkFor(songId: String, position: Long): ResolvedStream

    /** YouTube refused [stream]'s link. */
    fun refused(songId: String, stream: ResolvedStream)

    /** [stream]'s link opened. */
    fun worked(songId: String, stream: ResolvedStream)

    /** Every method was refused: the next try starts over with all of them. */
    fun gaveUp(songId: String)
}

/**
 * Reads `frequency://song/{id}` from YouTube. When YouTube refuses a link, the next streaming
 * method is asked for another one right away, here on the loading thread, so the player only
 * hears about it when no method is left.
 */
@UnstableApi
internal class MethodSwitchingDataSource(
    private val upstream: DataSource,
    private val links: SongLinks,
) : DataSource {

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val songId = dataSpec.uri.songId() ?: return upstream.open(dataSpec)
        var refusal: HttpDataSource.InvalidResponseCodeException? = null
        repeat(MAX_LINKS) {
            val stream = try {
                links.linkFor(songId, dataSpec.position)
            } catch (e: StreamUnavailableException) {
                if (e.kind == StreamUnavailableException.Kind.Blocked) links.gaveUp(songId)
                throw e
            }
            try {
                return upstream.open(dataSpec.readFrom(stream)).also { links.worked(songId, stream) }
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                upstream.close()
                if (!isRefusal(e.responseCode)) throw e
                links.refused(songId, stream)
                refusal = e
            }
        }
        links.gaveUp(songId)
        throw StreamUnavailableException(StreamUnavailableException.Kind.Blocked, "Every link to $songId was refused", refusal)
    }

    private fun DataSpec.readFrom(stream: ResolvedStream): DataSpec = buildUpon()
        .setUri(stream.url)
        .apply {
            // Ask for the remaining bytes explicitly; YouTube throttles open-ended requests.
            val total = stream.format.contentLength
            if (total != null && length == C.LENGTH_UNSET.toLong()) setLength(total - position)
        }
        .build()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    class Factory(private val upstream: DataSource.Factory, private val links: SongLinks) : DataSource.Factory {
        override fun createDataSource(): DataSource = MethodSwitchingDataSource(upstream.createDataSource(), links)
    }

    companion object {
        /** More links than there are methods, as a stale link is fetched again from the same one. */
        const val MAX_LINKS = 10

        /** Expired or refused (403, 410), or a link that leads nowhere; not a server in trouble (5xx). */
        fun isRefusal(code: Int): Boolean = code in listOf(400, 401, 403, 404, 410, 429)
    }
}

/**
 * The song can only go on in another format, which has to be read from its beginning, without
 * what the cache kept of the old one (see [StreamDataSourceFactory.forgetCached]).
 */
internal class FormatChangedException(songId: String) : IOException("$songId goes on in another format")

/** The first cause of type [T] behind a playback error. */
internal inline fun <reified T : Throwable> Throwable.findCause(): T? =
    generateSequence(this) { it.cause }.take(20).filterIsInstance<T>().firstOrNull()

/** Loads aren't repeated for answers that would be the same a second later; the service decides what's next. */
@UnstableApi
internal class SongLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val error = loadErrorInfo.exception
        val unavailable = error.findCause<StreamUnavailableException>()
        val final = error.findCause<FormatChangedException>() != null ||
            (unavailable != null && unavailable.kind != StreamUnavailableException.Kind.Network)
        return if (final) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}
