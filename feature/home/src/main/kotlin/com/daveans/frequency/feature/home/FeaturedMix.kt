package com.daveans.frequency.feature.home

import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Shelf
import kotlin.random.Random

/**
 * Picks the mix on the card at the top of Home at random, from what YouTube Music suggests there.
 * All and each category have their own pick, which stays until [renew], so the card never changes
 * under the person as they scroll, switch category or come back to Home.
 */
internal class FeaturedMix(private val random: Random = Random.Default) {
    private val picks = HashMap<String?, PlaylistItem>()
    private val previous = HashMap<String?, PlaylistItem>()

    /**
     * The pick for the category [params] (null for All), made from [shelves] if there is none yet.
     * The first shelves may hold a single mix, so with too few to choose from it's null until the
     * rest have loaded ([settled]).
     */
    fun of(params: String?, shelves: List<Shelf>, settled: Boolean): PlaylistItem? {
        picks[params]?.let { return it }
        val playlists = shelves.flatMap { it.items }.filterIsInstance<PlaylistItem>().distinctBy { it.id }
        val mixes = playlists.filter { it.title.contains("mix", ignoreCase = true) }
        val from = when {
            mixes.size >= ENOUGH_MIXES -> mixes
            settled -> playlists
            else -> return null
        }
        return from.filter { it.id != previous[params]?.id }.ifEmpty { from }.randomOrNull(random)
            ?.also { picks[params] = it }
    }

    /** Lets go of the pick for [params], so the next one is a different mix if there is another. */
    fun renew(params: String?) {
        picks.remove(params)?.let { previous[params] = it }
    }

    fun renewAll() = picks.keys.toList().forEach(::renew)

    private companion object {
        /** With fewer mixes than this, the other suggested playlists can be picked too. */
        const val ENOUGH_MIXES = 3
    }
}
