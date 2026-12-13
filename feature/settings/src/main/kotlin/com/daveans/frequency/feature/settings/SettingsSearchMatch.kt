package com.daveans.frequency.feature.settings

import java.text.Normalizer
import java.util.Locale

// How search in Settings decides what matches. Plain Kotlin, so it is tested without a phone.

/** The words of a setting that search looks at. */
internal data class SettingText(
    val title: String,
    val summary: String? = null,
    val trail: String = "",
    val keywords: String = "",
)

/**
 * How well [query] matches [text], or null when it doesn't. Every word typed has to be found: at
 * the start of a word ("vol" finds "volume") or, from three letters, inside one ("fade" finds
 * "crossfade"). Words in the title count more than words in the summary, page or keywords.
 */
internal fun settingScore(query: String, text: SettingText): Int? {
    val typed = searchWords(query)
    if (typed.isEmpty()) return null
    val title = searchWords(text.title)
    val rest = searchWords(listOfNotNull(text.summary, text.trail, text.keywords).joinToString(" "))
    var score = 0
    for (word in typed) {
        score += when {
            title.any { it.startsWith(word) } -> 4
            rest.any { it.startsWith(word) } -> 2
            word.length >= 3 && title.any { word in it } -> 2
            word.length >= 3 && rest.any { word in it } -> 1
            else -> return null
        }
    }
    if (title.joinToString(" ").startsWith(typed.joinToString(" "))) score += 3
    return score
}

/** [items] that match [query], best first; equal matches keep their order. */
internal fun <T> searchSettings(items: List<T>, query: String, text: (T) -> SettingText): List<T> =
    items.mapNotNull { item -> settingScore(query, text(item))?.let { item to it } }
        .sortedByDescending { it.second }
        .map { it.first }

/** Lower case, without accents, with "Wi-Fi" as "wifi" and "isn't" as "isnt", split into words. */
internal fun searchWords(text: String): List<String> =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("['’\\-]"), "")
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotEmpty() }
