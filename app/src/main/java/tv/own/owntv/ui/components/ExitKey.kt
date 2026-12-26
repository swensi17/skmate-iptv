package tv.own.owntv.ui.components

import android.view.KeyEvent
import android.view.Window

/** Linux's KEY_EXIT. Android's own key map leaves it out, so a remote's Exit arrives as an unknown key. */
private const val SCAN_EXIT = 174

/** The remote's Exit, by either of the names it comes under. */
internal fun isExitKey(keyCode: Int, scanCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_ESCAPE || (keyCode == KeyEvent.KEYCODE_UNKNOWN && scanCode == SCAN_EXIT)

/** Exit is Back everywhere: it closes the window on top, and in the player does the job Back was given. */
internal fun KeyEvent.exitAsBack(): KeyEvent {
    if (!isExitKey(keyCode, scanCode)) return this
    return KeyEvent(downTime, eventTime, action, KeyEvent.KEYCODE_BACK, repeatCount)
}

/** A popup's own window: its keys do not pass through the activity. */
internal fun Window.readExitAsBack() {
    val own = callback ?: return
    if (own !is ExitKeys) callback = ExitKeys(own)
}

private class ExitKeys(private val own: Window.Callback) : Window.Callback by own {
    override fun dispatchKeyEvent(event: KeyEvent?): Boolean = own.dispatchKeyEvent(event?.exitAsBack())
}
