package com.daveans.frequency.core.model

/**
 * The songs, albums and artists the person marked "Not interested", each list newest last. They
 * stay out of everything the app suggests: Home, Trending, moods, mixes, radio and autoplay. What
 * the person asks for by name or keeps themselves (search, an album or playlist they open, Liked
 * songs, their own playlists, downloads, history) still shows them.
 */
data class NotInterested(
    /** A song marked before titles were kept has a blank title until it's looked up. */
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
) {
    private val songKeys by lazy { songs.flatMapTo(HashSet()) { it.keys() } }
    private val albumKeys by lazy { albums.flatMapTo(HashSet()) { it.keys() } }
    private val artistKeys by lazy { artists.flatMapTo(HashSet()) { listOf(it.id, nameKey(it.name)) } }

    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()

    /** Whether [item] itself was marked, rather than hidden along with its album or artist. */
    operator fun contains(item: BrowseItem): Boolean = when (item) {
        is SongItem -> item.song.keys().any { it in songKeys }
        is AlbumItem -> item.album.keys().any { it in albumKeys }
        is ArtistItem -> item.artist.id in artistKeys
        is PlaylistItem -> false
    }

    /** Whether to leave [song] out of suggestions: it, its album or any of its artists was marked. */
    fun hides(song: Song): Boolean = !isEmpty &&
        (SongItem(song) in this || song.album?.id in albumKeys || song.artists.any(::isMarked))

    fun hides(item: BrowseItem): Boolean = !isEmpty && when (item) {
        is SongItem -> hides(item.song)
        is AlbumItem -> item in this || item.album.artists.any(::isMarked)
        is ArtistItem, is PlaylistItem -> item in this
    }

    /** By name too: YouTube Music gives some artists several channels, and leaves out some ids. */
    private fun isMarked(artist: ArtistRef) = artist.id in artistKeys || nameKey(artist.name) in artistKeys

    /**
     * What to hide on the page or radio of the artist [id]: nothing when they were marked
     * themselves, since the person went to them anyway.
     */
    fun onArtist(id: String?): NotInterested = if (id != null && id in artistKeys) NONE else this

    /** With [item] marked, as the newest. Playlists can't be marked. */
    operator fun plus(item: BrowseItem): NotInterested {
        val rest = this - item
        return when (item) {
            is SongItem -> rest.copy(songs = (rest.songs + item.song).takeLast(MAX))
            is AlbumItem -> rest.copy(albums = (rest.albums + item.album).takeLast(MAX))
            is ArtistItem -> rest.copy(artists = (rest.artists + item.artist).takeLast(MAX))
            is PlaylistItem -> this
        }
    }

    /** Without [item], so it can be suggested again. */
    operator fun minus(item: BrowseItem): NotInterested = when (item) {
        is SongItem -> item.song.keys().let { keys -> copy(songs = songs.filter { song -> song.keys().none { it in keys } }) }
        is AlbumItem -> item.album.keys().let { keys -> copy(albums = albums.filter { album -> album.keys().none { it in keys } }) }
        is ArtistItem -> copy(artists = artists.filter { it.id != item.id })
        is PlaylistItem -> this
    }

    /** With what YouTube Music says about a marked song filled in: its title and linked versions. */
    fun describe(found: Song): NotInterested = copy(
        songs = songs.map { song ->
            when {
                song.id != found.id -> song
                song.title.isBlank() -> found
                else -> song.copy(
                    songVersionId = song.songVersionId ?: found.songVersionId,
                    musicVideoId = song.musicVideoId ?: found.musicVideoId,
                )
            }
        },
    )

    companion object {
        val NONE = NotInterested()

        /** The most of each kind to remember; the oldest drop off. */
        private const val MAX = 2_000

        /** One song has several ids: its music video's, and one for each release it's on. */
        private fun Song.keys(): List<String> = listOfNotNull(id, songVersionId, musicVideoId, titleKey(title, artists))

        private fun Album.keys(): List<String> = listOfNotNull(id, titleKey(title, artists))

        private fun titleKey(title: String, artists: List<ArtistRef>): String? {
            val artist = artists.firstOrNull()?.name?.trim().orEmpty()
            return if (title.isBlank() || artist.isEmpty()) null else "${title.trim()}\n$artist".lowercase()
        }

        /** The line break keeps names apart from ids. */
        private fun nameKey(name: String) = "\n${name.trim()}".lowercase()
    }
}

/** These songs without the ones [hidden] leaves out of suggestions. */
fun List<Song>.without(hidden: NotInterested): List<Song> = if (hidden.isEmpty) this else filterNot(hidden::hides)

fun Shelf.without(hidden: NotInterested): Shelf = if (hidden.isEmpty) this else copy(items = items.filterNot(hidden::hides))

/** These shelves without what [hidden] leaves out, and without any shelf that leaves empty. */
@JvmName("shelvesWithout")
fun List<Shelf>.without(hidden: NotInterested): List<Shelf> =
    if (hidden.isEmpty) this else map { it.without(hidden) }.filter { it.items.isNotEmpty() }
