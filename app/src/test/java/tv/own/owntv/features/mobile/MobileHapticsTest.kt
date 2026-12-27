package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.TouchForce
import tv.own.owntv.features.mobile.kit.pulseFor

class MobileHapticsTest {
    private fun length(touch: MobileHaptics, force: TouchForce, fine: Boolean) =
        pulseFor(touch, force, fine)!!.timings.sum()

    @Test fun `off is silent and every other force is not`() {
        MobileHaptics.entries.forEach { touch ->
            assertNull(pulseFor(touch, TouchForce.OFF, fine = true))
            (TouchForce.entries - TouchForce.OFF).forEach { force ->
                val pulse = pulseFor(touch, force, fine = true)!!
                assertEquals(pulse.timings.size, pulse.amplitudes.size)
                assertTrue(pulse.amplitudes.all { it in 0..255 })
            }
        }
    }

    @Test fun `a stronger answer is longer and harder`() {
        MobileHaptics.entries.forEach { touch ->
            assertTrue(length(touch, TouchForce.LIGHT, true) < length(touch, TouchForce.MEDIUM, true))
            assertTrue(length(touch, TouchForce.MEDIUM, true) < length(touch, TouchForce.STRONG, true))
        }
    }

    @Test fun `a simple motor turns longer`() {
        val touch = MobileHaptics.TICK
        assertTrue(length(touch, TouchForce.LIGHT, false) > length(touch, TouchForce.LIGHT, true))
    }
}
