package tv.own.owntv.core.live

import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.GuidePriority

/** How far ahead of the present a guide is read to tell whether it still goes on for a channel. */
internal const val GUIDE_AHEAD_MS = 24L * 60 * 60 * 1000

/**
 * What was on at a recorded moment, and what followed it, out of the very guide the channel's archive list is drawn
 * from. Of several guides the one that still goes on answers, so the rows have to reach the present and past it: read
 * as the first few after the moment, a guide of short programmes ended hours before the present and counted as run
 * out. A lower one answered in its place, with no programme at that moment and a wrong one after it.
 *
 * All times are the stored ones (see [tv.own.owntv.core.epg.EpgShift.toStored]).
 */
internal data class ArchiveSlot(val playing: EpgProgrammeEntity?, val then: EpgProgrammeEntity?) {

    companion object {
        /** Where the rows for [of] end; they start at the moment itself. */
        fun readUntil(now: Long): Long = now + GUIDE_AHEAD_MS

        fun of(rows: List<EpgProgrammeEntity>, priority: GuidePriority, at: Long, now: Long): ArchiveSlot {
            val guide = priority.resolve(rows, now)
            val playing = guide.onAirAt(at)
            return ArchiveSlot(playing, guide.firstOrNull { it.startMs > (playing?.startMs ?: at) })
        }
    }
}

/** The programme airing at [at] in start-ordered rows: the latest to have started, if two overlap. */
internal fun List<EpgProgrammeEntity>.onAirAt(at: Long): EpgProgrammeEntity? =
    lastOrNull { it.startMs <= at && it.stopMs > at }
