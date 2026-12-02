package com.daveans.frequency.core.innertube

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
    suspend fun next(videoId: String, playlistId: String? = null): NextPage {
        val root = innerTube.post(YouTubeClient.WEB_REMIX, "next") {
            put("videoId", videoId)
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
}
