package com.daveans.frequency.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.innertube.AudioFormat
import com.daveans.frequency.core.innertube.AudioQuality
import com.daveans.frequency.core.innertube.PlayerResponse
import com.daveans.frequency.core.innertube.ResolvedStream
import com.daveans.frequency.core.innertube.StreamResolver
import com.daveans.frequency.core.innertube.StreamUnavailableException
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** When YouTube refuses a link, the next method is tried without the player noticing. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MethodSwitchingTest {

    /** Stands in for YouTube's servers: the answer code for each method's links, 200 when absent. */
    private val codes = mutableMapOf<String, Int>()
    private val opened = mutableListOf<DataSpec>()

    private inner class FakeServer : DataSource {
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long {
            opened += dataSpec
            val code = codes[dataSpec.uri.host] ?: 200
            if (code != 200) throw HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), dataSpec, ByteArray(0))
            return dataSpec.length
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int) = C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = opened.lastOrNull()?.uri
        override fun close() = Unit
    }

    private val order = listOf("VISIONOS", "IOS_PRODUCER", "IOS")

    private val resolver = StreamResolver(
        player = { client, id ->
            val format = AudioFormat(140, "https://${client.name}/$id", null, "audio/mp4", 128_000, 1_000)
            PlayerResponse.Playable(id, listOf(format), null, 3600, 1_000)
        },
        clientOrder = { order },
    )

    private val links = object : SongLinks {
        val avoid = mutableSetOf<String>()
        var gaveUp = 0

        override fun linkFor(songId: String, position: Long): ResolvedStream =
            runBlocking { resolver.resolve(songId, AudioQuality.Normal, avoid) }

        override fun refused(songId: String, stream: ResolvedStream) {
            resolver.reportPlaybackFailure(stream.source)
            avoid += stream.source
        }

        override fun worked(songId: String, stream: ResolvedStream) = resolver.reportPlaybackWorked(stream.source)

        override fun gaveUp(songId: String) {
            avoid.clear()
            gaveUp++
        }
    }

    private val source = MethodSwitchingDataSource(FakeServer(), links)

    private fun spec(position: Long = 0) = DataSpec.Builder().setUri(songUri("song1")).setPosition(position).build()

    private fun methodsOpened() = opened.map { it.uri.host!!.uppercase() }

    @Test
    fun `a refused link is replaced by the next method's, from the same place`() {
        codes["VISIONOS"] = 403
        codes["IOS_PRODUCER"] = 403

        assertEquals(600, source.open(spec(position = 400)))
        assertEquals(order, methodsOpened())
        assertTrue(opened.all { it.position == 400L && it.length == 600L })
        assertEquals(0, links.gaveUp)
    }

    @Test
    fun `only when every method is refused does the player hear about it`() {
        order.forEach { codes[it] = 403 }

        val error = assertThrows(StreamUnavailableException::class.java) { source.open(spec()) }
        assertEquals(StreamUnavailableException.Kind.Blocked, error.kind)
        assertEquals(order, methodsOpened())
        assertEquals(1, links.gaveUp)

        // Trying again asks all of them again, so a block that was lifted is noticed at once.
        codes.clear()
        opened.clear()
        source.open(spec())
        assertEquals(1, opened.size)
    }

    @Test
    fun `a server in trouble is not held against the method`() {
        codes["VISIONOS"] = 503
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.open(spec()) }
        assertEquals(listOf("VISIONOS"), methodsOpened())
        assertTrue(links.avoid.isEmpty())
    }

    @Test
    fun `the player repeats a load for a bad connection, not for a final answer`() {
        val policy = SongLoadErrorPolicy()
        fun delayFor(error: IOException) = policy.getRetryDelayMsFor(
            LoadErrorHandlingPolicy.LoadErrorInfo(
                LoadEventInfo(1, spec(), 0),
                MediaLoadData(C.DATA_TYPE_MEDIA),
                error,
                1,
            ),
        )
        assertEquals(C.TIME_UNSET, delayFor(StreamUnavailableException(StreamUnavailableException.Kind.Blocked, "x")))
        assertEquals(C.TIME_UNSET, delayFor(IOException(FormatChangedException("song1"))))
        assertTrue(delayFor(StreamUnavailableException(StreamUnavailableException.Kind.Network, "x")) != C.TIME_UNSET)
        assertTrue(delayFor(IOException("reset")) != C.TIME_UNSET)
    }
}
