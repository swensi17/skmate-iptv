package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowMarkTest {
    private fun playing(height: Float, font: Float = 1f, tag: Boolean = true) =
        RowMark.of(height, RowMark.PLAYING, (height - RowMark.PLAYING) / 2, tag, font)

    private fun watched(height: Float, font: Float = 1f) =
        RowMark.of(height, RowMark.WATCHED, height - RowMark.WATCHED - RowMark.WATCHED_FOOT, tag = true, font = font)

    /** From a row of the lowest height up to a tall one: ten, twelve and fifteen channels on screen are among them. */
    @Test
    fun `a mark never lies over the archive tag nor past the row`() {
        for (height in 30..140) {
            for (font in listOf(1f, 1.2f, 1.4f, 2f)) {
                listOf(playing(height.toFloat(), font), watched(height.toFloat(), font)).forEach { mark ->
                    val clear = mark.beside || mark.top >= RowMark.tagHeight(font)
                    assertTrue("$height at $font: $mark", clear && mark.top >= 0f && mark.top + mark.size <= height)
                }
            }
        }
    }

    @Test
    fun `without a tag and on a tall row the mark stays in the middle`() {
        assertEquals(RowMark(14f, RowMark.PLAYING, beside = false), playing(58f, tag = false))
        assertEquals(RowMark(45f, RowMark.PLAYING, beside = false), playing(120f))
    }

    @Test
    fun `only a mark before the tag takes room from the name`() {
        assertEquals(0, playing(58f).nameRoom)
        assertTrue(playing(36f).nameRoom >= playing(36f).size)
    }
}
