package tv.own.owntv.features.mobile

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.hapticFor

class MobileHapticsTest {
    @Test
    fun `an old phone is asked only for effects it knows`() {
        // Everything Android 7 has ends at CONTEXT_CLICK.
        MobileHaptics.entries.forEach {
            assertTrue(it.name, hapticFor(it, 24) <= HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    @Test
    fun `a new phone gets the effects made for the purpose`() {
        assertEquals(HapticFeedbackConstants.REJECT, hapticFor(MobileHaptics.FAIL, 34))
        assertEquals(HapticFeedbackConstants.CONFIRM, hapticFor(MobileHaptics.DONE, 30))
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, hapticFor(MobileHaptics.ON, 34))
    }
}
