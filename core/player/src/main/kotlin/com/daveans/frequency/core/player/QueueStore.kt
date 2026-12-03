package com.daveans.frequency.core.player

import android.content.Context
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Saves the queue and position whenever they change, so the app reopens where you left off.
 * A small JSON file in app storage; writes are atomic (temp file, then rename).
 */
internal class QueueStore(context: Context) {
    private val file = File(context.filesDir, "queue.json")
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Saved(
        val songs: List<SavedSong>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean = false,
        /** While shuffled: the song order from before, to restore when shuffle is turned off. */
        val unshuffledIds: List<String> = emptyList(),
        val repeatMode: Int = 0,
    )

    @Serializable
    data class SavedSong(
        val id: String,
        val title: String,
        val artistIds: List<String?>,
        val artistNames: List<String>,
        val albumId: String? = null,
        val albumTitle: String? = null,
        val durationMs: Long? = null,
        val thumbnailUrl: String? = null,
        val isVideo: Boolean = false,
    ) {
        fun toSong() = Song(
            id = id,
            title = title,
            artists = artistNames.mapIndexed { i, name -> ArtistRef(artistIds.getOrNull(i), name) },
            album = if (albumId != null && albumTitle != null) AlbumRef(albumId, albumTitle) else null,
            durationMs = durationMs,
            thumbnailUrl = thumbnailUrl,
            isVideo = isVideo,
        )

        companion object {
            fun from(song: Song) = SavedSong(
                id = song.id,
                title = song.title,
                artistIds = song.artists.map { it.id },
                artistNames = song.artists.map { it.name },
                albumId = song.album?.id,
                albumTitle = song.album?.title,
                durationMs = song.durationMs,
                thumbnailUrl = song.thumbnailUrl,
                isVideo = song.isVideo,
            )
        }
    }

    fun load(): Saved? = runCatching {
        if (!file.exists()) null else json.decodeFromString(Saved.serializer(), file.readText())
    }.getOrNull()

    fun save(saved: Saved) {
        runCatching {
            val tmp = File(file.parentFile, "queue.json.tmp")
            tmp.writeText(json.encodeToString(Saved.serializer(), saved))
            tmp.renameTo(file)
        }
    }
}
