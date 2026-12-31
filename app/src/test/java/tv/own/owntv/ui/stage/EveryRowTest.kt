package tv.own.owntv.ui.stage

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.player.TvBoxRecent
import tv.own.owntv.player.TvBoxRecentRow
import tv.own.owntv.ui.theme.MotionPrefs

/** Every row the remote goes along has the one short step, the player's too. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class EveryRowTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()
    private val first = FocusRequester()

    @Before
    fun still() {
        screen.mainClock.autoAdvance = false
        MotionPrefs.onInput()
    }

    private fun frames(many: Int) = repeat(many) {
        screen.mainClock.advanceTimeByFrame()
        screen.waitForIdle()
    }

    private fun right() {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            screen.runOnUiThread { screen.activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_RIGHT)) }
        }
        screen.waitForIdle()
    }

    /** Where the card the row begins with is, though it may be out of sight. */
    private fun at(name: String) =
        screen.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot().left.value

    private fun held() = screen.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().map { it.id }

    @Test
    fun `the row of the player is there in an eighth of a second`() {
        val recents = List(CARDS) { TvBoxRecent(it.toLong(), "К$it", null, null, 0, 0) {} }
        screen.setContent { Stage { TvBoxRecentRow(recents, first, onFocusIn = {}, onPick = {}) } }
        frames(REST)
        screen.leaveTouch()
        screen.runOnIdle { first.requestFocus() }
        frames(REST)
        repeat(SEEN) {
            val was = held()
            right()
            frames(REST)
            assertNotEquals("the cursor is on the next card", was, held())
        }
        val before = at(MIDDLE)
        right()
        frames(3)
        val onTheWay = at(MIDDLE)
        frames(IN_TIME - 3)
        val there = at(MIDDLE)
        frames(REST)
        assertNotEquals("it goes on", before, there, NEAR)
        assertNotEquals("by a glide", there, onTheWay, NEAR)
        assertEquals("and is there", at(MIDDLE), there, NEAR)
    }

    @Test
    fun `no page for the remote has a row of its own way`() {
        val main = File("src/main/java/tv/own/owntv")
        val own = main.walkTopDown().filter { it.extension == "kt" && "LazyRow(" in it.readText() }
            .map { it.relativeTo(main).invariantSeparatorsPath }.filterNot { it in Known }.toList()
        assertEquals(emptyList<String>(), own)
    }

    private companion object {
        const val CARDS = 20
        const val SEEN = 11
        const val MIDDLE = "К9"
        const val IN_TIME = 9
        const val REST = 60

        /** What is left of a step of 110 after its time cannot be seen: a thirtieth, and it goes on slowing down. */
        const val NEAR = 4f

        /** The step itself, the phone's rows, the path over the files and the pages a server draws. */
        val Known = setOf(
            "ui/stage/StepScroll.kt", "features/mobile/kit/MobileChips.kt", "features/mobile/kit/WholeRows.kt",
            "ui/components/FileExplorer.kt", "features/sdui/SduiRenderer.kt",
        )
    }
}
