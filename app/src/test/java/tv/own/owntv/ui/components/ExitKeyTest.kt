package tv.own.owntv.ui.components

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitKeyTest {

    @Test
    fun exitIsReadUnderBothItsNames() {
        assertTrue(isExitKey(KeyEvent.KEYCODE_ESCAPE, scanCode = 1))
        assertTrue("Android has no key for it", isExitKey(KeyEvent.KEYCODE_UNKNOWN, scanCode = 174))
    }

    @Test
    fun anyOtherKeyStaysItself() {
        assertFalse(isExitKey(KeyEvent.KEYCODE_UNKNOWN, scanCode = 175))
        assertFalse(isExitKey(KeyEvent.KEYCODE_BACK, scanCode = 158))
        assertFalse("mapped by the box to a key of its own", isExitKey(KeyEvent.KEYCODE_TV, scanCode = 174))
    }
}
