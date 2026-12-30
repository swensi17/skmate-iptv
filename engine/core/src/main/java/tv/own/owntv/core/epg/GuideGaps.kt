package tv.own.owntv.core.epg

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/** Channels whose guide entry holds no programme: which other entries may stand in, and when a spare guide is worth it. */
object GuideGaps {
    /** So many empty channels, and such a part of the playlist, are worth a [DefaultGuide.spare] guide. */
    private const val SPARE_FROM = 20
    private const val SPARE_PART = 0.08

    /** Entries tried for one channel: one from each guide is enough. */
    private const val TRIED = 3

    fun worthSpare(empty: Int, channels: Int): Boolean = empty >= maxOf(SPARE_FROM.toDouble(), channels * SPARE_PART)

    /** Whether any of the playlists in [channels] has enough channels that [isEmpty] calls so. */
    fun worthSpare(channels: List<ChannelEntity>, isEmpty: (ChannelEntity) -> Boolean): Boolean =
        channels.groupBy { it.sourceId }.values.any { own -> worthSpare(own.count(isEmpty), own.size) }

    /**
     * For each of [dry], the guide entries of the same name, best first: the same letters before the same words, then
     * the higher guide. [candidates] come without the entries already known to be empty. An entry for another time
     * zone is never taken: its times would be wrong.
     */
    fun standIns(dry: List<ChannelEntity>, candidates: List<GuideCandidate>): Map<ChannelEntity, List<String>> {
        if (dry.isEmpty() || candidates.isEmpty()) return emptyMap()
        val exact = HashMap<String, MutableList<GuideCandidate>>()
        val alike = HashMap<String, MutableList<GuideCandidate>>()
        for (c in candidates.sortedBy { it.rank }) {
            c.names.forEach { exact.getOrPut(it) { ArrayList(1) }.add(c) }
            setOf(tight(c.normName), tight(c.normId)).filter { it.isNotEmpty() }
                .forEach { alike.getOrPut(it) { ArrayList(1) }.add(c) }
        }
        return dry.associateWith { ch ->
            val zone = EpgMatcher.tzShift(ch.matchName)
            val same = exact[GuideCandidates.exactKey(ch.matchName)].orEmpty()
            val close = alike[tight(EpgMatcher.normalizeForEpg(ch.matchName))].orEmpty()
            (same + close).filter { EpgMatcher.tzShift(it.displayName ?: it.epgChannelId) == zone }
                .map { it.epgChannelId.trim().lowercase() }.distinct().take(TRIED)
        }.filterValues { it.isNotEmpty() }
    }

    private fun tight(name: String) = name.replace(" ", "")
}
