package com.daveans.frequency.core.design.music

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.R
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.DetailsText
import com.daveans.frequency.core.design.component.FilledRoundButton
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.HeaderStat
import com.daveans.frequency.core.design.component.HeaderStats
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.SharedPulse
import com.daveans.frequency.core.design.component.SongRow
import com.daveans.frequency.core.design.component.pageCover
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.component.tappedCover
import com.daveans.frequency.core.design.theme.BrandColors
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Shelf
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import java.util.Locale

/** "3:45" or "1:02:03". */
fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return if (total >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
    }
}

/** One line under an item's title: its type and who made it. */
@Composable
fun itemSubtitle(item: BrowseItem): String = when (item) {
    is SongItem -> listOfNotNull(
        stringResource(if (item.song.isVideo) R.string.design_type_video else R.string.design_type_song),
        item.song.artistsText.ifEmpty { null },
    ).joinToString(" • ")
    is AlbumItem -> listOfNotNull(
        stringResource(R.string.design_type_album),
        item.album.artists.joinToString(", ") { it.name }.ifEmpty { null },
        item.album.year?.toString(),
    ).joinToString(" • ")
    is ArtistItem -> item.artist.subtitle ?: stringResource(R.string.design_type_artist)
    is PlaylistItem -> listOfNotNull(stringResource(R.string.design_type_playlist), item.author).joinToString(" • ")
}

/** A song row: cover, title, artist and length, and a three-dot menu. */
@Composable
fun SongListRow(
    song: Song,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    showCover: Boolean = true,
    number: Int? = null,
    subtitle: String? = null,
) {
    SongRow(
        title = song.title,
        subtitle = subtitle ?: listOfNotNull(
            song.artistsText.ifEmpty { null },
            song.durationMs?.let(::formatDuration),
        ).joinToString(" • "),
        moreDescription = stringResource(R.string.design_options_for, song.title),
        onClick = onClick,
        onMore = onMore,
        modifier = modifier,
        cover = {
            when {
                showCover -> Box {
                    Cover(
                        resizeThumbnail(song.thumbnailUrl, 120),
                        Modifier.nowPlayingGlow(SmallCorner, small = true) { it.isSong(song.id) },
                        size = 52.dp,
                    )
                    if (LocalDownloads.current.isDownloaded(song.id)) DownloadedBadge(Modifier.align(Alignment.BottomEnd))
                }
                number != null -> Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    Text(number.toString(), style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.textSecondary)
                }
                else -> Unit
            }
        },
    )
}

/** A small "downloaded" tick on a cover's corner. */
@Composable
fun DownloadedBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(2.dp)
            .size(18.dp)
            .clip(CircleShape)
            // Always dark, so it reads on any cover, whatever the theme.
            .background(BrandColors.Navy.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.DownloadDone,
            contentDescription = stringResource(R.string.design_downloaded),
            tint = Color.White,
            modifier = Modifier.size(12.dp),
        )
    }
}

/** A row for any item: round cover for artists, square for the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseItemRow(
    item: BrowseItem,
    onClick: () -> Unit,
    onMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String = itemSubtitle(item),
    /** A long press shows the item's options unless a screen gives its own. */
    onLongClick: (() -> Unit)? = null,
) {
    val colors = FrequencyTheme.colors
    val actions = LocalMusicActions.current
    val coverUrl = resizeThumbnail(item.thumbnailUrl, 120)
    val source = rememberPageSource(SmallCorner, round = item is ArtistItem, coverUrl = coverUrl)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .combinedClickable(onClick = source.opening(onClick), onLongClick = onLongClick ?: { actions.longPress(item) })
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            coverUrl,
            source.modifier.nowPlayingGlow(if (item is ArtistItem) 26.dp else SmallCorner, small = true) { it.isItem(item) },
            size = 52.dp,
            shape = if (item is ArtistItem) CircleShape else FrequencyShapes.Small,
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = FrequencyTheme.type.bodyStrong, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DetailsText(subtitle, style = FrequencyTheme.type.caption, color = colors.textSecondary)
        }
        if (onMore != null) {
            FrequencyIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.design_options_for, item.title),
                onClick = onMore,
            )
        }
    }
}

/** A tile in a horizontal row: cover, then title (two lines) and subtitle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemTile(
    item: BrowseItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 140.dp,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = FrequencyTheme.colors
    val round = item is ArtistItem
    val coverUrl = resizeThumbnail(item.thumbnailUrl, 400)
    val source = rememberPageSource(CardCorner, round = round, coverUrl = coverUrl)
    Column(
        modifier
            .width(width)
            // No clip here: a rounded clip cut the first letter of the subtitle's bottom line.
            .combinedClickable(onClick = source.opening(onClick), onLongClick = onLongClick),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Cover(
            coverUrl,
            source.modifier.nowPlayingGlow(if (round) width / 2 else CardCorner) { it.isItem(item) },
            size = width,
            shape = if (round) CircleShape else FrequencyShapes.Card,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            item.title,
            style = FrequencyTheme.type.bodyStrong,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start,
        )
        DetailsText(itemSubtitle(item), style = FrequencyTheme.type.caption, color = colors.textSecondary)
    }
}

/** A titled row of tiles, e.g. "New releases". */
@Composable
fun ShelfRow(
    shelf: Shelf,
    onItemClick: (BrowseItem) -> Unit,
    onItemLongClick: (BrowseItem) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
) {
    val actions = LocalMusicActions.current
    // "See all" when there is more to see than fits across the screen, or a fuller page behind it.
    val canSeeAll = shelf.moreBrowseId != null || shelf.items.size > 2
    Column(modifier) {
        SectionHeader(
            title = shelf.title,
            modifier = Modifier.padding(horizontal = horizontalPadding),
            action = if (canSeeAll) {
                { SeeAllButton(shelf.title) { actions.openShelf(shelf) } }
            } else {
                null
            },
        )
        shelf.subtitle?.let {
            Text(
                it,
                style = FrequencyTheme.type.caption,
                color = FrequencyTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = horizontalPadding).padding(bottom = 8.dp),
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(shelf.items, key = { i, item -> "$i-${item.id}" }) { _, item ->
                ItemTile(item = item, onClick = { onItemClick(item) }, onLongClick = { onItemLongClick(item) }, width = shelfTileWidth())
            }
        }
    }
}

/** How wide a cover in a shelf is. Smaller on a phone held sideways, so a whole shelf fits over the mini player. */
@Composable
fun shelfTileWidth(): Dp = if (isSideways()) 116.dp else 140.dp

/** Grey shapes in the layout of a shelf, while it loads. */
@Composable
fun ShelfPlaceholder(modifier: Modifier = Modifier, horizontalPadding: Dp = 20.dp) {
    SharedPulse {
        Column(modifier.padding(vertical = 8.dp)) {
            Placeholder(Modifier.padding(horizontal = horizontalPadding).width(160.dp).height(18.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = horizontalPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(if (isSideways()) 5 else 3) {
                    Column {
                        Placeholder(Modifier.size(shelfTileWidth()), FrequencyShapes.Card)
                        Spacer(Modifier.height(8.dp))
                        Placeholder(Modifier.width(110.dp).height(12.dp))
                    }
                }
            }
        }
    }
}

/** Grey rows in the layout of a song list, while it loads. */
@Composable
fun SongRowsPlaceholder(count: Int = 6, modifier: Modifier = Modifier) {
    SharedPulse {
        Column(modifier) {
            repeat(count) {
                Row(
                    Modifier.fillMaxWidth().height(64.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Placeholder(Modifier.size(52.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Placeholder(Modifier.fillMaxWidth(0.7f).height(14.dp))
                        Placeholder(Modifier.fillMaxWidth(0.4f).height(12.dp))
                    }
                }
            }
        }
    }
}

/** The corner radii of [FrequencyShapes.Small] and [FrequencyShapes.Card], for the glow's outline. */
private val SmallCorner = 14.dp
private val CardCorner = 20.dp

/** How a collection page draws its cover. */
enum class CoverStyle { Square, Round, Mosaic }

/**
 * The cover at the top of a collection page and what belongs with it: under it, or beside it on a
 * phone held sideways, where a cover alone would fill the page.
 */
@Composable
private fun CoverWithWords(
    modifier: Modifier,
    cover: @Composable (Modifier) -> Unit,
    words: @Composable ColumnScope.(sideways: Boolean) -> Unit,
) {
    if (isSideways()) {
        Row(
            modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            cover(Modifier.size(SidewaysCover))
            Column(Modifier.weight(1f)) { words(true) }
        }
    } else {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            cover(Modifier.fillMaxWidth(0.62f).widthIn(max = 280.dp).aspectRatio(1f))
            Spacer(Modifier.height(16.dp))
            words(false)
        }
    }
}

private val SidewaysCover = 172.dp

/**
 * The shared top of album, artist and playlist pages: cover, ExtraBold title, one line of
 * details, then secondary actions as icons on the left and Shuffle and a big round Play on the right.
 */
@Composable
fun CollectionHeader(
    title: String,
    details: String?,
    coverUrls: List<String?>,
    coverStyle: CoverStyle,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    emptyIcon: ImageVector? = null,
    /** Figures to show under the title, for a page that is all counts (Downloads). */
    stats: List<HeaderStat> = emptyList(),
    /** What this page plays; its cover glows while music started from it plays. */
    source: QueueSource? = null,
    secondaryActions: @Composable RowScope.() -> Unit = {},
) {
    val colors = FrequencyTheme.colors
    val previewUrl = tappedCover()?.url
    CoverWithWords(modifier, cover = { place ->
        val coverModifier = place
            .pageCover()
            .nowPlayingGlow(if (coverStyle == CoverStyle.Round) 140.dp else CardCorner) { source != null && it.isSource(source) }
        // An empty collection (Liked songs, Downloads) shows its own icon instead of a blank tile.
        if (emptyIcon != null && coverUrls.all { it == null }) {
            Box(coverModifier.clip(FrequencyShapes.Card).background(colors.surface), contentAlignment = Alignment.Center) {
                Icon(emptyIcon, contentDescription = null, tint = colors.text, modifier = Modifier.fillMaxSize(0.34f))
            }
        } else when (coverStyle) {
            CoverStyle.Round -> Cover(coverUrls.firstOrNull()?.let { resizeThumbnail(it, 600) }, coverModifier, size = null, shape = CircleShape, previewUrl = previewUrl)
            CoverStyle.Square -> Cover(coverUrls.firstOrNull()?.let { resizeThumbnail(it, 600) }, coverModifier, size = null, shape = FrequencyShapes.Card, previewUrl = previewUrl)
            CoverStyle.Mosaic -> Mosaic(coverUrls, coverModifier)
        }
    }) { sideways ->
        val align = if (sideways) TextAlign.Start else TextAlign.Center
        Text(
            title,
            style = FrequencyTheme.type.display,
            color = colors.text,
            textAlign = align,
            maxLines = if (sideways) 2 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        if (!details.isNullOrBlank()) {
            DetailsText(
                details,
                style = FrequencyTheme.type.body,
                color = colors.textSecondary,
                strong = colors.text,
                textAlign = align,
                maxLines = if (sideways) 2 else 3,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (stats.isNotEmpty()) HeaderStats(stats, Modifier.padding(top = 12.dp))
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, content = secondaryActions)
            if (onShuffle != null) {
                FrequencyIconButton(Icons.Rounded.Shuffle, stringResource(R.string.design_shuffle), onShuffle)
                Spacer(Modifier.width(8.dp))
            }
            if (onPlay != null) {
                FilledRoundButton(
                    icon = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.design_play),
                    onClick = onPlay,
                    size = 60.dp,
                    iconSize = 32.dp,
                )
            }
        }
    }
}

/** A 2 × 2 mosaic of the first covers of your own playlist. */
@Composable
private fun Mosaic(urls: List<String?>, modifier: Modifier) {
    val four = urls.filterNotNull().distinct().take(4)
    if (four.size < 4) {
        Cover(four.firstOrNull()?.let { resizeThumbnail(it, 600) }, modifier, size = null, shape = FrequencyShapes.Card)
        return
    }
    Column(modifier.clip(FrequencyShapes.Card)) {
        for (row in 0..1) {
            Row(Modifier.weight(1f)) {
                for (col in 0..1) {
                    Cover(
                        resizeThumbnail(four[row * 2 + col], 300),
                        Modifier.weight(1f).aspectRatio(1f),
                        size = null,
                        shape = androidx.compose.ui.graphics.RectangleShape,
                    )
                }
            }
        }
    }
}

/** Shown while a collection page loads, with the cover that was tapped to open it, if one was. */
@Composable
fun CollectionPlaceholder(modifier: Modifier = Modifier) {
    val tapped = tappedCover()
    SharedPulse {
        Column(modifier) {
            CoverWithWords(Modifier, cover = { place ->
                val coverModifier = place.pageCover()
                if (tapped != null) {
                    Cover(
                        resizeThumbnail(tapped.url, 600),
                        coverModifier,
                        size = null,
                        shape = if (tapped.round) CircleShape else FrequencyShapes.Card,
                        previewUrl = tapped.url,
                    )
                } else {
                    Placeholder(coverModifier, FrequencyShapes.Card)
                }
            }) {
                Placeholder(Modifier.fillMaxWidth(0.6f).height(28.dp))
                Spacer(Modifier.height(8.dp))
                Placeholder(Modifier.fillMaxWidth(0.4f).height(14.dp))
            }
            Spacer(Modifier.height(24.dp))
            SongRowsPlaceholder()
        }
    }
}

/** "See all" beside a section title. */
@Composable
fun SeeAllButton(sectionTitle: String, onClick: () -> Unit) {
    Text(
        stringResource(R.string.shelf_see_all),
        style = FrequencyTheme.type.label,
        color = FrequencyTheme.colors.textSecondary,
        modifier = Modifier
            .clip(FrequencyShapes.Pill)
            .clickable(onClickLabel = stringResource(R.string.shelf_see_all_label, sectionTitle), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}
