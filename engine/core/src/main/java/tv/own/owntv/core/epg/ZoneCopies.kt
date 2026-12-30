package tv.own.owntv.core.epg

import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/**
 * Copies of a network for other time zones: "НТВ +2", "Первый канал (+4) HD". Such a copy goes out N hours EARLIER than
 * the network itself (94 to 99 programmes of 100 in the guides that carry both), so where no guide has a programme for
 * the copy it takes the network's own from the same playlist, moved back. A western "+1" goes out later instead, so only
 * lists in Cyrillic are read this way.
 */
object ZoneCopies {
    /** The network a channel is a copy of, as [EpgMatcher] writes names, and how many hours earlier it goes out. */
    data class Copy(val network: String, val hours: Int)

    /** A plus without a space before it belongs to the name ("Канал+", "НТВ+ 2"). */
    private val NAME = Regex("^(.*\\S)\\s+\\(?\\+\\s*(\\d{1,2})\\)?(?=\\s|$)")
    private const val MAX_HOURS = 11
    private const val MINUTES = 60

    fun of(name: String, group: String?): Copy? {
        val found = NAME.find(name) ?: return null
        val hours = found.groupValues[2].toInt()
        val cyrillic = (name + group.orEmpty()).any { it in '\u0400'..'\u04FF' }
        return if (hours in 1..MAX_HOURS && cyrillic) Copy(EpgMatcher.normalizeForEpg(found.groupValues[1]), hours) else null
    }

    /**
     * Which copies among [channels] take their network's guide: channel to its [Link]. [guideOf] is the guide id with
     * programmes a channel has of its own, null when there is none.
     */
    fun links(
        channels: List<ChannelEntity>,
        groupOf: (ChannelEntity) -> String?,
        guideOf: (ChannelEntity, Copy?) -> String?,
    ): Map<ChannelEntity, Link> {
        val asked = channels.mapNotNull { ch ->
            of(ch.matchName, groupOf(ch))?.takeIf { guideOf(ch, it) == null }?.let { ch to it }
        }
        if (asked.isEmpty()) return emptyMap()
        val names = asked.mapTo(HashSet()) { (ch, copy) -> ch.sourceId to copy.network }
        val networks = HashMap<Pair<Long, String>, String>()
        for (ch in channels) {
            val name = ch.sourceId to EpgMatcher.normalizeForEpg(ch.matchName)
            if (name !in names || name in networks || NAME.containsMatchIn(ch.matchName)) continue
            guideOf(ch, null)?.let { networks[name] = it }
        }
        return asked.mapNotNull { (ch, copy) ->
            networks[ch.sourceId to copy.network]?.let { ch to Link(it, -copy.hours * MINUTES) }
        }.toMap()
    }

    /** The network's guide id and the minutes to move it by, kept as one line in [SectionCustomizations.zoneShifts]. */
    data class Link(val guideId: String, val minutes: Int) {
        fun written(): String = "$guideId|$minutes"
    }

    /**
     * The minutes [itemKey]'s guide is moved by as a copy, 0 when it is none. The line names the guide it was made for:
     * once the channel is linked to another one, it no longer counts.
     */
    fun minutesFor(cust: SectionCustomizations, itemKey: String): Int {
        val line = cust.zoneShifts[itemKey] ?: return 0
        val made = line.substringBeforeLast('|')
        return if (cust.epgMatches[itemKey] == made) line.substringAfterLast('|').toIntOrNull() ?: 0 else 0
    }
}
