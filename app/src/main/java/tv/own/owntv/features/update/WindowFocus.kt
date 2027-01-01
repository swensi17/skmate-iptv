package tv.own.owntv.features.update

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

/**
 * The button a window starts on. A window that opens by itself may come while the screen under it is still settling:
 * the focus is asked for until that button has had it, and again if it leaves the window.
 */
internal class WindowFocus {
    private val first = FocusRequester()
    private var isInside = false
    private var hasCome = false

    /** For the window's panel. */
    val panel: Modifier = Modifier.onFocusChanged { isInside = it.hasFocus }

    /** For the button itself. */
    val start: Modifier = Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) hasCome = true }

    /** Where the viewer has gone meanwhile inside the window stays as it is. */
    suspend fun settle() {
        hasCome = false
        repeat(TRIES) {
            if (!hasCome || !isInside) runCatching { first.requestFocus() }
            delay(STEP_MS)
        }
    }

    private companion object {
        const val TRIES = 30
        const val STEP_MS = 100L
    }
}
