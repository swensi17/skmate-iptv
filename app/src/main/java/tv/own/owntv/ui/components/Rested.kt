package tv.own.owntv.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest

/**
 * [value] as the screen should follow it: a single press shows at once, while a held key, passing one value
 * after another, shows only the one it stops on. For blocks with pictures and long texts beside a list.
 */
@Composable
fun <T> rememberRested(value: T): T {
    var shown by remember { mutableStateOf(value) }
    val gate = remember { RestGate() }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        delay(gate.waitMs(SystemClock.uptimeMillis()))
        shown = value
    }
    return shown
}

/** The rule of [rememberRested] for values that come outside the composition. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.rested(now: () -> Long = SystemClock::uptimeMillis): Flow<T> {
    val gate = RestGate()
    return mapLatest { value ->
        delay(gate.waitMs(now()))
        value
    }
}

/** How long a new value waits: nothing after a pause, [REST_MS] while they come one after another. */
internal class RestGate {
    private var changedAt = -REST_MS

    fun waitMs(now: Long): Long {
        val held = now - changedAt < REST_MS
        changedAt = now
        return if (held) REST_MS else 0L
    }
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

internal const val REST_MS = 150L
