package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideRulerTest {

    private val slot = 30 * 60_000L

    /** 200 px to a half hour. */
    private val pxPerMs = 200f / slot

    @Test
    fun `the first label is the half hour the screen starts in`() {
        assertEquals(0, rulerFirstSlot(0, pxPerMs, 0, slot))
        assertEquals(0, rulerFirstSlot(199, pxPerMs, 0, slot))
        assertEquals(2, rulerFirstSlot(450, pxPerMs, 0, slot))
    }

    @Test
    fun `a window that starts between two half hours is counted from its first mark`() {
        val lead = slot / 2
        assertEquals(0, rulerFirstSlot(0, pxPerMs, lead, slot))
        assertEquals(0, rulerFirstSlot(290, pxPerMs, lead, slot))
        assertEquals(1, rulerFirstSlot(310, pxPerMs, lead, slot))
    }

    @Test
    fun `two weeks in, only the hours on screen are asked for`() {
        assertEquals(600, rulerFirstSlot(600 * 200 + 50, pxPerMs, 0, slot))
    }
}
