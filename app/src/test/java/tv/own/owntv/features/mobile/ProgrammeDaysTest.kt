@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.mobile.live.openingDay
import tv.own.owntv.features.mobile.live.openingRow
import tv.own.owntv.features.mobile.live.programmeDays

class ProgrammeDaysTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val base = LocalDate.of(2026, 12, 24).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun p(startHour: Long, hours: Long = 1) = EpgProgrammeEntity(
        sourceId = 1, epgChannelId = "one", startMs = base + startHour * hour,
        stopMs = base + (startHour + hours) * hour, title = "p$startHour",
    )

    @Test fun `archive and guide make one list without repeats`() {
        val days = programmeDays(archive = listOf(p(12), p(11), p(2)), guide = listOf(p(11), p(12), p(13), p(25)), ZoneOffset.UTC)
        assertEquals(listOf(listOf("p2", "p11", "p12", "p13"), listOf("p25")), days.map { d -> d.programmes.map { it.title } })
    }

    @Test fun `opens on today and on what is on air`() {
        val days = programmeDays(listOf(p(2), p(26), p(27)), listOf(p(50)), ZoneOffset.UTC)
        val today = LocalDate.of(2026, 12, 25)
        assertEquals(1, days.openingDay(today))
        assertEquals(1, days[1].programmes.openingRow(base + 27 * hour + 1))
        assertEquals("only the past is known", 2, days.openingDay(today.plusDays(9)))
        assertEquals("nothing is known", 0, emptyList<tv.own.owntv.features.mobile.live.ProgrammeDay>().openingDay(today))
        assertEquals(0, emptyList<EpgProgrammeEntity>().openingRow(base + day))
    }
}
