package com.daveans.frequency.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.CoverWash
import com.daveans.frequency.core.design.component.DetailsText
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.SharedPulse
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.ItemTile
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.SeeAllButton
import com.daveans.frequency.core.design.music.SongListRow
import com.daveans.frequency.core.design.music.itemSubtitle
import com.daveans.frequency.core.design.music.longPress
import com.daveans.frequency.core.design.music.nowPlayingGlow
import com.daveans.frequency.core.design.music.shelfTileWidth
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem

private val Pad = FrequencyDimens.ScreenPadding
private val Gap = 12.dp
private val CardCorner = 20.dp
private val SmallCorner = 14.dp

/**
 * The card at the top of Home: a mix picked at random, on a wash of its cover's colours. Play
 * starts it, the arrows put another one there, and a tap opens it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeaturedCard(
    item: PlaylistItem,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    /** Null when there is no other mix to put there. */
    onAnother: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    val source = rememberPageSource(SmallCorner, coverUrl = resizeThumbnail(item.thumbnailUrl, COVER_PX))
    val coverSize = if (isSideways()) 108.dp else 132.dp
    Box(
        modifier
            .fillMaxWidth()
            .clip(FrequencyShapes.Card)
            .background(colors.surface)
            .combinedClickable(onClick = source.opening(onOpen), onLongClick = { actions.longPress(item) }),
    ) {
        Crossfade(item.thumbnailUrl, Modifier.matchParentSize(), label = "wash") { CoverWash(it, Modifier.fillMaxSize()) }
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Crossfade(resizeThumbnail(item.thumbnailUrl, COVER_PX), label = "cover") { url ->
                Cover(url, source.modifier.nowPlayingGlow(SmallCorner) { it.isItem(item) }, size = coverSize, shape = FrequencyShapes.Small)
            }
            Column(Modifier.weight(1f).heightIn(min = coverSize), verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(stringResource(R.string.home_featured), style = FrequencyTheme.type.caption, color = colors.text)
                    Text(
                        item.title,
                        style = FrequencyTheme.type.title,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    item.author?.let {
                        Text(it, style = FrequencyTheme.type.caption, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (onAnother != null) {
                            FrequencyIconButton(
                                Icons.Rounded.Autorenew,
                                stringResource(R.string.home_another_mix),
                                onAnother,
                                // The icon itself lines up with the words above it.
                                Modifier.offset(x = (-12).dp),
                            )
                        }
                    }
                    FilledRoundButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.home_play_mix, item.title),
                        onClick = onPlay,
                        size = 52.dp,
                        iconSize = 28.dp,
                    )
                }
            }
        }
    }
}

/** Jump back in: the last songs played, small and three to a column, so six or more are in view. */
@Composable
internal fun JumpBackIn(songs: List<Song>, onPlay: (Int) -> Unit, modifier: Modifier = Modifier) {
    val actions = LocalMusicActions.current
    val rows = if (isSideways()) 2 else 3
    val columns = remember(songs, rows) { songs.withIndex().chunked(rows) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Two columns fill the width; with more, the next one peeks in.
        val across = if (columns.size > 2) 2.08f else 2f
        val width = minOf((maxWidth - Pad * 2) / across - 4.dp, 220.dp)
        LazyRow(contentPadding = PaddingValues(horizontal = Pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(columns, key = { _, column -> column.first().value.id }) { _, column ->
                Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    column.forEach { (index, song) ->
                        JumpBackTile(song, onClick = { onPlay(index) }, onLongClick = { actions.showSongOptions(song) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JumpBackTile(song: Song, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .nowPlayingGlow(SmallCorner, small = true) { it.isSong(song.id) }
            .clip(FrequencyShapes.Small)
            .background(FrequencyTheme.colors.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(resizeThumbnail(song.thumbnailUrl, 160), size = 56.dp, shape = FrequencyShapes.Small)
        Text(
            song.title,
            style = FrequencyTheme.type.label,
            color = FrequencyTheme.colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
    }
}

/** A section's title, with a few words over it and the cover of the song it's about, when it has them. */
@Composable
internal fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    about: Song? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        // A taller title needs room of its own under it; a plain one has it in its row.
        modifier.fillMaxWidth().padding(start = Pad, end = 8.dp, bottom = if (overline != null) 8.dp else 0.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Gap),
    ) {
        if (about != null) Cover(resizeThumbnail(about.thumbnailUrl, 160), size = 44.dp, shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f)) {
            if (overline != null) {
                Text(overline, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                title,
                style = FrequencyTheme.type.section,
                color = FrequencyTheme.colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        action?.invoke()
    }
}

/** The title row of [section], with See all when there's more to see than fits across the screen. */
@Composable
internal fun SectionTitle(section: HomeSection, modifier: Modifier = Modifier) {
    val actions = LocalMusicActions.current
    val shelf = section.shelf
    // Your artists have no fuller page: they are all in the row.
    val canSeeAll = shelf.moreBrowseId != null || (shelf.items.size > 2 && section.look != SectionLook.Artists)
    SectionTitle(
        title = section.title,
        modifier = modifier,
        overline = section.overline,
        about = section.about,
        action = if (canSeeAll) { { SeeAllButton(section.title) { actions.openShelf(shelf) } } } else null,
    )
}

/** What's in [section], sideways, drawn to its look. A [SectionLook.Grid] is made of [GridRow]s instead. */
@Composable
internal fun SectionRow(section: HomeSection, onItemClick: (BrowseItem) -> Unit, modifier: Modifier = Modifier) {
    val actions = LocalMusicActions.current
    if (section.look == SectionLook.Songs) {
        SongPages(section.shelf.items.filterIsInstance<SongItem>(), onItemClick, modifier)
        return
    }
    val small = isSideways()
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = Pad), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        itemsIndexed(section.shelf.items, key = { i, item -> "$i-${item.id}" }) { _, item ->
            when (section.look) {
                SectionLook.Artists ->
                    ItemTile(item, onClick = { onItemClick(item) }, onLongClick = { actions.longPress(item) }, width = if (small) 92.dp else 108.dp)
                SectionLook.Videos ->
                    CoverTile(item, { onItemClick(item) }, Modifier.width(if (small) 190.dp else 236.dp), look = section.look)
                SectionLook.Mixes ->
                    CoverTile(item, { onItemClick(item) }, Modifier.width(if (small) 124.dp else 168.dp), look = section.look)
                else -> CoverTile(item, { onItemClick(item) }, Modifier.width(shelfTileWidth()))
            }
        }
    }
}

/** Songs in pages of four, side by side; a swipe stops at the next page. */
@Composable
private fun SongPages(songs: List<SongItem>, onItemClick: (BrowseItem) -> Unit, modifier: Modifier = Modifier) {
    val actions = LocalMusicActions.current
    val pages = remember(songs) { songs.take(PAGES * SONGS_ON_A_PAGE).chunked(SONGS_ON_A_PAGE) }
    val state = rememberLazyListState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // The next page's covers peek in.
        val width = minOf((maxWidth - Pad * 2) * (if (pages.size > 1) 0.93f else 1f), 380.dp)
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = Pad),
            horizontalArrangement = Arrangement.spacedBy(Gap),
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
        ) {
            itemsIndexed(pages, key = { i, _ -> i }) { _, page ->
                Column(Modifier.width(width)) {
                    page.forEach { item ->
                        SongListRow(
                            song = item.song,
                            onClick = { onItemClick(item) },
                            onMore = { actions.showSongOptions(item.song) },
                            subtitle = item.song.artistsText,
                        )
                    }
                }
            }
        }
    }
}

/** One row of a [SectionLook.Grid], [columns] across. */
@Composable
internal fun GridRow(items: List<BrowseItem>, columns: Int, onItemClick: (BrowseItem) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = Pad), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        items.forEach { CoverTile(it, { onItemClick(it) }, Modifier.weight(1f)) }
        repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A cover with its title and maker under it: square, widescreen for a video, or on a pile for a mix. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverTile(item: BrowseItem, onClick: () -> Unit, modifier: Modifier = Modifier, look: SectionLook = SectionLook.Covers) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    val video = look == SectionLook.Videos
    // Every video has this frame, with black bars that the widescreen shape cuts off.
    val coverUrl = if (video) "https://i.ytimg.com/vi/${item.id}/hqdefault.jpg" else resizeThumbnail(item.thumbnailUrl, COVER_PX)
    val source = rememberPageSource(CardCorner, coverUrl = coverUrl)
    Column(modifier.combinedClickable(onClick = source.opening(onClick), onLongClick = { actions.longPress(item) })) {
        if (look == SectionLook.Mixes) {
            PileEdge(0.76f)
            PileEdge(0.88f)
        }
        Cover(
            coverUrl,
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (video) 16f / 9f else 1f)
                .then(source.modifier)
                .nowPlayingGlow(CardCorner) { it.isItem(item) },
            size = null,
            shape = FrequencyShapes.Card,
        )
        Spacer(Modifier.height(8.dp))
        Text(item.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        DetailsText(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary)
    }
}

/** The top edge of another record behind the cover. */
@Composable
private fun PileEdge(width: Float) {
    Box(Modifier.fillMaxWidth().padding(bottom = 3.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth(width)
                .height(5.dp)
                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                .background(FrequencyTheme.colors.placeholder),
        )
    }
}

/** The card at the top while there is no mix to show yet. */
@Composable
internal fun FeaturedPlaceholder(modifier: Modifier = Modifier) = Placeholder(modifier.fillMaxWidth().height(160.dp), FrequencyShapes.Card)

/** Grey shapes in the layout of a page of songs, while Home loads. */
@Composable
internal fun SongPagePlaceholder(modifier: Modifier = Modifier) {
    SharedPulse {
        Column(modifier.padding(horizontal = Pad)) {
            Box(Modifier.height(48.dp), contentAlignment = Alignment.CenterStart) { Placeholder(Modifier.width(160.dp).height(18.dp)) }
            repeat(SONGS_ON_A_PAGE) {
                Row(Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    Placeholder(Modifier.size(52.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Placeholder(Modifier.width(180.dp).height(14.dp))
                        Placeholder(Modifier.width(110.dp).height(12.dp))
                    }
                }
            }
        }
    }
}

/** Pages of songs in a section; a chart of a hundred has the rest behind See all. */
private const val PAGES = 6

/** The covers here are drawn at up to 168 dp. */
private const val COVER_PX = 480
