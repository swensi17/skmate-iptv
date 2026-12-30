package tv.own.owntv.features.settings

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.features.touch.TouchNav
import tv.own.owntv.ui.theme.mpx

/** Settings take the whole screen: one column clear of the side menu, the first row in focus, Back for a mouse. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w1920dp-h1080dp-mdpi")
class SettingsPageTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private fun open(title: String = "Settings") = screen.setContent {
        SettingsSheet(title) { Box(Modifier.fillMaxWidth().height(60.dp).testTag(ROW).focusable()) }
    }

    private fun assertWidth(expected: Int, screenW: Int, wide: Boolean) =
        assertEquals(expected.mpx.value, settingsPageWidth(screenW.mpx, wide).value, 0.01f)

    private fun remoteKey() = TouchNav.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))

    @After
    fun back() = remoteKey()

    @Test
    fun `the column keeps its width and the menu does not reach it`() {
        assertWidth(1040, screenW = 1920, wide = false)
        assertWidth(1664, screenW = 1920, wide = true)
        assertWidth(672, screenW = 800, wide = false)
        assertWidth(0, screenW = 0, wide = true)
        assertTrue(SettingsPageStart > 84.mpx)
    }

    @Test
    fun `the first row has the focus and the docked picture no room`() {
        open()
        screen.mainClock.advanceTimeBy(2_000)
        screen.onNodeWithTag(ROW).assertIsFocused().assertLeftPositionInRootIsEqualTo(SettingsPageStart)
        assertEquals(1920f, TvBoxPanels.sheetWidth.value, 1f)
    }

    @Test
    fun `a mouse has its own Back, the remote never sees it`() {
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
        open()
        val label = screen.activity.getString(R.string.common_back)
        screen.onNodeWithContentDescription(label).assertDoesNotExist()
        screen.runOnUiThread { TouchNav.onCursor(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE) }
        screen.onNodeWithContentDescription(label).performClick()
        assertEquals(1, backs)
        screen.runOnUiThread { remoteKey() }
        screen.onNodeWithContentDescription(label).assertDoesNotExist()
    }

    private companion object {
        const val ROW = "row"
    }
}
