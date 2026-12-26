package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyTheme

/** How strongly the thin line between two details shows, over the colour of the text around it. */
private const val DIVIDER_ALPHA = 0.45f

/** The dots that join details in the app's strings, e.g. "Album • Adele • 2011". */
private val DetailSeparator = Regex(" [•·] ")

/** A leading number followed by a word: the 334 of "334 songs", the 43.1M of "43.1M monthly audience". */
private val LeadingNumber = Regex("^\\d[\\d.,]*[KMB]?(?=\\s)")

/** Stands where a line is drawn: a comma, unseen but read out as a pause, then a wide space. */
internal const val DETAIL_GAP = ",\u2003"

/** [text] ready to draw, and where in it each thin line goes (the index of its [DETAIL_GAP]). */
internal class DetailsLine(val text: AnnotatedString, val gaps: List<Int>) {
    /** Which detail a row ending at [offset] would cut in two, or null when it ends between two. */
    fun detailCutAt(offset: Int): Int? {
        val index = gaps.count { it + DETAIL_GAP.length <= offset }
        val start = if (index == 0) 0 else gaps[index - 1] + DETAIL_GAP.length
        val end = gaps.getOrNull(index) ?: text.length
        return index.takeIf { offset in (start + 1)..<end }
    }
}

/**
 * Splits [text] at its dots. With a [strong] colour the numbers stand out, and so does a first
 * detail that isn't a number (who made the album or playlist). With [wraps], each detail stays in
 * one piece ("1 hour, 13 minutes" moves to the next row whole), except the [loose] ones, which are
 * too long for a row of their own.
 */
internal fun detailsLine(text: String, strong: Color?, wraps: Boolean = false, loose: Set<Int> = emptySet()): DetailsLine {
    val gaps = mutableListOf<Int>()
    val split = text.split(DetailSeparator)
    val parts = if (wraps && split.size > 1) {
        split.mapIndexed { index, part -> if (index in loose) part else part.replace(' ', '\u00A0') }
    } else {
        split
    }
    val line = buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                gaps += length
                withStyle(SpanStyle(color = Color.Transparent)) { append(DETAIL_GAP) }
            }
            val strongEnd = when {
                strong == null -> 0
                index == 0 && parts.size > 1 && part.firstOrNull()?.isDigit() == false -> part.length
                else -> LeadingNumber.find(part)?.value?.length ?: 0
            }
            if (strong != null && strongEnd > 0) {
                withStyle(SpanStyle(color = strong, fontWeight = FontWeight.SemiBold)) { append(part.take(strongEnd)) }
            }
            append(part.drop(strongEnd))
        }
    }
    return DetailsLine(line, gaps)
}

/**
 * A line of details such as "Album • Adele • 2011", drawn with a short thin line where each dot
 * is. Text without dots looks as it always did. The lines are drawn with the text, not laid out as
 * their own items, so long lists stay as light as before.
 */
@Composable
fun DetailsText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    textAlign: TextAlign? = null,
    /** On a page's header: the colour for its numbers and maker, which are then also bolder. */
    strong: Color? = null,
) {
    // Details found too long to stay in one piece, which may break like any text.
    var loose by remember(text) { mutableStateOf(emptySet<Int>()) }
    val line = remember(text, strong, maxLines > 1, loose) { detailsLine(text, strong, wraps = maxLines > 1, loose = loose) }
    if (line.gaps.isEmpty()) {
        Text(line.text, modifier, style = style, color = color, textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        line.text,
        style = style,
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            layout = result
            if (maxLines > 1 && result.layoutInput.text == line.text) {
                val cut = (0 until result.lineCount - 1).mapNotNull { line.detailCutAt(result.getLineEnd(it)) }
                if (!loose.containsAll(cut)) loose = loose + cut
            }
        },
        modifier = modifier.drawBehind {
            val result = layout?.takeIf { it.layoutInput.text == line.text } ?: return@drawBehind
            val em = style.fontSize.toPx()
            val width = 1.dp.toPx()
            line.gaps.forEach { gap ->
                val row = result.getLineForOffset(gap)
                // Nothing at the end of a wrapped row, or past the "…" of a cut-off one.
                if (gap + DETAIL_GAP.length >= result.getLineEnd(row, visibleEnd = true)) return@forEach
                val start = result.getBoundingBox(gap)
                val end = result.getBoundingBox(gap + DETAIL_GAP.length - 1)
                val x = (minOf(start.left, end.left) + maxOf(start.right, end.right)) / 2
                val baseline = result.getLineBaseline(row)
                drawRect(
                    color = color.copy(alpha = color.alpha * DIVIDER_ALPHA),
                    topLeft = Offset(x - width / 2, baseline - em * 0.76f),
                    size = Size(width, em * 0.82f),
                )
            }
        },
    )
}

/** The same thin line on its own, between two things in a row. */
@Composable
fun DetailsDivider(height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(1.dp, height).background(FrequencyTheme.colors.textSecondary.copy(alpha = DIVIDER_ALPHA)))
}

/** One figure under a page's title: the [value] ("334") over what it counts ("songs"). */
@Immutable
data class HeaderStat(val value: String, val label: String)

/** A page's figures side by side, with thin lines between them. Used by Downloads. */
@Composable
fun HeaderStats(stats: List<HeaderStat>, modifier: Modifier = Modifier) {
    val colors = FrequencyTheme.colors
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stats.forEachIndexed { index, stat ->
            if (index > 0) DetailsDivider(28.dp)
            // Read out as one thing: "334 songs".
            Column(
                Modifier.weight(1f, fill = false).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stat.value, style = FrequencyTheme.type.section, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stat.label, style = FrequencyTheme.type.caption, color = colors.textSecondary, textAlign = TextAlign.Center)
            }
        }
    }
}
