package tv.own.owntv.features.kino

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.kino.KinoReader
import tv.own.owntv.core.kino.kinoRows
import tv.own.owntv.features.title.Pointer

/** A step along a row of the hall moves that row alone: the page under it stands still in every frame. */
@OptIn(ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StepAsideTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val place = KinoPlace()

    private fun rest() {
        screen.mainClock.advanceTimeBy(1_000)
        screen.waitForIdle()
    }

    private fun press(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
        }
    }

    private fun at() = screen.runOnIdle { place.list.firstVisibleItemIndex to place.list.firstVisibleItemScrollOffset }

    @Test
    fun `the page does not sway as the cursor goes along a row`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        screen.mainClock.autoAdvance = false
        val hall = KinoReader.hallOf(HallMoveTest.catalogue())
        val rows = kinoRows(hall.films, hall)
        val keys = KinoKeys(place, {}, { _, _ -> }, {}, { _, _ -> })
        val spec = RowOnTop(OVER, Pointer())
        screen.setContent {
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                LazyColumn(
                    Modifier.fillMaxSize(), place.list, PaddingValues(top = 12.dp, bottom = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) { kinoRows(emptyList(), rows, keys, KinoEdges(20.dp, 20.dp)) }
            }
        }
        rest()
        screen.runOnIdle { place.first.requestFocus() }
        rest()
        repeat(2) {
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            rest()
        }
        val stands = at()
        assertTrue("the page has moved: $stands", stands != 0 to 0)
        for (code in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)) {
            val was = place.at
            press(code)
            val seen = List(FRAMES) {
                screen.mainClock.advanceTimeByFrame()
                at()
            }
            assertTrue("the cursor has moved", place.at != was)
            assertEquals("by $code: $seen", listOf(stands), seen.distinct())
        }
    }

    private companion object {
        const val FRAMES = 40

        /** The heading and the room over the first row, in pixels. */
        const val OVER = 84f
    }
}
