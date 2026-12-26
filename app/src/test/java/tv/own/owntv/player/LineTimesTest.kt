package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.shell.components.LineTimes
import tv.own.owntv.features.shell.components.lineTimes
import tv.own.owntv.features.shell.components.timesAtEnds

/** The ends of the player's line: gone by on the left, to go on the right. */
class LineTimesTest {
    private val minute = 60_000L

    @Test
    fun `gone by on the left and to go on the right`() {
        assertEquals(LineTimes("12:40", "\u221217:20"), lineTimes(12 * minute + 40_000, 30 * minute))
    }

    @Test
    fun `an hour and more shows its hours`() {
        assertEquals(LineTimes("1:05:00", "\u221247:03"), lineTimes(65 * minute, 112 * minute + 3_000))
    }

    @Test
    fun `parts of a second never make the two ends disagree`() {
        assertEquals(LineTimes("0:01", "\u22120:09"), lineTimes(1_999, 10_000))
    }

    @Test
    fun `a programme that runs over stays at its end`() {
        assertEquals(LineTimes("30:00", "\u22120:00"), lineTimes(31 * minute, 30 * minute))
        assertEquals(LineTimes("0:00", "\u221230:00"), lineTimes(-5_000, 30 * minute))
    }

    @Test
    fun `an unknown length shows no times`() {
        assertNull(lineTimes(5_000, 0))
    }

    @Test
    fun `a line of several hours leaves the programme's times to the row under it`() {
        // 23 minutes into a programme of 40, six minutes behind live: the dot stands near the end of three hours.
        val start = 100 * minute
        val watching = start + 23 * minute
        val span = seekWindow(watching, now = watching + 6 * minute, reachMs = 72 * 60 * minute)
        assertTrue(fracIn(watching, span) > 0.9f)
        assertFalse(timesAtEnds(span, start, start + 40 * minute))
    }

    @Test
    fun `a line that is the programme has its times at the ends`() {
        assertTrue(timesAtEnds(null, 0, 40 * minute))
        assertTrue(timesAtEnds(SeekSpan(0, 40 * minute), 0, 40 * minute))
    }
}
