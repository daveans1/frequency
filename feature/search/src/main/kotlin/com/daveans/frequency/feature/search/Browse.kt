package com.daveans.frequency.feature.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.component.BounceWave
import com.daveans.frequency.core.design.component.SectionHeader
import com.daveans.frequency.core.design.component.bounceIn
import com.daveans.frequency.core.design.component.rememberPageSource
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Rows a section shows before "Show all": three of two tiles, or two of the longer ones on a phone held sideways. */
private fun shortRows(columns: Int): Int = if (columns > 2) 2 else 3

/** Whether a section of [size] tiles starts short. A button that reveals a single row isn't worth its space. */
internal fun startsShort(size: Int, columns: Int = 2): Boolean = size > (shortRows(columns) + 1) * columns

/**
 * [items] with the most listened-to moods and genres first, so a short section isn't just the
 * start of the alphabet. The rest keep YouTube's order, and so does everything in a language
 * other than English.
 */
internal fun <T> popularFirst(items: List<T>, title: (T) -> String): List<T> = items.sortedBy { item ->
    val names = title(item).lowercase().split(" & ", " and ", "/", ", ").map { it.trim() }
    POPULAR.indexOfFirst { it in names }.takeIf { it >= 0 } ?: POPULAR.size
}

private val POPULAR = listOf(
    // Moods
    "chill", "feel good", "party", "workout", "focus", "sleep",
    // Genres
    "pop", "hip-hop", "african", "afrobeats", "r&b", "gospel", "dance", "rock",
)

/**
 * A titled grid of moods or genres. A long one shows its first few with "Show all" under them,
 * which opens the rest in place, bouncing in with [wave]; "Show less" folds it again. [key] sets
 * its list items apart.
 */
internal fun <T> LazyListScope.browseSection(
    key: String,
    title: String,
    /** Tiles in a row: two, or more on a phone held sideways. */
    columns: Int,
    items: List<T>,
    name: (T) -> String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    listState: LazyListState,
    wave: BounceWave?,
    onOpen: (T) -> Unit,
) {
    val short = startsShort(items.size, columns)
    val first = shortRows(columns)
    val rows = (if (short && !expanded) items.take(first * columns) else items).chunked(columns)
    item(key = "$key-header") {
        SectionHeader(title = title, modifier = Modifier.animateItem().padding(top = 12.dp))
    }
    itemsIndexed(rows, key = { index, _ -> "$key-row-$index" }) { index, row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(TileGap),
            modifier = Modifier
                .animateItem()
                .then(if (wave != null && index >= first) Modifier.bounceIn(wave, index - first) else Modifier)
                .padding(top = if (index == 0) 0.dp else TileGap)
                .height(IntrinsicSize.Min),
        ) {
            row.forEach { item ->
                BrowseTile(label = name(item), onClick = { onOpen(item) }, modifier = Modifier.weight(1f).fillMaxHeight())
            }
            repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
    }
    if (short) {
        val buttonKey = "$key-more"
        item(key = buttonKey) {
            ShowAllButton(
                section = title,
                count = items.size,
                expanded = expanded,
                onClick = {
                    if (expanded) {
                        // Folded from far down the list, the section comes back into view from its title.
                        val button = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == buttonKey }
                        val header = button?.let { it.index - rows.size - 1 }
                        if (header != null && header < listState.firstVisibleItemIndex) listState.requestScrollToItem(header)
                    }
                    onExpandedChange(!expanded)
                },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

private val TileGap = 10.dp

/** "Show all 34" with an arrow, in the middle under a section's tiles; "Show less" once it's open. */
@Composable
private fun ShowAllButton(section: String, count: Int, expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val turn by animateFloatAsState(if (expanded) 180f else 0f, FrequencyMotion.short(), label = "arrow")
    Box(modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .clip(FrequencyShapes.Pill)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (expanded) R.string.search_show_less_label else R.string.search_show_all_label, section),
                    onClick = onClick,
                )
                .heightIn(min = 48.dp)
                .padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                if (expanded) stringResource(R.string.search_show_less) else stringResource(R.string.search_show_all, count),
                style = FrequencyTheme.type.label,
                color = colors.accentStrong,
            )
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.accentStrong,
                modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
            )
        }
    }
}

/**
 * A mood or genre: its name over its own sound wave, drawn like the one in the logo. YouTube gives
 * each mood a colour, but the app keeps to its accent and album art (docs/DESIGN.md), so it's the
 * wave that tells them apart.
 */
@Composable
private fun BrowseTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    val source = rememberPageSource(20.dp)
    Column(
        modifier = modifier
            .then(source.modifier)
            .clip(FrequencyShapes.Card)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = source.opening(onClick))
            .heightIn(min = 84.dp)
            .padding(top = 13.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = FrequencyTheme.type.bodyStrong,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
        )
        SoundWave(remember(label) { waveFor(label) }, Modifier.fillMaxWidth().height(34.dp))
    }
}

/**
 * A wave that comes in faint from the start edge, swells and dies away. [cycles] is how tightly it
 * swings, [height] how loud it is (0 to 1), [centre] where it swells and [spread] how widely.
 */
internal data class Wave(val cycles: Float, val height: Float, val centre: Float, val spread: Float, val phase: Float)

/** The wave of the mood or genre called [name]: always the same one, slow for calm moods and tight for loud ones. */
internal fun waveFor(name: String): Wave {
    val key = name.lowercase()
    val random = Random(key.hashCode())
    val calm = CALM.any { it in key }
    val (cycles, height) = when {
        calm -> 4f..6f to 0.5f..0.75f
        LOUD.any { it in key } -> 13f..18f to 0.9f..1f
        else -> 6.5f..12f to 0.7f..1f
    }
    fun ClosedFloatingPointRange<Float>.pick() = start + random.nextFloat() * (endInclusive - start)
    return Wave(
        cycles = cycles.pick(),
        height = height.pick(),
        centre = (0.54f..0.7f).pick(),
        spread = (if (calm) 0.24f..0.3f else 0.15f..0.25f).pick(),
        phase = random.nextFloat(),
    )
}

private val CALM = listOf("chill", "sleep", "focus", "sad", "romance", "classical", "folk", "acoustic", "ambient")
private val LOUD = listOf("party", "workout", "energ", "gaming", "rock", "metal", "dance", "electronic", "punk")

@Composable
private fun SoundWave(wave: Wave, modifier: Modifier = Modifier) {
    val color = FrequencyTheme.colors.accentStrong
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val path = remember { Path() }
    Canvas(modifier.scale(scaleX = if (mirrored) -1f else 1f, scaleY = 1f)) {
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun draw(line: Wave, alpha: Float) {
            path.trace(line, size, stroke.width, step = 1.5.dp.toPx())
            val fade = Brush.horizontalGradient(0f to color.copy(alpha = 0f), 0.4f to color.copy(alpha = alpha), 1f to color.copy(alpha = alpha))
            drawPath(path, fade, style = stroke)
        }
        // A quieter echo behind it gives the wave some depth.
        draw(wave.copy(height = wave.height * 0.75f, phase = wave.phase + 0.3f), alpha = 0.28f)
        draw(wave, alpha = 1f)
    }
}

private fun Path.trace(wave: Wave, size: Size, stroke: Float, step: Float) {
    val middle = size.height / 2
    val swing = (middle - stroke) * wave.height
    rewind()
    val steps = (size.width / step).toInt().coerceAtLeast(1)
    for (i in 0..steps) {
        val x = i / steps.toFloat()
        val away = (x - wave.centre) / wave.spread
        val turn = (x * wave.cycles + wave.phase) * PI.toFloat()
        // Every other peak is a little shorter, as in the logo.
        val beat = 0.8f + 0.2f * sin(turn)
        val y = middle - swing * exp(-away * away) * beat * sin(turn * 2)
        if (i == 0) moveTo(0f, y) else lineTo(x * size.width, y)
    }
}
