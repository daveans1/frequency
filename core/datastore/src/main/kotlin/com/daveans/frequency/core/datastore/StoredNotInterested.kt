package com.daveans.frequency.core.datastore

import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Song
import kotlinx.serialization.Serializable

/** [NotInterested] as the settings file keeps it: enough to recognise each one and to list it. */
@Serializable
internal data class StoredNotInterested(
    val songs: List<StoredSong> = emptyList(),
    val albums: List<StoredAlbum> = emptyList(),
    val artists: List<StoredArtist> = emptyList(),
) {
    /** [olderSongIds] are songs marked by a version that only kept ids; they come first, without a title. */
    fun toNotInterested(olderSongIds: List<String>): NotInterested {
        val known = songs.mapTo(HashSet()) { it.id }
        return NotInterested(
            songs = olderSongIds.filter { it !in known }.map { Song(id = it, title = "", artists = emptyList()) } + songs.map { it.toSong() },
            albums = albums.map { it.toAlbum() },
            artists = artists.map { Artist(it.id, it.name, it.thumbnailUrl) },
        )
    }

    companion object {
        fun from(value: NotInterested) = StoredNotInterested(
            songs = value.songs.map(StoredSong::from),
            albums = value.albums.map(StoredAlbum::from),
            artists = value.artists.map { StoredArtist(it.id, it.name, it.thumbnailUrl) },
        )
    }
}

@Serializable
internal data class StoredArtistRef(val id: String? = null, val name: String) {
    fun toRef() = ArtistRef(id, name)
}

@Serializable
internal data class StoredArtist(val id: String, val name: String, val thumbnailUrl: String? = null)

@Serializable
internal data class StoredAlbum(
    val id: String,
    val title: String,
    val artists: List<StoredArtistRef> = emptyList(),
    val year: Int? = null,
    val thumbnailUrl: String? = null,
) {
    fun toAlbum() = Album(id, title, artists.map { it.toRef() }, year, thumbnailUrl)

    companion object {
        fun from(album: Album) =
            StoredAlbum(album.id, album.title, album.artists.map { StoredArtistRef(it.id, it.name) }, album.year, album.thumbnailUrl)
    }
}

@Serializable
internal data class StoredSong(
    val id: String,
    val title: String = "",
    val artists: List<StoredArtistRef> = emptyList(),
    val albumId: String? = null,
    val albumTitle: String? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    val songVersionId: String? = null,
    val musicVideoId: String? = null,
) {
    fun toSong() = Song(
        id = id,
        title = title,
        artists = artists.map { it.toRef() },
        album = if (albumId != null && albumTitle != null) AlbumRef(albumId, albumTitle) else null,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        isVideo = isVideo,
        songVersionId = songVersionId,
        musicVideoId = musicVideoId,
    )

    companion object {
        fun from(song: Song) = StoredSong(
            id = song.id,
            title = song.title,
            artists = song.artists.map { StoredArtistRef(it.id, it.name) },
            albumId = song.album?.id,
            albumTitle = song.album?.title,
            durationMs = song.durationMs,
            thumbnailUrl = song.thumbnailUrl,
            isVideo = song.isVideo,
            songVersionId = song.songVersionId,
            musicVideoId = song.musicVideoId,
        )
    }
}
