package com.daveans.frequency

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.database.FrequencyDatabase
import com.daveans.frequency.core.database.LyricsCache
import com.daveans.frequency.core.database.LyricsEntity
import com.daveans.frequency.core.innertube.InnerTube
import com.daveans.frequency.core.innertube.LrcLib
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.feature.player.LyricsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** Lyrics of downloads must be on the phone before they are opened, and survive a source being down. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class OfflineLyricsTest {
    /** Titles LRCLIB was asked for, in order. */
    private val asked = CopyOnWriteArrayList<String>()
    private val lengths = CopyOnWriteArrayList<String>()

    @Volatile private var lrcLibUp = true
    @Volatile private var youTubeUp = true

    /** Titles LRCLIB knows the time of each word for. */
    private val wordTimed = mutableSetOf<String>()

    /** Titles LRCLIB always fails on. */
    private val broken = mutableSetOf<String>()

    private lateinit var db: FrequencyDatabase
    private lateinit var cache: LyricsCache
    private lateinit var lyrics: LyricsRepository
    private lateinit var offline: OfflineLyrics

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val (code, body) = if (url.host == "lrclib.net") lrcLib(url) else youTube(url)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("-")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private fun lrcLib(url: HttpUrl): Pair<Int, String> {
        val title = url.queryParameter("track_name")!!
        if (url.encodedPath == "/api/get") {
            asked += title
            lengths += url.queryParameter("duration")!!
        }
        if (!lrcLibUp || title in broken) throw IOException("no answer")
        if (title.startsWith("Unknown")) return if (url.encodedPath == "/api/get") 404 to "{}" else 200 to "[]"
        if (title in wordTimed) {
            val file = "version: '1.0'\\nlines:\\n- text: One two\\n  start_ms: 1000\\n  words:\\n  - {text: 'One ', start_ms: 1000}\\n  - {text: two, start_ms: 1500}"
            return 200 to """{"hasWordSync":true,"syncedLyrics":"[00:01.00]One two","lyricsfile":"$file"}""".let { if (url.encodedPath == "/api/get") it else "[$it]" }
        }
        val row = """{"syncedLyrics":"[00:01.00]$title line","plainLyrics":"$title line"}"""
        return 200 to if (url.encodedPath == "/api/get") row else "[$row]"
    }

    /** The video "clip" is 4:10 long and has plain lyrics. */
    private fun youTube(url: HttpUrl): Pair<Int, String> {
        if (!youTubeUp) throw IOException("no answer")
        if (url.encodedPath.endsWith("/browse")) {
            return 200 to """{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"Plain words"}]}}}"""
        }
        return 200 to """
            {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[
              {"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{"contents":[
                {"playlistPanelVideoRenderer":{"videoId":"clip","title":{"runs":[{"text":"Clip"}]},"lengthText":{"runs":[{"text":"4:10"}]}}}
              ]}}}}}},
              {"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"$lyricsTab"}}}}
            ]}}}}}
        """.trimIndent()
    }

    /** "MPLY…" when YouTube Music has lyrics. */
    @Volatile private var lyricsTab = "none"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, FrequencyDatabase::class.java).build()
        cache = LyricsCache(db)
        lyrics = LyricsRepository(cache, LrcLib(client), YouTubeMusic(InnerTube(client)))
        offline = OfflineLyrics(lyrics, pauseMs = 0, retryMs = 1)
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: String, title: String = id) =
        Song(id = id, title = title, artists = listOf(ArtistRef(null, "Someone")), durationMs = 200_000)

    private suspend fun sync(vararg songs: Song, videos: List<DownloadedVideo> = emptyList()) =
        offline.sync(songs.toList(), videos) { true }

    @Test
    fun `lyrics of downloads show with no connection, and are fetched once`() = runBlocking<Unit> {
        assertTrue(sync(song("a"), song("b")))
        lrcLibUp = false
        youTubeUp = false
        assertEquals("a line", lyrics.saved("a")!!.lyrics!!.synced!!.single().text)
        assertTrue(lyrics.saved("b")!!.settled)

        assertTrue(sync(song("a"), song("b")))
        assertEquals(listOf("a", "b"), asked.toList())
    }

    @Test
    fun `a song without lyrics is asked again only after a week`() = runBlocking<Unit> {
        assertTrue(sync(song("a", "Unknown")))
        assertNull(lyrics.saved("a")!!.lyrics)
        assertTrue(sync(song("a", "Unknown")))
        assertEquals(1, asked.size)

        cache.put(LyricsEntity("a", fetchedAt = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000))
        assertFalse(lyrics.saved("a")!!.settled)
        assertTrue(sync(song("a", "Unknown")))
        assertEquals(2, asked.size)
    }

    @Test
    fun `plain lyrics fill in while LRCLIB is down, then timed ones replace them`() = runBlocking<Unit> {
        lrcLibUp = false
        lyricsTab = "MPLYt_1"
        assertFalse(sync(song("a")))
        val plain = lyrics.saved("a")!!
        assertEquals("Plain words", plain.lyrics!!.plain)
        assertFalse(plain.settled)

        lrcLibUp = true
        assertTrue(sync(song("a")))
        assertEquals("a line", lyrics.saved("a")!!.lyrics!!.synced!!.single().text)
    }

    @Test
    fun `a source being down is not remembered as no lyrics`() = runBlocking<Unit> {
        lrcLibUp = false
        assertFalse(sync(song("a")))
        assertNull(lyrics.saved("a"))
    }

    @Test
    fun `songs that keep failing don't hold up the others`() = runBlocking<Unit> {
        val failing = (1..5).map { song("bad$it") }
        failing.forEach { broken += it.title }
        val all = (failing + song("good")).toTypedArray()
        // Five in a row look like an outage, so the first run stops there.
        assertFalse(sync(*all))
        assertNull(lyrics.saved("good"))
        assertFalse(sync(*all))
        assertEquals("good line", lyrics.saved("good")!!.lyrics!!.synced!!.single().text)
    }

    @Test
    fun `nothing is asked while offline`() = runBlocking<Unit> {
        assertFalse(offline.sync(listOf(song("a")), emptyList()) { false })
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a saved video gets lyrics matched to its own length`() = runBlocking<Unit> {
        val video = DownloadedVideo(song("a"), "clip", 480, DownloadState.Done, 1, 1, 1f, paused = false, addedAt = 0)
        assertTrue(sync(song("a"), videos = listOf(video)))
        assertEquals(listOf("200", "250"), lengths.toList())
        assertTrue(lyrics.saved("clip")!!.settled)
    }

    @Test
    fun `word times are saved for offline, and looked for again in lyrics without them after a month`() = runBlocking<Unit> {
        assertTrue(sync(song("a")))
        wordTimed += "a"
        assertTrue(sync(song("a")))
        assertFalse("asked this month already", lyrics.saved("a")!!.lyrics!!.hasWords)

        cache.put(cache.get("a")!!.copy(fetchedAt = System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000))
        assertEquals("still shown meanwhile", "a line", lyrics.saved("a")!!.lyrics!!.synced!!.single().text)
        assertTrue(sync(song("a")))
        lrcLibUp = false
        youTubeUp = false
        val line = lyrics.saved("a")!!.lyrics!!.synced!!.single()
        assertEquals(listOf("One", "two"), line.words.map { line.text.substring(it.start, it.end) })
        assertEquals(listOf(1_000L, 1_500L), line.words.map { it.timeMs })
        assertTrue(lyrics.saved("a")!!.settled)
    }

    @Test
    fun `better lyrics on the phone are never replaced by less`() = runBlocking<Unit> {
        assertTrue(sync(song("a")))
        cache.put(cache.get("a")!!.copy(fetchedAt = 0))
        lyricsTab = "MPLYt_1"
        assertTrue(sync(song("a", "Unknown")))
        assertEquals("a line", lyrics.saved("a")!!.lyrics!!.synced!!.single().text)
        assertTrue(lyrics.saved("a")!!.settled)
    }

    @Test
    fun `an update keeps saved lyrics and asks for the timed ones again`() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = context.getDatabasePath("before-words.db").apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("../core/database/schemas/${FrequencyDatabase::class.java.name}/4.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun make(sql: String) = old.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                make(table.getString("createSql"))
                val indices = table.optJSONArray("indices")
                for (j in 0 until (indices?.length() ?: 0)) make(indices!!.getJSONObject(j).getString("createSql"))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO lyrics (songId, synced, source, fetchedAt) VALUES ('timed', '1000\tHello', 'LRCLIB', 5), ('plain', NULL, 'LyricFind', 5)")
            old.version = 4
        }
        val updated = Room.databaseBuilder(context, FrequencyDatabase::class.java, file.name).build()
        try {
            val cache = LyricsCache(updated)
            assertEquals(LyricsEntity("timed", synced = "1000\tHello", source = "LRCLIB", fetchedAt = 0), cache.get("timed"))
            assertEquals(5L, cache.get("plain")!!.fetchedAt)
        } finally {
            updated.close()
        }
    }
}
