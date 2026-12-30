package tv.own.owntv.features.title

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A page scrolls to what a key goes to, never from under the pointer. */
class TitlePointerTest {
    private val pointer = Pointer()
    private val sight = StillUnderPointer(pointer)

    private fun belowTheScreen() = sight.calculateScrollDistance(offset = 900f, size = 200f, containerSize = 1_000f)

    @Test
    fun `a key scrolls the page to what it goes to`() {
        assertTrue(belowTheScreen() > 0f)
    }

    @Test
    fun `under a pointer the page stays`() {
        pointer.isOn = true
        assertEquals(0f, belowTheScreen(), 0f)
        pointer.isOn = false
        assertTrue(belowTheScreen() > 0f)
    }
}
