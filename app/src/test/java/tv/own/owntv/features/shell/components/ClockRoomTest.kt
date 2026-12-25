package tv.own.owntv.features.shell.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockRoomTest {
    private val line = Rect(750f, 100f, 1850f, 140f)

    @Test
    fun `a line under the clock keeps its whole width`() {
        assertEquals(0f, clockOverlap(line, Rect(1500f, 34f, 1856f, 90f), rtl = false, gap = 24f))
        assertEquals(0f, clockOverlap(line, Rect.Zero, rtl = false, gap = 24f))
    }

    @Test
    fun `a large font brings the clock down and the line ends before it`() {
        assertEquals(624f, clockOverlap(line, Rect(1250f, 34f, 1856f, 130f), rtl = false, gap = 24f))
    }

    @Test
    fun `right to left the clock stands at the left`() {
        val mirrored = Rect(50f, 100f, 1150f, 140f)
        assertEquals(374f, clockOverlap(mirrored, Rect(40f, 34f, 400f, 130f), rtl = true, gap = 24f))
    }
}
