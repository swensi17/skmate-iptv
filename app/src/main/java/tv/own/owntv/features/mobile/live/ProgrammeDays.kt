@file:Suppress("MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** One day of a channel's guide. */
internal data class ProgrammeDay(val date: LocalDate, val programmes: List<EpgProgrammeEntity>)

/**
 * The archive and the guide ahead come from two readers that overlap around now: one list, in order, each
 * programme once, split into days by its start.
 */
internal fun programmeDays(archive: List<EpgProgrammeEntity>, guide: List<EpgProgrammeEntity>, zone: ZoneId): List<ProgrammeDay> =
    (archive + guide).distinctBy { it.startMs }.sortedBy { it.startMs }
        .groupBy { Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() }
        .map { (date, list) -> ProgrammeDay(date, list) }

/** Which day to open on: today, or the nearest one after it, or the last there is. */
internal fun List<ProgrammeDay>.openingDay(today: LocalDate): Int {
    val at = indexOfFirst { !it.date.isBefore(today) }
    return if (at >= 0) at else lastIndex.coerceAtLeast(0)
}

/** Which row of a day to show at the top: the programme on air, else the first still to come. */
internal fun List<EpgProgrammeEntity>.openingRow(nowMs: Long): Int = indexOfFirst { it.stopMs > nowMs }.coerceAtLeast(0)
