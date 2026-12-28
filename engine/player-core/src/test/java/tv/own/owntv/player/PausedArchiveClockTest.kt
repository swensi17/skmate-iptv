package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PausedArchiveClockTest {
    private var now = 1_000L
    private val clock = PausedArchiveClock { now }

    private fun pauseFor(ms: Long) {
        clock.onPause()
        now += ms
        clock.onPlay()
    }

    @Test fun `a fall to the start after a pause is told once`() {
        pauseFor(300_000L)
        now += 20_000L
        assertTrue(clock.startedOver(from = 1_500_000L, to = 200L))
        assertFalse(clock.startedOver(from = 1_500_000L, to = 200L))
    }

    @Test fun `playing on is no fall`() {
        pauseFor(300_000L)
        assertFalse(clock.startedOver(from = 1_500_000L, to = 1_500_250L))
        assertFalse(clock.startedOver(from = 1_500_000L, to = 1_499_000L))
    }

    @Test fun `a step back in the middle of the recording is no start over`() {
        pauseFor(300_000L)
        assertFalse(clock.startedOver(from = 1_500_000L, to = 1_200_000L))
    }

    @Test fun `a clock that begins anew without a pause is left alone`() {
        clock.onPlay()
        assertFalse(clock.startedOver(from = 1_500_000L, to = 0L))
    }

    @Test fun `long after the pause nothing is watched any more`() {
        pauseFor(300_000L)
        now += PausedArchiveClock.WATCHED_MS
        assertFalse(clock.startedOver(from = 1_500_000L, to = 0L))
    }

    @Test fun `another stream forgets the pause`() {
        clock.onPause()
        clock.reset()
        clock.onPlay()
        assertFalse(clock.startedOver(from = 1_500_000L, to = 0L))
    }
}
