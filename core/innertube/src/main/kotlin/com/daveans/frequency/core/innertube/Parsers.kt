package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.Playlist
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Turns InnerTube JSON into Frequency's models. Pure functions, tested against saved responses
 * in src/test/resources/responses. Each item is parsed on its own, so one odd row is skipped
 * rather than breaking a page.
 */
internal object Parsers {

    internal const val ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    internal const val USER_CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    internal const val ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    internal const val PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
    private const val SONG_TYPE = "MUSIC_VIDEO_TYPE_ATV"
    private val SEPARATOR = Regex("^\\s*[•·]\\s*$")
    internal val DURATION = Regex("^\\d{1,2}(:\\d{2}){1,2}$")
    internal val YEAR = Regex("^\\d{4}$")
    /** "4.4M plays", "1.2B views", "108M monthly audience": counts, never an artist. */
    private val COUNT = Regex("(?i)^[\\d.,]+\\s*[KMB]?\\s+(monthly\\s+)?(plays?|views?|listeners?|subscribers?|audience)$")
    private val COLUMN_SEPARATOR = JsonObject(mapOf("text" to JsonPrimitive(" • ")))
    private val TYPE_LABELS = setOf("Song", "Video", "Episode", "Podcast", "Album", "Single", "EP", "Playlist", "Artist")

    // ---- account ----

    fun accountInfo(root: JsonObject): AccountInfo? {
        val header = root.at(
            "actions", 0, "openPopupAction", "popup", "multiPageMenuRenderer", "header", "activeAccountHeaderRenderer",
        ) ?: return null
        val name = header.at("accountName").text()?.trim()?.ifEmpty { null } ?: return null
        return AccountInfo(
            name = name,
            handle = header.at("channelHandle").text()?.trim()?.ifEmpty { null },
            photoUrl = header.at("accountPhoto", "thumbnails").bestThumbnail(),
        )
    }

    // ---- search ----

    fun searchPage(root: JsonObject): SearchPage {
        val sections = root.at(
            "contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content",
            "sectionListRenderer", "contents",
        ).objects
        var top: BrowseItem? = null
        val items = mutableListOf<BrowseItem>()
        var continuation: String? = null
        for (section in sections) {
            section["musicCardShelfRenderer"].obj?.let { card ->
                if (top == null) top = runCatching { cardItem(card) }.getOrNull()
                // Rows under an artist or album top result leave out the artist it implies.
                val implied = when (val t = top) {
                    is ArtistItem -> listOf(ArtistRef(t.artist.id, t.artist.name))
                    is AlbumItem -> t.album.artists
                    else -> emptyList()
                }
                card["contents"].objects.forEach { row ->
                    row["musicResponsiveListItemRenderer"].obj?.let { r ->
                        runCatching { responsiveItem(r) }.getOrNull()
                            ?.let { if (it is SongItem && it.song.artists.isEmpty() && implied.isNotEmpty()) SongItem(it.song.copy(artists = implied)) else it }
                            ?.let(items::add)
                    }
                }
            }
            // The All tab now sends most results as one-row item sections instead of shelves.
            section.at("itemSectionRenderer", "contents").objects.forEach { row ->
                row["musicResponsiveListItemRenderer"].obj?.let { r ->
                    runCatching { responsiveItem(r) }.getOrNull()?.let(items::add)
                }
            }
            section["musicShelfRenderer"].obj?.let { shelf ->
                shelf["contents"].objects.forEach { row ->
                    row["musicResponsiveListItemRenderer"].obj?.let { r ->
                        runCatching { responsiveItem(r) }.getOrNull()?.let(items::add)
                    }
                }
                continuation = continuation ?: shelf.at("continuations", 0, "nextContinuationData", "continuation").str
            }
        }
        val distinct = items.distinctBy { it.id }.filterNot { it.id == top?.id }
        return SearchPage(topResult = top, items = distinct, continuation = continuation)
    }

    fun suggestions(root: JsonObject): SearchSuggestions {
        val queries = mutableListOf<String>()
        val items = mutableListOf<BrowseItem>()
        root["contents"].objects.forEach { section ->
            section.at("searchSuggestionsSectionRenderer", "contents").objects.forEach { row ->
                row["searchSuggestionRenderer"].obj?.let { s ->
                    (s.at("navigationEndpoint", "searchEndpoint", "query").str ?: s["suggestion"].text())
                        ?.let(queries::add)
                }
                row["musicResponsiveListItemRenderer"].obj?.let { r ->
                    runCatching { responsiveItem(r) }.getOrNull()?.let(items::add)
                }
            }
        }
        return SearchSuggestions(queries.distinct(), items)
    }

    /** A row in a shelf: a song, video, album, artist or playlist. */
    fun responsiveItem(r: JsonObject): BrowseItem? {
        val columns = r["flexColumns"].objects.map { it.at("musicResponsiveListItemFlexColumnRenderer", "text") }
        val title = columns.getOrNull(0).text()?.trim().orEmpty()
        if (title.isEmpty()) return null
        // Each column is its own group: a separator between them keeps "4:17" and "4.4M plays" apart.
        val subtitleRuns = columns.drop(1).map { it.at("runs").objects }.filter { it.isNotEmpty() }
            .flatMapIndexed { i, runs -> if (i == 0) runs else listOf(COLUMN_SEPARATOR) + runs }
        val thumbnail = r.at("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()

        val browse = r.at("navigationEndpoint", "browseEndpoint")
        val pageType = browse.pageType()
        val browseId = browse.at("browseId").str
        if (browseId != null && pageType != null) {
            return browseItem(pageType, browseId, title, subtitleRuns, thumbnail)
        }

        val watch = r.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint")
            ?: columns.getOrNull(0).at("runs", 0, "navigationEndpoint", "watchEndpoint")
        val videoId = r.at("playlistItemData", "videoId").str ?: watch.at("videoId").str ?: return null
        val fixed = r.at("fixedColumns", 0, "musicResponsiveListItemFixedColumnRenderer", "text").text()
        return SongItem(song(videoId, title, subtitleRuns, thumbnail, watch.musicVideoType(), fixed))
    }

    private fun cardItem(card: JsonObject): BrowseItem? {
        val titleRun = card.at("title", "runs", 0) ?: return null
        val title = titleRun.at("text").str ?: return null
        val subtitleRuns = card.at("subtitle", "runs").objects
        val thumbnail = card.at("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails").bestThumbnail()
        val endpoint = titleRun.at("navigationEndpoint")
        endpoint.at("watchEndpoint")?.let { watch ->
            val videoId = watch.at("videoId").str ?: return null
            return SongItem(song(videoId, title, subtitleRuns, thumbnail, watch.musicVideoType()))
        }
        val browse = endpoint.at("browseEndpoint") ?: return null
        val browseId = browse.at("browseId").str ?: return null
        val pageType = browse.pageType() ?: return null
        return browseItem(pageType, browseId, title, subtitleRuns, thumbnail)
    }

    internal fun browseItem(
        pageType: String,
        browseId: String,
        title: String,
        subtitleRuns: List<JsonObject>,
        thumbnail: String?,
    ): BrowseItem? = when (pageType) {
        ARTIST, USER_CHANNEL -> ArtistItem(Artist(id = browseId, name = title, thumbnailUrl = thumbnail))
        ALBUM -> AlbumItem(
            Album(
                id = browseId,
                title = title,
                artists = artistsOf(subtitleRuns),
                year = subtitleRuns.firstNotNullOfOrNull { it["text"].str?.trim()?.takeIf(YEAR::matches)?.toInt() },
                thumbnailUrl = thumbnail,
            ),
        )
        PLAYLIST -> PlaylistItem(
            Playlist(id = browseId.removePrefix("VL"), title = title, thumbnailUrl = thumbnail),
            author = artistsOf(subtitleRuns).firstOrNull()?.name,
        )
        else -> null
    }

    internal fun song(
        videoId: String,
        title: String,
        subtitleRuns: List<JsonObject>,
        thumbnail: String?,
        musicVideoType: String?,
        durationText: String? = null,
    ): Song {
        val groups = groups(subtitleRuns)
        val albumRun = subtitleRuns.firstOrNull { it.at("navigationEndpoint", "browseEndpoint").pageType() == ALBUM }
        val duration = durationText?.trim()?.takeIf(DURATION::matches)
            ?: groups.lastOrNull { it.singleOrNull()?.get("text").str?.trim()?.let(DURATION::matches) == true }
                ?.single()?.get("text").str?.trim()
        var artists = artistsOf(subtitleRuns)
        if (artists.isEmpty()) {
            // Artists without links (e.g. "Various Artists"): the first plain group, skipping the
            // type label ("Song", "Video") that an unfiltered search puts first.
            groups
                .map { g -> g.joinToString("") { it["text"].str.orEmpty() }.trim() to g }
                .firstOrNull { (text, g) ->
                    text.isNotEmpty() && text !in TYPE_LABELS && g.none { it.at("navigationEndpoint") != null } &&
                        !DURATION.matches(text) && !YEAR.matches(text) && !COUNT.matches(text)
                }
                ?.let { (text, _) -> artists = listOf(ArtistRef(null, text)) }
        }
        val isVideo = musicVideoType != null && musicVideoType != SONG_TYPE
        return Song(
            id = videoId,
            title = title,
            artists = artists,
            album = albumRun?.let { run ->
                val id = run.at("navigationEndpoint", "browseEndpoint", "browseId").str
                val name = run["text"].str
                if (id != null && name != null) AlbumRef(id, name) else null
            },
            durationMs = parseDurationMs(duration),
            thumbnailUrl = thumbnail,
            isVideo = isVideo,
        )
    }

    internal fun artistsOf(runs: List<JsonObject>): List<ArtistRef> = runs.mapNotNull { run ->
        val browse = run.at("navigationEndpoint", "browseEndpoint") ?: return@mapNotNull null
        val type = browse.pageType()
        val id = browse.at("browseId").str
        if (type == ARTIST || type == USER_CHANNEL || (type == null && id?.startsWith("UC") == true)) {
            ArtistRef(id, run["text"].str.orEmpty().trim())
        } else {
            null
        }
    }.filter { it.name.isNotEmpty() }.distinctBy { it.id ?: it.name }

    /** Splits subtitle runs on the " • " separators. */
    internal fun groups(runs: List<JsonObject>): List<List<JsonObject>> {
        val result = mutableListOf<MutableList<JsonObject>>(mutableListOf())
        for (run in runs) {
            if (SEPARATOR.matches(run["text"].str.orEmpty())) result += mutableListOf<JsonObject>() else result.last() += run
        }
        return result.filter { it.isNotEmpty() }
    }

    internal fun JsonElement?.pageType(): String? =
        at("browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType").str

    internal fun JsonElement?.musicVideoType(): String? =
        at("watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType").str

    // ---- player ----

    fun player(root: JsonObject, requestedId: String): PlayerResponse {
        val status = root.at("playabilityStatus", "status").str ?: "ERROR"
        if (status != "OK") {
            return PlayerResponse.Blocked(status, root.at("playabilityStatus", "reason").str)
        }
        val streaming = root["streamingData"]
        val videoFormats = streaming.at("adaptiveFormats").objects.mapNotNull { f ->
            val mime = f["mimeType"].str ?: return@mapNotNull null
            if (!mime.startsWith("video/")) return@mapNotNull null
            VideoFormat(
                itag = f["itag"].long?.toInt() ?: return@mapNotNull null,
                url = f["url"].str,
                mimeType = mime,
                width = f["width"].long?.toInt() ?: 0,
                height = f["height"].long?.toInt() ?: 0,
                bitrate = (f["bitrate"].long ?: f["averageBitrate"].long ?: 0L).toInt(),
                contentLength = f["contentLength"].long,
            )
        }
        val formats = streaming.at("adaptiveFormats").objects.mapNotNull { f ->
            val mime = f["mimeType"].str ?: return@mapNotNull null
            if (!mime.startsWith("audio/")) return@mapNotNull null
            AudioFormat(
                itag = f["itag"].long?.toInt() ?: return@mapNotNull null,
                url = f["url"].str,
                signatureCipher = f["signatureCipher"].str ?: f["cipher"].str,
                mimeType = mime,
                bitrate = (f["bitrate"].long ?: f["averageBitrate"].long ?: 0L).toInt(),
                contentLength = f["contentLength"].long,
            )
        }
        if (formats.isEmpty()) return PlayerResponse.Blocked("NO_AUDIO", "No audio formats in the response")
        return PlayerResponse.Playable(
            videoId = root.at("videoDetails", "videoId").str ?: requestedId,
            formats = formats,
            loudnessDb = root.at("playerConfig", "audioConfig", "loudnessDb").double,
            expiresInSeconds = streaming.at("expiresInSeconds").long,
            durationMs = root.at("videoDetails", "lengthSeconds").long?.times(1000),
            videoFormats = videoFormats,
        )
    }

    /** The visitor id YouTube hands out with an answer. */
    fun visitorData(root: JsonObject): String? = root.at("responseContext", "visitorData").str

    /** A player response's view count (plays), when it has one. */
    fun viewCount(root: JsonObject): Long? =
        root.at("videoDetails", "viewCount").str?.toLongOrNull()?.takeIf { it >= 0 }

    /** The playback stats URL a signed-in player response carries, used to count a listen. */
    fun playbackStatsUrl(root: JsonObject): String? = statsUrl(root, "videostatsPlaybackUrl")

    /** The watch-time stats URL from the same response, which reports how long the song played. */
    fun watchtimeStatsUrl(root: JsonObject): String? = statsUrl(root, "videostatsWatchtimeUrl")

    private fun statsUrl(root: JsonObject, key: String): String? =
        root.at("playbackTracking", key, "baseUrl").str?.takeIf { it.startsWith("https://") }
            ?.let { if ('?' in it) it else "$it?" }

    /**
     * A stats URL with [params] set, replacing any the URL already carries (YouTube sometimes
     * puts its own cpn in), as the music web app sends it.
     */
    fun statsUrlWith(url: String, params: Map<String, String>): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val builder = parsed.newBuilder()
        for ((key, value) in params) builder.setQueryParameter(key, value)
        return builder.build().toString()
    }

    /**
     * The profiles in YouTube Music's channel switcher (account/accounts_list): the Google
     * account's own and each channel it manages, in either of the two shapes YouTube sends.
     */
    fun channels(root: JsonObject): List<YouTubeChannel> =
        (root.findAll("accountItem") + root.findAll("accountItemRenderer")).mapNotNull { item ->
            val name = item.at("accountName").text()?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            val tokens = item.at("serviceEndpoint", "selectActiveIdentityEndpoint", "supportedTokens").objects
            val dataSyncId = tokens.firstNotNullOfOrNull { it.at("datasyncIdToken", "datasyncIdToken").str }?.trim()
            val tokenPage = tokens.firstNotNullOfOrNull { it.at("pageIdToken", "pageId").str }?.trim()
            val pageId = if (dataSyncId != null && "||" in dataSyncId) {
                AccountIdentity(dataSyncId, null).pageId
            } else {
                tokenPage?.ifEmpty { null }
            }
            YouTubeChannel(
                name = name,
                handle = item.at("channelHandle").text()?.trim()?.ifEmpty { null },
                photoUrl = item.at("accountPhoto", "thumbnails").bestThumbnail(),
                selected = item.at("isSelected").bool == true,
                pageId = pageId,
                dataSyncId = dataSyncId?.ifEmpty { null },
            )
        }.distinctBy { it.key ?: it.name }

    /** The video ids at the top of the history page (FEmusic_history), newest first. */
    fun historyVideoIds(root: JsonObject, limit: Int): List<String> =
        root.findAll("musicResponsiveListItemRenderer").asSequence().mapNotNull { row ->
            row.at("playlistItemData", "videoId").str
                ?: row.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer",
                    "playNavigationEndpoint", "watchEndpoint", "videoId").str
                ?: row.findFirst("watchEndpoint").at("videoId").str
        }.take(limit).toList()

    /** True when YouTube answered a signed-in request as if no one were signed in. */
    fun answeredSignedOut(root: JsonObject): Boolean =
        root.at("responseContext", "mainAppWebResponseContext", "loggedOut").bool == true

    /** The player's verdict on a song ("OK", "LOGIN_REQUIRED", "UNPLAYABLE", ...), if it gave one. */
    fun playabilityStatus(root: JsonObject): String? = root.at("playabilityStatus", "status").str

    /** Why the player refused, in YouTube's words ("Video unavailable", ...), if it said. */
    fun playabilityReason(root: JsonObject): String? =
        (root.at("playabilityStatus", "reason").str ?: root.at("playabilityStatus", "errorScreen").findFirst("reason").text())
            ?.trim()?.ifEmpty { null }

    // ---- web player setup (for listen reports) ----

    private val CLIENT_VERSION = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"([0-9][0-9.]+)"""")
    private val PLAYER_ID = Regex("""/s/player/([a-zA-Z0-9_-]+)/""")
    private val SIGNATURE_TIMESTAMP = Regex("""(?:signatureTimestamp|\bsts)\s*:\s*(\d{5})(?!\d)""")

    /** The music web app's own version, from its page's ytcfg: "1.20261215.01.00". */
    fun webClientVersion(page: String): String? = CLIENT_VERSION.find(page)?.groupValues?.get(1)

    /** The id of the JavaScript player a page or the iframe API loads. */
    fun playerJsId(page: String): String? = PLAYER_ID.find(page.replace("\\/", "/"))?.groupValues?.get(1)

    /**
     * The signature timestamp written into the JavaScript player. The web player sends it with
     * every player request; without it YouTube answers UNPLAYABLE, "The page needs to be reloaded."
     */
    fun signatureTimestamp(playerJs: String): Int? = SIGNATURE_TIMESTAMP.find(playerJs)?.groupValues?.get(1)?.toIntOrNull()

    // ---- next (queue, song versions) ----

    fun next(root: JsonObject): NextPage {
        val panel = root.at(
            "contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer",
            "watchNextTabbedResultsRenderer", "tabs", 0, "tabRenderer", "content",
            "musicQueueRenderer", "content", "playlistPanelRenderer",
        ) ?: root.findFirst("playlistPanelRenderer")
            ?: root.at("continuationContents", "playlistPanelContinuation")
        val songs = panel.at("contents").objects.mapNotNull { row ->
            runCatching { queueRow(row) }.getOrNull()
        }
        val continuation = panel.at("continuations", 0, "nextRadioContinuationData", "continuation").str
            ?: panel.at("continuations", 0, "nextContinuationData", "continuation").str
        val lyricsBrowseId = root.at(
            "contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer",
            "watchNextTabbedResultsRenderer", "tabs",
        ).objects
            .mapNotNull { it.at("tabRenderer", "endpoint", "browseEndpoint", "browseId").str }
            .firstOrNull { it.startsWith("MPLY") }
        return NextPage(songs, continuation, lyricsBrowseId)
    }

    private fun queueRow(row: JsonObject): Song? {
        row["playlistPanelVideoRenderer"].obj?.let { return panelVideo(it, counterpart = null) }
        val wrapper = row["playlistPanelVideoWrapperRenderer"].obj ?: return null
        val primary = wrapper.at("primaryRenderer", "playlistPanelVideoRenderer").obj ?: return null
        val counterpart = wrapper.at("counterpart").objects
            .mapNotNull { it.at("counterpartRenderer", "playlistPanelVideoRenderer").obj }
            .firstOrNull()
            ?.let { panelVideo(it, counterpart = null) }
        return panelVideo(primary, counterpart)
    }

    private fun panelVideo(v: JsonObject, counterpart: Song?): Song? {
        val videoId = v["videoId"].str ?: v.at("navigationEndpoint", "watchEndpoint", "videoId").str ?: return null
        val title = v["title"].text() ?: return null
        val byline = v.at("longBylineText", "runs").objects
        val base = song(
            videoId = videoId,
            title = title,
            subtitleRuns = byline,
            thumbnail = v.at("thumbnail", "thumbnails").bestThumbnail(),
            musicVideoType = v.at("navigationEndpoint", "watchEndpoint").musicVideoType(),
        ).let { s ->
            val artists = s.artists.ifEmpty {
                byline.firstOrNull()?.get("text").str?.let { listOf(ArtistRef(null, it)) }.orEmpty()
            }
            s.copy(artists = artists, durationMs = parseDurationMs(v["lengthText"].text()) ?: s.durationMs)
        }
        if (counterpart == null) return base
        return when {
            base.isVideo && !counterpart.isVideo -> base.copy(songVersionId = counterpart.id)
            !base.isVideo && counterpart.isVideo -> base.copy(musicVideoId = counterpart.id)
            else -> base
        }
    }
}
