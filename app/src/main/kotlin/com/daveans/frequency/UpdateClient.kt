package com.daveans.frequency

import com.daveans.frequency.feature.settings.AppUpdate
import com.daveans.frequency.feature.settings.UpdateError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/**
 * The network side of updates, written for slow and patchy mobile data.
 *
 * The check asks GitHub's releases API first, for the notes and the size. That API allows only 60
 * requests an hour per IP address without an account, and a mobile network or a VPN puts many
 * phones behind one address, so it is often refused. When it is, the check reads the release
 * page's redirect instead (github.com/…/releases/latest points at the newest tag), which has no
 * such limit, and builds the APK link from the tag. Both are retried a few times with a pause.
 *
 * What's new comes from CHANGELOG.md at the newest tag, so it covers every version since the
 * installed one and doesn't depend on the API. Without it, the release's own text is used.
 *
 * The download resumes: what came down stays in a .part file, and the next try asks only for the
 * rest with an HTTP range request.
 */
class UpdateClient(
    http: OkHttpClient,
    private val apiUrl: String = LATEST_API,
    private val webUrl: String = LATEST_WEB,
    private val downloadBase: String = DOWNLOAD_BASE,
    private val rawBase: String = RAW_BASE,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    /** Whether another round is worth it; false once the phone has gone offline. */
    private val canRetry: () -> Boolean = { true },
) {
    /** Patient timeouts: on 3G or a weak 4G signal the first bytes can take a while. */
    private val checkHttp = http.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /** For the redirect itself, not the page it points at. */
    private val webHttp = checkHttp.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** The notes are an extra: they mustn't hold up the update itself on a slow line. */
    private val notesHttp = checkHttp.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()

    /** No overall limit, since a big file on a slow line takes as long as it takes; a stall still times out. */
    private val downloadHttp = http.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    /**
     * The newest release when it's newer than [current], or null when this is the newest. Throws
     * the last error when every try of both sources failed.
     */
    suspend fun latest(current: String): AppUpdate? = withContext(Dispatchers.IO) {
        var last: Throwable? = null
        for (round in CHECK_PAUSES_MS.indices) {
            for (source in listOf(::fromApi, ::fromWeb)) {
                try {
                    return@withContext source(current)?.let { withAllNotes(it, current) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    last = e
                }
            }
            if (round == CHECK_PAUSES_MS.lastIndex || !canRetry()) break
            pause(CHECK_PAUSES_MS[round])
        }
        throw last ?: IOException("no source")
    }

    /** [update] with the notes of every version after [current]; unchanged when they can't be read. */
    private fun withAllNotes(update: AppUpdate, current: String): AppUpdate {
        val request = Request.Builder()
            .url("$rawBase/v${update.versionName}/CHANGELOG.md")
            .header("User-Agent", USER_AGENT)
            .build()
        val changelog = try {
            notesHttp.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
        } catch (_: IOException) {
            null
        }
        val notes = Changelog.between(changelog.orEmpty(), current, update.versionName)
        if (notes.isEmpty()) return update
        return update.copy(notes = notes, notesSince = current.substringBefore('-'))
    }

    private fun fromApi(current: String): AppUpdate? {
        val request = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        val body = checkHttp.newCall(request).execute().use { response ->
            // No release published yet.
            if (response.code == 404) return null
            if (!response.isSuccessful) throw HttpError(response.code)
            response.body?.string().orEmpty()
        }
        val release = Json.parseToJsonElement(body) as JsonObject
        val tag = (release["tag_name"] as? JsonPrimitive)?.content ?: throw IOException("no tag")
        if (!isNewer(tag, current)) return null
        val apk = (release["assets"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { (it["name"] as? JsonPrimitive)?.content.orEmpty().endsWith(".apk") }
            // Released moments ago and the APK isn't attached yet: nothing to offer yet.
            ?: return null
        return AppUpdate(
            versionName = tag.removePrefix("v"),
            notes = Changelog.notes((release["body"] as? JsonPrimitive)?.content.orEmpty()),
            apkUrl = (apk["browser_download_url"] as? JsonPrimitive)?.content ?: apkUrl(tag),
            pageUrl = (release["html_url"] as? JsonPrimitive)?.content ?: "$RELEASES_PAGE/tag/$tag",
            sizeBytes = (apk["size"] as? JsonPrimitive)?.longOrNull,
        )
    }

    private fun fromWeb(current: String): AppUpdate? {
        val request = Request.Builder().url(webUrl).header("User-Agent", USER_AGENT).build()
        val location = webHttp.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isRedirect) throw HttpError(response.code)
            response.header("Location") ?: throw IOException("no location")
        }
        // With no release yet, GitHub sends the releases list instead of a tag.
        val tag = tagFromLocation(location) ?: return null
        if (!isNewer(tag, current)) return null
        return AppUpdate(
            versionName = tag.removePrefix("v"),
            notes = emptyList(),
            apkUrl = apkUrl(tag),
            pageUrl = "$RELEASES_PAGE/tag/$tag",
            sizeBytes = null,
        )
    }

    /** The name the release workflow gives the APK (.github/workflows/ci.yml › Publish GitHub Release). */
    private fun apkUrl(tag: String) = "$downloadBase/$tag/frequency-$tag.apk"

    /**
     * One try at downloading [url] into [partial], carrying on from what is already there.
     * Returns when the file is complete; throws when the connection fails, and what came down
     * so far stays for the next try. [onProgress] gets bytes done and the full size when known;
     * [onCall] gets the request, so it can be cancelled at once.
     */
    suspend fun download(
        url: String,
        partial: File,
        onCall: (Call) -> Unit = {},
        onProgress: (done: Long, total: Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        partial.parentFile?.mkdirs()
        val have = if (partial.exists()) partial.length() else 0L
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            // Byte counts must match the file, so no gzip.
            .header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        val call = downloadHttp.newCall(request).also(onCall)
        call.execute().use { response ->
            val append: Boolean
            val total: Long?
            when {
                response.code == 206 -> {
                    val range = parseContentRange(response.header("Content-Range"))
                    if (range == null || range.first != have) {
                        // Not the part that was asked for: start again rather than guess.
                        partial.delete()
                        throw IOException("unexpected range")
                    }
                    append = true
                    total = range.second
                }
                response.code == 416 -> {
                    // Asked for bytes past the end: either the file is already whole, or the .part is wrong.
                    val size = parseContentRange(response.header("Content-Range"))?.second
                    if (size != null && size == have) {
                        onProgress(have, size)
                        return@withContext
                    }
                    partial.delete()
                    throw IOException("range not satisfiable")
                }
                response.isSuccessful -> {
                    // The server sent the whole file (no range support): start over.
                    append = false
                    total = response.body?.contentLength()?.takeIf { it > 0 }
                }
                else -> throw HttpError(response.code)
            }
            val body = response.body ?: throw IOException("empty")
            var done = if (append) have else 0L
            onProgress(done, total)
            body.byteStream().use { input ->
                FileOutputStream(partial, append).use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            if (total != null && done != total) throw IOException("incomplete: $done of $total")
        }
    }

    /** GitHub answered with an error status. */
    class HttpError(val code: Int) : IOException("HTTP $code")

    companion object {
        const val LATEST_API = "https://api.github.com/repos/daveans1/frequency/releases/latest"
        const val RELEASES_PAGE = "https://github.com/daveans1/frequency/releases"
        const val LATEST_WEB = "$RELEASES_PAGE/latest"
        const val DOWNLOAD_BASE = "$RELEASES_PAGE/download"
        const val RAW_BASE = "https://raw.githubusercontent.com/daveans1/frequency"
        private const val USER_AGENT = "Frequency-Android"

        /** Pauses after each round of the check (both sources); three rounds in all. */
        private val CHECK_PAUSES_MS = longArrayOf(2_000, 5_000, 0)

        /** "v0.2.0" against "0.1.0-preview": compares the numbers only. */
        fun isNewer(tag: String, current: String): Boolean {
            fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(tag)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        /** "…/releases/tag/v0.1.35" (absolute or not) → "v0.1.35". */
        fun tagFromLocation(location: String): String? =
            location.substringAfter("/releases/tag/", "").substringBefore('?').substringBefore('#')
                .trimEnd('/').takeIf { it.isNotEmpty() && !it.contains('/') }
                ?.let { java.net.URLDecoder.decode(it, "UTF-8") }

        // "bytes 100-199/200" gives (100, 200); "bytes */200" gives (-1, 200); a size of "*" gives null.
        fun parseContentRange(header: String?): Pair<Long, Long?>? {
            val value = header?.trim()?.removePrefix("bytes")?.trim() ?: return null
            val range = value.substringBefore('/')
            val size = value.substringAfter('/', "").trim().toLongOrNull()
            val start = if (range == "*") -1L else range.substringBefore('-').trim().toLongOrNull() ?: return null
            return start to size
        }

        /** What to tell the person about [e], given whether the phone has a network now. */
        fun classify(e: Throwable?, online: Boolean): UpdateError = when {
            !online -> UpdateError.Offline
            e.isTimeout() -> UpdateError.Slow
            else -> UpdateError.Unreachable
        }

        private fun Throwable?.isTimeout(): Boolean {
            var t = this
            while (t != null) {
                // SocketTimeoutException is an InterruptedIOException; so is OkHttp's call timeout.
                if (t is InterruptedIOException) return true
                t = t.cause
            }
            return false
        }
    }
}
