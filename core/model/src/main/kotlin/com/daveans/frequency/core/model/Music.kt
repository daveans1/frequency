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
)

data class Playlist(
    val id: String,
    val title: String,
    val songCount: Int? = null,
    val thumbnailUrl: String? = null,
    /** True for a playlist made on this phone rather than one from YouTube Music. */
    val isLocal: Boolean = false,
)

/** A YouTube comment on the playing song. */
data class Comment(
    val id: String,
    val authorName: String,
    val authorChannelId: String?,
    val authorAvatarUrl: String?,
    val text: String,
    val publishedText: String,
    val likeCount: Long,
    val replyCount: Int,
    /** The moment the comment mentions, in milliseconds, when it has one. */
    val momentMs: Long? = null,
    val isOwn: Boolean = false,
)
