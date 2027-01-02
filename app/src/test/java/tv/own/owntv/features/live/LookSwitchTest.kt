package tv.own.owntv.features.live

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.components.LOOK_GRID
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs

/** The switch of looks stands still: only the bubble under its marks moves. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LookSwitchTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    private var now by mutableStateOf(ChannelsLook.TILES)

    @Before
    @After
    fun usual() {
        DevicePerf.pick(DevicePerf.Look.AUTO)
        MotionPrefs.animationsOn = true
        MotionPrefs.onInput()
        LookPlace.last = null
    }

    @Test
    fun `it is as wide whichever look is chosen, and each look has a name`() {
        screen.setContent { Row { LookTools(now, ChannelsLook.entries, { now = it }, Modifier.testTag(SWITCH)) } }
        val before = screen.onNodeWithTag(SWITCH).getUnclippedBoundsInRoot()
        for (look in ChannelsLook.entries) {
            val name = screen.activity.getString(look.label)
            screen.onNodeWithContentDescription(name).performClick()
            screen.waitForIdle()
            assertEquals(look, now)
            screen.onNodeWithContentDescription(name).assertIsSelected()
            assertEquals(before, screen.onNodeWithTag(SWITCH).getUnclippedBoundsInRoot())
        }
        screen.onNodeWithContentDescription(screen.activity.getString(ChannelsLook.TILES.label)).assertIsNotSelected()
        assertEquals("the next screen starts from here", ChannelsLook.GRID, LookPlace.last)
    }

    @Test
    fun `the bubble goes to the cursor and back to the look in use`() {
        val all = ChannelsLook.entries
        assertEquals(3, bubbleCell(all, cursor = ChannelsLook.GRID, now = ChannelsLook.LIST))
        assertEquals(1, bubbleCell(all, cursor = null, now = ChannelsLook.LIST))
        val narrow = all - ChannelsLook.COLUMNS
        assertEquals("no columns here", 2, bubbleCell(narrow, cursor = ChannelsLook.COLUMNS, now = ChannelsLook.GRID))
    }

    @Test
    fun `it is there at once with the light look and with no motion`() {
        DevicePerf.pick(DevicePerf.Look.FULL)
        assertTrue(bubbleMs() > 0)
        MotionPrefs.animationsOn = false
        assertEquals(0, bubbleMs())
        MotionPrefs.animationsOn = true
        DevicePerf.pick(DevicePerf.Look.LIGHT)
        assertEquals(0, bubbleMs())
    }

    @Test
    fun `the blocks of a mark lie on its grid and apart`() {
        for (look in ChannelsLook.entries) {
            val blocks = look.mark.blocks.toList()
            assertTrue(look.name, blocks.all { it.x >= 0 && it.x + it.width <= LOOK_GRID })
            assertTrue(look.name, blocks.all { it.y >= 0 && it.y + it.height <= LOOK_GRID })
            for ((i, a) in blocks.withIndex()) {
                for (b in blocks.drop(i + 1)) {
                    val isBeside = a.x + a.width < b.x || b.x + b.width < a.x
                    val isOver = a.y + a.height < b.y || b.y + b.height < a.y
                    assertTrue(look.name, isBeside || isOver)
                }
            }
        }
    }

    private companion object {
        const val SWITCH = "switch"
    }
}
