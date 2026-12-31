package tv.own.owntv.ui.stage

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.kino.RowOnTop
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx

/** How far a list really is, frame after frame, when the cursor goes on: rows of cards in a list, as on every page. */
@OptIn(ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StepScrollTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val first = FocusRequester()
    private val page = LazyListState()
    private val rows = List(ROWS) { LazyListState() }

    @Before
    fun still() {
        screen.mainClock.autoAdvance = false
        MotionPrefs.onInput()
    }

    @After
    fun back() {
        MotionPrefs.animationsOn = true
        MotionPrefs.onInput()
    }

    private fun open(direction: LayoutDirection = LayoutDirection.Ltr) {
        screen.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalBringIntoViewSpec provides remember { RowOnTop(0f, Pointer()) },
            ) { Stage { Page() } }
        }
        frames(REST)
        screen.leaveTouch()
        screen.runOnIdle { first.requestFocus() }
        frames(REST)
    }

    @Suppress("FunctionNaming")
    @Composable
    private fun Page() = ListColumn(Modifier.fillMaxSize(), page, large = true) {
        items(ROWS) { row ->
            CompositionLocalProvider(LocalBringIntoViewSpec provides rememberAlongRow(0.mpx, 0.mpx)) {
                StepRow(state = rows[row]) {
                    items(CARDS) { i ->
                        val at = if (row + i == 0) Modifier.focusRequester(first) else Modifier
                        Box(at.size(WIDE.mpx, TALL.mpx).clickable {})
                    }
                }
            }
        }
    }

    private fun press(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, code)) }
        }
        screen.waitForIdle()
    }

    private fun frames(many: Int) = repeat(many) {
        screen.mainClock.advanceTimeByFrame()
        screen.waitForIdle()
    }

    private fun LazyListState.at(size: Int) =
        screen.runOnIdle { firstVisibleItemIndex * size + firstVisibleItemScrollOffset }

    private fun along() = rows[0].at(WIDE)

    private fun down() = page.at(TALL)

    /** The cursor on the last card in sight whole: the next one is a step of the row. */
    private fun toEdge() = repeat(SEEN - 1) {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        frames(REST)
        assertEquals("it does not move for a card in sight", 0, along())
    }

    @Test
    fun `a row glides a step and is there in an eighth of a second`() {
        open()
        toEdge()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        frames(3)
        assertTrue("on its way: ${along()}", along() in 1 until STEP - 2)
        frames(IN_TIME - 3)
        near(STEP, along())
        frames(REST)
        assertEquals(STEP, along())
    }

    @Test
    fun `the page goes a row as shortly`() {
        open()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        frames(3)
        assertTrue("on its way: ${down()}", down() in 1 until TALL - 2)
        frames(IN_TIME - 3)
        near(TALL, down())
        frames(REST)
        assertEquals(TALL, down())
    }

    @Test
    fun `a press on the way sends it on from where it is`() {
        open()
        toEdge()
        val seen = mutableListOf(0)
        repeat(2) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            repeat(3) {
                frames(1)
                seen += along()
            }
        }
        repeat(IN_TIME) {
            frames(1)
            seen += along()
        }
        assertEquals("never back", seen.sorted(), seen)
        assertTrue("the second press came on the way: $seen", seen[3] in 1 until STEP)
        near(STEP + WIDE, seen.last())
    }

    @Test
    fun `under a held key nothing glides`() {
        open()
        toEdge()
        MotionPrefs.onInput(isHeld = true)
        atOnce()
    }

    @Test
    fun `without motion nothing glides`() {
        open()
        toEdge()
        MotionPrefs.animationsOn = false
        atOnce()
    }

    private fun atOnce() {
        for (more in 0..2) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            frames(1)
            assertEquals(STEP + more * WIDE, along())
        }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        frames(1)
        assertEquals(TALL, down())
        frames(REST)
        assertEquals("and it stays", TALL, down())
    }

    @Test
    fun `from right to left it goes the other way`() {
        open(LayoutDirection.Rtl)
        repeat(SEEN) {
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            frames(REST)
        }
        assertEquals(STEP, along())
    }

    private fun near(asked: Int, seen: Int) = assertTrue("$seen, not $asked", seen in asked - 3..asked + 3)

    private companion object {
        const val ROWS = 6
        const val CARDS = 20
        const val WIDE = 500
        const val TALL = 400

        /** Three cards stand whole in 1920, and of the fourth 420: a step to it is the 80 that are missing. */
        const val SEEN = 3
        const val STEP = 80
        const val IN_TIME = 9
        const val REST = 40
    }
}
