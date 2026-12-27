package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnAirPlaceTest {
    @Test
    fun `as much of the column over the line on air as under it`() {
        // 972: the television's screen at 100%. 108 above the programme, 56 the line itself.
        assertEquals((972 - 108 - 56) / 2, onAirPlace(972f))
    }

    @Test
    fun `never over the top of a column with no room`() {
        (0..2000 step 10).forEach { assertTrue(onAirPlace(it.toFloat()) >= 0) }
    }
}
