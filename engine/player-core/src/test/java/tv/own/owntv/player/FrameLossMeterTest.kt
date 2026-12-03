package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameLossMeterTest {
    /** Feeds one sample a second at [decodedPerSec] / [lostPerSec] for [seconds]; true if the meter said yes. */
    private fun FrameLossMeter.run(seconds: Int, decodedPerSec: Int, lostPerSec: Int, from: Int = 0): Boolean {
        var said = false
        for (s in from..from + seconds) said = sample(s * decodedPerSec, s * lostPerSec, s * 1_000L) || said
        return said
    }

    @Test fun `smooth channel never moves`() {
        assertFalse(FrameLossMeter().run(seconds = 120, decodedPerSec = 50, lostPerSec = 0))
    }

    @Test fun `tanix slideshow moves after two windows`() {
        // Measured on a Tanix W2: about 35 decoded and 8 lost a second.
        val meter = FrameLossMeter()
        assertFalse(meter.run(seconds = 8, decodedPerSec = 35, lostPerSec = 8))
        assertTrue(meter.run(seconds = 8, decodedPerSec = 35, lostPerSec = 8, from = 8))
    }

    @Test fun `a single bad window is a hiccup`() {
        val meter = FrameLossMeter()
        var decoded = 0; var lost = 0; var said = false
        for (s in 0..40) {
            decoded += 50; if (s in 3..9) lost += 10
            said = meter.sample(decoded, lost, s * 1_000L) || said
        }
        assertFalse(said)
    }

    @Test fun `a few lost pictures are not a slideshow`() {
        assertFalse(FrameLossMeter().run(seconds = 60, decodedPerSec = 50, lostPerSec = 1))
    }

    @Test fun `counters going back start afresh`() {
        val meter = FrameLossMeter()
        assertFalse(meter.run(seconds = 8, decodedPerSec = 35, lostPerSec = 8))
        // A new stream: its counters start from zero again, the bad window before it does not count.
        assertFalse(meter.sample(0, 0, 9_000L))
        assertFalse(meter.sample(35 * 8, 8 * 8, 17_000L))
        assertEquals(Triple(64, 280, 8), meter.lastLoss)
    }

    @Test fun `reset forgets the bad windows`() {
        val meter = FrameLossMeter()
        assertFalse(meter.run(seconds = 8, decodedPerSec = 35, lostPerSec = 8))
        meter.reset()
        assertFalse(meter.run(seconds = 8, decodedPerSec = 35, lostPerSec = 8, from = 20))
    }
}
