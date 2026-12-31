package tv.own.owntv.features.shell

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The side menu opens by ◀, by the app's own word and by nothing else, and a step sideways costs the shell nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MenuVisitsTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var now = LONG_AGO
    private val visits = MenuVisits { now }
    private val menu = FocusRequester()
    private val first = FocusRequester()
    private var onMenu by mutableStateOf(false)
    private var isOpen = false
    private var composed = 0
    private var at = 0

    @Before
    fun setUp() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    /** As the shell does it: the menu at the edge, then what is on the screen. */
    @Suppress("FunctionNaming")
    @Composable
    private fun Shell() {
        LaunchedEffect(onMenu, visits.sent) { visits.onFocus(onMenu) }
        val open = visits.isOpen(onMenu)
        SideEffect {
            composed++
            isOpen = open
        }
        Row(
            Modifier.onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) {
                    if (it.key == Key.DirectionLeft || it.key == Key.DirectionRight) visits.onSideKey()
                    if (onMenu) visits.onKeyInside()
                }
                false
            },
        ) {
            Row(Modifier.focusRequester(menu).onFocusChanged { onMenu = it.isFocused }.size(CELL.dp).focusable()) {}
            repeat(CELLS) { cell ->
                val place = if (cell == 0) Modifier.focusRequester(first) else Modifier
                Row(place.onFocusChanged { if (it.isFocused) at = cell }.size(CELL.dp).focusable()) {}
            }
        }
    }

    private fun open(focus: FocusRequester = first) {
        screen.setContent { Shell() }
        screen.runOnIdle { focus.requestFocus() }
        screen.waitForIdle()
    }

    private fun press(code: Int) {
        now += STEP
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
        }
        screen.waitForIdle()
    }

    private fun later() {
        now += LONG_AGO
        screen.waitForIdle()
    }

    @Test
    fun `forty steps sideways do not compose the shell`() {
        open()
        composed = 0
        repeat(STEPS) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals("the cursor went all the way", STEPS, at)
        repeat(STEPS) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
        assertEquals(0, at)
        assertEquals(0, composed)
    }

    @Test
    fun `left opens the menu and right closes it`() {
        open()
        assertFalse(isOpen)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(isOpen)
        later()
        assertTrue("it stays while focus is there", visits.isOpen(onMenu))
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFalse(isOpen)
        assertEquals(0, at)
    }

    @Test
    fun `focus landing on the menu by itself does not open it`() {
        open(menu)
        assertTrue(onMenu)
        assertFalse(isOpen)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("a key there is the viewer using it", isOpen)
    }

    @Test
    fun `at start the app opens the menu that has focus already`() {
        open(menu)
        screen.runOnIdle { visits.onSent() }
        screen.waitForIdle()
        assertTrue(isOpen)
        later()
        assertTrue(visits.isMeant)
    }

    @Test
    fun `a menu closed by a tap opens again by left`() {
        open()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        screen.runOnIdle { visits.onTappedAway() }
        screen.waitForIdle()
        assertFalse(isOpen)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(isOpen)
    }

    private companion object {
        const val LONG_AGO = 10_000L
        const val STEP = 50L
        const val STEPS = 40
        const val CELLS = 45
        const val CELL = 10
    }
}
