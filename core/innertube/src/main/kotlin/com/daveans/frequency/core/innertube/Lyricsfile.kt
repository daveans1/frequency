package com.daveans.frequency.core.innertube

import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings

/**
 * Reads LRCLIB's Lyricsfile: YAML with the time of every line and, for word-synced songs, of
 * every word. Anything unexpected gives null, and the ordinary line times are used instead.
 */
internal object Lyricsfile {
    fun parse(text: String): List<LyricLine>? = runCatching { read(text) }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun read(text: String): List<LyricLine>? {
        val root = Load(LoadSettings.builder().build()).loadFromString(text) as? Map<*, *> ?: return null
        // The format may still change, and says so with its version.
        if (root["version"]?.toString() != VERSION) return null
        val rows = (root["lines"] as? List<*>).orEmpty().mapNotNull { row ->
            val line = row as? Map<*, *> ?: return@mapNotNull null
            val start = line.ms("start_ms") ?: return@mapNotNull null
            val end = line.ms("end_ms")
            val words = line["text"]?.toString().orEmpty().trim()
            LyricLine(start, words, words(words, line["words"] as? List<*>, end)) to end
        }.sortedBy { it.first.timeMs }

        val lines = mutableListOf<LyricLine>()
        rows.forEachIndexed { i, (line, end) ->
            lines += line
            // A long break is an empty line, as in LRC files, so no line stays lit through a solo.
            val next = rows.getOrNull(i + 1)?.first
            if (end != null && next != null && next.timeMs - end >= BREAK_MS) lines += LyricLine(end, "")
        }
        return lines
    }

    private fun words(line: String, rows: List<*>?, lineEnd: Long?): List<LyricWord> {
        class Timed(val at: Long, val until: Long?, val start: Int)

        var from = 0
        val timed = mutableListOf<Timed>()
        for (row in rows.orEmpty()) {
            val word = row as? Map<*, *> ?: return emptyList()
            val text = word["text"]?.toString().orEmpty().trim()
            if (text.isEmpty()) continue
            val at = word.ms("start_ms") ?: return emptyList()
            val start = line.indexOf(text, from)
            // Words that don't make up the line, or go back in time: better none than wrong ones.
            if (start < 0 || at < (timed.lastOrNull()?.at ?: 0)) return emptyList()
            timed += Timed(at, word.ms("end_ms"), start)
            from = start + text.length
        }
        return timed.mapIndexed { i, word ->
            val next = timed.getOrNull(i + 1)
            // Up to the next word, so every letter and mark of the line belongs to one.
            val start = if (i == 0) 0 else word.start
            val end = start + line.substring(start, next?.start ?: line.length).trimEnd().length
            val until = word.until ?: minOf(next?.at ?: lineEnd ?: Long.MAX_VALUE, word.at + LONGEST_GUESS_MS)
            LyricWord(word.at, until.coerceAtLeast(word.at), start, end)
        }
    }

    private fun Map<*, *>.ms(key: String): Long? = (this[key] as? Number)?.toLong()?.takeIf { it >= 0 }

    private const val VERSION = "1.0"
    private const val BREAK_MS = 4_000L

    /** Most words carry no end. After this long, what follows is a pause and not the word. */
    private const val LONGEST_GUESS_MS = 1_500L
}
