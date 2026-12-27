package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.stage.fittedRow

class OnAirPlaceTest {
    @Test
    fun `as much of the column over the line on air as under it`() {
        // 972: the column under the page's heading at 100%. 108 above the programme, 15 rows of 57 under it.
        val room = 972 - 108
        val row = fittedRow(room, 56, 0)
        assertEquals(57, row)
        assertEquals("seven rows over it, seven under", 7 * row, onAirPlace(room, row))
    }

    @Test
    fun `it stands on a whole row and never over the top`() {
        (0..2000 step 10).forEach { room ->
            val row = fittedRow(room, 56, 0)
            val place = onAirPlace(room, row)
            assertTrue(place >= 0)
            assertEquals("$room", 0, place % row)
        }
    }
}
