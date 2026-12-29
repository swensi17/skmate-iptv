package tv.own.owntv.core.content

import tv.own.owntv.core.database.entity.EpisodeEntity

/**
 * The order a show is watched in: the regular seasons in turn, then the Specials (season 0) after the
 * last of them. Sorting by season number put the Specials first, so Play on a show nobody had started
 * opened a special from years later instead of S1 E1 — invisible until Specials actually arrived from
 * Xtream panels. Every "what plays next" / "where does it start" answer in both apps uses this.
 *
 * The season tabs follow the user's Episode order setting instead (Specials last either way).
 */
object EpisodeOrder {

    /** A season's place in the watching order: Specials after every regular season. */
    private fun rank(season: Int): Int = if (season == 0) Int.MAX_VALUE else season

    /** Episodes in watching order. */
    val episodes: Comparator<EpisodeEntity> =
        compareBy<EpisodeEntity> { rank(it.seasonNumber) }.thenBy { it.episodeNumber }

    /**
     * [episodes] as they are played, in their own order: one episode under two addresses, as playlists list a spare
     * copy, stands once, by the copy [current] when it is that one. The lists on screen show both.
     */
    fun played(episodes: List<EpisodeEntity>, current: Long): List<EpisodeEntity> {
        val playing = episodes.firstOrNull { it.id == current }?.let(::sameEpisode)
        val seen = HashSet<Any>()
        return episodes.filter { e ->
            val key = sameEpisode(e)
            when {
                key == null || e.id == current -> true
                key == playing -> false
                else -> seen.add(key)
            }
        }
    }

    /** What copies of one episode share; null for an episode without a number, which is nobody's copy. */
    private fun sameEpisode(e: EpisodeEntity): Any? =
        if (e.episodeNumber > 0) Triple(e.seasonNumber, e.episodeNumber, e.name) else null

    /** The episode watched after [current], or null after the last. */
    fun after(episodes: List<EpisodeEntity>, current: Long): EpisodeEntity? {
        val order = played(episodes.sortedWith(this.episodes), current)
        val at = order.indexOfFirst { it.id == current }
        return if (at < 0) null else order.getOrNull(at + 1)
    }

    /** The season a show opens on: its first regular season, or the Specials when that is all it has. */
    fun openingSeason(seasons: Iterable<Int>): Int? = seasons.minByOrNull(::rank)

    /** The season watched after [season] — skipping any gap in the numbering — or null after the last. */
    fun seasonAfter(seasons: Iterable<Int>, season: Int): Int? =
        seasons.filter { rank(it) > rank(season) }.minByOrNull(::rank)
}
