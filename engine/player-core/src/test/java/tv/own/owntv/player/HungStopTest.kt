package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HungStopTest {
    @Test fun `a slow stop that still ends is waited for`() {
        assertFalse(LivePreviewEngine.stopHangs(busyForMs = 0, started = false))
        assertFalse(LivePreviewEngine.stopHangs(busyForMs = 6_336, started = false))
    }

    @Test fun `a stop that does not end hands the channel to a new player`() {
        assertTrue(LivePreviewEngine.stopHangs(busyForMs = 7_000, started = false))
        assertTrue(LivePreviewEngine.stopHangs(busyForMs = 27_610, started = false))
    }

    @Test fun `a channel already started is left alone`() {
        assertFalse(LivePreviewEngine.stopHangs(busyForMs = 27_610, started = true))
    }
}
