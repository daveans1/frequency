package com.daveans.frequency.feature.home

import androidx.compose.runtime.Immutable
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.HistoryEntry
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.without

/** How a section of Home is drawn. It follows from what's in it, so it works in any language. */
enum class SectionLook {
    /** A list of songs, four to a page, turned sideways. */
    Songs,

    /** Bigger covers that look like a pile of records. */
    Mixes,

    /** Widescreen pictures. */
    Videos,

    /** Round pictures. */
    Artists,

    /** A row of covers. */
    Covers,

    /** Covers under each other, two or more across. */
    Grid,
}

@Immutable
data class HomeSection(
    /** Set apart from the page's other sections, and the same as long as the section is there. */
    val key: String,
    val title: String,
    val shelf: Shelf,
    val look: SectionLook,
    /** A few small words over the title, such as "Because you played". */
    val overline: String? = null,
    /** The song the section is about; its cover shows beside the title. */
    val about: Song? = null,
)

/** Sections Frequency builds itself from what was played, liked and saved on this phone. */
@Immutable
data class PersonalShelves(
    /** Songs like several recent plays, blended. */
    val recommended: Shelf? = null,
    /** Songs like the most recent play, [latest]. */
    val becauseYouPlayed: Shelf? = null,
    val latest: Song? = null,
    /** The artists played most lately, most played first. */
    val artists: List<ArtistItem> = emptyList(),
    /** Liked songs that haven't been played for a while. */
    val rediscover: List<Song> = emptyList(),
) {
    /** Without what was marked "Not interested" since these were built. */
    fun without(hidden: NotInterested) = PersonalShelves(
        recommended = recommended?.without(hidden)?.takeIf { it.items.isNotEmpty() },
        becauseYouPlayed = becauseYouPlayed?.takeUnless { latest != null && hidden.hides(latest) }
            ?.without(hidden)?.takeIf { it.items.isNotEmpty() },
        latest = latest,
        artists = artists.filterNot(hidden::hides),
        rediscover = rediscover.without(hidden),
    )
}

/** The names of the sections Frequency adds, in the app's language. */
@Immutable
data class SectionTitles(
    val recommended: String,
    /** "Because you played", over the song's name. */
    val becauseYouPlayed: String,
    /** The same with the song's name in it, for the section's own page. */
    val becauseYouPlayedSong: String,
    val artists: String,
    val rediscover: String,
    val rediscoverOver: String,
)

internal fun lookOf(shelf: Shelf): SectionLook {
    val items = shelf.items
    val songs = items.filterIsInstance<SongItem>()
    return when {
        items.isNotEmpty() && items.all { it is ArtistItem } -> SectionLook.Artists
        items.isNotEmpty() && songs.size == items.size && songs.all { it.song.isVideo } -> SectionLook.Videos
        songs.size == items.size && songs.size >= SONGS_ON_A_PAGE -> SectionLook.Songs
        items.count(::isMix) >= 3 && items.count(::isMix) * 2 >= items.size -> SectionLook.Mixes
        else -> SectionLook.Covers
    }
}

internal fun isMix(item: BrowseItem) = item is PlaylistItem && item.title.contains("mix", ignoreCase = true)

/**
 * For you: YouTube Music's shelves and Frequency's own, in a set order so the page always starts
 * with something to play. Songs come first, then mixes, what's like the last song played, the
 * person's artists, new releases and more songs. The rest follow with two of a kind kept apart,
 * and songs shown higher up aren't shown again.
 *
 * Until the shelves Home starts with are all in ([settled] of them) and [personal] is built, only
 * the sections above those still loading are given, so nothing moves when they arrive. Shelves
 * after the first [settled] load at the bottom of the page, so they stay there, in order.
 */
internal fun forYouSections(
    shelves: List<Shelf>,
    settled: Int?,
    personal: PersonalShelves?,
    /** Songs Jump back in already shows above the sections. */
    played: Set<String>,
    titles: SectionTitles,
): List<HomeSection> {
    val first = shelves.take(settled ?: shelves.size).map { section(it) }.toMutableList()
    fun next(wanted: (HomeSection) -> Boolean): HomeSection? =
        first.indexOfFirst(wanted).takeIf { it >= 0 }?.let(first::removeAt)

    val quick = next { it.look == SectionLook.Songs }
    if (settled == null || personal == null) return tidy(listOfNotNull(quick), played)

    val recommended = personal.recommended?.let { section(it.copy(title = titles.recommended)) }
    val because = personal.becauseYouPlayed?.let { shelf ->
        section(shelf.copy(title = titles.becauseYouPlayedSong)).copy(
            title = personal.latest?.title ?: shelf.title,
            look = SectionLook.Covers,
            overline = titles.becauseYouPlayed,
            about = personal.latest,
        )
    }
    val artists = personal.artists.takeIf { it.size >= FEWEST }?.let { section(Shelf(titles.artists, it)) }
    val rediscover = personal.rediscover.takeIf { it.size >= FEWEST }?.let { songs ->
        section(Shelf(titles.rediscover, songs.map(::SongItem))).copy(look = SectionLook.Covers, overline = titles.rediscoverOver)
    }

    val sections = mutableListOf<HomeSection>()
    fun add(section: HomeSection?) {
        if (section != null) sections += section
    }
    add(quick ?: recommended)
    add(next { it.look == SectionLook.Mixes })
    add(because)
    add(artists)
    add(next { isAlbums(it.shelf) })
    if (quick != null) add(recommended)
    var others = 0
    while (first.isNotEmpty()) {
        if (others++ == 2) add(rediscover)
        val last = sections.lastOrNull()?.look
        add(next { it.look != last } ?: next { true })
    }
    if (others <= 2) add(rediscover)
    return tidy(sections + shelves.drop(settled).map { section(it) }, played)
}

/** A mood's shelves, or the New page's with its albums as a grid, in YouTube Music's order. */
internal fun categorySections(shelves: List<Shelf>, grid: Boolean): List<HomeSection> = tidy(
    shelves.map { shelf ->
        section(shelf).let { if (grid && it.look == SectionLook.Covers) it.copy(look = SectionLook.Grid) else it }
    },
    seen = emptySet(),
)

/**
 * The New page's shelves. YouTube Music sometimes sends it with music videos alone; then the albums
 * on For you, [feed], go above them.
 */
internal fun withAlbums(new: List<Shelf>, feed: List<Shelf>): List<Shelf> =
    if (new.any(::isAlbums)) new else listOfNotNull(feed.firstOrNull(::isAlbums)) + new

private fun isAlbums(shelf: Shelf) = shelf.items.count { it is AlbumItem } * 2 > shelf.items.size

private fun section(shelf: Shelf): HomeSection {
    val look = lookOf(shelf)
    // Over songs YouTube Music writes "Start radio from a song", which isn't what a tap does here.
    val overline = shelf.subtitle.takeUnless { look == SectionLook.Songs }
    return HomeSection(key = shelf.title, title = shelf.title, shelf = shelf, look = look, overline = overline)
}

/**
 * Leaves out of each section what is already higher up the page, and the whole section when that
 * leaves next to nothing. Two sections with one title get keys of their own.
 */
private fun tidy(sections: List<HomeSection>, seen: Set<String>): List<HomeSection> {
    val above = seen.toHashSet()
    val keys = HashMap<String, Int>()
    return sections.mapNotNull { section ->
        val items = section.shelf.items.filter { it.id !in above }
        if (items.isEmpty() || (items.size < FEWEST && items.size < section.shelf.items.size)) return@mapNotNull null
        items.mapTo(above) { it.id }
        val times = keys.merge(section.key, 1, Int::plus)
        section.copy(key = "${section.key}#$times", shelf = section.shelf.copy(items = items))
    }
}

/**
 * The artists in [history] the most songs were played by, with a picture: their own when they're
 * [saved], otherwise the cover of the song of theirs played last.
 */
internal fun topArtists(history: List<HistoryEntry>, saved: List<Artist>, limit: Int = 12): List<ArtistItem> {
    val pictures = saved.associate { it.id to it.thumbnailUrl }
    // Only the first artist of a song: a guest on one hit isn't someone's artist.
    return history.mapNotNull { entry -> entry.song.artists.firstOrNull()?.let { ref -> ref.id?.let { Triple(it, ref.name, entry.song) } } }
        .groupBy { it.first }
        .filterValues { it.size >= 2 }
        .entries.sortedByDescending { it.value.size }
        .mapNotNull { (id, plays) ->
            val picture = pictures[id] ?: plays.firstNotNullOfOrNull { it.third.thumbnailUrl } ?: return@mapNotNull null
            ArtistItem(Artist(id = id, name = plays.first().second, thumbnailUrl = picture))
        }
        .take(limit)
}

/** Songs in one page of a [SectionLook.Songs] section. */
internal const val SONGS_ON_A_PAGE = 4

/** A section with fewer items than this isn't worth its space. */
private const val FEWEST = 3
