package tv.own.owntv.player

import org.junit.Assert.assertEquals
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

    @Test fun `the time the last channel takes to stop is not the new one's`() {
        assertEquals(0L, LivePreviewEngine.openingFor(now = 6_000, openedAt = 0, startedAt = -9_000, stopping = true))
        assertEquals(1_000L, LivePreviewEngine.openingFor(now = 7_000, openedAt = 0, startedAt = 6_000, stopping = false))
    }

    @Test fun `a channel that never got to start is still given up on`() {
        assertEquals(11_000L, LivePreviewEngine.openingFor(now = 11_000, openedAt = 0, startedAt = -9_000, stopping = false))
    }
}
