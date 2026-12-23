package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import java.util.TimeZone

/** A week of archive with two days of guide: the other five days are offered by the hour. */
class ArchiveGapsTest {

    private val hour = 3_600_000L
    private val minute = 60_000L
    private val utc = TimeZone.getTimeZone("UTC")
    private val midnight = 1_784_073_600_000L // 2026-07-15 00:00 UTC
    private val now = midnight + 12 * hour + 20 * minute

    private fun channel(days: Int, catchup: Boolean = true) =
        ChannelEntity(id = 5, sourceId = 1, name = "Sport", streamUrl = "http://x/1.ts", catchup = catchup, catchupDays = days)

    private fun programme(start: Long, stop: Long) =
        EpgProgrammeEntity(id = 1, sourceId = 1, epgChannelId = "s", startMs = start, stopMs = stop, title = "Match")

    private fun fill(ch: ChannelEntity, known: List<EpgProgrammeEntity>, zone: TimeZone = utc) =
        ArchiveGaps.fill(ch, known, now, "Archive", zone)

    @Test
    fun `without a guide the whole archive is offered by the hour`() {
        val lines = fill(channel(7), emptyList())
        assertEquals(7 * 24 - 1, lines.size)
        assertEquals(now - 7 * 24 * hour + 40 * minute, lines.first().startMs)
        assertEquals(midnight + 12 * hour, lines.last().stopMs)
        assertTrue(lines.all { it.stopMs - it.startMs == hour && it.title == "Archive" })
        assertEquals(lines.size, lines.map { it.id }.toSet().size)
    }

    @Test
    fun `only the days the guide does not know are filled`() {
        val known = (0 until 36).map { programme(midnight - 24 * hour + it * hour, midnight - 24 * hour + (it + 1) * hour) } +
            programme(midnight + 12 * hour, midnight + 13 * hour)
        val lines = fill(channel(3), known)
        assertEquals(midnight - 24 * hour, lines.last().stopMs)
        assertEquals(47 - 12, lines.size)
    }

    @Test
    fun `a break between two programmes is not a gap and a piece of an hour joins its neighbour`() {
        val day = midnight - 24 * hour
        val before = programme(now - 48 * hour, day + 10 * hour)
        val after = programme(day + 12 * hour + 10 * minute, midnight + 13 * hour)
        assertEquals(
            listOf(day + 10 * hour to day + 11 * hour, day + 11 * hour to day + 12 * hour + 10 * minute),
            fill(channel(2), listOf(before, after)).map { it.startMs to it.stopMs }.takeLast(2),
        )
        val near = programme(day + 10 * hour + 10 * minute, midnight + 13 * hour)
        assertTrue(fill(channel(2), listOf(before, near)).isEmpty())
    }

    @Test
    fun `hours are the wall clock's in a zone half an hour off`() {
        val lines = fill(channel(1), emptyList(), TimeZone.getTimeZone("Asia/Kolkata"))
        assertTrue(lines.all { (it.startMs + 30 * minute) % hour == 0L })
        assertTrue(lines.last().stopMs <= now)
    }

    @Test
    fun `no archive, nothing to fill`() {
        assertTrue(fill(channel(0, catchup = false), emptyList()).isEmpty())
        assertEquals(7 * 24 - 1, fill(channel(0), emptyList()).size)
    }
}
