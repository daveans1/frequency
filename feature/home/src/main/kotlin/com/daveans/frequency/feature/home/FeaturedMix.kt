package com.daveans.frequency.feature.home

import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import kotlin.random.Random

/**
 * Picks the mix on the card at the top of Home at random, from what YouTube Music suggests there.
 * Every category has a pick of its own, which stays until [renew], so the card never changes
 * under the person as they scroll, switch category or come back to Home.
 */
internal class FeaturedMix(private val random: Random = Random.Default) {
    private val picks = HashMap<String, PlaylistItem>()
    private val previous = HashMap<String, PlaylistItem>()

    /**
     * The pick for [category], made from [shelves] if there is none yet.
     * The first shelves may hold a single mix, so with too few to choose from it's null until the
     * rest have loaded ([settled]).
     */
    fun of(category: String, shelves: List<Shelf>, settled: Boolean): PlaylistItem? {
        picks[category]?.let { return it }
        val from = choices(shelves)
        if (!settled && !(from.size >= ENOUGH_MIXES && from.all(::isMix))) return null
        return from.filter { it.id != previous[category]?.id }.ifEmpty { from }.randomOrNull(random)
            ?.also { picks[category] = it }
    }

    /** What there is to pick from: the mixes, or every playlist when there are few of those. */
    fun choices(shelves: List<Shelf>): List<PlaylistItem> {
        val playlists = shelves.flatMap { it.items }.filterIsInstance<PlaylistItem>().distinctBy { it.id }
        return playlists.filter(::isMix).takeIf { it.size >= ENOUGH_MIXES } ?: playlists
    }

    /** Lets go of the pick for [category], so the next one is a different mix if there is another. */
    fun renew(category: String) {
        picks.remove(category)?.let { previous[category] = it }
    }

    fun renewAll() = picks.keys.toList().forEach(::renew)

    private companion object {
        /** With fewer mixes than this, the other suggested playlists can be picked too. */
        const val ENOUGH_MIXES = 3
    }
}
