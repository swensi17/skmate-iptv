package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class RowPartsTest {
    @Test
    fun `a wide row keeps everything`() {
        assertEquals(RowParts(), RowParts.of(name = 400f, number = 68f, font = 1f))
    }

    /** The list beside the categories at the font 130 percent: a dot was left of every name. */
    @Test
    fun `the number goes before the name does`() {
        assertEquals(RowParts(number = false), RowParts.of(name = 40f, number = 83f, font = 1.3f))
    }

    @Test
    fun `at the largest font the logo goes too`() {
        assertEquals(
            RowParts(number = false, logo = false),
            RowParts.of(name = 20f, number = 118f, font = 2f),
        )
    }
}
