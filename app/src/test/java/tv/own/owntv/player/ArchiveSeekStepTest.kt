package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveSeekStepTest {
    private val day = 24 * 3600

    @Test fun `a tap moves ten seconds and quick taps grow the step`() {
        assertEquals(10, archiveSeekStepSec(0))
        assertEquals(30, archiveSeekStepSec(2))
        assertEquals(60, archiveSeekStepSec(5))
        assertEquals(600, archiveSeekStepSec(100))
        // The setting sets a tap, and a run never steps below it.
        assertEquals(60, archiveSeekStepSec(0, 60))
        assertEquals(60, archiveSeekStepSec(2, 60))
        assertEquals(120, archiveSeekStepSec(10, 60))
    }

    @Test fun `back from live asks for at least the archive minimum`() {
        assertEquals(60, archiveSeekTarget(0, 10, back = true, reachSec = day))
    }

    @Test fun `back stops at the oldest moment of the archive`() {
        assertEquals(day, archiveSeekTarget(day - 5, 600, back = true, reachSec = day))
        assertEquals(day, archiveSeekTarget(day, 600, back = true, reachSec = day))
        // Paused past the archive's depth: back does not jump forward.
        assertEquals(day + 30, archiveSeekTarget(day + 30, 10, back = true, reachSec = day))
    }

    @Test fun `forward never passes live`() {
        assertEquals(0, archiveSeekTarget(0, 10, back = false, reachSec = day))
        assertEquals(0, archiveSeekTarget(90, 600, back = false, reachSec = day))
        // Inside the last minute a step forward goes live.
        assertEquals(0, archiveSeekTarget(65, 10, back = false, reachSec = day))
        assertEquals(120, archiveSeekTarget(130, 10, back = false, reachSec = day))
    }
}
