package tv.own.owntv.features.shell

import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Tells a visit to the side menu that was meant from focus landing there by itself. The time of the last ◀ / ▶ is no
 * state: every step sideways, on any screen, would compose the whole shell anew for a number only the menu asks for,
 * and it asks when focus comes to it, which is a state already.
 */
@Stable
internal class MenuVisits(private val clock: () -> Long = SystemClock::uptimeMillis) {
    private var keyAt = 0L
    private var isTappedAway by mutableStateOf(false)

    /** The visit counts: the menu stays open until focus leaves it. */
    var isMeant by mutableStateOf(false)
        private set

    /** Grows when the app sends focus here; at start-up it is here already, and nothing else would tell. */
    var sent by mutableIntStateOf(0)
        private set

    private val isRecent: Boolean get() = clock() - keyAt <= KEY_WINDOW_MS

    /** ◀ or ▶ anywhere, before the focus moves. */
    fun onSideKey() {
        keyAt = clock()
        isTappedAway = false
    }

    /** The app itself sends focus to the menu. */
    fun onSent() {
        onSideKey()
        sent++
    }

    /** A key pressed on the menu is the viewer using it, however focus got there. */
    fun onKeyInside() {
        isMeant = true
    }

    /** A tap beside the menu closes it even where focus stays on it. */
    fun onTappedAway() {
        isTappedAway = true
    }

    fun onFocus(has: Boolean) {
        isMeant = has && isRecent
    }

    /** Open once the visit counts, and in the very frame focus arrives after a key, not one effect later. */
    fun isOpen(hasFocus: Boolean): Boolean = (isMeant || (hasFocus && isRecent)) && !isTappedAway

    private companion object {
        const val KEY_WINDOW_MS = 400L
    }
}

/**
 * The app opened after a tap: the list does not take the focus from the menu then, and the menu sent for would stand
 * open over the channels with the categories beside it. It keeps the focus and stays shut.
 */
internal fun staysShutAtStart(view: View): Boolean = view.isInTouchMode
