package com.daveans.frequency.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * The optional Piped proxy (off by default). Audio links come from a Piped instance the person
 * picks, so the audio streams through that third-party server. Slower, but it helps when
 * YouTube blocks a whole network or region.
 */
class PipedSource(
    private val http: OkHttpClient,
    /** The instance's API address, such as https://pipedapi.example.org, or null when off. */
    private val instance: () -> String?,
) : FallbackStreamSource {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun audioFormats(videoId: String): List<AudioFormat> = withContext(Dispatchers.IO) {
        val base = normalize(instance()) ?: throw IOException("Piped: no instance set")
        val request = Request.Builder().url("$base/streams/$videoId").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Piped: HTTP ${response.code}")
            val root = json.parseToJsonElement(response.body?.string().orEmpty()).obj
                ?: throw IOException("Piped: unreadable response")
            parse(root)
        }
    }

    companion object {
        /** Accepts "pipedapi.example.org" or a full https address; null when it isn't one. */
        fun normalize(raw: String?): String? {
            val trimmed = raw?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
            return withScheme.toHttpUrlOrNull()?.toString()?.trimEnd('/')
        }

        internal fun parse(root: JsonObject): List<AudioFormat> {
            root["error"].str?.let { throw IOException("Piped: $it") }
            return root["audioStreams"].objects.mapNotNull { s ->
                val url = s["url"].str ?: return@mapNotNull null
                val mime = s["mimeType"].str ?: return@mapNotNull null
                val codec = s["codec"].str
                AudioFormat(
                    itag = s["itag"].long?.toInt() ?: -1,
                    url = url,
                    signatureCipher = null,
                    // Piped gives "audio/webm" plus a codec; the picker looks for "opus" or "mp4a".
                    mimeType = if (codec != null && !mime.contains("codecs")) "$mime; codecs=\"$codec\"" else mime,
                    bitrate = s["bitrate"].long?.toInt() ?: 0,
                    contentLength = s["contentLength"].long?.takeIf { it > 0 },
                )
            }
        }
    }
}
