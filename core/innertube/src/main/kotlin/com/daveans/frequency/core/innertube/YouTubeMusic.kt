package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.Shelf
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/** What Frequency asks of YouTube Music. Reading needs no account. */
class YouTubeMusic(val innerTube: InnerTube) {

    /** Music video id to its studio song version (or to itself when there is none). */
    private val songVersions = ConcurrentHashMap<String, String>()

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.All): SearchPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "search") {
            put("query", query)
            filter.params?.let { put("params", URLDecoder.decode(it, "UTF-8")) }
        }
        return Parsers.searchPage(root)
    }

    suspend fun suggestions(input: String): SearchSuggestions {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "music/get_search_suggestions") {
            put("input", input)
        }
        return Parsers.suggestions(root)
    }

    /** The queue YouTube Music would play from this song, with each song's linked counterpart. */
    suspend fun next(videoId: String?, playlistId: String? = null): NextPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "next") {
            videoId?.let { put("videoId", it) }
            playlistId?.let { put("playlistId", it) }
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val page = Parsers.next(root)
        page.items.forEach { song -> song.songVersionId?.let { songVersions[song.id] = it } }
        return page
    }

    /**
     * The id to play for [videoId]: its studio song version when it is a music video that has
     * one, else itself. Uses the link YouTube Music returns with the track, and caches it.
     */
    suspend fun songVersionOf(videoId: String): String {
        songVersions[videoId]?.let { return it }
        val swapped = runCatching { next(videoId) }.getOrNull()
            ?.items?.firstOrNull { it.id == videoId }?.songVersionId
            ?: videoId
        songVersions[videoId] = swapped
        return swapped
    }

    /** More of a radio or queue, from [NextPage.continuation]. */
    suspend fun nextContinuation(token: String): NextPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "next") {
            put("continuation", token)
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
        }
        val page = Parsers.next(root)
        page.items.forEach { song -> song.songVersionId?.let { songVersions[song.id] = it } }
        return page
    }

    /** YouTube Music's own lyrics for [videoId] (plain text), or null when it has none. */
    suspend fun lyrics(videoId: String): Lyrics? {
        val browseId = next(videoId).lyricsBrowseId ?: return null
        return LyricsParsers.youTube(browse(browseId))
    }

    /** A radio of songs like [videoId], starting with it. Used for Start radio and autoplay. */
    suspend fun radio(videoId: String): NextPage = next(videoId, playlistId = "RDAMVM$videoId")

    // ---- browse pages ----

    private suspend fun browse(browseId: String?, params: String? = null, query: Map<String, String> = emptyMap()) =
        innerTube.post(YouTubeClient.WEB_REMIX, "browse", query) {
            browseId?.let { put("browseId", it) }
            params?.let { put("params", it) }
        }

    /** Home. [params] comes from a chip ("Relax", "Energize") to filter it. */
    suspend fun home(params: String? = null): HomePage = BrowseParsers.home(browse("FEmusic_home", params))

    /** More shelves further down Home. */
    suspend fun homeMore(continuation: String): HomePage =
        BrowseParsers.home(browse(null, query = mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")))

    suspend fun album(browseId: String): AlbumPage = BrowseParsers.album(browse(browseId), browseId)

    suspend fun artist(browseId: String): ArtistPage = BrowseParsers.artist(browse(browseId), browseId)

    /** A playlist with up to [maxPages] pages of songs (about 100 songs a page). */
    suspend fun playlist(playlistId: String, maxPages: Int = 10): PlaylistPage {
        val id = playlistId.removePrefix("VL")
        var page = BrowseParsers.playlist(browse("VL$id"), id)
        var token = page.continuation
        var pages = 1
        val songs = page.songs.toMutableList()
        while (token != null && pages < maxPages) {
            val root = innerTube.post(YouTubeClient.WEB_REMIX, "browse") { put("continuation", token) }
            val (more, nextToken) = BrowseParsers.playlistContinuation(root)
            if (more.isEmpty()) break
            songs += more
            token = nextToken
            pages++
        }
        page = page.copy(songs = songs.distinctBy { it.id }, continuation = token)
        return page.copy(playlist = page.playlist.copy(songCount = page.songs.size))
    }

    /** The full page behind a shelf's "More" (for example all of an artist's singles). */
    suspend fun shelfPage(browseId: String, params: String?): Shelf = BrowseParsers.shelfPage(browse(browseId, params))

    suspend fun moods(): List<MoodSection> = BrowseParsers.moods(browse("FEmusic_moods_and_genres"))

    suspend fun moodPage(category: MoodCategory): MoodPage =
        BrowseParsers.moodPage(browse(category.browseId, category.params)).let { page ->
            if (page.title.isBlank()) page.copy(title = category.title) else page
        }

    // ---- comments (read-only, no account) ----

    /** Where [videoId]'s comments start, or that they are turned off. */
    suspend fun commentsStart(videoId: String): CommentsStart {
        val root = innerTube.post(YouTubeClient.WEB, "next") { put("videoId", videoId) }
        return CommentParsers.start(root) ?: throw InnerTubeException("No comment section found")
    }

    /** A page of comments or replies from a token ([CommentsStart.Ready.token], a sort token or a continuation). */
    suspend fun comments(token: String, videoId: String): CommentsPage {
        val root = innerTube.post(YouTubeClient.WEB, "next") { put("continuation", token) }
        return CommentParsers.page(root, videoId)
    }

    internal fun rememberSongVersion(videoId: String, songVersionId: String) {
        songVersions[videoId] = songVersionId
    }

    suspend fun player(client: YouTubeClient, videoId: String): PlayerResponse {
        val root = innerTube.post(client, "player") {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        return Parsers.player(root, videoId)
    }

    /** Who is signed in, or null when YouTube Music answers as signed out. */
    suspend fun accountInfo(): AccountInfo? {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "account/account_menu") {}
        return Parsers.accountInfo(root)
    }
}
