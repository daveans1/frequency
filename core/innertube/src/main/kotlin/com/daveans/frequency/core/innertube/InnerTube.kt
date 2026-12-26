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

/**
 * The signed-in account as YouTube Music names it. [dataSyncId] is "<id>||" for a personal
 * account and "<page>||<user>" for a brand account (a channel the Google account manages).
 *
 * The cookie alone speaks for the Google account's own profile. A channel is only reached by
 * naming its page on every request, as the music web app does, so [pageId] must be right for plays
 * and library changes to land on the channel the person uses in YouTube Music.
 */
data class AccountIdentity(
    val dataSyncId: String?,
    val visitorData: String?,
    /** The channel's page id when it is known directly (the web page's DELEGATED_SESSION_ID, or the account list). */
    val delegatedPageId: String? = null,
    /** Which signed-in Google account in the cookie (X-Goog-AuthUser); "0" unless the web page said otherwise. */
    val authUser: String = "0",
    /**
     * True when this came from the signed-in web page or the account list, which say which channel
     * is in use. False when it was only learned from an API answer, which speaks for the cookie's
     * default profile.
     */
    val confirmed: Boolean = false,
) {
    /** Sent as context.user.onBehalfOfUser, as the web app and other YouTube Music apps do. */
    val onBehalfOfUser: String?
        get() = dataSyncId?.trim()?.let { id ->
            id.substringBefore("||").trim().ifEmpty { id.substringAfter("||", "").trim() }
        }?.ifEmpty { null } ?: pageId

    /** The brand-account page, sent as X-Goog-PageId; null for a personal account. */
    val pageId: String?
        get() {
            delegatedPageId?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            val id = dataSyncId?.trim() ?: return null
            if ("||" !in id) return null
            val page = id.substringBefore("||").trim()
            return page.takeIf { it.isNotEmpty() && id.substringAfter("||").isNotBlank() }
        }

    /** True when requests speak for a channel rather than the Google account's own profile. */
    val isChannel: Boolean get() = pageId != null
}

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
        set(value) {
            if (value?.raw != field?.raw) identity = null
            field = value
        }

    /**
     * Who YouTube Music says the sign-in is, learned from the first signed-in answer: the account's
     * data sync id and the visitor id YouTube ties to the signed-in session. The music web app sends
     * both with every play it reports; without them a report can land on no account's history.
     */
    @Volatile
    var identity: AccountIdentity? = null
        private set

    /**
     * Sets who the sign-in speaks for, from the signed-in web page or the account list. Call after
     * setting [cookie], since a new cookie forgets the identity.
     */
    fun useIdentity(value: AccountIdentity?) {
        identity = value
    }

    internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * One InnerTube call. With [asAccount] a signed-in request also names the account the way the
     * music web app does (its visitor id, and the channel's page when there is one), so likes,
     * library pages and plays all belong to the channel the person uses. Stream lookups turn it
     * off, keeping the visitor id their tokens were made for. [visitor] is the visitor id to send
     * when the account doesn't bring its own; null sends none, as a first visit does.
     */
    suspend fun post(
        client: YouTubeClient,
        endpoint: String,
        query: Map<String, String> = emptyMap(),
        asAccount: Boolean = true,
        visitor: String? = visitorData,
        body: JsonObjectBuilder.() -> Unit,
    ): JsonObject = withContext(Dispatchers.IO) {
        val account = identity?.takeIf { asAccount && client.sendsCookie && cookie != null }
        val visitorId = account?.visitorData ?: visitor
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
                    visitorId?.let { put("visitorData", it) }
                }
                account?.onBehalfOfUser?.let { putJsonObject("user") { put("onBehalfOfUser", it) } }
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
                        header("X-Goog-AuthUser", identity?.authUser ?: "0")
                        header("X-Origin", client.host)
                        account?.pageId?.let { header("X-Goog-PageId", it) }
                    }
                }
                visitorId?.let { header("X-Goog-Visitor-Id", it) }
            }
            .build()

        // Only YouTube Music's own answers say who the music account is.
        val sentCookie = cookie.takeIf { request.header("Authorization") != null && client.host.startsWith("https://music.") }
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
            if (sentCookie != null && sentCookie === cookie) learnIdentity(result)
            result
        }
    }

    /** Keeps who a signed-in answer says the account is, the first time it says so. */
    private fun learnIdentity(result: JsonObject) {
        val context = result.at("responseContext") ?: return
        if (context.at("mainAppWebResponseContext", "loggedOut").bool == true) return
        val dataSyncId = context.at("mainAppWebResponseContext", "datasyncId").str
        val visitor = context.at("visitorData").str
        val known = identity
        if (known?.confirmed == true) {
            // The page or account list said which channel; an answer may only add a missing visitor id.
            if (known.visitorData == null && visitor != null) identity = known.copy(visitorData = visitor)
            return
        }
        if (known != null && (known.dataSyncId != null || dataSyncId == null)) return
        identity = AccountIdentity(dataSyncId = dataSyncId ?: known?.dataSyncId, visitorData = known?.visitorData ?: visitor)
    }

    /**
     * A plain GET of one of YouTube's own pages or scripts, as a browser asks for it: no sign-in,
     * no account. Throws on a failed answer.
     */
    suspend fun fetchText(url: String, client: YouTubeClient = YouTubeClient.WEB_REMIX): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", client.userAgent)
            .header("Accept-Language", locale.hl)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw InnerTubeException("${request.url.encodedPath}: HTTP ${response.code}", response.code)
            response.body?.string().orEmpty()
        }
    }

    /**
     * A signed-in GET to one of YouTube's stats URLs (a playback or watch-time report), with the
     * headers the music web app sends: the sign-in, the account it is for, and the visitor id of
     * the signed-in session. Returns the HTTP status; nothing else is read back.
     */
    suspend fun ping(
        url: String,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
        asAccount: Boolean = true,
    ): Int = withContext(Dispatchers.IO) {
        val signedIn = cookie ?: throw InnerTubeException("stats ping: not signed in")
        val account = identity?.takeIf { asAccount }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", client.userAgent)
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", client.clientId.toString())
            .header("X-YouTube-Client-Version", client.clientVersion)
            .header("Origin", client.host)
            .header("X-Origin", client.host)
            .header("Referer", "${client.host}/")
            .header("Accept-Language", locale.hl)
            .header("Cache-Control", "no-cache")
            .header("X-Goog-AuthUser", account?.authUser ?: "0")
            .header("Cookie", signedIn.raw)
            .apply {
                signedIn.authorization(client.host)?.let { header("Authorization", it) }
                account?.pageId?.let { header("X-Goog-PageId", it) }
                (account?.visitorData ?: visitorData)?.let { header("X-Goog-Visitor-Id", it) }
            }
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw InnerTubeException("stats ping: HTTP ${response.code}", response.code)
            response.code
        }
    }

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()
    }
}
