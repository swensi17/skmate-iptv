package tv.own.owntv.features.settings

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.features.more.lineOfGroup
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.features.touch.TouchNav
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.mpx

/** Settings take the whole screen: the list, the page beside it, the first row in focus, Back for a mouse and by ◀. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
class SettingsPageTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private fun open(onPick: ((Int) -> Unit)? = null) = screen.setContent {
        CompositionLocalProvider(LocalSettingsColumn provides onPick) {
            SettingsSheet("Page") {
                Box(Modifier.fillMaxWidth().height(60.dp).testTag(ROW).focusable())
                Row {
                    Box(Modifier.size(60.dp).testTag(LEFT).focusable())
                    Box(Modifier.size(60.dp).testTag(RIGHT).focusable())
                }
            }
        }
    }

    private fun countBacks(): () -> Int {
        var backs = 0
        screen.runOnUiThread {
            screen.activity.onBackPressedDispatcher.addCallback(
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        backs++
                    }
                },
            )
        }
        return { backs }
    }

    private fun assertWidth(expected: Int, screenW: Int, wide: Boolean) =
        assertEquals(expected.mpx.value, settingsPageWidth(screenW.mpx, wide).value, 0.01f)

    private fun remoteKey() = TouchNav.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))

    @After
    fun back() {
        remoteKey()
        DevicePerf.pick(DevicePerf.Look.AUTO)
    }

    @Test
    fun `the column keeps its width and the menu does not reach it`() {
        assertWidth(1040, screenW = 1920, wide = false)
        assertWidth(1664, screenW = 1920, wide = true)
        assertWidth(672, screenW = 800, wide = false)
        assertWidth(0, screenW = 0, wide = true)
        assertTrue(SettingsPageStart > 84.mpx)
    }

    @Test
    fun `two columns stand side by side where both fit`() {
        assertEquals(1040.mpx.value, besideWidth(1920.mpx).value, 0.01f)
        assertEquals(712.mpx.value, besideWidth(1536.mpx).value, 0.01f)
        assertTrue(fitsTwoColumns(1536.mpx))
        assertFalse(fitsTwoColumns(1280.mpx))
        assertTrue(BesideStart >= SettingsPageStart + SectionsWidth)
    }

    @Test
    fun `the column beside a page starts where the list was, with the open line in sight`() {
        assertEquals(0 to 0, sectionsFrom(scroll = 0, line = 3, row = 80, window = 880))
        assertEquals(5 to 20, sectionsFrom(scroll = 420, line = 9, row = 80, window = 880))
        // Opened from elsewhere: the line is brought into sight.
        assertEquals(8 to 0, sectionsFrom(scroll = 0, line = 13, row = 80, window = 880))
        assertEquals(0 to 0, sectionsFrom(scroll = 400, line = 1, row = 80, window = 880))
        assertEquals(0 to 0, sectionsFrom(scroll = 100, line = 1, row = 0, window = 880))
    }

    @Test
    fun `a page on its own stands in the middle and has the focus`() {
        open()
        screen.mainClock.advanceTimeBy(SETTLED_MS)
        val middle = (1920.dp - 1040.mpx) / 2
        screen.onNodeWithTag(ROW).assertIsFocused().assertLeftPositionInRootIsEqualTo(middle)
        assertEquals(1920f, TvBoxPanels.sheetWidth.value, 1f)
    }

    @Test
    fun `a page from the list stands beside it, and a click on a section opens it`() {
        var picked = -1
        open { picked = it }
        screen.mainClock.advanceTimeBy(SETTLED_MS)
        screen.onNodeWithTag(ROW).assertIsFocused().assertLeftPositionInRootIsEqualTo(BesideStart)
        screen.onNodeWithText(screen.activity.getString(R.string.settings_design)).performClick()
        assertEquals(DESIGN_LINE, picked)
    }

    @Test
    fun `the light look keeps one column in the middle`() {
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertFalse(showsTwoColumns(1920.mpx))
        open { }
        screen.mainClock.advanceTimeBy(SETTLED_MS)
        val middle = (1920.dp - 1040.mpx) / 2
        screen.onNodeWithTag(ROW).assertIsFocused().assertLeftPositionInRootIsEqualTo(middle)
        screen.onNodeWithText(screen.activity.getString(R.string.settings_design)).assertDoesNotExist()
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertTrue(showsTwoColumns(1920.mpx))
    }

    @Test
    fun `left goes to what stands left on the page, then back`() {
        val backs = countBacks()
        open { }
        screen.mainClock.advanceTimeBy(SETTLED_MS)
        screen.onNodeWithTag(RIGHT).requestFocus()
        screen.onNodeWithTag(RIGHT).performKeyInput { pressKey(Key.DirectionLeft) }
        screen.onNodeWithTag(LEFT).assertIsFocused()
        assertEquals(0, backs())
        screen.onNodeWithTag(LEFT).performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(1, backs())
        screen.onNodeWithTag(LEFT).assertIsFocused()
    }

    @Test
    fun `a mouse has its own Back, the remote never sees it`() {
        val backs = countBacks()
        open()
        val label = screen.activity.getString(R.string.common_back)
        screen.onNodeWithContentDescription(label).assertDoesNotExist()
        screen.runOnUiThread { TouchNav.onCursor(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE) }
        screen.onNodeWithContentDescription(label).performClick()
        assertEquals(1, backs())
        screen.runOnUiThread { remoteKey() }
        screen.onNodeWithContentDescription(label).assertDoesNotExist()
    }

    private companion object {
        const val ROW = "row"
        const val LEFT = "left"
        const val RIGHT = "right"
        const val SETTLED_MS = 2_000L
        val DESIGN_LINE = lineOfGroup(SettingsGroup.DESIGN.ordinal)
    }
}
