package tv.own.owntv.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * [value] as the screen should follow it: a single press shows at once, while a held key, passing one value
 * after another, shows only the one it stops on. For blocks with pictures and long texts beside a list.
 */
@Composable
fun <T> rememberRested(value: T): T {
    var shown by remember { mutableStateOf(value) }
    val changedAt = remember { longArrayOf(0L) }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        val now = SystemClock.uptimeMillis()
        val held = now - changedAt[0] < REST_MS
        changedAt[0] = now
        if (held) delay(REST_MS)
        shown = value
    }
    return shown
}

/** True once focus has stayed a moment: a held key does not open and close every row it passes. */
@Composable
fun rememberFocusRested(focused: Boolean): Boolean {
    val rested by produceState(false, focused) {
        value = false
        if (focused) {
            delay(REST_MS)
            value = true
        }
    }
    return focused && rested
}

private const val REST_MS = 150L
