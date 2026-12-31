package tv.own.owntv.features.epg

import android.app.Application
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every step of a held key composed a new row and moved the focus into it: the longest work of the guide. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideHeldKeyTest : GuideGridScreen() {
    @Test
    fun `held down nothing is composed and the focus stays`() {
        made = 0
        repeat(HELD) { press(KeyEvent.KEYCODE_DPAD_DOWN, it) }
        assertEquals(HELD, grid.focused)
        assertTrue(grid.hasFocus)
        assertTrue(grid.need.isHeld)
        assertEquals("composed", 0, made)
        letGo(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(false, grid.need.isHeld)
        assertTrue(grid.slots.any { it.row == HELD && it.cursor != NO_CURSOR })
    }

    @Test
    fun `inside a row the keys go through its programmes and a held one opens the menu`() {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(isInside)
        made = 0
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("composed", 0, made)
        assertEquals("120", programmeAt(grid.programmes, grid.cursor)?.title)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_CENTER, 1)
        letGo(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(0L to "60"), menus.map { (ch, p) -> ch to p?.title })
    }

    private companion object {
        const val HELD = 40
    }
}
