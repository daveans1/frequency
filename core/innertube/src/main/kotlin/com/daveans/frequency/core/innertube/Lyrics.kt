package com.daveans.frequency.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.abs

/** One sung word of a line: the letters from [start] up to [end] in the line's text. */
data class LyricWord(val timeMs: Long, val endMs: Long, val start: Int, val end: Int)

/** One timed line of synced lyrics, with the time of each word when that is known. */
data class LyricLine(val timeMs: Long, val text: String, val words: List<LyricWord> = emptyList())

/** A song's lyrics: synced lines when known, else plain text. [source] is shown under them. */
data class Lyrics(
    val synced: List<LyricLine>?,
    val plain: String?,
    val source: String,
    /** Better ones may exist: a source didn't answer everything it was asked. */
    val unfinished: Boolean = false,
) {
    val isEmpty get() = synced.isNullOrEmpty() && plain.isNullOrBlank()

    /** Some lines know when each word is sung. */
    val hasWords get() = synced?.any { it.words.isNotEmpty() } == true
}

/** Reads LRC text ("[01:02.34] line"). Lines without a time are dropped; metadata tags too. */
object Lrc {
    private val TIME = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<LyricLine> {
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<LyricLine>()
        for (raw in text.lineSequence()) {
            val times = mutableListOf<Long>()
            var rest = raw.trim()
            while (true) {
                val m = TIME.matchAt(rest, 0) ?: break
                val (min, sec, frac) = m.destructured
                val fracMs = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                times += min.toLong() * 60_000 + sec.toLong() * 1_000 + fracMs
                rest = rest.substring(m.range.last + 1)
            }
            if (times.isEmpty()) continue
            // Some files carry word timings like <00:01.20>; the screen shows whole lines.
            val words = rest.replace(Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>"""), "").trim()
            times.forEach { lines += LyricLine((it - offset).coerceAtLeast(0), words) }
        }
        return lines.sortedBy { it.timeMs }
    }

    /** The index of the line playing at [positionMs], or -1 before the first line. */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }
}

/**
 * LRCLIB (lrclib.net): a free, open lyrics database with synced lyrics and no key.
 * Matched by title, artist, album and duration, then by a search when the exact match misses or
 * doesn't know the words' times: the same song is often there many times, and only some copies do.
 */
class LrcLib(
    private val http: OkHttpClient,
    private val baseUrl: String = "https://lrclib.net",
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Asked too often: LRCLIB wants no more requests before this time. */
    @Volatile private var quietUntil = 0L

    suspend fun find(title: String, artist: String, album: String?, durationMs: Long?): Lyrics? =
        withContext(Dispatchers.IO) {
            val seconds = durationMs?.let { it / 1000 }
            val exact = if (seconds != null) {
                get(
                    "/api/get",
                    buildMap {
                        put("track_name", title)
                        put("artist_name", artist)
                        album?.takeIf { it.isNotBlank() }?.let { put("album_name", it) }
                        put("duration", seconds.toString())
                    },
                )?.obj?.let(::toLyrics)
            } else {
                null
            }
            if (exact != null && exact.hasWords) return@withContext exact
            val rows = try {
                get("/api/search", mapOf("track_name" to title, "artist_name" to artist))
                    ?.arr?.mapNotNull { it.obj }
                    .orEmpty()
            } catch (e: IOException) {
                // Lines in hand are worth showing; the words can come later.
                if (exact?.synced != null) return@withContext exact.copy(unfinished = true)
                throw e
            }
            if (seconds != null) {
                rows.filter { it["hasWordSync"].bool == true && it.isSameSong(title, artist, seconds) }
                    .firstNotNullOfOrNull { row -> toLyrics(row)?.takeIf { it.hasWords } }
                    ?.let { return@withContext it }
            }
            if (exact?.synced != null) return@withContext exact
            val found = rows
                .filter { row -> seconds == null || row["duration"].double?.let { abs(it - seconds) <= DURATION_SLACK_S } != false }
                .sortedByDescending { it["syncedLyrics"].str != null }
                .firstNotNullOfOrNull(::toLyrics)
            found?.takeIf { it.synced != null } ?: exact ?: found
        }

    private fun toLyrics(row: JsonObject): Lyrics? {
        if (row["instrumental"].bool == true) return null
        val words = if (row["hasWordSync"].bool == true) row["lyricsfile"].str?.let(Lyricsfile::parse) else null
        val synced = words ?: row["syncedLyrics"].str?.let(Lrc::parse)?.takeIf { it.isNotEmpty() }
        val plain = row["plainLyrics"].str?.takeIf { it.isNotBlank() }
        if (synced == null && plain == null) return null
        return Lyrics(synced, plain, SOURCE)
    }

    /** Stricter than the search: words timed to a remix or another take would run beside the song. */
    private fun JsonObject.isSameSong(title: String, artist: String, seconds: Long): Boolean {
        val length = this["duration"].double ?: return false
        if (abs(length - seconds) > WORDS_SLACK_S) return false
        val theirArtist = this["artistName"].str.orEmpty().lettersOnly()
        val ourArtist = artist.lettersOnly()
        return this["trackName"].str.orEmpty().withoutGuests().lettersOnly() == title.withoutGuests().lettersOnly() &&
            theirArtist.isNotEmpty() && ourArtist.isNotEmpty() && (ourArtist in theirArtist || theirArtist in ourArtist)
    }

    private fun String.withoutGuests() = replace(GUESTS, "")

    private fun String.lettersOnly() = lowercase().filter { it.isLetterOrDigit() }

    private fun get(path: String, params: Map<String, String>): JsonElement? {
        if (System.currentTimeMillis() < quietUntil) throw IOException("LRCLIB: asked to wait")
        val url = (baseUrl + path).toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (response.code == 429) {
                val wait = response.header("Retry-After")?.trim()?.toLongOrNull() ?: DEFAULT_WAIT_S
                quietUntil = System.currentTimeMillis() + wait.coerceIn(1, MAX_WAIT_S) * 1000
            }
            if (!response.isSuccessful) throw IOException("LRCLIB: HTTP ${response.code}")
            return json.parseToJsonElement(response.body?.string().orEmpty())
        }
    }

    companion object {
        const val SOURCE = "LRCLIB"
        private const val USER_AGENT = "Frequency (Android music player)"
        private const val DURATION_SLACK_S = 3.0
        private const val WORDS_SLACK_S = 2.0
        private const val DEFAULT_WAIT_S = 30L
        private const val MAX_WAIT_S = 600L

        /** "(feat. Someone)", which one copy of a song has in its title and another doesn't. */
        private val GUESTS = Regex("""\s*[(\[](?:feat|ft|featuring|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    }
}

/** YouTube Music's own lyrics (plain text), used when LRCLIB has none. */
internal object LyricsParsers {
    fun youTube(root: JsonObject): Lyrics? {
        val shelf = root.findFirst("musicDescriptionShelfRenderer") ?: return null
        val text = shelf.at("description").text()?.takeIf { it.isNotBlank() } ?: return null
        val footer = shelf.at("footer").text()?.removePrefix("Source: ")?.trim()
        return Lyrics(synced = null, plain = text, source = footer?.takeIf { it.isNotBlank() } ?: "YouTube Music")
    }
}
