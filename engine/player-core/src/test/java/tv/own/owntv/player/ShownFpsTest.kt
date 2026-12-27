package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShownFpsTest {
    /** Looks about a second apart, the box late by [late] ms now and then. */
    private fun run(meter: ShownFps, fps: Float, seconds: Int, start: Long = 1_000L, late: Long = 30L): Long {
        var at = start
        for (i in 0..seconds) {
            at = start + i * 1_000L + if (i % 3 == 1) late else 0L
            meter.add(at, ((at - 1_000L) * fps / 1_000f).toInt() + 1)
        }
        return at
    }

    @Test fun `the nearest standard rate, not the first one near`() {
        assertEquals(25, standardFps(25f))
        assertEquals(24, standardFps(23.976f))
        assertEquals(24, standardFps(24.2f))
        assertEquals(30, standardFps(29.97f))
        assertEquals(50, standardFps(49.6f))
        assertEquals(60, standardFps(59.94f))
        assertNull(standardFps(113f))
        assertNull(standardFps(0f))
    }

    @Test fun `every rate of television is told as it is`() {
        for ((fps, name) in listOf(23.976f to 24, 24f to 24, 25f to 25, 29.97f to 30, 30f to 30, 50f to 50, 59.94f to 60)) {
            val m = ShownFps()
            run(m, fps, 8)
            assertEquals("$fps", name, m.known)
        }
    }

    @Test fun `nothing is told before it is sure`() {
        val m = ShownFps()
        run(m, 25f, 4)
        assertNull(m.known)
    }

    @Test fun `a burst at the start and a stall do not bend it`() {
        val m = ShownFps()
        m.add(1_000L, 0); m.add(2_000L, 90) // what was buffered is decoded at once
        for (i in 1..3) m.add(2_000L + i * 1_000L, 90 + i * 25)
        m.add(6_000L, 165) // stands for a second
        for (i in 1..7) { m.add(6_000L + i * 1_000L, 165 + i * 25); assertEquals(if (i < 6) null else 25, m.known) }
    }

    @Test fun `another channel starts from nothing`() {
        val m = ShownFps()
        run(m, 25f, 8)
        m.reset()
        assertNull(m.known)
        run(m, 50f, 8)
        assertEquals(50, m.known)
    }
}
