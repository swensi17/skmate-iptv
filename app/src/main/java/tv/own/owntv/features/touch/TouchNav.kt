package tv.own.owntv.features.touch

import android.app.Activity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import tv.own.owntv.device.Device

/** What the shell does for the finger: the same things a remote reaches with its arrows. */
internal class TouchActions(
    val menu: () -> Unit,
    val settings: () -> Unit,
    /** A swipe towards the start: whatever stands open at that side goes away. */
    val closeSide: () -> Unit,
)

/**
 * The TV interface under a finger (a car's head unit, a touch screen on a wall). It is built for the arrows: the menu,
 * the groups and Back have nothing on the screen to press. From the first touch until the next key of a remote there
 * are buttons for them ([TouchNavFrame]); without a touch nothing of this is ever seen.
 */
internal object TouchNav {
    /** The last thing used was a finger. */
    var finger by mutableStateOf(false)
        private set

    /** The last thing used was a mouse, or an air remote's arrow. */
    var cursor by mutableStateOf(false)
        private set

    /** The buttons stand beside the screen. They come once the first touch is over, not to move the screen under it. */
    var buttons by mutableStateOf(false)
        private set

    /** Counts touches, so the buttons over a film can go away a while after the last one. */
    var touches by mutableIntStateOf(0)
        private set

    var actions: TouchActions? = null

    /** Opens the groups beside the channel list; null while there is no such list on the screen. */
    var openGroups: (() -> Unit)? = null

    /** The gesture that brought up the question: nothing under it gets it. */
    private var asking = false

    /** Sees every touch before the screen does; true when the screen is not to get it. */
    fun takes(event: MotionEvent): Boolean {
        onCursor(event.source, event.getToolType(0))
        if (Device.mobile || !isFinger(event.source, event.getToolType(0))) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            cursor = false
            asking = Device.asksForTouch
            finger = true
            touches++
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            buttons = true
            if (asking) Device.ask()
        }
        return asking
    }

    /** Sees the arrow move over the screen, and its clicks. */
    fun onCursor(source: Int, tool: Int) {
        if (isCursor(source, tool)) cursor = true
    }

    fun onKey(event: KeyEvent) {
        if (!isRemote(event.keyCode, event.flags)) return
        cursor = false
        // Back does its job when it is let go. Taken away at the press, the finger took the focus with it, and the
        // release found nobody to answer it.
        val isPressed = event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN
        if (!finger || isPressed) return
        finger = false
        buttons = false
    }

    /** Back as the remote sends it: some screens take the key itself, not the system's Back. */
    fun back(activity: Activity) {
        val at = android.os.SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            activity.dispatchKeyEvent(
                KeyEvent(at, at, action, KeyEvent.KEYCODE_BACK, 0, 0, -1, 0, KeyEvent.FLAG_VIRTUAL_HARD_KEY),
            )
        }
    }
}

/**
 * The TV screens open and close by moving the focus, and in touch mode every such move is refused: the menu asked for
 * did not open, or stayed open. So under a finger they are told of arrows, and their focus stays where they put it.
 */
internal class FocusUnderFinger(private val real: InputModeManager) : InputModeManager by real {
    override val inputMode: InputMode get() = if (TouchNav.finger) InputMode.Keyboard else real.inputMode
}

/** A finger on a touch panel; a mouse, and an air remote that plays one, is not. */
internal fun isFinger(source: Int, tool: Int): Boolean =
    source and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN && tool != MotionEvent.TOOL_TYPE_MOUSE

/** A mouse, or an air remote that plays one. */
internal fun isCursor(source: Int, tool: Int): Boolean =
    source and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE || tool == MotionEvent.TOOL_TYPE_MOUSE

/** A key of a remote or a keyboard. The buttons of the wheel, the volume and the screen's own Back are not. */
internal fun isRemote(keyCode: Int, flags: Int): Boolean {
    if (flags and (KeyEvent.FLAG_VIRTUAL_HARD_KEY or KeyEvent.FLAG_SOFT_KEYBOARD) != 0) return false
    return keyCode in REMOTE_KEYS
}

private val REMOTE_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK,
    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_UP,
    KeyEvent.KEYCODE_PAGE_DOWN,
)
