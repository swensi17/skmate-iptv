package tv.own.owntv.features.touch

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchNavTest {
    @Test fun `only a finger on a touch panel counts`() {
        assertTrue(isFinger(InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_FINGER))
        assertFalse(isFinger(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE))
        assertFalse(isFinger(InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_MOUSE))
        assertFalse(isFinger(InputDevice.SOURCE_TOUCHPAD, MotionEvent.TOOL_TYPE_FINGER))
    }

    @Test fun `a mouse and an air remote are the cursor, a finger is not`() {
        assertTrue(isCursor(InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_UNKNOWN))
        assertTrue(isCursor(InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_MOUSE))
        assertFalse(isCursor(InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_FINGER))
        assertFalse(isCursor(InputDevice.SOURCE_DPAD, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    @Test fun `a key of the remote puts the buttons away`() {
        assertTrue(isRemote(KeyEvent.KEYCODE_DPAD_DOWN, 0))
        assertTrue(isRemote(KeyEvent.KEYCODE_BACK, 0))
    }

    @Test fun `the wheel, the screen's own back and its keyboard do not`() {
        assertFalse(isRemote(KeyEvent.KEYCODE_VOLUME_UP, 0))
        assertFalse(isRemote(KeyEvent.KEYCODE_MEDIA_NEXT, 0))
        assertFalse(isRemote(KeyEvent.KEYCODE_BACK, KeyEvent.FLAG_VIRTUAL_HARD_KEY))
        assertFalse(isRemote(KeyEvent.KEYCODE_ENTER, KeyEvent.FLAG_SOFT_KEYBOARD))
    }
}
