package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.stage.rowHeightFor
import tv.own.owntv.ui.theme.ChannelViewPrefs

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

    /** The heights the list really gives its rows, for every zoom, font and number of channels the settings offer. */
    @Test
    fun `at every zoom and number of channels the mark stays inside its row`() {
        val heights = (UiZoom.MIN..UiZoom.MAX step UiZoom.STEP).flatMap(::rowsAt)
        assertTrue("the lowest row is among them", heights.min() == MIN_ROW_HEIGHT)
        heights.toSet().forEach(::marksStayInside)
    }

    /** Every row height at this [zoom]: what stands over and under the list takes more or less by the layout. */
    private fun rowsAt(zoom: Int): List<Int> = (0..300 step 10).flatMap { taken ->
        ChannelViewPrefs.rowChoices.filter { it > 0 }.map { rows ->
            rowHeightFor(rows, SCREEN_AT_100 * 100 / zoom - taken, ROW_GAP).coerceAtLeast(MIN_ROW_HEIGHT)
        }
    }

    private fun marksStayInside(row: Int) = listOf(1f, 1.2f, 1.5f, 2f).forEach { font ->
        listOf(true to true, true to false, false to true, false to false).forEach { (playing, tag) ->
            val mark = RowMark.of(row.toFloat(), playing, tag, font)
            val inside = mark.top >= 0f && mark.size > 0f && mark.top + mark.size <= row
            assertTrue("row $row, playing $playing, tag $tag, font $font: $mark", inside)
        }
    }

    @Test
    fun `only a mark before the tag takes room from the name`() {
        assertEquals(0, playing(58f).nameRoom)
        assertTrue(playing(36f).nameRoom >= playing(36f).size)
    }

    private companion object {
        /** 1080 lines at density 2 and 1.8 pixels to a design one. */
        const val SCREEN_AT_100 = 972
        const val ROW_GAP = 8
    }
}
