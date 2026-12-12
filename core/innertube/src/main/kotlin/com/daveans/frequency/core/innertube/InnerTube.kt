package com.daveans.frequency.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/** Where content is shown: language and country, taken from the phone until the setting exists. */
data class ContentLocale(val hl: String, val gl: String) {
    companion object {
        fun fromSystem(): ContentLocale {
            val locale = Locale.getDefault()
            val gl = locale.country.takeIf { it.length == 2 } ?: "US"
            return ContentLocale(hl = locale.toLanguageTag().ifBlank { "en" }, gl = gl)
        }
    }
}

/** An InnerTube call that YouTube answered with an error, or that could not be read. */
class InnerTubeException(message: String, val httpCode: Int? = null, cause: Throwable? = null) :
    IOException(message, cause)

/**
 * The low-level InnerTube caller: one POST per endpoint, JSON in and out.
 * It holds no state except the visitor id YouTube hands out, which is reused so requests look
 * like one ongoing visit.
 */
class InnerTube(
    private val http: OkHttpClient,
    var locale: ContentLocale = ContentLocale.fromSystem(),
) {
    @Volatile
    var visitorData: String? = null

    /** The YouTube Music sign-in, or null when signed out. Sent only to the music web client. */
    @Volatile
    var cookie: YouTubeCookie? = null

    internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun post(
        client: YouTubeClient,
        endpoint: String,
        query: Map<String, String> = emptyMap(),
        body: JsonObjectBuilder.() -> Unit,
    ): JsonObject = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.clientName)
                    put("clientVersion", client.clientVersion)
                    put("hl", locale.hl)
                    put("gl", locale.gl)
                    client.osName?.let { put("osName", it) }
                    client.osVersion?.let { put("osVersion", it) }
                    client.deviceMake?.let { put("deviceMake", it) }
                    client.deviceModel?.let { put("deviceModel", it) }
                    client.androidSdkVersion?.let { put("androidSdkVersion", it) }
                    visitorData?.let { put("visitorData", it) }
                }
            }
            body()
        }
        val request = Request.Builder()
            .url(
                buildString {
                    append("${client.host}/youtubei/v1/$endpoint?prettyPrint=false")
                    for ((k, v) in query) append("&").append(k).append("=").append(URLEncoder.encode(v, "UTF-8"))
                },
            )
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", client.userAgent)
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", client.clientId.toString())
            .header("X-YouTube-Client-Version", client.clientVersion)
            .apply {
                if (client.host.startsWith("https://music.") || client.sendsCookie) {
                    header("Origin", client.host)
                    header("Referer", "${client.host}/")
                    val signedIn = cookie?.takeIf { client.sendsCookie }
                    signedIn?.authorization(client.host)?.let { auth ->
                        header("Cookie", signedIn.raw)
                        header("Authorization", auth)
                        header("X-Goog-AuthUser", "0")
                        header("X-Origin", client.host)
                    }
                }
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
            }
            .build()

        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw InnerTubeException("$endpoint via ${client.name}: HTTP ${response.code}", response.code)
            }
            val result = try {
                json.parseToJsonElement(text).obj
            } catch (e: Exception) {
                throw InnerTubeException("$endpoint via ${client.name}: unreadable response", cause = e)
            } ?: throw InnerTubeException("$endpoint via ${client.name}: empty response")
            result.at("responseContext", "visitorData").str?.let { if (visitorData == null) visitorData = it }
            result
        }
    }

    /**
     * A signed-in GET to one of YouTube's stats URLs (a playback report), as the music web app
     * sends it. Nothing is read back.
     */
    suspend fun ping(url: String) = withContext(Dispatchers.IO) {
        val client = YouTubeClient.WEB_REMIX
        val signedIn = cookie ?: return@withContext
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", client.userAgent)
            .header("Origin", client.host)
            .header("Referer", "${client.host}/")
            .header("X-Origin", client.host)
            .header("X-Goog-AuthUser", "0")
            .header("X-YouTube-Client-Name", client.clientId.toString())
            .header("X-YouTube-Client-Version", client.clientVersion)
            .header("Cookie", signedIn.raw)
            .apply {
                signedIn.authorization(client.host)?.let { header("Authorization", it) }
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
            }
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw InnerTubeException("stats ping: HTTP ${response.code}", response.code)
        }
    }

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()
    }
}
