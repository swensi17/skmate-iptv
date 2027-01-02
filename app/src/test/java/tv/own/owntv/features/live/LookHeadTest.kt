package tv.own.owntv.features.live

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.shell.components.marksClock

/** The switch on the heading's line: beside it nothing is covered, and the remote finds the way there and back. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land")
class LookHeadTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private fun show(title: Dp, clock: Dp) = screen.setContent {
        Box(Modifier.fillMaxSize()) {
            LookHead(
                at = 480.dp,
                modifier = Modifier.fillMaxWidth(),
                looks = { LookTools(ChannelsLook.LIST, ChannelsLook.entries, { }, Modifier.testTag(SWITCH)) },
            ) { Box(Modifier.testTag(TITLE).size(title, 40.dp)) }
            Box(Modifier.align(Alignment.TopEnd).testTag(CLOCK).marksClock().size(clock, 40.dp))
        }
    }

    private fun at(tag: String): DpRect = screen.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    @Test
    fun `it stands at the edge of the column and the longest title ends before it`() {
        show(title = 900.dp, clock = 160.dp)
        assertEquals(480f, at(SWITCH).left.value, 1f)
        assertTrue("the title goes under the switch", at(TITLE).right < at(SWITCH).left)
    }

    @Test
    fun `a wide clock moves it aside instead of covering it`() {
        show(title = 900.dp, clock = 420.dp)
        assertTrue("the switch goes under the clock", at(SWITCH).right < at(CLOCK).left)
        assertTrue("the title goes under the switch", at(TITLE).right < at(SWITCH).left)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the remote comes in on the look in use and leaves where it should`() {
        val went = mutableListOf<String>()
        val entry = FocusRequester()
        val keys = LookKeys(
            entry,
            before = { went += "before" },
            below = { went += "below" },
            above = { went += "above" },
        )
        screen.setContent { LookTools(ChannelsLook.LIST, ChannelsLook.entries, { }, keys = keys) }
        screen.runOnIdle { entry.requestFocus() }
        fun cell(look: ChannelsLook) = screen.onNodeWithContentDescription(screen.activity.getString(look.label))
        cell(ChannelsLook.LIST).assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        cell(ChannelsLook.LIST).assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        cell(ChannelsLook.LIST).performKeyInput { pressKey(Key.DirectionLeft) }
        cell(ChannelsLook.TILES).assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(listOf("below", "above", "before"), went)
        for (look in ChannelsLook.entries) cell(look).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        cell(ChannelsLook.GRID).assertIsFocused()
        assertEquals("nothing is beyond the last look", 3, went.size)
    }

    @Test
    fun `an arrow comes in on the look in use, and down goes on to the channels`() {
        val entry = FocusRequester()
        val above = FocusRequester()
        val channel = FocusRequester()
        lateinit var focus: FocusManager
        val keys = LookKeys(entry, before = { }, below = { }, above = { })
        screen.setContent {
            focus = LocalFocusManager.current
            Column {
                Box(Modifier.size(40.dp).focusRequester(above).focusable())
                val way = Modifier.entersLooks(entry) { channel.requestFocus() }
                LookTools(ChannelsLook.COLUMNS, ChannelsLook.entries, { }, way, keys)
                Box(Modifier.testTag(CHANNEL).size(40.dp).focusRequester(channel).focusable())
            }
        }
        screen.runOnIdle {
            channel.requestFocus()
            focus.moveFocus(FocusDirection.Up)
        }
        screen.onNodeWithContentDescription(screen.activity.getString(ChannelsLook.COLUMNS.label)).assertIsFocused()
        screen.runOnIdle {
            above.requestFocus()
            focus.moveFocus(FocusDirection.Down)
        }
        screen.onNodeWithTag(CHANNEL).assertIsFocused()
    }

    private companion object {
        const val CHANNEL = "channel"
        const val SWITCH = "switch"
        const val TITLE = "title"
        const val CLOCK = "clock"
    }
}
