package tv.own.owntv.core.live

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import java.util.TimeZone

/**
 * The parts of a channel's archive the guide says nothing about, cut into hours. Providers keep a week of archive and
 * publish a day or three of guide, so the older days had nothing to press though they can be watched.
 */
object ArchiveGaps {

    /**
     * One entry an hour (on the local hour) for every gap in [known] between the archive's start and the last full
     * hour, or up to what is on now when the guide names it. [known]: all programmes at hand, aired or not.
     * A gap shorter than [MIN_MS] is only a break between two programmes.
     */
    fun fill(
        ch: ChannelEntity,
        known: List<EpgProgrammeEntity>,
        nowMs: Long,
        title: String,
        zone: TimeZone = TimeZone.getDefault(),
    ): List<EpgProgrammeEntity> {
        if (!ch.catchup) return emptyList()
        val days = (ch.catchupDays.takeIf { it > 0 } ?: DEFAULT_CATCHUP_DAYS).coerceAtMost(MAX_CATCHUP_DAYS)
        // The hour the archive starts in is already going out of it.
        val from = hourAfter(nowMs - days * DAY_MS, zone)
        val until = hourAfter(nowMs, zone) - HOUR_MS
        val out = ArrayList<EpgProgrammeEntity>()
        var at = from
        for (p in known.sortedBy { it.startMs }) {
            if (at >= until) break
            if (p.stopMs <= at) continue
            // Up to what is on now the gap runs past the last full hour, so nothing is left out before it.
            val gapEnd = if (p.startMs <= nowMs) p.startMs else until
            cut(ch, at, gapEnd, title, zone, out)
            at = maxOf(at, p.stopMs)
        }
        cut(ch, at, until, title, zone, out)
        return out
    }

    private fun cut(ch: ChannelEntity, from: Long, to: Long, title: String, zone: TimeZone, out: MutableList<EpgProgrammeEntity>) {
        if (to - from < MIN_MS) return
        var start = from
        while (start < to) {
            var stop = minOf(hourAfter(start, zone), to)
            // A few minutes at either end go with their neighbour instead of making a line of their own.
            if (stop - start < MIN_MS && stop < to) stop = minOf(stop + HOUR_MS, to)
            if (to - stop < MIN_MS) stop = to
            out += EpgProgrammeEntity(id = -start, sourceId = ch.sourceId, epgChannelId = "", startMs = start, stopMs = stop, title = title)
            start = stop
        }
    }

    /** The first whole hour on the wall clock after [ms] (a zone may be half an hour off). */
    private fun hourAfter(ms: Long, zone: TimeZone): Long {
        val offset = zone.getOffset(ms)
        return Math.floorDiv(ms + offset, HOUR_MS) * HOUR_MS + HOUR_MS - offset
    }

    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 24 * HOUR_MS
    const val MIN_MS = 15 * 60_000L
}
