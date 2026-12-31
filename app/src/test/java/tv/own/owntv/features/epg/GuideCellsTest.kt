package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class GuideCellsTest {
    private fun cells(vararg on: Pair<Int, Int>) =
        GuideCells(on.map { (from, to) -> programme(from, to) }, windowStart = 0L, windowEnd = 600 * MINUTE)

    private fun GuideCells.minutes() = (0 until size).map { start(it) / MINUTE to stop(it) / MINUTE }

    @Test
    fun `two programmes at one time stand one after the other and a hidden one is left out`() {
        val cells = cells(0 to 60, 30 to 90, 40 to 80, 90 to 120)
        assertEquals(listOf(0L to 60L, 60L to 90L, 90L to 120L), cells.minutes())
        assertEquals("90", cells.programme(2).title)
    }

    @Test
    fun `what lies outside the window is cut by it`() {
        assertEquals(listOf(0L to 30L, 570L to 600L), cells(-60 to 30, 570 to 700, 700 to 720).minutes())
    }

    @Test
    fun `the first tile in view is found without going through all of them`() {
        val cells = cells(0 to 60, 60 to 90, 120 to 180)
        for ((time, first) in listOf(0 to 0, 59 to 0, 60 to 1, 95 to 2, 180 to 3)) {
            assertEquals("at $time", first, cells.firstEndingAfter(time * MINUTE))
        }
    }

    @Test
    fun `a stretch with nothing on is known from end to end`() {
        val cells = cells(0 to 60, 120 to 180)
        assertNull(cells.gapAt(30 * MINUTE, 0L, 600 * MINUTE))
        assertEquals(60 * MINUTE..120 * MINUTE, cells.gapAt(90 * MINUTE, 0L, 600 * MINUTE))
        assertEquals(180 * MINUTE..600 * MINUTE, cells.gapAt(200 * MINUTE, 0L, 600 * MINUTE))
    }

    @Test
    fun `the cursor goes from programme to programme and by half an hour across a gap`() {
        val row = listOf(programme(0, 60), programme(60, 90), programme(100, 130), programme(300, 330))
        fun step(from: Int, dir: Int) = cursorStep(row, from * MINUTE, dir, 0L, 600 * MINUTE) / MINUTE
        assertEquals(listOf(60L, 100L, 130L, 160L), listOf(step(30, 1), step(70, 1), step(110, 1), step(130, 1)))
        assertEquals(listOf(270L, 60L, 0L), listOf(step(310, -1), step(105, -1), step(70, -1)))
    }

    /** An equal new list was compared with the old one channel by channel at every step. */
    @Test
    fun `a list read again with nothing new in it stays the same one`() {
        val old = List(20) { channel(it.toLong()) }
        assertSame(old, List(20) { channel(it.toLong()) }.orSame(old))
        assertEquals(19, old.drop(1).orSame(old).size)
    }
}
