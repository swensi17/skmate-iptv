package tv.own.owntv.ui.theme

import android.app.Application
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.theme.MotionPrefs.Motion

/** What moves on which device: a weak box keeps the short cheap motions, and only the viewer or the frames end them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MotionPrefsTest {
    @After
    fun back() {
        MotionPrefs.isWeakBox = false
        MotionPrefs.animationsOn = true
    }

    @Test
    fun `a weak box is short and never still by itself`() {
        assertEquals(Motion.SHORT, motion(isWeak = true))
        assertEquals(Motion.FULL, motion(isWeak = false))
    }

    @Test
    fun `dropped frames and the viewer end every motion`() {
        for (isWeak in listOf(true, false)) {
            assertEquals(Motion.NONE, motion(isWeak = isWeak, isThrottled = true))
            assertEquals(Motion.NONE, motion(isWeak = isWeak, isOn = false))
        }
    }

    @Test
    fun `without Auto the viewer has it all`() {
        assertEquals(Motion.FULL, motion(isWeak = true, isThrottled = true, isAuto = false))
    }

    @Test
    fun `short is a tenth of a second or so, and nothing under a held key`() {
        assertTrue(MotionPrefs.layerMsOf(Motion.SHORT, 300, isHeld = false) in 120..150)
        assertEquals("shorter stays", 90, MotionPrefs.layerMsOf(Motion.SHORT, 90, isHeld = false))
        assertEquals(0, MotionPrefs.layerMsOf(Motion.SHORT, 300, isHeld = true))
        assertEquals("a good box", 300, MotionPrefs.layerMsOf(Motion.FULL, 300, isHeld = true))
        assertEquals(0, MotionPrefs.layerMsOf(Motion.NONE, 300, isHeld = false))
    }

    @Test
    fun `on a weak box panels slide without a fade and sizes stand still`() {
        MotionPrefs.isWeakBox = true
        assertTrue(MotionPrefs.layerMs(300) > 0)
        assertEquals(0, MotionPrefs.dur(300))
        assertEquals(EnterTransition.None, panelFadeIn(300))
        assertEquals(ExitTransition.None, panelFadeOut(300))
        MotionPrefs.isWeakBox = false
        assertNotEquals(EnterTransition.None, panelFadeIn(300))
        assertNotEquals(ExitTransition.None, panelFadeOut(300))
    }

    @Test
    fun `a held key is let go of`() {
        MotionPrefs.isWeakBox = true
        MotionPrefs.onInput(isHeld = true)
        assertEquals(0, MotionPrefs.layerMs(300))
        MotionPrefs.onInput()
        assertTrue(MotionPrefs.layerMs(300) > 0)
    }

    private fun motion(isWeak: Boolean, isOn: Boolean = true, isAuto: Boolean = true, isThrottled: Boolean = false) =
        MotionPrefs.motionOf(isOn, isAuto, isThrottled, isWeak)
}
