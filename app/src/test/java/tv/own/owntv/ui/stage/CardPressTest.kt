package tv.own.owntv.ui.stage

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A card that grows under the cursor answers the remote and a finger alike, whichever of the two forms it has. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CardPressTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val told = mutableListOf<String>()
    private val poster = FocusRequester()
    private val surface = FocusRequester()

    private fun open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.setContent {
            Column {
                StagePoster(
                    "Film", { told += "poster" }, 100.dp, 150.dp, Modifier.testTag(POSTER).focusRequester(poster),
                    onLongClick = { told += "poster held" },
                ) {}
                StageSurface(
                    { told += "surface" }, 4.dp, Modifier.testTag(SURFACE).focusRequester(surface).size(100.dp, 50.dp),
                    StageFocus.POSTER, onLongClick = { told += "surface held" },
                ) { Box(Modifier) }
            }
        }
    }

    private fun said() = screen.runOnIdle { told.toList().also { told.clear() } }

    @Test
    fun `the remote presses and holds it`() {
        open()
        for ((card, name) in listOf(poster to POSTER, surface to SURFACE)) {
            screen.runOnIdle { card.requestFocus() }
            screen.waitForIdle()
            key(KeyEvent.ACTION_DOWN)
            key(KeyEvent.ACTION_UP)
            assertEquals(listOf(name), said())
            key(KeyEvent.ACTION_DOWN)
            screen.mainClock.advanceTimeBy(HOLD_MS)
            key(KeyEvent.ACTION_UP)
            assertEquals(listOf("$name held"), said())
        }
    }

    @Test
    fun `a finger presses and holds it`() {
        open()
        for (name in listOf(POSTER, SURFACE)) {
            val card = screen.onNodeWithTag(name)
            card.performTouchInput { click() }
            assertEquals(listOf(name), said())
            card.performTouchInput { longClick() }
            assertEquals(listOf("$name held"), said())
        }
        // The surface takes the cursor when it is touched.
        screen.onNodeWithTag(SURFACE).assertIsFocused()
    }

    private fun key(action: Int) = screen.runOnUiThread {
        screen.activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_CENTER))
    }

    private companion object {
        const val POSTER = "poster"
        const val SURFACE = "surface"
        const val HOLD_MS = 1_500L
    }
}
