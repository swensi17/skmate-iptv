package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackJobTest {
    private val back = BackJob()
    private var opened = 0
    private var left = 0

    /** One press and release: the app's screen hears it first, then the player while its picture is bare. */
    private fun press(isBack: Boolean = true, bare: Boolean = true, full: Boolean = true, job: Boolean = true) =
        listOf(true, false).map { down ->
            val leaves = back.leaves(isBack, down, full) { left++ }
            leaves || (isBack && bare && full && back.runs(down, { opened++; Unit }.takeIf { job }))
        }.all { it }

    @Test
    fun theFirstBackDoesItsJobAndTheSecondLeaves() {
        assertTrue(press())
        assertEquals(1 to 0, opened to left)
        assertTrue(press(bare = false))
        assertEquals(1 to 1, opened to left)
    }

    @Test
    fun aKeyInBetweenIsNotTwoInARow() {
        press()
        press(isBack = false, bare = false)
        // The list was used: this Back closes it, as in any list.
        assertFalse(press(bare = false))
        assertEquals(0, left)
        press()
        press(bare = false)
        assertEquals(2 to 1, opened to left)
    }

    @Test
    fun withNoJobToDoHereBackStaysAsItWas() {
        assertFalse(press(job = false))
        assertFalse(press(job = false))
        assertEquals(0 to 0, opened to left)
    }

    @Test
    fun outsideTheFullScreenNothingIsTaken() {
        press()
        assertFalse(press(bare = false, full = false))
        assertFalse(press(bare = false))
        assertEquals(0, left)
    }

    @Test
    fun aHoldGivenAJobRunsItOnceAndTakesTheRestOfThePress() {
        assertFalse(back.holds(down = true, first = true, held = false))
        back.runs(down = true) { opened++ }
        back.onHold = { left++ }
        assertTrue(back.holds(down = true, first = false, held = true))
        assertTrue(back.holds(down = true, first = false, held = true))
        assertTrue(back.holds(down = false, first = true, held = false))
        // Neither the job of a short press nor the way out of the player ran with it.
        assertFalse(back.runs(down = false, job = null))
        assertEquals(0 to 1, opened to left)
    }

    @Test
    fun aHoldWithNoJobClosesTheAppAndAJobNeverOutlivesItsPress() {
        assertFalse(back.holds(down = true, first = true, held = false))
        assertFalse(back.holds(down = true, first = false, held = true))
        back.onHold = { left++ }
        assertFalse(back.holds(down = false, first = true, held = false))
        // The next press begins where there is no channel.
        assertFalse(back.holds(down = true, first = true, held = false))
        assertFalse(back.holds(down = true, first = false, held = true))
        assertEquals(0, left)
    }
}
