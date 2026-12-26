package com.daveans.frequency.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.SongItem

/**
 * Settings › Listening history and privacy › Not interested: every song, album and artist marked
 * that way, the latest first, each with a button that lets it be suggested again.
 */
@Composable
internal fun NotInterestedPage(
    notInterested: NotInterested,
    onChange: ((NotInterested) -> NotInterested) -> Unit,
    onBack: () -> Unit,
) {
    val actions = LocalMusicActions.current
    val broughtBack = stringResource(R.string.not_interested_brought_back, "%s")
    val unknownSong = stringResource(R.string.not_interested_unknown_song)
    fun bringBack(item: BrowseItem) {
        onChange { it - item }
        actions.showMessage(broughtBack.replace("%s", item.title.ifBlank { unknownSong })) { onChange { it + item } }
    }
    SettingsPage(title = stringResource(R.string.not_interested), onBack = onBack) {
        if (notInterested.isEmpty) {
            settingsGroup {
                row {
                    Text(
                        stringResource(R.string.not_interested_none),
                        style = FrequencyTheme.type.body,
                        color = FrequencyTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = CardInset, vertical = 14.dp),
                    )
                }
            }
            return@SettingsPage
        }
        item { SettingsNote(stringResource(R.string.not_interested_note)) }
        hiddenGroup(R.string.not_interested_songs, notInterested.songs.map(::SongItem), ::bringBack)
        hiddenGroup(R.string.not_interested_albums, notInterested.albums.map(::AlbumItem), ::bringBack)
        hiddenGroup(R.string.not_interested_artists, notInterested.artists.map(::ArtistItem), ::bringBack)
    }
}

private fun LazyListScope.hiddenGroup(@StringRes title: Int, items: List<BrowseItem>, bringBack: (BrowseItem) -> Unit) {
    if (items.isEmpty()) return
    settingsGroup(title) {
        items.asReversed().forEach { item -> row("$title:${item.id}") { HiddenRow(item) { bringBack(item) } } }
    }
}

@Composable
private fun HiddenRow(item: BrowseItem, onBringBack: () -> Unit) {
    val title = item.title.ifBlank { stringResource(R.string.not_interested_unknown_song) }
    val artists = when (item) {
        is SongItem -> item.song.artistsText
        is AlbumItem -> item.album.artists.joinToString(", ") { it.name }
        else -> ""
    }
    val label = stringResource(R.string.not_interested_bring_back_label, title)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = CardInset, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            resizeThumbnail(item.thumbnailUrl, 120),
            size = 48.dp,
            shape = if (item is ArtistItem) CircleShape else FrequencyShapes.Small,
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = FrequencyTheme.type.bodyStrong, color = FrequencyTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (artists.isNotEmpty()) {
                Text(artists, style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        QuietButton(stringResource(R.string.not_interested_bring_back), onBringBack, Modifier.semantics { contentDescription = label })
    }
}
