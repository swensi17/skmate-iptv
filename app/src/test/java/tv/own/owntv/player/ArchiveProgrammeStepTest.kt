package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveProgrammeStepTest {
    private val hour = 3_600_000L
    private val midnight = 20_000 * 24 * hour

    /** Two days of one-hour programmes, newest first, as the guide reads an archive. */
    private val archive = (-24..23).map { h ->
        LiveProgramme(midnight + h * hour, midnight + (h + 1) * hour, "p$h")
    }.reversed()

    @Test fun `previous over midnight is the last programme of the day before`() {
        assertEquals(midnight - hour, previousStart(archive, midnight))
        assertEquals(midnight - hour, previousStart(archive, midnight + 5_000))
        assertEquals(midnight - 2 * hour, previousStart(archive, midnight - hour))
    }

    @Test fun `previous inside a programme goes to its start`() {
        assertEquals(midnight, previousStart(archive, midnight + 60_000))
    }

    @Test fun `next over midnight is the first programme of the new day`() {
        assertEquals(midnight, nextStart(archive, midnight - hour))
        assertEquals(midnight + hour, nextStart(archive, midnight))
    }

    @Test fun `a gap in the guide is stepped over`() {
        val holed = archive.filter { it.startMs != midnight - hour }
        assertEquals(midnight - 2 * hour, previousStart(holed, midnight))
        assertEquals(midnight - 2 * hour, previousStart(holed, midnight - hour / 2))
    }

    @Test fun `nothing earlier and nothing later`() {
        assertNull(previousStart(archive, midnight - 24 * hour))
        assertNull(nextStart(archive, midnight + 23 * hour))
        assertNull(previousStart(emptyList(), midnight))
    }

    @Test fun `overlapping programmes do not lose the one before`() {
        val list = listOf(LiveProgramme(0, hour + 60_000, "a"), LiveProgramme(hour, 2 * hour, "b"))
        assertEquals(0L, previousStart(list, hour))
    }
}
