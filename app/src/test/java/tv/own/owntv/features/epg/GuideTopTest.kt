package tv.own.owntv.features.epg

import android.app.Application
import android.view.KeyEvent
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On a slow box the steps of a held key come far apart: the large title took each of them for the last one. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideTopTest : GuideGridScreen() {
    private val channels = mutableListOf<Long?>()
    private val programmes = mutableListOf<Long>()

    @Suppress("FunctionNaming")
    @Composable
    override fun Above() = Row {
        val read: suspend (Long) -> Nothing? = { id ->
            programmes += id
            null
        }
        GuideTop(grid, 0L, read, video = { SideEffect { channels += it?.id } }) { }
    }

    private fun pass(ms: Long) {
        screen.mainClock.advanceTimeBy(ms)
        screen.waitForIdle()
    }

    private fun hold(code: Int, steps: Int) {
        press(code)
        pass(SLOW_FRAME)
        channels.clear()
        programmes.clear()
        for (step in 1..steps) {
            press(code, step)
            pass(SLOW_FRAME)
        }
    }

    @Test
    fun `held down the title waits for the channel it stops on`() {
        hold(KeyEvent.KEYCODE_DPAD_DOWN, HELD)
        assertEquals(emptyList<Long?>(), channels)
        letGo(KeyEvent.KEYCODE_DPAD_DOWN)
        pass(SLOW_FRAME)
        assertEquals(HELD + 1L, channels.last())
    }

    @Test
    fun `held along a row the title waits for the programme it stops on`() {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        letGo(KeyEvent.KEYCODE_DPAD_RIGHT)
        hold(KeyEvent.KEYCODE_DPAD_RIGHT, steps = 3)
        assertTrue(grid.need.isHeld)
        assertEquals(emptyList<Long>(), programmes)
        letGo(KeyEvent.KEYCODE_DPAD_RIGHT)
        pass(SLOW_FRAME)
        assertEquals(listOf(4 * HOUR + 1L), programmes)
    }

    @Test
    fun `a release that never came is taken for one`() {
        hold(KeyEvent.KEYCODE_DPAD_DOWN, HELD)
        pass(1_000)
        assertEquals(false, grid.need.isHeld)
        assertEquals(HELD + 1L, channels.last())
    }

    private companion object {
        const val HELD = 10
        const val SLOW_FRAME = 300L
    }
}
