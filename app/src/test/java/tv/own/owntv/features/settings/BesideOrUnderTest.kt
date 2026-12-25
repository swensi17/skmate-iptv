package tv.own.owntv.features.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BesideOrUnderTest {
    /** "Built-in speakers · 0 ms" in Malayalam took two thirds of the row and left the text one syllable a line. */
    @Test
    fun `a wide value goes under its text`() {
        assertTrue(goesUnder(value = 590, row = 710))
    }

    @Test
    fun `a switch and a percentage stay at the end of the line`() {
        assertFalse(goesUnder(value = 56, row = 710))
        assertFalse(goesUnder(value = 160, row = 710))
    }
}
