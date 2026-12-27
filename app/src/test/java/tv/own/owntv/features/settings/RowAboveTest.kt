package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RowAboveTest {

    @Test
    fun `the choices before the one in use are in sight when a list opens`() {
        assertEquals(8, rowAbove(10))
        assertEquals(1, rowAbove(3))
    }

    @Test
    fun `a list whose first choice is in use opens at its top`() {
        assertEquals(0, rowAbove(0))
        assertEquals(0, rowAbove(1))
    }
}
