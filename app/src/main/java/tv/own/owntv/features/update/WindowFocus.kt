package tv.own.owntv.features.update

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

/**
 * The button a window starts on. Asked for once, the focus did not always come: the screen under a window that opens
 * by itself may still be settling, and then no button was lit at all. It is asked for until the window has it.
 */
internal class WindowFocus {
    val first = FocusRequester()
    private var isInside = false

    /** For the window's panel. */
    val panel: Modifier = Modifier.onFocusChanged { isInside = it.hasFocus }

    /** Where the viewer has gone meanwhile inside the window stays as it is. */
    suspend fun settle() {
        repeat(TRIES) {
            if (!isInside) runCatching { first.requestFocus() }
            delay(STEP_MS)
        }
    }

    private companion object {
        const val TRIES = 30
        const val STEP_MS = 100L
    }
}
