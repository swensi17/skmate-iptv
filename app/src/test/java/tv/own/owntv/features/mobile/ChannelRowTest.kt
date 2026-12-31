package tv.own.owntv.features.mobile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.mobile.live.ChannelRowState
import tv.own.owntv.features.mobile.live.MobileChannelRow

/** A channel's row, with marks beside the name and without: it is made of less then, and does the same. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChannelRowTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var channel by mutableStateOf(
        ChannelEntity(id = 1, sourceId = 1, name = "News", streamUrl = "http://tv.invalid/1.ts"),
    )
    private var state by mutableStateOf(
        ChannelRowState(
            XtEpgEntry("Morning", null, 0L, 100L), 50L,
            playing = false, favourite = false, recording = false, number = false,
        ),
    )
    private var opened = 0
    private var menus = 0

    private fun show() {
        screen.setContent { MobileChannelRow(channel, state, { opened++ }, { menus++ }) }
        screen.waitForIdle()
    }

    private fun place(text: String) =
        screen.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun `marks come and go beside the name, which stays where it was`() {
        show()
        val bare = place("News")
        screen.runOnIdle {
            state = state.copy(favourite = true, recording = true)
            channel = channel.copy(catchup = true)
        }
        screen.waitForIdle()
        assertEquals(bare.left, place("News").left, 1f)
        assertEquals(bare.top, place("News").top, 1f)
        screen.runOnIdle {
            state = state.copy(favourite = false, recording = false)
            channel = channel.copy(catchup = false)
        }
        screen.waitForIdle()
        assertEquals(bare, place("News"))
    }

    @Test
    fun `a playlist stands after the programme on its line`() {
        show()
        val alone = place("Morning")
        screen.runOnIdle { state = state.copy(playlist = "Home") }
        screen.waitForIdle()
        assertEquals(alone.left, place("Morning").left, 1f)
        assertTrue(place("Home").left > place("Morning").left)
    }

    @Test
    fun `a tap opens it, a long one and the button bring the menu`() {
        show()
        screen.onNodeWithText("News").performTouchInput { longClick() }
        screen.waitForIdle()
        assertEquals(1, menus)
        val button = screen.onNodeWithContentDescription(screen.activity.getString(R.string.content_key_menu))
        button.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        screen.waitForIdle()
        assertEquals(2, menus)
        assertEquals(0, opened)
        screen.onNodeWithText("News").performClick()
        screen.mainClock.advanceTimeBy(1_000)
        screen.waitForIdle()
        assertEquals(1, opened)
    }
}
