package tv.own.owntv.features.live

import android.view.KeyEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeysAheadTest {
    private var time = 1_000L
    private val keys = KeysAhead { time }
    private val seen = mutableListOf<String>()

    private fun press(code: Int, name: String): Boolean {
        val isHeld = keys.takes(code, isDown = true, isRepeat = false) { seen += "$name down" }
        keys.takes(code, isDown = false, isRepeat = false) { seen += "$name up" }
        return isHeld
    }

    @Test
    fun `presses made before the cursor is on a channel reach it in order`() = runBlocking {
        keys.expect()
        assertTrue(press(KeyEvent.KEYCODE_DPAD_DOWN, "down"))
        assertTrue(press(KeyEvent.KEYCODE_DPAD_CENTER, "ok"))
        assertEquals(emptyList<String>(), seen)
        keys.landed { }
        assertEquals(listOf("down down", "down up", "ok down", "ok up"), seen)
        assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN, "down"))
    }

    @Test
    fun `a press made while the earlier ones are handed on goes after them`() = runBlocking {
        keys.expect()
        press(KeyEvent.KEYCODE_DPAD_DOWN, "first")
        var isSecondMade = false
        keys.landed {
            if (!isSecondMade) {
                isSecondMade = true
                assertTrue(press(KeyEvent.KEYCODE_DPAD_UP, "second"))
            }
        }
        assertEquals(listOf("first down", "first up", "second down", "second up"), seen)
    }

    @Test
    fun `the key that picked the look is let go as usual`() {
        keys.expect()
        assertFalse(keys.takes(KeyEvent.KEYCODE_DPAD_CENTER, isDown = false, isRepeat = false) { })
    }

    @Test
    fun `Back is never kept and ends the waiting`() = runBlocking {
        keys.expect()
        press(KeyEvent.KEYCODE_DPAD_DOWN, "down")
        assertFalse(press(KeyEvent.KEYCODE_BACK, "back"))
        assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN, "down"))
        keys.landed { }
        assertEquals(emptyList<String>(), seen)
    }

    @Test
    fun `a list with nothing to land on gives the remote back`() = runBlocking {
        keys.expect()
        press(KeyEvent.KEYCODE_DPAD_DOWN, "down")
        time += 2_001
        assertFalse(press(KeyEvent.KEYCODE_DPAD_DOWN, "down"))
        keys.landed { }
        assertEquals(emptyList<String>(), seen)
    }
}
