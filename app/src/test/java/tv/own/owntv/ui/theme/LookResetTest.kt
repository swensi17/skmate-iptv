package tv.own.owntv.ui.theme

import android.app.Application
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.uispec.UiSpecStore

/** Two crashes in a row right after the start: the usual look, with the old choices kept beside. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LookResetTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = SettingsRepository(context, LocaleStore.from(context))
    private val layout = UiSpecStore(context)
    private val kept get() = file(LookReset.KEPT).all

    @After
    fun back() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
    }

    @Test
    fun `every small file of the look goes back and is kept`() {
        val chosen = listOf(
            Triple(DevicePerf.FILE, DevicePerf.KEY_LOOK, "LIGHT"),
            Triple(MotionPrefs.FILE, "speed", 2),
            Triple(MotionPrefs.FILE, "auto", false),
            Triple(MotionPrefs.FILE, "phone_PAGES", false),
            Triple(ChannelViewPrefs.FILE, "mode", ChannelViewPrefs.TILES),
            Triple(ChannelViewPrefs.FILE, "rows", 20),
            Triple(ChannelViewPrefs.FILE, "programme_first", true),
        )
        for ((file, key, value) in chosen) {
            put(file, key, value)
            crash(times = 2)
            assertTrue(key, reset())
            assertFalse(key, file(file).contains(key))
            assertEquals(key, value, kept["$file/$key"])
        }
    }

    @Test
    fun `the light look goes back at once`() {
        DevicePerf.init(context)
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        crash(times = 2)
        assertTrue(reset())
        assertEquals(DevicePerf.Look.AUTO, DevicePerf.look)
    }

    @Test
    fun `the settings go back and are kept, the box's own memory and the rest stay`() = runBlocking {
        settings.setFocusHighlightWidth(1)
        settings.setCustomAccent("#52DBC8")
        settings.setAnimationLevel(AnimationLevel.OFF)
        settings.setPlayerClock(true)
        put(MotionPrefs.FILE, "slow_openings", 2)
        crash(times = 2)
        assertTrue(reset())
        assertEquals(2, settings.focusHighlightWidth.first())
        assertEquals("", settings.customAccent.first())
        assertEquals(AnimationLevel.FULL, settings.animationLevel.first())
        assertEquals(1, kept["settings/focus_highlight_width"])
        assertEquals("#52DBC8", kept["settings/accent_custom"])
        assertEquals("OFF", kept["settings/animation_level"])
        assertTrue(file(MotionPrefs.FILE).contains("slow_openings"))
        assertTrue(settings.playerClock.first())

        crash(times = 2)
        assertFalse("the usual look: nothing to tell", reset())
        assertEquals("what was kept stays", 1, kept["settings/focus_highlight_width"])
    }

    @Test
    fun `one crash changes nothing`() {
        put(ChannelViewPrefs.FILE, "mode", ChannelViewPrefs.TILES)
        crash(times = 1)
        assertFalse(reset())
        assertTrue(file(ChannelViewPrefs.FILE).contains("mode"))
    }

    private fun reset() = LookReset.afterCrashes(context, settings, layout)

    private fun crash(times: Int) = repeat(times) { EarlyCrashes.add(File(context.noBackupFilesDir, "early-crashes")) }

    private fun file(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun put(file: String, key: String, value: Any) {
        val edit = file(file).edit()
        when (value) {
            is Int -> edit.putInt(key, value)
            is Boolean -> edit.putBoolean(key, value)
            else -> edit.putString(key, value.toString())
        }
        edit.commit()
    }
}
