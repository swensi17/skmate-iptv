package tv.own.owntv.features.touch

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** From a finger to the remote: Back works at the first press, the arrows take over at once. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TouchNavBackTest {
    private fun touch(action: Int) {
        val event = MotionEvent.obtain(0, 0, action, 0f, 0f, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        TouchNav.takes(event)
        event.recycle()
    }

    private fun tap() {
        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_UP)
        assertTrue(TouchNav.finger)
    }

    private fun key(action: Int, code: Int) = TouchNav.onKey(KeyEvent(action, code))

    @After
    fun remote() = key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)

    @Test
    fun `the finger stays until Back is let go`() {
        tap()
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        assertTrue(TouchNav.finger)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        assertFalse(TouchNav.finger)
        assertFalse(TouchNav.buttons)
    }

    @Test
    fun `an arrow takes over at the press`() {
        tap()
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFalse(TouchNav.finger)
    }
}
