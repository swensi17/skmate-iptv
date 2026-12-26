package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OkOnChannelTest {
    @Test
    fun `chosen, the window comes first and the second OK opens full screen, auto-switch or not`() {
        for (autoSwitch in listOf(true, false)) {
            assertTrue(okShowsInWindow(chosen = true, autoSwitch = autoSwitch, window = true, there = false))
            assertFalse(okShowsInWindow(chosen = true, autoSwitch = autoSwitch, window = true, there = true))
        }
    }

    @Test
    fun `chosen the other way, one OK is enough everywhere`() {
        for (autoSwitch in listOf(true, false)) {
            assertFalse(okShowsInWindow(chosen = false, autoSwitch = autoSwitch, window = true, there = false))
        }
    }

    @Test
    fun `not chosen, it stays as it was`() {
        for (autoSwitch in listOf(true, false)) {
            val inWindow = okShowsInWindow(chosen = null, autoSwitch = autoSwitch, window = true, there = false)
            assertEquals(!autoSwitch, inWindow)
        }
    }

    @Test
    fun `with no window beside the list OK opens full screen`() {
        for (chosen in listOf(true, false, null)) {
            assertFalse(okShowsInWindow(chosen = chosen, autoSwitch = false, window = false, there = false))
        }
    }
}
