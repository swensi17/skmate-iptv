package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ▲ and ▼ in the channel list: the buttons over it are always one ▲ from the first channel. */
class ListStepTest {

    private fun up(from: Int, cyclic: Boolean = false, held: Boolean = false) =
        listStep(from, 5, up = true, cyclic, held)

    private fun down(from: Int, cyclic: Boolean = false, held: Boolean = false) =
        listStep(from, 5, up = false, cyclic, held)

    @Test
    fun `up on the first channel leads to the buttons, looping or not`() {
        assertEquals(ListStep.Tools, up(0))
        assertEquals(ListStep.Tools, up(0, cyclic = true))
    }

    @Test
    fun `inside the list a press is one channel`() {
        assertEquals(ListStep.Row(1), up(2, cyclic = true))
        assertEquals(ListStep.Row(3), down(2, cyclic = true))
        assertEquals(ListStep.Row(3), down(2, held = true))
    }

    @Test
    fun `down on the last channel goes to the first only in a looping list and not while held`() {
        assertEquals(ListStep.Row(0), down(4, cyclic = true))
        assertEquals(ListStep.Stay, down(4, cyclic = true, held = true))
        assertEquals(ListStep.Stay, down(4))
        assertEquals(ListStep.Stay, listStep(0, 1, up = false, cyclic = true, held = false))
    }

    @Test
    fun `the circle closes from the buttons`() {
        assertEquals(4, overTools(5, cyclic = true, held = false))
        assertNull(overTools(5, cyclic = true, held = true))
        assertNull(overTools(5, cyclic = false, held = false))
        assertNull(overTools(1, cyclic = true, held = false))
    }

    // Ten rows of 90 with a gap of 10 on screen: 0 to 1000.
    private fun scroll(row: Int) = stepScroll(offset = row * 100, size = 90, step = 100f, start = 0, end = 990)

    @Test
    fun `the list stays while a row of room is left past the cursor`() {
        assertEquals(0f, scroll(1))
        assertEquals(0f, scroll(8))
    }

    @Test
    fun `at either edge the list moves one whole row`() {
        assertEquals(100f, scroll(9))
        assertEquals(-100f, scroll(0))
        assertEquals(200f, scroll(10))
    }
}
