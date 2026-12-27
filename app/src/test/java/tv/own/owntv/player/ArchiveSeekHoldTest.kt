package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveSeekHoldTest {
    private val hour = 3_600_000L

    @Test fun `a held key speeds up with the time it is down`() {
        assertEquals(30, holdSpeed(0))
        assertEquals(90, holdSpeed(1_000))
        assertEquals(300, holdSpeed(3_000))
        assertEquals(900, holdSpeed(5_000))
        assertEquals(1_800, holdSpeed(60_000))
    }

    @Test fun `a repeat moves the speed over the time since the last, never more than a gap`() {
        assertEquals(1.5, holdStepSec(0, 50), 1e-9)
        assertEquals(7.5, holdStepSec(0, 1_000), 1e-9)
        assertEquals(0.0, holdStepSec(0, -5), 1e-9)
    }

    @Test fun `forward slows down near live and a held key stops a minute from it`() {
        var from = 2 * 3_600
        repeat(600) {
            val step = heldStepSec(60_000, 100, from, back = false).toInt()
            from = archiveSeekTarget(from, step, back = false, reachSec = 86_400, held = true)
        }
        assertEquals(60, from)
        assertEquals(0, archiveSeekTarget(from, 30, back = false, reachSec = 86_400))
        assertEquals(600.0, approachStep(600.0, 7_200, 30), 1e-9)
        assertEquals(300.0, approachStep(600.0, 600, 30), 1e-9)
        assertEquals(120.0, approachStep(120.0, 100, 120), 1e-9)
    }

    @Test fun `the window ends at live until the dot goes deep, then turns a page and stays still`() {
        val now = 100 * hour
        val week = 7 * 24 * hour
        assertEquals(SeekSpan(now - 3 * hour, now), seekWindow(now - hour, now, reachMs = week))
        val deep = now - 10 * hour
        val w = seekWindow(deep, now, reachMs = week)
        val f = fracIn(deep, w)
        assertTrue("dot on the bar: $f", f >= 0.1f && f <= 0.9f)
        // A minute further back on the same page: the bar stays, only the dot moves.
        val w2 = seekWindow(deep - 60_000L, now, reachMs = week)
        assertEquals(w, w2)
        assertTrue(fracIn(deep - 60_000L, w2) < f)
    }

    @Test fun `the window never starts before the archive does`() {
        val now = 100 * hour
        val w = seekWindow(now - 2 * hour, now, reachMs = 2 * hour)
        assertEquals(SeekSpan(now - 2 * hour, now), w)
    }

    @Test fun `marks are the programme starts inside the window`() {
        val span = SeekSpan(0, 4 * hour)
        val list = listOf(
            LiveProgramme(0, hour, "a"),
            LiveProgramme(hour, 3 * hour, "b"),
            LiveProgramme(3 * hour, 5 * hour, "c"),
        )
        assertEquals(listOf(0.25f, 0.75f), programmeMarks(list, span))
    }

    @Test fun `the programmes beside show only once a rewind has left the one it began in`() {
        val list = listOf(LiveProgramme(0, 50, "a"), LiveProgramme(50, 100, "b"), LiveProgramme(120, 150, "c"))
        assertEquals(false, leftProgramme(list, 70, 70))
        assertEquals(false, leftProgramme(list, 70, 50))
        assertEquals(true, leftProgramme(list, 70, 49))
        assertEquals(true, leftProgramme(list, 70, 100))
        assertEquals("nothing known there", true, leftProgramme(list, 110, 110))
    }
}
