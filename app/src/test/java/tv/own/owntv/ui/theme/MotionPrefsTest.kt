package tv.own.owntv.ui.theme

import android.app.Application
import android.content.Context
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.BuildConfig
import tv.own.owntv.features.live.SHEET_HIDE_MS
import tv.own.owntv.features.live.SHEET_SLIDE_MS
import tv.own.owntv.features.shell.PANEL_ENTER_MS
import tv.own.owntv.features.shell.PANEL_SLIDE_MS
import tv.own.owntv.features.shell.components.RAIL_SLIDE_MS
import tv.own.owntv.ui.stage.FOCUS_BAR_MS
import tv.own.owntv.ui.theme.MotionPrefs.Motion

/** What moves on which device: the light look keeps short ones, only the viewer or the frames end them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MotionPrefsTest {
    @After
    fun back() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.animationsOn = true
        MotionPrefs.onInput()
    }

    @Test
    fun `the light look is short and never still by itself`() {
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
        assertEquals("the full look", 300, MotionPrefs.layerMsOf(Motion.FULL, 300, isHeld = false))
        assertEquals(0, MotionPrefs.layerMsOf(Motion.FULL, 300, isHeld = true))
        assertEquals(0, MotionPrefs.layerMsOf(Motion.NONE, 300, isHeld = false))
    }

    @Test
    fun `in the light look panels slide without a fade and sizes stand still`() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertTrue(MotionPrefs.layerMs(300) > 0)
        assertEquals(0, MotionPrefs.dur(300))
        assertEquals(EnterTransition.None, panelFadeIn(300))
        assertEquals(ExitTransition.None, panelFadeOut(300))
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertNotEquals(EnterTransition.None, panelFadeIn(300))
        assertNotEquals(ExitTransition.None, panelFadeOut(300))
    }

    @Test
    fun `a held key is let go of`() {
        for (look in listOf(DevicePerf.Look.LIGHT, DevicePerf.Look.FULL)) {
            DevicePerf.pick(look)
            MotionPrefs.onInput(isHeld = true)
            assertEquals(0, MotionPrefs.layerMs(300))
            assertEquals(0, MotionPrefs.dur(300))
            MotionPrefs.onInput()
            assertTrue(MotionPrefs.layerMs(300) > 0)
        }
    }

    @Test
    fun `the menu, the categories and the panels take as long as was agreed`() {
        for (ms in listOf(RAIL_SLIDE_MS, SHEET_SLIDE_MS, SHEET_HIDE_MS, PANEL_SLIDE_MS, PANEL_ENTER_MS)) {
            assertTrue("$ms", ms in 120..180)
        }
        assertEquals("the categories go with the menu", RAIL_SLIDE_MS, SHEET_SLIDE_MS)
        assertEquals("and leave with it", RAIL_SLIDE_MS, SHEET_HIDE_MS)
        assertTrue(FOCUS_BAR_MS <= 120)
        assertTrue(ARRIVAL_MS <= 150)
    }

    @Test
    fun `a slow box is remembered until the viewer asks again`() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        val file = context.getSharedPreferences("motion", Context.MODE_PRIVATE)
        fun off(daysAgo: Int) = file.edit().clear().putInt("slow_openings", 3)
            .putLong("off_since", System.currentTimeMillis() - daysAgo * DAY_MS).commit()
        off(daysAgo = 1)
        MotionPrefs.init(context)
        assertTrue(MotionPrefs.throttled)
        assertEquals(0, MotionPrefs.layerMs(300))
        MotionPrefs.toggleAuto()
        assertTrue("the viewer's word is the last", MotionPrefs.layerMs(300) > 0)
        MotionPrefs.toggleAuto()
        assertFalse(MotionPrefs.throttled)
        MotionPrefs.init(context)
        assertFalse("forgotten for good", MotionPrefs.throttled)
        off(daysAgo = 4)
        MotionPrefs.init(context)
        MotionPrefs.startMonitoring()
        MotionPrefs.stopMonitoring()
        assertFalse("tried again some days later", MotionPrefs.throttled)
        assertEquals("one slow opening ends the trial", 2, file.getInt("slow_openings", 0))
        file.edit().clear().putInt("slow_in_version", BuildConfig.VERSION_CODE).commit()
        MotionPrefs.init(context)
        assertFalse("what one busy minute once decided is forgotten", MotionPrefs.throttled)
    }

    private fun motion(isWeak: Boolean, isOn: Boolean = true, isAuto: Boolean = true, isThrottled: Boolean = false) =
        MotionPrefs.motionOf(isOn, isAuto, isThrottled, isWeak)

    private companion object {
        const val DAY_MS = 24 * 3_600_000L
    }
}
