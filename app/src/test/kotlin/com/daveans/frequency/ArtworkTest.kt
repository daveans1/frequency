package com.daveans.frequency

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.imageDecoderEnabled
import coil3.network.ConnectivityChecker
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Covers loaded once must show again without a connection, at any size and with Coil's cache gone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoilApi::class)
class ArtworkTest {
    @get:Rule
    val folder = TemporaryFolder()

    private enum class Net { Up, Down, Stalled }

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requested = CopyOnWriteArrayList<String>()

    @Volatile private var net = Net.Up

    /** What the phone believes, which can differ from what gets through. */
    @Volatile private var saysOnline = true
    private lateinit var files: File
    private lateinit var store: ArtworkStore
    private lateinit var loader: ImageLoader

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        if (chain.request().cacheControl.onlyIfCached) throw IOException("cache only")
        requested += url
        when (net) {
            Net.Down -> throw IOException("no connection")
            Net.Stalled -> { Thread.sleep(3_000); throw IOException("timed out") }
            Net.Up -> Unit
        }
        val sized = Regex("=w(\\d+)-h(\\d+)").find(url)
        val (w, h) = when {
            sized != null -> sized.groupValues[1].toInt() to sized.groupValues[2].toInt()
            "mqdefault" in url -> 320 to 180
            else -> 480 to 360
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(jpeg(w, h).toResponseBody("image/jpeg".toMediaType())).build()
    }.build()

    @Before
    fun setUp() {
        files = folder.newFolder("files")
        restart()
    }

    @After
    fun tearDown() {
        loader.shutdown()
        scope.cancel()
    }

    @Test
    fun `a cover seen in a list shows in the full player offline, after the image cache was emptied`() = runBlocking<Unit> {
        assertShown(load(SMALL, 112))
        awaitSaved(SMALL)
        goOffline()
        restart()
        assertShown(load(LARGE, 640))
        assertShown(load(SMALL, 112))
    }

    @Test
    fun `the sharpest copy seen is the one kept`() = runBlocking<Unit> {
        load(SMALL, 112)
        awaitSaved(SMALL)
        assertEquals(640, assertShown(load(LARGE, 640)).image.width)
        awaitSaved(SMALL) { it.width == 1080 }
        goOffline()
        restart()
        assertEquals(640, assertShown(load(LARGE, 640)).image.width)
    }

    @Test
    fun `a saved cover that is sharp enough doesn't use data`() = runBlocking<Unit> {
        load(LARGE, 640)
        awaitSaved(LARGE)
        requested.clear()
        restart()
        assertShown(load(SMALL, 112))
        assertEquals(emptyList<String>(), requested.toList())
    }

    @Test
    fun `the saved cover shows when the phone says online but nothing gets through`() = runBlocking<Unit> {
        load(SMALL, 112)
        awaitSaved(SMALL)
        net = Net.Stalled
        restart()
        val started = System.nanoTime()
        assertShown(load(LARGE, 640))
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 2_500)
    }

    @Test
    fun `on mobile data what's kept is fetched small, and at full size once on Wi-Fi`() = runBlocking<Unit> {
        val liked = "https://lh3.googleusercontent.com/liked=w544-h544-l90-rj"
        sync(CoverFetch.Light, listOf(COVER), listOf(liked))
        assertEquals(ArtworkStore.LIGHT_PX, store.find(COVER)?.width)
        assertNull(store.find(liked))

        sync(CoverFetch.Full, listOf(COVER), listOf(liked))
        assertEquals(ArtworkStore.FULL_PX, store.find(COVER)?.width)
        assertEquals(ArtworkStore.FULL_PX, store.find(liked)?.width)

        requested.clear()
        restart()
        sync(CoverFetch.Full, listOf(COVER), listOf(liked))
        assertEquals(emptyList<String>(), requested.toList())
    }

    @Test
    fun `a downloaded video's frame is there offline without ever being drawn`() = runBlocking<Unit> {
        val frame = "https://i.ytimg.com/vi/abc123/mqdefault.jpg"
        sync(CoverFetch.Light, listOf(frame), emptyList())
        goOffline()
        restart()
        assertShown(load(frame, 192))
    }

    @Test
    fun `a frame with black bars doesn't replace a clean one`() = runBlocking<Unit> {
        load("https://i.ytimg.com/vi/abc123/mqdefault.jpg", 192)
        awaitSaved("https://i.ytimg.com/vi/abc123/mqdefault.jpg")
        sync(CoverFetch.Full, listOf("https://i.ytimg.com/vi/abc123/hqdefault.jpg"), emptyList())
        val saved = store.find("https://i.ytimg.com/vi/abc123/hqdefault.jpg")
        assertNotNull(saved)
        assertFalse(saved!!.barred)
    }

    @Test
    fun `a cover never loaded still fails offline`() = runBlocking<Unit> {
        goOffline()
        assertFalse(load(SMALL, 112) is SuccessResult)
    }

    private fun goOffline() {
        net = Net.Down
        saysOnline = false
    }

    /** The app started again, with Android having emptied its cache folder. */
    private fun restart() {
        if (::loader.isInitialized) loader.shutdown()
        store = ArtworkStore(files)
        val fresh = store
        lateinit var made: ImageLoader
        made = ImageLoader.Builder(context)
            .components {
                add(SavedArtworkInterceptor({ fresh }, { made }, scope, { saysOnline }, patienceMs = 1_500))
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { client },
                        // Robolectric's phone has no network; whether there is one is up to each test.
                        connectivityChecker = { ConnectivityChecker { saysOnline } },
                    ),
                )
            }
            // Robolectric can't run ImageDecoder; BitmapFactory reads the same files.
            .imageDecoderEnabled(false)
            .diskCache { DiskCache.Builder().directory(folder.newFolder()).maxSizeBytes(50L * 1024 * 1024).build() }
            .build()
        loader = made
    }

    private suspend fun load(url: String, px: Int): ImageResult =
        loader.execute(ImageRequest.Builder(context).data(url).size(px).build())

    private fun assertShown(result: ImageResult): SuccessResult {
        if (result is ErrorResult) throw AssertionError("The cover didn't show", result.throwable)
        return result as SuccessResult
    }

    private suspend fun sync(mode: CoverFetch, essential: List<String>, extra: List<String>) =
        store.sync(essential, extra, loader, context) { mode }

    private suspend fun awaitSaved(url: String, until: (SavedCover) -> Boolean = { true }) = withTimeout(5_000) {
        while (store.find(url)?.let(until) != true) delay(20)
    }

    private fun jpeg(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray()
    }

    private companion object {
        const val COVER = "https://lh3.googleusercontent.com/cover=w544-h544-l90-rj"
        const val SMALL = "https://lh3.googleusercontent.com/cover=w120-h120-l90-rj"
        const val LARGE = "https://lh3.googleusercontent.com/cover=w1080-h1080-l90-rj"
    }
}
