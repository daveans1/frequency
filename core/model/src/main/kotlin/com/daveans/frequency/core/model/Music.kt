package com.daveans.frequency.core.model

/**
 * Plain music types shared by every module. They hold no Android or network code.
 * YouTube ids are kept as plain strings.
 */
data class Song(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val album: AlbumRef? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
    /** True for a music video or another video-only track. Frequency still plays its audio only. */
    val isVideo: Boolean = false,
    /** The linked studio song version of a music video, when YouTube Music gives one. */
    val songVersionId: String? = null,
    /** The linked music video, used only to read that video's comments. */
    val musicVideoId: String? = null,
) {
    val artistsText: String get() = artists.joinToString(", ") { it.name }
}

data class ArtistRef(val id: String?, val name: String)

/** The artists that have a page to open, each once. */
fun List<ArtistRef>.withPages(): List<ArtistRef> = filter { it.id != null }.distinctBy { it.id }

data class AlbumRef(val id: String, val title: String)

data class Album(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val year: Int? = null,
    val thumbnailUrl: String? = null,
)

data class Artist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    /** "1.2M subscribers" or "Artist", as YouTube words it. */
    val subtitle: String? = null,
)

data class Playlist(
    val id: String,
    val title: String,
    val songCount: Int? = null,
    val thumbnailUrl: String? = null,
    /** True for a playlist made on this phone rather than one from YouTube Music. */
    val isLocal: Boolean = false,
)

/** A YouTube comment on the playing song (or on its linked music video). */
data class Comment(
    val id: String,
    val authorName: String,
    val authorChannelId: String?,
    val authorAvatarUrl: String?,
    val text: String,
    val publishedText: String,
    /** As YouTube shows it ("1.2K"), or null when nobody liked it. */
    val likeCountText: String?,
    val replyCount: Int,
    /** The moment the comment mentions, in milliseconds, when it has one. */
    val momentMs: Long? = null,
    /** Token that loads this comment's replies, when it has any. */
    val repliesToken: String? = null,
    val isPinned: Boolean = false,
    val isOwn: Boolean = false,
    /** Whether the signed-in person liked it. */
    val isLiked: Boolean = false,
    /** What the signed-in person can do to it; null when signed out. */
    val actions: CommentActions? = null,
)

/** YouTube's own tokens for acting on a comment, sent back as they came. */
data class CommentActions(
    val like: String? = null,
    val unlike: String? = null,
    /** Parameters for replying. */
    val reply: String? = null,
    /** Present on the person's own comments. */
    val delete: String? = null,
)

/** Anything a list can show: search results, shelves, library rows. */
sealed interface BrowseItem {
    val id: String
    val title: String
    val thumbnailUrl: String?
}

data class SongItem(val song: Song) : BrowseItem {
    override val id get() = song.id
    override val title get() = song.title
    override val thumbnailUrl get() = song.thumbnailUrl
}

data class AlbumItem(val album: Album) : BrowseItem {
    override val id get() = album.id
    override val title get() = album.title
    override val thumbnailUrl get() = album.thumbnailUrl
}

data class ArtistItem(val artist: Artist) : BrowseItem {
    override val id get() = artist.id
    override val title get() = artist.name
    override val thumbnailUrl get() = artist.thumbnailUrl
}

data class PlaylistItem(val playlist: Playlist, val author: String? = null) : BrowseItem {
    override val id get() = playlist.id
    override val title get() = playlist.title
    override val thumbnailUrl get() = playlist.thumbnailUrl
}

/** A row of items on Home, an artist page or a mood page, e.g. "New releases". */
data class Shelf(
    val title: String,
    val items: List<BrowseItem>,
    val subtitle: String? = null,
    /** Where YouTube Music's "More" for this shelf leads, when it has one. */
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
    /**
     * Each song is the start of its own mix (YouTube Music's "Song mixes"): tapping one plays it
     * followed by songs like it, instead of playing the shelf as a list.
     */
    val startsMixes: Boolean = false,
)

/** A play of a song, for Listening history. */
data class HistoryEntry(
    val id: Long,
    val song: Song,
    val playedAt: Long,
)

/** Where the queue came from, for "Playing from …" on the player. Tapping it opens [kind]/[id]. */
data class QueueSource(
    val title: String,
    val kind: Kind,
    val id: String? = null,
) {
    enum class Kind { Album, Artist, Playlist, LikedSongs, History, Search, Home, Mood, Radio, Downloads }
}

/** Where a song's offline copy stands. */
enum class DownloadState { Queued, Downloading, Done, Failed }

/** A song in Downloads, with its state and size on the phone. */
data class DownloadedSong(val song: Song, val state: DownloadState, val bytes: Long, val addedAt: Long)

/**
 * A song's music video saved for offline watching: its sound and picture at [height] lines.
 * [bytes] is what is on the phone so far, [totalBytes] the whole video once known (else 0).
 * [paused] while the person has paused video downloads.
 */
data class DownloadedVideo(
    val song: Song,
    val videoId: String,
    val height: Int,
    val state: DownloadState,
    val bytes: Long,
    val totalBytes: Long,
    val progress: Float,
    val paused: Boolean,
    val addedAt: Long,
)

/**
 * Rough sizes for downloads before they start, from a song's length. YouTube only says the real
 * size once a download begins, so screens say "about". Rates are typical for YouTube's own files.
 */
object DownloadSizes {
    private const val DEFAULT_MS = 4 * 60_000L

    /** A song at High quality (about 160 kbps). */
    fun song(durationMs: Long?): Long = bytes(durationMs, SONG_KBPS)

    /** A music video's sound and picture together, at most [height] lines tall. */
    fun video(durationMs: Long?, height: Int): Long = bytes(durationMs, SONG_KBPS + pictureKbps(height))

    private fun pictureKbps(height: Int) = when {
        height <= 360 -> 450
        height <= 480 -> 900
        height <= 720 -> 1_800
        else -> 3_400
    }

    private fun bytes(durationMs: Long?, kbps: Int): Long {
        val ms = durationMs?.takeIf { it > 0 } ?: DEFAULT_MS
        return ms * kbps / 8
    }

    private const val SONG_KBPS = 160
}
