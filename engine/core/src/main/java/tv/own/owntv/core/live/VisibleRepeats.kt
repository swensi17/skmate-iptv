package tv.own.owntv.core.live

import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.RepeatedChannel
import tv.own.owntv.core.database.entity.RepeatedPair

/** The viewer's mark "for adults" in [SectionCustomizations.adultMarks] and [SectionCustomizations.adultGroups]. */
private const val ADULT = "1"

/**
 * Which copies give way to an earlier one when the viewer hid some of them: only to one that is really listed. With
 * the first copy hidden, or its group, the next one stands in its place, or the channel would be nowhere.
 */
internal class VisibleRepeats(
    /** The copies left out. */
    val rows: List<RepeatedChannel>,
    /** Channels for adults because another copy is marked so. */
    val adult: Set<Long>,
    /** Copies hidden by themselves while another one is not: in Favorites and History they stand in nobody's way. */
    val gone: Set<Long>,
) {
    companion object {
        /** Whether anything in [cust] can tell one copy from another: what a name alone decides is the same for all. */
        fun matters(cust: SectionCustomizations): Boolean = cust.hiddenItems.isNotEmpty() ||
            cust.hiddenCategories.isNotEmpty() ||
            (cust.hideAdult && (cust.adultMarks.isNotEmpty() || cust.adultGroups.isNotEmpty()))

        fun of(pairs: List<RepeatedPair>, cust: SectionCustomizations): VisibleRepeats {
            val adult = if (cust.hideAdult) adultCopies(pairs, cust) else emptySet()
            val rules = cust.copy(adultCopies = adult)
            val rows = LinkedHashMap<Long, RepeatedChannel>()
            val gone = HashSet<Long>()
            for (pair in pairs) {
                val isFirstHidden = rules.hidesChannel(pair.asFirst())
                if (isFirstHidden != rules.hidesChannel(pair.asCopy())) gone += if (isFirstHidden) pair.firstId else pair.id
                if (isFirstHidden || rules.hidesGroup(pair.firstSourceId, pair.firstGroupKey, pair.groupName)) continue
                rows[pair.id] = RepeatedChannel(pair.id, pair.sourceId, pair.categoryId, pair.catchup)
            }
            return VisibleRepeats(rows.values.toList(), adult, gone)
        }

        private fun adultCopies(pairs: List<RepeatedPair>, cust: SectionCustomizations): Set<Long> {
            if (ADULT !in cust.adultMarks.values && ADULT !in cust.adultGroups.values) return emptySet()
            val found = HashSet<Long>()
            for (pair in pairs) {
                val isAdult = cust.adultMarks[key(pair.sourceId, pair.remoteId ?: pair.name)] == ADULT ||
                    cust.adultMarks[key(pair.firstSourceId, pair.firstRemoteId ?: pair.name)] == ADULT ||
                    cust.adultGroups[key(pair.sourceId, pair.groupKey)] == ADULT ||
                    cust.adultGroups[key(pair.firstSourceId, pair.firstGroupKey)] == ADULT
                if (isAdult) {
                    found += pair.id
                    found += pair.firstId
                }
            }
            return found
        }

        private fun SectionCustomizations.hidesGroup(source: Long, group: String?, name: String?): Boolean {
            if (group == null) return false
            val key = key(source, group)
            return key in hiddenCategories || (hideAdult && isAdultGroup(key, name.orEmpty()))
        }

        private fun key(source: Long, rest: String?): String = "$source:$rest"

        private fun RepeatedPair.asCopy() = channel(id, sourceId, remoteId)

        private fun RepeatedPair.asFirst() = channel(firstId, firstSourceId, firstRemoteId)

        private fun RepeatedPair.channel(id: Long, source: Long, remoteId: String?) =
            ChannelEntity(id = id, sourceId = source, name = name, remoteId = remoteId, streamUrl = "")
    }
}
