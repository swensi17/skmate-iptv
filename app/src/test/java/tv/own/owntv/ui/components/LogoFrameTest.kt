package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoFrameTest {

    private val white = 0xFFFDFDFE.toInt()
    private val blue = 0xFF1040A0.toInt()

    private fun picture(side: Int, back: Int, ink: (x: Int, y: Int) -> Boolean) =
        IntArray(side * side) { if (ink(it % side, it / side)) blue else back }

    @Test
    fun `a picture in a white frame loses the frame`() {
        val crop = whiteFrame(picture(100, white) { x, y -> x in 10..89 && y in 20..79 }, 100, 100)
        assertEquals(LogoCrop(0.1f, 0.2f, 0.9f, 0.8f), crop)
    }

    @Test
    fun `letters keep a little white around them`() {
        // Two thin strokes: the edges of what is drawn are mostly white.
        val strokes = picture(100, white) { x, y -> if (x == 79) y in 30..39 else x in 20..24 && y in 30..69 }
        val crop = whiteFrame(strokes, 100, 100)!!
        assertTrue(crop.left < 0.2f && crop.left > 0.1f)
        assertTrue(crop.bottom > 0.7f && crop.bottom < 0.8f)
    }

    @Test
    fun `a logo with no frame is left alone`() {
        assertNull(whiteFrame(picture(100, white) { x, _ -> x < 50 }, 100, 100)) // to the edge on one side
        assertNull(whiteFrame(picture(100, 0) { x, y -> x in 20..79 && y in 20..79 }, 100, 100)) // transparent round it
        assertNull(whiteFrame(picture(100, white) { _, _ -> false }, 100, 100)) // nothing drawn
        assertNull(whiteFrame(picture(100, white) { x, y -> x in 48..52 && y in 48..52 }, 100, 100)) // a dot
    }
}
