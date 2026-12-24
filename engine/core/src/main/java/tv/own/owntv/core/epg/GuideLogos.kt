package tv.own.owntv.core.epg

import tv.own.owntv.core.database.entity.EpgChannelIcon

/** A guide's logo and the place its guide holds: the lower, the sooner it is shown. */
data class GuideLogo(val url: String, val rank: Int)

/**
 * The logos of every guide, for a channel's id and for its name. Where several guides carry the channel, the
 * logo is that of the guide first in [Order], never of whichever row was read last.
 */
class GuideLogos private constructor(private val byId: Map<String, GuideLogo>, private val byName: Map<String, GuideLogo>) {

    /**
     * Guides with "Use this guide's channel logos" on ([enabled]) first; then those the user added before the
     * [shared] ones every playlist gets by itself; then the user's own list, top down.
     */
    class Order(guides: List<Pair<Long, String>>, private val enabled: Set<Long>, private val shared: Set<String>) {
        private val places: Map<Long, Int> = guides
            .sortedWith(compareBy({ it.first !in enabled }, { GuideKey.of(it.second) in shared }))
            .withIndex().associate { (place, guide) -> guide.first to place }

        /** Null for a guide that was removed. A playlist's own rows (positive ids) come after every guide. */
        fun rankOf(sourceId: Long): Int? = places[sourceId] ?: places.size.takeIf { sourceId >= 0 }

        fun isEnabled(sourceId: Long): Boolean = sourceId in enabled
    }

    /** The logo of the first of [ids] and [name] whose guide stands highest; an id goes before the name. */
    fun find(ids: List<String?>, name: String?): String? {
        val found = ids.mapNotNull { id -> id?.trim()?.lowercase()?.let(byId::get) } +
            listOfNotNull(name?.takeIf { it.isNotEmpty() }?.let(byName::get))
        return found.minByOrNull { it.rank }?.url
    }

    /** Just the logos by id. */
    fun urls(): Map<String, String> = byId.mapValues { it.value.url }

    companion object {
        val EMPTY = GuideLogos(emptyMap(), emptyMap())

        fun of(rows: List<EpgChannelIcon>, order: Order, names: Boolean): GuideLogos {
            val byId = HashMap<String, GuideLogo>(rows.size)
            val byName = HashMap<String, GuideLogo>()
            for (row in rows) {
                val logo = GuideLogo(row.iconUrl, order.rankOf(row.sourceId) ?: continue)
                byId.merge(row.epgChannelId, logo, ::higher)
                if (names) row.normName?.takeIf { it.isNotEmpty() }?.let { byName.merge(it, logo, ::higher) }
            }
            return GuideLogos(byId, byName)
        }

        private fun higher(a: GuideLogo, b: GuideLogo): GuideLogo = if (b.rank < a.rank) b else a
    }
}
