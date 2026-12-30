package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ▲ and ▼ in the channel list: a press goes round a looping one, the held ▲ leads to the buttons over it. */
class ListStepTest {

    private fun up(from: Int, cyclic: Boolean = false, held: Boolean = false) =
        listStep(from, 5, up = true, cyclic, held)

    private fun down(from: Int, cyclic: Boolean = false, held: Boolean = false) =
        listStep(from, 5, up = false, cyclic, held)

    @Test
    fun `up on the first channel leads to the buttons, in a looping list to the last one`() {
        assertEquals(ListStep.Tools, up(0))
        assertEquals(ListStep.Tools, up(0, held = true))
        assertEquals(ListStep.Row(4), up(0, cyclic = true))
    }

    @Test
    fun `the held up of a looping list leads to the buttons`() {
        assertEquals(ListStep.Tools, up(0, cyclic = true, held = true))
        assertEquals(ListStep.Tools, listStep(0, 1, up = true, cyclic = true, held = false))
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
}
